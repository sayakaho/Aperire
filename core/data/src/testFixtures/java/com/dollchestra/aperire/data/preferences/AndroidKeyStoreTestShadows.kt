package com.dollchestra.aperire.data.preferences

import android.security.keystore.KeyGenParameterSpec
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

private val keyStoreMap = ConcurrentHashMap<String, SecretKey>()

fun resetFakeAndroidKeyStore() {
    keyStoreMap.clear()
}

@Implements(KeyGenParameterSpec::class)
class ShadowKeyGenParameterSpec {
    internal var alias: String = ""

    @Implementation
    fun getKeystoreAlias(): String = alias
}

@Implements(KeyGenParameterSpec.Builder::class)
class ShadowKeyGenParameterSpecBuilder {
    @RealObject
    private lateinit var realBuilder: KeyGenParameterSpec.Builder
    private var alias: String = ""

    @Suppress("FunctionNaming")
    @Implementation
    fun __constructor__(keystoreAlias: String, purposes: Int) {
        this.alias = keystoreAlias
    }

    @Implementation
    fun setBlockModes(vararg blockModes: String?): KeyGenParameterSpec.Builder = realBuilder

    @Implementation
    fun setEncryptionPaddings(vararg paddings: String?): KeyGenParameterSpec.Builder = realBuilder

    @Implementation
    fun setKeySize(keySize: Int): KeyGenParameterSpec.Builder = realBuilder

    @Implementation
    fun build(): KeyGenParameterSpec {
        val spec = Shadow.newInstanceOf(KeyGenParameterSpec::class.java)
        Shadow.extract<ShadowKeyGenParameterSpec>(spec).alias = alias
        return spec
    }
}

class FakeAndroidKeyStoreProvider : Provider("AndroidKeyStore", 1.0, "In-memory AndroidKeyStore") {
    init {
        put("KeyStore.AndroidKeyStore", FakeAndroidKeyStoreSpi::class.java.name)
        put("KeyGenerator.AES", FakeAndroidKeyGeneratorSpi::class.java.name)
    }
}

class FakeAndroidKeyStoreSpi : KeyStoreSpi() {
    override fun engineGetKey(alias: String?, password: CharArray?): Key? = keyStoreMap[alias]

    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null

    override fun engineGetCertificate(alias: String?): Certificate? = null

    override fun engineGetCreationDate(alias: String?): Date? = null

    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<Certificate>?) {
        if (alias != null && key is SecretKey) {
            keyStoreMap[alias] = key
        }
    }

    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<Certificate>?) = Unit

    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit

    override fun engineDeleteEntry(alias: String?) {
        keyStoreMap.remove(alias)
    }

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(keyStoreMap.keys)

    override fun engineContainsAlias(alias: String?): Boolean = keyStoreMap.containsKey(alias)

    override fun engineSize(): Int = keyStoreMap.size

    override fun engineIsKeyEntry(alias: String?): Boolean = keyStoreMap.containsKey(alias)

    override fun engineIsCertificateEntry(alias: String?): Boolean = false

    override fun engineGetCertificateAlias(cert: Certificate?): String? = null

    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit

    override fun engineGetEntry(alias: String?, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? {
        val key = keyStoreMap[alias] ?: return null
        return KeyStore.SecretKeyEntry(key)
    }
}

class FakeAndroidKeyGeneratorSpi : KeyGeneratorSpi() {
    private var alias: String? = null

    override fun engineInit(random: SecureRandom?) = Unit

    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
        alias = (params as? KeyGenParameterSpec)?.keystoreAlias
    }

    override fun engineInit(keysize: Int, random: SecureRandom?) = Unit

    override fun engineGenerateKey(): SecretKey {
        val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val key = SecretKeySpec(keyBytes, "AES")
        alias?.let { keyStoreMap[it] = key }
        return key
    }
}
