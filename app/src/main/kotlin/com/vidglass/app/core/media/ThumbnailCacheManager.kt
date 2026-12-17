package com.vidglass.app.core.media

import android.content.Context
import coil3.SingletonImageLoader
import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.playback.scrub.ScrubPreviewCache
import kotlinx.coroutines.withContext
import java.io.File

class ThumbnailCacheManager(
    context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private val appContext = context.applicationContext

    val diskCacheDirectory: File
        get() = File(appContext.cacheDir, VIDEO_THUMB_CACHE_DIR)

    val scrubPreviewCacheDirectory: File
        get() = File(appContext.cacheDir, ScrubPreviewCache.SCRUB_CACHE_DIR)

    suspend fun measureCacheBytes(): Long = withContext(dispatchers.io) {
        calculateDirBytes(diskCacheDirectory) + calculateDirBytes(scrubPreviewCacheDirectory)
    }

    suspend fun clearAllCaches() = withContext(dispatchers.io) {
        runCatching {
            val loader = SingletonImageLoader.get(appContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        runCatching {
            if (diskCacheDirectory.exists()) {
                diskCacheDirectory.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
        runCatching {
            if (scrubPreviewCacheDirectory.exists()) {
                scrubPreviewCacheDirectory.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }

    private fun calculateDirBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) total += file.length()
        }
        return total
    }

    companion object {
        const val VIDEO_THUMB_CACHE_DIR = "video_thumbs"
        const val MAX_DISK_CACHE_BYTES: Long = 64L * 1024L * 1024L // 64 MB cap
        const val MEMORY_CACHE_PERCENT: Double = 0.15
    }
}
