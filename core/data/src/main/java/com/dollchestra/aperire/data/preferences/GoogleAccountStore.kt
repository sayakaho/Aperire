package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "google_account_prefs"
private val Context.googleAccountDataStore by preferencesDataStore(name = DATA_STORE_NAME)

data class GoogleAuthTokens(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMillis: Long = 0L,
    val grantedScopes: Set<String> = emptySet()
) {
    val hasRefreshToken: Boolean
        get() = refreshToken.isNotBlank()

    companion object {
        val EMPTY = GoogleAuthTokens()
    }
}

private data class RawGoogleTokens(
    val rawAccessToken: String,
    val rawRefreshToken: String,
    val expiresAtMillis: Long,
    val grantedScopes: Set<String>
)

/**
 * Google 账号认证状态与 OAuth2 Token 持久化数据源，采用 Android Keystore AES-GCM 加密保护凭据。
 */
class GoogleAccountStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val EMAIL = stringPreferencesKey("google_email")
        val DISPLAY_NAME = stringPreferencesKey("google_display_name")
        val PROFILE_PICTURE_URI = stringPreferencesKey("google_profile_pic_uri")
        val ACCESS_TOKEN = stringPreferencesKey("google_access_token")
        val REFRESH_TOKEN = stringPreferencesKey("google_refresh_token")
        val ACCESS_TOKEN_EXPIRES_AT = longPreferencesKey("google_access_token_expires_at")
        val GRANTED_SCOPES = stringSetPreferencesKey("google_granted_scopes")
        val IS_CONNECTED = booleanPreferencesKey("google_is_connected")

        val LAST_UPLOAD_TIME = longPreferencesKey("google_last_upload_time")
        val LAST_SYNC_TIME = longPreferencesKey("google_last_sync_time")
    }

    val profileFlow: Flow<GoogleAccountProfile> = context.googleAccountDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            GoogleAccountProfile(
                email = prefs[Keys.EMAIL].orEmpty(),
                displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
                profilePictureUri = prefs[Keys.PROFILE_PICTURE_URI],
                isConnected = prefs[Keys.IS_CONNECTED] ?: false
            )
        }
        .distinctUntilChanged()

    val tokensFlow: Flow<GoogleAuthTokens> = context.googleAccountDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            RawGoogleTokens(
                rawAccessToken = prefs[Keys.ACCESS_TOKEN].orEmpty(),
                rawRefreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
                expiresAtMillis = prefs[Keys.ACCESS_TOKEN_EXPIRES_AT] ?: 0L,
                grantedScopes = prefs[Keys.GRANTED_SCOPES].orEmpty()
            )
        }
        .distinctUntilChanged()
        .map { raw ->
            GoogleAuthTokens(
                accessToken = CryptoEngine.decryptOrNull(raw.rawAccessToken).orEmpty(),
                refreshToken = CryptoEngine.decryptOrNull(raw.rawRefreshToken).orEmpty(),
                expiresAtMillis = raw.expiresAtMillis,
                grantedScopes = raw.grantedScopes
            )
        }
        .distinctUntilChanged()

    val lastUploadTimeFlow: Flow<Long> = context.googleAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }
        .distinctUntilChanged()

    val lastSyncTimeFlow: Flow<Long> = context.googleAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }
        .distinctUntilChanged()

    suspend fun saveSession(
        profile: GoogleAccountProfile,
        tokens: GoogleAuthTokens
    ) {
        val cleanEmail = profile.email.trim()
        val cleanDisplayName = profile.displayName.trim()
        val cleanPictureUri = profile.profilePictureUri?.trim()?.takeIf { it.isNotEmpty() }
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.EMAIL] = cleanEmail
            prefs[Keys.DISPLAY_NAME] = cleanDisplayName
            if (cleanPictureUri != null) {
                prefs[Keys.PROFILE_PICTURE_URI] = cleanPictureUri
            } else {
                prefs.remove(Keys.PROFILE_PICTURE_URI)
            }
            prefs[Keys.ACCESS_TOKEN] = CryptoEngine.encrypt(tokens.accessToken)
            prefs[Keys.REFRESH_TOKEN] = CryptoEngine.encrypt(tokens.refreshToken)
            prefs[Keys.ACCESS_TOKEN_EXPIRES_AT] = tokens.expiresAtMillis
            prefs[Keys.GRANTED_SCOPES] = tokens.grantedScopes
            prefs[Keys.IS_CONNECTED] = profile.isConnected
        }
    }

    suspend fun saveProfile(profile: GoogleAccountProfile) {
        val cleanEmail = profile.email.trim()
        val cleanDisplayName = profile.displayName.trim()
        val cleanPictureUri = profile.profilePictureUri?.trim()?.takeIf { it.isNotEmpty() }
        context.googleAccountDataStore.edit { prefs ->
            val sameFields = prefs[Keys.EMAIL] == cleanEmail &&
                prefs[Keys.DISPLAY_NAME] == cleanDisplayName &&
                prefs[Keys.PROFILE_PICTURE_URI] == cleanPictureUri &&
                (prefs[Keys.IS_CONNECTED] ?: false) == profile.isConnected
            if (sameFields) return@edit

            prefs[Keys.EMAIL] = cleanEmail
            prefs[Keys.DISPLAY_NAME] = cleanDisplayName
            if (cleanPictureUri != null) {
                prefs[Keys.PROFILE_PICTURE_URI] = cleanPictureUri
            } else {
                prefs.remove(Keys.PROFILE_PICTURE_URI)
            }
            prefs[Keys.IS_CONNECTED] = profile.isConnected
        }
    }

    suspend fun updateTokens(tokens: GoogleAuthTokens) {
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.ACCESS_TOKEN] = CryptoEngine.encrypt(tokens.accessToken)
            if (tokens.refreshToken.isNotBlank()) {
                prefs[Keys.REFRESH_TOKEN] = CryptoEngine.encrypt(tokens.refreshToken)
            }
            prefs[Keys.ACCESS_TOKEN_EXPIRES_AT] = tokens.expiresAtMillis
            prefs[Keys.GRANTED_SCOPES] = tokens.grantedScopes
        }
    }

    suspend fun clearTokens() {
        context.googleAccountDataStore.edit { prefs ->
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.ACCESS_TOKEN_EXPIRES_AT)
            prefs.remove(Keys.GRANTED_SCOPES)
        }
    }

    suspend fun recordUpload(time: Long = System.currentTimeMillis()) {
        context.googleAccountDataStore.edit { prefs ->
            if (prefs[Keys.LAST_UPLOAD_TIME] == time) return@edit
            prefs[Keys.LAST_UPLOAD_TIME] = time
        }
    }

    suspend fun recordSync(time: Long = System.currentTimeMillis()) {
        context.googleAccountDataStore.edit { prefs ->
            if (prefs[Keys.LAST_SYNC_TIME] == time) return@edit
            prefs[Keys.LAST_SYNC_TIME] = time
        }
    }

    suspend fun clearProfile() {
        context.googleAccountDataStore.edit { prefs ->
            if (prefs.asMap().isEmpty()) return@edit
            prefs.clear()
        }
    }
}
