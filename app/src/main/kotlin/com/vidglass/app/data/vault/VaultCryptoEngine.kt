package com.vidglass.app.data.vault

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class VaultEncryptedFileResult(
    val plaintextBytes: Long,
    val encryptedBytes: Long,
)

data class VaultContainerHeader(
    val chunkSize: Int,
    val kekIv: ByteArray,
    val wrappedDek: ByteArray,
    val baseNonce: ByteArray,
    val plaintextLength: Long,
    val headerSizeBytes: Int,
) {
    val chunkCount: Long
        get() = if (plaintextLength == 0L) 1L else ((plaintextLength - 1L) / chunkSize.toLong()) + 1L

    fun expectedEncryptedFileSize(): Long =
        headerSizeBytes.toLong() + plaintextLength + (chunkCount * GCM_TAG_LENGTH_BYTES.toLong())

    companion object {
        const val GCM_TAG_LENGTH_BYTES = 16
    }
}

/**
 * Standard AES-256-GCM envelope encryption engine for VidGlass Private Vault.
 *
 * - Uses Android Keystore KEK (`AES/GCM/NoPadding`, hardware-randomized IV) to wrap a fresh
 *   random 256-bit Data Encryption Key (DEK) per imported video and to encrypt vault filenames.
 * - Streams video bytes in authenticated 64 KiB AES-256-GCM chunks (`VGV1` container format) so
 *   large videos encrypt with O(1) memory and support O(1) random-access range decryption without
 *   ever writing plaintext temporary files to disk.
 */
class VaultCryptoEngine(
    private val keyProvider: VaultKeyProvider,
    private val chunkSize: Int = DEFAULT_CHUNK_SIZE,
    private val secureRandom: SecureRandom = SecureRandom(),
) {

    fun encryptUtf8(plaintext: String): String {
        val masterKey = keyProvider.getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

        val out = ByteArrayOutputStream(1 + iv.size + ciphertext.size)
        out.write(iv.size)
        out.write(iv)
        out.write(ciphertext)
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun decryptUtf8(encodedBlob: String): String {
        val raw = Base64.getDecoder().decode(encodedBlob)
        if (raw.size < 1 + GCM_IV_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES) {
            throw GeneralSecurityException("Corrupted encrypted metadata payload.")
        }
        val ivLen = raw[0].toInt() and 0xFF
        if (ivLen != GCM_IV_LENGTH_BYTES || raw.size <= 1 + ivLen + GCM_TAG_LENGTH_BYTES) {
            throw GeneralSecurityException("Invalid metadata IV length.")
        }
        val iv = raw.copyOfRange(1, 1 + ivLen)
        val ciphertext = raw.copyOfRange(1 + ivLen, raw.size)
        val masterKey = keyProvider.getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val plain = cipher.doFinal(ciphertext)
        return String(plain, StandardCharsets.UTF_8)
    }

    /**
     * Encrypts [input] into [destinationFile] in authenticated 64 KiB chunks.
     * Cleans up partial output on failure; never modifies the caller's source stream/file.
     */
    fun encryptStreamToFile(
        input: InputStream,
        destinationFile: File,
    ): VaultEncryptedFileResult {
        val parent = destinationFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }

        val dek = generatePerFileDek()
        val dekBytes = dek.encoded
        try {
            val masterKey = keyProvider.getOrCreateMasterKey()
            val wrapCipher = Cipher.getInstance(TRANSFORMATION)
            wrapCipher.init(Cipher.ENCRYPT_MODE, masterKey)
            val kekIv = wrapCipher.iv
            val wrappedDek = wrapCipher.doFinal(dekBytes)

            val baseNonce = ByteArray(BASE_NONCE_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            val plaintextLengthOffset: Long

            var totalPlaintext = 0L
            FileOutputStream(destinationFile).use { fos ->
                val dos = DataOutputStream(fos)
                dos.write(MAGIC)
                dos.writeByte(FORMAT_VERSION)
                dos.writeInt(chunkSize)
                dos.write(kekIv)
                dos.writeShort(wrappedDek.size)
                dos.write(wrappedDek)
                dos.write(baseNonce)
                dos.flush()
                plaintextLengthOffset = fos.channel.position()
                dos.writeLong(0L) // Patched after stream EOF

                val readBuffer = ByteArray(chunkSize)
                val nextBuffer = ByteArray(chunkSize)
                var currentLen = readFullyUpTo(input, readBuffer)
                var chunkIndex = 0

                if (currentLen == 0) {
                    // Empty stream: write one authenticated final empty chunk
                    val encryptedEmpty = encryptChunk(dek, baseNonce, chunkIndex = 0, isFinal = true, data = ByteArray(0), length = 0)
                    dos.write(encryptedEmpty)
                } else {
                    while (currentLen > 0) {
                        val nextLen = readFullyUpTo(input, nextBuffer)
                        val isFinal = nextLen == 0
                        val encryptedChunk = encryptChunk(
                            dek = dek,
                            baseNonce = baseNonce,
                            chunkIndex = chunkIndex,
                            isFinal = isFinal,
                            data = readBuffer,
                            length = currentLen,
                        )
                        dos.write(encryptedChunk)
                        totalPlaintext += currentLen.toLong()
                        chunkIndex++

                        if (nextLen > 0) {
                            System.arraycopy(nextBuffer, 0, readBuffer, 0, nextLen)
                        }
                        currentLen = nextLen
                    }
                }
                dos.flush()
                fos.fd.sync()
            }

            // Patch exact plaintext byte length into header
            RandomAccessFile(destinationFile, "rw").use { raf ->
                raf.seek(plaintextLengthOffset)
                raf.writeLong(totalPlaintext)
                raf.fd.sync()
            }

            return VaultEncryptedFileResult(
                plaintextBytes = totalPlaintext,
                encryptedBytes = destinationFile.length(),
            )
        } catch (t: Throwable) {
            runCatching { destinationFile.delete() }
            throw t
        } finally {
            Arrays.fill(dekBytes, 0.toByte())
        }
    }

    /**
     * Decrypts the entire encrypted container [encryptedFile] to [output], authenticating every
     * chunk and verifying exact container size against truncation or appended bytes.
     */
    fun decryptFileToStream(
        encryptedFile: File,
        output: OutputStream,
    ): Long {
        RandomAccessFile(encryptedFile, "r").use { raf ->
            val header = readAndValidateHeader(raf, encryptedFile.length())
            val dekBytes = unwrapDek(header)
            try {
                val dek = SecretKeySpec(dekBytes, "AES")
                var totalWritten = 0L
                val totalChunks = header.chunkCount
                for (chunkIdx in 0L until totalChunks) {
                    val plainChunk = readAndDecryptChunk(raf, header, dek, chunkIdx)
                    output.write(plainChunk)
                    totalWritten += plainChunk.size.toLong()
                }
                output.flush()
                return totalWritten
            } finally {
                Arrays.fill(dekBytes, 0.toByte())
            }
        }
    }

    /**
     * Reads and authenticates an arbitrary decrypted byte range `[offset, offset + length)` directly
     * from [encryptedFile] in memory — enables zero-temp-file Media3 seeking playback.
     */
    fun readDecryptedRange(
        encryptedFile: File,
        offset: Long,
        length: Int,
    ): ByteArray {
        if (offset < 0L || length <= 0) return ByteArray(0)
        RandomAccessFile(encryptedFile, "r").use { raf ->
            val header = readAndValidateHeader(raf, encryptedFile.length())
            if (offset >= header.plaintextLength) return ByteArray(0)

            val bytesToRead = minOf(length.toLong(), header.plaintextLength - offset).toInt()
            val result = ByteArray(bytesToRead)
            val dekBytes = unwrapDek(header)
            try {
                val dek = SecretKeySpec(dekBytes, "AES")
                var remaining = bytesToRead
                var resultPos = 0
                var currentPlainOffset = offset

                while (remaining > 0) {
                    val chunkIdx = currentPlainOffset / header.chunkSize.toLong()
                    val offsetInChunk = (currentPlainOffset % header.chunkSize.toLong()).toInt()
                    val plainChunk = readAndDecryptChunk(raf, header, dek, chunkIdx)
                    val copyLen = minOf(remaining, plainChunk.size - offsetInChunk)
                    System.arraycopy(plainChunk, offsetInChunk, result, resultPos, copyLen)
                    resultPos += copyLen
                    remaining -= copyLen
                    currentPlainOffset += copyLen.toLong()
                }
                return result
            } finally {
                Arrays.fill(dekBytes, 0.toByte())
            }
        }
    }

    fun inspectHeader(encryptedFile: File): VaultContainerHeader {
        RandomAccessFile(encryptedFile, "r").use { raf ->
            return readAndValidateHeader(raf, encryptedFile.length())
        }
    }

    /**
     * Opens a streaming random-access decryption session for [encryptedFile].
     * Unwraps the per-file DEK via Android Keystore ONCE on open and caches the most recently
     * decrypted 64 KiB chunk in memory so ExoPlayer's small sequential reads run at full native
     * speed with zero plaintext temporary files and immediate memory zeroization on [close].
     */
    fun openDecryptionSession(encryptedFile: File): VaultDecryptionSession {
        val raf = RandomAccessFile(encryptedFile, "r")
        var dekBytes: ByteArray? = null
        return try {
            val header = readAndValidateHeader(raf, encryptedFile.length())
            val unwrapped = unwrapDek(header)
            dekBytes = unwrapped
            VaultDecryptionSession(
                raf = raf,
                header = header,
                dekBytes = unwrapped,
                readChunk = { r, h, key, idx -> readAndDecryptChunk(r, h, key, idx) },
            )
        } catch (t: Throwable) {
            dekBytes?.let { Arrays.fill(it, 0.toByte()) }
            runCatching { raf.close() }
            throw t
        }
    }

    inner class VaultDecryptionSession internal constructor(
        private val raf: RandomAccessFile,
        val header: VaultContainerHeader,
        private val dekBytes: ByteArray,
        private val readChunk: (RandomAccessFile, VaultContainerHeader, SecretKey, Long) -> ByteArray,
    ) : AutoCloseable {
        private val dek: SecretKey = SecretKeySpec(dekBytes, "AES")
        private var cachedChunkIndex: Long = -1L
        private var cachedChunkBytes: ByteArray? = null
        private var closed: Boolean = false

        fun readAt(offset: Long, destination: ByteArray, destOffset: Int, length: Int): Int {
            check(!closed) { "Vault decryption session is already closed." }
            if (length <= 0 || offset < 0L || offset >= header.plaintextLength) return 0
            val bytesToRead = minOf(length.toLong(), header.plaintextLength - offset).toInt()
            var remaining = bytesToRead
            var outPos = destOffset
            var currentPos = offset

            while (remaining > 0) {
                val chunkIdx = currentPos / header.chunkSize.toLong()
                val offsetInChunk = (currentPos % header.chunkSize.toLong()).toInt()
                val plainChunk = if (chunkIdx == cachedChunkIndex && cachedChunkBytes != null) {
                    cachedChunkBytes!!
                } else {
                    cachedChunkBytes?.let { Arrays.fill(it, 0.toByte()) }
                    readChunk(raf, header, dek, chunkIdx).also {
                        cachedChunkIndex = chunkIdx
                        cachedChunkBytes = it
                    }
                }
                val copyLen = minOf(remaining, plainChunk.size - offsetInChunk)
                System.arraycopy(plainChunk, offsetInChunk, destination, outPos, copyLen)
                outPos += copyLen
                remaining -= copyLen
                currentPos += copyLen.toLong()
            }
            return bytesToRead
        }

        override fun close() {
            if (closed) return
            closed = true
            cachedChunkBytes?.let { Arrays.fill(it, 0.toByte()) }
            cachedChunkBytes = null
            cachedChunkIndex = -1L
            Arrays.fill(dekBytes, 0.toByte())
            runCatching { raf.close() }
        }
    }

    private fun readAndValidateHeader(raf: RandomAccessFile, actualFileLength: Long): VaultContainerHeader {
        if (actualFileLength < MIN_HEADER_SIZE_BYTES + GCM_TAG_LENGTH_BYTES) {
            throw GeneralSecurityException("Encrypted vault file is truncated.")
        }
        raf.seek(0L)
        val magic = ByteArray(4)
        raf.readFully(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw GeneralSecurityException("Invalid vault container magic header.")
        }
        val version = raf.readByte().toInt()
        if (version != FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported vault container version: $version")
        }
        val storedChunkSize = raf.readInt()
        if (storedChunkSize < 1024 || storedChunkSize > 4 * 1024 * 1024) {
            throw GeneralSecurityException("Invalid vault chunk size: $storedChunkSize")
        }
        val kekIv = ByteArray(GCM_IV_LENGTH_BYTES)
        raf.readFully(kekIv)
        val wrappedLen = raf.readUnsignedShort()
        if (wrappedLen <= GCM_TAG_LENGTH_BYTES || wrappedLen > 256) {
            throw GeneralSecurityException("Invalid wrapped key length: $wrappedLen")
        }
        val wrappedDek = ByteArray(wrappedLen)
        raf.readFully(wrappedDek)
        val baseNonce = ByteArray(BASE_NONCE_LENGTH_BYTES)
        raf.readFully(baseNonce)
        val plaintextLength = raf.readLong()
        if (plaintextLength < 0L) {
            throw GeneralSecurityException("Invalid negative plaintext length.")
        }
        val headerSize = raf.filePointer.toInt()
        val header = VaultContainerHeader(
            chunkSize = storedChunkSize,
            kekIv = kekIv,
            wrappedDek = wrappedDek,
            baseNonce = baseNonce,
            plaintextLength = plaintextLength,
            headerSizeBytes = headerSize,
        )
        if (actualFileLength != header.expectedEncryptedFileSize()) {
            throw GeneralSecurityException(
                "Vault container integrity mismatch (expected ${header.expectedEncryptedFileSize()} bytes, found $actualFileLength).",
            )
        }
        return header
    }

    private fun unwrapDek(header: VaultContainerHeader): ByteArray {
        val masterKey = keyProvider.getOrCreateMasterKey()
        val unwrapCipher = Cipher.getInstance(TRANSFORMATION)
        unwrapCipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, header.kekIv))
        return unwrapCipher.doFinal(header.wrappedDek)
    }

    private fun encryptChunk(
        dek: SecretKey,
        baseNonce: ByteArray,
        chunkIndex: Int,
        isFinal: Boolean,
        data: ByteArray,
        length: Int,
    ): ByteArray {
        val iv = deriveChunkIv(baseNonce, chunkIndex)
        val aad = buildChunkAad(chunkIndex, isFinal)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, dek, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(data, 0, length)
    }

    private fun readAndDecryptChunk(
        raf: RandomAccessFile,
        header: VaultContainerHeader,
        dek: SecretKey,
        chunkIndex: Long,
    ): ByteArray {
        val chunkStride = header.chunkSize.toLong() + GCM_TAG_LENGTH_BYTES.toLong()
        val fileOffset = header.headerSizeBytes.toLong() + (chunkIndex * chunkStride)
        val isFinal = chunkIndex == header.chunkCount - 1L
        val expectedPlainLen = if (header.plaintextLength == 0L) {
            0
        } else if (isFinal) {
            val rem = (header.plaintextLength % header.chunkSize.toLong()).toInt()
            if (rem == 0) header.chunkSize else rem
        } else {
            header.chunkSize
        }
        val cipherLen = expectedPlainLen + GCM_TAG_LENGTH_BYTES
        val cipherBytes = ByteArray(cipherLen)
        raf.seek(fileOffset)
        raf.readFully(cipherBytes)

        val iv = deriveChunkIv(header.baseNonce, chunkIndex.toInt())
        val aad = buildChunkAad(chunkIndex.toInt(), isFinal)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, dek, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherBytes)
    }

    private fun deriveChunkIv(baseNonce: ByteArray, chunkIndex: Int): ByteArray =
        ByteBuffer.allocate(GCM_IV_LENGTH_BYTES)
            .put(baseNonce)
            .putInt(chunkIndex)
            .array()

    private fun buildChunkAad(chunkIndex: Int, isFinal: Boolean): ByteArray =
        ByteBuffer.allocate(4 + 1 + 4 + 1)
            .put(MAGIC)
            .put(FORMAT_VERSION.toByte())
            .putInt(chunkIndex)
            .put(if (isFinal) 1.toByte() else 0.toByte())
            .array()

    private fun generatePerFileDek(): SecretKey {
        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(256, secureRandom)
        return keyGen.generateKey()
    }

    private fun readFullyUpTo(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    companion object {
        private val MAGIC = byteArrayOf('V'.code.toByte(), 'G'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
        private const val FORMAT_VERSION = 1
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val BASE_NONCE_LENGTH_BYTES = 8
        private const val GCM_TAG_LENGTH_BYTES = 16
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val MIN_HEADER_SIZE_BYTES = 4 + 1 + 4 + 12 + 2 + 16 + 8 + 8
        const val DEFAULT_CHUNK_SIZE = 64 * 1024 // 64 KiB
    }
}
