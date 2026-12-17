package com.vidglass.app.data.scanner

import com.vidglass.app.domain.model.VideoCategory
import java.util.Locale

object VideoCategoryClassifier {

    fun classify(bucketName: String, relativePath: String): VideoCategory {
        val bucket = bucketName.lowercase(Locale.US)
        val path = relativePath.lowercase(Locale.US)

        return when {
            bucket.contains("whatsapp") || path.contains("whatsapp") -> VideoCategory.WhatsApp
            bucket.contains("screen") || path.contains("screen recording") || path.contains("screenrecordings") || path.contains("screenshots") ->
                VideoCategory.ScreenRecordings
            bucket.contains("camera") || path.contains("dcim/camera") || path.startsWith("dcim/") ->
                VideoCategory.Camera
            bucket.contains("download") || path.startsWith("download") ->
                VideoCategory.Downloads
            bucket.contains("movie") || path.startsWith("movies") || bucket.contains("series") ->
                VideoCategory.Movies
            else -> VideoCategory.All
        }
    }

    fun isHiddenMedia(relativePath: String, displayName: String): Boolean {
        if (displayName.startsWith(".")) return true
        return relativePath
            .split('/', '\\')
            .any { segment -> segment.startsWith(".") && segment.length > 1 }
    }
}
