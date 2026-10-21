package com.dollchestra.aperire.data.remote.google

import kotlinx.serialization.Serializable

/**
 * Google 登录用户身份档案及远端连接状态实体。
 *
 * @property profilePictureUri 头像远端图片 URL 字符串，可空
 * @property idToken 经过解密的原始 JWT 访问令牌
 * @property isConnected 用户当前是否显式处于 Google 连接绑定状态
 */
@Serializable
data class GoogleAccountProfile(
    val email: String = "",
    val displayName: String = "",
    val profilePictureUri: String? = null,
    val idToken: String = "",
    val isConnected: Boolean = false
) {
    /** 账号是否处于有效配置状态（已连接且邮箱非空） */
    val isConfigured: Boolean
        get() = isConnected && email.isNotBlank()
}
