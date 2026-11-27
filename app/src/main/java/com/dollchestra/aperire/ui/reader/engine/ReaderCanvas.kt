package com.dollchestra.aperire.ui.reader.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReaderTapZoneMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsHighlightTarget
import com.dollchestra.aperire.ui.reader.BookContentState
import com.dollchestra.aperire.ui.reader.ReaderUiState

interface ReaderEngineHandle {
    fun clearSelection()
    fun locateTtsHighlight(target: TtsHighlightTarget)
}

@Immutable
data class ReaderCanvasState(
    val uiState: ReaderUiState,
    val settings: ReadingSettings,
    val showControls: Boolean,
    val searchState: BookSearchState = BookSearchState(),
    val ttsHighlight: TtsHighlightTarget? = null,
    val ttsAutoFollow: Boolean = true,
    val isTtsPlaying: Boolean = false,
    val onPeekCoverBitmaps: (() -> BookRepository.CoverBitmapBundle?)? = null,
    val onResolveCoverBitmaps: (suspend (reqWidth: Int, reqHeight: Int) -> BookRepository.CoverBitmapBundle?)? = null,
    val onToggleControls: () -> Unit,
    val onTapAction: ((ReaderTapAction) -> Unit)? = null,
    val onDoubleTap: (() -> Unit)? = null,
    val onCoverLongPress: ((coverRectInRoot: Rect?, coverBitmap: ImageBitmap?) -> Unit)? = null,
    val onImageLongPress: ((ReaderOutboundEvent.ImageLongPress) -> Unit)? = null,
    val onPrevChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onSelectChapter: ((Int) -> Unit)? = null,
    val onProgressUpdate: (chapterIndex: Int, charOffset: Int, chapterProgress: Float, currentPage: Int, totalPages: Int, epoch: Long) -> Unit,
    val onNavigationAck: ((requestId: Long, chapterIndex: Int, success: Boolean, error: String?) -> Unit)? = null,
    val onResolveCurrentProgress: (() -> Pair<Int, Float>)? = null,
    val onChaptersHarvested: ((illustrations: List<BookIllustration>, wordCount: Long) -> Unit)? = null,
    val onTextSelectionChanged: ((ReaderOutboundEvent.TextSelectionChanged) -> Unit)? = null,
    val onBindController: ((ReaderEngineHandle) -> Unit)? = null,
    val onCanvasBoundsChanged: ((Rect) -> Unit)? = null,
    val onBack: (() -> Unit)? = null
)

@Composable
fun ReaderCanvas(
    state: ReaderCanvasState,
    modifier: Modifier = Modifier,
    isOpeningAsCover: Boolean = false,
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false,
    onWebEngineReady: () -> Unit = {},
    pageWrapper: @Composable (@Composable () -> Unit) -> Unit = { it() }
) {
    val contentState = state.uiState.contentState
    if (contentState is BookContentState.Empty || contentState is BookContentState.Error) return
    val book = state.uiState.book
    if (book == null) {
        if (isOpeningAsCover) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = coverBlurAlphaProvider().coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.65f))
            )
        }
        return
    }
    val isLoading = contentState is BookContentState.Loading
    val hasChapters = state.uiState.chapters.isNotEmpty()
    val isCover = if (hasChapters) {
        state.uiState.isCurrentChapterCover
    } else {
        isOpeningAsCover
    }
    if (!hasChapters && !isCover) return
    if (isLoading && !isCover) return

    val coverDampedPullController = remember(book.id) { DampedPullController() }
    val webDampedPullController = remember(book.id) { DampedPullController() }

    val activeDampedPullController = if (isCover) coverDampedPullController else webDampedPullController

    LaunchedEffect(state.uiState.currentChapterIndex, state.settings.pageMode, isCover) {
        coverDampedPullController.reset()
        webDampedPullController.reset()
    }

    val webViewAlpha by animateFloatAsState(
        targetValue = if (isCover) 0f else 1f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "reader_web_alpha"
    )

    var isWebWarmupReady by remember(book.id) { mutableStateOf(!isCover) }
    LaunchedEffect(book.id, isLoading, isCover, hasChapters) {
        if (!isWebWarmupReady && hasChapters && (!isCover || !isLoading)) {
            isWebWarmupReady = true
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        pageWrapper {
            if (isWebWarmupReady && hasChapters) {
                ReaderWebCanvas(
                    state = state,
                    dampedPullController = webDampedPullController,
                    onEngineReady = onWebEngineReady,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = webViewAlpha
                        }
                )
            }
        }

        AnimatedVisibility(
            visible = isCover,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing))
        ) {
            ReaderCoverCanvas(
                book = book,
                settings = state.settings,
                dampedPullController = coverDampedPullController,
                isInteractive = isCover && hasChapters,
                onPeekCoverBitmaps = state.onPeekCoverBitmaps,
                onResolveCoverBitmaps = state.onResolveCoverBitmaps,
                onToggleControls = state.onToggleControls,
                onTapAction = state.onTapAction,
                onDoubleTap = state.onDoubleTap,
                onLongPress = state.onCoverLongPress,
                onNextChapter = state.onNextChapter,
                onPrevChapter = state.onPrevChapter,
                coverBlurAlphaProvider = coverBlurAlphaProvider,
                isCoverFlightActive = isCoverFlightActive,
                modifier = Modifier.fillMaxSize()
            )
        }

        DampedPullOverlay(controller = activeDampedPullController)
    }
}

fun resolveTapAction(
    offset: Offset,
    size: IntSize,
    settings: ReadingSettings,
    isRtl: Boolean = false
): ReaderTapAction {
    if (!settings.tapSidesToTurn || size.width <= 0 || size.height <= 0) {
        return ReaderTapAction.ToggleControls
    }

    val fractionX = offset.x / size.width
    val fractionY = offset.y / size.height

    return ReaderTapZoneMath.resolveTapAction(
        fractionX = fractionX,
        fractionY = fractionY,
        layout = settings.tapZoneLayout,
        tapSidesToTurn = settings.tapSidesToTurn,
        swapTapZones = settings.swapTapZones,
        oneHandedMode = settings.oneHandedMode,
        isRtl = isRtl,
        customGridX1 = settings.customTapGridX1,
        customGridX2 = settings.customTapGridX2,
        customGridY1 = settings.customTapGridY1,
        customGridY2 = settings.customTapGridY2,
        customGridActions = settings.customTapGridActions
    )
}
