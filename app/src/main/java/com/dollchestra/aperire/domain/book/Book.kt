package com.dollchestra.aperire.domain.book

import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val tocJsonParser = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

@Serializable
enum class BookFormat(
    val extension: String,
    val displayName: String
) {
    TXT("txt", "TXT"),
    EPUB("epub", "EPUB");

    companion object {
        val DEFAULT_EXTENSIONS: Set<String> = entries.map { it.extension }.toSet()

        fun fromExtension(ext: String): BookFormat? {
            return entries.firstOrNull { it.extension.equals(ext, ignoreCase = true) }
        }
    }
}

@Serializable
data class BookIllustration(
    val path: String,
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val alt: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val blockIndex: Int = 0
)

/**
 * 封面探测状态：与 [Book.coverPath] 协同维护严格不变量——仅 [READY] 持有非空相对路径，[UNPROBED] 与 [MISSING] 下 `coverPath` 恒为 `null`。
 */
enum class CoverProbeState {
    UNPROBED,
    READY,
    MISSING
}

/**
 * 图书领域核心聚合根实体 (Domain Entity)。
 */
data class Book(
    val id: Long = 0,
    val bookUuid: String = "",
    val title: String,
    val originalFileName: String = "",
    val sourceUri: String? = null,
    val fileHash: String? = null,
    val fileUri: String,
    val fileSize: Long,
    val format: String = BookFormat.TXT.extension,
    val charset: String,
    val totalChapters: Int,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
    val wordCount: Long = 0L,
    val originalTitle: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L,
    val fileLastModified: Long = 0L,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
) {
    val tocTree: List<TocNode> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (!tocJson.isNullOrEmpty()) {
            try {
                tocJsonParser.decodeFromString<List<TocNode>>(tocJson)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    val illustrations: List<BookIllustration> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (!illustrationsJson.isNullOrEmpty()) {
            try {
                tocJsonParser.decodeFromString<List<BookIllustration>>(illustrationsJson)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }
}

/**
 * 书籍阅读进度双轨模型。
 *
 * - `resume*`：最后一次交互停留位置，用于下次打开时精确无缝续读；
 * - `read*`：实质连续阅读到达的最远进度，单调不减，用于书架与详情页完成度统计。
 */
data class ReadingProgress(
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 校验在给定的目标章节下，是否应当以封面形式启动阅读（启用封面共享元素转场）。
 */
fun Book.isOpeningAsCover(chapterIndex: Int): Boolean {
    if (chapterIndex != 0) return false
    if (coverProbeState == CoverProbeState.MISSING) return false
    if (coverPath != null) return true
    return format.equals(BookFormat.EPUB.extension, ignoreCase = true)
}

/**
 * 将字节数物理换算为人类可读的大小文本（基于标准的二进制 1024 进位制）。
 * 覆盖 B、KB、MB、GB。
 */
fun Long.formatFileSize(decimals: Int = 1): String {
    if (this <= 0L) return "0 B"
    val format = "%.${decimals}f"
    return when {
        this < 1024L -> "$this B"
        this < 1024L * 1024L -> String.format(Locale.getDefault(), "$format KB", this / 1024.0)
        this < 1024L * 1024L * 1024L -> String.format(Locale.getDefault(), "$format MB", this / (1024.0 * 1024.0))
        else -> String.format(Locale.getDefault(), "$format GB", this / (1024.0 * 1024.0 * 1024.0))
    }
}

/**
 * 从原始来源 URI 或文件路径中提取书籍所属的上一级目录名称。
 * 支持 SAF Tree/Document URI 与标准文件系统路径；若无有效父目录则返回 null。
 */
fun Book.extractOriginalDirectoryName(): String? {
    val raw = sourceUri?.takeIf { it.isNotBlank() } ?: fileUri.takeIf { it.isNotBlank() } ?: return null
    return extractParentDirectoryName(raw)
}

internal fun extractParentDirectoryName(rawPath: String): String? {
    val decoded = rawPath
        .replace("%2F", "/", ignoreCase = true)
        .replace("%20", " ")
        .replace("%3A", ":", ignoreCase = true)

    val pathPart = when {
        decoded.contains("/document/") -> decoded.substringAfter("/document/")
        decoded.contains("/tree/") -> decoded.substringAfter("/tree/")
        decoded.startsWith("file://", ignoreCase = true) -> decoded.substringAfter("file://")
        else -> decoded.substringAfter("://", decoded)
    }

    if (pathPart.startsWith("media/", ignoreCase = true)) return null

    val cleaned = if (pathPart.contains(':')) pathPart.substringAfter(':') else pathPart
    val segments = cleaned.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    return if (segments.size >= 2) {
        segments[segments.size - 2].takeIf { it.isNotBlank() }
    } else {
        null
    }
}
