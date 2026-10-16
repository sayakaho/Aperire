package com.dollchestra.aperire.ui.reader.canvas

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.ui.reader.ReaderUiState

/**
 * 阅读器画布统一状态与交互动作聚合容器 (State Holder)
 *
 * 聚合阅读器跨格式核心渲染状态与用户交互回调，彻底终结 18+ 散装参数逐层击穿 (Prop Drilling)。
 */
@Immutable
data class ReaderCanvasState(
    val uiState: ReaderUiState,
    val settings: ReadingSettings,
    val showControls: Boolean,
    val onResolveArchive: (() -> EpubArchive?)? = null,
    val onResolveCoverBitmap: (suspend (reqWidth: Int, reqHeight: Int) -> Bitmap?)? = null,
    val onToggleControls: () -> Unit,
    val onImageLongPress: ((url: String, alt: String?, width: Int, height: Int) -> Unit)? = null,
    val onPrevChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onChapterIndexChanged: ((Int) -> Unit)? = null,
    val onSelectChapter: ((Int) -> Unit)? = null,
    val onProgressUpdate: (chapterIndex: Int, charOffset: Int, chapterProgress: Float) -> Unit,
    val onToggleBookmark: (suspend (Int) -> Boolean)? = null,
    val onToggleAutoTurn: (() -> Unit)? = null,
    val onCycleTheme: (() -> Unit)? = null,
    val onPageProgressChanged: ((currentPage: Int, totalPages: Int) -> Unit)? = null,
    val onNavigationAck: ((requestId: Long, chapterIndex: Int) -> Unit)? = null,
    val onBack: (() -> Unit)? = null
)
