package com.dollchestra.aperire.data.repository

import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class ReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String? = null,
)

data class RemoteRelease(
    val tagName: String,
    val name: String = tagName,
    val body: String = "",
    val publishedAt: String = "",
    val htmlUrl: String,
    val isPrerelease: Boolean = false,
    val apkAsset: ReleaseApkAsset? = null,
)

class AppUpdateRepository(
    baseOkHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val apiClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val downloadClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(DOWNLOAD_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(DOWNLOAD_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLatestRelease(
        supportedAbis: List<String> = emptyList(),
    ): Result<RemoteRelease?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(GITHUB_LATEST_RELEASE_API)
                .header("Accept", GITHUB_ACCEPT_HEADER)
                .header("User-Agent", GITHUB_USER_AGENT)
                .build()

            apiClient.newCall(request).execute().use { response ->
                // GitHub returns 404 when a repository has no published non-prerelease releases yet.
                if (response.code == HTTP_NOT_FOUND) {
                    return@withContext Result.success(null)
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.success(null)
                val release = parseRelease(JSONObject(body), supportedAbis)
                Result.success(release)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchReleases(
        perPage: Int = DEFAULT_RELEASES_PER_PAGE,
        supportedAbis: List<String> = emptyList(),
    ): Result<List<RemoteRelease>> = withContext(Dispatchers.IO) {
        try {
            val clampedPerPage = perPage.coerceIn(1, MAX_RELEASES_PER_PAGE)
            val request = Request.Builder()
                .url("$GITHUB_RELEASES_API?per_page=$clampedPerPage")
                .header("Accept", GITHUB_ACCEPT_HEADER)
                .header("User-Agent", GITHUB_USER_AGENT)
                .build()

            apiClient.newCall(request).execute().use { response ->
                if (response.code == HTTP_NOT_FOUND) {
                    return@withContext Result.success(emptyList())
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.success(emptyList())
                val array = JSONArray(body)
                val releases = buildList(array.length()) {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index)
                        if (item != null && !item.optBoolean("draft", false)) {
                            parseRelease(item, supportedAbis)?.let(::add)
                        }
                    }
                }
                Result.success(releases)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadApk(
        asset: ReleaseApkAsset,
        updatesDir: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        val safeName = sanitizeApkFileName(asset.name)
        val targetFile = File(updatesDir, safeName)
        val partFile = File(updatesDir, "$safeName.part")

        try {
            if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                return@withContext Result.failure(IOException("Failed to create updates directory"))
            }
            cleanupStaleUpdateFiles(updatesDir, keepNames = setOf(partFile.name))

            val request = Request.Builder()
                .url(asset.downloadUrl)
                .header("User-Agent", GITHUB_USER_AGENT)
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val responseBody = response.body
                    ?: return@withContext Result.failure(IOException("Empty APK response body"))
                val totalBytes = responseBody.contentLength()
                    .takeIf { it > 0L }
                    ?: asset.sizeBytes.coerceAtLeast(0L)
                val actualSha256 = streamToPartFile(
                    input = responseBody.byteStream(),
                    partFile = partFile,
                    totalBytes = totalBytes,
                    computeSha256 = asset.sha256 != null,
                    onProgress = onProgress,
                )
                finalizeDownloadedApk(
                    partFile = partFile,
                    targetFile = targetFile,
                    expectedSha256 = asset.sha256,
                    actualSha256 = actualSha256,
                )
            }
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        }
    }

    private suspend fun streamToPartFile(
        input: java.io.InputStream,
        partFile: File,
        totalBytes: Long,
        computeSha256: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): String? {
        val digest = if (computeSha256) MessageDigest.getInstance("SHA-256") else null
        var downloadedBytes = 0L
        var lastReportedBytes = 0L
        onProgress(0L, totalBytes)

        input.use { source ->
            partFile.outputStream().buffered().use { output ->
                val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    digest?.update(buffer, 0, read)
                    downloadedBytes += read
                    if (downloadedBytes - lastReportedBytes >= PROGRESS_REPORT_STEP_BYTES) {
                        lastReportedBytes = downloadedBytes
                        onProgress(downloadedBytes, totalBytes)
                    }
                }
                output.flush()
            }
        }
        onProgress(downloadedBytes, totalBytes)
        return digest?.digest()?.toLowerHex()
    }

    private fun finalizeDownloadedApk(
        partFile: File,
        targetFile: File,
        expectedSha256: String?,
        actualSha256: String?,
    ): Result<File> {
        if (expectedSha256 != null && !expectedSha256.equals(actualSha256, ignoreCase = true)) {
            partFile.delete()
            return Result.failure(IOException("Downloaded APK checksum mismatch"))
        }
        if (targetFile.exists() && !targetFile.delete()) {
            partFile.delete()
            return Result.failure(IOException("Failed to replace existing APK"))
        }
        if (!partFile.renameTo(targetFile)) {
            partFile.delete()
            return Result.failure(IOException("Failed to finalize downloaded APK"))
        }
        return Result.success(targetFile)
    }

    private fun cleanupStaleUpdateFiles(updatesDir: File, keepNames: Set<String>) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in keepNames) {
                file.delete()
            }
        }
    }

    companion object {
        const val GITHUB_REPO = "https://github.com/sayakaho/Aperire"
        const val GITHUB_RELEASES = "$GITHUB_REPO/releases"
        const val GITHUB_ISSUES = "$GITHUB_REPO/issues"
        const val GITHUB_NEW_ISSUE = "$GITHUB_ISSUES/new"
        const val GITHUB_LICENSE = "$GITHUB_REPO/blob/main/LICENSE"
        const val GITHUB_PRIVACY_POLICY = "$GITHUB_REPO/blob/main/PRIVACY.md"

        private const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/sayakaho/Aperire/releases/latest"
        private const val GITHUB_RELEASES_API = "https://api.github.com/repos/sayakaho/Aperire/releases"
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        private const val GITHUB_USER_AGENT = "Aperire-Android-App"
        private const val HTTP_NOT_FOUND = 404
        private const val API_TIMEOUT_SECONDS = 8L
        private const val DOWNLOAD_CONNECT_TIMEOUT_SECONDS = 12L
        private const val DOWNLOAD_READ_TIMEOUT_SECONDS = 30L
        private const val DEFAULT_RELEASES_PER_PAGE = 20
        private const val MAX_RELEASES_PER_PAGE = 50
        private const val DOWNLOAD_BUFFER_SIZE = 8 * 1024
        private const val PROGRESS_REPORT_STEP_BYTES = 64 * 1024L
        private const val SHA256_PREFIX = "sha256:"
        private val KNOWN_ABI_MARKERS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        internal fun parseRelease(
            json: JSONObject,
            supportedAbis: List<String> = emptyList(),
        ): RemoteRelease? {
            val tagName = json.optString("tag_name").trim()
            if (tagName.isEmpty()) return null
            val releaseName = json.optString("name").trim().ifEmpty { tagName }
            val htmlUrl = json.optString("html_url").trim().ifEmpty { GITHUB_RELEASES }
            val body = json.optString("body").trim()
            val publishedAt = json.optString("published_at").trim()
            val isPrerelease = json.optBoolean("prerelease", false)
            val assets = parseApkAssets(json.optJSONArray("assets"))

            return RemoteRelease(
                tagName = tagName,
                name = releaseName,
                body = body,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                isPrerelease = isPrerelease,
                apkAsset = selectBestApkAsset(assets, supportedAbis),
            )
        }

        internal fun selectBestApkAsset(
            assets: List<ReleaseApkAsset>,
            supportedAbis: List<String>,
        ): ReleaseApkAsset? {
            if (assets.isEmpty()) return null
            val normalizedAbis = supportedAbis.map { it.lowercase(Locale.ROOT) }
            for (abi in normalizedAbis) {
                assets.firstOrNull { it.name.lowercase(Locale.ROOT).contains(abi) }?.let { return it }
            }
            assets.firstOrNull { asset ->
                val lower = asset.name.lowercase(Locale.ROOT)
                lower.contains("universal") || KNOWN_ABI_MARKERS.none { lower.contains(it) }
            }?.let { return it }
            return assets.first()
        }

        internal fun sanitizeApkFileName(rawName: String): String {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "aperire-update.apk" }
            return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
        }

        fun buildPrefilledIssueUrl(
            versionName: String,
            versionCode: Long,
            androidRelease: String,
            sdkInt: Int,
            deviceModel: String,
        ): String {
            val body = buildString {
                appendLine("### Environment")
                appendLine("- App: Aperire $versionName ($versionCode)")
                appendLine("- Android: $androidRelease (API $sdkInt)")
                appendLine("- Device: $deviceModel")
                appendLine()
                appendLine("### Description")
                appendLine()
            }
            val encodedBody = URLEncoder.encode(body, StandardCharsets.UTF_8.name())
            return "$GITHUB_NEW_ISSUE?body=$encodedBody"
        }

        private fun parseApkAssets(assetsArray: JSONArray?): List<ReleaseApkAsset> {
            if (assetsArray == null) return emptyList()
            return buildList(assetsArray.length()) {
                for (index in 0 until assetsArray.length()) {
                    parseSingleApkAsset(assetsArray.optJSONObject(index))?.let(::add)
                }
            }
        }

        private fun parseSingleApkAsset(assetObj: JSONObject?): ReleaseApkAsset? {
            if (assetObj == null) return null
            val name = assetObj.optString("name").trim()
            val downloadUrl = assetObj.optString("browser_download_url").trim()
            if (!name.endsWith(".apk", ignoreCase = true) || downloadUrl.isEmpty()) return null
            val sizeBytes = assetObj.optLong("size", 0L).coerceAtLeast(0L)
            val digest = assetObj.optString("digest").trim()
                .takeIf { it.startsWith(SHA256_PREFIX, ignoreCase = true) }
                ?.substring(SHA256_PREFIX.length)
                ?.takeIf { it.length == 64 }
            return ReleaseApkAsset(
                name = name,
                downloadUrl = downloadUrl,
                sizeBytes = sizeBytes,
                sha256 = digest,
            )
        }

        private fun ByteArray.toLowerHex(): String = joinToString(separator = "") { byte ->
            "%02x".format(Locale.US, byte.toInt() and 0xFF)
        }
    }
}
