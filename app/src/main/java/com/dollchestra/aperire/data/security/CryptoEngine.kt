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
 * 基于 AndroidKeyStore 的 AES-256-GCM 凭证加解密引擎。
 *
 * 职责与业务边界：
 * - 专注于敏感配置凭证（如 WebDAV 密码、云端访问令牌）的硬件级加解密与密文编码；
 * - 不负责凭证的持久化与生命周期管理（由各 DataStore 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级全局单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 无内部可变状态，每次加解密均创建独立的 [Cipher] 实例；
 * - 底层密钥检索由 AndroidKeyStore 内部互斥锁保护，属于线程安全实现。
 *
 * 密文格式统一为 `enc:v1:Base64(IV || 密文 || 认证标签)`，密钥由系统 TEE/StrongBox 托管，无法从应用沙盒中导出。
 */
object CryptoEngine {

    private const val TAG = "CryptoEngine"
    private const val KEY_ALIAS = "aperire_credentials_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val TAG_BYTES = GCM_TAG_BITS / 8

    /** 现代硬件密文版本特征前缀 */
    const val ENC_PREFIX = "enc:v1:"

    /**
     * 判断指定字符串是否符合受支持的现代硬件密文规范。
     *
     * @param text 待校验的原始字符串
     * @return 若字符串以 [ENC_PREFIX] 开头则返回 true，否则返回 false
     */
    fun isEncrypted(text: String): Boolean = text.startsWith(ENC_PREFIX)

    /**
     * 获取或生成 AndroidKeyStore 托管的 256 位 AES 密钥。
     * 密钥仅允许在 GCM 模式且无填充时用于加解密，不可导出。
     */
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
     * 加密明文字符串。
     *
     * @param plainText 待加密的明文字符串，空串直接返回空串以避免产生无意义密文
     * @return 带有 [ENC_PREFIX] 前缀的 Base64 编码密文字符串
     */
    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val payload = cipher.iv + cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return ENC_PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    /**
     * 解密由 [encrypt] 生成的硬件密文。
     *
     * @param cipherText 待解密的带有 [ENC_PREFIX] 前缀的密文字符串
     * @return 解密后的 UTF-8 明文字符串；入参为空串时返回空串
     * @throws IllegalArgumentException 当密文缺少版本前缀、Base64 损坏或长度不足以包含 IV 和认证标签时抛出
     * @throws javax.crypto.AEADBadTagException 当密钥不匹配或密文数据被篡改时抛出
     */
    fun decrypt(cipherText: String): String {
        if (cipherText.isEmpty()) return ""
        require(cipherText.startsWith(ENC_PREFIX)) {
            "Unsupported ciphertext format: missing version prefix '$ENC_PREFIX'"
        }
        val rawBase64 = cipherText.removePrefix(ENC_PREFIX)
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
     * 安全解密密文，在损坏或密钥失效时容灾返回 null。
     *
     * @param cipherText 待解密的密文字符串
     * @return 解密成功返回明文字符串；若密文格式损坏、校验失败或 Keystore 变更则记录警告并返回 null
     */
    fun decryptOrNull(cipherText: String): String? = runCatching {
        decrypt(cipherText)
    }.onFailure {
        Log.w(TAG, "Failed to decrypt credential, treating as invalidated", it)
    }.getOrNull()
}
