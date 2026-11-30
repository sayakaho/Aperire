package com.dollchestra.aperire.data.repository

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class RemoteRelease(
    val tagName: String,
    val htmlUrl: String
)

class AppUpdateRepository(
    baseOkHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val okHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLatestRelease(): Result<RemoteRelease?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(GITHUB_LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github.v3+json")
                .header("User-Agent", GITHUB_USER_AGENT)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.success(null)
                val json = JSONObject(body)
                val tagName = json.optString("tag_name")
                val htmlUrl = json.optString("html_url").takeIf { it.isNotEmpty() } ?: GITHUB_RELEASES
                val release = if (tagName.isNotEmpty()) RemoteRelease(tagName, htmlUrl) else null
                Result.success(release)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val GITHUB_REPO = "https://github.com/sayakaho/Aperire"
        const val GITHUB_RELEASES = "$GITHUB_REPO/releases"
        const val GITHUB_ISSUES = "$GITHUB_REPO/issues"
        const val GITHUB_LICENSE = "$GITHUB_REPO/blob/main/LICENSE"
        const val GITHUB_PRIVACY_POLICY = "$GITHUB_REPO/blob/main/PRIVACY.md"
        private const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/sayakaho/Aperire/releases/latest"
        private const val GITHUB_USER_AGENT = "Aperire-Android-App"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }
}
