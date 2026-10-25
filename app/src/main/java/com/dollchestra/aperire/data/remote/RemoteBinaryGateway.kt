package com.dollchestra.aperire.data.remote

import java.io.File
import java.io.InputStream

interface RemoteBinaryGateway {
    suspend fun listBookFiles(): Result<Set<String>>
    suspend fun listCoverFiles(): Result<Set<String>>
    suspend fun uploadBookFile(fileName: String, contentLength: Long, streamProvider: () -> InputStream): Result<Unit>
    suspend fun uploadCoverFile(fileName: String, contentLength: Long, streamProvider: () -> InputStream): Result<Unit>
    suspend fun downloadBookFile(fileName: String, targetFile: File): Result<Boolean>
    suspend fun downloadCoverFile(fileName: String, targetFile: File): Result<Boolean>
    suspend fun deleteBookFile(fileName: String): Result<Unit>
}
