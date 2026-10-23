package com.dollchestra.aperire.data.db.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.model.library.ReadingSession

/**
 * 单次阅读历史会话物理记录实体。
 *
 * @property startedAt 会话开始物理毫秒时间戳
 * @property endedAt 会话结束物理毫秒时间戳
 * @property activeDurationMs 有效活跃阅读时长（毫秒，已剔除无操作闲置挂机）
 * @property readCharCount 本次会话实际推进阅读的文本字符数
 * @property startChapterIndex 会话开始时所在的章节序号（0-indexed）
 * @property endChapterIndex 会话结束时所在的章节序号（0-indexed）
 */
@Entity(
    tableName = "reading_history",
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
        Index(value = ["endedAt"]),
        Index(value = ["bookId", "startedAt"])
    ]
)
data class ReadingHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val activeDurationMs: Long = 0L,
    val readCharCount: Long = 0L,
    val startChapterIndex: Int,
    val endChapterIndex: Int
) {
    /** 转换为领域模型 [ReadingSession] */
    fun toDomain(): ReadingSession = ReadingSession(
        id = id,
        bookId = bookId,
        startedAt = startedAt,
        endedAt = endedAt,
        activeDurationMs = activeDurationMs,
        readCharCount = readCharCount,
        startChapterIndex = startChapterIndex,
        endChapterIndex = endChapterIndex
    )

    companion object {
        /** 从领域模型转换生成阅读会话持久化实体 */
        fun fromDomain(session: ReadingSession): ReadingHistoryEntity = ReadingHistoryEntity(
            id = session.id,
            bookId = session.bookId,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            activeDurationMs = session.activeDurationMs,
            readCharCount = session.readCharCount,
            startChapterIndex = session.startChapterIndex,
            endChapterIndex = session.endChapterIndex
        )
    }
}

/**
 * 阅读历史聚合查询数据行：内嵌图书主表实体与最近一次阅读会话结束时刻。
 *
 * @property lastSessionEndAt 最近一次会话结束的物理毫秒时间戳
 */
data class ReadingHistoryRow(
    @Embedded val book: BookEntity,
    val lastSessionEndAt: Long
) {
    /** 转换为领域模型 [ReadingHistoryEntry] */
    fun toDomain(): ReadingHistoryEntry = ReadingHistoryEntry(
        book = book.toDomain(),
        lastReadAt = lastSessionEndAt
    )
}
