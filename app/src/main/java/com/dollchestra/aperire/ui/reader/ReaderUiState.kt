package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.BookIllustration
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReaderBlock
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.model.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.model.reader.ReaderStatusBarMetrics

/**
 * 阅读器屏幕 UI 状态容器 (不可变视图状态)
 */
data class ReaderUiState(
    val book: Book? = null,
    val chapters: List<Chapter> = emptyList(),
    val tocTree: List<TocNode> = emptyList(),
    val illustrations: List<BookIllustration> = emptyList(),
    val chapterByteOffsets: LongArray = LongArray(0),
    val totalBytes: Long = 1L,
    val currentChapterIndex: Int = 0,
    val currentBlocks: List<ReaderBlock> = emptyList(),
    val initialCharOffset: Int = 0,
    val initialChapterProgress: Float = 0f,
    val targetImagePath: String? = null,
    val seekRequestId: Long = 0L,
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val currentProgressPercent: Float = 0f,
    val currentChapterProgress: Float = 0f,
    val currentCharOffset: Int = 0,
    val isLoading: Boolean = true,
    val isSkeuomorphicCover: Boolean = true,
    val chapterBreakpoints: FloatArray = FloatArray(0),
    val visibleDividers: List<Float> = emptyList()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ReaderUiState

        if (book != other.book) return false
        if (chapters != other.chapters) return false
        if (tocTree != other.tocTree) return false
        if (illustrations != other.illustrations) return false
        if (!chapterByteOffsets.contentEquals(other.chapterByteOffsets)) return false
        if (totalBytes != other.totalBytes) return false
        if (currentChapterIndex != other.currentChapterIndex) return false
        if (currentBlocks != other.currentBlocks) return false
        if (initialCharOffset != other.initialCharOffset) return false
        if (initialChapterProgress != other.initialChapterProgress) return false
        if (targetImagePath != other.targetImagePath) return false
        if (seekRequestId != other.seekRequestId) return false
        if (currentPage != other.currentPage) return false
        if (totalPages != other.totalPages) return false
        if (currentProgressPercent != other.currentProgressPercent) return false
        if (currentChapterProgress != other.currentChapterProgress) return false
        if (currentCharOffset != other.currentCharOffset) return false
        if (isLoading != other.isLoading) return false
        if (isSkeuomorphicCover != other.isSkeuomorphicCover) return false
        if (!chapterBreakpoints.contentEquals(other.chapterBreakpoints)) return false
        if (visibleDividers != other.visibleDividers) return false

        return true
    }

    override fun hashCode(): Int {
        var result = book?.hashCode() ?: 0
        result = 31 * result + chapters.hashCode()
        result = 31 * result + tocTree.hashCode()
        result = 31 * result + illustrations.hashCode()
        result = 31 * result + chapterByteOffsets.contentHashCode()
        result = 31 * result + totalBytes.hashCode()
        result = 31 * result + currentChapterIndex
        result = 31 * result + currentBlocks.hashCode()
        result = 31 * result + initialCharOffset
        result = 31 * result + initialChapterProgress.hashCode()
        result = 31 * result + (targetImagePath?.hashCode() ?: 0)
        result = 31 * result + seekRequestId.hashCode()
        result = 31 * result + currentPage
        result = 31 * result + totalPages
        result = 31 * result + currentProgressPercent.hashCode()
        result = 31 * result + currentChapterProgress.hashCode()
        result = 31 * result + currentCharOffset
        result = 31 * result + isLoading.hashCode()
        result = 31 * result + isSkeuomorphicCover.hashCode()
        result = 31 * result + chapterBreakpoints.contentHashCode()
        result = 31 * result + visibleDividers.hashCode()
        return result
    }
}

/**
 * 从阅读器 UI 状态和阅读偏好中提取状态栏渲染度量数据
 */
fun ReaderStatusBarMetrics.Companion.from(uiState: ReaderUiState, settings: ReadingSettings): ReaderStatusBarMetrics {
    val totalChapters = uiState.chapters.size.coerceAtLeast(1)
    val currentChapterTitle = uiState.chapters.getOrNull(uiState.currentChapterIndex)?.title ?: ""
    val currentProgressPercent = uiState.currentProgressPercent
    val currentChapterProgress = uiState.currentChapterProgress
    val chapterNumber = (uiState.currentChapterIndex + 1).coerceIn(1, totalChapters)
    val (currentStandardPage, totalStandardPages) = ReaderSeekMath.calculateStandardPages(
        globalProgress = currentProgressPercent,
        wordCount = uiState.book?.wordCount ?: 0L,
        totalBytes = uiState.totalBytes,
        charsPerPage = settings.standardPageCharCount
    )
    return ReaderStatusBarMetrics(
        chapterTitle = currentChapterTitle,
        chapterNumber = chapterNumber,
        totalChapters = totalChapters,
        currentPage = uiState.currentPage,
        totalPages = uiState.totalPages,
        progressPercent = currentProgressPercent,
        chapterProgress = currentChapterProgress,
        currentStandardPage = currentStandardPage,
        totalStandardPages = totalStandardPages
    )
}

