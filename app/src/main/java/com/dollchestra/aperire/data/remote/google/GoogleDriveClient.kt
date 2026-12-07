package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class DriveChildrenPageRequest(
    val parentFolderId: String,
    val pageToken: String? = null
)

data class DriveChildrenPageResult(
    val parentFolderId: String,
    val entries: List<RemoteFileEntry> = emptyList(),
    val nextPageToken: String? = null,
    val canonicalParentId: String? = null,
    val error: Throwable? = null
)

data class DriveChangeItem(
    val fileId: String,
    val removed: Boolean,
    val trashed: Boolean = false,
    val name: String? = null,
    val isDirectory: Boolean = false,
    val isGoogleWorkspaceDoc: Boolean = false,
    val size: Long = 0L,
    val lastModifiedMillis: Long = 0L,
    val parents: List<String> = emptyList()
)

data class DriveChangesPage(
    val changes: List<DriveChangeItem>,
    val newStartPageToken: String
)

/**
 * Google Drive REST API v3 AppData 隐藏空间通信客户端。
 */
class GoogleDriveClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val folderResolveMutex = Mutex()
    private val resolvedFolderCache = ConcurrentHashMap<Triple<String, String, String>, String>()

    companion object {
        private const val API_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val BATCH_BASE_URL = "https://www.googleapis.com/batch/drive/v3"
        private const val CHANGES_BASE_URL = "https://www.googleapis.com/drive/v3/changes"
        private const val APP_DATA_FOLDER_SPACE = "appDataFolder"
        private const val USER_DRIVE_SPACE = "drive"
        private const val DRIVE_FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val DRIVE_ROOT_FOLDER_ID = "root"
        const val APP_LIBRARY_ROOT_FOLDER_NAME = "Aperire"
        const val APP_LIBRARY_ROOT_SENTINEL_ID = "__aperire_app_root__"
        const val MAX_BATCH_SIZE = 100
        private const val LIST_PAGE_SIZE = 1000
        private const val LIST_FIELDS = "nextPageToken,files(id,name)"
        private const val USER_DRIVE_LIST_FIELDS = "nextPageToken,files(id,name,mimeType,size,modifiedTime)"
        private const val USER_DRIVE_SCAN_LIST_FIELDS = "nextPageToken,files(id,name,mimeType,size,modifiedTime,parents)"
        private const val CHANGES_LIST_FIELDS =
            "nextPageToken,newStartPageToken,changes(fileId,removed,file(id,name,mimeType,size,modifiedTime,parents,trashed))"
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_WRITE_TIMEOUT_SECONDS = 30L
        private const val UPLOAD_WRITE_TIMEOUT_SECONDS = 120L
        private const val STREAM_BUFFER_SIZE = 32 * 1024
        private const val RESUMABLE_CHUNK_BYTES = 4 * 1024 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private const val HTTP_PARTIAL_CONTENT = 206
        private const val HTTP_RESUME_INCOMPLETE = 308
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()
        private val MultipartRelatedType = "multipart/related".toMediaType()

        fun defaultOkHttpClient(baseClient: OkHttpClient? = null): OkHttpClient =
            (baseClient?.newBuilder() ?: OkHttpClient.Builder())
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
    suspend fun listFileNames(accessToken: String): Result<Set<String>> =
        listFileIdsByName(accessToken).map { it.keys }

    /**
     * 列出 AppData 空间中的 `fileName -> fileId` 映射，避免后续按名下载/上传产生 N+1 查询。
     */
    suspend fun listFileIdsByName(accessToken: String): Result<Map<String, String>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val idsByName = LinkedHashMap<String, String>()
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
                                val id = if (item.isNull("id")) "" else item.optString("id")
                                if (name.isNotBlank()) idsByName.putIfAbsent(name, id)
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
            Result.success(idsByName)
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式上传二进制文件到 AppData 空间；[knownMissing] 为 true 时跳过前置重名查询直接创建。
     */
    suspend fun uploadBinary(
        accessToken: String,
        fileName: String,
        contentLength: Long = -1L,
        knownMissing: Boolean = false,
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
            mediaBody = streamBody,
            knownMissing = knownMissing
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
        downloadBinaryById(accessToken, fileId, targetFile)
    }

    /**
     * 按已知 AppData `fileId` 直接流式下载二进制文件，免去按名查询往返。
     */
    suspend fun downloadBinaryById(
        accessToken: String,
        fileId: String,
        targetFile: File
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        if (fileId.isBlank()) return@withContext Result.success(false)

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
        mediaBody: RequestBody,
        knownMissing: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val existingId = if (knownMissing) {
            null
        } else {
            val existingIdResult = findFileId(accessToken, fileName)
            if (existingIdResult.isFailure) {
                val error = requireNotNull(existingIdResult.exceptionOrNull()) { "Failure without exception" }
                return@withContext Result.failure(error)
            }
            existingIdResult.getOrNull()
        }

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

    /**
     * 列出用户可见 Google Drive 指定父目录下的直接子目录与文件（需要 `drive.readonly` 权限）。
     */
    suspend fun listDriveChildren(
        accessToken: String,
        parentFolderId: String = DRIVE_ROOT_FOLDER_ID
    ): Result<List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))

        val escapedParent = parentFolderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
            .replace("\\", "\\\\")
            .replace("'", "\\'")
        val entries = mutableListOf<RemoteFileEntry>()
        val seenPageTokens = mutableSetOf<String>()
        var pageToken: String? = null

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val urlBuilder = API_BASE_URL.toHttpUrl().newBuilder()
                    .addQueryParameter("spaces", USER_DRIVE_SPACE)
                    .addQueryParameter("q", "'$escapedParent' in parents and trashed=false")
                    .addQueryParameter("orderBy", "folder,name")
                    .addQueryParameter("pageSize", LIST_PAGE_SIZE.toString())
                    .addQueryParameter("fields", USER_DRIVE_LIST_FIELDS)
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
                            val id = item.optString("id").takeIf { !item.isNull("id") && it.isNotBlank() } ?: continue
                            val name = item.optString("name").takeIf { !item.isNull("name") && it.isNotBlank() } ?: continue
                            val mimeType = item.optString("mimeType").takeIf { !item.isNull("mimeType") }.orEmpty()
                            val isDir = mimeType == DRIVE_FOLDER_MIME_TYPE
                            // 跳过 Google Docs/Sheets 等无物理二进制流的虚拟文档
                            if (!isDir && mimeType.startsWith("application/vnd.google-apps.")) continue
                            val size = if (item.isNull("size")) 0L else item.optString("size").toLongOrNull() ?: 0L
                            val modifiedTimeMillis = if (item.isNull("modifiedTime")) {
                                0L
                            } else {
                                runCatching { Instant.parse(item.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L)
                            }
                            entries.add(
                                RemoteFileEntry(
                                    idOrPath = id,
                                    name = name,
                                    isDirectory = isDir,
                                    size = size,
                                    lastModifiedMillis = modifiedTimeMillis,
                                    displayPath = name
                                )
                            )
                        }
                    }
                    if (json.isNull("nextPageToken")) null
                    else json.optString("nextPageToken").takeIf { it.isNotBlank() }
                }

                if (nextToken == null) break
                if (!seenPageTokens.add(nextToken)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Duplicate pagination token returned by Google Drive")
                    )
                }
                pageToken = nextToken
            }
            Result.success(entries)
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 通过 Google Drive Batch API（`POST /batch/drive/v3`）在单次 HTTP 往返内并发列举最多 100 个父目录的一页内容。
     * 扫描场景不传 `orderBy` 以规避服务端排序延迟，并返回 `parents` 以便自动解析 `"root"` 的真实目录 ID。
     */
    suspend fun listDriveChildrenBatch(
        accessToken: String,
        requests: List<DriveChildrenPageRequest>
    ): Result<List<DriveChildrenPageResult>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        if (requests.isEmpty()) return@withContext Result.success(emptyList())
        if (requests.size == 1) {
            return@withContext listSingleScanPage(accessToken, requests.first()).map { listOf(it) }
        }
        try {
            val aggregated = ArrayList<DriveChildrenPageResult>(requests.size)
            for (chunk in requests.chunked(MAX_BATCH_SIZE)) {
                currentCoroutineContext().ensureActive()
                val chunkResult = executeBatchChunk(accessToken, chunk)
                if (chunkResult.isFailure) {
                    return@withContext Result.failure(requireNotNull(chunkResult.exceptionOrNull()))
                }
                aggregated.addAll(chunkResult.getOrThrow())
            }
            Result.success(aggregated)
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive batch JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 获取当前用户 Google Drive 的增量变更起始游标（`changes.getStartPageToken`）。
     */
    suspend fun getChangesStartPageToken(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val request = Request.Builder()
            .url("$CHANGES_BASE_URL/startPageToken")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val json = JSONObject(response.body?.string().orEmpty())
                val token = json.optString("startPageToken")
                    .takeIf { !json.isNull("startPageToken") && it.isNotBlank() }
                    ?: return@withContext Result.failure(RemoteBodyException("Missing startPageToken"))
                Result.success(token)
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive startPageToken JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 将别名目录 ID（如 `"root"`）解析为真实规范 ID，用于与 `changes.list` 返回的 `parents` 精确匹配。
     */
    suspend fun resolveCanonicalFolderId(
        accessToken: String,
        folderId: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val targetId = folderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
        val url = "$API_BASE_URL/$targetId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val json = JSONObject(response.body?.string().orEmpty())
                val resolvedId = json.optString("id")
                    .takeIf { !json.isNull("id") && it.isNotBlank() }
                    ?: return@withContext Result.failure(RemoteBodyException("Missing canonical folder ID"))
                Result.success(resolvedId)
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive folder metadata JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 拉取自 [pageToken] 以来用户 Google Drive 的全部增量变更，直到拿到最新的 `newStartPageToken`。
     */
    suspend fun listChanges(
        accessToken: String,
        pageToken: String
    ): Result<DriveChangesPage> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        if (pageToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Drive changes pageToken"))

        val collected = ArrayList<DriveChangeItem>()
        val seenTokens = HashSet<String>()
        var currentToken = pageToken

        try {
            var resolvedStartToken: String? = null
            while (resolvedStartToken == null) {
                currentCoroutineContext().ensureActive()
                if (!seenTokens.add(currentToken)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Duplicate changes pagination token returned by Google Drive")
                    )
                }
                val url = CHANGES_BASE_URL.toHttpUrl().newBuilder()
                    .addQueryParameter("pageToken", currentToken)
                    .addQueryParameter("spaces", USER_DRIVE_SPACE)
                    .addQueryParameter("pageSize", LIST_PAGE_SIZE.toString())
                    .addQueryParameter("includeRemoved", "true")
                    .addQueryParameter("fields", CHANGES_LIST_FIELDS)
                    .build()
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                val pageOutcome = okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                    }
                    parseChangesResponsePage(response.body?.string().orEmpty(), collected)
                }

                if (pageOutcome.newStartPageToken != null) {
                    resolvedStartToken = pageOutcome.newStartPageToken
                } else {
                    currentToken = pageOutcome.nextPageToken
                        ?: return@withContext Result.failure(
                            RemoteBodyException("Missing nextPageToken and newStartPageToken in Drive changes response")
                        )
                }
            }
            Result.success(
                DriveChangesPage(
                    changes = collected,
                    newStartPageToken = resolvedStartToken
                )
            )
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive changes JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun buildScanListUrl(req: DriveChildrenPageRequest) = API_BASE_URL.toHttpUrl().newBuilder().apply {
        val escapedParent = req.parentFolderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
            .replace("\\", "\\\\")
            .replace("'", "\\'")
        addQueryParameter("spaces", USER_DRIVE_SPACE)
        addQueryParameter("q", "'$escapedParent' in parents and trashed=false")
        addQueryParameter("pageSize", LIST_PAGE_SIZE.toString())
        addQueryParameter("fields", USER_DRIVE_SCAN_LIST_FIELDS)
        if (!req.pageToken.isNullOrBlank()) {
            addQueryParameter("pageToken", req.pageToken)
        }
    }.build()

    private fun listSingleScanPage(
        accessToken: String,
        req: DriveChildrenPageRequest
    ): Result<DriveChildrenPageResult> {
        val request = Request.Builder()
            .url(buildScanListUrl(req))
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                } else {
                    Result.success(parseScanPageJson(req.parentFolderId, response.body?.string().orEmpty()))
                }
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun executeBatchChunk(
        accessToken: String,
        chunk: List<DriveChildrenPageRequest>
    ): Result<List<DriveChildrenPageResult>> {
        val boundary = "batch_aperire_${UUID.randomUUID().toString().replace("-", "")}"
        val payload = buildBatchMultipartPayload(chunk, boundary)
        val request = Request.Builder()
            .url(BATCH_BASE_URL)
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody("multipart/mixed; boundary=$boundary".toMediaType()))
            .build()

        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
            val respBoundary = extractMultipartBoundary(response.header("Content-Type"))
                ?: return Result.failure(RemoteBodyException("Missing multipart boundary in Drive batch response"))
            val bodyString = response.body?.string().orEmpty()
            Result.success(parseBatchMultipartResponse(bodyString, respBoundary, chunk))
        }
    }

    private fun buildBatchMultipartPayload(
        chunk: List<DriveChildrenPageRequest>,
        boundary: String
    ): String = buildString(chunk.size * 256) {
        chunk.forEachIndexed { idx, req ->
            val url = buildScanListUrl(req)
            val relativeTarget = buildString {
                append(url.encodedPath)
                url.encodedQuery?.let { query ->
                    append('?')
                    append(query)
                }
            }
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/http\r\n")
            append("Content-ID: <item-").append(idx).append(">\r\n")
            append("\r\n")
            append("GET ").append(relativeTarget).append(" HTTP/1.1\r\n")
            append("\r\n")
        }
        append("--").append(boundary).append("--\r\n")
    }

    private fun parseBatchMultipartResponse(
        rawBody: String,
        boundary: String,
        chunk: List<DriveChildrenPageRequest>
    ): List<DriveChildrenPageResult> {
        val results = arrayOfNulls<DriveChildrenPageResult>(chunk.size)
        val delimiter = "--$boundary"
        val sections = rawBody.split(delimiter)
        var fallbackIndex = 0
        for (rawSection in sections) {
            val section = rawSection.trimStart('\r', '\n')
            if (section.isEmpty() || section.startsWith("--")) continue
            val (partHeaders, innerHttp) = splitHeaderAndBody(section) ?: continue
            val resolvedIndex = parseBatchContentIdIndex(partHeaders) ?: fallbackIndex
            fallbackIndex++
            if (resolvedIndex !in chunk.indices) continue
            val req = chunk[resolvedIndex]
            results[resolvedIndex] = parseBatchInnerHttp(req.parentFolderId, innerHttp.trimStart('\r', '\n'))
        }
        return chunk.indices.map { i ->
            results[i] ?: DriveChildrenPageResult(
                parentFolderId = chunk[i].parentFolderId,
                error = RemoteBodyException("Missing batch part response for index $i")
            )
        }
    }

    private fun parseBatchInnerHttp(
        parentFolderId: String,
        innerHttp: String
    ): DriveChildrenPageResult {
        val statusEnd = innerHttp.indexOf('\n')
        if (statusEnd <= 0) {
            return DriveChildrenPageResult(
                parentFolderId = parentFolderId,
                error = RemoteBodyException("Malformed inner HTTP status in batch part")
            )
        }
        val statusLine = innerHttp.substring(0, statusEnd).trimEnd('\r')
        val statusTokens = statusLine.split(' ', limit = 3)
        val statusCode = statusTokens.getOrNull(1)?.toIntOrNull()
            ?: return DriveChildrenPageResult(
                parentFolderId = parentFolderId,
                error = RemoteBodyException("Unparseable inner HTTP status: $statusLine")
            )
        val statusMessage = statusTokens.getOrNull(2).orEmpty()
        val afterStatus = innerHttp.substring(statusEnd + 1)
        val bodyText = splitHeaderAndBody(afterStatus)?.second?.trim().orEmpty()
        if (statusCode !in 200..299) {
            return DriveChildrenPageResult(
                parentFolderId = parentFolderId,
                error = RemoteSyncException.fromHttpCode(statusCode, statusMessage)
            )
        }
        return runCatching {
            parseScanPageJson(parentFolderId, bodyText)
        }.getOrElse { t ->
            DriveChildrenPageResult(
                parentFolderId = parentFolderId,
                error = RemoteBodyException("Invalid JSON in batch part: ${t.message}", t)
            )
        }
    }

    private fun parseScanPageJson(
        parentFolderId: String,
        bodyString: String
    ): DriveChildrenPageResult {
        val json = JSONObject(bodyString)
        val files = json.optJSONArray("files")
        val entries = ArrayList<RemoteFileEntry>(files?.length() ?: 0)
        var canonicalParentId: String? = null
        if (files != null) {
            for (i in 0 until files.length()) {
                val item = files.getJSONObject(i)
                if (canonicalParentId == null) {
                    canonicalParentId = extractFirstParentId(item)
                }
                val entry = parseDriveRemoteFileEntry(item) ?: continue
                entries.add(entry)
            }
        }
        val nextToken = if (json.isNull("nextPageToken")) null
        else json.optString("nextPageToken").takeIf { it.isNotBlank() }
        return DriveChildrenPageResult(
            parentFolderId = parentFolderId,
            entries = entries,
            nextPageToken = nextToken,
            canonicalParentId = canonicalParentId
        )
    }

    private fun parseDriveRemoteFileEntry(item: JSONObject): RemoteFileEntry? {
        val id = item.optString("id").takeIf { !item.isNull("id") && it.isNotBlank() } ?: return null
        val name = item.optString("name").takeIf { !item.isNull("name") && it.isNotBlank() } ?: return null
        val mimeType = item.optString("mimeType").takeIf { !item.isNull("mimeType") }.orEmpty()
        val isDir = mimeType == DRIVE_FOLDER_MIME_TYPE
        if (!isDir && mimeType.startsWith("application/vnd.google-apps.")) return null
        val size = if (item.isNull("size")) 0L else item.optString("size").toLongOrNull() ?: 0L
        val modifiedTimeMillis = parseDriveModifiedTime(item)
        return RemoteFileEntry(
            idOrPath = id,
            name = name,
            isDirectory = isDir,
            size = size,
            lastModifiedMillis = modifiedTimeMillis,
            displayPath = name
        )
    }

    private data class ChangesPageOutcome(
        val nextPageToken: String?,
        val newStartPageToken: String?
    )

    private fun parseChangesResponsePage(
        bodyString: String,
        outChanges: MutableList<DriveChangeItem>
    ): ChangesPageOutcome {
        val json = JSONObject(bodyString)
        val changesArray = json.optJSONArray("changes")
        if (changesArray != null) {
            for (i in 0 until changesArray.length()) {
                val obj = changesArray.getJSONObject(i)
                val fileId = obj.optString("fileId").takeIf { !obj.isNull("fileId") && it.isNotBlank() } ?: continue
                val removed = obj.optBoolean("removed", false)
                val fileObj = if (obj.isNull("file")) null else obj.optJSONObject("file")
                if (fileObj == null) {
                    outChanges.add(DriveChangeItem(fileId = fileId, removed = removed))
                    continue
                }
                val mimeType = fileObj.optString("mimeType").takeIf { !fileObj.isNull("mimeType") }.orEmpty()
                val isDir = mimeType == DRIVE_FOLDER_MIME_TYPE
                val isWorkspaceDoc = !isDir && mimeType.startsWith("application/vnd.google-apps.")
                val parents = extractParentIds(fileObj)
                outChanges.add(
                    DriveChangeItem(
                        fileId = fileId,
                        removed = removed,
                        trashed = fileObj.optBoolean("trashed", false),
                        name = fileObj.optString("name").takeIf { !fileObj.isNull("name") && it.isNotBlank() },
                        isDirectory = isDir,
                        isGoogleWorkspaceDoc = isWorkspaceDoc,
                        size = if (fileObj.isNull("size")) 0L else fileObj.optString("size").toLongOrNull() ?: 0L,
                        lastModifiedMillis = parseDriveModifiedTime(fileObj),
                        parents = parents
                    )
                )
            }
        }
        val nextToken = if (json.isNull("nextPageToken")) null
        else json.optString("nextPageToken").takeIf { it.isNotBlank() }
        val newStart = if (json.isNull("newStartPageToken")) null
        else json.optString("newStartPageToken").takeIf { it.isNotBlank() }
        return ChangesPageOutcome(nextPageToken = nextToken, newStartPageToken = newStart)
    }

    private fun parseDriveModifiedTime(item: JSONObject): Long {
        if (item.isNull("modifiedTime")) return 0L
        return runCatching { Instant.parse(item.optString("modifiedTime")).toEpochMilli() }.getOrDefault(0L)
    }

    private fun extractFirstParentId(item: JSONObject): String? {
        val parents = if (item.isNull("parents")) null else item.optJSONArray("parents")
        if (parents == null || parents.length() == 0) return null
        return parents.optString(0).takeIf { it.isNotBlank() }
    }

    private fun extractParentIds(item: JSONObject): List<String> {
        val parents = if (item.isNull("parents")) null else item.optJSONArray("parents")
        if (parents == null || parents.length() == 0) return emptyList()
        val list = ArrayList<String>(parents.length())
        for (i in 0 until parents.length()) {
            val id = parents.optString(i)
            if (id.isNotBlank()) list.add(id)
        }
        return list
    }

    private fun extractMultipartBoundary(contentType: String?): String? {
        if (contentType.isNullOrBlank()) return null
        for (part in contentType.split(';')) {
            val trimmed = part.trim()
            if (trimmed.startsWith("boundary=", ignoreCase = true)) {
                return trimmed.substringAfter('=').trim().trim('"').takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    private fun parseBatchContentIdIndex(headers: String): Int? {
        for (line in headers.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Content-ID:", ignoreCase = true)) {
                val value = trimmed.substringAfter(':').trim().trim('<', '>')
                return value.substringAfterLast('-').toIntOrNull()
            }
        }
        return null
    }

    private fun splitHeaderAndBody(text: String): Pair<String, String>? {
        val crlfIdx = text.indexOf("\r\n\r\n")
        if (crlfIdx >= 0) {
            return text.substring(0, crlfIdx) to text.substring(crlfIdx + 4)
        }
        val lfIdx = text.indexOf("\n\n")
        if (lfIdx >= 0) {
            return text.substring(0, lfIdx) to text.substring(lfIdx + 2)
        }
        return null
    }

    /**
     * 按文件 ID 从用户 Google Drive 流式下载二进制文件，支持断点续传（HTTP Range）与实时字节进度回调。
     */
    suspend fun downloadDriveFileWithProgress(
        accessToken: String,
        fileId: String,
        targetFile: File,
        resumeFromExisting: Boolean = false,
        deletePartialOnCancel: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        if (fileId.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google Drive file ID"))

        val url = "$API_BASE_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()

        val existingBytes = if (resumeFromExisting && targetFile.isFile) targetFile.length() else 0L
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = okHttpClient.newCall(requestBuilder.build())
        try {
            call.execute().use { response ->
                if (response.code == HTTP_RANGE_NOT_SATISFIABLE && existingBytes > 0L) {
                    targetFile.delete()
                    return@withContext downloadDriveFileWithProgress(
                        accessToken = accessToken,
                        fileId = fileId,
                        targetFile = targetFile,
                        resumeFromExisting = false,
                        deletePartialOnCancel = deletePartialOnCancel,
                        onProgress = onProgress
                    )
                }
                if (!response.isSuccessful && response.code != HTTP_PARTIAL_CONTENT) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val body = response.body ?: return@withContext Result.failure(RemoteBodyException("Empty response body"))
                val isAppending = response.code == HTTP_PARTIAL_CONTENT && existingBytes > 0L
                val startOffset = if (isAppending) existingBytes else 0L
                val contentLength = body.contentLength()
                val totalBytes = if (contentLength > 0L) startOffset + contentLength else -1L

                targetFile.parentFile?.mkdirs()
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                var downloaded = startOffset
                var lastEmitTime = 0L

                try {
                    body.byteStream().use { input ->
                        FileOutputStream(targetFile, isAppending).use { output ->
                            onProgress(downloaded, totalBytes)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastEmitTime = now
                                    onProgress(downloaded, totalBytes)
                                }
                            }
                            output.flush()
                        }
                    }
                    onProgress(downloaded, totalBytes)
                    Result.success(Unit)
                } catch (ce: CancellationException) {
                    call.cancel()
                    if (deletePartialOnCancel) targetFile.delete()
                    throw ce
                } catch (t: Throwable) {
                    targetFile.delete()
                    throw t
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 查找用户 Google Drive 根目录下的 Aperire 专属书库文件夹 ID（不存在时返回 `null`，不自动创建）。
     */
    suspend fun findAppLibraryRootFolderId(
        accessToken: String,
        cacheNamespace: String = ""
    ): Result<String?> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        folderResolveMutex.withLock {
            val cacheKey = Triple(cacheNamespace, DRIVE_ROOT_FOLDER_ID, APP_LIBRARY_ROOT_FOLDER_NAME)
            resolvedFolderCache[cacheKey]?.let { return@withContext Result.success(it) }
            val result = findDriveFolderId(
                accessToken = accessToken,
                parentFolderId = DRIVE_ROOT_FOLDER_ID,
                folderName = APP_LIBRARY_ROOT_FOLDER_NAME
            )
            result.onSuccess { resolvedId ->
                if (!resolvedId.isNullOrBlank()) {
                    resolvedFolderCache[cacheKey] = resolvedId
                }
            }
            result
        }
    }

    /**
     * 定位或在根目录自动创建 Aperire 专属书库文件夹，返回其规范 `folderId`。
     */
    suspend fun ensureAppLibraryRootFolderId(
        accessToken: String,
        cacheNamespace: String = ""
    ): Result<String> = ensureDriveFolderPath(
        accessToken = accessToken,
        rootParentFolderId = DRIVE_ROOT_FOLDER_ID,
        relativeSubdirectories = listOf(APP_LIBRARY_ROOT_FOLDER_NAME),
        cacheNamespace = cacheNamespace
    )

    /**
     * 在用户可见 Google Drive 指定父目录下逐级确保多级子文件夹存在并返回最深层 `folderId`。
     *
     * 通过 [folderResolveMutex] 串行化并按 `(cacheNamespace, parentId, name)` 缓存已解析目录，
     * 防止并发上传同一本地子目录的多本书时在 Google Drive 创建同名重复文件夹。
     */
    suspend fun ensureDriveFolderPath(
        accessToken: String,
        rootParentFolderId: String,
        relativeSubdirectories: List<String>,
        cacheNamespace: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        val cleanSegments = relativeSubdirectories.map { it.trim() }.filter { it.isNotEmpty() }
        val resolvedRoot = rootParentFolderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
        if (cleanSegments.isEmpty()) return@withContext Result.success(resolvedRoot)

        folderResolveMutex.withLock {
            var currentParentId = resolvedRoot
            for (segment in cleanSegments) {
                currentCoroutineContext().ensureActive()
                val cacheKey = Triple(cacheNamespace, currentParentId, segment)
                val cachedId = resolvedFolderCache[cacheKey]
                if (cachedId != null) {
                    currentParentId = cachedId
                    continue
                }

                val existingResult = findDriveFolderId(
                    accessToken = accessToken,
                    parentFolderId = currentParentId,
                    folderName = segment
                )
                if (existingResult.isFailure) {
                    return@withContext Result.failure(requireNotNull(existingResult.exceptionOrNull()))
                }
                val resolvedId = existingResult.getOrNull() ?: run {
                    val createdResult = createDriveFolder(
                        accessToken = accessToken,
                        parentFolderId = currentParentId,
                        folderName = segment
                    )
                    if (createdResult.isFailure) {
                        return@withContext Result.failure(requireNotNull(createdResult.exceptionOrNull()))
                    }
                    createdResult.getOrThrow()
                }

                resolvedFolderCache[cacheKey] = resolvedId
                currentParentId = resolvedId
            }
            Result.success(currentParentId)
        }
    }

    private fun findDriveFolderId(
        accessToken: String,
        parentFolderId: String,
        folderName: String
    ): Result<String?> {
        val escapedParent = parentFolderId.replace("\\", "\\\\").replace("'", "\\'")
        val escapedName = folderName.replace("\\", "\\\\").replace("'", "\\'")
        val url = API_BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("spaces", USER_DRIVE_SPACE)
            .addQueryParameter(
                "q",
                "'$escapedParent' in parents and name='$escapedName' and mimeType='$DRIVE_FOLDER_MIME_TYPE' and trashed=false"
            )
            .addQueryParameter("pageSize", "50")
            .addQueryParameter("fields", "files(id,name)")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                Result.success(parseLowestFolderId(response.body?.string().orEmpty()))
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun parseLowestFolderId(bodyString: String): String? {
        val files = JSONObject(bodyString).optJSONArray("files") ?: return null
        var chosenId: String? = null
        for (i in 0 until files.length()) {
            val item = files.getJSONObject(i)
            val candidate = if (item.isNull("id")) null else item.optString("id").takeIf { it.isNotBlank() }
            if (candidate != null && (chosenId == null || candidate < chosenId)) {
                chosenId = candidate
            }
        }
        return chosenId
    }

    private fun createDriveFolder(
        accessToken: String,
        parentFolderId: String,
        folderName: String
    ): Result<String> {
        val url = API_BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id,name")
            .build()
        val payload = JSONObject().apply {
            put("name", folderName)
            put("mimeType", DRIVE_FOLDER_MIME_TYPE)
            put("parents", JSONArray().put(parentFolderId))
        }.toString()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody(JsonMediaType))
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val id = parseUploadedFileId(response.body?.string().orEmpty())
                    ?: return Result.failure(RemoteBodyException("Missing created folder ID"))
                Result.success(id)
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    fun invalidateFolderCache(cacheNamespace: String = "") {
        if (cacheNamespace.isEmpty()) {
            resolvedFolderCache.clear()
        } else {
            resolvedFolderCache.keys.removeIf { it.first == cacheNamespace }
        }
    }

    /**
     * 使用 Google Drive Resumable Upload API 向用户可见目录分块流式上传书籍文件，
     * 返回创建成功的远端 `fileId`（用于构造 `gdrive://<fileId>` 来源锚点）。
     */
    suspend fun uploadDriveFileWithProgress(
        accessToken: String,
        parentFolderId: String,
        fileName: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing Google access token"))
        if (fileName.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing upload file name"))

        val uploadClient = okHttpClient.newBuilder()
            .writeTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
        val job = currentCoroutineContext()[Job]
        val activeCall = AtomicReference<Call?>(null)
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                activeCall.get()?.cancel()
            }
        }

        try {
            val initUrl = UPLOAD_BASE_URL.toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "resumable")
                .addQueryParameter("fields", "id,name")
                .build()
            val resolvedParent = parentFolderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
            val metadataJson = JSONObject().apply {
                put("name", fileName)
                put("parents", JSONArray().put(resolvedParent))
            }.toString()

            val initReqBuilder = Request.Builder()
                .url(initUrl)
                .header("Authorization", "Bearer $accessToken")
                .header("X-Upload-Content-Type", BinaryMediaType.toString())
                .post(metadataJson.toRequestBody(JsonMediaType))
            if (contentLength > 0L) {
                initReqBuilder.header("X-Upload-Content-Length", contentLength.toString())
            }

            val initCall = uploadClient.newCall(initReqBuilder.build())
            activeCall.set(initCall)
            val sessionUri = initCall.execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        RemoteSyncException.fromHttpCode(response.code, response.message)
                    )
                }
                val rawSessionUri = response.header("Location")?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.failure(
                        RemoteBodyException("Missing resumable upload session URI")
                    )
                val parsedSessionUri = rawSessionUri.toHttpUrlOrNull()
                val isTrustedSessionHost = parsedSessionUri != null &&
                    parsedSessionUri.isHttps &&
                    (parsedSessionUri.host.equals("googleapis.com", ignoreCase = true) ||
                        parsedSessionUri.host.endsWith(".googleapis.com", ignoreCase = true))
                if (!isTrustedSessionHost) {
                    return@withContext Result.failure(
                        RemoteBodyException("Untrusted resumable upload session URI")
                    )
                }
                rawSessionUri
            }

            onProgress(0L, contentLength)
            if (contentLength <= 0L) {
                var uploaded = 0L
                var lastEmit = 0L
                val streamBody = object : RequestBody() {
                    override fun contentType(): MediaType = BinaryMediaType
                    override fun contentLength(): Long = -1L
                    override fun writeTo(sink: BufferedSink) {
                        val buffer = ByteArray(STREAM_BUFFER_SIZE)
                        inputStreamProvider().use { input ->
                            while (true) {
                                if (job?.isActive == false) throw CancellationException("Upload cancelled")
                                val read = input.read(buffer)
                                if (read == -1) break
                                sink.write(buffer, 0, read)
                                uploaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastEmit = now
                                    onProgress(uploaded, contentLength)
                                }
                            }
                            sink.flush()
                        }
                    }
                }
                val putReq = Request.Builder()
                    .url(sessionUri)
                    .header("Authorization", "Bearer $accessToken")
                    .put(streamBody)
                    .build()
                val putCall = uploadClient.newCall(putReq)
                activeCall.set(putCall)
                return@withContext putCall.execute().use { response ->
                    if (!response.isSuccessful) {
                        Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                    } else {
                        val fileId = parseUploadedFileId(response.body?.string().orEmpty())
                            ?: return@use Result.failure(RemoteBodyException("Missing uploaded file ID"))
                        onProgress(uploaded, uploaded)
                        Result.success(fileId)
                    }
                }
            }

            val chunkBuffer = ByteArray(RESUMABLE_CHUNK_BYTES)
            var offset = 0L
            var lastEmit = 0L
            var uploadedFileId: String? = null

            inputStreamProvider().use { input ->
                while (offset < contentLength) {
                    currentCoroutineContext().ensureActive()
                    val remaining = (contentLength - offset).coerceAtMost(RESUMABLE_CHUNK_BYTES.toLong()).toInt()
                    var chunkFilled = 0
                    while (chunkFilled < remaining) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(chunkBuffer, chunkFilled, remaining - chunkFilled)
                        if (read == -1) break
                        chunkFilled += read
                    }
                    if (chunkFilled == 0) {
                        return@withContext Result.failure(
                            RemoteBodyException("Unexpected EOF while reading upload stream at $offset / $contentLength")
                        )
                    }

                    val chunkStart = offset
                    val chunkEnd = offset + chunkFilled - 1L
                    val chunkSize = chunkFilled
                    val chunkBody = object : RequestBody() {
                        override fun contentType(): MediaType = BinaryMediaType
                        override fun contentLength(): Long = chunkSize.toLong()
                        override fun writeTo(sink: BufferedSink) {
                            var written = 0
                            while (written < chunkSize) {
                                if (job?.isActive == false) throw CancellationException("Upload cancelled")
                                val step = (chunkSize - written).coerceAtMost(STREAM_BUFFER_SIZE)
                                sink.write(chunkBuffer, written, step)
                                written += step
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastEmit = now
                                    onProgress(chunkStart + written, contentLength)
                                }
                            }
                            sink.flush()
                        }
                    }

                    val chunkReq = Request.Builder()
                        .url(sessionUri)
                        .header("Authorization", "Bearer $accessToken")
                        .header("Content-Range", "bytes $chunkStart-$chunkEnd/$contentLength")
                        .put(chunkBody)
                        .build()
                    val chunkCall = uploadClient.newCall(chunkReq)
                    activeCall.set(chunkCall)
                    chunkCall.execute().use { response ->
                        when {
                            response.code == HTTP_RESUME_INCOMPLETE -> {
                                offset = chunkEnd + 1L
                                onProgress(offset, contentLength)
                            }
                            response.isSuccessful -> {
                                uploadedFileId = parseUploadedFileId(response.body?.string().orEmpty())
                                offset = chunkEnd + 1L
                                onProgress(offset, contentLength)
                            }
                            else -> {
                                return@withContext Result.failure(
                                    RemoteSyncException.fromHttpCode(response.code, response.message)
                                )
                            }
                        }
                    }
                }
            }

            val resolvedId = uploadedFileId
                ?: return@withContext Result.failure(RemoteBodyException("Missing uploaded file ID"))
            Result.success(resolvedId)
        } catch (ce: CancellationException) {
            activeCall.get()?.cancel()
            throw ce
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google Drive response JSON: ${e.message}", e))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun parseUploadedFileId(bodyString: String): String? {
        if (bodyString.isBlank()) return null
        val json = JSONObject(bodyString)
        return if (json.isNull("id")) null else json.optString("id").takeIf { it.isNotBlank() }
    }
}
