package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Google Drive REST API v3 AppData 隐藏空间通信客户端。
 *
 * 职责与业务边界：
 * - 专门负责在 Google Drive 应用私有空间 (`appDataFolder`) 内查找、上传、下载 JSON 快照与二进制文件；
 * - 将底层 HTTP 状态码与 OkHttp 异常转换为具象的领域异常 [com.dollchestra.aperire.data.remote.RemoteSyncException]；
 * - 不负责业务维度的冲突消解与数据合并（由 SyncCoordinator 负责）。
 *
 * 生命周期与托管约束：
 * - 由仓储层单例提供者注入持有，生命周期与应用进程保持一致。
 *
 * 并发与线程安全模型：
 * - 依赖 OkHttpClient 内部连接池，无跨请求可变状态，所有请求方法均切换至 `Dispatchers.IO` 执行，线程安全。
 */
class GoogleDriveClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private const val API_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()

        /** 构建带有安全超时的默认 OkHttpClient 实例 */
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * 在 AppData 隐藏空间中根据文件名查询对应的文件 ID。
     *
     * @param accessToken Google OAuth 2.0 Access Token
     * @param fileName 目标文件名
     * @return 成功返回文件 ID（文件不存在时为 null），发生异常返回包含具体错误的 Result
     */
    suspend fun findFileId(accessToken: String, fileName: String): Result<String?> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val url = "$API_BASE_URL?spaces=appDataFolder&q=name='$fileName'&fields=files(id,name)"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyString = response.body?.string().orEmpty()
                    val json = JSONObject(bodyString)
                    val files = json.optJSONArray("files")
                    if (files != null && files.length() > 0) {
                        Result.success(files.getJSONObject(0).optString("id"))
                    } else {
                        Result.success(null)
                    }
                } else if (response.code == 401) {
                    Result.failure(RemoteAuthException("Google credentials expired (401)"))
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
     * 上传或覆盖文本/JSON 内容到 AppData 空间。
     *
     * @param accessToken Google OAuth 2.0 Access Token
     * @param fileName 目标文件名
     * @param content 待上传的文本字符串
     * @return 成功返回 Result.success(Unit)，发生异常返回包含具体错误的 Result
     */
    suspend fun uploadText(
        accessToken: String,
        fileName: String,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val existingIdResult = findFileId(accessToken, fileName)
        if (existingIdResult.isFailure) {
            val error = requireNotNull(existingIdResult.exceptionOrNull()) { "Failure without exception" }
            return@withContext Result.failure(error)
        }
        val existingId = existingIdResult.getOrNull()

        try {
            if (existingId != null) {
                // 更新现有文件内容
                val url = "$UPLOAD_BASE_URL/$existingId?uploadType=media"
                val body = content.toByteArray(Charsets.UTF_8).toRequestBody(JsonMediaType)
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .patch(body)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) Result.success(Unit)
                    else Result.failure(RemoteHttpException(response.code, response.message))
                }
            } else {
                // 新建文件 (Multipart)
                val url = "$UPLOAD_BASE_URL?uploadType=multipart"
                val metadataJson = JSONObject().apply {
                    put("name", fileName)
                    put("parents", JSONArray().put("appDataFolder"))
                }.toString()

                val multipartBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addPart(metadataJson.toRequestBody(JsonMediaType))
                    .addPart(content.toByteArray(Charsets.UTF_8).toRequestBody(JsonMediaType))
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .post(multipartBody)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful || response.code == 201) Result.success(Unit)
                    else Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 从 AppData 空间下载文本内容。
     *
     * @param accessToken Google OAuth 2.0 Access Token
     * @param fileName 目标文件名
     * @return 成功返回文本内容（文件不存在时为 null），发生异常返回包含具体错误的 Result
     */
    suspend fun downloadText(
        accessToken: String,
        fileName: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val fileIdResult = findFileId(accessToken, fileName)
        if (fileIdResult.isFailure) {
            val error = requireNotNull(fileIdResult.exceptionOrNull()) { "Failure without exception" }
            return@withContext Result.failure(error)
        }
        val fileId = fileIdResult.getOrNull() ?: return@withContext Result.success(null)

        val url = "$API_BASE_URL/$fileId?alt=media"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> Result.success(response.body?.string())
                    response.code == 404 -> Result.success(null)
                    else -> Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出 AppData 空间中的所有文件名集合。
     *
     * @param accessToken Google OAuth 2.0 Access Token
     * @return 成功返回文件名集合，发生异常返回包含具体错误的 Result
     */
    suspend fun listFileNames(accessToken: String): Result<Set<String>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val url = "$API_BASE_URL?spaces=appDataFolder&pageSize=1000&fields=files(id,name)"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val bodyString = response.body?.string().orEmpty()
                    val json = JSONObject(bodyString)
                    val files = json.optJSONArray("files")
                    val names = mutableSetOf<String>()
                    if (files != null) {
                        for (i in 0 until files.length()) {
                            val name = files.getJSONObject(i).optString("name")
                            if (name.isNotBlank()) names.add(name)
                        }
                    }
                    Result.success(names)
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
     * 流式上传二进制文件到 AppData 空间。
     *
     * @param accessToken Google OAuth 2.0 Access Token
     * @param fileName 目标文件名
     * @param contentLength 文件内容字节长度，未知时为 -1
     * @param inputStreamProvider 提供原始字节流的闭包
     * @return 成功返回 Result.success(Unit)，发生异常返回包含具体错误的 Result
     */
    suspend fun uploadBinary(
        accessToken: String,
        fileName: String,
        contentLength: Long = -1L,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val existingIdResult = findFileId(accessToken, fileName)
        if (existingIdResult.isFailure) {
            val error = requireNotNull(existingIdResult.exceptionOrNull()) { "Failure without exception" }
            return@withContext Result.failure(error)
        }
        val existingId = existingIdResult.getOrNull()

        val streamBody = object : RequestBody() {
            override fun contentType(): MediaType = BinaryMediaType
            override fun contentLength(): Long = contentLength
            override fun writeTo(sink: BufferedSink) {
                inputStreamProvider().use { input ->
                    sink.writeAll(input.source())
                }
            }
        }

        try {
            if (existingId != null) {
                val url = "$UPLOAD_BASE_URL/$existingId?uploadType=media"
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .patch(streamBody)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) Result.success(Unit)
                    else Result.failure(RemoteHttpException(response.code, response.message))
                }
            } else {
                val url = "$UPLOAD_BASE_URL?uploadType=multipart"
                val metadataJson = JSONObject().apply {
                    put("name", fileName)
                    put("parents", JSONArray().put("appDataFolder"))
                }.toString()

                val multipartBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addPart(metadataJson.toRequestBody(JsonMediaType))
                    .addPart(streamBody)
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .post(multipartBody)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful || response.code == 201) Result.success(Unit)
                    else Result.failure(RemoteHttpException(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 从 AppData 空间下载二进制文件并流式写入本地目标文件。
     *
     * @param accessToken Google OAuth 2.0 Access Token
     * @param fileName 远端文件名
     * @param targetFile 本地目标写入文件
     * @return 成功下载返回 true，若远端文件不存在返回 false，发生异常返回包含具体错误的 Result
     */
    suspend fun downloadBinary(
        accessToken: String,
        fileName: String,
        targetFile: File
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val fileIdResult = findFileId(accessToken, fileName)
        if (fileIdResult.isFailure) {
            val error = requireNotNull(fileIdResult.exceptionOrNull()) { "Failure without exception" }
            return@withContext Result.failure(error)
        }
        val fileId = fileIdResult.getOrNull() ?: return@withContext Result.success(false)

        val url = "$API_BASE_URL/$fileId?alt=media"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        try {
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
