package com.vidglass.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "stream_history",
    indices = [
        Index(value = ["lastPlayedEpochMs"]),
        Index(value = ["isFavourite"]),
    ],
)
data class StreamHistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    /** Sanitized URL safe for persistence (credentials and sensitive query parameters stripped). */
    val safeUrl: String,
    val displayUrl: String,
    val protocol: String,
    val lastPlayedEpochMs: Long,
    val isFavourite: Boolean = false,
)
