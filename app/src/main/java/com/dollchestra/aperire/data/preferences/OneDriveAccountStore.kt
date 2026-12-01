package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "onedrive_account_prefs"
private val Context.oneDriveAccountDataStore by preferencesDataStore(name = DATA_STORE_NAME)

data class OneDriveAuthTokens(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMillis: Long = 0L
) {
    val hasRefreshToken: Boolean
        get() = refreshToken.isNotBlank()

    companion object {
        val EMPTY = OneDriveAuthTokens()
    }
}

private data class RawOneDriveTokens(
    val rawAccessToken: String,
    val rawRefreshToken: String,
    val expiresAtMillis: Long
)

/**
 * OneDrive 账号认证状态与 OAuth2 Token 持久化数据源，采用硬件安全 AES-GCM 加密保护访问与刷新凭据。
 */
class OneDriveAccountStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val USER_ID = stringPreferencesKey("onedrive_user_id")
        val EMAIL = stringPreferencesKey("onedrive_email")
        val DISPLAY_NAME = stringPreferencesKey("onedrive_display_name")
        val ACCESS_TOKEN = stringPreferencesKey("onedrive_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("onedrive_refresh_token")
        val ACCESS_TOKEN_EXPIRES_AT = longPreferencesKey("onedrive_access_token_expires_at")
        val IS_CONNECTED = booleanPreferencesKey("onedrive_is_connected")

        val LAST_UPLOAD_TIME = longPreferencesKey("onedrive_last_upload_time")
        val LAST_SYNC_TIME = longPreferencesKey("onedrive_last_sync_time")
    }

    val profileFlow: Flow<OneDriveAccountProfile> = context.oneDriveAccountDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            OneDriveAccountProfile(
                userId = prefs[Keys.USER_ID].orEmpty(),
                email = prefs[Keys.EMAIL].orEmpty(),
                displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
                isConnected = prefs[Keys.IS_CONNECTED] ?: false
            )
        }
        .distinctUntilChanged()

    val tokensFlow: Flow<OneDriveAuthTokens> = context.oneDriveAccountDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            RawOneDriveTokens(
                rawAccessToken = prefs[Keys.ACCESS_TOKEN].orEmpty(),
                rawRefreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
                expiresAtMillis = prefs[Keys.ACCESS_TOKEN_EXPIRES_AT] ?: 0L
            )
        }
        .distinctUntilChanged()
        .map { raw ->
            OneDriveAuthTokens(
                accessToken = CryptoEngine.decryptOrNull(raw.rawAccessToken).orEmpty(),
                refreshToken = CryptoEngine.decryptOrNull(raw.rawRefreshToken).orEmpty(),
                expiresAtMillis = raw.expiresAtMillis
            )
        }
        .distinctUntilChanged()

    val lastUploadTimeFlow: Flow<Long> = context.oneDriveAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }
        .distinctUntilChanged()

    val lastSyncTimeFlow: Flow<Long> = context.oneDriveAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }
        .distinctUntilChanged()

    suspend fun saveSession(
        profile: OneDriveAccountProfile,
        tokens: OneDriveAuthTokens
    ) {
        val cleanUserId = profile.userId.trim()
        val cleanEmail = profile.email.trim()
        val cleanDisplayName = profile.displayName.trim()
        context.oneDriveAccountDataStore.edit { prefs ->
            prefs[Keys.USER_ID] = cleanUserId
            prefs[Keys.EMAIL] = cleanEmail
            prefs[Keys.DISPLAY_NAME] = cleanDisplayName
            prefs[Keys.ACCESS_TOKEN] = CryptoEngine.encrypt(tokens.accessToken)
            prefs[Keys.REFRESH_TOKEN] = CryptoEngine.encrypt(tokens.refreshToken)
            prefs[Keys.ACCESS_TOKEN_EXPIRES_AT] = tokens.expiresAtMillis
            prefs[Keys.IS_CONNECTED] = profile.isConnected
        }
    }

    suspend fun updateTokens(tokens: OneDriveAuthTokens) {
        context.oneDriveAccountDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = CryptoEngine.encrypt(tokens.accessToken)
            if (tokens.refreshToken.isNotBlank()) {
                prefs[Keys.REFRESH_TOKEN] = CryptoEngine.encrypt(tokens.refreshToken)
            }
            prefs[Keys.ACCESS_TOKEN_EXPIRES_AT] = tokens.expiresAtMillis
        }
    }

    suspend fun recordUpload(time: Long = System.currentTimeMillis()) {
        context.oneDriveAccountDataStore.edit { prefs ->
            if (prefs[Keys.LAST_UPLOAD_TIME] == time) return@edit
            prefs[Keys.LAST_UPLOAD_TIME] = time
        }
    }

    suspend fun recordSync(time: Long = System.currentTimeMillis()) {
        context.oneDriveAccountDataStore.edit { prefs ->
            if (prefs[Keys.LAST_SYNC_TIME] == time) return@edit
            prefs[Keys.LAST_SYNC_TIME] = time
        }
    }

    suspend fun clearSession() {
        context.oneDriveAccountDataStore.edit { prefs ->
            if (prefs.asMap().isEmpty()) return@edit
            prefs.clear()
        }
    }
}
