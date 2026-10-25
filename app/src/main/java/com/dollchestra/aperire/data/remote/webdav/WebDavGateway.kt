package com.dollchestra.aperire.data.remote.webdav

import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import com.dollchestra.aperire.domain.system.WebDavConfig
import java.io.File
import java.io.InputStream

private const val BOOKS_DIR = "books"
private const val COVERS_DIR = "covers"

class WebDavGateway(
    private val client: WebDavClient,
    private val config: WebDavConfig
) : RemoteBinaryGateway {
    override suspend fun listBookFiles(): Result<Set<String>> =
        client.listFiles(config, BOOKS_DIR).map { it.toSet() }

    override suspend fun listCoverFiles(): Result<Set<String>> =
        client.listFiles(config, COVERS_DIR).map { it.toSet() }

    override suspend fun uploadBookFile(
        fileName: String,
        contentLength: Long,
        streamProvider: () -> InputStream
    ): Result<Unit> = client.uploadBinary(config, "$BOOKS_DIR/$fileName", contentLength, streamProvider)

    override suspend fun uploadCoverFile(
        fileName: String,
        contentLength: Long,
        streamProvider: () -> InputStream
    ): Result<Unit> = client.uploadBinary(config, "$COVERS_DIR/$fileName", contentLength, streamProvider)

    override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> =
        client.downloadBinary(config, "$BOOKS_DIR/$fileName", targetFile)

    override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
        client.downloadBinary(config, "$COVERS_DIR/$fileName", targetFile)

    override suspend fun deleteBookFile(fileName: String): Result<Unit> =
        client.deleteFile(config, "$BOOKS_DIR/$fileName")
}
