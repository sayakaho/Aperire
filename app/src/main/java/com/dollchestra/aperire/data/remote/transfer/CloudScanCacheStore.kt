package com.dollchestra.aperire.data.remote.transfer

import android.content.Context
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
internal data class PersistedCloudScanCache(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val buckets: List<CloudCachedDirectoryBucket> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * 云端目录扫描结果磁盘持久化存储。
 *
 * 将各绑定目录的原始文件列表、Google Drive 追踪目录树与增量变更游标原子落盘至
 * `filesDir/cloud_scan_cache/directory_buckets.json`，使进程冷启动后也能 0ms SWR 展示并通过 `changes.list` 增量刷新。
 */
class CloudScanCacheStore internal constructor(
    private val baseDir: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, BASE_DIR_NAME))

    companion object {
        private const val TAG = "CloudScanCacheStore"
        private const val BASE_DIR_NAME = "cloud_scan_cache"
        private const val CACHE_FILE_NAME = "directory_buckets.json"
        private const val TEMP_CACHE_FILE_NAME = "directory_buckets.json.tmp"
    }

    private val ioLock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val cacheFile: File
        get() = File(baseDir, CACHE_FILE_NAME)

    private val tempCacheFile: File
        get() = File(baseDir, TEMP_CACHE_FILE_NAME)

    internal fun loadBuckets(): List<CloudCachedDirectoryBucket> = synchronized(ioLock) {
        if (tempCacheFile.isFile) {
            tempCacheFile.delete()
        }
        val file = cacheFile
        if (!file.isFile || file.length() <= 0L) {
            return emptyList()
        }
        return runCatching {
            val raw = file.readText(Charsets.UTF_8)
            val decoded = json.decodeFromString<PersistedCloudScanCache>(raw)
            if (decoded.schemaVersion == PersistedCloudScanCache.CURRENT_SCHEMA_VERSION) {
                decoded.buckets
            } else {
                emptyList()
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed to read persisted cloud scan cache, starting fresh", t)
        }.getOrDefault(emptyList())
    }

    internal fun saveBuckets(buckets: List<CloudCachedDirectoryBucket>) = synchronized(ioLock) {
        runCatching {
            if (buckets.isEmpty()) {
                clear()
                return@runCatching
            }
            baseDir.mkdirs()
            val payload = json.encodeToString(
                PersistedCloudScanCache(
                    schemaVersion = PersistedCloudScanCache.CURRENT_SCHEMA_VERSION,
                    buckets = buckets
                )
            )
            val tmp = tempCacheFile
            FileOutputStream(tmp).use { fos ->
                fos.write(payload.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            val target = cacheFile
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed to persist cloud scan cache", t)
        }
    }

    internal fun clear() = synchronized(ioLock) {
        runCatching {
            if (tempCacheFile.isFile) tempCacheFile.delete()
            if (cacheFile.isFile) cacheFile.delete()
        }.onFailure { t ->
            Log.w(TAG, "Failed to clear persisted cloud scan cache", t)
        }
    }
}
