package com.vidglass.app.data.repository

import com.vidglass.app.core.util.Formatters
import com.vidglass.app.domain.model.EqPreset
import com.vidglass.app.domain.model.PermissionState
import com.vidglass.app.domain.model.ScanState
import com.vidglass.app.domain.model.VideoCategory
import com.vidglass.app.domain.model.VideoItem
import com.vidglass.app.domain.model.VideoSortOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage2PlaybackAndFilterTest {

    @Test
    fun playbackGateway_sharedVolumeBoostSyncsAndRespectsCap() {
        val gateway = Stage2PlaybackSessionGateway()
        gateway.setVolumePercent(320)
        assertEquals(320, gateway.audioDspState.value.volumePercent)
        assertTrue(gateway.audioDspState.value.isBoostActive)

        // Disabling 400% boost immediately clamps active gain to 100%
        gateway.setAllowBoostTo400(false)
        assertEquals(100, gateway.audioDspState.value.volumePercent)
        assertFalse(gateway.audioDspState.value.isBoostActive)

        // Changing EQ band switches preset to Custom
        gateway.setEqPreset(EqPreset.Bass)
        assertEquals(EqPreset.Bass, gateway.audioDspState.value.eqPreset)
        gateway.setEqBandGain(2, 5f)
        assertEquals(EqPreset.Custom, gateway.audioDspState.value.eqPreset)
        assertEquals(5f, gateway.audioDspState.value.eqBandsDb[2], 0.001f)

        gateway.resetAudioToNormal()
        assertEquals(100, gateway.audioDspState.value.volumePercent)
        assertEquals(EqPreset.Flat, gateway.audioDspState.value.eqPreset)
    }

    @Test
    fun playbackGateway_skipAndQueueNavigationWork() {
        val v1 = VideoItem(
            id = "1",
            contentUri = "content://1",
            title = "First.mp4",
            folderName = "Movies",
            relativePath = "Movies/",
            durationMs = 60_000L,
            sizeBytes = 10_000_000L,
            width = 1920,
            height = 1080,
            mimeType = "video/mp4",
            dateModifiedEpochSec = 100L,
            volumeName = "external_primary",
        )
        val v2 = v1.copy(id = "2", contentUri = "content://2", title = "Second.mp4")

        val gateway = Stage2PlaybackSessionGateway()
        gateway.openLocalVideo(v1, listOf(v1, v2))
        assertEquals(0L, gateway.playbackState.value.positionMs)

        gateway.skipBy(10_000L)
        assertEquals(10_000L, gateway.playbackState.value.positionMs)
        gateway.skipBy(-15_000L)
        assertEquals(0L, gateway.playbackState.value.positionMs)

        assertEquals("2", gateway.upNextVideo()?.id)
        assertTrue(gateway.playNext())
        assertEquals("2", gateway.playbackState.value.currentVideo?.id)
        assertTrue(gateway.playPrevious())
        assertEquals("1", gateway.playbackState.value.currentVideo?.id)
    }

    @Test
    fun streamHistoryRepository_startsEmptyWithZeroFakeUrls() {
        val repo = Stage2StreamHistoryRepository()
        assertTrue(repo.recentStreams.value.isEmpty())
    }

    @Test
    fun formatters_formatDurationBytesAndResolutionAccurately() {
        assertEquals("04:32", Formatters.formatDuration(272_000L))
        assertEquals("1:05:09", Formatters.formatDuration(3_909_000L))
        assertEquals("4K", Formatters.resolutionBadge(3840, 2160))
        assertEquals("1080p", Formatters.resolutionBadge(1920, 1080))
        assertEquals("720p", Formatters.resolutionBadge(1280, 720))
        assertEquals("1.2 GB", Formatters.formatBytes(1_288_490_188L))
    }

    @Test
    fun librarySortAndFilter_ordersConsistentlyAfterScan() = runTest {
        val repo = Stage2MediaLibraryRepository(
            scanState = MutableStateFlow(ScanState.Idle),
            permissionState = MutableStateFlow(PermissionState.FullAccess),
        )
        // Before scan, repository stays honestly empty
        assertTrue(repo.videos.value.isEmpty())

        repo.executeScanPass(isPartialAccess = false) { _, _, _ -> }

        val byName = repo.queryVideos(VideoCategory.All, "", VideoSortOption.NameAsc)
        if (byName.size >= 2) {
            assertTrue(byName[0].title.lowercase() <= byName[1].title.lowercase())
        }
        val favOnly = repo.queryVideos(VideoCategory.Favourites, "", VideoSortOption.DateNewest)
        assertTrue(favOnly.all { it.isFavourite })
    }
}
