package com.dollchestra.aperire.data.repository

import com.dollchestra.aperire.data.datastore.WebDavConfigStore
import com.dollchestra.aperire.data.remote.sync.SyncBookRecord
import com.dollchestra.aperire.data.remote.sync.SyncMetadata
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.domain.model.ReadingProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

class WebDavRepository(
    private val configStore: WebDavConfigStore,
    private val bookRepository: BookRepository? = null,
    private val client: WebDavClient = WebDavClient()
) {
    val configFlow: Flow<WebDavConfig> = configStore.configFlow
    val lastVerifiedTimeFlow: Flow<Long> = configStore.lastVerifiedTimeFlow
    val lastUploadTimeFlow: Flow<Long> = configStore.lastUploadTimeFlow
    val lastSyncTimeFlow: Flow<Long> = configStore.lastSyncTimeFlow

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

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
     * 上传快照到云端（单向覆盖远端快照，以 fileHash 为核心键）
     */
    suspend fun uploadSnapshot(customContent: String? = null): Result<Unit> {
        val config = configFlow.first()
        if (!config.isValid) {
            return Result.failure(IllegalStateException("WebDAV 配置未完善"))
        }

        val payload = if (customContent != null) {
            customContent
        } else if (bookRepository != null) {
            val books = bookRepository.getAllBooks().first()
            val progressMap = bookRepository.getAllProgress().first()

            val records = books.mapNotNull { book ->
                val hash = book.fileHash ?: return@mapNotNull null
                val progress = progressMap[book.id]
                SyncBookRecord(
                    fileHash = hash,
                    title = book.title,
                    author = book.author,
                    format = book.format,
                    remoteFileName = "${book.title.replace('/', '_')}-${hash.take(8)}.${book.format}",
                    chapterIndex = progress?.resumeChapterIndex ?: 0,
                    chapterProgress = progress?.resumeChapterProgress ?: 0f,
                    progressPercent = progress?.resumeProgressPercent ?: 0f,
                    lastReadTime = book.lastReadAt
                )
            }

            val metadata = SyncMetadata(
                version = 1,
                deviceId = android.os.Build.MODEL ?: "Android",
                deviceName = android.os.Build.PRODUCT ?: "Android Device",
                updatedAt = System.currentTimeMillis(),
                books = records
            )
            json.encodeToString(SyncMetadata.serializer(), metadata)
        } else {
            buildInitialSnapshotPayload()
        }

        val uploadResult = client.uploadText(
            config = config,
            relativePath = "sync_metadata.json",
            content = payload
        )

        if (uploadResult.isSuccess) {
            configStore.recordUpload()
            // 异步自动执行孤儿旧文件垃圾回收（Pruning / GC）
            pruneOrphanRemoteBooks(config)
        }
        return uploadResult
    }

    /**
     * 从云端同步/拉取快照并智能合入本地阅读进度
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
            if (!content.isNullOrBlank() && bookRepository != null) {
                mergeRemoteSnapshotToLocal(content)
            }
        }
        return downloadResult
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
                        // 该云端文件未在任何本地活跃书籍的 Hash 中，执行清理
                        client.deleteFile(config, "books/$fileName")
                    }
                }
            }
        }
    }

    /**
     * 将远端快照中的最新阅读进度合并到本地书籍中（以 fileHash 锚定）
     */
    private suspend fun mergeRemoteSnapshotToLocal(content: String) {
        val booksRepo = bookRepository ?: return
        runCatching {
            val metadata = json.decodeFromString(SyncMetadata.serializer(), content)
            val localBooks = booksRepo.getAllBooks().first()
            val progressMap = booksRepo.getAllProgress().first()

            for (record in metadata.books) {
                val localBook = localBooks.firstOrNull { it.fileHash == record.fileHash } ?: continue
                val localProgress = progressMap[localBook.id]
                val localLastRead = localBook.lastReadAt

                // 若远端记录的时间更新，则同步远端阅读进度
                if (record.lastReadTime > localLastRead) {
                    booksRepo.saveProgress(
                        ReadingProgress(
                            bookId = localBook.id,
                            resumeChapterIndex = record.chapterIndex,
                            resumeCharOffset = 0,
                            resumeProgressPercent = record.progressPercent,
                            resumeChapterProgress = record.chapterProgress,
                            readChapterIndex = maxOf(localProgress?.readChapterIndex ?: 0, record.chapterIndex),
                            readCharOffset = localProgress?.readCharOffset ?: 0,
                            readChapterProgress = localProgress?.readChapterProgress ?: 0f,
                            readProgressPercent = maxOf(localProgress?.readProgressPercent ?: 0f, record.progressPercent),
                            updatedAt = record.lastReadTime
                        ),
                        readAt = record.lastReadTime
                    )
                }
            }
        }
    }

    private fun buildInitialSnapshotPayload(): String {
        val now = System.currentTimeMillis()
        return """
            {
              "version": 1,
              "appName": "Aperire",
              "clientTimestamp": $now,
              "description": "Aperire Cloud Sync Placeholder"
            }
        """.trimIndent()
    }
}
