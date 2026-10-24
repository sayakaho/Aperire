package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.book.Book

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["originalFileName", "fileSize"]),
        Index(value = ["sourceUri"], unique = true),
        Index(value = ["fileHash"]),
        Index(value = ["lastReadAt"]),
        Index(value = ["bookUuid"], unique = true)
    ]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookUuid: String = "",
    val title: String,
    val originalFileName: String = "",
    val sourceUri: String? = null,
    val fileHash: String? = null,
    val fileUri: String,
    val fileSize: Long,
    val format: String,
    val charset: String,
    val totalChapters: Int,
    val author: String? = null,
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
    val fileLastModified: Long = 0L
) {
    fun toDomain(manifest: BookManifestEntity? = null): Book = Book(
        id = id,
        bookUuid = bookUuid,
        title = title,
        originalFileName = originalFileName,
        sourceUri = sourceUri,
        fileHash = fileHash,
        fileUri = fileUri,
        fileSize = fileSize,
        format = format,
        charset = charset,
        totalChapters = totalChapters,
        author = author,
        description = manifest?.description,
        series = series,
        seriesPosition = seriesPosition,
        coverPath = coverPath,
        wordCount = wordCount,
        originalTitle = originalTitle,
        subtitle = subtitle,
        illustrator = illustrator,
        translator = translator,
        publisher = publisher,
        publishDate = publishDate,
        extent = extent,
        publicationType = publicationType,
        sourceUrl = sourceUrl,
        isbn = isbn,
        language = language,
        subjects = subjects,
        rights = rights,
        createdAt = createdAt,
        lastReadAt = lastReadAt,
        fileLastModified = fileLastModified,
        tocJson = manifest?.tocJson,
        illustrationsJson = manifest?.illustrationsJson
    )

    companion object {
        fun fromDomain(book: Book): BookEntity = BookEntity(
            id = book.id,
            bookUuid = book.bookUuid,
            title = book.title,
            originalFileName = book.originalFileName,
            sourceUri = book.sourceUri,
            fileHash = book.fileHash,
            fileUri = book.fileUri,
            fileSize = book.fileSize,
            format = book.format,
            charset = book.charset,
            totalChapters = book.totalChapters,
            author = book.author,
            series = book.series,
            seriesPosition = book.seriesPosition,
            coverPath = book.coverPath,
            wordCount = book.wordCount,
            originalTitle = book.originalTitle,
            subtitle = book.subtitle,
            illustrator = book.illustrator,
            translator = book.translator,
            publisher = book.publisher,
            publishDate = book.publishDate,
            extent = book.extent,
            publicationType = book.publicationType,
            sourceUrl = book.sourceUrl,
            isbn = book.isbn,
            language = book.language,
            subjects = book.subjects,
            rights = book.rights,
            createdAt = book.createdAt,
            lastReadAt = book.lastReadAt,
            fileLastModified = book.fileLastModified
        )

        fun extractManifest(book: Book): BookManifestEntity = BookManifestEntity(
            bookId = book.id,
            description = book.description,
            tocJson = book.tocJson,
            illustrationsJson = book.illustrationsJson
        )
    }
}
