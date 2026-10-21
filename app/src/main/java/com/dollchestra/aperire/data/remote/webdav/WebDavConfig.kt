package com.dollchestra.aperire.data.remote.webdav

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
 * WebDAV 连接探活与同步状态密封接口。
 *
 * 状态流转多态维度：
 * - [Disconnected]：未配置或已断开；
 * - [Connecting]：网络探活或传输执行中；
 * - [Connected]：最近一次探活或同步成功；
 * - [Error]：发生鉴权错误或网络故障。
 */
sealed interface WebDavConnectionState {
    data object Disconnected : WebDavConnectionState
    data object Connecting : WebDavConnectionState
    data class Connected(val lastVerifiedTime: Long = System.currentTimeMillis()) : WebDavConnectionState
    data class Error(val message: String, val timestamp: Long = System.currentTimeMillis()) : WebDavConnectionState
}
