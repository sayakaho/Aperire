package com.dollchestra.aperire.data.remote.onedrive

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import java.io.IOException
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAuthTokens
import com.dollchestra.aperire.data.remote.OneDriveAuthCancelledException
import com.dollchestra.aperire.data.remote.OneDriveNotConfiguredException
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 基于 OAuth 2.0 Authorization Code + PKCE 的 Microsoft / OneDrive 认证与令牌续期管理器。
 *
 * 使用 `common` 端点同时支持个人 Microsoft 账号与组织账号；令牌刷新通过 [tokenRefreshMutex] 串行化，
 * 避免多路并发下载/扫描同时触发 Refresh Token 轮换竞争。
 */
class OneDriveAuthManager(
    private val accountStore: OneDriveAccountStore,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val clientId: String = AppDataRegistry.config.oneDriveClientId,
    private val redirectUri: String = AppDataRegistry.config.oneDriveRedirectUri,
    private val authorizeEndpoint: String = DEFAULT_AUTHORIZE_ENDPOINT,
    private val tokenEndpoint: String = DEFAULT_TOKEN_ENDPOINT,
    private val profileEndpoint: String = DEFAULT_PROFILE_ENDPOINT,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val DEFAULT_AUTHORIZE_ENDPOINT =
            "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
        private const val DEFAULT_TOKEN_ENDPOINT =
            "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        private const val DEFAULT_PROFILE_ENDPOINT =
            "https://graph.microsoft.com/v1.0/me"

        internal const val OAUTH_SCOPES =
            "offline_access openid profile User.Read Files.ReadWrite.AppFolder Files.ReadWrite"

        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_WRITE_TIMEOUT_SECONDS = 30L
        private const val TOKEN_EXPIRY_LEEWAY_MS = 120_000L
        private const val PKCE_VERIFIER_BYTES = 48
        private const val STATE_BYTES = 24

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        internal fun computeCodeChallenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(
                digest,
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
        }

        internal fun constantTimeEquals(a: String?, b: String?): Boolean {
            if (a == null || b == null) return false
            return MessageDigest.isEqual(
                a.toByteArray(Charsets.UTF_8),
                b.toByteArray(Charsets.UTF_8)
            )
        }
    }

    private class PendingSignIn(
        val state: String,
        val codeVerifier: String,
        val deferred: CompletableDeferred<Result<OneDriveAccountProfile>> = CompletableDeferred()
    ) {
        /** 收到回调后立刻置 true，防止宿主页面 onResume 将正在换取令牌的流程误判为用户取消。 */
        val callbackReceived = AtomicBoolean(false)
    }

    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenRefreshMutex = Mutex()
    private val pendingSignIn = AtomicReference<PendingSignIn?>(null)
    private val secureRandom = SecureRandom()

    val isClientConfigured: Boolean
        get() = clientId.isNotBlank()

    /**
     * 拉起外部浏览器执行 Microsoft OAuth2 PKCE 授权，等待 [OneDriveAuthCallbackActivity] 回传授权码并完成换票与资料拉取。
     */
    suspend fun signIn(activity: Activity): Result<OneDriveAccountProfile> {
        if (!isClientConfigured) {
            return Result.failure(OneDriveNotConfiguredException())
        }

        val state = randomUrlSafeToken(STATE_BYTES)
        val codeVerifier = randomUrlSafeToken(PKCE_VERIFIER_BYTES)
        val pending = PendingSignIn(state = state, codeVerifier = codeVerifier)
        pendingSignIn.getAndSet(pending)?.deferred?.complete(
            Result.failure(OneDriveAuthCancelledException())
        )

        val authUrl = buildAuthorizeUrl(state = state, codeVerifier = codeVerifier)
        try {
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, authUrl.toUri())
                activity.startActivity(intent)
            }
        } catch (e: ActivityNotFoundException) {
            pendingSignIn.compareAndSet(pending, null)
            return Result.failure(RemoteNetworkException("Unable to open browser for OneDrive sign-in: ${e.message}", e))
        } catch (e: SecurityException) {
            pendingSignIn.compareAndSet(pending, null)
            return Result.failure(RemoteNetworkException("Unable to open browser for OneDrive sign-in: ${e.message}", e))
        }

        return try {
            pending.deferred.await()
        } catch (ce: CancellationException) {
            pendingSignIn.compareAndSet(pending, null)
            throw ce
        }
    }

    /**
     * 由 [OneDriveAuthCallbackActivity] 在收到自定义 scheme 重定向时调用。
     */
    fun handleRedirectUri(uri: Uri?) {
        val pending = pendingSignIn.get() ?: return
        if (uri == null) {
            if (pending.callbackReceived.compareAndSet(false, true)) {
                pendingSignIn.compareAndSet(pending, null)
                pending.deferred.complete(Result.failure(OneDriveAuthCancelledException()))
            }
            return
        }

        val returnedState = uri.getQueryParameter("state")
        if (!constantTimeEquals(returnedState, pending.state)) {
            return
        }

        if (!pending.callbackReceived.compareAndSet(false, true)) return
        pendingSignIn.compareAndSet(pending, null)

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val description = uri.getQueryParameter("error_description").orEmpty()
            val failure = if (error.equals("access_denied", ignoreCase = true)) {
                OneDriveAuthCancelledException()
            } else {
                RemoteAuthException(description.ifBlank { error })
            }
            pending.deferred.complete(Result.failure(failure))
            return
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            pending.deferred.complete(
                Result.failure(RemoteBodyException("Invalid OneDrive authorization callback"))
            )
            return
        }

        authScope.launch {
            val result = exchangeCodeAndFetchProfile(code = code, codeVerifier = pending.codeVerifier)
            pending.deferred.complete(result)
        }
    }

    /**
     * 当发起登录的页面重新回到前台且未收到任何 OAuth 回调时调用，立即结束等待态避免转圈卡死。
     */
    fun cancelAwaitingBrowserOnResume() {
        val pending = pendingSignIn.get() ?: return
        if (!pending.callbackReceived.get() && pendingSignIn.compareAndSet(pending, null)) {
            pending.deferred.complete(Result.failure(OneDriveAuthCancelledException()))
        }
    }

    /**
     * 获取当前有效的 Microsoft Graph Access Token；临近过期或 [forceRefresh] 时自动持锁通过 Refresh Token 静默续期。
     */
    suspend fun getAccessToken(forceRefresh: Boolean = false): Result<String> = tokenRefreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!isClientConfigured) {
                return@withContext Result.failure(OneDriveNotConfiguredException())
            }
            val profile = accountStore.profileFlow.first()
            if (!profile.isConfigured) {
                return@withContext Result.failure(RemoteAuthException("OneDrive account is not connected"))
            }
            val tokens = accountStore.tokensFlow.first()
            val now = clockMillis()
            if (!forceRefresh &&
                tokens.accessToken.isNotBlank() &&
                tokens.expiresAtMillis > now + TOKEN_EXPIRY_LEEWAY_MS
            ) {
                return@withContext Result.success(tokens.accessToken)
            }
            if (!tokens.hasRefreshToken) {
                return@withContext Result.failure(
                    RemoteAuthException("OneDrive session expired; please sign in again")
                )
            }

            refreshAccessTokenLocked(tokens.refreshToken)
        }
    }

    suspend fun signOut() {
        pendingSignIn.getAndSet(null)?.deferred?.complete(
            Result.failure(OneDriveAuthCancelledException())
        )
        accountStore.clearSession()
    }

    internal fun buildAuthorizeUrl(state: String, codeVerifier: String): String {
        val challenge = computeCodeChallenge(codeVerifier)
        return authorizeEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("response_mode", "query")
            .addQueryParameter("scope", OAUTH_SCOPES)
            .addQueryParameter("state", state)
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("prompt", "select_account")
            .build()
            .toString()
    }

    private suspend fun exchangeCodeAndFetchProfile(
        code: String,
        codeVerifier: String
    ): Result<OneDriveAccountProfile> {
        val formBody = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", redirectUri)
            .add("code_verifier", codeVerifier)
            .add("scope", OAUTH_SCOPES)
            .build()

        val tokens = requestTokens(formBody).getOrElse { return Result.failure(it) }
        val profile = fetchUserProfile(tokens.accessToken).getOrElse { return Result.failure(it) }
        accountStore.saveSession(profile = profile, tokens = tokens)
        return Result.success(profile)
    }

    private suspend fun refreshAccessTokenLocked(currentRefreshToken: String): Result<String> {
        val formBody = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", currentRefreshToken)
            .add("scope", OAUTH_SCOPES)
            .build()

        val refreshed = requestTokens(formBody, fallbackRefreshToken = currentRefreshToken)
            .getOrElse { return Result.failure(it) }
        accountStore.updateTokens(refreshed)
        return Result.success(refreshed.accessToken)
    }

    private fun requestTokens(
        formBody: FormBody,
        fallbackRefreshToken: String = ""
    ): Result<OneDriveAuthTokens> {
        val request = Request.Builder()
            .url(tokenEndpoint)
            .post(formBody)
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorJson = runCatching { JSONObject(bodyText) }.getOrNull()
                    val errorCode = errorJson?.optString("error").orEmpty()
                    val errorDesc = errorJson?.optString("error_description").orEmpty()
                    val message = errorDesc.ifBlank { errorCode.ifBlank { response.message } }
                    val exception = if (errorCode == "invalid_grant" || errorCode == "interaction_required") {
                        RemoteAuthException(message)
                    } else {
                        RemoteSyncException.fromHttpCode(response.code, message)
                    }
                    return Result.failure(exception)
                }
                val json = JSONObject(bodyText)
                val accessToken = json.optString("access_token")
                    .takeIf { !json.isNull("access_token") && it.isNotBlank() }
                    ?: return Result.failure(RemoteBodyException("Missing access_token in OneDrive response"))
                val refreshToken = json.optString("refresh_token")
                    .takeIf { !json.isNull("refresh_token") && it.isNotBlank() }
                    ?: fallbackRefreshToken
                val expiresInSec = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
                Result.success(
                    OneDriveAuthTokens(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = clockMillis() + expiresInSec * 1000L
                    )
                )
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid OneDrive token JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun fetchUserProfile(accessToken: String): Result<OneDriveAccountProfile> {
        val url = profileEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("\$select", "id,displayName,mail,userPrincipalName")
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
                val json = JSONObject(response.body?.string().orEmpty())
                val id = json.optString("id").takeIf { !json.isNull("id") }.orEmpty()
                val mail = json.optString("mail").takeIf { !json.isNull("mail") && it.isNotBlank() }
                val upn = json.optString("userPrincipalName")
                    .takeIf { !json.isNull("userPrincipalName") && it.isNotBlank() }
                val email = mail ?: upn.orEmpty()
                val displayName = json.optString("displayName")
                    .takeIf { !json.isNull("displayName") && it.isNotBlank() }
                    ?: email
                if (id.isBlank() && email.isBlank()) {
                    return Result.failure(RemoteBodyException("Incomplete Microsoft user profile"))
                }
                Result.success(
                    OneDriveAccountProfile(
                        userId = id,
                        email = email,
                        displayName = displayName,
                        isConnected = true
                    )
                )
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Microsoft profile JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun randomUrlSafeToken(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
    }
}
