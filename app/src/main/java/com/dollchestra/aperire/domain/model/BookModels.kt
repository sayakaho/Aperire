package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val tocJsonParser = Json {
    ignoreUnknownKeys = true
    isLenient = true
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

data class BookManifest(
    val bookId: Long,
    val description: String? = null,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
)

data class Chapter(
    val id: Long = 0,
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long = 0L,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    val resourcePaths: List<String>
        get() = resourcePath?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    val primaryResourcePath: String?
        get() = resourcePaths.firstOrNull()

    val isCover: Boolean
        get() = index == 0 && (
            COVER_TITLE_MARKERS.any { title.contains(it, ignoreCase = true) } ||
            resourcePaths.any { path -> COVER_TITLE_MARKERS.any { path.contains(it, ignoreCase = true) } }
        )

    private companion object {
        /** 各语种书籍中常见的封面章节标题与资源名标记 */
        val COVER_TITLE_MARKERS = listOf("封面", "cover", "表紙", "表纸")
    }
}


/**
 * 书籍阅读进度。
 *
 * [resume*] 表示最后停留位置，用于下次打开书籍时精确续读；
 * [read*] 表示实质阅读到达的最远位置，仅在连续阅读达标后推进，单调不减，用于书架与详情页的完成度展示。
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

data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

data class Bookmark(
    val id: Long = 0,
    val bookmarkUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val globalCharOffset: Long = 0L,
    val resourcePath: String? = null,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

fun Bookmark.matchesOffset(targetChapterIndex: Int, targetCharOffset: Int, threshold: Int = 100): Boolean {
    return chapterIndex == targetChapterIndex && kotlin.math.abs(charOffset - targetCharOffset) < threshold
}

data class Highlight(
    val id: Long = 0,
    val highlightUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val globalStartCharOffset: Long = 0L,
    val globalEndCharOffset: Long = 0L,
    val prefixText: String = "",
    val suffixText: String = "",
    val selectedText: String,
    val note: String? = null,
    val styleType: Int = 0,
    val colorToken: Int = 1,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ImportCandidateBook(
    val uriString: String,
    val name: String,
    val size: Long,
    val isAlreadyInBookshelf: Boolean = false
)

data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>
)

data class ImportConfirmState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val standaloneBooks: List<ImportCandidateBook> = emptyList(),
    val groups: List<ImportCandidateGroup> = emptyList(),
    val initialSelectedCategoryIds: Set<Long> = emptySet(),
    val isSingleFileSource: Boolean = false
)

/**
 * 现有书库的多维防重特征索引
 */
data class ExistingBookFingerprints(
    val sourceUris: Set<String> = emptySet(),
    val fileNamesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val titlesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val hashes: Set<String> = emptySet()
) {
    fun matches(uriString: String?, name: String, size: Long): Boolean {
        if (uriString != null && uriString in sourceUris) return true
        if (name to size in fileNamesAndSizes) return true
        val cleanName = name.substringBeforeLast('.').lowercase().trim()
        if (cleanName to size in titlesAndSizes) return true
        return false
    }
}

