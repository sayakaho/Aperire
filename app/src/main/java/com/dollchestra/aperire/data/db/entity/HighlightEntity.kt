package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.book.Highlight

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
        Index(value = ["bookId", "chapterIndex", "startCharOffset", "endCharOffset"], unique = true)
    ]
)
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val selectedText: String,
    val note: String? = null,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toDomain(): Highlight = Highlight(
        id = id,
        bookId = bookId,
        chapterIndex = chapterIndex,
        startCharOffset = startCharOffset,
        endCharOffset = endCharOffset,
        selectedText = selectedText,
        note = note,
        colorHex = colorHex,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(highlight: Highlight): HighlightEntity = HighlightEntity(
            id = highlight.id,
            bookId = highlight.bookId,
            chapterIndex = highlight.chapterIndex,
            startCharOffset = highlight.startCharOffset,
            endCharOffset = highlight.endCharOffset,
            selectedText = highlight.selectedText,
            note = highlight.note,
            colorHex = highlight.colorHex,
            createdAt = highlight.createdAt
        )
    }
}
