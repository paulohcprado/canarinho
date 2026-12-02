package org.canarinho.voice.ml

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class AdaptiveCryptoTest {

    @Test
    fun encryptAndDecrypt_roundTripUtf8Payload_succeeds() {
        val payload = """{"corrections":[{"s":"guitrao","t":"GitHub","l":"pt","h":12}],"note":"Acentuação & Español 🐤"}"""
            .toByteArray(Charsets.UTF_8)
        val encrypted = AdaptiveCrypto.encrypt(payload, "SenhaForte123")
        val decrypted = AdaptiveCrypto.decrypt(encrypted, "SenhaForte123")
        assertArrayEquals(payload, decrypted)
    }

    @Test
    fun encrypt_samePlaintextAndPassword_usesRandomSaltAndIv() {
        val payload = "canarinho-privacy-by-design".toByteArray(Charsets.UTF_8)
        val c1 = AdaptiveCrypto.encrypt(payload, "pass1234")
        val c2 = AdaptiveCrypto.encrypt(payload, "pass1234")
        assertFalse("Ciphertexts must differ due to random salt and IV", c1.contentEquals(c2))
        assertArrayEquals(payload, AdaptiveCrypto.decrypt(c1, "pass1234"))
        assertArrayEquals(payload, AdaptiveCrypto.decrypt(c2, "pass1234"))
    }

    @Test(expected = GeneralSecurityException::class)
    fun decrypt_withWrongPassword_throwsSecurityException() {
        val encrypted = AdaptiveCrypto.encrypt("secret".toByteArray(Charsets.UTF_8), "correct-pass")
        AdaptiveCrypto.decrypt(encrypted, "wrong-pass")
    }

    @Test(expected = GeneralSecurityException::class)
    fun decrypt_withTamperedCiphertext_failsGcmAuthentication() {
        val encrypted = AdaptiveCrypto.encrypt("sensitive-local-db".toByteArray(Charsets.UTF_8), "myPass99")
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 0xFF).toByte()
        AdaptiveCrypto.decrypt(encrypted, "myPass99")
    }

    @Test(expected = IllegalArgumentException::class)
    fun encrypt_withTooShortPassword_rejected() {
        AdaptiveCrypto.encrypt("abc".toByteArray(Charsets.UTF_8), "123")
    }

    @Test(expected = IllegalArgumentException::class)
    fun decrypt_withInvalidMagicHeader_rejected() {
        val bogus = ByteArray(64) { 0x42 }
        AdaptiveCrypto.decrypt(bogus, "pass1234")
    }

    @Test
    fun decrypt_preservesBinaryHeaderFormat() {
        val encrypted = AdaptiveCrypto.encrypt("ok".toByteArray(Charsets.UTF_8), "abcd")
        assertTrue(encrypted.size > 4 + 1 + 16 + 12 + 16)
        assertTrue(String(encrypted.copyOfRange(0, 4), Charsets.US_ASCII) == "CNRN")
    }
}
