package com.vidglass.app.data.local.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {

    @Query("SELECT COUNT(*) FROM videos")
    fun observeVideoCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM videos")
    fun observeTotalBytes(): Flow<Long>

    @Query(
        """
        SELECT bucketName AS name,
               COUNT(*) AS videoCount,
               COALESCE(SUM(sizeBytes), 0) AS totalBytes,
               MAX(CASE WHEN sourceType = 'SAF' THEN 1 ELSE 0 END) AS hasSaf
        FROM videos
        GROUP BY bucketName
        ORDER BY totalBytes DESC
        """,
    )
    fun observeFolderAggregates(): Flow<List<FolderAggregateRow>>

    @Query(
        """
        SELECT * FROM videos
        WHERE (:folderName IS NULL OR bucketName = :folderName)
          AND (:categoryTag IS NULL OR categoryTag = :categoryTag)
          AND (:favOnly = 0 OR isFavourite = 1)
          AND (:continueOnly = 0 OR lastPositionMs > 0)
          AND (:recentsOnly = 0 OR lastPlayedAtEpochMs > 0 OR dateAddedEpochSec >= :recentCutoffEpochSec)
          AND (:query = '' OR displayName LIKE '%' || :query || '%' OR bucketName LIKE '%' || :query || '%' OR relativePath LIKE '%' || :query || '%')
        ORDER BY
          CASE WHEN :sortMode = 'DATE' THEN dateModifiedEpochSec END DESC,
          CASE WHEN :sortMode = 'DURATION' THEN durationMs END DESC,
          CASE WHEN :sortMode = 'SIZE' THEN sizeBytes END DESC,
          CASE WHEN :sortMode = 'NAME' THEN LOWER(displayName) END ASC,
          dateModifiedEpochSec DESC
        """,
    )
    fun pagingFilteredVideos(
        folderName: String?,
        categoryTag: String?,
        favOnly: Int,
        continueOnly: Int,
        recentsOnly: Int,
        recentCutoffEpochSec: Long,
        query: String,
        sortMode: String,
    ): PagingSource<Int, VideoEntity>

    @Query(
        """
        SELECT * FROM videos
        WHERE (:folderName IS NULL OR bucketName = :folderName)
          AND (:categoryTag IS NULL OR categoryTag = :categoryTag)
          AND (:favOnly = 0 OR isFavourite = 1)
          AND (:continueOnly = 0 OR lastPositionMs > 0)
          AND (:recentsOnly = 0 OR lastPlayedAtEpochMs > 0 OR dateAddedEpochSec >= :recentCutoffEpochSec)
          AND (:query = '' OR displayName LIKE '%' || :query || '%' OR bucketName LIKE '%' || :query || '%' OR relativePath LIKE '%' || :query || '%')
        ORDER BY
          CASE WHEN :sortMode = 'DATE' THEN dateModifiedEpochSec END DESC,
          CASE WHEN :sortMode = 'DURATION' THEN durationMs END DESC,
          CASE WHEN :sortMode = 'SIZE' THEN sizeBytes END DESC,
          CASE WHEN :sortMode = 'NAME' THEN LOWER(displayName) END ASC,
          dateModifiedEpochSec DESC
        LIMIT :limit
        """,
    )
    suspend fun getFilteredSnapshot(
        folderName: String?,
        categoryTag: String?,
        favOnly: Int,
        continueOnly: Int,
        recentsOnly: Int,
        recentCutoffEpochSec: Long,
        query: String,
        sortMode: String,
        limit: Int = 250,
    ): List<VideoEntity>

    @Query("SELECT * FROM videos ORDER BY dateModifiedEpochSec DESC LIMIT :limit")
    fun observeRecentSnapshot(limit: Int = 200): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VideoEntity?

    @Query("SELECT id, isFavourite, lastPositionMs, lastPlayedAtEpochMs FROM videos WHERE id IN (:ids)")
    suspend fun getUserStatesByIds(ids: List<String>): List<VideoUserStateRow>

    @Query("SELECT id FROM videos WHERE sourceType IN ('MEDIASTORE', 'SAF')")
    suspend fun getAllScannedIds(): List<String>

    @Upsert
    suspend fun upsertAll(videos: List<VideoEntity>)

    @Transaction
    suspend fun upsertScannedChunkPreservingUserState(chunk: List<VideoEntity>) {
        if (chunk.isEmpty()) return
        val existingById = getUserStatesByIds(chunk.map { it.id }).associateBy { it.id }
        val merged = chunk.map { item ->
            val saved = existingById[item.id]
            if (saved != null) {
                item.copy(
                    isFavourite = saved.isFavourite,
                    lastPositionMs = saved.lastPositionMs,
                    lastPlayedAtEpochMs = saved.lastPlayedAtEpochMs,
                )
            } else {
                item
            }
        }
        upsertAll(merged)
    }

    @Query("DELETE FROM videos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM videos WHERE sourceType = 'MEDIASTORE'")
    suspend fun deleteAllMediaStoreEntries()

    @Query("DELETE FROM videos WHERE sourceType = 'SAF' AND volumeName = :treeUri")
    suspend fun deleteSafEntriesForTree(treeUri: String)

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playlist_video_cross_ref ref ON v.id = ref.videoId
        WHERE ref.playlistId = :playlistId
          AND (:query = '' OR v.displayName LIKE '%' || :query || '%' OR v.bucketName LIKE '%' || :query || '%' OR v.relativePath LIKE '%' || :query || '%')
        ORDER BY
          CASE WHEN :sortMode = 'DATE' THEN v.dateModifiedEpochSec END DESC,
          CASE WHEN :sortMode = 'DURATION' THEN v.durationMs END DESC,
          CASE WHEN :sortMode = 'SIZE' THEN v.sizeBytes END DESC,
          CASE WHEN :sortMode = 'NAME' THEN LOWER(v.displayName) END ASC,
          ref.addedAtEpochMs DESC
        """,
    )
    fun pagingPlaylistVideos(
        playlistId: String,
        query: String,
        sortMode: String,
    ): PagingSource<Int, VideoEntity>

    @Query(
        """
        SELECT v.* FROM videos v
        INNER JOIN playlist_video_cross_ref ref ON v.id = ref.videoId
        WHERE ref.playlistId = :playlistId
          AND (:query = '' OR v.displayName LIKE '%' || :query || '%' OR v.bucketName LIKE '%' || :query || '%' OR v.relativePath LIKE '%' || :query || '%')
        ORDER BY
          CASE WHEN :sortMode = 'DATE' THEN v.dateModifiedEpochSec END DESC,
          CASE WHEN :sortMode = 'DURATION' THEN v.durationMs END DESC,
          CASE WHEN :sortMode = 'SIZE' THEN v.sizeBytes END DESC,
          CASE WHEN :sortMode = 'NAME' THEN LOWER(v.displayName) END ASC,
          ref.addedAtEpochMs DESC
        LIMIT :limit
        """,
    )
    suspend fun getPlaylistSnapshot(
        playlistId: String,
        query: String,
        sortMode: String,
        limit: Int = 250,
    ): List<VideoEntity>

    @Query("UPDATE videos SET isFavourite = NOT isFavourite WHERE id = :id")
    suspend fun toggleFavourite(id: String)

    @Query("UPDATE videos SET isFavourite = :isFavourite WHERE id IN (:ids)")
    suspend fun setFavouritesBatch(ids: List<String>, isFavourite: Boolean)

    @Query("UPDATE videos SET lastPositionMs = :positionMs, lastPlayedAtEpochMs = :playedAtEpochMs WHERE id = :id")
    suspend fun updatePlaybackProgress(id: String, positionMs: Long, playedAtEpochMs: Long)
}
