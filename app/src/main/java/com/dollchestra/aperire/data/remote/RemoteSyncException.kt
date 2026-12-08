package com.dollchestra.aperire.data.remote

import java.io.IOException

/**
 * 远端同步通道的结构化领域异常密封类族。
 *
 * 仅承载协议层面的结构化状态，不硬编码展示层文案，由上层统一映射为本地化国际化字符串。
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

class RemoteAuthException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

class RemoteForbiddenException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

class RemoteNotFoundException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

class RemoteHttpException(
    val statusCode: Int,
    val statusMessage: String,
    cause: Throwable? = null
) : RemoteSyncException("HTTP $statusCode $statusMessage", cause)

class RemoteNetworkException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

class RemoteBodyException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** Google Drive 授权过期或缺少增量权限，需通过浏览器 OAuth PKCE 重新授权 [requiredScopes]。 */
class GoogleAuthResolutionRequiredException(
    val requiredScopes: List<String>,
    message: String = "Google Drive authorization required",
    cause: Throwable? = null
) : RemoteSyncException(message, cause)

class GoogleNotConfiguredException(
    message: String = "Google OAuth client ID is not configured"
) : RemoteSyncException(message)

class GoogleAuthCancelledException(
    message: String = "Google sign-in cancelled"
) : RemoteSyncException(message)

class GoogleAuthIncompleteException(
    message: String = "Google Drive authorization was not completed"
) : RemoteSyncException(message)

class OneDriveNotConfiguredException(
    message: String = "OneDrive client ID is not configured"
) : RemoteSyncException(message)

class OneDriveAuthCancelledException(
    message: String = "OneDrive sign-in cancelled"
) : RemoteSyncException(message)
