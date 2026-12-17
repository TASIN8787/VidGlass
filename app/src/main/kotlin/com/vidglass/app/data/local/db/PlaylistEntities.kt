package com.vidglass.app.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "playlist_video_cross_ref",
    primaryKeys = ["playlistId", "videoId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["videoId"]),
    ],
)
data class PlaylistVideoCrossRef(
    val playlistId: String,
    val videoId: String,
    val addedAtEpochMs: Long,
)

data class PlaylistSummaryRow(
    val id: String,
    val name: String,
    val createdAtEpochMs: Long,
    val videoCount: Int,
)
