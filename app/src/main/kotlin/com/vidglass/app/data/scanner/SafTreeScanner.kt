package com.vidglass.app.data.scanner

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.vidglass.app.data.local.db.VideoEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.ArrayDeque

/**
 * Cursor-based Storage Access Framework (SAF) directory scanner for user-selected folders
 * granted via ACTION_OPEN_DOCUMENT_TREE.
 * Uses [DocumentsContract.buildChildDocumentsUriUsingTree] for single-query directory traversal
 * (avoiding per-file IPC overhead) with bounded depth and cycle protection.
 */
class SafTreeScanner(
    private val context: Context,
) {
    suspend fun scanGrantedFolders(
        treeUriStrings: Set<String>,
        options: MediaScanFilterOptions,
        deduplicator: MediaRecordDeduplicator,
        onChunk: suspend (chunk: List<VideoEntity>, folderLabel: String) -> Unit,
    ) {
        if (treeUriStrings.isEmpty()) return

        for (rawTreeUri in treeUriStrings) {
            currentCoroutineContext().ensureActive()
            runCatching {
                val treeUri = Uri.parse(rawTreeUri)
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootLabel = rootDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Selected Folder" }
                scanTree(treeUri, rawTreeUri, rootDocId, rootLabel, options, deduplicator, onChunk)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Skipping inaccessible SAF folder grant: ${err.message}")
            }
        }
    }

    private suspend fun scanTree(
        treeUri: Uri,
        rawTreeUri: String,
        rootDocId: String,
        rootLabel: String,
        options: MediaScanFilterOptions,
        deduplicator: MediaRecordDeduplicator,
        onChunk: suspend (List<VideoEntity>, String) -> Unit,
    ) {
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val queue = ArrayDeque<Triple<String, String, Int>>() // (docId, folderName, depth)
        val visitedDirs = HashSet<String>()
        queue.add(Triple(rootDocId, rootLabel, 0))
        visitedDirs.add(rootDocId)

        val buffer = ArrayList<VideoEntity>(CHUNK_SIZE)

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dirDocId, folderName, depth) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)

            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val childId = if (idIdx >= 0 && !cursor.isNull(idIdx)) cursor.getString(idIdx) else continue
                        val displayName = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else continue
                        val mimeType = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else ""
                        val sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        val lastModSec = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) / 1000L else 0L

                        if (!options.includeHiddenMedia && displayName.startsWith(".")) continue

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_DEPTH && visitedDirs.add(childId)) {
                                queue.add(Triple(childId, displayName, depth + 1))
                            }
                            continue
                        }

                        if (!isVideoEntry(mimeType, displayName)) continue
                        if (options.skipFilesUnder5Mb && sizeBytes in 1 until MediaScanFilterOptions.FIVE_MEGABYTES) {
                            continue
                        }

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                        val category = VideoCategoryClassifier.classify(folderName, "$folderName/")
                        val entity = VideoEntity(
                            id = "saf:${docUri.hashCode()}",
                            contentUri = docUri,
                            displayName = displayName,
                            relativePath = "$folderName/",
                            bucketName = folderName,
                            durationMs = 0L,
                            sizeBytes = sizeBytes,
                            mimeType = mimeType.ifBlank { "video/*" },
                            width = 0,
                            height = 0,
                            orientationDegrees = 0,
                            dateAddedEpochSec = lastModSec,
                            dateModifiedEpochSec = lastModSec,
                            volumeName = rawTreeUri,
                            sourceType = VideoEntity.SOURCE_SAF,
                            thumbnailCacheKey = "$docUri@$lastModSec",
                            categoryTag = category.name,
                        )

                        if (deduplicator.accept(entity)) {
                            buffer.add(entity)
                            if (buffer.size >= CHUNK_SIZE) {
                                onChunk(buffer.toList(), folderName)
                                buffer.clear()
                            }
                        }
                    }
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Log.w(TAG, "Skipping unreadable SAF subfolder '$folderName': ${err.message}")
            }
        }

        if (buffer.isNotEmpty()) {
            onChunk(buffer.toList(), rootLabel)
        }
    }

    private fun isVideoEntry(mimeType: String, displayName: String): Boolean {
        if (mimeType.startsWith("video/", ignoreCase = true)) return true
        val lower = displayName.lowercase()
        return VIDEO_EXTENSIONS.any { lower.endsWith(it) }
    }

    companion object {
        private const val TAG = "SafTreeScanner"
        private const val CHUNK_SIZE = 60
        private const val MAX_DEPTH = 5
        private val VIDEO_EXTENSIONS = listOf(".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".3gp", ".ts")
    }
}
