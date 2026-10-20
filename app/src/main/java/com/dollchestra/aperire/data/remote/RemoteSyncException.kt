package com.dollchestra.aperire.data.remote

import java.io.IOException

/**
 * 远端同步通道的结构化异常。
 *
 * 仅承载协议层面的语义（HTTP 状态、网络故障、响应体异常），不包含面向用户的文案；
 * 展示层依据具体子类型映射到对应语言的字符串资源。
 */
sealed class RemoteSyncException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/** 认证失败（HTTP 401）。 */
class RemoteAuthException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 访问被拒绝（HTTP 403）。 */
class RemoteForbiddenException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 目标路径或资源不存在（HTTP 404）。 */
class RemoteNotFoundException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 其他非成功 HTTP 响应。 */
class RemoteHttpException(
    val statusCode: Int,
    val statusMessage: String,
    cause: Throwable? = null
) : RemoteSyncException("HTTP $statusCode $statusMessage", cause)

/** 网络连接或 I/O 故障。 */
class RemoteNetworkException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)

/** 远端响应内容缺失或格式非法。 */
class RemoteBodyException(message: String, cause: Throwable? = null) : RemoteSyncException(message, cause)
