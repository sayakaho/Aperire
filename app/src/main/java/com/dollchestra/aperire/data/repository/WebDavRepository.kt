package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.datastore.WebDavConfigStore
import com.dollchestra.aperire.data.remote.sync.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.InputStream

class WebDavRepository(
    private val configStore: WebDavConfigStore,
    private val bookRepository: BookRepository? = null,
    private val syncCoordinator: SyncCoordinator? = null,
    private val client: WebDavClient = WebDavClient()
) {
    constructor(
        context: Context,
        configStore: WebDavConfigStore = WebDavConfigStore(context),
        bookRepository: BookRepository = BookRepository(context)
    ) : this(
        configStore = configStore,
        bookRepository = bookRepository,
        syncCoordinator = SyncCoordinator(context, bookRepository = bookRepository)
    )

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
     * 测试连接
     */
    suspend fun testConnection(config: WebDavConfig): Result<Unit> {
        val result = client.testConnection(config)
        if (result.isSuccess) {
            configStore.recordVerified()
        }
        return result
    }

    /**
     * 上传快照及按需勾选的二进制资源到云端
     */
    suspend fun uploadSnapshot(customContent: String? = null): Result<Unit> {
        val config = configFlow.first()
        if (!config.isValid) {
            return Result.failure(IllegalStateException("WebDAV 配置未完善"))
        }

        val payload = when {
            customContent != null -> customContent
            syncCoordinator != null -> syncCoordinator.buildSnapshotPayload()
            else -> buildInitialSnapshotPayload()
        }

        if (customContent == null && syncCoordinator != null) {
            syncCoordinator.uploadLocalBookAssetsIfNeeded(createGateway(config))
        }

        val uploadResult = client.uploadText(
            config = config,
            relativePath = "sync_metadata.json",
            content = payload
        )

        if (uploadResult.isSuccess) {
            configStore.recordUpload()
            pruneOrphanRemoteBooks(config)
        }
        return uploadResult
    }

    /**
     * 从云端同步/拉取快照并按用户勾选的同步维度智能合入本地
     */
    suspend fun syncOrPullSnapshot(): Result<String?> {
        val config = configFlow.first()
        if (!config.isValid) {
            return Result.failure(IllegalStateException("WebDAV 配置未完善"))
        }

        val downloadResult = client.downloadText(
            config = config,
            relativePath = "sync_metadata.json"
        )

        if (downloadResult.isSuccess) {
            configStore.recordSync()
            val content = downloadResult.getOrNull()
            if (!content.isNullOrBlank() && syncCoordinator != null) {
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
            client.listFiles(config, "books").getOrDefault(emptyList()).toSet()

        override suspend fun listCoverFiles(): Set<String> =
            client.listFiles(config, "covers").getOrDefault(emptyList()).toSet()

        override suspend fun uploadBookFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = client.uploadBinary(config, "books/$fileName", contentLength, streamProvider)

        override suspend fun uploadCoverFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = client.uploadBinary(config, "covers/$fileName", contentLength, streamProvider)

        override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> =
            client.downloadBinary(config, "books/$fileName", targetFile)

        override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
            client.downloadBinary(config, "covers/$fileName", targetFile)
    }

    /**
     * 自动比对云端 /books/ 目录下的文件与本地活跃 fileHash 列表，
     * 删除已被新版本更替或已被删除的孤儿旧版本文件（GC 垃圾回收）
     */
    private suspend fun pruneOrphanRemoteBooks(config: WebDavConfig) {
        val booksRepo = bookRepository ?: return
        runCatching {
            val remoteFilesResult = client.listFiles(config, "books")
            val remoteFiles = remoteFilesResult.getOrNull() ?: return
            if (remoteFiles.isEmpty()) return

            val localBooks = booksRepo.getAllBooks().first()
            val activeHashes = localBooks.mapNotNull { it.fileHash }.toSet()

            for (fileName in remoteFiles) {
                val dotIndex = fileName.lastIndexOf('.')
                val nameWithoutExt = if (dotIndex != -1) fileName.substring(0, dotIndex) else fileName
                val hashSnippet = nameWithoutExt.substringAfterLast('-', "")
                if (hashSnippet.isNotEmpty() && hashSnippet.length >= 8) {
                    val isActive = activeHashes.any { it.startsWith(hashSnippet, ignoreCase = true) }
                    if (!isActive) {
                        client.deleteFile(config, "books/$fileName")
                    }
                }
            }
        }
    }

    private fun buildInitialSnapshotPayload(): String {
        val now = System.currentTimeMillis()
        return """
            {
              "version": 2,
              "appName": "Aperire",
              "clientTimestamp": $now,
              "description": "Aperire Cloud Sync Placeholder"
            }
        """.trimIndent()
    }
}
