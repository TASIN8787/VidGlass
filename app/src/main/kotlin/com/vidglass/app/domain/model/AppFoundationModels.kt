package com.vidglass.app.domain.model

sealed interface PermissionState {
    data object Unknown : PermissionState
    data object FullAccess : PermissionState
    data object PartialAccess : PermissionState
    data class Denied(val isPermanentlyDenied: Boolean = false) : PermissionState

    val hasAnyVideoAccess: Boolean
        get() = this is FullAccess || this is PartialAccess
}

sealed interface ScanState {
    data object Idle : ScanState
    data object WaitingForPermission : ScanState

    data class Scanning(
        val scannedCount: Int,
        val indexedBytes: Long,
        val currentVolume: String? = null,
    ) : ScanState

    data class Complete(
        val totalCount: Int,
        val totalBytes: Long,
        val completedAtEpochMs: Long,
    ) : ScanState

    data class PartialAccess(
        val totalCount: Int,
        val totalBytes: Long,
        val completedAtEpochMs: Long,
    ) : ScanState

    data class Failed(val message: String) : ScanState
    data object Cancelled : ScanState
}

object AudioGainLimits {
    const val MIN_PERCENT: Int = 0
    const val NORMAL_PERCENT: Int = 100
    const val MAX_PERCENT: Int = 400

    fun clampPercent(percent: Int, allowBoostAboveNormal: Boolean): Int {
        val ceiling = if (allowBoostAboveNormal) MAX_PERCENT else NORMAL_PERCENT
        return percent.coerceIn(MIN_PERCENT, ceiling)
    }

    fun toLinearGain(percent: Int): Float {
        val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return clamped / 100f
    }
}
