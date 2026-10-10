package com.dollchestra.aperire.data.remote.webdav

/**
 * 支持的云同步服务类型
 */
enum class CloudServiceType {
    WebDAV,
    GoogleDrive
}

/**
 * WebDAV 客户端连接配置
 */
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val rootDirectory: String = "/Aperire"
) {
    /** 配置是否已完整填入 */
    val isValid: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    /** 规范化后的服务器基准 URL（确保以 / 结尾且去除前后空白） */
    val normalizedBaseUrl: String
        get() {
            val trimmed = serverUrl.trim()
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }

    /** 规范化后的工作目录路径（确保以 / 开头，不以 / 结尾） */
    val normalizedRootDir: String
        get() {
            val trimmed = rootDirectory.trim().trim('/')
            return if (trimmed.isEmpty()) "" else "/$trimmed"
        }
}

/**
 * WebDAV 连接与同步状态
 */
sealed interface WebDavConnectionState {
    data object Disconnected : WebDavConnectionState
    data object Connecting : WebDavConnectionState
    data class Connected(val lastVerifiedTime: Long = System.currentTimeMillis()) : WebDavConnectionState
    data class Error(val message: String, val timestamp: Long = System.currentTimeMillis()) : WebDavConnectionState
}
