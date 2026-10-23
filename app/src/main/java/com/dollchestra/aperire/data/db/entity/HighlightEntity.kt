package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.book.Highlight

/**
 * 文本划线高亮与笔记批注持久化实体。
 *
 * @property highlightUuid 跨设备与多端同步的唯一业务标识符
 * @property chapterIndex 章节序号（0-indexed）
 * @property startCharOffset 章节内部字符起始闭区间偏移量
 * @property endCharOffset 章节内部字符结束开区间偏移量
 * @property globalStartCharOffset 全书字数加权的绝对字符起始偏移量
 * @property globalEndCharOffset 全书字数加权的绝对字符结束偏移量
 * @property prefixText 选区前置环境文本切片，供排版版本变动时模糊锚点定位
 * @property suffixText 选区后置环境文本切片，供排版版本变动时模糊锚点定位
 * @property styleType 渲染线型（如 0 下划线、1 波浪线、2 背景高亮）
 * @property colorToken 预设调色板语义色彩令牌编号
 * @property createdAt 创建物理毫秒时间戳
 * @property updatedAt 最近一次编辑笔记的物理毫秒时间戳
 */
@Entity(
    tableName = "highlights",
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
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true)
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
) {
    /** 转换为领域模型 [Highlight] */
    fun toDomain(): Highlight = Highlight(
        id = id,
        highlightUuid = highlightUuid,
        bookId = bookId,
        chapterIndex = chapterIndex,
        startCharOffset = startCharOffset,
        endCharOffset = endCharOffset,
        globalStartCharOffset = globalStartCharOffset,
        globalEndCharOffset = globalEndCharOffset,
        prefixText = prefixText,
        suffixText = suffixText,
        selectedText = selectedText,
        note = note,
        styleType = styleType,
        colorToken = colorToken,
        colorHex = colorHex,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        /** 从领域模型转换生成高亮持久化实体 */
        fun fromDomain(highlight: Highlight): HighlightEntity = HighlightEntity(
            id = highlight.id,
            highlightUuid = highlight.highlightUuid,
            bookId = highlight.bookId,
            chapterIndex = highlight.chapterIndex,
            startCharOffset = highlight.startCharOffset,
            endCharOffset = highlight.endCharOffset,
            globalStartCharOffset = highlight.globalStartCharOffset,
            globalEndCharOffset = highlight.globalEndCharOffset,
            prefixText = highlight.prefixText,
            suffixText = highlight.suffixText,
            selectedText = highlight.selectedText,
            note = highlight.note,
            styleType = highlight.styleType,
            colorToken = highlight.colorToken,
            colorHex = highlight.colorHex,
            createdAt = highlight.createdAt,
            updatedAt = highlight.updatedAt
        )
    }
}
