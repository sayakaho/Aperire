package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

/**
 * 支持的云同步服务类型。
 */
enum class CloudServiceType {
    WebDAV,
    GoogleDrive
}

/**
 * 用户全局统一身份与档案数据模型。
 */
data class UserProfile(
    val displayName: String = "",
    val avatarUri: String? = null,
    val serviceType: CloudServiceType? = null
) {
    val isConfigured: Boolean
        get() = serviceType != null && displayName.isNotBlank()
}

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

/**
 * WebDAV 客户端网络连接配置模型。
 *
 * @property rootDirectory 远端备份根目录（默认 "/Aperire"）
 */
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val rootDirectory: String = "/Aperire"
) {
    /** 校验连接参数是否已完整填入且有效 */
    val isValid: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    /** 规范化后的服务器基准 URL（保证以 "/" 结尾且去除首尾空白） */
    val normalizedBaseUrl: String
        get() {
            val trimmed = serverUrl.trim()
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }

    /** 规范化后的根目录路径（以 "/" 开头，不以 "/" 结尾） */
    val normalizedRootDir: String
        get() {
            val trimmed = rootDirectory.trim().trim('/')
            return if (trimmed.isEmpty()) "" else "/$trimmed"
        }
}

/**
 * 云端同步维度与传输策略配置。
 */
@Serializable
data class SyncSettings(
    val syncReadingProgress: Boolean = true,
    val syncAnnotations: Boolean = true,
    val syncCategories: Boolean = true,
    val syncHistory: Boolean = true,
    val syncSettings: Boolean = false,
    val syncBookFiles: Boolean = false,
    val syncBookFilesWifiOnly: Boolean = true
)
