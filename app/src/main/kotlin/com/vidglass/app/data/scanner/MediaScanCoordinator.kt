package com.vidglass.app.data.scanner

import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.ScanState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class ScanExecutionSummary(
    val totalCount: Int,
    val totalBytes: Long,
    val completedAtEpochMs: Long,
)

fun interface MediaScanExecutor {
    suspend fun executeScan(
        isPartialAccess: Boolean,
        onProgress: (scannedCount: Int, indexedBytes: Long, currentVolume: String?) -> Unit,
    ): ScanExecutionSummary
}

/**
 * Process-level single-flight media scan coordinator owned by [com.vidglass.app.di.AppContainer].
 *
 * Enforces the critical VidGlass single-scan rule:
 * - Automatic scan executes AT MOST ONCE per cold app process launch, only after video access
 *   (FullAccess or PartialAccess) has been granted.
 * - Immune to Compose recomposition, tab switches, screen navigation, Activity onResume,
 *   configuration/orientation changes, and returning from another app.
 * - Explicit user-triggered manual scans ("Scan Storage Now" / post-reselection refresh) run
 *   separately and are serialized with [scanMutex] so duplicate concurrent scans cannot spawn.
 */
class MediaScanCoordinator(
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val scanExecutor: MediaScanExecutor,
) {
    private val coldLaunchAutoScanClaimed = AtomicBoolean(false)
    private val autoScanRuns = AtomicInteger(0)
    private val manualScanRuns = AtomicInteger(0)
    private val scanMutex = Mutex()

    @Volatile
    private var activeScanJob: Job? = null

    private val _permissionState = MutableStateFlow<PermissionState>(PermissionState.Unknown)
    val permissionState: StateFlow<PermissionState> = _permissionState.asStateFlow()

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    val automaticScanCount: Int
        get() = autoScanRuns.get()

    val manualScanCount: Int
        get() = manualScanRuns.get()

    val hasRunColdLaunchAutoScan: Boolean
        get() = coldLaunchAutoScanClaimed.get()

    /**
     * Evaluates current permission status and starts the ONE cold-launch automatic scan
     * if access is granted and the one-shot process latch has not yet been claimed.
     *
     * @return true if this call launched the single cold-launch automatic scan; false otherwise.
     */
    fun onPermissionStateChanged(
        state: PermissionState,
        autoScanEnabled: Boolean = true,
    ): Boolean {
        _permissionState.value = state

        if (!state.hasAnyVideoAccess) {
            if (_scanState.value !is ScanState.Scanning) {
                _scanState.value = ScanState.WaitingForPermission
            }
            return false
        }

        if (!autoScanEnabled) {
            if (_scanState.value is ScanState.WaitingForPermission) {
                _scanState.value = ScanState.Idle
            }
            return false
        }

        // Single-flight cold process latch: succeeds at most once per OS process lifetime.
        if (!coldLaunchAutoScanClaimed.compareAndSet(false, true)) {
            return false
        }

        autoScanRuns.incrementAndGet()
        launchSerializedScan(isPartialAccess = state is PermissionState.PartialAccess)
        return true
    }

    /**
     * Explicit user-initiated rescan (e.g., "Scan Storage Now" or user updated partial media selection).
     * Never spawns concurrent duplicate scans if one is already running.
     *
     * @return true if a manual scan job was started; false if denied or already scanning.
     */
    fun triggerManualScan(currentPermission: PermissionState = _permissionState.value): Boolean {
        _permissionState.value = currentPermission
        if (!currentPermission.hasAnyVideoAccess) {
            _scanState.value = ScanState.WaitingForPermission
            return false
        }
        if (activeScanJob?.isActive == true || scanMutex.isLocked) {
            return false
        }
        manualScanRuns.incrementAndGet()
        launchSerializedScan(isPartialAccess = currentPermission is PermissionState.PartialAccess)
        return true
    }

    /**
     * Called strictly after an explicit user interaction with the Android permission/selection
     * dialog (e.g., tapping "Manage Selected Videos" on Android 14+ or re-granting after denial).
     * Claims the cold-launch auto-scan if it has not run yet; otherwise triggers a single
     * explicit manual refresh so updated user selections appear immediately.
     */
    fun onUserCompletedPermissionPrompt(
        newState: PermissionState,
        autoScanEnabled: Boolean = true,
    ): Boolean {
        if (!coldLaunchAutoScanClaimed.get()) {
            return onPermissionStateChanged(newState, autoScanEnabled = autoScanEnabled)
        }
        _permissionState.value = newState
        if (!newState.hasAnyVideoAccess) {
            if (_scanState.value !is ScanState.Scanning) {
                _scanState.value = ScanState.WaitingForPermission
            }
            return false
        }
        return triggerManualScan(newState)
    }

    fun cancelActiveScan() {
        val job = activeScanJob
        if (job != null && job.isActive) {
            job.cancel()
            _scanState.value = ScanState.Cancelled
        }
    }

    private fun launchSerializedScan(isPartialAccess: Boolean) {
        val job = applicationScope.launch(dispatchers.io) {
            scanMutex.withLock {
                _scanState.value = ScanState.Scanning(
                    scannedCount = 0,
                    indexedBytes = 0L,
                    currentVolume = "external_primary",
                )
                try {
                    val summary = scanExecutor.executeScan(
                        isPartialAccess = isPartialAccess,
                    ) { count, bytes, volume ->
                        _scanState.value = ScanState.Scanning(
                            scannedCount = count,
                            indexedBytes = bytes,
                            currentVolume = volume,
                        )
                    }
                    _scanState.value = if (isPartialAccess) {
                        ScanState.PartialAccess(
                            totalCount = summary.totalCount,
                            totalBytes = summary.totalBytes,
                            completedAtEpochMs = summary.completedAtEpochMs,
                        )
                    } else {
                        ScanState.Complete(
                            totalCount = summary.totalCount,
                            totalBytes = summary.totalBytes,
                            completedAtEpochMs = summary.completedAtEpochMs,
                        )
                    }
                } catch (_: CancellationException) {
                    _scanState.value = ScanState.Cancelled
                } catch (t: Throwable) {
                    _scanState.value = ScanState.Failed(
                        message = t.message?.takeIf { it.isNotBlank() } ?: "Media scan failed.",
                    )
                }
            }
        }
        activeScanJob = job
    }
}
