package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteBodyException
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 基于现代 Jetpack Credential Manager API 实现的 Google 认证管理器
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
     * 拉起 Credential Manager 凭据选择面板进行 Google 账号一键免密登录
     * @param activityContext 用于展示系统底部 Sheet 的 Activity 上下文
     * @param serverClientId 可选 Web/Server Client ID（默认使用内置 [DEFAULT_SERVER_CLIENT_ID]）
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
            Result.failure(e)
        }
    }

    /**
     * 退出当前登录凭据状态
     */
    suspend fun signOut(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
