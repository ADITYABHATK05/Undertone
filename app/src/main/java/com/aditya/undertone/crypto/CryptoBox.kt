package com.aditya.undertone.crypto

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM with a PBKDF2-HMAC-SHA256 passphrase-derived key. No Android imports.
 *
 * Output layout: version(1) | iterations(4, big-endian) | salt(16) | iv(12) | ciphertext+tag(16).
 * The iteration count is stored so it can be raised later without breaking old data.
 */
object CryptoBox {
    const val DEFAULT_ITERATIONS = 600_000
    private const val VERSION: Byte = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val HEADER_LEN = 1 + 4 + SALT_LEN + IV_LEN

    /** Bytes added to the plaintext by [encrypt] (header + GCM tag). */
    const val OVERHEAD_BYTES = HEADER_LEN + TAG_BITS / 8
    private const val MAX_ITERATIONS = 10_000_000
    private val random = SecureRandom()

    class DecryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun encrypt(plaintext: ByteArray, passphrase: CharArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        require(iterations > 0) { "iterations must be positive" }
        val salt = ByteArray(SALT_LEN).also(random::nextBytes)
        val iv = ByteArray(IV_LEN).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(byteArrayOf(VERSION))
        val ct = cipher.doFinal(plaintext)

        val out = ByteArray(HEADER_LEN + ct.size)
        out[0] = VERSION
        out[1] = (iterations ushr 24).toByte()
        out[2] = (iterations ushr 16).toByte()
        out[3] = (iterations ushr 8).toByte()
        out[4] = iterations.toByte()
        salt.copyInto(out, 5)
        iv.copyInto(out, 5 + SALT_LEN)
        ct.copyInto(out, HEADER_LEN)
        return out
    }

    /** Throws [DecryptionException] on wrong passphrase, tampering, or malformed input. */
    fun decrypt(blob: ByteArray, passphrase: CharArray): ByteArray {
        if (blob.size < HEADER_LEN + TAG_BITS / 8) throw DecryptionException("Data too short")
        if (blob[0] != VERSION) throw DecryptionException("Unsupported format version")
        val iterations = ((blob[1].toInt() and 0xFF) shl 24) or ((blob[2].toInt() and 0xFF) shl 16) or
            ((blob[3].toInt() and 0xFF) shl 8) or (blob[4].toInt() and 0xFF)
        if (iterations !in 1..MAX_ITERATIONS) throw DecryptionException("Invalid iteration count")
        val salt = blob.copyOfRange(5, 5 + SALT_LEN)
        val iv = blob.copyOfRange(5 + SALT_LEN, HEADER_LEN)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(byteArrayOf(VERSION))
            cipher.doFinal(blob, HEADER_LEN, blob.size - HEADER_LEN)
        } catch (e: AEADBadTagException) {
            throw DecryptionException("Wrong passphrase or corrupted data", e)
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
