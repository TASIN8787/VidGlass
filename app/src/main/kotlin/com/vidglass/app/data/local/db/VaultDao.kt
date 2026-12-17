package com.vidglass.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {

    @Query("SELECT COUNT(*) FROM vault_items")
    fun observeCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(encryptedSizeBytes), 0) FROM vault_items")
    fun observeTotalEncryptedBytes(): Flow<Long>

    @Query("SELECT * FROM vault_items ORDER BY importedAtEpochMs DESC")
    fun observeAllItems(): Flow<List<VaultEntity>>

    @Query("SELECT * FROM vault_items ORDER BY importedAtEpochMs DESC")
    suspend fun getAllItemsSnapshot(): List<VaultEntity>

    @Query("SELECT * FROM vault_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VaultEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: VaultEntity)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM vault_items")
    suspend fun deleteAll()
}
