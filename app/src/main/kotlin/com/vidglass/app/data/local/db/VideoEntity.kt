package com.vidglass.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "videos",
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["bucketName"]),
        Index(value = ["categoryTag"]),
        Index(value = ["dateModifiedEpochSec"]),
        Index(value = ["sourceType"]),
    ],
)
data class VideoEntity(
    @PrimaryKey val id: String,
    val contentUri: String,
    val displayName: String,
    val relativePath: String,
    val bucketName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val orientationDegrees: Int,
    val dateAddedEpochSec: Long,
    val dateModifiedEpochSec: Long,
    val volumeName: String,
    val sourceType: String,
    val thumbnailCacheKey: String = "",
    val categoryTag: String = "All",
    val isFavourite: Boolean = false,
    val lastPositionMs: Long = 0L,
    val lastPlayedAtEpochMs: Long = 0L,
) {
    companion object {
        const val SOURCE_MEDIASTORE = "MEDIASTORE"
        const val SOURCE_SAF = "SAF"
        const val SOURCE_PICKER = "PICKER"
    }
}

data class VideoUserStateRow(
    val id: String,
    val isFavourite: Boolean,
    val lastPositionMs: Long,
    val lastPlayedAtEpochMs: Long,
)

data class FolderAggregateRow(
    val name: String,
    val videoCount: Int,
    val totalBytes: Long,
    val hasSaf: Int,
)
