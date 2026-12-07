package com.dollchestra.aperire.data.remote.google

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.dollchestra.aperire.BuildConfig
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.google.android.gms.tasks.Task

/**
 * Google 登录与 Google Drive 授权合并结果。
 */
sealed interface GoogleSignInResult {
    data class Success(val profile: GoogleAccountProfile) : GoogleSignInResult
    data class NeedsResolution(val profile: GoogleAccountProfile, val pendingIntent: PendingIntent) : GoogleSignInResult
}

/**
 * 基于 Jetpack Credential Manager API 与 Google Play Services AuthorizationClient 的 Google 认证授权管理器。
 */
class GoogleAuthManager(
    context: Context,
    val isDriveReadOnlyEnabled: Boolean = BuildConfig.GOOGLE_DRIVE_READONLY_ENABLED
) {

    companion object {
        val DEFAULT_SERVER_CLIENT_ID: String = BuildConfig.GOOGLE_SERVER_CLIENT_ID
        internal const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        internal const val DRIVE_READONLY_SCOPE = "https://www.googleapis.com/auth/drive.readonly"
        internal const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        private const val GOOGLE_ACCOUNT_TYPE = "com.google"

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

        internal fun buildSignInCredentialRequest(serverClientId: String): GetCredentialRequest {
            val trimmedClientId = serverClientId.trim()
            require(trimmedClientId.isNotEmpty()) { "Missing Google Web client ID" }
            val signInOption = GetSignInWithGoogleOption.Builder(trimmedClientId).build()
            return GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
        }
    }

    private val applicationContext = context.applicationContext
    private val credentialManager = CredentialManager.create(applicationContext)

    /**
     * 拉起系统 Credential Manager 显式 Google 账号登录选择面板（Sign in with Google），并验证 Drive 授权。
     */
    suspend fun signIn(
        activityContext: Context,
        serverClientId: String = DEFAULT_SERVER_CLIENT_ID
    ): Result<GoogleSignInResult> = withContext(Dispatchers.Main) {
        val trimmedClientId = serverClientId.trim()
        if (trimmedClientId.isEmpty()) {
            return@withContext Result.failure(RemoteBodyException("Missing Google Web client ID"))
        }
        try {
            val request = buildSignInCredentialRequest(trimmedClientId)

            val result = credentialManager.getCredential(
                context = activityContext,
                request = request
            )

            val credential = result.credential
            if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return@withContext Result.failure(RemoteBodyException("Unsupported credential type returned"))
            }

            val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data)
            val accountEmail = googleIdToken.email?.trim().orEmpty()
            if (accountEmail.isEmpty()) {
                return@withContext Result.failure(RemoteBodyException("Missing Google account email"))
            }
            val profile = GoogleAccountProfile(
                email = accountEmail,
                displayName = googleIdToken.displayName ?: googleIdToken.givenName ?: accountEmail,
                profilePictureUri = googleIdToken.profilePictureUri?.toString(),
                idToken = googleIdToken.idToken,
                isConnected = true
            )

            val authRequest = buildDriveAuthRequest(profile.email)
            val authClient = Identity.getAuthorizationClient(activityContext)
            val authResult = authClient.authorize(authRequest).awaitTask()

            if (authResult.hasResolution()) {
                val pendingIntent = authResult.pendingIntent
                    ?: return@withContext Result.failure(RemoteBodyException("Missing authorization resolution intent"))
                Result.success(GoogleSignInResult.NeedsResolution(profile, pendingIntent))
            } else {
                Result.success(GoogleSignInResult.Success(profile))
            }
        } catch (e: NoCredentialException) {
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * 获取指定 Google 账号当前有效的 Google Drive OAuth 2.0 Access Token（仅 AppData 隐藏空间）。
     * 由 Play Services 在后台自动命中缓存或静默续期。
     */
    suspend fun getAccessToken(accountEmail: String): Result<String> =
        authorizeScopeToken(accountEmail = accountEmail, scopes = listOf(DRIVE_APPDATA_SCOPE))

    /**
     * 按需增量申请用户 Google Drive 目录浏览与下载权限。
     * 开启 [isDriveReadOnlyEnabled] 时申请 `drive.readonly`，否则仅申请非敏感的 `drive.file`。
     * 未获授权时返回 [GoogleAuthResolutionRequiredException] 携带系统确认弹窗 [PendingIntent]。
     */
    suspend fun getDriveBrowseAccessToken(accountEmail: String): Result<String> =
        authorizeScopeToken(
            accountEmail = accountEmail,
            scopes = resolveDriveBrowseScopes(isDriveReadOnlyEnabled)
        )

    /**
     * 按需增量申请用户 Google Drive 文件写入权限（`drive.file`），用于向选定目录上传本地书籍。
     * 未获授权时返回 [GoogleAuthResolutionRequiredException] 携带系统确认弹窗 [PendingIntent]。
     */
    suspend fun getDriveWriteAccessToken(accountEmail: String): Result<String> =
        authorizeScopeToken(
            accountEmail = accountEmail,
            scopes = resolveDriveWriteScopes(isDriveReadOnlyEnabled)
        )

    private suspend fun authorizeScopeToken(
        accountEmail: String,
        scopes: List<String>
    ): Result<String> = withContext(Dispatchers.IO) {
        if (accountEmail.isBlank()) {
            return@withContext Result.failure(RemoteBodyException("Missing Google account email"))
        }
        try {
            val authRequest = buildDriveAuthRequest(accountEmail, scopes)
            val authClient = Identity.getAuthorizationClient(applicationContext)
            val authResult = authClient.authorize(authRequest).awaitTask()
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                Result.success(token)
            } else if (authResult.hasResolution()) {
                val pendingIntent = authResult.pendingIntent
                if (pendingIntent != null) {
                    Result.failure(GoogleAuthResolutionRequiredException(pendingIntent))
                } else {
                    Result.failure(RemoteBodyException("Google Drive authorization expired or required"))
                }
            } else {
                Result.failure(RemoteBodyException("Empty access token returned by Google Play Services"))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is GoogleAuthResolutionRequiredException) Result.failure(e)
            else Result.failure(RemoteNetworkException("Failed to acquire Google access token: ${e.message}", e))
        }
    }

    /**
     * 清除系统的 Google 登录凭据状态。
     */
    suspend fun signOut(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private fun buildDriveAuthRequest(
        accountEmail: String,
        scopes: List<String> = listOf(DRIVE_APPDATA_SCOPE)
    ): AuthorizationRequest {
        val account = Account(accountEmail, GOOGLE_ACCOUNT_TYPE)
        return AuthorizationRequest.builder()
            .setRequestedScopes(scopes.map(::Scope))
            .setAccount(account)
            .build()
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
