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

private val Context.webDavDataStore by preferencesDataStore(name = "webdav_config")

/**
 * WebDAV 远程服务器连接凭据与同步元数据持久化数据源。
 *
 * 职责与业务边界：
 * - 负责服务器地址、用户名、根目录路径及硬件 AES-GCM 加密密码的安全持久化；
 * - 负责记录连通性验证、数据上传及双向合并同步的物理毫秒时间戳；
 * - 不负责 WebDAV 网络协议交互与 HTTP 请求（由 WebDavClient 负责）。
 *
 * 生命周期与托管约束：
 * - 进程单例或由 ViewModel 级数据流依赖注入持有，依托 Application [Context]。
 *
 * 并发与线程安全模型：
 * - 密码经 [CryptoEngine] 加解密，由 DataStore 内部事务锁保障读写线程安全。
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

    /** 响应式监听当前 WebDAV 配置的流式快照（密码已解密） */
    val configFlow: Flow<WebDavConfig> = context.webDavDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val default = WebDavConfig()
            val encodedPass = prefs[Keys.PASSWORD_ENCODED] ?: ""
            val decodedPass = decodePassword(encodedPass)

            WebDavConfig(
                serverUrl = prefs[Keys.SERVER_URL] ?: default.serverUrl,
                username = prefs[Keys.USERNAME] ?: default.username,
                password = decodedPass,
                rootDirectory = prefs[Keys.ROOT_DIRECTORY] ?: default.rootDirectory
            )
        }
        .distinctUntilChanged()

    /** 响应式监听最近一次向 WebDAV 上传备份成功的物理毫秒时间戳 */
    val lastUploadTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }
        .distinctUntilChanged()

    /** 响应式监听最近一次与 WebDAV 完成双向合并同步的物理毫秒时间戳 */
    val lastSyncTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }
        .distinctUntilChanged()

    /** 响应式监听最近一次 WebDAV 服务端连通性测试成功的物理毫秒时间戳 */
    val lastVerifiedTimeFlow: Flow<Long> = context.webDavDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_VERIFIED_TIME] ?: 0L }
        .distinctUntilChanged()

    /**
     * 写入并更新 WebDAV 连接参数，密码自动调用 [CryptoEngine] 进行硬件级加密。
     *
     * @param config 待持久化的 WebDAV 配置实体
     */
    suspend fun updateConfig(config: WebDavConfig) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = config.serverUrl.trim()
            prefs[Keys.USERNAME] = config.username.trim()
            prefs[Keys.PASSWORD_ENCODED] = encodePassword(config.password)
            prefs[Keys.ROOT_DIRECTORY] = config.rootDirectory.trim()
        }
    }

    /**
     * 记录连通性验证成功时间戳。
     *
     * @param time 物理毫秒时间戳，默认为当前系统物理时刻
     */
    suspend fun recordVerified(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.LAST_VERIFIED_TIME] = time
        }
    }

    /**
     * 记录上传备份成功时间戳。
     *
     * @param time 物理毫秒时间戳，默认为当前系统物理时刻
     */
    suspend fun recordUpload(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.LAST_UPLOAD_TIME] = time
        }
    }

    /**
     * 记录双向同步成功时间戳。
     *
     * @param time 物理毫秒时间戳，默认为当前系统物理时刻
     */
    suspend fun recordSync(time: Long = System.currentTimeMillis()) {
        context.webDavDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIME] = time
        }
    }

    /**
     * 清空存储的 WebDAV 服务器配置与凭证。
     */
    suspend fun clearConfig() {
        context.webDavDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private fun encodePassword(raw: String): String = CryptoEngine.encrypt(raw)

    private fun decodePassword(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return CryptoEngine.decryptOrNull(encoded) ?: ""
    }
}
