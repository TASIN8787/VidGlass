package com.vidglass.app.data.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class VaultCryptoEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryTestKeyProvider : VaultKeyProvider {
        private var key: SecretKey? = null
        override fun getOrCreateMasterKey(): SecretKey {
            val existing = key
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance("AES").apply { init(256, SecureRandom()) }
            return gen.generateKey().also { key = it }
        }

        override fun deleteMasterKey() {
            key = null
        }
    }

    @Test
    fun encryptAndDecryptUtf8_roundTripAndTamperRejection() {
        val engine = VaultCryptoEngine(InMemoryTestKeyProvider())
        val secretTitle = "Private_Family_Clip_4K.mp4"

        val blob = engine.encryptUtf8(secretTitle)
        assertFalse("Encrypted title must not expose plaintext", blob.contains("Private_Family"))
        assertEquals(secretTitle, engine.decryptUtf8(blob))

        // Corrupt middle ciphertext byte -> must deterministically fail AES-GCM authentication
        val rawBytes = java.util.Base64.getDecoder().decode(blob)
        rawBytes[rawBytes.lastIndex] = (rawBytes[rawBytes.lastIndex].toInt() xor 0xFF).toByte()
        val tampered = java.util.Base64.getEncoder().encodeToString(rawBytes)
        var threw = false
        try {
            engine.decryptUtf8(tampered)
        } catch (_: GeneralSecurityException) {
            threw = true
        }
        assertTrue("Tampered metadata blob must fail AES-GCM authentication", threw)
    }

    @Test
    fun encryptAndDecryptMultiChunkStream_exactRoundTripAndRandomAccessSeek() {
        val engine = VaultCryptoEngine(
            keyProvider = InMemoryTestKeyProvider(),
            chunkSize = 16 * 1024, // 16 KiB chunks to exercise 4 chunks on 55 KiB payload
        )
        val original = ByteArray(55_123) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        val vaultFile = File(tempFolder.root, "clip_01.vgv")

        val encResult = engine.encryptStreamToFile(ByteArrayInputStream(original), vaultFile)
        assertEquals(original.size.toLong(), encResult.plaintextBytes)
        assertTrue(encResult.encryptedBytes > original.size.toLong())

        // Full stream decrypt matches byte-for-byte
        val decryptedOut = ByteArrayOutputStream()
        val written = engine.decryptFileToStream(vaultFile, decryptedOut)
        assertEquals(original.size.toLong(), written)
        assertArrayEquals(original, decryptedOut.toByteArray())

        // Cross-chunk random access range read (spans chunk 0 -> chunk 1 -> chunk 2)
        val rangeOffset = 15_000L
        val rangeLen = 20_000
        val slice = engine.readDecryptedRange(vaultFile, rangeOffset, rangeLen)
        assertArrayEquals(
            original.copyOfRange(rangeOffset.toInt(), rangeOffset.toInt() + rangeLen),
            slice,
        )

        // Near-EOF clamped read
        val tailOffset = 55_000L
        val tailSlice = engine.readDecryptedRange(vaultFile, tailOffset, 1000)
        assertArrayEquals(original.copyOfRange(55_000, 55_123), tailSlice)

        // Streaming decryption session (used by Media3 VaultDataSource) reads in 4 KiB steps
        val assembled = ByteArray(original.size)
        engine.openDecryptionSession(vaultFile).use { session ->
            var offset = 0
            while (offset < original.size) {
                val read = session.readAt(offset.toLong(), assembled, offset, 4096)
                assertTrue(read > 0)
                offset += read
            }
        }
        assertArrayEquals(original, assembled)
    }

    @Test
    fun emptyStream_encryptsAndAuthenticatesCleanly() {
        val engine = VaultCryptoEngine(InMemoryTestKeyProvider())
        val vaultFile = File(tempFolder.root, "empty.vgv")

        val encResult = engine.encryptStreamToFile(ByteArrayInputStream(ByteArray(0)), vaultFile)
        assertEquals(0L, encResult.plaintextBytes)

        val out = ByteArrayOutputStream()
        val written = engine.decryptFileToStream(vaultFile, out)
        assertEquals(0L, written)
        assertEquals(0, out.size())
    }

    @Test
    fun tamperedCiphertextBit_failsAuthentication() {
        val engine = VaultCryptoEngine(InMemoryTestKeyProvider(), chunkSize = 8 * 1024)
        val original = ByteArray(20_000) { (it % 251).toByte() }
        val vaultFile = File(tempFolder.root, "tamper.vgv")
        engine.encryptStreamToFile(ByteArrayInputStream(original), vaultFile)

        // Flip 1 bit deep inside chunk 1 ciphertext
        RandomAccessFile(vaultFile, "rw").use { raf ->
            val targetPos = raf.length() - 50L
            raf.seek(targetPos)
            val b = raf.read()
            raf.seek(targetPos)
            raf.write(b xor 0x01)
        }

        var threw = false
        try {
            engine.decryptFileToStream(vaultFile, ByteArrayOutputStream())
        } catch (_: GeneralSecurityException) {
            threw = true
        }
        assertTrue("Bit-flipped ciphertext must fail AES-GCM tag verification", threw)
    }

    @Test
    fun truncatedContainer_failsIntegrityValidation() {
        val engine = VaultCryptoEngine(InMemoryTestKeyProvider(), chunkSize = 8 * 1024)
        val original = ByteArray(18_000) { (it % 127).toByte() }
        val vaultFile = File(tempFolder.root, "trunc.vgv")
        engine.encryptStreamToFile(ByteArrayInputStream(original), vaultFile)

        RandomAccessFile(vaultFile, "rw").use { raf ->
            raf.setLength(raf.length() - 4L)
        }

        var threw = false
        try {
            engine.inspectHeader(vaultFile)
        } catch (_: GeneralSecurityException) {
            threw = true
        }
        assertTrue("Truncated container must fail integrity validation", threw)
    }
}
