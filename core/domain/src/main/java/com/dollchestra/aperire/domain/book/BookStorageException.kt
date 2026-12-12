package com.dollchestra.aperire.domain.book

import java.io.IOException

/**
 * 书籍底层文件访问失败的具象异常基类。
 */
sealed class BookStorageException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

class BookFileNotFoundException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("Book file not found: $fileUri", cause)

class StoragePermissionRevokedException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("SAF permission revoked or unavailable for: $fileUri", cause)

class FileDescriptorOpenFailedException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("Failed to open file descriptor for: $fileUri", cause)

class BookDrmProtectedException(
    val fileUri: String,
    cause: Throwable? = null
) : BookStorageException("DRM-protected book is not supported: $fileUri", cause)
