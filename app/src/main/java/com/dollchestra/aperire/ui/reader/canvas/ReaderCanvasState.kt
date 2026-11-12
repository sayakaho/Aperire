package com.dollchestra.aperire.ui.reader.canvas

import androidx.compose.runtime.Immutable
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.reader.ReaderUiState

/**
 * 阅读器画布统一状态与交互动作聚合容器（State Holder）。
 *
 * 聚合阅读器跨格式核心渲染状态、外部资源解析器与用户交互回调，
 * 消除格式画布内部多层级散装参数逐层透传（Prop Drilling）。
 *
 * 作为不可变数据载体标记为 [@Immutable]，确保 Compose 重组跳过优化生效。
 */
@Immutable
data class ReaderCanvasState(
    val uiState: ReaderUiState,
    val settings: ReadingSettings,
    val showControls: Boolean,
    val onPeekCoverBitmaps: (() -> BookRepository.CoverBitmapBundle?)? = null,
    val onResolveCoverBitmaps: (suspend (reqWidth: Int, reqHeight: Int) -> BookRepository.CoverBitmapBundle?)? = null,
    val onToggleControls: () -> Unit,
    val onDoubleTap: (() -> Unit)? = null,
    val onImageLongPress: ((url: String, alt: String?, width: Int, height: Int) -> Unit)? = null,
    val onPrevChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onSelectChapter: ((Int) -> Unit)? = null,
    val onProgressUpdate: (chapterIndex: Int, charOffset: Int, chapterProgress: Float, currentPage: Int, totalPages: Int, epoch: Long) -> Unit,
    val onNavigationAck: ((requestId: Long, chapterIndex: Int, success: Boolean, error: String?) -> Unit)? = null,
    val onResolveCurrentProgress: (() -> Pair<Int, Float>)? = null,
    val onChaptersHarvested: ((illustrations: List<com.dollchestra.aperire.domain.book.BookIllustration>, wordCount: Long) -> Unit)? = null,
    val onTextSelectionChanged: ((com.dollchestra.aperire.domain.reader.ReaderOutboundEvent.TextSelectionChanged) -> Unit)? = null,
    val onBindController: ((com.dollchestra.aperire.ui.reader.canvas.epub.EpubEngineController) -> Unit)? = null,
    val onCanvasBoundsChanged: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    val onBack: (() -> Unit)? = null
)
