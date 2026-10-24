package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.data.storage.CryptoEngine
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "webdav_config"
private val Context.webDavDataStore by preferencesDataStore(name = DATA_STORE_NAME)

private data class RawWebDavConfig(
    val serverUrl: String,
    val username: String,
    val encodedPass: String,
    val rootDirectory: String
)

/**
 * WebDAV 远程服务器连接凭据与同步元数据持久化数据源，采用硬件安全 AES-GCM 加密保护认证密码。
 */
class WebDavConfigStore(context: Context) {
    private val context: Context = context.applicationContext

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
            RawWebDavConfig(
                serverUrl = prefs[Keys.SERVER_URL] ?: WebDavConfig.DEFAULT.serverUrl,
                username = prefs[Keys.USERNAME] ?: WebDavConfig.DEFAULT.username,
                encodedPass = prefs[Keys.PASSWORD_ENCODED].orEmpty(),
                rootDirectory = prefs[Keys.ROOT_DIRECTORY] ?: WebDavConfig.DEFAULT.rootDirectory
            )
        }
        .distinctUntilChanged()
        .map { raw ->
            WebDavConfig(
                serverUrl = raw.serverUrl,
                username = raw.username,
                password = CryptoEngine.decryptOrNull(raw.encodedPass).orEmpty(),
                rootDirectory = raw.rootDirectory
            )
        }
        .distinctUntilChanged()

    val lastUploadTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }
        .distinctUntilChanged()

    val lastSyncTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }
        .distinctUntilChanged()

    val lastVerifiedTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_VERIFIED_TIME] ?: 0L }
        .distinctUntilChanged()

    suspend fun updateConfig(config: WebDavConfig) {
        val cleanServerUrl = config.serverUrl.trim()
        val cleanUsername = config.username.trim()
        val cleanRoot = config.rootDirectory.trim().ifEmpty { WebDavConfig.DEFAULT.rootDirectory }
        context.webDavDataStore.edit { prefs ->
            val sameFields = prefs[Keys.SERVER_URL] == cleanServerUrl &&
                prefs[Keys.USERNAME] == cleanUsername &&
                prefs[Keys.ROOT_DIRECTORY] == cleanRoot

            if (sameFields && CryptoEngine.decryptOrNull(prefs[Keys.PASSWORD_ENCODED].orEmpty()).orEmpty() == config.password) {
                return@edit
            }

            prefs[Keys.SERVER_URL] = cleanServerUrl
            prefs[Keys.USERNAME] = cleanUsername
            prefs[Keys.PASSWORD_ENCODED] = CryptoEngine.encrypt(config.password)
            prefs[Keys.ROOT_DIRECTORY] = cleanRoot
        }
    }

    suspend fun recordVerified(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            if (prefs[Keys.LAST_VERIFIED_TIME] == time) return@edit
            prefs[Keys.LAST_VERIFIED_TIME] = time
        }
    }

    suspend fun recordUpload(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            if (prefs[Keys.LAST_UPLOAD_TIME] == time) return@edit
            prefs[Keys.LAST_UPLOAD_TIME] = time
        }
    }

    suspend fun recordSync(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            if (prefs[Keys.LAST_SYNC_TIME] == time) return@edit
            prefs[Keys.LAST_SYNC_TIME] = time
        }
    }

    suspend fun clearConfig() {
        context.webDavDataStore.edit { prefs ->
            if (prefs.asMap().isEmpty()) return@edit
            prefs.clear()
        }
    }
}
