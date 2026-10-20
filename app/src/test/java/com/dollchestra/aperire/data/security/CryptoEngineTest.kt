package com.dollchestra.aperire.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CryptoEngineTest {

    @Test
    fun encryptThenDecrypt_roundTripsAsciiAndCjk() {
        val secret = "p@ssw0rd-测试-パスワード"

        val cipher = CryptoEngine.encrypt(secret)

        assertNotEquals(secret, cipher)
        assertTrue(CryptoEngine.isEncrypted(cipher))
        assertTrue(cipher.startsWith(CryptoEngine.ENC_PREFIX))
        assertEquals(secret, CryptoEngine.decrypt(cipher))
    }

    @Test
    fun isEncrypted_detectsPrefixAccurately() {
        assertTrue(CryptoEngine.isEncrypted("enc:v1:some_payload"))
        org.junit.Assert.assertFalse(CryptoEngine.isEncrypted("plaintext_token"))
        org.junit.Assert.assertFalse(CryptoEngine.isEncrypted("cGFzc3dvcmQ="))
        org.junit.Assert.assertFalse(CryptoEngine.isEncrypted(""))
    }

    @Test
    fun decryptOrNull_returnsNullOnMalformedOrCorruptedPayload() {
        org.junit.Assert.assertNull(CryptoEngine.decryptOrNull("not-valid"))
        org.junit.Assert.assertNull(CryptoEngine.decryptOrNull("enc:v1:short"))
    }

    @Test
    fun encrypt_emptyString_staysEmpty() {
        assertEquals("", CryptoEngine.encrypt(""))
        assertEquals("", CryptoEngine.decrypt(""))
    }

    @Test
    fun encrypt_sameInput_producesDifferentCiphertext() {
        val secret = "token-value"

        val first = CryptoEngine.encrypt(secret)
        val second = CryptoEngine.encrypt(secret)

        assertNotEquals(first, second)
        assertEquals(secret, CryptoEngine.decrypt(first))
        assertEquals(secret, CryptoEngine.decrypt(second))
    }

    @Test(expected = IllegalArgumentException::class)
    fun decrypt_malformedPayload_throws() {
        CryptoEngine.decrypt("not-a-valid-payload")
    }

    @Test
    fun encrypt_longToken_roundTrips() {
        val token = "ya29." + "a".repeat(2048)

        val cipher = CryptoEngine.encrypt(token)

        assertTrue(cipher.length > token.length)
        assertEquals(token, CryptoEngine.decrypt(cipher))
    }
}
