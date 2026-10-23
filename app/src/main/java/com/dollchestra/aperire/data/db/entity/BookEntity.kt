package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.book.Book

/**
 * 本地图书主表持久化实体（精简结构）。
 *
 * 职责与业务边界：
 * - 仅持久化高频检索与书架展示所需的轻量元数据，隔离大文本字段；
 * - 简介长文本与目录 JSON 独立分离至 [BookManifestEntity]，保障主表查询性能。
 *
 * @property bookUuid 全局跨设备与多端同步的唯一业务标识符
 * @property fileUri 本地私有沙盒存储路径（而非外部 SAF URI）
 * @property sourceUri 外部原始 SAF 授权 URI，可空表示直接下载或沙盒独立副本
 * @property fileHash 原始文件 SHA-256 内容哈希，用于精准查重
 * @property coverPath 封面提取位图相对于沙盒存储目录的相对路径
 * @property createdAt 图书导入物理毫秒时间戳
 * @property lastReadAt 最近一次阅读结束的物理毫秒时间戳，0 表示从未开始阅读
 * @property fileLastModified 外部物理文件最后修改毫秒时间戳
 */
@Entity(
    tableName = "books",
    indices = [
        Index(value = ["originalFileName", "fileSize"]),
        Index(value = ["sourceUri"]),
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
    /**
     * 将主表实体与可选的伴生清单拼装还原为完整的领域模型 [Book]。
     *
     * @param manifest 伴生清单实体，包含简介文本与大纲目录 JSON
     * @return 完整的领域模型 [Book]
     */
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
        /** 从领域模型转换生成主表实体 */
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

        /** 从领域模型中分离出包含简介与 JSON 目录树的伴生实体 */
        fun extractManifest(book: Book): BookManifestEntity = BookManifestEntity(
            bookId = book.id,
            description = book.description,
            tocJson = book.tocJson,
            illustrationsJson = book.illustrationsJson
        )
    }
}
