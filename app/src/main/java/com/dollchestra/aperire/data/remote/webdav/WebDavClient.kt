package com.dollchestra.aperire.data.remote.webdav

import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteForbiddenException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteNotFoundException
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
import java.util.concurrent.TimeUnit

/**
 * WebDAV 协议轻量网络通信客户端。
 *
 * 职责与业务边界：
 * - 专门封装 WebDAV 核心 HTTP 谓词（PROPFIND、MKCOL、PUT、GET、DELETE）；
 * - 负责连通性探活、多级目录递归创建、JSON 文本与二进制文件的流式收发；
 * - 将非成功状态码映射转换为统一的结构化异常 [com.dollchestra.aperire.data.remote.RemoteSyncException]；
 * - 不负责业务维度的冲突消解与数据合并（由 SyncCoordinator 负责）。
 *
 * 生命周期与托管约束：
 * - 由仓储层单例提供者注入持有，生命周期与应用进程保持一致。
 *
 * 并发与线程安全模型：
 * - 底层依托 OkHttpClient 线程池，无跨请求共享状态，所有网络方法均调度在 `Dispatchers.IO` 上执行，属于线程安全实现。
 */
class WebDavClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()
        private val EmptyRequestBody = ByteArray(0).toRequestBody(null, 0, 0)

        /** 构建带有安全超时的默认 OkHttpClient 实例 */
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * 测试 WebDAV 服务器连接连通性与账号凭证有效性。
     * 向目标服务器根 URL 发送 Depth: 0 的 PROPFIND 探活请求。
     *
     * @param config 待测试的 WebDAV 连接配置
     * @return 成功返回 Result.success(Unit)，认证失败或网络故障返回包含对应异常的 Result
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
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 确保远端指定目录存在。若不存在则发送 MKCOL 请求进行创建。
     *
     * @param config WebDAV 连接配置
     * @param dirPath 相对服务器根的目录路径
     * @return 成功返回 Result.success(Unit)，创建失败返回包含异常的 Result
     */
    suspend fun ensureDirectory(config: WebDavConfig, dirPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanDir = dirPath.trim().trim('/')
        if (cleanDir.isEmpty()) return@withContext Result.success(Unit)

        val targetUrl = "${config.normalizedBaseUrl}$cleanDir/"
        val credential = Credentials.basic(config.username.trim(), config.password)

        try {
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
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 上传纯文本/JSON 内容到指定远端相对路径。
     *
     * @param config WebDAV 连接配置
     * @param relativePath 相对工作目录的路径（如 "/sync_metadata.json"）
     * @param content 待上传的完整文本内容
     * @return 成功返回 Result.success(Unit)，失败返回包含异常的 Result
     */
    suspend fun uploadText(
        config: WebDavConfig,
        relativePath: String,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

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
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 从指定远端相对路径下载文本/JSON 内容。
     *
     * @param config WebDAV 连接配置
     * @param relativePath 相对工作目录路径
     * @return 成功返回文本内容（若文件 404 不存在则返回 null），失败返回包含异常的 Result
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
                    response.code == 404 -> Result.success(null)
                    response.code == 401 -> Result.failure(RemoteAuthException("Authentication failed (401)"))
                    else -> Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 删除指定远端相对路径的文件。
     *
     * @param config WebDAV 连接配置
     * @param relativePath 相对工作目录路径
     * @return 成功返回 Result.success(Unit)，失败返回包含异常的 Result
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
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出指定远端目录下的直接子项文件名列表（Depth: 1）。
     *
     * @param config WebDAV 连接配置
     * @param relativeDirPath 相对工作目录的子目录路径
     * @return 成功返回文件名列表（目录 404 时返回空列表），发生异常返回包含具体错误的 Result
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
     * 流式上传二进制文件（如书籍源文件、封面图片）到远端相对路径。
     *
     * @param config WebDAV 连接配置
     * @param relativePath 相对工作目录路径
     * @param contentLength 文件内容字节长度，未知时为 -1
     * @param inputStreamProvider 原始流提供闭包
     * @return 成功返回 Result.success(Unit)，发生异常返回包含具体错误的 Result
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
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式下载远端二进制文件到本地目标文件。
     *
     * @param config WebDAV 连接配置
     * @param relativePath 相对工作目录路径
     * @param targetFile 本地目标写入文件
     * @return 成功下载返回 true，若远端文件不存在返回 false，发生异常返回包含具体错误的 Result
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
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }
}
