package com.vidglass.app.data.scanner

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.vidglass.app.data.local.db.VideoEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class MediaScanFilterOptions(
    val includeHiddenMedia: Boolean = false,
    val skipFilesUnder5Mb: Boolean = false,
    val skipRemoteVolumes: Boolean = true,
) {
    companion object {
        const val FIVE_MEGABYTES: Long = 5L * 1024L * 1024L
    }
}

/**
 * Fast, cursor-only Android MediaStore scanner across accessible shared storage volumes.
 *
 * Performance & Scoped Storage guarantees:
 * - Never walks the raw filesystem or reads Android/data, Android/obb, or other apps' folders.
 * - Never opens video files during scanning (uses MediaStore metadata columns only).
 * - Isolates failures per volume and per cursor row so unmounted SD cards or malformed entries
 *   never abort the scan.
 * - Streams chunked batches off the main thread for progressive UI updates.
 */
class MediaStoreScanner(
    private val context: Context,
) {
    suspend fun scanVolumes(
        options: MediaScanFilterOptions,
        deduplicator: MediaRecordDeduplicator,
        onChunk: suspend (chunk: List<VideoEntity>, volumeName: String) -> Unit,
    ) {
        val volumesToQuery = discoverAccessibleVolumes(options.skipRemoteVolumes)
        val projection = buildProjection()
        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

        for ((volumeName, collectionUri) in volumesToQuery) {
            currentCoroutineContext().ensureActive()
            runCatching {
                scanSingleVolume(
                    volumeName = volumeName,
                    collectionUri = collectionUri,
                    projection = projection,
                    sortOrder = sortOrder,
                    options = options,
                    deduplicator = deduplicator,
                    onChunk = onChunk,
                )
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                Log.w(TAG, "Skipping inaccessible or unmounted volume '$volumeName': ${err.message}")
            }
        }
    }

    private fun discoverAccessibleVolumes(skipRemote: Boolean): List<Pair<String, Uri>> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val volumeNames = runCatching { MediaStore.getExternalVolumeNames(context) }
                .getOrDefault(setOf(MediaStore.VOLUME_EXTERNAL_PRIMARY))
            val ordered = volumeNames
                .filter { name -> !skipRemote || !name.startsWith("remote", ignoreCase = true) }
                .sortedWith(
                    compareByDescending<String> { it == MediaStore.VOLUME_EXTERNAL_PRIMARY }
                        .thenBy { it },
                )
            if (ordered.isNotEmpty()) {
                return ordered.map { vol -> vol to MediaStore.Video.Media.getContentUri(vol) }
            }
        }
        return listOf("external_primary" to MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
    }

    private fun buildProjection(): Array<String> {
        val cols = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cols += MediaStore.Video.Media.RELATIVE_PATH
            cols += MediaStore.Video.Media.VOLUME_NAME
            cols += MediaStore.Video.Media.ORIENTATION
        }
        return cols.toTypedArray()
    }

    private suspend fun scanSingleVolume(
        volumeName: String,
        collectionUri: Uri,
        projection: Array<String>,
        sortOrder: String,
        options: MediaScanFilterOptions,
        deduplicator: MediaRecordDeduplicator,
        onChunk: suspend (List<VideoEntity>, String) -> Unit,
    ) {
        context.contentResolver.query(
            collectionUri,
            projection,
            null,
            null,
            sortOrder,
        )?.use { cursor ->
            val cols = ColumnIndices.from(cursor)
            val buffer = ArrayList<VideoEntity>(CHUNK_SIZE)
            var rowCounter = 0

            while (cursor.moveToNext()) {
                if (++rowCounter % 64 == 0) {
                    currentCoroutineContext().ensureActive()
                }
                val entity = runCatching {
                    parseRow(cursor, cols, collectionUri, volumeName, options)
                }.getOrNull() ?: continue

                if (deduplicator.accept(entity)) {
                    buffer.add(entity)
                    if (buffer.size >= CHUNK_SIZE) {
                        onChunk(buffer.toList(), volumeName)
                        buffer.clear()
                    }
                }
            }

            if (buffer.isNotEmpty()) {
                onChunk(buffer.toList(), volumeName)
            }
        }
    }

    private fun parseRow(
        cursor: Cursor,
        cols: ColumnIndices,
        collectionUri: Uri,
        fallbackVolume: String,
        options: MediaScanFilterOptions,
    ): VideoEntity? {
        if (cols.id < 0 || cursor.isNull(cols.id)) return null
        val mediaId = cursor.getLong(cols.id)
        val displayName = cursor.safeString(cols.displayName).ifBlank { "Video_$mediaId" }
        val sizeBytes = cursor.safeLong(cols.size).coerceAtLeast(0L)
        if (options.skipFilesUnder5Mb && sizeBytes in 1 until MediaScanFilterOptions.FIVE_MEGABYTES) {
            return null
        }

        val relativePath = cursor.safeString(cols.relativePath)
        if (!options.includeHiddenMedia && VideoCategoryClassifier.isHiddenMedia(relativePath, displayName)) {
            return null
        }

        val bucketName = cursor.safeString(cols.bucketName).ifBlank {
            relativePath.trim('/').substringAfterLast('/').ifBlank { "Storage" }
        }
        val durationMs = cursor.safeLong(cols.duration).coerceAtLeast(0L)
        val mimeType = cursor.safeString(cols.mimeType).ifBlank { "video/*" }
        val rawWidth = cursor.safeInt(cols.width).coerceAtLeast(0)
        val rawHeight = cursor.safeInt(cols.height).coerceAtLeast(0)
        val orientation = cursor.safeInt(cols.orientation).coerceAtLeast(0)
        val (width, height) = com.vidglass.app.playback.PlaybackResumePolicy.normalizeDisplayDimensions(
            width = rawWidth,
            height = rawHeight,
            rotationDegrees = orientation,
        )
        val dateAdded = cursor.safeLong(cols.dateAdded).coerceAtLeast(0L)
        val dateModified = cursor.safeLong(cols.dateModified).coerceAtLeast(dateAdded)
        val resolvedVolume = cursor.safeString(cols.volumeName).ifBlank { fallbackVolume }
        val contentUri = ContentUris.withAppendedId(collectionUri, mediaId).toString()
        val category = VideoCategoryClassifier.classify(bucketName, relativePath)

        return VideoEntity(
            id = "ms:$resolvedVolume:$mediaId",
            contentUri = contentUri,
            displayName = displayName,
            relativePath = relativePath,
            bucketName = bucketName,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            width = width,
            height = height,
            orientationDegrees = orientation,
            dateAddedEpochSec = dateAdded,
            dateModifiedEpochSec = dateModified,
            volumeName = resolvedVolume,
            sourceType = VideoEntity.SOURCE_MEDIASTORE,
            thumbnailCacheKey = "$contentUri@$dateModified",
            categoryTag = category.name,
        )
    }

    private class ColumnIndices(
        val id: Int,
        val displayName: Int,
        val bucketName: Int,
        val duration: Int,
        val size: Int,
        val mimeType: Int,
        val dateAdded: Int,
        val dateModified: Int,
        val width: Int,
        val height: Int,
        val relativePath: Int,
        val volumeName: Int,
        val orientation: Int,
    ) {
        companion object {
            fun from(cursor: Cursor) = ColumnIndices(
                id = cursor.getColumnIndex(MediaStore.Video.Media._ID),
                displayName = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME),
                bucketName = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME),
                duration = cursor.getColumnIndex(MediaStore.Video.Media.DURATION),
                size = cursor.getColumnIndex(MediaStore.Video.Media.SIZE),
                mimeType = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE),
                dateAdded = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED),
                dateModified = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED),
                width = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH),
                height = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT),
                relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else {
                    -1
                },
                volumeName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.VOLUME_NAME)
                } else {
                    -1
                },
                orientation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.ORIENTATION)
                } else {
                    -1
                },
            )
        }
    }

    private fun Cursor.safeString(index: Int): String =
        if (index >= 0 && !isNull(index)) getString(index).orEmpty() else ""

    private fun Cursor.safeLong(index: Int): Long =
        if (index >= 0 && !isNull(index)) getLong(index) else 0L

    private fun Cursor.safeInt(index: Int): Int =
        if (index >= 0 && !isNull(index)) getInt(index) else 0

    companion object {
        private const val TAG = "MediaStoreScanner"
        private const val CHUNK_SIZE = 100
    }
}
