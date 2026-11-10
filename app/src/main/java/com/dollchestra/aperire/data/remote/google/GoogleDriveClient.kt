package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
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
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Google Drive REST API v3 AppData 隐藏空间通信客户端。
 */
class GoogleDriveClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private const val API_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val APP_DATA_FOLDER_SPACE = "appDataFolder"
        private const val LIST_PAGE_SIZE = 1000
        private const val LIST_FIELDS = "nextPageToken,files(id,name)"
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_WRITE_TIMEOUT_SECONDS = 30L
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()
        private val MultipartRelatedType = "multipart/related".toMediaType()

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * 在 AppData 隐藏空间中根据文件名查询对应的文件 ID。
     */
    suspend fun findFileId(accessToken: String, fileName: String): Result<String?> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val escapedName = fileName.replace("\\", "\\\\").replace("'", "\\'")
        val url = API_BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("spaces", APP_DATA_FOLDER_SPACE)
            .addQueryParameter("q", "name='$escapedName' and trashed=false")
            .addQueryParameter("fields", "files(id,name)")
            .build()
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
                        val first = files.getJSONObject(0)
                        val id = if (first.isNull("id")) null else first.optString("id").takeIf { it.isNotBlank() }
                        Result.success(id)
                    } else {
                        Result.success(null)
                    }
                } else {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 上传或覆盖文本/JSON 内容到 AppData 空间。
     */
    suspend fun uploadText(
        accessToken: String,
        fileName: String,
        content: String
    ): Result<Unit> = executeUpload(
        accessToken = accessToken,
        fileName = fileName,
        mediaBody = content.toByteArray(Charsets.UTF_8).toRequestBody(JsonMediaType)
    )

    /**
     * 从 AppData 空间下载文本内容。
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

        val url = "$API_BASE_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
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
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出 AppData 空间中的所有文件名集合。
     */
    suspend fun listFileNames(accessToken: String): Result<Set<String>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val names = mutableSetOf<String>()
        val seenPageTokens = mutableSetOf<String>()
        var pageToken: String? = null

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val urlBuilder = API_BASE_URL.toHttpUrl().newBuilder()
                    .addQueryParameter("spaces", APP_DATA_FOLDER_SPACE)
                    .addQueryParameter("pageSize", LIST_PAGE_SIZE.toString())
                    .addQueryParameter("fields", LIST_FIELDS)
                if (!pageToken.isNullOrBlank()) {
                    urlBuilder.addQueryParameter("pageToken", pageToken)
                }
                val request = Request.Builder()
                    .url(urlBuilder.build())
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                val nextToken = okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                    }
                    val bodyString = response.body?.string().orEmpty()
                    val json = JSONObject(bodyString)
                    val files = json.optJSONArray("files")
                    if (files != null) {
                        for (i in 0 until files.length()) {
                            val item = files.getJSONObject(i)
                            if (!item.isNull("name")) {
                                val name = item.optString("name")
                                if (name.isNotBlank()) names.add(name)
                            }
                        }
                    }
                    if (json.isNull("nextPageToken")) {
                        null
                    } else {
                        json.optString("nextPageToken").takeIf { it.isNotBlank() }
                    }
                }

                if (nextToken == null) break
                if (!seenPageTokens.add(nextToken)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Duplicate pagination token returned by Google Drive")
                    )
                }
                pageToken = nextToken
            }
            Result.success(names)
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式上传二进制文件到 AppData 空间。
     */
    suspend fun uploadBinary(
        accessToken: String,
        fileName: String,
        contentLength: Long = -1L,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> {
        val streamBody = object : RequestBody() {
            override fun contentType(): MediaType = BinaryMediaType
            override fun contentLength(): Long = contentLength
            override fun writeTo(sink: BufferedSink) {
                inputStreamProvider().use { input ->
                    sink.writeAll(input.source())
                }
            }
        }
        return executeUpload(
            accessToken = accessToken,
            fileName = fileName,
            mediaBody = streamBody
        )
    }

    /**
     * 从 AppData 空间下载二进制文件并流式写入本地目标文件。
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

        val url = "$API_BASE_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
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
                        try {
                            body.byteStream().use { input ->
                                FileOutputStream(targetFile).use { output ->
                                    input.copyTo(output)
                                }
                            }
                            Result.success(true)
                        } catch (e: Throwable) {
                            targetFile.delete()
                            throw e
                        }
                    }
                    response.code == 404 -> Result.success(false)
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private suspend fun executeUpload(
        accessToken: String,
        fileName: String,
        mediaBody: RequestBody
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val existingIdResult = findFileId(accessToken, fileName)
        if (existingIdResult.isFailure) {
            val error = requireNotNull(existingIdResult.exceptionOrNull()) { "Failure without exception" }
            return@withContext Result.failure(error)
        }
        val existingId = existingIdResult.getOrNull()

        val request = if (existingId != null) {
            val url = "$UPLOAD_BASE_URL/$existingId".toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "media")
                .build()
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .patch(mediaBody)
                .build()
        } else {
            val url = UPLOAD_BASE_URL.toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "multipart")
                .build()
            val metadataJson = JSONObject().apply {
                put("name", fileName)
                put("parents", JSONArray().put("appDataFolder"))
            }.toString()

            val multipartBody = MultipartBody.Builder()
                .setType(MultipartRelatedType)
                .addPart(metadataJson.toRequestBody(JsonMediaType))
                .addPart(mediaBody)
                .build()

            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .post(multipartBody)
                .build()
        }

        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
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
     * 删除 AppData 空间中的指定文件。
     */
    suspend fun deleteFile(accessToken: String, fileName: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val fileIdResult = findFileId(accessToken, fileName)
        if (fileIdResult.isFailure) {
            val error = requireNotNull(fileIdResult.exceptionOrNull()) { "Failure without exception" }
            return@withContext Result.failure(error)
        }
        val fileId = fileIdResult.getOrNull() ?: return@withContext Result.success(Unit)
        val url = "$API_BASE_URL/$fileId".toHttpUrl()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == 404) {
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
}
