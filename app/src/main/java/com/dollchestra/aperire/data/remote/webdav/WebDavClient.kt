package com.dollchestra.aperire.data.remote.webdav

import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteForbiddenException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteNotFoundException
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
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
import java.util.concurrent.TimeUnit

/**
 * 专为 WebDAV 协议定制的轻量通信客户端（基于 OkHttp 实现）。
 * 仅封装必要的 WebDAV 方法：PROPFIND、MKCOL、PUT、GET。
 */
class WebDavClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()
        private val EmptyRequestBody = ByteArray(0).toRequestBody(null, 0, 0)

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * 测试连接有效性与账号凭证。
     * 向目标服务器根 URL 发送 Depth: 0 的 PROPFIND 探活请求。
     */
    suspend fun testConnection(config: WebDavConfig): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        try {
            val credential = Credentials.basic(config.username.trim(), config.password)
            val request = Request.Builder()
                .url(config.normalizedBaseUrl)
                .header("Authorization", credential)
                .header("Depth", "0")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful || response.code == 207 -> Result.success(Unit)
                    response.code == 401 -> Result.failure(RemoteAuthException("Authentication failed (401)"))
                    response.code == 403 -> Result.failure(RemoteForbiddenException("Access denied (403)"))
                    response.code == 404 -> Result.failure(RemoteNotFoundException("Remote path not found (404)"))
                    else -> Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 确保工作目录存在。如果不存在，则调用 MKCOL 创建。
     */
    suspend fun ensureDirectory(config: WebDavConfig, dirPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanDir = dirPath.trim().trim('/')
        if (cleanDir.isEmpty()) return@withContext Result.success(Unit)

        val targetUrl = "${config.normalizedBaseUrl}$cleanDir/"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
            // 1. 先探活目录是否存在
            val checkRequest = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .header("Depth", "0")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            val exists = okHttpClient.newCall(checkRequest).execute().use { response ->
                response.isSuccessful || response.code == 207
            }

            if (exists) {
                return@withContext Result.success(Unit)
            }

            // 2. 不存在则创建目录
            val mkcolRequest = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .method("MKCOL", null)
                .build()

            okHttpClient.newCall(mkcolRequest).execute().use { response ->
                if (response.isSuccessful || response.code == 201 || response.code == 405) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 上传纯文本/JSON 内容到指定远端相对路径。
     * @param relativePath 相对工作目录的路径，例如 "/sync_metadata.json"
     */
    suspend fun uploadText(
        config: WebDavConfig,
        relativePath: String,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        // 确保根工作目录存在
        val rootDir = config.normalizedRootDir
        if (rootDir.isNotEmpty()) {
            val ensureResult = ensureDirectory(config, rootDir)
            if (ensureResult.isFailure) return@withContext ensureResult
        }

        val cleanRelPath = relativePath.trim().trimStart('/')
        val fullPath = if (rootDir.isEmpty()) cleanRelPath else "${rootDir.trimStart('/')}/$cleanRelPath"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
            val body = content.toByteArray(Charsets.UTF_8).toRequestBody(JsonMediaType)
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .put(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == 201 || response.code == 204) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 从指定远端相对路径下载文本/JSON 内容。
     * 若文件不存在则返回 Result.success(null)。
     */
    suspend fun downloadText(
        config: WebDavConfig,
        relativePath: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val rootDir = config.normalizedRootDir
        val cleanRelPath = relativePath.trim().trimStart('/')
        val fullPath = if (rootDir.isEmpty()) cleanRelPath else "${rootDir.trimStart('/')}/$cleanRelPath"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val bodyString = response.body?.string()
                        Result.success(bodyString)
                    }
                    response.code == 404 -> Result.success(null) // 文件不存在，合法的空状态
                    response.code == 401 -> Result.failure(RemoteAuthException("Authentication failed (401)"))
                    else -> Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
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

        val rootDir = config.normalizedRootDir
        val cleanRelPath = relativePath.trim().trimStart('/')
        val fullPath = if (rootDir.isEmpty()) cleanRelPath else "${rootDir.trimStart('/')}/$cleanRelPath"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .delete()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == 204 || response.code == 404) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出指定远端目录下的直接子项文件名列表（Depth: 1）。
     * 若目录不存在（404）则返回空列表。
     */
    suspend fun listFiles(
        config: WebDavConfig,
        relativeDirPath: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val rootDir = config.normalizedRootDir
        val cleanDir = relativeDirPath.trim().trim('/')
        val fullPath = when {
            rootDir.isEmpty() && cleanDir.isEmpty() -> ""
            rootDir.isEmpty() -> "$cleanDir/"
            cleanDir.isEmpty() -> "${rootDir.trimStart('/')}/"
            else -> "${rootDir.trimStart('/')}/$cleanDir/"
        }
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .header("Depth", "1")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext Result.success(emptyList())
                }
                if (!response.isSuccessful && response.code != 207) {
                    return@withContext Result.failure(RemoteHttpException(response.code, response.message))
                }

                val xmlBody = response.body?.string().orEmpty()
                val hrefRegex = Regex("""<(?:\w+:)?href[^>]*>(.*?)</(?:\w+:)?href>""", RegexOption.IGNORE_CASE)
                val hrefs = hrefRegex.findAll(xmlBody).map { it.groupValues[1].trim() }.toList()

                val decodedHrefs = hrefs.map {
                    runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                }

                val resultFiles = decodedHrefs
                    .map { it.trimEnd('/') }
                    .filter { href ->
                        val fileName = href.substringAfterLast('/')
                        fileName.isNotEmpty() && !href.endsWith(cleanDir, ignoreCase = true) && !targetUrl.contains(fileName)
                    }
                    .map { it.substringAfterLast('/') }
                    .distinct()
                    .toList()

                Result.success(resultFiles)
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式上传二进制文件（如书籍源文件、封面图片）到远端相对路径。
     */
    suspend fun uploadBinary(
        config: WebDavConfig,
        relativePath: String,
        contentLength: Long = -1L,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val rootDir = config.normalizedRootDir
        if (rootDir.isNotEmpty()) {
            val ensureRoot = ensureDirectory(config, rootDir)
            if (ensureRoot.isFailure) return@withContext ensureRoot
        }

        val cleanRelPath = relativePath.trim().trimStart('/')
        val parentSubDir = cleanRelPath.substringBeforeLast('/', "")
        if (parentSubDir.isNotEmpty()) {
            val fullParentDir = if (rootDir.isEmpty()) parentSubDir else "${rootDir.trimStart('/')}/$parentSubDir"
            val ensureSub = ensureDirectory(config, fullParentDir)
            if (ensureSub.isFailure) return@withContext ensureSub
        }

        val fullPath = if (rootDir.isEmpty()) cleanRelPath else "${rootDir.trimStart('/')}/$cleanRelPath"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
            val body = object : RequestBody() {
                override fun contentType(): MediaType = BinaryMediaType
                override fun contentLength(): Long = contentLength
                override fun writeTo(sink: BufferedSink) {
                    inputStreamProvider().use { input ->
                        sink.writeAll(input.source())
                    }
                }
            }
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .put(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == 201 || response.code == 204) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式下载远端二进制文件到本地目标文件。
     * @return Result<Boolean> 成功下载返回 true，远端 404 不存在返回 false。
     */
    suspend fun downloadBinary(
        config: WebDavConfig,
        relativePath: String,
        targetFile: File
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val rootDir = config.normalizedRootDir
        val cleanRelPath = relativePath.trim().trimStart('/')
        val fullPath = if (rootDir.isEmpty()) cleanRelPath else "${rootDir.trimStart('/')}/$cleanRelPath"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = Credentials.basic(config.username.trim(), config.password)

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
                        body.byteStream().use { input ->
                            FileOutputStream(targetFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                        Result.success(true)
                    }
                    response.code == 404 -> Result.success(false)
                    else -> Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }
}
