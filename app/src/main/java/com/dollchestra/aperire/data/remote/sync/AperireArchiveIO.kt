package com.dollchestra.aperire.data.remote.sync

import com.dollchestra.aperire.data.storage.BookStorageHelper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json

/**
 * `.aperire` 备份归档容器（标准 ZIP）流式读写器：
 * - `manifest.json`（DEFLATED，恢复前毫秒级摘要预检）
 * - `snapshot.json`（DEFLATED，全量业务快照）
 * - `covers/{coverHash}.webp`（STORED，免二次压缩，严格防御路径穿越）
 */
object AperireArchiveIO {
    const val ARCHIVE_EXTENSION = ".aperire"
    const val ARCHIVE_MIME_TYPE = "application/zip"
    const val MANIFEST_ENTRY = "manifest.json"
    const val SNAPSHOT_ENTRY = "snapshot.json"
    const val COVERS_PREFIX = "covers/"

    private const val MAX_JSON_ENTRY_BYTES = 32 * 1024 * 1024
    private const val MAX_COVER_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_ARCHIVE_ENTRIES = 10_000
    private const val MAX_TOTAL_EXTRACTED_BYTES = 512L * 1024 * 1024
    private val VALID_COVER_FILE_REGEX = Regex("""^[0-9a-fA-F]{8,64}\.webp$""")

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    data class ReadArchiveResult(
        val manifest: AperireBackupManifest?,
        val snapshotJson: String,
        val extractedCoverHashes: Set<String>
    )

    fun writeArchive(
        outputStream: OutputStream,
        manifest: AperireBackupManifest,
        snapshotJson: String,
        covers: Map<String, ByteArray>
    ) {
        ZipOutputStream(outputStream).use { zos ->
            writeDeflatedTextEntry(
                zos = zos,
                name = MANIFEST_ENTRY,
                text = json.encodeToString(AperireBackupManifest.serializer(), manifest)
            )
            writeDeflatedTextEntry(
                zos = zos,
                name = SNAPSHOT_ENTRY,
                text = snapshotJson
            )
            for ((coverHash, bytes) in covers) {
                val fileName = "$coverHash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"
                if (coverHash.isNotBlank() && bytes.isNotEmpty() && VALID_COVER_FILE_REGEX.matches(fileName)) {
                    writeStoredBinaryEntry(zos, "$COVERS_PREFIX$fileName", bytes)
                }
            }
            zos.finish()
        }
    }

    /**
     * 仅扫描并解析 `.aperire` 中的 `manifest.json`；若归档缺失头部则回退计算 `snapshot.json` 摘要。
     */
    fun readManifest(inputStream: InputStream): AperireBackupManifest? {
        var entryCount = 0
        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    throw IllegalArgumentException("Invalid .aperire archive: exceeds maximum entry count")
                }
                if (!entry.isDirectory && entry.name == MANIFEST_ENTRY) {
                    val text = readBoundedBytes(zis, MAX_JSON_ENTRY_BYTES).toString(Charsets.UTF_8)
                    return json.decodeFromString(AperireBackupManifest.serializer(), text)
                }
                zis.closeEntry()
            }
        }
        return null
    }

    /**
     * 完整读取 `.aperire` 归档：提取 `snapshot.json`，并在 [extractCovers] 开启时将缺失封面原子落盘到 [coversDir]。
     */
    private class ArchiveReadState(
        var manifest: AperireBackupManifest? = null,
        var snapshotJson: String? = null,
        val extractedHashes: LinkedHashSet<String> = linkedSetOf(),
        var entryCount: Int = 0,
        var totalExtractedBytes: Long = 0L,
    )

    fun readArchive(
        inputStream: InputStream,
        extractCovers: Boolean,
        coversDir: File
    ): ReadArchiveResult {
        val state = ArchiveReadState()

        ZipInputStream(inputStream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                state.entryCount++
                require(state.entryCount <= MAX_ARCHIVE_ENTRIES) {
                    "Invalid .aperire archive: exceeds maximum entry count"
                }
                if (!entry.isDirectory) {
                    processArchiveEntry(zis, entry.name, extractCovers, coversDir, state)
                }
                zis.closeEntry()
            }
        }

        val resolvedSnapshot = requireNotNull(state.snapshotJson) {
            "Invalid .aperire archive: missing $SNAPSHOT_ENTRY"
        }
        return ReadArchiveResult(
            manifest = state.manifest,
            snapshotJson = resolvedSnapshot,
            extractedCoverHashes = state.extractedHashes
        )
    }

    private fun processArchiveEntry(
        zis: ZipInputStream,
        entryName: String,
        extractCovers: Boolean,
        coversDir: File,
        state: ArchiveReadState,
    ) {
        when {
            entryName == MANIFEST_ENTRY -> {
                val text = readTrackedEntryBytes(zis, MAX_JSON_ENTRY_BYTES, state).toString(Charsets.UTF_8)
                state.manifest = runCatching {
                    json.decodeFromString(AperireBackupManifest.serializer(), text)
                }.getOrNull()
            }
            entryName == SNAPSHOT_ENTRY -> {
                state.snapshotJson = readTrackedEntryBytes(zis, MAX_JSON_ENTRY_BYTES, state).toString(Charsets.UTF_8)
            }
            extractCovers && entryName.startsWith(COVERS_PREFIX) -> {
                val remainingQuota = (MAX_TOTAL_EXTRACTED_BYTES - state.totalExtractedBytes)
                    .coerceAtMost(MAX_COVER_ENTRY_BYTES.toLong())
                    .toInt()
                require(remainingQuota > 0) {
                    "Invalid .aperire archive: exceeds total extracted size limit"
                }
                val extracted = extractCoverEntry(zis, entryName, coversDir, remainingQuota)
                if (extracted != null) {
                    state.totalExtractedBytes += extracted.second
                    state.extractedHashes.add(extracted.first)
                }
            }
        }
    }

    private fun readTrackedEntryBytes(
        zis: ZipInputStream,
        maxEntryBytes: Int,
        state: ArchiveReadState,
    ): ByteArray {
        val bytes = readBoundedBytes(zis, maxEntryBytes)
        state.totalExtractedBytes += bytes.size
        require(state.totalExtractedBytes <= MAX_TOTAL_EXTRACTED_BYTES) {
            "Invalid .aperire archive: exceeds total extracted size limit"
        }
        return bytes
    }

    private fun extractCoverEntry(
        zis: ZipInputStream,
        entryName: String,
        coversDir: File,
        maxEntryBytes: Int = MAX_COVER_ENTRY_BYTES,
    ): Pair<String, Int>? {
        val fileName = entryName.removePrefix(COVERS_PREFIX)
        if (!VALID_COVER_FILE_REGEX.matches(fileName)) return null
        val hash = fileName.substringBeforeLast('.')
        val targetFile = File(coversDir, fileName)
        if (targetFile.isFile && targetFile.length() > 0L) return hash to 0

        val bytes = readBoundedBytes(zis, maxEntryBytes)
        if (bytes.isEmpty()) return null
        coversDir.mkdirs()
        val staging = File.createTempFile("restore_cover_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
        return try {
            FileOutputStream(staging).use { it.write(bytes) }
            if (BookStorageHelper.commitStagingFile(staging, targetFile)) hash to bytes.size else null
        } finally {
            if (staging.exists()) staging.delete()
        }
    }

    private fun writeDeflatedTextEntry(zos: ZipOutputStream, name: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val entry = ZipEntry(name).apply {
            method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun writeStoredBinaryEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }.value
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Archive entry exceeds maximum allowed size ($maxBytes bytes)")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
