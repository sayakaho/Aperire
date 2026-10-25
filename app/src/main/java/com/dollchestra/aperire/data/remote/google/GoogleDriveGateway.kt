package com.dollchestra.aperire.data.remote.google

import com.dollchestra.aperire.data.remote.RemoteBinaryGateway
import java.io.File
import java.io.InputStream

private const val BOOK_PREFIX = "book_"
private const val COVER_PREFIX = "cover_"

class GoogleDriveGateway(
    private val client: GoogleDriveClient,
    private val accessToken: String
) : RemoteBinaryGateway {
    private var cachedFileNames: Set<String>? = null

    private suspend fun fileNames(): Result<Set<String>> {
        cachedFileNames?.let { return Result.success(it) }
        return client.listFileNames(accessToken).onSuccess { cachedFileNames = it }
    }

    override suspend fun listBookFiles(): Result<Set<String>> = fileNames().map { names ->
        names.filter { it.startsWith(BOOK_PREFIX) }.mapTo(mutableSetOf()) { it.removePrefix(BOOK_PREFIX) }
    }

    override suspend fun listCoverFiles(): Result<Set<String>> = fileNames().map { names ->
        names.filter { it.startsWith(COVER_PREFIX) }.mapTo(mutableSetOf()) { it.removePrefix(COVER_PREFIX) }
    }

    override suspend fun uploadBookFile(
        fileName: String,
        contentLength: Long,
        streamProvider: () -> InputStream
    ): Result<Unit> = client.uploadBinary(accessToken, "$BOOK_PREFIX$fileName", contentLength, streamProvider)

    override suspend fun uploadCoverFile(
        fileName: String,
        contentLength: Long,
        streamProvider: () -> InputStream
    ): Result<Unit> = client.uploadBinary(accessToken, "$COVER_PREFIX$fileName", contentLength, streamProvider)

    override suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean> =
        client.downloadBinary(accessToken, "$BOOK_PREFIX$fileName", targetFile)

    override suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean> =
        client.downloadBinary(accessToken, "$COVER_PREFIX$fileName", targetFile)

    override suspend fun deleteBookFile(fileName: String): Result<Unit> =
        client.deleteFile(accessToken, "$BOOK_PREFIX$fileName")
}
