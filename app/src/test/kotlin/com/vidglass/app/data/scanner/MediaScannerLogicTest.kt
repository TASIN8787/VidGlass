package com.vidglass.app.data.scanner

import com.vidglass.app.data.local.db.VideoEntity
import com.vidglass.app.domain.model.VideoCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaScannerLogicTest {

    private fun sampleEntity(
        id: String,
        uri: String,
        name: String = "clip.mp4",
        size: Long = 10_000_000L,
        sourceType: String = VideoEntity.SOURCE_MEDIASTORE,
    ) = VideoEntity(
        id = id,
        contentUri = uri,
        displayName = name,
        relativePath = "Movies/",
        bucketName = "Movies",
        durationMs = 60_000L,
        sizeBytes = size,
        mimeType = "video/mp4",
        width = 1920,
        height = 1080,
        orientationDegrees = 0,
        dateAddedEpochSec = 1_765_000_000L,
        dateModifiedEpochSec = 1_765_000_000L,
        volumeName = "external_primary",
        sourceType = sourceType,
    )

    @Test
    fun categoryClassifier_mapsCommonFoldersAccurately() {
        assertEquals(VideoCategory.Camera, VideoCategoryClassifier.classify("Camera", "DCIM/Camera/"))
        assertEquals(VideoCategory.Downloads, VideoCategoryClassifier.classify("Download", "Download/"))
        assertEquals(VideoCategory.Movies, VideoCategoryClassifier.classify("Movies", "Movies/"))
        assertEquals(VideoCategory.ScreenRecordings, VideoCategoryClassifier.classify("Screen recordings", "Movies/Screen recordings/"))
        assertEquals(VideoCategory.WhatsApp, VideoCategoryClassifier.classify("WhatsApp Video", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/"))
        assertEquals(VideoCategory.All, VideoCategoryClassifier.classify("Travel", "Travel/"))
    }

    @Test
    fun categoryClassifier_detectsHiddenSegmentsSafely() {
        assertTrue(VideoCategoryClassifier.isHiddenMedia("Movies/.hidden/", "clip.mp4"))
        assertTrue(VideoCategoryClassifier.isHiddenMedia("Movies/", ".trashed-clip.mp4"))
        assertFalse(VideoCategoryClassifier.isHiddenMedia("Movies/Travel/", "clip.mp4"))
    }

    @Test
    fun deduplicator_preventsSameUriAndCrossSourceSafDuplicates() {
        val dedup = MediaRecordDeduplicator()
        val msItem = sampleEntity(
            id = "ms:external_primary:42",
            uri = "content://media/external_primary/video/media/42",
            name = "Drone_Alps.mp4",
            size = 123_456_789L,
            sourceType = VideoEntity.SOURCE_MEDIASTORE,
        )
        val duplicateUri = msItem.copy(id = "ms:other:42")
        val overlappingSafItem = sampleEntity(
            id = "saf:999",
            uri = "content://com.android.externalstorage.documents/tree/primary%3AMovies/document/primary%3AMovies%2FDrone_Alps.mp4",
            name = "drone_alps.mp4",
            size = 123_456_789L,
            sourceType = VideoEntity.SOURCE_SAF,
        )
        val uniqueSafItem = sampleEntity(
            id = "saf:1000",
            uri = "content://com.android.externalstorage.documents/tree/primary%3ACustom/document/1000",
            name = "CustomClip.mkv",
            size = 55_000_000L,
            sourceType = VideoEntity.SOURCE_SAF,
        )

        assertTrue(dedup.accept(msItem))
        assertFalse(dedup.accept(msItem))
        assertFalse(dedup.accept(duplicateUri))
        assertFalse(dedup.accept(overlappingSafItem))
        assertTrue(dedup.accept(uniqueSafItem))
        assertEquals(setOf("ms:external_primary:42", "saf:1000"), dedup.snapshotSeenIds())
    }

    @Test
    fun deduplicator_handlesScaleOfZeroOneHundredOneThousandAndFiveThousandRecords() {
        for (count in listOf(0, 1, 100, 1_000, 5_000)) {
            val dedup = MediaRecordDeduplicator()
            var accepted = 0
            for (i in 0 until count) {
                val item = sampleEntity(
                    id = "ms:external_primary:$i",
                    uri = "content://media/external_primary/video/media/$i",
                    name = "video_$i.mp4",
                    size = 10_000_000L + i,
                )
                if (dedup.accept(item)) accepted++
            }
            assertEquals(count, accepted)
            assertEquals(count, dedup.snapshotSeenIds().size)
        }
    }
}
