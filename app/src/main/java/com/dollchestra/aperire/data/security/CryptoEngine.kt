package com.dollchestra.aperire.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 基于 AndroidKeyStore 的 AES-256-GCM 凭证加解密。
 *
 * 密文格式为 `enc:v1:Base64(IV || 密文)`，密钥由系统 TEE/StrongBox 托管，无法从应用沙盒中导出。
 * 显式前缀用于安全区分历史明文/Base64存量数据与现代硬件密文，防止解密异常破坏冷启动生命周期。
 */
object CryptoEngine {

    private const val TAG = "CryptoEngine"
    private const val KEY_ALIAS = "aperire_credentials_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val TAG_BYTES = GCM_TAG_BITS / 8 // 16 字节认证标签

    /** 现代硬件密文版本特征前缀 */
    const val ENC_PREFIX = "enc:v1:"

    /** 判断给定的字符串是否符合现代硬件密文规范 */
    fun isEncrypted(text: String): Boolean = text.startsWith(ENC_PREFIX)

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    /**
     * 加密明文；空串直接返回空串以避免产生无意义密文。
     * 输出带有 [ENC_PREFIX] 前缀。
     */
    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val payload = cipher.iv + cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return ENC_PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    /**
     * 解密 [encrypt] 产生的密文。
     *
     * @throws IllegalArgumentException 密文格式非法或长度不足
     * @throws javax.crypto.AEADBadTagException 密钥不匹配或数据被篡改
     */
    fun decrypt(cipherText: String): String {
        if (cipherText.isEmpty()) return ""
        val rawBase64 = if (cipherText.startsWith(ENC_PREFIX)) {
            cipherText.removePrefix(ENC_PREFIX)
        } else {
            cipherText
        }
        val payload = try {
            Base64.decode(rawBase64, Base64.NO_WRAP)
        } catch (e: Exception) {
            throw IllegalArgumentException("Malformed base64 ciphertext payload", e)
        }
        require(payload.size >= IV_BYTES + TAG_BYTES) {
            "Ciphertext payload too short (${payload.size} bytes, minimum ${IV_BYTES + TAG_BYTES} required)"
        }
        val iv = payload.copyOfRange(0, IV_BYTES)
        val body = payload.copyOfRange(IV_BYTES, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }

    /**
     * 安全解密。在面对脏数据、格式损坏或 Keystore 变更导致的解密失败时记录警告并返回 null，
     * 避免因凭证脏数据导致启动或响应式数据流崩溃。
     */
    fun decryptOrNull(cipherText: String): String? = runCatching {
        decrypt(cipherText)
    }.onFailure {
        Log.w(TAG, "Failed to decrypt credential, treating as invalidated", it)
    }.getOrNull()
}
