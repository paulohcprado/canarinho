package org.canarinho.voice.ml

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based authenticated encryption for exporting and importing the local
 * Canarinho adaptive ML database (.canarinhodb).
 *
 * Format:
 * [4 bytes magic "CNRN"] [1 byte version = 1] [16 bytes PBKDF2 salt] [12 bytes GCM IV] [ciphertext + 16-byte GCM tag]
 */
object AdaptiveCrypto {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'N'.code.toByte(), 'R'.code.toByte(), 'N'.code.toByte())
    private const val FORMAT_VERSION: Byte = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 100_000
    private const val HEADER_LEN = 4 + 1 + SALT_LEN + IV_LEN

    const val MIN_PASSWORD_LENGTH = 4

    fun encrypt(plainBytes: ByteArray, password: String): ByteArray {
        require(password.length >= MIN_PASSWORD_LENGTH) {
            "Password must have at least $MIN_PASSWORD_LENGTH characters."
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC + byteArrayOf(FORMAT_VERSION))
        val ciphertext = cipher.doFinal(plainBytes)

        val out = ByteBuffer.allocate(HEADER_LEN + ciphertext.size)
        out.put(MAGIC)
        out.put(FORMAT_VERSION)
        out.put(salt)
        out.put(iv)
        out.put(ciphertext)
        return out.array()
    }

    @Throws(GeneralSecurityException::class, IllegalArgumentException::class)
    fun decrypt(encryptedBytes: ByteArray, password: String): ByteArray {
        require(password.isNotEmpty()) { "Password must not be empty." }
        if (encryptedBytes.size <= HEADER_LEN + 16) {
            throw IllegalArgumentException("Invalid or truncated backup file.")
        }
        val buf = ByteBuffer.wrap(encryptedBytes)
        val magic = ByteArray(4)
        buf.get(magic)
        if (!magic.contentEquals(MAGIC)) {
            throw IllegalArgumentException("Unrecognized backup file format.")
        }
        val version = buf.get()
        if (version != FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported backup format version: $version")
        }
        val salt = ByteArray(SALT_LEN)
        val iv = ByteArray(IV_LEN)
        buf.get(salt)
        buf.get(iv)
        val ciphertext = ByteArray(buf.remaining())
        buf.get(ciphertext)

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(MAGIC + byteArrayOf(version))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            return SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
