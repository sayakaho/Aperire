package com.dollchestra.aperire.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.dollchestra.aperire.domain.model.book.ReadingProgress

/**
 * 图书阅读双游标进度持久化实体。
 *
 * 架构不变式：
 * - 恢复游标 (resume*) 记录读者退出时的瞬态视口位置，用于重新进入阅读器时的精准续读；
 * - 已读基线 (read*) 严格单调递增，代表读者全书实际阅读推进的最高水位，书架百分比与已读状态以此为准。
 *
 * @property resumeChapterIndex 恢复游标所在的章节序号（0-indexed）
 * @property resumeCharOffset 恢复游标在当前章节内的字符偏移量
 * @property resumeChapterProgress 恢复游标在当前章节内的归一化进度 [0.0, 1.0]
 * @property resumeProgressPercent 恢复游标在全书维度的进度百分比 [0.0, 1.0]
 * @property readChapterIndex 真实已读推进水位线的章节序号（0-indexed）
 * @property readCharOffset 真实已读推进水位线在当前章节内的字符偏移量
 * @property readChapterProgress 真实已读推进水位线在当前章节内的归一化进度 [0.0, 1.0]
 * @property readProgressPercent 真实已读推进水位线在全书维度的进度百分比 [0.0, 1.0]
 * @property updatedAt 进度记录更新的物理毫秒时间戳
 */
@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReadingProgressEntity(
    @PrimaryKey
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
) {
    /** 转换为领域模型 [ReadingProgress] */
    fun toDomain(): ReadingProgress = ReadingProgress(
        bookId = bookId,
        resumeChapterIndex = resumeChapterIndex,
        resumeCharOffset = resumeCharOffset,
        resumeChapterProgress = resumeChapterProgress,
        resumeProgressPercent = resumeProgressPercent,
        readChapterIndex = readChapterIndex,
        readCharOffset = readCharOffset,
        readChapterProgress = readChapterProgress,
        readProgressPercent = readProgressPercent,
        updatedAt = updatedAt
    )

    companion object {
        /** 从领域模型转换生成阅读进度持久化实体 */
        fun fromDomain(progress: ReadingProgress): ReadingProgressEntity = ReadingProgressEntity(
            bookId = progress.bookId,
            resumeChapterIndex = progress.resumeChapterIndex,
            resumeCharOffset = progress.resumeCharOffset,
            resumeChapterProgress = progress.resumeChapterProgress,
            resumeProgressPercent = progress.resumeProgressPercent,
            readChapterIndex = progress.readChapterIndex,
            readCharOffset = progress.readCharOffset,
            readChapterProgress = progress.readChapterProgress,
            readProgressPercent = progress.readProgressPercent,
            updatedAt = progress.updatedAt
        )
    }
}
