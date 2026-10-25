package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReaderBlock
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.PhysicalPageTable
import com.dollchestra.aperire.domain.reader.ReaderSeekMath

/**
 * 阅读器主界面不可变 UI 状态载体。
 *
 * 聚合阅读排版渲染所需的书籍元数据、章节目录树、插图列表、分卷字节断点标尺，
 * 以及当前章节内容块、章内进度、代际寻址请求（[seekRequestId]）与分页度量数据。
 *
 * 作为阅读器单向数据流的单真实源视图映射，由 [ReaderViewModel] 统一发布。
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
    val chapterPageCounts: Map<Int, Int> = emptyMap(),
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
        if (chapterPageCounts != other.chapterPageCounts) return false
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
        result = 31 * result + chapterPageCounts.hashCode()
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
 * 阅读界面顶部与底部状态栏的业务度量数据快照。
 */
data class ReaderStatusBarMetrics(
    val chapterTitle: String,
    val chapterNumber: Int,
    val totalChapters: Int,
    val currentPage: Int,
    val totalPages: Int,
    val progressPercent: Float,
    val chapterProgress: Float = 0f,
    val currentStandardPage: Int,
    val totalStandardPages: Int
) {
    companion object {
        fun from(uiState: ReaderUiState, pageTable: PhysicalPageTable): ReaderStatusBarMetrics {
            val totalChapters = uiState.chapters.size.coerceAtLeast(1)
            val currentChapterTitle = uiState.chapters.getOrNull(uiState.currentChapterIndex)?.title ?: ""
            val currentProgressPercent = uiState.currentProgressPercent
            val currentChapterProgress = uiState.currentChapterProgress
            val chapterNumber = (uiState.currentChapterIndex + 1).coerceIn(1, totalChapters)
            val (currentPhysicalPage, totalPhysicalPages) = ReaderSeekMath.calculatePhysicalPagesFast(
                table = pageTable,
                currentChapterIndex = uiState.currentChapterIndex,
                currentPageInChapter = uiState.currentPage,
                totalPagesInChapter = uiState.totalPages,
                chapterProgress = currentChapterProgress
            )
            return ReaderStatusBarMetrics(
                chapterTitle = currentChapterTitle,
                chapterNumber = chapterNumber,
                totalChapters = totalChapters,
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                progressPercent = currentProgressPercent,
                chapterProgress = currentChapterProgress,
                currentStandardPage = currentPhysicalPage,
                totalStandardPages = totalPhysicalPages
            )
        }

        fun from(uiState: ReaderUiState, settings: ReadingSettings): ReaderStatusBarMetrics {
            val totalChapters = uiState.chapters.size.coerceAtLeast(1)
            val currentChapterTitle = uiState.chapters.getOrNull(uiState.currentChapterIndex)?.title ?: ""
            val currentProgressPercent = uiState.currentProgressPercent
            val currentChapterProgress = uiState.currentChapterProgress
            val chapterNumber = (uiState.currentChapterIndex + 1).coerceIn(1, totalChapters)
            val (currentPhysicalPage, totalPhysicalPages) = ReaderSeekMath.calculateEstimatedPhysicalPages(
                chapters = uiState.chapters,
                currentChapterIndex = uiState.currentChapterIndex,
                currentPageInChapter = uiState.currentPage,
                totalPagesInChapter = uiState.totalPages,
                chapterProgress = currentChapterProgress,
                chapterPageSamples = uiState.chapterPageCounts,
                fontSizeSp = settings.fontSizeSp,
                lineHeightMultiplier = settings.lineHeightMultiplier,
                wordCount = uiState.book?.wordCount ?: 0L,
                totalBytes = uiState.totalBytes
            )
            return ReaderStatusBarMetrics(
                chapterTitle = currentChapterTitle,
                chapterNumber = chapterNumber,
                totalChapters = totalChapters,
                currentPage = uiState.currentPage,
                totalPages = uiState.totalPages,
                progressPercent = currentProgressPercent,
                chapterProgress = currentChapterProgress,
                currentStandardPage = currentPhysicalPage,
                totalStandardPages = totalPhysicalPages
            )
        }
    }
}

