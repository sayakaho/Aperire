package com.dollchestra.aperire.data.remote

import android.app.PendingIntent
import java.io.IOException

/**
 * 远端同步通道的结构化领域异常密封类族。
 *
 * 多态划分维度：
 * - 按照网络交互状态划分：身份认证失效（401）、权限拒绝（403）、远端资源缺失（404）、通用 HTTP 协议非成功响应、物理网络 I/O 故障与响应体结构损坏；
 * - 仅承载协议层面的结构化状态，不硬编码展示层文案，由上层统一映射为本地化国际化字符串。
 */
sealed class RemoteSyncException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause) {
    companion object {
        fun fromHttpCode(code: Int, message: String): RemoteSyncException = when (code) {
            401 -> RemoteAuthException(message)
            403 -> RemoteForbiddenException(message)
            404 -> RemoteNotFoundException(message)
            else -> RemoteHttpException(code, message)
        }
    }
}

/** 远端认证失败或 Token 已过期（HTTP 401）。 */
class RemoteAuthException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 目标资源访问被拒绝或无操作权限（HTTP 403）。 */
class RemoteForbiddenException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 目标远端路径或文件不存在（HTTP 404）。 */
class RemoteNotFoundException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 远端返回非成功 HTTP 状态码响应。 */
class RemoteHttpException(
    val statusCode: Int,
    val statusMessage: String,
    cause: Throwable? = null
) : RemoteSyncException("HTTP $statusCode $statusMessage", cause)

/** 本地网络连接断开、DNS 解析超时或物理 I/O 传输故障。 */
class RemoteNetworkException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 远端响应内容为空或 JSON/XML 数据结构损坏无法解析。 */
class RemoteBodyException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** Google Drive 授权过期或需要交互解析（需拉起 PendingIntent）。 */
class GoogleAuthResolutionRequiredException(
    val pendingIntent: PendingIntent,
    message: String = "Google Drive authorization resolution required",
    cause: Throwable? = null
) : RemoteSyncException(message, cause)

/** 未在构建配置中注入 Microsoft Entra (OneDrive) Client ID。 */
class OneDriveNotConfiguredException(
    message: String = "OneDrive client ID is not configured"
) : RemoteSyncException(message)

/** 用户主动取消了 OneDrive OAuth 浏览器授权流程。 */
class OneDriveAuthCancelledException(
    message: String = "OneDrive sign-in cancelled"
) : RemoteSyncException(message)
