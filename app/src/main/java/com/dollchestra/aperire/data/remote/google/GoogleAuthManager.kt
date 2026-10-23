package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 基于 Jetpack Credential Manager API 的 Google 认证授权管理器。
 *
 * 职责与业务边界：
 * - 负责拉起系统级 Credential Manager 弹窗，执行 Google ID Token 免密登录与凭据清除交互；
 * - 不负责 ID Token 的加密存储（由 GoogleAccountStore 负责）或 Google Drive API 通信（由 GoogleDriveClient 负责）。
 *
 * 生命周期与托管约束：
 * - 依托 Android [Context] 构建，由登录设置相关 ViewModel 依赖持有。
 *
 * 并发与线程安全模型：
 * - 弹窗拉起强制在主线程调度 (`Dispatchers.Main`)，凭据状态清除调度在 IO 线程 (`Dispatchers.IO`)。
 */
class GoogleAuthManager(context: Context) {

    companion object {
        /**
         * 默认 Google OAuth 2.0 Web/Server Client ID，供云端凭据校验使用
         */
        const val DEFAULT_SERVER_CLIENT_ID = "1046992832918-glcokvg4v56si3qhe7ie2dndfc0drgmq.apps.googleusercontent.com"
    }

    private val credentialManager = CredentialManager.create(context.applicationContext)

    /**
     * 拉起系统 Credential Manager 凭据选择面板进行 Google 账号一键免密登录。
     *
     * @param activityContext 用于挂载展示系统底部 Sheet 的 Activity 上下文
     * @param serverClientId Web/Server Client ID，默认使用内置 [DEFAULT_SERVER_CLIENT_ID]
     * @return 登录成功返回 [GoogleAccountProfile] 结果，用户取消或认证失败返回包含异常的 Result
     */
    suspend fun signIn(
        activityContext: Context,
        serverClientId: String = DEFAULT_SERVER_CLIENT_ID
    ): Result<GoogleAccountProfile> = withContext(Dispatchers.Main) {
        try {
            val googleIdOptionBuilder = GetGoogleIdOption.Builder()
                .setAutoSelectEnabled(false)
                .setFilterByAuthorizedAccounts(false)

            if (serverClientId.isNotBlank()) {
                googleIdOptionBuilder.setServerClientId(serverClientId)
            }

            val googleIdOption = googleIdOptionBuilder.build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val result = credentialManager.getCredential(
                context = activityContext,
                request = request
            )

            val credential = result.credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data)
                Result.success(
                    GoogleAccountProfile(
                        email = googleIdToken.id,
                        displayName = googleIdToken.displayName ?: googleIdToken.givenName ?: googleIdToken.id,
                        profilePictureUri = googleIdToken.profilePictureUri?.toString(),
                        idToken = googleIdToken.idToken,
                        isConnected = true
                    )
                )
            } else {
                Result.failure(RemoteBodyException("Unsupported credential type returned"))
            }
        } catch (e: GetCredentialCancellationException) {
            Result.failure(e)
        } catch (e: GetCredentialException) {
            Result.failure(e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * 清除系统的 Google 登录凭据状态。
     *
     * @return 成功返回 Result.success(Unit)，发生异常返回包含具体错误的 Result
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
}
