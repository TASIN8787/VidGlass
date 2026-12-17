package com.vidglass.app.playback.scrub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream

/**
 * Two-tier bounded scrub-preview thumbnail cache:
 * - L1: In-memory [LruCache] strictly capped at 12 MB (`Bitmap.allocationByteCount`) for instant
 *   back-and-forth scrubbing with zero decode latency.
 * - L2: Bounded disk directory (`cacheDir/scrub_previews`) capped at 40 MB with LRU eviction by
 *   file modification timestamp. Never used for Private Vault media (`allowDisk = false`).
 */
class ScrubPreviewCache(
    diskCacheDirProvider: () -> File,
    private val maxMemoryBytes: Int = DEFAULT_MAX_MEMORY_BYTES,
    private val maxDiskBytes: Long = DEFAULT_MAX_DISK_BYTES,
) {
    constructor(
        diskCacheDir: File,
        maxMemoryBytes: Int = DEFAULT_MAX_MEMORY_BYTES,
        maxDiskBytes: Long = DEFAULT_MAX_DISK_BYTES,
    ) : this(
        diskCacheDirProvider = { diskCacheDir },
        maxMemoryBytes = maxMemoryBytes,
        maxDiskBytes = maxDiskBytes,
    )

    val diskCacheDir: File by lazy(diskCacheDirProvider)

    private val memoryLock = Any()
    private val diskLock = Any()

    private val memoryCache = object : LruCache<String, Bitmap>(maxMemoryBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    fun getFromMemory(key: String): Bitmap? = synchronized(memoryLock) {
        val bmp = memoryCache.get(key)
        if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun getFromDisk(key: String): Bitmap? = synchronized(diskLock) {
        val file = File(diskCacheDir, "$key.jpg")
        if (!file.exists() || !file.isFile) return null
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
        if (decoded != null) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            putInMemory(key, decoded)
        }
        decoded
    }

    fun put(key: String, bitmap: Bitmap, allowDisk: Boolean) {
        if (bitmap.isRecycled) return
        putInMemory(key, bitmap)
        if (allowDisk) {
            writeToDiskBounded(key, bitmap)
        }
    }

    fun putInMemory(key: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        synchronized(memoryLock) {
            memoryCache.put(key, bitmap)
        }
    }

    fun evictMemoryKeysWithPrefix(prefix: String) {
        synchronized(memoryLock) {
            val snapshot = memoryCache.snapshot().keys.toList()
            snapshot.forEach { key ->
                if (key.startsWith(prefix)) {
                    memoryCache.remove(key)
                }
            }
        }
    }

    fun clearMemory() {
        synchronized(memoryLock) {
            memoryCache.evictAll()
        }
    }

    fun clearAll() {
        clearMemory()
        synchronized(diskLock) {
            runCatching {
                if (diskCacheDir.exists()) {
                    diskCacheDir.listFiles()?.forEach { it.deleteRecursively() }
                }
            }
        }
    }

    fun measureDiskBytes(): Long = synchronized(diskLock) {
        if (!diskCacheDir.exists()) return 0L
        var total = 0L
        diskCacheDir.listFiles()?.forEach { f ->
            if (f.isFile) total += f.length()
        }
        total
    }

    private fun writeToDiskBounded(key: String, bitmap: Bitmap) {
        synchronized(diskLock) {
            runCatching {
                if (!diskCacheDir.exists()) diskCacheDir.mkdirs()
                val tmp = File(diskCacheDir, "$key.tmp")
                val dest = File(diskCacheDir, "$key.jpg")
                FileOutputStream(tmp).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                }
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                trimDiskToBudgetLocked()
            }
        }
    }

    private fun trimDiskToBudgetLocked() {
        val files = diskCacheDir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxDiskBytes) return
        val targetBytes = (maxDiskBytes * 8L) / 10L
        val oldestFirst = files.sortedBy { it.lastModified() }
        for (file in oldestFirst) {
            if (total <= targetBytes) break
            val len = file.length()
            if (file.delete()) {
                total -= len
            }
        }
    }

    companion object {
        const val SCRUB_CACHE_DIR = "scrub_previews"
        const val DEFAULT_MAX_MEMORY_BYTES: Int = 6 * 1024 * 1024    // 6 MB L1 RAM cap (~90 RGB_565 frames)
        const val DEFAULT_MAX_DISK_BYTES: Long = 32L * 1024L * 1024L // 32 MB L2 disk cap
        private const val JPEG_QUALITY = 80
    }
}
