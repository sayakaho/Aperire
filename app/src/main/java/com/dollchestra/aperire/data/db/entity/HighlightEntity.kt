package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.Highlight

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
