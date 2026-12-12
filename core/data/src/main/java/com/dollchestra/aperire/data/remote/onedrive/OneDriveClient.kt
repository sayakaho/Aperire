package com.dollchestra.aperire.data.remote.onedrive

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.data.remote.google.DriveChangeItem
import com.dollchestra.aperire.data.remote.google.DriveChangesPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.util.concurrent.TimeUnit

data class OneDriveChildrenResult(
    val entries: List<RemoteFileEntry>,
    val canonicalParentId: String? = null
)

/**
 * Microsoft Graph v1.0 OneDrive 客户端（支持 AppFolder 应用隔离同步与用户可见云盘浏览/增量扫描/断点传书）。
 */
class OneDriveClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    graphBaseUrl: String = DEFAULT_GRAPH_BASE_URL
) {
    private val normalizedBase: String = graphBaseUrl.trimEnd('/')
    private val trustedGraphBaseUrl = normalizedBase.toHttpUrl()
    private val transferDelegate = OneDriveTransferDelegate(okHttpClient, normalizedBase)

    private fun isTrustedGraphApiUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.toHttpUrlOrNull() ?: return false
        return parsed.scheme.equals(trustedGraphBaseUrl.scheme, ignoreCase = true) &&
            parsed.host.equals(trustedGraphBaseUrl.host, ignoreCase = true) &&
            parsed.port == trustedGraphBaseUrl.port
    }

    companion object {
        const val DRIVE_ROOT_FOLDER_ID = "root"
        private const val DEFAULT_GRAPH_BASE_URL = "https://graph.microsoft.com/v1.0"
        private const val APP_ROOT_PATH = "/me/drive/special/approot"
        private const val USER_ROOT_PATH = "/me/drive/root"
        private const val USER_ITEMS_PATH = "/me/drive/items"

        private const val LIST_PAGE_SIZE = 200
        private const val APP_FOLDER_PAGE_SIZE = 1000
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_WRITE_TIMEOUT_SECONDS = 30L
        private const val SIMPLE_UPLOAD_MAX_BYTES = 4L * 1024L * 1024L
        private const val MAX_AVATAR_BYTES = 8L * 1024L * 1024L

        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()

        fun defaultOkHttpClient(baseClient: OkHttpClient? = null): OkHttpClient =
            (baseClient?.newBuilder() ?: OkHttpClient.Builder())
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()

        internal fun encodeGraphPathSegment(segment: String): String {
            val bytes = segment.toByteArray(Charsets.UTF_8)
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                val isUnreserved = (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
                if (isUnreserved) {
                    sb.append(c.toChar())
                } else {
                    sb.append('%')
                    sb.append(HEX_CHARS[c ushr 4])
                    sb.append(HEX_CHARS[c and 0x0F])
                }
            }
            return sb.toString()
        }

        private val HEX_CHARS = charArrayOf(
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'
        )
    }

    // region 1. AppFolder Snapshot & Cover Sync

    suspend fun uploadText(
        accessToken: String,
        fileName: String,
        content: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size.toLong() > SIMPLE_UPLOAD_MAX_BYTES) {
            return@withContext transferDelegate.uploadAppFolderViaSession(
                accessToken = accessToken,
                fileName = fileName,
                contentLength = bytes.size.toLong(),
                inputStreamProvider = { bytes.inputStream() }
            )
        }
        val encoded = encodeGraphPathSegment(fileName)
        val request = Request.Builder()
            .url("$normalizedBase$APP_ROOT_PATH:/$encoded:/content")
            .header("Authorization", "Bearer $accessToken")
            .put(bytes.toRequestBody(JsonMediaType))
            .build()
        executeSimpleRequest(request)
    }

    suspend fun downloadText(
        accessToken: String,
        fileName: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val encoded = encodeGraphPathSegment(fileName)
        val request = Request.Builder()
            .url("$normalizedBase$APP_ROOT_PATH:/$encoded:/content")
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
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun listFileNames(accessToken: String): Result<Set<String>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))

        val names = mutableSetOf<String>()
        val seenLinks = mutableSetOf<String>()
        var nextUrl: String? = "$normalizedBase$APP_ROOT_PATH/children".toHttpUrl().newBuilder()
            .addQueryParameter("\$select", "id,name")
            .addQueryParameter("\$top", APP_FOLDER_PAGE_SIZE.toString())
            .build()
            .toString()

        try {
            while (nextUrl != null) {
                currentCoroutineContext().ensureActive()
                if (!isTrustedGraphApiUrl(nextUrl)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Untrusted pagination link returned by OneDrive")
                    )
                }
                if (!seenLinks.add(nextUrl)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Duplicate pagination link returned by OneDrive")
                    )
                }
                val request = Request.Builder()
                    .url(nextUrl)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                nextUrl = okHttpClient.newCall(request).execute().use { response ->
                    if (response.code == 404) return@withContext Result.success(emptySet())
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            RemoteSyncException.fromHttpCode(response.code, response.message)
                        )
                    }
                    val json = JSONObject(response.body?.string().orEmpty())
                    val values = json.optJSONArray("value")
                    if (values != null) {
                        for (i in 0 until values.length()) {
                            val item = values.getJSONObject(i)
                            val name = item.optString("name").takeIf { !item.isNull("name") && it.isNotBlank() }
                            if (name != null) names.add(name)
                        }
                    }
                    if (json.isNull("@odata.nextLink")) {
                        null
                    } else {
                        json.optString("@odata.nextLink").takeIf { it.isNotBlank() }
                    }
                }
            }
            Result.success(names)
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive response JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun uploadBinary(
        accessToken: String,
        fileName: String,
        contentLength: Long = -1L,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        if (contentLength > SIMPLE_UPLOAD_MAX_BYTES) {
            return@withContext transferDelegate.uploadAppFolderViaSession(
                accessToken = accessToken,
                fileName = fileName,
                contentLength = contentLength,
                inputStreamProvider = inputStreamProvider
            )
        }
        val encoded = encodeGraphPathSegment(fileName)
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
            .url("$normalizedBase$APP_ROOT_PATH:/$encoded:/content")
            .header("Authorization", "Bearer $accessToken")
            .put(body)
            .build()
        executeSimpleRequest(request)
    }

    suspend fun downloadBinary(
        accessToken: String,
        fileName: String,
        targetFile: File
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val encoded = encodeGraphPathSegment(fileName)
        val request = Request.Builder()
            .url("$normalizedBase$APP_ROOT_PATH:/$encoded:/content")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val body = response.body ?: return@withContext Result.failure(
                            RemoteBodyException("Empty response body")
                        )
                        targetFile.parentFile?.mkdirs()
                        body.byteStream().use { input ->
                            FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                        }
                        Result.success(true)
                    }
                    response.code == 404 -> Result.success(false)
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: IOException) {
            targetFile.delete()
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun deleteFile(
        accessToken: String,
        fileName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val encoded = encodeGraphPathSegment(fileName)
        val request = Request.Builder()
            .url("$normalizedBase$APP_ROOT_PATH:/$encoded")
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
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun fetchUserPhotoBytes(accessToken: String): Result<ByteArray?> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val request = Request.Builder()
            .url("$normalizedBase/me/photo/\$value")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> Result.success(null)
                    !response.isSuccessful -> Result.failure(
                        RemoteSyncException.fromHttpCode(response.code, response.message)
                    )
                    else -> Result.success(readBoundedBytes(response.body?.byteStream(), response.body?.contentLength() ?: -1L))
                }
            }
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    // endregion

    // region 2. User Drive Browse & Incremental Delta Scanning

    suspend fun listDriveChildren(
        accessToken: String,
        parentFolderId: String = DRIVE_ROOT_FOLDER_ID
    ): Result<OneDriveChildrenResult> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val target = parentFolderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
        val basePath = if (target == DRIVE_ROOT_FOLDER_ID) {
            "$normalizedBase$USER_ROOT_PATH/children"
        } else {
            "$normalizedBase$USER_ITEMS_PATH/${encodeGraphPathSegment(target)}/children"
        }

        val entries = mutableListOf<RemoteFileEntry>()
        val seenLinks = mutableSetOf<String>()
        var canonicalParentId: String? = null
        var nextUrl: String? = basePath.toHttpUrl().newBuilder()
            .addQueryParameter("\$select", "id,name,size,lastModifiedDateTime,folder,file,parentReference")
            .addQueryParameter("\$top", LIST_PAGE_SIZE.toString())
            .build()
            .toString()

        try {
            while (nextUrl != null) {
                currentCoroutineContext().ensureActive()
                if (!isTrustedGraphApiUrl(nextUrl)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Untrusted pagination link returned by OneDrive")
                    )
                }
                if (!seenLinks.add(nextUrl)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Duplicate pagination link returned by OneDrive")
                    )
                }
                val request = Request.Builder()
                    .url(nextUrl)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                nextUrl = okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            RemoteSyncException.fromHttpCode(response.code, response.message)
                        )
                    }
                    val json = JSONObject(response.body?.string().orEmpty())
                    val values = json.optJSONArray("value")
                    if (values != null) {
                        for (i in 0 until values.length()) {
                            val item = values.getJSONObject(i)
                            if (canonicalParentId == null) canonicalParentId = extractParentReferenceId(item)
                            parseDriveItemEntry(item)?.let(entries::add)
                        }
                    }
                    if (json.isNull("@odata.nextLink")) {
                        null
                    } else {
                        json.optString("@odata.nextLink").takeIf { it.isNotBlank() }
                    }
                }
            }
            entries.sortWith(
                compareByDescending<RemoteFileEntry> { it.isDirectory }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
            Result.success(OneDriveChildrenResult(entries = entries, canonicalParentId = canonicalParentId))
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive children JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun resolveCanonicalFolderId(
        accessToken: String,
        folderId: String = DRIVE_ROOT_FOLDER_ID
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val target = folderId.ifBlank { DRIVE_ROOT_FOLDER_ID }
        val basePath = if (target == DRIVE_ROOT_FOLDER_ID) {
            "$normalizedBase$USER_ROOT_PATH"
        } else {
            "$normalizedBase$USER_ITEMS_PATH/${encodeGraphPathSegment(target)}"
        }
        val url = basePath.toHttpUrl().newBuilder()
            .addQueryParameter("\$select", "id")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        RemoteSyncException.fromHttpCode(response.code, response.message)
                    )
                }
                val json = JSONObject(response.body?.string().orEmpty())
                val id = json.optString("id").takeIf { !json.isNull("id") && it.isNotBlank() }
                    ?: return@withContext Result.failure(RemoteBodyException("Missing canonical OneDrive folder ID"))
                Result.success(id)
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive folder JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun getRootDeltaTokenLatest(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        val url = "$normalizedBase$USER_ROOT_PATH/delta".toHttpUrl().newBuilder()
            .addQueryParameter("token", "latest")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        RemoteSyncException.fromHttpCode(response.code, response.message)
                    )
                }
                val json = JSONObject(response.body?.string().orEmpty())
                val deltaLink = json.optString("@odata.deltaLink")
                    .takeIf { !json.isNull("@odata.deltaLink") && it.isNotBlank() }
                    ?: return@withContext Result.failure(RemoteBodyException("Missing OneDrive @odata.deltaLink"))
                Result.success(deltaLink)
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive delta token JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    suspend fun listRootDeltaChanges(
        accessToken: String,
        deltaLink: String
    ): Result<DriveChangesPage> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive access token"))
        if (deltaLink.isBlank()) return@withContext Result.failure(RemoteBodyException("Missing OneDrive deltaLink"))

        val collected = ArrayList<DriveChangeItem>()
        val seenUrls = HashSet<String>()
        var currentUrl: String? = deltaLink
        var nextDeltaLink: String? = null

        try {
            while (currentUrl != null && nextDeltaLink == null) {
                currentCoroutineContext().ensureActive()
                if (!isTrustedGraphApiUrl(currentUrl)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Untrusted delta link returned by OneDrive")
                    )
                }
                if (!seenUrls.add(currentUrl)) {
                    return@withContext Result.failure(
                        RemoteBodyException("Duplicate delta pagination link returned by OneDrive")
                    )
                }
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                val (nextLink, resolvedDelta) = okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(
                            RemoteSyncException.fromHttpCode(response.code, response.message)
                        )
                    }
                    parseDeltaPage(response.body?.string().orEmpty(), collected)
                }
                if (resolvedDelta != null) {
                    nextDeltaLink = resolvedDelta
                } else {
                    currentUrl = nextLink
                        ?: return@withContext Result.failure(
                            RemoteBodyException("Missing nextLink and deltaLink in OneDrive delta response")
                        )
                }
            }
            val finalLink = nextDeltaLink
                ?: return@withContext Result.failure(RemoteBodyException("Missing final OneDrive deltaLink"))
            if (!isTrustedGraphApiUrl(finalLink)) {
                return@withContext Result.failure(RemoteBodyException("Untrusted final OneDrive deltaLink"))
            }
            Result.success(DriveChangesPage(changes = collected, newStartPageToken = finalLink))
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive delta JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    // endregion

    // region 3. Delegated File Transfers & Folder Management

    suspend fun downloadDriveFileWithProgress(
        accessToken: String,
        itemId: String,
        targetFile: File,
        resumeFromExisting: Boolean = false,
        deletePartialOnCancel: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Unit> = transferDelegate.downloadDriveFileWithProgress(
        accessToken = accessToken,
        itemId = itemId,
        targetFile = targetFile,
        resumeFromExisting = resumeFromExisting,
        deletePartialOnCancel = deletePartialOnCancel,
        onProgress = onProgress
    )

    suspend fun ensureDriveFolderPath(
        accessToken: String,
        rootParentFolderId: String,
        relativeSubdirectories: List<String>,
        cacheNamespace: String = ""
    ): Result<String> = transferDelegate.ensureDriveFolderPath(
        accessToken = accessToken,
        rootParentFolderId = rootParentFolderId,
        relativeSubdirectories = relativeSubdirectories,
        cacheNamespace = cacheNamespace
    )

    fun invalidateFolderCache(cacheNamespace: String = "") {
        transferDelegate.invalidateFolderCache(cacheNamespace)
    }

    suspend fun uploadDriveFileWithProgress(
        accessToken: String,
        parentFolderId: String,
        fileName: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<String> = transferDelegate.uploadDriveFileWithProgress(
        accessToken = accessToken,
        parentFolderId = parentFolderId,
        fileName = fileName,
        contentLength = contentLength,
        inputStreamProvider = inputStreamProvider,
        onProgress = onProgress
    )

    // endregion

    // region 4. Private Parsing Helpers

    private fun executeSimpleRequest(request: Request): Result<Unit> = try {
        okHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
        }
    } catch (e: IOException) {
        Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
    }

    private fun readBoundedBytes(stream: InputStream?, contentLength: Long): ByteArray? {
        if (stream == null || contentLength > MAX_AVATAR_BYTES) return null
        return stream.use { input ->
            val buf = ByteArray(8 * 1024)
            val out = ByteArrayOutputStream()
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                total += read
                if (total > MAX_AVATAR_BYTES) return null
                out.write(buf, 0, read)
            }
            out.toByteArray().takeIf { it.isNotEmpty() }
        }
    }

    private fun parseDeltaPage(
        bodyText: String,
        collected: MutableList<DriveChangeItem>
    ): Pair<String?, String?> {
        val json = JSONObject(bodyText)
        val values = json.optJSONArray("value")
        if (values != null) {
            for (i in 0 until values.length()) {
                parseDeltaChangeItem(values.getJSONObject(i))?.let(collected::add)
            }
        }
        val next = if (json.isNull("@odata.nextLink")) null
        else json.optString("@odata.nextLink").takeIf { it.isNotBlank() }
        val delta = if (json.isNull("@odata.deltaLink")) null
        else json.optString("@odata.deltaLink").takeIf { it.isNotBlank() }
        return next to delta
    }

    private fun parseDriveItemEntry(item: JSONObject): RemoteFileEntry? {
        val id = item.optString("id").takeIf { !item.isNull("id") && it.isNotBlank() } ?: return null
        val name = item.optString("name").takeIf { !item.isNull("name") && it.isNotBlank() } ?: return null
        val isDir = item.has("folder") && !item.isNull("folder")
        val isFile = item.has("file") && !item.isNull("file")
        if (!isDir && !isFile) return null
        val size = if (item.isNull("size")) 0L else item.optLong("size", 0L)
        val modifiedMillis = parseGraphTimestamp(item)
        return RemoteFileEntry(
            idOrPath = id,
            name = name,
            isDirectory = isDir,
            size = size,
            lastModifiedMillis = modifiedMillis,
            displayPath = name
        )
    }

    private fun parseDeltaChangeItem(item: JSONObject): DriveChangeItem? {
        if (item.has("root") && !item.isNull("root")) return null
        val id = item.optString("id").takeIf { !item.isNull("id") && it.isNotBlank() } ?: return null
        val removed = item.has("deleted") && !item.isNull("deleted")
        if (removed) {
            return DriveChangeItem(fileId = id, removed = true)
        }
        val isDir = item.has("folder") && !item.isNull("folder")
        val isFile = item.has("file") && !item.isNull("file")
        val parentId = extractParentReferenceId(item)
        return DriveChangeItem(
            fileId = id,
            removed = false,
            trashed = false,
            name = item.optString("name").takeIf { !item.isNull("name") && it.isNotBlank() },
            isDirectory = isDir,
            isGoogleWorkspaceDoc = !isDir && !isFile,
            size = if (item.isNull("size")) 0L else item.optLong("size", 0L),
            lastModifiedMillis = parseGraphTimestamp(item),
            parents = listOfNotNull(parentId)
        )
    }

    private fun extractParentReferenceId(item: JSONObject): String? {
        val ref = if (item.isNull("parentReference")) null else item.optJSONObject("parentReference")
        return ref?.optString("id")?.takeIf { !ref.isNull("id") && it.isNotBlank() }
    }

    private fun parseGraphTimestamp(item: JSONObject): Long {
        if (item.isNull("lastModifiedDateTime")) return 0L
        return runCatching { Instant.parse(item.optString("lastModifiedDateTime")).toEpochMilli() }.getOrDefault(0L)
    }

    // endregion
}
