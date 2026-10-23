package com.dollchestra.aperire.domain.model.book

import kotlinx.serialization.Serializable

/**
 * 预设支持的书籍格式。
 */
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
