package com.dollchestra.aperire.data.remote.google

import kotlinx.serialization.Serializable

/**
 * Google 登录用户档案及连接状态
 */
@Serializable
data class GoogleAccountProfile(
    val email: String = "",
    val displayName: String = "",
    val profilePictureUri: String? = null,
    val idToken: String = "",
    val isConnected: Boolean = false
) {
    val isConfigured: Boolean
        get() = isConnected && email.isNotBlank()
}
