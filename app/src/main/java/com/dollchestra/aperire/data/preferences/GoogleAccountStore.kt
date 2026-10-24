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

private val Context.googleAccountDataStore by preferencesDataStore(name = "google_account_prefs")

/**
 * Google 账号认证状态与云端备份元数据持久化数据源。
 *
 * 职责与业务边界：
 * - 负责用户个人资料（邮箱、展示名、头像 URI）、登录连接状态以及硬件加密的 ID Token 的安全持久化；
 * - 负责记录最近一次向 Google Drive 上传与全量同步的物理时间戳；
 * - 不负责 Google 登录意图与 Activity 凭据交互（由 GoogleAuthManager 负责），不负责网络调用（由 GoogleDriveClient 负责）。
 *
 * 生命周期与托管约束：
 * - 进程单例或由 ViewModel 级数据流依赖注入持有，依托 Application [Context]。
 *
 * 并发与线程安全模型：
 * - ID Token 经 [CryptoEngine] 执行硬件安全 AES-GCM 加密后写入 DataStore 事务，具备跨线程并发安全性。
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

    /** 响应式监听当前 Google 账号的资料快照（内部自动解密 Token） */
    val profileFlow: Flow<GoogleAccountProfile> = context.googleAccountDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val rawToken = prefs[Keys.ID_TOKEN]
            val resolvedToken = if (rawToken != null && CryptoEngine.isEncrypted(rawToken)) {
                CryptoEngine.decryptOrNull(rawToken) ?: ""
            } else {
                ""
            }
            GoogleAccountProfile(
                email = prefs[Keys.EMAIL] ?: "",
                displayName = prefs[Keys.DISPLAY_NAME] ?: "",
                profilePictureUri = prefs[Keys.PROFILE_PICTURE_URI],
                idToken = resolvedToken,
                isConnected = prefs[Keys.IS_CONNECTED] ?: false
            )
        }
        .distinctUntilChanged()

    /** 响应式监听最近一次向 Google Drive 成功上传备份的毫秒时间戳 */
    val lastUploadTimeFlow: Flow<Long> = context.googleAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }
        .distinctUntilChanged()

    /** 响应式监听最近一次与 Google Drive 完成双向合并同步的毫秒时间戳 */
    val lastSyncTimeFlow: Flow<Long> = context.googleAccountDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }
        .distinctUntilChanged()

    /**
     * 保存 Google 账号资料并对 ID Token 执行硬件加密。
     *
     * @param profile 待持久化的 Google 账号资料实体
     */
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

    /**
     * 记录当前时刻为最新一次上传备份时间。
     */
    suspend fun recordUpload() {
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.LAST_UPLOAD_TIME] = System.currentTimeMillis()
        }
    }

    /**
     * 记录当前时刻为最新一次双向同步时间。
     */
    suspend fun recordSync() {
        context.googleAccountDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIME] = System.currentTimeMillis()
        }
    }

    /**
     * 清空存储的所有 Google 账号偏好与加密凭证。
     */
    suspend fun clearProfile() {
        context.googleAccountDataStore.edit { prefs ->
            prefs.clear()
        }
    }
}
