package com.dollchestra.aperire.data.remote.onedrive

import com.dollchestra.aperire.data.remote.RemoteBodyException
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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * OneDrive 大文件断点下载、多级目录保障与 320KiB 分片上传协作者。
 */
internal class OneDriveTransferDelegate(
    private val okHttpClient: OkHttpClient,
    private val normalizedBase: String
) {
    private val folderResolveMutex = Mutex()
    private val resolvedFolderCache = ConcurrentHashMap<Triple<String, String, String>, String>()

    suspend fun downloadDriveFileWithProgress(
        accessToken: String,
        itemId: String,
        targetFile: File,
        resumeFromExisting: Boolean,
        deletePartialOnCancel: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        if (itemId.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive item ID"))

        val target = resolveDownloadUrl(accessToken, itemId).getOrElse {
            return@withContext Result.failure(it)
        }
        downloadFromResolvedUrl(
            target = target,
            accessToken = accessToken,
            targetFile = targetFile,
            resumeFromExisting = resumeFromExisting,
            deletePartialOnCancel = deletePartialOnCancel,
            onProgress = onProgress
        )
    }

    suspend fun ensureDriveFolderPath(
        accessToken: String,
        rootParentFolderId: String,
        relativeSubdirectories: List<String>,
        cacheNamespace: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val cleanSegments = relativeSubdirectories.map { it.trim() }.filter { it.isNotEmpty() }
        val resolvedRoot = rootParentFolderId.ifBlank { OneDriveClient.DRIVE_ROOT_FOLDER_ID }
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
                val resolvedId = resolveOrCreateFolder(accessToken, currentParentId, segment)
                    .getOrElse { return@withContext Result.failure(it) }
                resolvedFolderCache[cacheKey] = resolvedId
                currentParentId = resolvedId
            }
            Result.success(currentParentId)
        }
    }

    fun invalidateFolderCache(cacheNamespace: String) {
        if (cacheNamespace.isEmpty()) {
            resolvedFolderCache.clear()
        } else {
            resolvedFolderCache.keys.removeIf { it.first == cacheNamespace }
        }
    }

    suspend fun uploadDriveFileWithProgress(
        accessToken: String,
        parentFolderId: String,
        fileName: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        if (fileName.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing upload file name"))

        val itemPathPrefix = buildItemPathPrefix(parentFolderId, fileName)
        if (contentLength in 1..SIMPLE_UPLOAD_MAX_BYTES) {
            return@withContext uploadSimpleDriveFile(
                accessToken = accessToken,
                uploadUrl = "$itemPathPrefix/content",
                contentLength = contentLength,
                inputStreamProvider = inputStreamProvider,
                onProgress = onProgress
            )
        }

        if (contentLength > 0L) {
            return@withContext uploadViaSession(
                accessToken = accessToken,
                sessionCreateUrl = "$itemPathPrefix/createUploadSession",
                conflictBehavior = "rename",
                contentLength = contentLength,
                inputStreamProvider = inputStreamProvider,
                onProgress = onProgress
            )
        }

        uploadUnknownLengthDriveFile(
            accessToken = accessToken,
            itemPathPrefix = itemPathPrefix,
            inputStreamProvider = inputStreamProvider,
            onProgress = onProgress
        )
    }

    suspend fun uploadAppFolderViaSession(
        accessToken: String,
        fileName: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> {
        val encoded = OneDriveClient.encodeGraphPathSegment(fileName)
        return uploadViaSession(
            accessToken = accessToken,
            sessionCreateUrl = "$normalizedBase$APP_ROOT_PATH:/$encoded:/createUploadSession",
            conflictBehavior = "replace",
            contentLength = contentLength,
            inputStreamProvider = inputStreamProvider,
            onProgress = { _, _ -> }
        ).map { Unit }
    }

    private suspend fun uploadUnknownLengthDriveFile(
        accessToken: String,
        itemPathPrefix: String,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit
    ): Result<String> {
        val temp = try {
            File.createTempFile("onedrive_upload_", ".tmp")
        } catch (e: IOException) {
            return Result.failure(RemoteNetworkException("Failed to prepare upload buffer: ${e.message}", e))
        }
        return try {
            inputStreamProvider().use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            }
            val length = temp.length()
            if (length <= SIMPLE_UPLOAD_MAX_BYTES) {
                uploadSimpleDriveFile(
                    accessToken = accessToken,
                    uploadUrl = "$itemPathPrefix/content",
                    contentLength = length,
                    inputStreamProvider = { FileInputStream(temp) },
                    onProgress = onProgress
                )
            } else {
                uploadViaSession(
                    accessToken = accessToken,
                    sessionCreateUrl = "$itemPathPrefix/createUploadSession",
                    conflictBehavior = "rename",
                    contentLength = length,
                    inputStreamProvider = { FileInputStream(temp) },
                    onProgress = onProgress
                )
            }
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        } finally {
            temp.delete()
        }
    }

    private fun buildItemPathPrefix(parentFolderId: String, fileName: String): String {
        val resolvedParent = parentFolderId.ifBlank { OneDriveClient.DRIVE_ROOT_FOLDER_ID }
        val encodedName = OneDriveClient.encodeGraphPathSegment(fileName)
        return if (resolvedParent == OneDriveClient.DRIVE_ROOT_FOLDER_ID) {
            "$normalizedBase$USER_ROOT_PATH:/$encodedName:"
        } else {
            "$normalizedBase$USER_ITEMS_PATH/${OneDriveClient.encodeGraphPathSegment(resolvedParent)}:/$encodedName:"
        }
    }

    private data class ResolvedDownloadTarget(
        val url: String,
        val requiresAuth: Boolean
    )

    private fun resolveDownloadUrl(accessToken: String, itemId: String): Result<ResolvedDownloadTarget> {
        val metaUrl = "$normalizedBase$USER_ITEMS_PATH/${OneDriveClient.encodeGraphPathSegment(itemId)}"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("\$select", "id,size,@microsoft.graph.downloadUrl")
            .build()
        val request = Request.Builder()
            .url(metaUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val json = JSONObject(response.body?.string().orEmpty())
                val preAuthUrl = json.optString("@microsoft.graph.downloadUrl")
                    .takeIf { !json.isNull("@microsoft.graph.downloadUrl") && it.isNotBlank() }
                if (preAuthUrl != null) {
                    if (!isTrustedTransferUrl(preAuthUrl)) {
                        return Result.failure(RemoteBodyException("Untrusted OneDrive downloadUrl"))
                    }
                    Result.success(ResolvedDownloadTarget(url = preAuthUrl, requiresAuth = false))
                } else {
                    Result.success(
                        ResolvedDownloadTarget(
                            url = "$normalizedBase$USER_ITEMS_PATH/${OneDriveClient.encodeGraphPathSegment(itemId)}/content",
                            requiresAuth = true
                        )
                    )
                }
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive item metadata JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private suspend fun downloadFromResolvedUrl(
        target: ResolvedDownloadTarget,
        accessToken: String,
        targetFile: File,
        resumeFromExisting: Boolean,
        deletePartialOnCancel: Boolean,
        onProgress: (Long, Long) -> Unit
    ): Result<Unit> {
        val existingBytes = if (resumeFromExisting && targetFile.isFile) targetFile.length() else 0L
        val requestBuilder = Request.Builder().url(target.url).get()
        if (target.requiresAuth) requestBuilder.header("Authorization", "Bearer $accessToken")
        if (existingBytes > 0L) requestBuilder.header("Range", "bytes=$existingBytes-")

        val call = okHttpClient.newCall(requestBuilder.build())
        return try {
            call.execute().use { response ->
                if (response.code == HTTP_RANGE_NOT_SATISFIABLE && existingBytes > 0L) {
                    targetFile.delete()
                    return downloadFromResolvedUrl(
                        target = target,
                        accessToken = accessToken,
                        targetFile = targetFile,
                        resumeFromExisting = false,
                        deletePartialOnCancel = deletePartialOnCancel,
                        onProgress = onProgress
                    )
                }
                if (!response.isSuccessful && response.code != HTTP_PARTIAL_CONTENT) {
                    return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val body = response.body ?: return Result.failure(RemoteBodyException("Empty response body"))
                val isAppending = response.code == HTTP_PARTIAL_CONTENT && existingBytes > 0L
                val startOffset = if (isAppending) existingBytes else 0L
                val contentLength = body.contentLength()
                val totalBytes = if (contentLength > 0L) startOffset + contentLength else -1L
                streamBodyToFile(
                    inputStream = body.byteStream(),
                    targetFile = targetFile,
                    isAppending = isAppending,
                    startOffset = startOffset,
                    totalBytes = totalBytes,
                    onProgress = onProgress
                )
            }
        } catch (ce: CancellationException) {
            call.cancel()
            if (deletePartialOnCancel) targetFile.delete()
            throw ce
        } catch (e: IOException) {
            targetFile.delete()
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private suspend fun streamBodyToFile(
        inputStream: InputStream,
        targetFile: File,
        isAppending: Boolean,
        startOffset: Long,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit
    ): Result<Unit> {
        targetFile.parentFile?.mkdirs()
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var downloaded = startOffset
        var lastEmitTime = 0L
        inputStream.use { input ->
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
        return Result.success(Unit)
    }

    private fun resolveOrCreateFolder(
        accessToken: String,
        parentFolderId: String,
        segment: String
    ): Result<String> {
        val existingResult = findChildFolderId(accessToken, parentFolderId, segment)
        if (existingResult.isFailure) {
            return Result.failure(requireNotNull(existingResult.exceptionOrNull()))
        }
        return existingResult.getOrNull()?.let { Result.success(it) }
            ?: createChildFolder(accessToken, parentFolderId, segment)
    }

    private fun findChildFolderId(
        accessToken: String,
        parentFolderId: String,
        folderName: String
    ): Result<String?> {
        val basePath = buildItemPathPrefix(parentFolderId, folderName)
        val url = basePath.toHttpUrl().newBuilder()
            .addQueryParameter("\$select", "id,folder")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> Result.success(null)
                    !response.isSuccessful -> Result.failure(
                        RemoteSyncException.fromHttpCode(response.code, response.message)
                    )
                    else -> {
                        val json = JSONObject(response.body?.string().orEmpty())
                        val id = if (!json.has("folder") || json.isNull("folder")) {
                            null
                        } else {
                            json.optString("id").takeIf { !json.isNull("id") && it.isNotBlank() }
                        }
                        Result.success(id)
                    }
                }
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive folder JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun createChildFolder(
        accessToken: String,
        parentFolderId: String,
        folderName: String
    ): Result<String> {
        val url = if (parentFolderId == OneDriveClient.DRIVE_ROOT_FOLDER_ID) {
            "$normalizedBase$USER_ROOT_PATH/children"
        } else {
            "$normalizedBase$USER_ITEMS_PATH/${OneDriveClient.encodeGraphPathSegment(parentFolderId)}/children"
        }
        val payload = JSONObject().apply {
            put("name", folderName)
            put("folder", JSONObject())
            put("@microsoft.graph.conflictBehavior", "fail")
        }.toString()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody(JsonMediaType))
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.code == HTTP_CONFLICT -> {
                        val existing = findChildFolderId(accessToken, parentFolderId, folderName)
                            .getOrElse { return Result.failure(it) }
                            ?: return Result.failure(RemoteBodyException("Folder conflict without resolvable ID"))
                        Result.success(existing)
                    }
                    !response.isSuccessful -> Result.failure(
                        RemoteSyncException.fromHttpCode(response.code, response.message)
                    )
                    else -> {
                        val id = parseItemId(response.body?.string().orEmpty())
                            ?: return Result.failure(RemoteBodyException("Missing created OneDrive folder ID"))
                        Result.success(id)
                    }
                }
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive folder creation JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private suspend fun uploadSimpleDriveFile(
        accessToken: String,
        uploadUrl: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit
    ): Result<String> {
        val uploadClient = buildUploadClient()
        val job = currentCoroutineContext()[Job]
        val activeCall = AtomicReference<Call?>(null)
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) activeCall.get()?.cancel()
        }
        return try {
            onProgress(0L, contentLength)
            val body = createProgressStreamBody(contentLength, inputStreamProvider, job, onProgress)
            val request = Request.Builder()
                .url(uploadUrl)
                .header("Authorization", "Bearer $accessToken")
                .put(body)
                .build()
            val call = uploadClient.newCall(request)
            activeCall.set(call)
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                } else {
                    val itemId = parseItemId(response.body?.string().orEmpty())
                        ?: return Result.failure(RemoteBodyException("Missing uploaded OneDrive item ID"))
                    onProgress(contentLength, contentLength)
                    Result.success(itemId)
                }
            }
        } catch (ce: CancellationException) {
            activeCall.get()?.cancel()
            throw ce
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive upload JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    private suspend fun uploadViaSession(
        accessToken: String,
        sessionCreateUrl: String,
        conflictBehavior: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit
    ): Result<String> {
        val uploadClient = buildUploadClient()
        val job = currentCoroutineContext()[Job]
        val activeCall = AtomicReference<Call?>(null)
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) activeCall.get()?.cancel()
        }

        return try {
            val uploadUrl = createUploadSession(
                uploadClient = uploadClient,
                activeCall = activeCall,
                accessToken = accessToken,
                sessionCreateUrl = sessionCreateUrl,
                conflictBehavior = conflictBehavior
            ).getOrElse { return Result.failure(it) }

            sendUploadSessionChunks(
                uploadClient = uploadClient,
                activeCall = activeCall,
                job = job,
                uploadUrl = uploadUrl,
                contentLength = contentLength,
                inputStreamProvider = inputStreamProvider,
                onProgress = onProgress
            )
        } catch (ce: CancellationException) {
            activeCall.get()?.cancel()
            throw ce
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive upload session JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun createUploadSession(
        uploadClient: OkHttpClient,
        activeCall: AtomicReference<Call?>,
        accessToken: String,
        sessionCreateUrl: String,
        conflictBehavior: String
    ): Result<String> {
        val initPayload = JSONObject().apply {
            put("item", JSONObject().put("@microsoft.graph.conflictBehavior", conflictBehavior))
        }.toString()
        val initReq = Request.Builder()
            .url(sessionCreateUrl)
            .header("Authorization", "Bearer $accessToken")
            .post(initPayload.toRequestBody(JsonMediaType))
            .build()
        val initCall = uploadClient.newCall(initReq)
        activeCall.set(initCall)
        return initCall.execute().use { response ->
            if (!response.isSuccessful) {
                Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            } else {
                val json = JSONObject(response.body?.string().orEmpty())
                val uploadUrl = json.optString("uploadUrl")
                    .takeIf { !json.isNull("uploadUrl") && it.isNotBlank() }
                    ?: return Result.failure(RemoteBodyException("Missing OneDrive uploadUrl"))
                if (!isTrustedTransferUrl(uploadUrl)) {
                    return Result.failure(RemoteBodyException("Untrusted OneDrive uploadUrl"))
                }
                Result.success(uploadUrl)
            }
        }
    }

    private suspend fun sendUploadSessionChunks(
        uploadClient: OkHttpClient,
        activeCall: AtomicReference<Call?>,
        job: Job?,
        uploadUrl: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit
    ): Result<String> {
        onProgress(0L, contentLength)
        val chunkBuffer = ByteArray(UPLOAD_SESSION_CHUNK_BYTES)
        var offset = 0L
        var uploadedItemId: String? = null

        inputStreamProvider().use { input ->
            while (offset < contentLength) {
                currentCoroutineContext().ensureActive()
                val remaining = (contentLength - offset).coerceAtMost(UPLOAD_SESSION_CHUNK_BYTES.toLong()).toInt()
                val chunkFilled = readExactChunk(input, chunkBuffer, remaining)
                if (chunkFilled == 0) {
                    return Result.failure(
                        RemoteBodyException("Unexpected EOF while reading upload stream at $offset / $contentLength")
                    )
                }

                val chunkEnd = offset + chunkFilled - 1L
                val chunkBody = createChunkRequestBody(chunkBuffer, chunkFilled, offset, contentLength, job, onProgress)
                // Pre-authenticated Graph uploadUrl must NOT receive an Authorization header.
                val chunkReq = Request.Builder()
                    .url(uploadUrl)
                    .header("Content-Range", "bytes $offset-$chunkEnd/$contentLength")
                    .put(chunkBody)
                    .build()
                val chunkCall = uploadClient.newCall(chunkReq)
                activeCall.set(chunkCall)
                val responseItemId = executeChunkCall(chunkCall).getOrElse { return Result.failure(it) }
                if (responseItemId != null) uploadedItemId = responseItemId
                offset = chunkEnd + 1L
                onProgress(offset, contentLength)
            }
        }
        val resolvedId = uploadedItemId
            ?: return Result.failure(RemoteBodyException("Missing uploaded OneDrive item ID"))
        return Result.success(resolvedId)
    }

    private fun isTrustedTransferUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase()
        val baseHost = normalizedBase.toHttpUrl().host.lowercase()
        if (host == baseHost) return true
        return TRUSTED_TRANSFER_HOST_SUFFIXES.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }

    private suspend fun readExactChunk(input: InputStream, buffer: ByteArray, targetBytes: Int): Int {
        var filled = 0
        while (filled < targetBytes) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer, filled, targetBytes - filled)
            if (read == -1) break
            filled += read
        }
        return filled
    }

    private fun executeChunkCall(chunkCall: Call): Result<String?> = chunkCall.execute().use { response ->
        if (!response.isSuccessful) {
            Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
        } else if (response.code == 200 || response.code == 201) {
            Result.success(parseItemId(response.body?.string().orEmpty()))
        } else {
            Result.success(null)
        }
    }

    private fun createProgressStreamBody(
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        job: Job?,
        onProgress: (Long, Long) -> Unit
    ): RequestBody = object : RequestBody() {
        override fun contentType(): MediaType = BinaryMediaType
        override fun contentLength(): Long = contentLength
        override fun writeTo(sink: BufferedSink) {
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            var uploaded = 0L
            var lastEmit = 0L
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

    private fun createChunkRequestBody(
        chunkBuffer: ByteArray,
        chunkSize: Int,
        chunkStart: Long,
        totalLength: Long,
        job: Job?,
        onProgress: (Long, Long) -> Unit
    ): RequestBody = object : RequestBody() {
        override fun contentType(): MediaType = BinaryMediaType
        override fun contentLength(): Long = chunkSize.toLong()
        override fun writeTo(sink: BufferedSink) {
            var written = 0
            var lastEmit = 0L
            while (written < chunkSize) {
                if (job?.isActive == false) throw CancellationException("Upload cancelled")
                val step = (chunkSize - written).coerceAtMost(STREAM_BUFFER_SIZE)
                sink.write(chunkBuffer, written, step)
                written += step
                val now = System.currentTimeMillis()
                if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                    lastEmit = now
                    onProgress(chunkStart + written, totalLength)
                }
            }
            sink.flush()
        }
    }

    private fun buildUploadClient(): OkHttpClient = okHttpClient.newBuilder()
        .writeTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private fun parseItemId(bodyString: String): String? {
        if (bodyString.isBlank()) return null
        val json = JSONObject(bodyString)
        return if (json.isNull("id")) null else json.optString("id").takeIf { it.isNotBlank() }
    }

    private companion object {
        const val APP_ROOT_PATH = "/me/drive/special/approot"
        const val USER_ROOT_PATH = "/me/drive/root"
        const val USER_ITEMS_PATH = "/me/drive/items"
        const val UPLOAD_WRITE_TIMEOUT_SECONDS = 120L
        const val STREAM_BUFFER_SIZE = 32 * 1024
        const val SIMPLE_UPLOAD_MAX_BYTES = 4L * 1024L * 1024L
        const val GRAPH_CHUNK_UNIT_BYTES = 320 * 1024
        const val UPLOAD_SESSION_CHUNK_BYTES = 10 * GRAPH_CHUNK_UNIT_BYTES
        const val PROGRESS_EMIT_INTERVAL_MS = 120L
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_CONFLICT = 409
        const val HTTP_RANGE_NOT_SATISFIABLE = 416

        val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        val BinaryMediaType = "application/octet-stream".toMediaType()
        val TRUSTED_TRANSFER_HOST_SUFFIXES = listOf(
            "graph.microsoft.com",
            "sharepoint.com",
            "sharepoint.cn",
            "1drv.com",
            "onedrive.com",
            "svc.ms",
            "live.com",
            "microsoft.com",
        )
    }
}
