package com.vidglass.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StreamHistoryDao {

    @Query("SELECT * FROM stream_history ORDER BY isFavourite DESC, lastPlayedEpochMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<StreamHistoryEntity>>

    @Query("SELECT * FROM stream_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): StreamHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StreamHistoryEntity)

    @Query("UPDATE stream_history SET isFavourite = CASE WHEN isFavourite = 1 THEN 0 ELSE 1 END WHERE id = :id")
    suspend fun toggleFavourite(id: String)

    @Query("DELETE FROM stream_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM stream_history")
    suspend fun clearAll()
}
