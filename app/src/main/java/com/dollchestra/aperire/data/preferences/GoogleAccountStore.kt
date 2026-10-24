package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.data.storage.CryptoEngine
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "google_account_prefs"
private val Context.googleAccountDataStore by preferencesDataStore(name = DATA_STORE_NAME)

private data class RawAccountProfile(
    val email: String,
    val displayName: String,
    val profilePictureUri: String?,
    val rawToken: String,
    val isConnected: Boolean
)

/**
 * Google 账号认证状态与云端备份元数据持久化数据源，采用硬件安全 AES-GCM 加密保护访问凭据。
 */
class GoogleAccountStore(context: Context) {
    private val context: Context = context.applicationContext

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
            RawAccountProfile(
                email = prefs[Keys.EMAIL].orEmpty(),
                displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
                profilePictureUri = prefs[Keys.PROFILE_PICTURE_URI],
                rawToken = prefs[Keys.ID_TOKEN].orEmpty(),
                isConnected = prefs[Keys.IS_CONNECTED] ?: false
            )
        }
        .distinctUntilChanged()
        .map { raw ->
            GoogleAccountProfile(
                email = raw.email,
                displayName = raw.displayName,
                profilePictureUri = raw.profilePictureUri,
                idToken = CryptoEngine.decryptOrNull(raw.rawToken).orEmpty(),
                isConnected = raw.isConnected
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

    suspend fun saveProfile(profile: GoogleAccountProfile) {
        val cleanEmail = profile.email.trim()
        val cleanDisplayName = profile.displayName.trim()
        val cleanPictureUri = profile.profilePictureUri?.trim()?.takeIf { it.isNotEmpty() }
        context.googleAccountDataStore.edit { prefs ->
            val sameFields = prefs[Keys.EMAIL] == cleanEmail &&
                prefs[Keys.DISPLAY_NAME] == cleanDisplayName &&
                prefs[Keys.PROFILE_PICTURE_URI] == cleanPictureUri &&
                (prefs[Keys.IS_CONNECTED] ?: false) == profile.isConnected

            if (sameFields && CryptoEngine.decryptOrNull(prefs[Keys.ID_TOKEN].orEmpty()).orEmpty() == profile.idToken) {
                return@edit
            }

            prefs[Keys.EMAIL] = cleanEmail
            prefs[Keys.DISPLAY_NAME] = cleanDisplayName
            if (cleanPictureUri != null) {
                prefs[Keys.PROFILE_PICTURE_URI] = cleanPictureUri
            } else {
                prefs.remove(Keys.PROFILE_PICTURE_URI)
            }
            prefs[Keys.ID_TOKEN] = CryptoEngine.encrypt(profile.idToken)
            prefs[Keys.IS_CONNECTED] = profile.isConnected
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
