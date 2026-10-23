package com.dollchestra.aperire.domain.book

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

