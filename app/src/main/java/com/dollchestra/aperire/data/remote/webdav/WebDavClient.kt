package com.dollchestra.aperire.data.remote.webdav

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * WebDAV 协议轻量网络通信客户端。
 */
class WebDavClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val IO_TIMEOUT_SECONDS = 30L
        private const val MAX_DIRECTORY_ENSURE_ATTEMPTS = 2
        private const val MAX_UPLOAD_ATTEMPTS = 2
        private const val HTTP_CREATED = 201
        private const val HTTP_NO_CONTENT = 204
        private const val HTTP_MULTI_STATUS = 207
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_METHOD_NOT_ALLOWED = 405
        private const val HTTP_CONFLICT = 409
        private val HREF_REGEX = Regex("""<(?:\w+:)?href[^>]*>(.*?)</(?:\w+:)?href>""", RegexOption.IGNORE_CASE)
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()
        private val EmptyRequestBody = ByteArray(0).toRequestBody(null, 0, 0)

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val verifiedDirectoryUrls = ConcurrentHashMap.newKeySet<String>()

    /**
     * 测试 WebDAV 服务器连接连通性与账号凭证有效性。
     */
    suspend fun testConnection(config: WebDavConfig): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        try {
            val credential = buildBasicAuthHeader(config)
            val request = Request.Builder()
                .url(config.normalizedBaseUrl)
                .header("Authorization", credential)
                .header("Depth", "0")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == HTTP_MULTI_STATUS) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 确保远端指定目录存在，支持多级目录逐级创建并缓存已验证路径。
     */
    suspend fun ensureDirectory(config: WebDavConfig, dirPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val segments = dirPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return@withContext Result.success(Unit)

        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val credential = buildBasicAuthHeader(config)

        try {
            for (attempt in 0 until MAX_DIRECTORY_ENSURE_ATTEMPTS) {
                var currentUrl = config.normalizedBaseUrl
                var usedCachedSegment = false
                var retryAfterInvalidation = false

                for (segment in segments) {
                    currentUrl = "$currentUrl$segment/"
                    if (verifiedDirectoryUrls.contains(currentUrl)) {
                        usedCachedSegment = true
                        continue
                    }

                    val checkRequest = Request.Builder()
                        .url(currentUrl)
                        .header("Authorization", credential)
                        .header("Depth", "0")
                        .method("PROPFIND", EmptyRequestBody)
                        .build()

                    val exists = okHttpClient.newCall(checkRequest).execute().use { response ->
                        when {
                            response.isSuccessful || response.code == HTTP_MULTI_STATUS -> true
                            response.code == HTTP_UNAUTHORIZED || response.code == HTTP_FORBIDDEN -> {
                                return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                            }
                            else -> false
                        }
                    }

                    if (!exists) {
                        val mkcolRequest = Request.Builder()
                            .url(currentUrl)
                            .header("Authorization", credential)
                            .method("MKCOL", null)
                            .build()

                        val mkcolFailure = okHttpClient.newCall(mkcolRequest).execute().use { response ->
                            when {
                                response.isSuccessful ||
                                    response.code == HTTP_CREATED ||
                                    response.code == HTTP_METHOD_NOT_ALLOWED -> null
                                (response.code == HTTP_NOT_FOUND || response.code == HTTP_CONFLICT) &&
                                    usedCachedSegment &&
                                    attempt == 0 -> {
                                    invalidateDirectoryCache(
                                        directoryUrl = currentUrl,
                                        includeAncestors = true,
                                        includeDescendants = true
                                    )
                                    retryAfterInvalidation = true
                                    null
                                }
                                else -> Result.failure<Unit>(RemoteSyncException.fromHttpCode(response.code, response.message))
                            }
                        }
                        if (mkcolFailure != null) return@withContext mkcolFailure
                        if (retryAfterInvalidation) break
                    }

                    verifiedDirectoryUrls.add(currentUrl)
                }

                if (!retryAfterInvalidation) {
                    return@withContext Result.success(Unit)
                }
            }
            Result.failure(RemoteSyncException.fromHttpCode(HTTP_CONFLICT, "Failed to create directory: $dirPath"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 上传纯文本/JSON 内容到指定远端相对路径。
     */
    suspend fun uploadText(
        config: WebDavConfig,
        relativePath: String,
        content: String
    ): Result<Unit> = executePutWithDirectoryRetry(config, relativePath) {
        content.toByteArray(Charsets.UTF_8).toRequestBody(JsonMediaType)
    }

    /**
     * 从指定远端相对路径下载文本/JSON 内容。
     */
    suspend fun downloadText(
        config: WebDavConfig,
        relativePath: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> Result.success(response.body?.string())
                    response.code == HTTP_NOT_FOUND -> {
                        resolveParentDirUrl(config, fullPath)?.let { parentDirUrl ->
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                        }
                        Result.success(null)
                    }
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 删除指定远端相对路径的文件。
     */
    suspend fun deleteFile(
        config: WebDavConfig,
        relativePath: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .delete()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful || response.code == HTTP_NO_CONTENT -> {
                        invalidateDirectoryCache(
                            directoryUrl = targetUrl,
                            includeAncestors = false,
                            includeDescendants = true
                        )
                        Result.success(Unit)
                    }
                    response.code == HTTP_NOT_FOUND -> {
                        invalidateDirectoryCache(
                            directoryUrl = targetUrl,
                            includeAncestors = false,
                            includeDescendants = true
                        )
                        resolveParentDirUrl(config, fullPath)?.let { parentDirUrl ->
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                        }
                        Result.success(Unit)
                    }
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出指定远端目录下的直接子项文件名列表（Depth: 1）。
     */
    suspend fun listFiles(
        config: WebDavConfig,
        relativeDirPath: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullRelativePath = resolveFullRelativePath(config, relativeDirPath).trimEnd('/')
        val fullPath = if (fullRelativePath.isEmpty()) "" else "$fullRelativePath/"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .header("Depth", "1")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.code == HTTP_NOT_FOUND) {
                    invalidateDirectoryCache(
                        directoryUrl = targetUrl,
                        includeAncestors = true,
                        includeDescendants = true
                    )
                    return@withContext Result.success(emptyList())
                }
                if (!response.isSuccessful && response.code != HTTP_MULTI_STATUS) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }

                val xmlBody = response.body?.string().orEmpty()
                val hrefs = HREF_REGEX.findAll(xmlBody).map { it.groupValues[1].trim() }.toList()

                val decodedHrefs = hrefs.map {
                    runCatching {
                        URLDecoder.decode(it.replace("+", "%2B"), Charsets.UTF_8.name())
                    }.getOrDefault(it)
                }

                val targetPath = targetUrl.substringAfter("://").substringAfter('/', "").trimEnd('/')
                val resultFiles = decodedHrefs
                    .map { it.trimEnd('/') }
                    .filter { href ->
                        val cleanHref = href.substringAfter("://").substringAfter('/', "").trimEnd('/')
                        cleanHref.isNotEmpty() && !cleanHref.equals(targetPath, ignoreCase = true)
                    }
                    .map { it.substringAfterLast('/') }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .toList()

                Result.success(resultFiles)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式上传二进制文件到远端相对路径。
     */
    suspend fun uploadBinary(
        config: WebDavConfig,
        relativePath: String,
        contentLength: Long = -1L,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> = executePutWithDirectoryRetry(config, relativePath) {
        object : RequestBody() {
            override fun contentType(): MediaType = BinaryMediaType
            override fun contentLength(): Long = contentLength
            override fun writeTo(sink: BufferedSink) {
                inputStreamProvider().source().use { source ->
                    sink.writeAll(source)
                }
            }
        }
    }

    /**
     * 流式下载远端二进制文件到本地目标文件，写入中断或失败时清理残留残缺文件。
     */
    suspend fun downloadBinary(
        config: WebDavConfig,
        relativePath: String,
        targetFile: File
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val body = response.body ?: return@withContext Result.failure(RemoteBodyException("Empty response body"))
                        targetFile.parentFile?.mkdirs()
                        try {
                            body.byteStream().use { input ->
                                FileOutputStream(targetFile).use { output ->
                                    input.copyTo(output)
                                }
                            }
                        } catch (e: Throwable) {
                            targetFile.delete()
                            throw e
                        }
                        Result.success(true)
                    }
                    response.code == HTTP_NOT_FOUND -> {
                        resolveParentDirUrl(config, fullPath)?.let { parentDirUrl ->
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                        }
                        Result.success(false)
                    }
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private suspend fun executePutWithDirectoryRetry(
        config: WebDavConfig,
        relativePath: String,
        bodyProvider: () -> RequestBody
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val parentDirPath = fullPath.substringBeforeLast('/', "")
        val parentDirUrl = resolveParentDirUrl(config, fullPath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            for (attempt in 0 until MAX_UPLOAD_ATTEMPTS) {
                if (parentDirPath.isNotEmpty()) {
                    val ensureResult = ensureDirectory(config, parentDirPath)
                    if (ensureResult.isFailure) return@withContext ensureResult
                }

                val request = Request.Builder()
                    .url(targetUrl)
                    .header("Authorization", credential)
                    .put(bodyProvider())
                    .build()

                val retryNeeded = okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful ||
                            response.code == HTTP_CREATED ||
                            response.code == HTTP_NO_CONTENT -> {
                            return@withContext Result.success(Unit)
                        }
                        (response.code == HTTP_NOT_FOUND || response.code == HTTP_CONFLICT) &&
                            attempt == 0 &&
                            parentDirUrl != null -> {
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                            true
                        }
                        else -> {
                            return@withContext Result.failure(
                                RemoteSyncException.fromHttpCode(response.code, response.message)
                            )
                        }
                    }
                }
                if (!retryNeeded) break
            }
            Result.failure(RemoteSyncException.fromHttpCode(HTTP_CONFLICT, "Upload failed after directory refresh"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun invalidateDirectoryCache(
        directoryUrl: String,
        includeAncestors: Boolean,
        includeDescendants: Boolean
    ) {
        val normalizedDirUrl = if (directoryUrl.endsWith("/")) directoryUrl else "$directoryUrl/"
        verifiedDirectoryUrls.removeIf { cached ->
            cached == normalizedDirUrl ||
                (includeDescendants && cached.startsWith(normalizedDirUrl)) ||
                (includeAncestors && normalizedDirUrl.startsWith(cached))
        }
    }

    private fun resolveParentDirUrl(config: WebDavConfig, fullPath: String): String? {
        val parentDirPath = fullPath.substringBeforeLast('/', "").trim('/')
        if (parentDirPath.isEmpty()) return null
        return "${config.normalizedBaseUrl}$parentDirPath/"
    }

    private fun resolveFullRelativePath(config: WebDavConfig, relativePath: String): String {
        val cleanRoot = config.normalizedRootDir.trimStart('/')
        val cleanRelPath = relativePath.trim().trimStart('/')
        return when {
            cleanRoot.isEmpty() -> cleanRelPath
            cleanRelPath.isEmpty() -> cleanRoot
            else -> "$cleanRoot/$cleanRelPath"
        }
    }

    private fun buildBasicAuthHeader(config: WebDavConfig): String =
        Credentials.basic(config.username.trim(), config.password)
}
