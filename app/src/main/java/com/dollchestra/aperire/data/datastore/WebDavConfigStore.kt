package com.dollchestra.aperire.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.data.security.CryptoEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.webDavDataStore by preferencesDataStore(name = "webdav_config")

class WebDavConfigStore(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("webdav_server_url")
        val USERNAME = stringPreferencesKey("webdav_username")
        val PASSWORD_ENCODED = stringPreferencesKey("webdav_password_encoded")
        val ROOT_DIRECTORY = stringPreferencesKey("webdav_root_directory")

        val LAST_VERIFIED_TIME = longPreferencesKey("webdav_last_verified_time")
        val LAST_UPLOAD_TIME = longPreferencesKey("webdav_last_upload_time")
        val LAST_SYNC_TIME = longPreferencesKey("webdav_last_sync_time")
    }

    val configFlow: Flow<WebDavConfig> = context.webDavDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val encodedPass = prefs[Keys.PASSWORD_ENCODED] ?: ""
            val decodedPass = decodePassword(encodedPass)

            WebDavConfig(
                serverUrl = prefs[Keys.SERVER_URL] ?: "",
                username = prefs[Keys.USERNAME] ?: "",
                password = decodedPass,
                rootDirectory = prefs[Keys.ROOT_DIRECTORY] ?: "/Aperire"
            )
        }

    val lastUploadTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }

    val lastSyncTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }

    val lastVerifiedTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_VERIFIED_TIME] ?: 0L }

    suspend fun updateConfig(config: WebDavConfig) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = config.serverUrl.trim()
            prefs[Keys.USERNAME] = config.username.trim()
            prefs[Keys.PASSWORD_ENCODED] = encodePassword(config.password)
            prefs[Keys.ROOT_DIRECTORY] = config.rootDirectory.trim()
        }
    }

    suspend fun recordVerified(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.LAST_VERIFIED_TIME] = time
        }
    }

    suspend fun recordUpload(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.LAST_UPLOAD_TIME] = time
        }
    }

    suspend fun recordSync(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIME] = time
        }
    }

    suspend fun clearConfig() {
        context.webDavDataStore.edit { prefs ->
            prefs.remove(Keys.SERVER_URL)
            prefs.remove(Keys.USERNAME)
            prefs.remove(Keys.PASSWORD_ENCODED)
            prefs.remove(Keys.ROOT_DIRECTORY)
            prefs.remove(Keys.LAST_VERIFIED_TIME)
        }
    }

    private fun encodePassword(raw: String): String = CryptoEngine.encrypt(raw)

    private fun decodePassword(encoded: String): String {
        if (encoded.isEmpty()) return ""
        if (CryptoEngine.isEncrypted(encoded)) {
            return CryptoEngine.decryptOrNull(encoded) ?: ""
        }
        // 兼容历史存量 Base64 编码
        return runCatching {
            String(android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrDefault(encoded)
    }
}
