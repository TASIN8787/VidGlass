package com.vidglass.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.vidglass.app.data.vault.VaultCryptoEngine
import java.io.File
import java.io.IOException

/**
 * Custom Media3 [DataSource] that streams AES-256-GCM decrypted chunks directly from an encrypted
 * `.vgv` Private Vault container (`vidglass-vault://item/<fileName>`) into ExoPlayer memory.
 *
 * Security & performance guarantees:
 * - Zero plaintext temporary files are ever created on disk.
 * - Unwraps the per-file DEK via Android Keystore ONCE per [open] and caches only the active
 *   64 KiB chunk in memory (wiped on [close]), enabling smooth real-time playback and seeking.
 * - Refuses reads immediately if [isVaultUnlocked] becomes false (e.g., vault auto-locked).
 */
@OptIn(UnstableApi::class)
class VaultDataSource(
    private val cryptoEngine: VaultCryptoEngine,
    private val vaultRootDirProvider: () -> File,
    private val isVaultUnlocked: () -> Boolean,
) : BaseDataSource(/* isNetwork = */ false) {

    private var currentUri: Uri? = null
    private var session: VaultCryptoEngine.VaultDecryptionSession? = null
    private var readPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        if (!isVaultUnlocked()) {
            throw IOException("Private Vault is locked. Unlock Private Vault to play encrypted videos.")
        }
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        val fileName = uri.lastPathSegment?.takeIf { it.endsWith(".vgv") }
            ?: throw IOException("Invalid Private Vault media URI.")

        // Guard against path traversal: resolve strictly inside app-private filesDir/vault
        val canonicalRoot = vaultRootDirProvider().canonicalFile
        val targetFile = File(canonicalRoot, fileName).canonicalFile
        if (targetFile.parentFile != canonicalRoot || !targetFile.exists()) {
            throw IOException("Encrypted vault item is missing or inaccessible.")
        }

        val activeSession = try {
            cryptoEngine.openDecryptionSession(targetFile)
        } catch (e: Exception) {
            throw IOException("Encrypted vault file failed integrity verification.", e)
        }

        val startPosition = dataSpec.position
        val plaintextLength = activeSession.header.plaintextLength
        if (startPosition > plaintextLength) {
            activeSession.close()
            throw IOException("Requested seek position exceeds encrypted media length.")
        }

        val available = plaintextLength - startPosition
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, available)
        } else {
            available
        }
        readPosition = startPosition
        currentUri = uri
        session = activeSession
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        if (!isVaultUnlocked()) {
            throw IOException("Private Vault locked during playback.")
        }
        val activeSession = session ?: return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val bytesRead = try {
            activeSession.readAt(readPosition, buffer, offset, toRead)
        } catch (e: Exception) {
            throw IOException("Vault chunk decryption failed.", e)
        }
        if (bytesRead <= 0) return C.RESULT_END_OF_INPUT
        readPosition += bytesRead.toLong()
        bytesRemaining -= bytesRead.toLong()
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        session?.close()
        session = null
        readPosition = 0L
        bytesRemaining = 0L
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(
        private val cryptoEngine: VaultCryptoEngine,
        private val vaultRootDirProvider: () -> File,
        private val isVaultUnlocked: () -> Boolean,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            VaultDataSource(cryptoEngine, vaultRootDirProvider, isVaultUnlocked)
    }

    companion object {
        const val SCHEME = "vidglass-vault"

        fun buildUri(encryptedFileName: String): String = "$SCHEME://item/$encryptedFileName"
    }
}
