package com.vidglass.app.data.scanner

import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.ScanState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MediaScanCoordinatorTest {

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : DispatcherProvider {
        override val main: CoroutineDispatcher = dispatcher
        override val io: CoroutineDispatcher = dispatcher
        override val default: CoroutineDispatcher = dispatcher
    }

    @Test
    fun coldLaunchAutoScan_runsExactlyOnceAcrossRepeatedResumeNavigationAndRotation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var executions = 0
        val coordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { _, onProgress ->
                executions++
                onProgress(12, 1024L, "external_primary")
                ScanExecutionSummary(totalCount = 12, totalBytes = 1024L, completedAtEpochMs = 1000L)
            },
        )

        // First grant -> triggers the single cold-launch automatic scan
        assertTrue(coordinator.onPermissionStateChanged(PermissionState.FullAccess))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, executions)
        assertEquals(1, coordinator.automaticScanCount)
        assertEquals(0, coordinator.manualScanCount)
        assertTrue(coordinator.scanState.value is ScanState.Complete)

        // Repeated calls simulating recomposition, tab switching, rotation, onResume, Settings return
        repeat(6) {
            assertFalse(coordinator.onPermissionStateChanged(PermissionState.FullAccess))
        }
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, executions)
        assertEquals(1, coordinator.automaticScanCount)
    }

    @Test
    fun deniedOnLaunch_waitsForPermissionThenRunsOnceWhenGrantedLaterInSameProcess() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var executions = 0
        val coordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { _, _ ->
                executions++
                ScanExecutionSummary(totalCount = 5, totalBytes = 500L, completedAtEpochMs = 2000L)
            },
        )

        // Initially denied -> WaitingForPermission, latch NOT consumed
        assertFalse(coordinator.onPermissionStateChanged(PermissionState.Denied(isPermanentlyDenied = false)))
        assertEquals(ScanState.WaitingForPermission, coordinator.scanState.value)
        assertEquals(0, coordinator.automaticScanCount)
        assertFalse(coordinator.hasRunColdLaunchAutoScan)

        // Later granted (e.g. returned from Android Settings) -> runs the 1 automatic scan
        assertTrue(coordinator.onPermissionStateChanged(PermissionState.FullAccess))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, executions)
        assertEquals(1, coordinator.automaticScanCount)
        assertTrue(coordinator.scanState.value is ScanState.Complete)

        // Subsequent resumes do NOT re-scan
        assertFalse(coordinator.onPermissionStateChanged(PermissionState.FullAccess))
        assertEquals(1, executions)
    }

    @Test
    fun partialAccess_reachesPartialAccessScanStateAndSupportsExplicitReselectionRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var executions = 0
        val coordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { isPartial, _ ->
                executions++
                ScanExecutionSummary(
                    totalCount = if (isPartial) 2 else 10,
                    totalBytes = 200L,
                    completedAtEpochMs = 3000L,
                )
            },
        )

        assertTrue(coordinator.onUserCompletedPermissionPrompt(PermissionState.PartialAccess))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, coordinator.automaticScanCount)
        assertEquals(0, coordinator.manualScanCount)
        assertTrue(coordinator.scanState.value is ScanState.PartialAccess)

        // Passive onResume does NOT rescan
        assertFalse(coordinator.onPermissionStateChanged(PermissionState.PartialAccess))
        assertEquals(1, executions)

        // Explicit user "Manage Selected Videos" prompt completion triggers manual refresh
        assertTrue(coordinator.onUserCompletedPermissionPrompt(PermissionState.PartialAccess))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, coordinator.automaticScanCount)
        assertEquals(1, coordinator.manualScanCount)
        assertEquals(2, executions)
    }

    @Test
    fun manualScan_preventsConcurrentDuplicatesAndFreshColdProcessRunsNewAutoScan() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gate = CompletableDeferred<Unit>()
        var executions = 0
        val coordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { _, _ ->
                executions++
                gate.await()
                ScanExecutionSummary(totalCount = 4, totalBytes = 400L, completedAtEpochMs = 4000L)
            },
        )

        assertTrue(coordinator.onPermissionStateChanged(PermissionState.FullAccess))
        dispatcher.scheduler.runCurrent()
        assertTrue(coordinator.scanState.value is ScanState.Scanning)

        // Attempting a manual scan while already scanning must NOT launch a concurrent duplicate
        assertFalse(coordinator.triggerManualScan(PermissionState.FullAccess))
        assertEquals(0, coordinator.manualScanCount)

        gate.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, executions)

        // Now explicit manual scan succeeds
        assertTrue(coordinator.triggerManualScan(PermissionState.FullAccess))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, executions)
        assertEquals(1, coordinator.automaticScanCount)
        assertEquals(1, coordinator.manualScanCount)

        // Simulate cold process restart -> brand new coordinator instance runs 1 new auto scan
        val newProcessCoordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { _, _ ->
                executions++
                ScanExecutionSummary(totalCount = 4, totalBytes = 400L, completedAtEpochMs = 5000L)
            },
        )
        assertTrue(newProcessCoordinator.onPermissionStateChanged(PermissionState.FullAccess))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, newProcessCoordinator.automaticScanCount)
        assertEquals(3, executions)
    }

    @Test
    fun failureAndCancellation_transitionCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val failingCoordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { _, _ ->
                throw IllegalStateException("Storage unmounted")
            },
        )

        assertTrue(failingCoordinator.onPermissionStateChanged(PermissionState.FullAccess))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ScanState.Failed("Storage unmounted"), failingCoordinator.scanState.value)

        val neverEnds = CompletableDeferred<Unit>()
        val cancellingCoordinator = MediaScanCoordinator(
            applicationScope = TestScope(dispatcher),
            dispatchers = testDispatchers(dispatcher),
            scanExecutor = MediaScanExecutor { _, _ ->
                neverEnds.await()
                ScanExecutionSummary(0, 0L, 0L)
            },
        )
        assertTrue(cancellingCoordinator.onPermissionStateChanged(PermissionState.FullAccess))
        dispatcher.scheduler.runCurrent()
        assertTrue(cancellingCoordinator.scanState.value is ScanState.Scanning)
        cancellingCoordinator.cancelActiveScan()
        assertEquals(ScanState.Cancelled, cancellingCoordinator.scanState.value)
    }
}
