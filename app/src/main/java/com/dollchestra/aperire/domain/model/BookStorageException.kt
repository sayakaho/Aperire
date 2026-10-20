package com.dollchestra.aperire.domain.model

import java.io.IOException

/**
 * 书籍底层文件访问失败的具象异常基类。
 *
 * 继承 [IOException]，使调用方可统一按 I/O 故障处理，同时保留失败的具体语义。
 */
sealed class BookStorageException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/**
 * 底层文件不存在（沙盒文件被删除或 SAF 目标已移动）。
 */
class BookFileNotFoundException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("Book file not found: $fileUri", cause)

/**
 * SAF 授权已失效（URI 权限过期或被用户撤销）。
 */
class StoragePermissionRevokedException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("SAF permission revoked or unavailable for: $fileUri", cause)

/**
 * 系统未能返回可用的文件描述符。
 */
class FileDescriptorOpenFailedException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("Failed to open file descriptor for: $fileUri", cause)
