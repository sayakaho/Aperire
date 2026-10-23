package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.book.Chapter

/**
 * 图书章节索引持久化实体。
 *
 * @property index 章节物理排列序号（0-indexed）
 * @property startByteOffset TXT 格式下的二进制物理字节起始偏移量
 * @property byteLength 章节占用的物理字节大小
 * @property resourcePath EPUB 压缩包内部 XHTML 文件的相对路径
 * @property charCount 章节内部有效文本字符数，用于全书进度加权计算
 * @property anchorId 多锚点细分切片时的 HTML 锚点 ID，可空
 */
@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["bookId", "index"], unique = true)]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    /** 转换为领域模型 [Chapter] */
    fun toDomain(): Chapter = Chapter(
        id = id,
        bookId = bookId,
        index = index,
        title = title,
        startByteOffset = startByteOffset,
        byteLength = byteLength,
        resourcePath = resourcePath,
        charCount = charCount,
        anchorId = anchorId
    )

    companion object {
        /** 从领域模型转换生成章节实体 */
        fun fromDomain(chapter: Chapter): ChapterEntity = ChapterEntity(
            id = chapter.id,
            bookId = chapter.bookId,
            index = chapter.index,
            title = chapter.title,
            startByteOffset = chapter.startByteOffset,
            byteLength = chapter.byteLength,
            resourcePath = chapter.resourcePath,
            charCount = chapter.charCount,
            anchorId = chapter.anchorId
        )
    }
}
