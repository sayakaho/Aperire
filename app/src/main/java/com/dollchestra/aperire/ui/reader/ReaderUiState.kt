package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.PhysicalPageTable
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarMetrics

sealed interface ReaderNavigationPhase {
    val confirmedChapterIndex: Int

    data class Idle(
        override val confirmedChapterIndex: Int
    ) : ReaderNavigationPhase

    data class Seeking(
        override val confirmedChapterIndex: Int,
        val targetChapterIndex: Int,
        val epoch: Long,
        val isResync: Boolean = false
    ) : ReaderNavigationPhase
}

sealed interface BookContentErrorReason {
    data object NotFound : BookContentErrorReason
    data class LoadFailed(val message: String?) : BookContentErrorReason
}

sealed interface BookContentState {
    data object Loading : BookContentState
    data object Ready : BookContentState
    data object Empty : BookContentState
    data class Error(val reason: BookContentErrorReason) : BookContentState
}

/**
 * 阅读器主界面不可变 UI 状态载体。
 *
 * 作为阅读器单向数据流的单真实源视图映射，由 [ReaderViewModel] 统一发布；
 * 寻址周期与代际唯一收敛于 [navigationPhase]，[seekRequestId] 仅作为对外派生投影。
 */
data class ReaderUiState(
    val book: Book? = null,
    val chapters: List<Chapter> = emptyList(),
    val tocTree: List<TocNode> = emptyList(),
    val illustrations: List<BookIllustration> = emptyList(),
    val chapterByteOffsets: LongArray = LongArray(0),
    val totalBytes: Long = 1L,
    val currentChapterIndex: Int = 0,
    val initialCharOffset: Int = 0,
    val initialChapterProgress: Float = 0f,
    val targetImagePath: String? = null,
    val navigationPhase: ReaderNavigationPhase = ReaderNavigationPhase.Idle(0),
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val chapterPageCounts: Map<Int, Int> = emptyMap(),
    val currentProgressPercent: Float = 0f,
    val currentChapterProgress: Float = 0f,
    val currentCharOffset: Int = 0,
    val contentState: BookContentState = BookContentState.Loading,
    val isSkeuomorphicCover: Boolean = true,
    val chapterBreakpoints: FloatArray = FloatArray(0),
    val visibleDividers: List<Float> = emptyList()
) {
    val seekRequestId: Long
        get() = (navigationPhase as? ReaderNavigationPhase.Seeking)?.epoch ?: 0L

    fun isChapterCover(chapterIndex: Int): Boolean {
        val activeBook = book ?: return false
        val chapter = chapters.getOrNull(chapterIndex) ?: return false
        return chapter.isCover || (chapterIndex == 0 && activeBook.coverPath != null)
    }

    val isCurrentChapterCover: Boolean
        get() = isChapterCover(currentChapterIndex)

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
        if (initialCharOffset != other.initialCharOffset) return false
        if (initialChapterProgress != other.initialChapterProgress) return false
        if (targetImagePath != other.targetImagePath) return false
        if (navigationPhase != other.navigationPhase) return false
        if (currentPage != other.currentPage) return false
        if (totalPages != other.totalPages) return false
        if (chapterPageCounts != other.chapterPageCounts) return false
        if (currentProgressPercent != other.currentProgressPercent) return false
        if (currentChapterProgress != other.currentChapterProgress) return false
        if (currentCharOffset != other.currentCharOffset) return false
        if (contentState != other.contentState) return false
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
        result = 31 * result + initialCharOffset
        result = 31 * result + initialChapterProgress.hashCode()
        result = 31 * result + (targetImagePath?.hashCode() ?: 0)
        result = 31 * result + navigationPhase.hashCode()
        result = 31 * result + currentPage
        result = 31 * result + totalPages
        result = 31 * result + chapterPageCounts.hashCode()
        result = 31 * result + currentProgressPercent.hashCode()
        result = 31 * result + currentChapterProgress.hashCode()
        result = 31 * result + currentCharOffset
        result = 31 * result + contentState.hashCode()
        result = 31 * result + isSkeuomorphicCover.hashCode()
        result = 31 * result + chapterBreakpoints.contentHashCode()
        result = 31 * result + visibleDividers.hashCode()
        return result
    }
}

/**
 * 阅读界面顶部与底部状态栏的业务度量数据快照。
 */
fun ReaderStatusBarMetrics.Companion.from(
    uiState: ReaderUiState,
    pageTable: PhysicalPageTable,
    standardPageCharCount: Int = ReadingSettings.DEFAULT.standardPageCharCount
): ReaderStatusBarMetrics {
    val totalChapters = uiState.chapters.size.coerceAtLeast(1)
    val currentChapterTitle = uiState.chapters.getOrNull(uiState.currentChapterIndex)?.title ?: ""
    val currentProgressPercent = uiState.currentProgressPercent
    val currentChapterProgress = uiState.currentChapterProgress
    val chapterNumber = (uiState.currentChapterIndex + 1).coerceIn(1, totalChapters)

    val totalChars = if ((uiState.book?.wordCount ?: 0L) > 0L) {
        uiState.book!!.wordCount
    } else if (uiState.totalBytes > 1L) {
        uiState.totalBytes / 2L
    } else {
        pageTable.totalPhysicalPages.toLong() * standardPageCharCount
    }.coerceAtLeast(1L)

    val safeCharsPerPage = standardPageCharCount.coerceAtLeast(100)
    val totalStandardPages = ((totalChars + safeCharsPerPage - 1) / safeCharsPerPage).toInt().coerceAtLeast(1)
    val currentReadChars = (totalChars.toDouble() * currentProgressPercent.toDouble()).toLong()
    val currentStandardPage = ((currentReadChars / safeCharsPerPage).toInt() + 1).coerceIn(1, totalStandardPages)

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

