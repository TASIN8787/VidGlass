package com.vidglass.app.data.local.db

import com.vidglass.app.domain.model.FolderSummary
import com.vidglass.app.domain.model.VideoCategory
import com.vidglass.app.domain.model.VideoItem
import kotlin.math.abs

fun VideoEntity.toDomain(): VideoItem = VideoItem(
    id = id,
    contentUri = contentUri,
    title = displayName,
    folderName = bucketName.ifBlank { "Storage" },
    relativePath = relativePath,
    durationMs = durationMs.coerceAtLeast(0L),
    sizeBytes = sizeBytes.coerceAtLeast(0L),
    width = width.coerceAtLeast(0),
    height = height.coerceAtLeast(0),
    mimeType = mimeType.ifBlank { "video/*" },
    dateModifiedEpochSec = dateModifiedEpochSec,
    volumeName = volumeName,
    isFavourite = isFavourite,
    lastPositionMs = lastPositionMs.coerceAtLeast(0L),
    lastPlayedAtEpochMs = lastPlayedAtEpochMs.coerceAtLeast(0L),
    categoryHint = VideoCategory.entries.firstOrNull { it.name == categoryTag } ?: VideoCategory.All,
    accentSeed = abs(id.hashCode()) % 6 + 1,
    thumbnailCacheKey = thumbnailCacheKey.ifBlank { "$contentUri@$dateModifiedEpochSec" },
)

fun FolderAggregateRow.toDomain(): FolderSummary = FolderSummary(
    id = name.lowercase().replace(" ", "_"),
    name = name.ifBlank { "Storage" },
    videoCount = videoCount,
    totalBytes = totalBytes.coerceAtLeast(0L),
    isSafFolder = hasSaf == 1,
)
