package com.dollchestra.aperire.domain.system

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
