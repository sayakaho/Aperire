package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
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
 * 专为 Google Drive REST API v3 定制的轻量通信客户端（基于 OkHttp 实现）
 * 专注于 AppData 专属隐藏私有空间的快照管理
 */
class GoogleDriveClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private const val API_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * 在 AppData 空间查找指定文件名的文件 ID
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
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 上传/覆盖文本内容（如 sync_metadata.json）到 AppData 空间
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
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 从 AppData 空间下载文本内容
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
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出 AppData 空间中的所有文件名集合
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
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式上传二进制文件到 AppData 空间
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
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 从 AppData 空间下载二进制文件到本地目标文件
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
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }
}
