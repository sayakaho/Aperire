package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.book.Bookmark

/**
 * 书签记录持久化实体。
 *
 * @property bookmarkUuid 跨设备与多端同步的唯一业务标识符
 * @property chapterIndex 章节序号（0-indexed）
 * @property charOffset 当前章节内部的字符偏移量
 * @property globalCharOffset 全书字数加权的绝对字符物理偏移量，供长跨度快速跳转
 * @property resourcePath EPUB 内部原始 XHTML 资源相对路径，TXT 格式时为 null
 * @property createdAt 书签创建的物理毫秒时间戳
 */
@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "chapterIndex"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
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
) {
    /** 转换为领域模型 [Bookmark] */
    fun toDomain(): Bookmark = Bookmark(
        id = id,
        bookmarkUuid = bookmarkUuid,
        bookId = bookId,
        chapterIndex = chapterIndex,
        charOffset = charOffset,
        globalCharOffset = globalCharOffset,
        resourcePath = resourcePath,
        title = title,
        snippet = snippet,
        createdAt = createdAt
    )

    companion object {
        /** 从领域模型转换生成持久化实体 */
        fun fromDomain(bookmark: Bookmark): BookmarkEntity = BookmarkEntity(
            id = bookmark.id,
            bookmarkUuid = bookmark.bookmarkUuid,
            bookId = bookmark.bookId,
            chapterIndex = bookmark.chapterIndex,
            charOffset = bookmark.charOffset,
            globalCharOffset = bookmark.globalCharOffset,
            resourcePath = bookmark.resourcePath,
            title = bookmark.title,
            snippet = bookmark.snippet,
            createdAt = bookmark.createdAt
        )
    }
}
