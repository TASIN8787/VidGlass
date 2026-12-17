package com.vidglass.app.data.scanner

import com.vidglass.app.data.local.db.VideoEntity
import java.util.Locale

/**
 * Prevents duplicate index records when multiple storage volume queries or an overlapping
 * Storage Access Framework (SAF) directory expose the exact same video file.
 */
class MediaRecordDeduplicator {
    private val seenIds = HashSet<String>()
    private val seenContentUris = HashSet<String>()
    private val seenMediaStoreFingerprints = HashSet<String>()

    fun accept(entity: VideoEntity): Boolean {
        if (entity.id in seenIds) return false
        if (entity.contentUri in seenContentUris) return false

        val fingerprint = fingerprintFor(entity.displayName, entity.sizeBytes)
        if (entity.sourceType == VideoEntity.SOURCE_SAF && fingerprint != null) {
            if (seenMediaStoreFingerprints.contains(fingerprint)) {
                return false
            }
        }

        seenIds.add(entity.id)
        seenContentUris.add(entity.contentUri)
        if (entity.sourceType == VideoEntity.SOURCE_MEDIASTORE && fingerprint != null) {
            seenMediaStoreFingerprints.add(fingerprint)
        }
        return true
    }

    fun snapshotSeenIds(): Set<String> = HashSet(seenIds)

    private fun fingerprintFor(displayName: String, sizeBytes: Long): String? {
        val cleanName = displayName.trim().lowercase(Locale.US)
        if (cleanName.isEmpty() || sizeBytes <= 0L) return null
        return "$cleanName::$sizeBytes"
    }
}
