package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.S3Config
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val DATA_STORE_NAME = "s3_config"
private val Context.s3DataStore by preferencesDataStore(name = DATA_STORE_NAME)

private data class RawS3Config(
    val endpointUrl: String,
    val region: String,
    val bucket: String,
    val accessKeyId: String,
    val encodedSecretKey: String,
    val rootDirectory: String,
    val pathStyle: Boolean
)

/**
 * S3 兼容对象存储连接凭据与同步元数据持久化数据源，采用硬件安全 AES-GCM 加密保护 Secret Access Key。
 */
class S3ConfigStore(context: Context) {
    private val context: Context = context.applicationContext

    private object Keys {
        val ENDPOINT_URL = stringPreferencesKey("s3_endpoint_url")
        val REGION = stringPreferencesKey("s3_region")
        val BUCKET = stringPreferencesKey("s3_bucket")
        val ACCESS_KEY_ID = stringPreferencesKey("s3_access_key_id")
        val SECRET_ACCESS_KEY_ENCODED = stringPreferencesKey("s3_secret_access_key_encoded")
        val ROOT_DIRECTORY = stringPreferencesKey("s3_root_directory")
        val PATH_STYLE = booleanPreferencesKey("s3_path_style")

        val LAST_VERIFIED_TIME = longPreferencesKey("s3_last_verified_time")
        val LAST_UPLOAD_TIME = longPreferencesKey("s3_last_upload_time")
        val LAST_SYNC_TIME = longPreferencesKey("s3_last_sync_time")
    }

    val configFlow: Flow<S3Config> = context.s3DataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            RawS3Config(
                endpointUrl = prefs[Keys.ENDPOINT_URL] ?: S3Config.DEFAULT.endpointUrl,
                region = prefs[Keys.REGION] ?: S3Config.DEFAULT.region,
                bucket = prefs[Keys.BUCKET] ?: S3Config.DEFAULT.bucket,
                accessKeyId = prefs[Keys.ACCESS_KEY_ID] ?: S3Config.DEFAULT.accessKeyId,
                encodedSecretKey = prefs[Keys.SECRET_ACCESS_KEY_ENCODED].orEmpty(),
                rootDirectory = prefs[Keys.ROOT_DIRECTORY] ?: S3Config.DEFAULT.rootDirectory,
                pathStyle = prefs[Keys.PATH_STYLE] ?: S3Config.DEFAULT.pathStyle
            )
        }
        .distinctUntilChanged()
        .map { raw ->
            S3Config(
                endpointUrl = raw.endpointUrl,
                region = raw.region,
                bucket = raw.bucket,
                accessKeyId = raw.accessKeyId,
                secretAccessKey = CryptoEngine.decryptOrNull(raw.encodedSecretKey).orEmpty(),
                rootDirectory = raw.rootDirectory,
                pathStyle = raw.pathStyle
            )
        }
        .distinctUntilChanged()

    val lastUploadTimeFlow: Flow<Long> = context.s3DataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_UPLOAD_TIME] ?: 0L }
        .distinctUntilChanged()

    val lastSyncTimeFlow: Flow<Long> = context.s3DataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_SYNC_TIME] ?: 0L }
        .distinctUntilChanged()

    val lastVerifiedTimeFlow: Flow<Long> = context.s3DataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[Keys.LAST_VERIFIED_TIME] ?: 0L }
        .distinctUntilChanged()

    suspend fun updateConfig(config: S3Config) {
        val cleanEndpoint = config.endpointUrl.trim()
        val cleanRegion = config.region.trim().ifEmpty { S3Config.DEFAULT_REGION }
        val cleanBucket = config.bucket.trim()
        val cleanAccessKey = config.accessKeyId.trim()
        val cleanRoot = config.rootDirectory.trim().ifEmpty { S3Config.DEFAULT_ROOT_DIRECTORY }
        context.s3DataStore.edit { prefs ->
            val sameFields = prefs[Keys.ENDPOINT_URL] == cleanEndpoint &&
                prefs[Keys.REGION] == cleanRegion &&
                prefs[Keys.BUCKET] == cleanBucket &&
                prefs[Keys.ACCESS_KEY_ID] == cleanAccessKey &&
                prefs[Keys.ROOT_DIRECTORY] == cleanRoot &&
                (prefs[Keys.PATH_STYLE] ?: S3Config.DEFAULT.pathStyle) == config.pathStyle

            if (sameFields &&
                CryptoEngine.decryptOrNull(prefs[Keys.SECRET_ACCESS_KEY_ENCODED].orEmpty()).orEmpty() == config.secretAccessKey
            ) {
                return@edit
            }

            prefs[Keys.ENDPOINT_URL] = cleanEndpoint
            prefs[Keys.REGION] = cleanRegion
            prefs[Keys.BUCKET] = cleanBucket
            prefs[Keys.ACCESS_KEY_ID] = cleanAccessKey
            prefs[Keys.SECRET_ACCESS_KEY_ENCODED] = CryptoEngine.encrypt(config.secretAccessKey)
            prefs[Keys.ROOT_DIRECTORY] = cleanRoot
            prefs[Keys.PATH_STYLE] = config.pathStyle
        }
    }

    suspend fun recordVerified(time: Long = System.currentTimeMillis()) {
        context.s3DataStore.edit { prefs ->
            if (prefs[Keys.LAST_VERIFIED_TIME] == time) return@edit
            prefs[Keys.LAST_VERIFIED_TIME] = time
        }
    }

    suspend fun recordUpload(time: Long = System.currentTimeMillis()) {
        context.s3DataStore.edit { prefs ->
            if (prefs[Keys.LAST_UPLOAD_TIME] == time) return@edit
            prefs[Keys.LAST_UPLOAD_TIME] = time
        }
    }

    suspend fun recordSync(time: Long = System.currentTimeMillis()) {
        context.s3DataStore.edit { prefs ->
            if (prefs[Keys.LAST_SYNC_TIME] == time) return@edit
            prefs[Keys.LAST_SYNC_TIME] = time
        }
    }

    suspend fun clearConfig() {
        context.s3DataStore.edit { prefs ->
            if (prefs.asMap().isEmpty()) return@edit
            prefs.clear()
        }
    }
}
