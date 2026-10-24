package com.dollchestra.aperire.data.repository

import android.util.Log
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.sync.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.InputStream

/**
 * WebDAV 协议远端同步服务仓储。
 *
 * 职责与业务边界：
 * - 负责 WebDAV 服务器连接凭据与路径配置的 DataStore 持有；
 * - 负责网络连通性探活、同步快照的上传与增量拉取、以及远端孤儿书籍与无效封面的垃圾回收（GC）；
 * - 不负责 WebDAV 协议报文的编解码（由 WebDavClient 负责）或跨设备数据冲突合并（由 SyncCoordinator 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管。
 *
 * 并发与线程安全模型：
 * - 无可变内部状态，底层网络与存储调用均具备线程安全保障，支持挂起函数并发调用。
 */
class WebDavRepository(
    private val configStore: WebDavConfigStore,
    private val bookRepository: BookRepository,
    private val syncCoordinator: SyncCoordinator,
    private val client: WebDavClient = WebDavClient()
) {
    companion object {
        const val TAG = "WebDavRepository"
        const val SYNC_METADATA_FILENAME = "sync_metadata.json"
        const val REMOTE_BOOKS_DIR = "books"
        const val REMOTE_COVERS_DIR = "covers"
        const val GC_ORPHAN_HASH_MIN_LENGTH = 8
    }

    val configFlow: Flow<WebDavConfig> = configStore.configFlow

    val lastVerifiedTimeFlow: Flow<Long> = configStore.lastVerifiedTimeFlow

    val lastUploadTimeFlow: Flow<Long> = configStore.lastUploadTimeFlow

    val lastSyncTimeFlow: Flow<Long> = configStore.lastSyncTimeFlow

    suspend fun saveConfig(config: WebDavConfig) {
        configStore.updateConfig(config)
    }

    suspend fun clearConfig() {
        configStore.clearConfig()
    }

    /**
     * 测试指定配置的 WebDAV 连通性与目录可写权限。
     *
     * 测试成功后会自动记录验证通过时间戳。
     */
    suspend fun testConnection(config: WebDavConfig): Result<Unit> {
        val result = client.testConnection(config)
        if (result.isSuccess) {
            configStore.recordVerified()
        }
        return result
    }

    /**
     * 上传同步快照及按需勾选的本地图书与封面二进制资源到云端。
     *
     * 上传成功后将自动执行远端孤儿图书文件 GC 回收。
     */
    suspend fun uploadSnapshot(customContent: String? = null): Result<Unit> {
        val config = configFlow.first()
        if (!config.isValid) {
            return Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        if (customContent == null) {
            val gateway = createGateway(config)
            syncCoordinator.uploadLocalBookAssetsIfNeeded(gateway)
        }

        val payload = customContent ?: syncCoordinator.buildSnapshotPayload()

        val uploadResult = client.uploadText(
            config = config,
            relativePath = SYNC_METADATA_FILENAME,
            content = payload
        )

        if (uploadResult.isSuccess) {
            configStore.recordUpload()
            pruneOrphanRemoteBooks(config)
        }
        return uploadResult
    }

    suspend fun syncOrPullSnapshot(): Result<String?> {
        val config = configFlow.first()
        if (!config.isValid) {
            return Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val downloadResult = client.downloadText(
            config = config,
            relativePath = SYNC_METADATA_FILENAME
        )

        if (downloadResult.isSuccess) {
            configStore.recordSync()
            val content = downloadResult.getOrNull()
            if (!content.isNullOrBlank()) {
                syncCoordinator.mergeRemoteSnapshotToLocal(
                    content = content,
                    gateway = createGateway(config)
                )
            }
        }
        return downloadResult
    }

    private fun createGateway(config: WebDavConfig): RemoteBinaryGateway = object : RemoteBinaryGateway {
        override suspend fun listBookFiles(): Set<String> =
            client.listFiles(config, REMOTE_BOOKS_DIR).getOrDefault(emptyList()).toSet()

        override suspend fun listCoverFiles(): Set<String> =
            client.listFiles(config, REMOTE_COVERS_DIR).getOrDefault(emptyList()).toSet()

        override suspend fun uploadBookFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = client.uploadBinary(config, "$REMOTE_BOOKS_DIR/$fileName", contentLength, streamProvider)

        override suspend fun uploadCoverFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = client.uploadBinary(config, "$REMOTE_COVERS_DIR/$fileName", contentLength, streamProvider)

        override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> =
            client.downloadBinary(config, "$REMOTE_BOOKS_DIR/$fileName", targetFile)

        override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
            client.downloadBinary(config, "$REMOTE_COVERS_DIR/$fileName", targetFile)
    }

    /**
     * 自动比对云端 /books/ 目录下的文件与本地活跃 fileHash 列表，
     * 删除已被新版本更替或已被删除的孤儿旧版本文件（GC 垃圾回收）。
     */
    private suspend fun pruneOrphanRemoteBooks(config: WebDavConfig) {
        try {
            val remoteFilesResult = client.listFiles(config, REMOTE_BOOKS_DIR)
            val remoteFiles = remoteFilesResult.getOrNull()
            if (remoteFiles.isNullOrEmpty()) {
                remoteFilesResult.exceptionOrNull()?.let {
                    Log.w(TAG, "Remote orphan scan skipped: failed to list /$REMOTE_BOOKS_DIR", it)
                }
                return
            }

            val localBooks = bookRepository.getAllBooks().first()
            val activeHashes = localBooks.mapNotNull { it.fileHash }.toSet()

            for (fileName in remoteFiles) {
                val dotIndex = fileName.lastIndexOf('.')
                val nameWithoutExt = if (dotIndex != -1) fileName.substring(0, dotIndex) else fileName
                val hashSnippet = nameWithoutExt.substringAfterLast('-', "")
                if (hashSnippet.isNotEmpty() && hashSnippet.length >= GC_ORPHAN_HASH_MIN_LENGTH) {
                    val isActive = activeHashes.any { it.startsWith(hashSnippet, ignoreCase = true) }
                    if (!isActive) {
                        client.deleteFile(config, "$REMOTE_BOOKS_DIR/$fileName")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Remote orphan pruning failed", e)
        }
    }
}
