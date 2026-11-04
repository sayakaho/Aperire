package com.dollchestra.aperire.ui.reader.canvas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReaderTapZoneMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubNativeCoverCanvas
import com.dollchestra.aperire.ui.reader.shell.DampedPullController
import com.dollchestra.aperire.ui.reader.shell.DampedPullOverlay

/**
 * 根据点击坐标与视口尺寸解析点击手势动作。
 */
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

/**
 * 阅读器统一排版渲染画布（ReaderCanvas）。
 *
 * 统一承载原生封面层转场与 Web 渲染画布：
 * - 顶层原生封面层：承载首章原生封面并支持共享元素展开；
 * - 核心排版引擎层：承载 Web Reader 正文排版与交互；
 * - 阶梯式激活与转场：处于封面时静默向底层预排版正文第一章，实现封面到正文的平滑转场。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ReaderCanvas(
    state: ReaderCanvasState,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
    pageWrapper: @Composable (@Composable () -> Unit) -> Unit = { it() }
) {
    val book = state.uiState.book ?: return
    val volumeDispatcher = LocalVolumeKeyDispatcher.current
    val dampedPullController = remember(book.id) { DampedPullController() }

    LaunchedEffect(state.uiState.currentChapterIndex, state.settings.pageMode) {
        dampedPullController.reset()
    }

    val currentChapter = state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex)
    val isCover = currentChapter?.isCover == true || (state.uiState.currentChapterIndex == 0 && book.coverPath != null)

    val effectiveWebState = remember(state, isCover) {
        if (isCover) {
            val firstTextChapterIndex = state.uiState.chapters.indexOfFirst { !it.isCover }.takeIf { it >= 0 } ?: 0
            state.copy(
                uiState = state.uiState.copy(
                    currentChapterIndex = firstTextChapterIndex,
                    initialCharOffset = 0,
                    initialChapterProgress = 0f,
                    seekRequestId = 0L
                ),
                settings = state.settings.copy(autoTurnEnabled = false),
                onProgressUpdate = { _, _, _, _, _, _ -> },
                onImageLongPress = null
            )
        } else {
            state
        }
    }

    val webViewAlpha by animateFloatAsState(
        targetValue = if (isCover) 0f else 1f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "reader_web_alpha"
    )

    var isWebWarmupReady by remember { mutableStateOf(!isCover) }
    LaunchedEffect(isCover) {
        if (isCover && !isWebWarmupReady) {
            withFrameNanos { }
            isWebWarmupReady = true
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        pageWrapper {
            if (isWebWarmupReady) {
                ReaderWebViewCanvas(
                    state = effectiveWebState,
                    dampedPullController = dampedPullController,
                    volumeDispatcher = if (isCover) null else volumeDispatcher,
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
            EpubNativeCoverCanvas(
                book = book,
                settings = state.settings,
                dampedPullController = dampedPullController,
                isSkeuomorphicCover = state.uiState.isSkeuomorphicCover,
                onResolveCoverBitmap = state.onResolveCoverBitmap,
                onToggleControls = state.onToggleControls,
                onDoubleTap = state.onDoubleTap,
                onNextChapter = state.onNextChapter,
                onPrevChapter = state.onPrevChapter,
                onBack = state.onBack,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize()
            )
        }

        DampedPullOverlay(controller = dampedPullController)
    }
}
