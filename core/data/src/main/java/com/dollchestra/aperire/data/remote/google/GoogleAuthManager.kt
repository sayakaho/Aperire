package com.dollchestra.aperire.data.remote.google

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.GoogleAuthTokens
import com.dollchestra.aperire.data.remote.GoogleAuthCancelledException
import com.dollchestra.aperire.data.remote.GoogleAuthIncompleteException
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.GoogleNotConfiguredException
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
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
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 基于 OAuth 2.0 Authorization Code + PKCE 的纯开源 Google 认证与 Drive 增量授权管理器。
 *
 * 令牌刷新通过 [tokenRefreshMutex] 串行化，避免多路并发同步/传输同时触发刷新竞争。
 */
class GoogleAuthManager(
    private val accountStore: GoogleAccountStore,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val clientId: String = AppDataRegistry.config.googleOAuthClientId,
    private val redirectUri: String = AppDataRegistry.config.googleOAuthRedirectUri,
    val isDriveReadOnlyEnabled: Boolean = AppDataRegistry.config.googleDriveReadOnlyEnabled,
    private val authorizeEndpoint: String = DEFAULT_AUTHORIZE_ENDPOINT,
    private val tokenEndpoint: String = DEFAULT_TOKEN_ENDPOINT,
    private val userInfoEndpoint: String = DEFAULT_USERINFO_ENDPOINT,
    private val revokeEndpoint: String = DEFAULT_REVOKE_ENDPOINT,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private const val DEFAULT_AUTHORIZE_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val DEFAULT_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val DEFAULT_USERINFO_ENDPOINT = "https://openidconnect.googleapis.com/v1/userinfo"
        private const val DEFAULT_REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"

        internal const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        internal const val DRIVE_READONLY_SCOPE = "https://www.googleapis.com/auth/drive.readonly"
        internal const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

        internal val SIGN_IN_SCOPES = listOf(
            "openid",
            "email",
            "profile",
            DRIVE_APPDATA_SCOPE
        )

        private const val PROMPT_SIGN_IN = "select_account consent"
        private const val PROMPT_INCREMENTAL = "consent"
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val READ_WRITE_TIMEOUT_SECONDS = 30L
        private const val TOKEN_EXPIRY_LEEWAY_MS = 120_000L
        private const val PKCE_VERIFIER_BYTES = 48
        private const val STATE_BYTES = 24
        private const val MIN_EXPIRES_IN_SECONDS = 60L
        private const val DEFAULT_EXPIRES_IN_SECONDS = 3600L

        fun defaultOkHttpClient(base: OkHttpClient = OkHttpClient()): OkHttpClient = base.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        internal fun resolveDriveBrowseScopes(readOnlyEnabled: Boolean): List<String> =
            if (readOnlyEnabled) {
                listOf(DRIVE_APPDATA_SCOPE, DRIVE_READONLY_SCOPE)
            } else {
                listOf(DRIVE_APPDATA_SCOPE, DRIVE_FILE_SCOPE)
            }

        internal fun resolveDriveWriteScopes(readOnlyEnabled: Boolean): List<String> =
            if (readOnlyEnabled) {
                listOf(DRIVE_APPDATA_SCOPE, DRIVE_READONLY_SCOPE, DRIVE_FILE_SCOPE)
            } else {
                listOf(DRIVE_APPDATA_SCOPE, DRIVE_FILE_SCOPE)
            }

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

        internal fun parseScopeSet(rawScope: String?): Set<String> =
            rawScope.orEmpty()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .toSet()
    }

    private sealed interface PendingAuth {
        val state: String
        val codeVerifier: String
        val callbackReceived: AtomicBoolean

        fun fail(throwable: Throwable)

        class SignIn(
            override val state: String,
            override val codeVerifier: String,
            val deferred: CompletableDeferred<Result<GoogleAccountProfile>> = CompletableDeferred()
        ) : PendingAuth {
            override val callbackReceived = AtomicBoolean(false)
            override fun fail(throwable: Throwable) {
                deferred.complete(Result.failure(throwable))
            }
        }

        class IncrementalScopes(
            override val state: String,
            override val codeVerifier: String,
            val requiredScopes: List<String>,
            val deferred: CompletableDeferred<Result<Unit>> = CompletableDeferred()
        ) : PendingAuth {
            override val callbackReceived = AtomicBoolean(false)
            override fun fail(throwable: Throwable) {
                deferred.complete(Result.failure(throwable))
            }
        }
    }

    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tokenRefreshMutex = Mutex()
    private val pendingAuth = AtomicReference<PendingAuth?>(null)
    private val secureRandom = SecureRandom()

    val isClientConfigured: Boolean
        get() = clientId.isNotBlank() && redirectUri.isNotBlank()

    /**
     * 拉起外部浏览器执行 Google OAuth2 PKCE 授权，申请身份信息与 `drive.appdata` 隐藏同步空间权限。
     */
    suspend fun signIn(activity: Activity): Result<GoogleAccountProfile> {
        if (!isClientConfigured) {
            return Result.failure(GoogleNotConfiguredException())
        }
        val state = randomUrlSafeToken(STATE_BYTES)
        val codeVerifier = randomUrlSafeToken(PKCE_VERIFIER_BYTES)
        val pending = PendingAuth.SignIn(state = state, codeVerifier = codeVerifier)
        val authUrl = buildAuthorizeUrl(
            scopes = SIGN_IN_SCOPES,
            state = state,
            codeVerifier = codeVerifier,
            loginHint = null,
            prompt = PROMPT_SIGN_IN
        )
        return launchAndAwaitAuth(activity, pending, authUrl) { pending.deferred.await() }
    }

    /**
     * 针对已连接账号拉起增量授权（`include_granted_scopes=true`），补齐浏览或写入所需的 Drive 权限。
     */
    suspend fun authorizeScopes(
        activity: Activity,
        scopes: List<String>
    ): Result<Unit> {
        if (!isClientConfigured) {
            return Result.failure(GoogleNotConfiguredException())
        }
        val requiredScopes = scopes.filter { it.isNotBlank() }.distinct()
        if (requiredScopes.isEmpty()) {
            return Result.success(Unit)
        }
        val profile = accountStore.profileFlow.first()
        if (!profile.isConfigured) {
            return Result.failure(RemoteAuthException("Google account is not connected"))
        }

        val state = randomUrlSafeToken(STATE_BYTES)
        val codeVerifier = randomUrlSafeToken(PKCE_VERIFIER_BYTES)
        val pending = PendingAuth.IncrementalScopes(
            state = state,
            codeVerifier = codeVerifier,
            requiredScopes = requiredScopes
        )
        val authUrl = buildAuthorizeUrl(
            scopes = requiredScopes,
            state = state,
            codeVerifier = codeVerifier,
            loginHint = profile.email.takeIf { it.isNotBlank() },
            prompt = PROMPT_INCREMENTAL
        )
        return launchAndAwaitAuth(activity, pending, authUrl) { pending.deferred.await() }
    }

    /**
     * 由 [GoogleAuthCallbackActivity] 在收到自定义 Scheme 重定向时调用。
     */
    fun handleRedirectUri(uri: Uri?) {
        val pending = pendingAuth.get() ?: return
        if (uri == null) {
            if (pending.callbackReceived.compareAndSet(false, true)) {
                pendingAuth.compareAndSet(pending, null)
                pending.fail(GoogleAuthCancelledException())
            }
            return
        }

        val expectedScheme = redirectUri.substringBefore(':', "").takeIf { it.isNotBlank() }
        if (expectedScheme != null && !uri.scheme.equals(expectedScheme, ignoreCase = true)) {
            return
        }
        if (!constantTimeEquals(uri.getQueryParameter("state"), pending.state)) {
            return
        }
        if (!pending.callbackReceived.compareAndSet(false, true)) return
        pendingAuth.compareAndSet(pending, null)

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val description = uri.getQueryParameter("error_description").orEmpty()
            val failure = if (error.equals("access_denied", ignoreCase = true)) {
                GoogleAuthCancelledException()
            } else {
                RemoteAuthException(description.ifBlank { error })
            }
            pending.fail(failure)
            return
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            pending.fail(RemoteBodyException("Invalid Google authorization callback"))
            return
        }

        authScope.launch {
            when (pending) {
                is PendingAuth.SignIn -> {
                    pending.deferred.complete(exchangeSignInCode(code, pending.codeVerifier))
                }
                is PendingAuth.IncrementalScopes -> {
                    pending.deferred.complete(
                        exchangeIncrementalCode(code, pending.codeVerifier, pending.requiredScopes)
                    )
                }
            }
        }
    }

    /**
     * 当发起授权的页面重新回到前台且尚未收到任何回调时调用，立即结束等待态避免界面卡死。
     */
    fun cancelAwaitingBrowserOnResume() {
        val pending = pendingAuth.get() ?: return
        if (!pending.callbackReceived.get() && pendingAuth.compareAndSet(pending, null)) {
            pending.fail(GoogleAuthCancelledException())
        }
    }

    suspend fun getAccessToken(forceRefresh: Boolean = false): Result<String> =
        authorizeScopeToken(requiredScopes = listOf(DRIVE_APPDATA_SCOPE), forceRefresh = forceRefresh)

    suspend fun getDriveBrowseAccessToken(forceRefresh: Boolean = false): Result<String> =
        authorizeScopeToken(
            requiredScopes = resolveDriveBrowseScopes(isDriveReadOnlyEnabled),
            forceRefresh = forceRefresh
        )

    suspend fun getDriveWriteAccessToken(forceRefresh: Boolean = false): Result<String> =
        authorizeScopeToken(
            requiredScopes = resolveDriveWriteScopes(isDriveReadOnlyEnabled),
            forceRefresh = forceRefresh
        )

    suspend fun signOut() {
        pendingAuth.getAndSet(null)?.fail(GoogleAuthCancelledException())
        val previousTokens = accountStore.tokensFlow.first()
        accountStore.clearProfile()
        val tokenToRevoke = previousTokens.refreshToken.ifBlank { previousTokens.accessToken }
        if (tokenToRevoke.isNotBlank()) {
            authScope.launch {
                revokeTokenBestEffort(tokenToRevoke)
            }
        }
    }

    internal fun buildAuthorizeUrl(
        scopes: List<String>,
        state: String,
        codeVerifier: String,
        loginHint: String? = null,
        prompt: String = PROMPT_SIGN_IN
    ): String {
        val challenge = computeCodeChallenge(codeVerifier)
        return authorizeEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("scope", scopes.joinToString(" "))
            .addQueryParameter("state", state)
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("access_type", "offline")
            .addQueryParameter("include_granted_scopes", "true")
            .addQueryParameter("prompt", prompt)
            .apply {
                if (!loginHint.isNullOrBlank()) {
                    addQueryParameter("login_hint", loginHint)
                }
            }
            .build()
            .toString()
    }

    private suspend fun <T> launchAndAwaitAuth(
        activity: Activity,
        pending: PendingAuth,
        authUrl: String,
        awaitBlock: suspend () -> Result<T>
    ): Result<T> {
        pendingAuth.getAndSet(pending)?.fail(GoogleAuthCancelledException())
        try {
            withContext(Dispatchers.Main) {
                activity.startActivity(Intent(Intent.ACTION_VIEW, authUrl.toUri()))
            }
        } catch (e: ActivityNotFoundException) {
            pendingAuth.compareAndSet(pending, null)
            return Result.failure(RemoteNetworkException("Unable to open browser for Google sign-in: ${e.message}", e))
        } catch (e: SecurityException) {
            pendingAuth.compareAndSet(pending, null)
            return Result.failure(RemoteNetworkException("Unable to open browser for Google sign-in: ${e.message}", e))
        }

        return try {
            awaitBlock()
        } catch (ce: CancellationException) {
            pendingAuth.compareAndSet(pending, null)
            throw ce
        }
    }

    private suspend fun authorizeScopeToken(
        requiredScopes: List<String>,
        forceRefresh: Boolean
    ): Result<String> = tokenRefreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!isClientConfigured) {
                return@withContext Result.failure(GoogleNotConfiguredException())
            }
            val profile = accountStore.profileFlow.first()
            if (!profile.isConfigured) {
                return@withContext Result.failure(RemoteAuthException("Google account is not connected"))
            }
            val tokens = accountStore.tokensFlow.first()
            if (!tokens.grantedScopes.containsAll(requiredScopes)) {
                return@withContext Result.failure(GoogleAuthResolutionRequiredException(requiredScopes))
            }
            val now = clockMillis()
            if (!forceRefresh &&
                tokens.accessToken.isNotBlank() &&
                tokens.expiresAtMillis > now + TOKEN_EXPIRY_LEEWAY_MS
            ) {
                return@withContext Result.success(tokens.accessToken)
            }
            if (!tokens.hasRefreshToken) {
                return@withContext Result.failure(GoogleAuthResolutionRequiredException(requiredScopes))
            }

            refreshAccessTokenLocked(tokens, requiredScopes)
        }
    }

    private suspend fun exchangeSignInCode(
        code: String,
        codeVerifier: String
    ): Result<GoogleAccountProfile> {
        val formBody = buildAuthCodeFormBody(code = code, codeVerifier = codeVerifier)
        val tokens = requestTokens(
            formBody = formBody,
            fallbackScopes = SIGN_IN_SCOPES.toSet()
        ).getOrElse { return Result.failure(it) }

        if (DRIVE_APPDATA_SCOPE !in tokens.grantedScopes) {
            return Result.failure(GoogleAuthIncompleteException())
        }
        val profile = fetchUserProfile(tokens.accessToken).getOrElse { return Result.failure(it) }
        accountStore.saveSession(profile = profile, tokens = tokens)
        return Result.success(profile)
    }

    private suspend fun exchangeIncrementalCode(
        code: String,
        codeVerifier: String,
        requiredScopes: List<String>
    ): Result<Unit> {
        val existingTokens = accountStore.tokensFlow.first()
        val formBody = buildAuthCodeFormBody(code = code, codeVerifier = codeVerifier)
        val tokens = requestTokens(
            formBody = formBody,
            fallbackRefreshToken = existingTokens.refreshToken,
            fallbackScopes = existingTokens.grantedScopes + requiredScopes
        ).getOrElse { return Result.failure(it) }

        if (!tokens.grantedScopes.containsAll(requiredScopes)) {
            return Result.failure(GoogleAuthIncompleteException())
        }
        accountStore.updateTokens(tokens)
        return Result.success(Unit)
    }

    private suspend fun refreshAccessTokenLocked(
        currentTokens: GoogleAuthTokens,
        requiredScopes: List<String>
    ): Result<String> {
        val formBody = FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "refresh_token")
            .add("refresh_token", currentTokens.refreshToken)
            .build()

        val refreshed = requestTokens(
            formBody = formBody,
            fallbackRefreshToken = currentTokens.refreshToken,
            fallbackScopes = currentTokens.grantedScopes
        ).getOrElse { err ->
            if (err is RemoteAuthException) {
                accountStore.clearTokens()
                return Result.failure(GoogleAuthResolutionRequiredException(requiredScopes, cause = err))
            }
            return Result.failure(err)
        }

        accountStore.updateTokens(refreshed)
        if (!refreshed.grantedScopes.containsAll(requiredScopes)) {
            return Result.failure(GoogleAuthResolutionRequiredException(requiredScopes))
        }
        return Result.success(refreshed.accessToken)
    }

    private fun buildAuthCodeFormBody(code: String, codeVerifier: String): FormBody =
        FormBody.Builder()
            .add("client_id", clientId)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", redirectUri)
            .add("code_verifier", codeVerifier)
            .build()

    private fun requestTokens(
        formBody: FormBody,
        fallbackRefreshToken: String = "",
        fallbackScopes: Set<String> = emptySet()
    ): Result<GoogleAuthTokens> {
        val request = Request.Builder()
            .url(tokenEndpoint)
            .post(formBody)
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val bodyText = response.body.string()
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
                    ?: return Result.failure(RemoteBodyException("Missing access_token in Google response"))
                val refreshToken = json.optString("refresh_token")
                    .takeIf { !json.isNull("refresh_token") && it.isNotBlank() }
                    ?: fallbackRefreshToken
                val expiresInSec = json.optLong("expires_in", DEFAULT_EXPIRES_IN_SECONDS)
                    .coerceAtLeast(MIN_EXPIRES_IN_SECONDS)
                val parsedScopes = if (json.has("scope") && !json.isNull("scope")) {
                    parseScopeSet(json.optString("scope"))
                } else {
                    fallbackScopes
                }
                Result.success(
                    GoogleAuthTokens(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = clockMillis() + expiresInSec * 1000L,
                        grantedScopes = parsedScopes
                    )
                )
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google token JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun fetchUserProfile(accessToken: String): Result<GoogleAccountProfile> {
        val request = Request.Builder()
            .url(userInfoEndpoint)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return try {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val json = JSONObject(response.body.string())
                val email = json.optString("email")
                    .takeIf { !json.isNull("email") && it.isNotBlank() }
                    ?.trim()
                    .orEmpty()
                if (email.isBlank()) {
                    return Result.failure(RemoteBodyException("Missing Google account email"))
                }
                val displayName = json.optString("name")
                    .takeIf { !json.isNull("name") && it.isNotBlank() }
                    ?: json.optString("given_name")
                        .takeIf { !json.isNull("given_name") && it.isNotBlank() }
                    ?: email
                val picture = json.optString("picture")
                    .takeIf { !json.isNull("picture") && it.isNotBlank() }
                Result.success(
                    GoogleAccountProfile(
                        email = email,
                        displayName = displayName,
                        profilePictureUri = picture,
                        isConnected = true
                    )
                )
            }
        } catch (e: JSONException) {
            Result.failure(RemoteBodyException("Invalid Google userinfo JSON: ${e.message}", e))
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun revokeTokenBestEffort(token: String) {
        val request = Request.Builder()
            .url(revokeEndpoint)
            .post(FormBody.Builder().add("token", token).build())
            .build()
        try {
            okHttpClient.newCall(request).execute().close()
        } catch (_: IOException) {
            // Revocation is best-effort; local credentials are already cleared.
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
