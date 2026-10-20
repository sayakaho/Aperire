package com.dollchestra.aperire.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.data.remote.google.GoogleAccountProfile
import com.dollchestra.aperire.data.security.CryptoEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.googleAccountDataStore by preferencesDataStore(name = "google_account_prefs")

class GoogleAccountStore(private val context: Context) {

    private object Keys {
        val EMAIL = stringPreferencesKey("google_email")
        val DISPLAY_NAME = stringPreferencesKey("google_display_name")
        val PROFILE_PICTURE_URI = stringPreferencesKey("google_profile_pic_uri")
        val ID_TOKEN = stringPreferencesKey("google_id_token")
        val IS_CONNECTED = booleanPreferencesKey("google_is_connected")

        val LAST_UPLOAD_TIME = longPreferencesKey("google_last_upload_time")
        val LAST_SYNC_TIME = longPreferencesKey("google_last_sync_time")
    }

    val profileFlow: Flow<GoogleAccountProfile> = context.googleAccountDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val rawToken = prefs[Keys.ID_TOKEN]
            val resolvedToken = when {
                rawToken == null -> ""
                CryptoEngine.isEncrypted(rawToken) -> CryptoEngine.decryptOrNull(rawToken) ?: ""
                else -> rawToken // 兼容历史未加密的明文 Token
            }
            GoogleAccountProfile(
                email = prefs[Keys.EMAIL] ?: "",
                displayName = prefs[Keys.DISPLAY_NAME] ?: "",
                profilePictureUri = prefs[Keys.PROFILE_PICTURE_URI],
                idToken = resolvedToken,
                isConnected = prefs[Keys.IS_CONNECTED] ?: false
            )
        }

    val lastUploadTimeFlow: Flow<Long> = context.googleAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }

    val lastSyncTimeFlow: Flow<Long> = context.googleAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }

    suspend fun saveProfile(profile: GoogleAccountProfile) {
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.EMAIL] = profile.email
            prefs[Keys.DISPLAY_NAME] = profile.displayName
            if (profile.profilePictureUri != null) {
                prefs[Keys.PROFILE_PICTURE_URI] = profile.profilePictureUri
            } else {
                prefs.remove(Keys.PROFILE_PICTURE_URI)
            }
            prefs[Keys.ID_TOKEN] = CryptoEngine.encrypt(profile.idToken)
            prefs[Keys.IS_CONNECTED] = profile.isConnected
        }
    }

    suspend fun recordUpload() {
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.LAST_UPLOAD_TIME] = System.currentTimeMillis()
        }
    }

    suspend fun recordSync() {
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIME] = System.currentTimeMillis()
        }
    }

    suspend fun clearProfile() {
        context.googleAccountDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
