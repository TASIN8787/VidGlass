package com.vidglass.app

import android.app.Application
import android.content.Context
import android.os.StrictMode
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.video.VideoFrameDecoder
import com.vidglass.app.core.media.ThumbnailCacheManager
import com.vidglass.app.di.AppContainer
import okio.Path.Companion.toOkioPath

class VidGlassApplication : Application(), SingletonImageLoader.Factory {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            enableDebugStrictMode()
        }
        appContainer = AppContainer(this)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::appContainer.isInitialized && level >= TRIM_MEMORY_RUNNING_LOW) {
            appContainer.scrubPreviewCache.clearMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::appContainer.isInitialized) {
            appContainer.scrubPreviewCache.clearMemory()
        }
    }

    private fun enableDebugStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }

    override fun newImageLoader(context: Context): ImageLoader {
        val appContext = context.applicationContext
        return ImageLoader.Builder(appContext)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(appContext, ThumbnailCacheManager.MEMORY_CACHE_PERCENT)
                    .build()
            }
            .diskCache {
                val cacheDir = appContext.cacheDir.resolve(ThumbnailCacheManager.VIDEO_THUMB_CACHE_DIR)
                DiskCache.Builder()
                    .directory(cacheDir.toOkioPath())
                    .maxSizeBytes(ThumbnailCacheManager.MAX_DISK_CACHE_BYTES)
                    .build()
            }
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .build()
    }
}
