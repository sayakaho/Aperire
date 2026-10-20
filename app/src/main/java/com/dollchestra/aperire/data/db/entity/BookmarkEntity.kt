package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.Bookmark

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
