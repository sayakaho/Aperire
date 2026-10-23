package com.dollchestra.aperire.data.repository

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.sync.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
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
 * - 进程级单例，由 [RepositoryProvider] 延迟双检锁全局托管，生命周期贯穿 Application [Context]。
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

    constructor(
        context: Context,
        configStore: WebDavConfigStore = WebDavConfigStore(context),
        bookRepository: BookRepository = BookRepository(context)
    ) : this(
        configStore = configStore,
        bookRepository = bookRepository,
        syncCoordinator = SyncCoordinator(context, bookRepository = bookRepository)
    )

    /**
     * 响应式监听当前保存的 WebDAV 配置。
     */
    val configFlow: Flow<WebDavConfig> = configStore.configFlow

    /**
     * 响应式监听最近一次连接验证通过的时间戳。
     */
    val lastVerifiedTimeFlow: Flow<Long> = configStore.lastVerifiedTimeFlow

    /**
     * 响应式监听最近一次快照上传成功的时间戳。
     */
    val lastUploadTimeFlow: Flow<Long> = configStore.lastUploadTimeFlow

    /**
     * 响应式监听最近一次快照同步完成的时间戳。
     */
    val lastSyncTimeFlow: Flow<Long> = configStore.lastSyncTimeFlow

    /**
     * 保存或更新 WebDAV 服务器连接配置。
     *
     * @param config 待保存的配置对象
     */
    suspend fun saveConfig(config: WebDavConfig) {
        configStore.updateConfig(config)
    }

    /**
     * 清除本地持久化的 WebDAV 配置信息并重置认证状态。
     */
    suspend fun clearConfig() {
        configStore.clearConfig()
    }

    /**
     * 测试指定配置的 WebDAV 连通性与目录可写权限。
     *
     * 测试成功后会自动记录验证通过时间戳。
     *
     * @param config 待测试的 WebDAV 配置
     * @return 成功返回 `Result.success(Unit)`；失败返回带具体异常的 `Result.failure`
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
     *
     * @param customContent 自定义覆盖的快照 JSON 内容；若为 null 则通过 [SyncCoordinator] 自动组装
     * @return 上传结果
     */
    suspend fun uploadSnapshot(customContent: String? = null): Result<Unit> {
        val config = configFlow.first()
        if (!config.isValid) {
            return Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val payload = when {
            customContent != null -> customContent
            else -> syncCoordinator.buildSnapshotPayload()
        }

        if (customContent == null) {
            syncCoordinator.uploadLocalBookAssetsIfNeeded(createGateway(config))
        }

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

    /**
     * 从云端拉取同步快照，并按用户同步维度偏好合入本地数据库与存储。
     *
     * @return 成功返回拉取的快照 JSON 文本（远端不存在时为 null）；失败返回包装异常的结果
     */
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

    /**
     * 构建适配当前 WebDAV 连接凭据与远端目录结构的二进制资源传输网关。
     */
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
        val booksRepo = bookRepository
        try {
            val remoteFilesResult = client.listFiles(config, REMOTE_BOOKS_DIR)
            val remoteFiles = remoteFilesResult.getOrNull()
            if (remoteFiles.isNullOrEmpty()) {
                remoteFilesResult.exceptionOrNull()?.let {
                    Log.w(TAG, "Remote orphan scan skipped: failed to list /$REMOTE_BOOKS_DIR", it)
                }
                return
            }

            val localBooks = booksRepo.getAllBooks().first()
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
