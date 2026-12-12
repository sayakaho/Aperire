package com.dollchestra.aperire.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.Security

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowKeyGenParameterSpec::class, ShadowKeyGenParameterSpecBuilder::class])
class CryptoEngineTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUpSecurityProvider() {
            if (Security.getProvider("AndroidKeyStore") == null) {
                Security.addProvider(FakeAndroidKeyStoreProvider())
            }
        }
    }

    @Before
    fun setUp() {
        resetFakeAndroidKeyStore()
    }

    @Test
    fun encryptThenDecrypt_roundTripsAsciiAndCjk() {
        val secret = "p@ssw0rd-测试-パスワード"

        val cipher = CryptoEngine.encrypt(secret)

        assertNotEquals(secret, cipher)
        assertTrue(cipher.startsWith(CryptoEngine.ENC_PREFIX))
        assertEquals(secret, CryptoEngine.decrypt(cipher))
    }

    @Test
    fun decryptOrNull_returnsNullOnMalformedOrCorruptedPayload() {
        assertNull(CryptoEngine.decryptOrNull("not-valid"))
        assertNull(CryptoEngine.decryptOrNull("enc:v1:short"))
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
