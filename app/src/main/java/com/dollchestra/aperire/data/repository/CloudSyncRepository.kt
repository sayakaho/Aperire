package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.datastore.GoogleAccountStore
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.sync.RemoteBinaryGateway
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator
import java.io.File
import java.io.InputStream

/**
 * 云同步的服务源门面。
 *
 * 统一封装 WebDAV 与 Google Drive 两种通道的快照上传/拉取编排，
 * 使 UI 层只依赖本门面，不直接接触底层网络客户端。
 */
class CloudSyncRepository(
    private val googleAccountStore: GoogleAccountStore,
    private val syncCoordinator: SyncCoordinator,
    private val webDavRepository: WebDavRepository,
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient()
) {

    /**
     * 上传快照与关联二进制资源到指定 Google 账号。
     *
     * @param accessToken 已授权的 Google OAuth access token
     */
    suspend fun uploadSnapshotToGoogle(accessToken: String): Result<Unit> {
        syncCoordinator.uploadLocalBookAssetsIfNeeded(createGoogleGateway(accessToken))
        val payload = syncCoordinator.buildSnapshotPayload()
        return googleDriveClient.uploadText(accessToken, "sync_metadata.json", payload)
            .onSuccess { googleAccountStore.recordUpload() }
    }

    /**
     * 从 Google Drive 拉取快照并合入本地。
     *
     * @return 快照内容；远端尚无快照时返回 `null`
     */
    suspend fun pullSnapshotFromGoogle(accessToken: String): Result<String?> {
        val result = googleDriveClient.downloadText(accessToken, "sync_metadata.json")
        val content = result.getOrNull()
        if (result.isSuccess && !content.isNullOrBlank()) {
            syncCoordinator.mergeRemoteSnapshotToLocal(
                content = content,
                gateway = createGoogleGateway(accessToken)
            )
            googleAccountStore.recordSync()
        }
        return result
    }

    suspend fun uploadSnapshotToWebDav(): Result<Unit> = webDavRepository.uploadSnapshot()

    suspend fun pullSnapshotFromWebDav(): Result<String?> = webDavRepository.syncOrPullSnapshot()

    private fun createGoogleGateway(accessToken: String): RemoteBinaryGateway = object : RemoteBinaryGateway {
        private var cachedAllNames: Set<String>? = null

        private suspend fun ensureNames(): Set<String> {
            return cachedAllNames ?: googleDriveClient.listFileNames(accessToken).getOrDefault(emptySet()).also {
                cachedAllNames = it
            }
        }

        override suspend fun listBookFiles(): Set<String> =
            ensureNames().filter { it.startsWith("book_") }.map { it.removePrefix("book_") }.toSet()

        override suspend fun listCoverFiles(): Set<String> =
            ensureNames().filter { it.startsWith("cover_") }.map { it.removePrefix("cover_") }.toSet()

        override suspend fun uploadBookFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = googleDriveClient.uploadBinary(accessToken, "book_$fileName", contentLength, streamProvider)

        override suspend fun uploadCoverFile(
            fileName: String,
            contentLength: Long,
            streamProvider: () -> InputStream
        ): Result<Unit> = googleDriveClient.uploadBinary(accessToken, "cover_$fileName", contentLength, streamProvider)

        override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> =
            googleDriveClient.downloadBinary(accessToken, "book_$fileName", targetFile)

        override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
            googleDriveClient.downloadBinary(accessToken, "cover_$fileName", targetFile)
    }
}
