package com.vidglass.app.data.vault

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class VaultPinDigest(
    val hashBase64: String,
    val saltBase64: String,
)

/**
 * Cryptographic PIN verifier using standard PBKDF2WithHmacSHA256 with a 128-bit random salt and
 * constant-time comparison. Never stores or logs plaintext PINs.
 */
object VaultPinHasher {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }

    fun createDigest(pin: String, secureRandom: SecureRandom = SecureRandom()): VaultPinDigest {
        require(isValidPinFormat(pin)) { "PIN must be $MIN_PIN_LENGTH–$MAX_PIN_LENGTH digits." }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val hash = pbkdf2(pin, salt)
        return VaultPinDigest(
            hashBase64 = Base64.getEncoder().encodeToString(hash),
            saltBase64 = Base64.getEncoder().encodeToString(salt),
        )
    }

    fun verify(pin: String, expectedHashBase64: String?, saltBase64: String?): Boolean {
        if (pin.isEmpty() || expectedHashBase64.isNullOrBlank() || saltBase64.isNullOrBlank()) {
            return false
        }
        val expected = runCatching { Base64.getDecoder().decode(expectedHashBase64) }.getOrNull() ?: return false
        val salt = runCatching { Base64.getDecoder().decode(saltBase64) }.getOrNull() ?: return false
        val actual = pbkdf2(pin, salt)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
