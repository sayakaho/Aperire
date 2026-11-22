package com.dollchestra.aperire.domain.book

import com.dollchestra.aperire.domain.reader.ResolvedWritingLayout
import com.dollchestra.aperire.domain.reader.WritingMode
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
    EPUB("epub", "EPUB"),
    MOBI("mobi", "MOBI"),
    AZW3("azw3", "AZW3");

    val isArchiveBased: Boolean
        get() = this != TXT

    val isMobiFamily: Boolean
        get() = this == MOBI || this == AZW3

    companion object {
        val DEFAULT_EXTENSIONS: Set<String> = entries.map { it.extension }.toSet()

        fun fromExtension(ext: String): BookFormat? {
            return entries.firstOrNull { it.extension.equals(ext, ignoreCase = true) }
        }

        fun isArchiveFormat(ext: String): Boolean {
            return fromExtension(ext)?.isArchiveBased == true
        }

        fun isMobiFormat(ext: String): Boolean {
            return fromExtension(ext)?.isMobiFamily == true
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
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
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

    fun resolveWritingLayout(preference: WritingMode): ResolvedWritingLayout =
        ResolvedWritingLayout.resolve(
            preference = preference,
            bookPrimaryWritingMode = primaryWritingMode,
            bookPageProgressionDirection = pageProgressionDirection
        )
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
    return BookFormat.isArchiveFormat(format)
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

/**
 * RFC 3986 风格的 UTF-8 百分号解码：保留 '+' 原字符，遇到非法或截断的 '%' 序列时原样透传。
 */
fun decodePercentUtf8(input: String): String {
    if (!input.contains('%')) return input
    val length = input.length
    val result = StringBuilder(length)
    var byteBuffer: ByteArray? = null
    var i = 0
    while (i < length) {
        val ch = input[i]
        if (ch == '%' && i + 2 < length) {
            val hi = hexDigitValue(input[i + 1])
            val lo = hexDigitValue(input[i + 2])
            if (hi >= 0 && lo >= 0) {
                var byteCount = 0
                val buffer = byteBuffer ?: ByteArray(((length - i) / 3).coerceAtLeast(1)).also { byteBuffer = it }
                while (i + 2 < length && input[i] == '%') {
                    val h = hexDigitValue(input[i + 1])
                    val l = hexDigitValue(input[i + 2])
                    if (h < 0 || l < 0) break
                    buffer[byteCount++] = ((h shl 4) or l).toByte()
                    i += 3
                }
                result.append(String(buffer, 0, byteCount, Charsets.UTF_8))
                continue
            }
        }
        result.append(ch)
        i++
    }
    return result.toString()
}

private fun hexDigitValue(ch: Char): Int = when (ch) {
    in '0'..'9' -> ch - '0'
    in 'a'..'f' -> ch - 'a' + 10
    in 'A'..'F' -> ch - 'A' + 10
    else -> -1
}

internal fun extractParentDirectoryName(rawPath: String): String? {
    val trimmed = rawPath.trim()
    if (trimmed.isEmpty()) return null

    val decodedPath = when {
        trimmed.startsWith("content://", ignoreCase = true) -> {
            val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
            val afterScheme = withoutQuery.substringAfter("://")
            val rawDocumentPart = when {
                afterScheme.contains("/document/") -> afterScheme.substringAfter("/document/")
                afterScheme.contains("/tree/") -> afterScheme.substringAfter("/tree/")
                else -> {
                    if (afterScheme.startsWith("media/", ignoreCase = true)) return null
                    afterScheme.substringAfter('/', "")
                }
            }
            decodePercentUtf8(rawDocumentPart)
        }
        trimmed.startsWith("file://", ignoreCase = true) -> {
            decodePercentUtf8(trimmed.substringAfter("://"))
        }
        else -> {
            val withoutScheme = if (trimmed.contains("://")) {
                trimmed.substringAfter("://").substringAfter('/', "")
            } else {
                trimmed
            }
            decodePercentUtf8(withoutScheme)
        }
    }

    if (decodedPath.startsWith("media/", ignoreCase = true)) return null

    // 仅剥离位于首个 '/' 之前的 SAF 存储卷前缀（如 primary:、raw:、1234-5678:），保留目录名自身包含的 ':'。
    val firstSlash = decodedPath.indexOf('/')
    val colonIndex = decodedPath.indexOf(':')
    val cleaned = if (colonIndex >= 0 && (firstSlash == -1 || colonIndex < firstSlash)) {
        decodedPath.substring(colonIndex + 1)
    } else {
        decodedPath
    }

    val segments = cleaned.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    return if (segments.size >= 2) {
        segments[segments.size - 2].takeIf { it.isNotBlank() }
    } else {
        null
    }
}
