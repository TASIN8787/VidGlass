package com.vidglass.app.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Encrypted Private Vault item record.
 * Stored strictly isolated from the public `videos` table; titles are stored AES-256-GCM encrypted
 * and media bytes live only as `.vgv` encrypted blobs inside `filesDir/vault/`.
 */
@Entity(tableName = "vault_items")
data class VaultEntity(
    @PrimaryKey val id: String,
    val encryptedTitleBlob: String,
    val encryptedFileName: String,
    val durationMs: Long,
    val plaintextSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val importedAtEpochMs: Long,
)
