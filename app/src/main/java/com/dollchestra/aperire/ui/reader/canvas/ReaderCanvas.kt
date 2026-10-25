package com.dollchestra.aperire.ui.reader.canvas

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReaderTapZoneMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubReaderCanvas
import com.dollchestra.aperire.ui.reader.canvas.txt.TxtReaderCanvas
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
 * 阅读器格式分发顶层路由器（ReaderCanvas）。
 *
 * 依据图书格式（EPUB 富文本流 vs TXT 离线文本流），将统一聚合状态 [state]
 * 路由派发至对应格式的专属排版渲染引擎画布：
 * - EPUB 轨 -> [EpubReaderCanvas]（双层转场协调器与 Web 引擎宿主）；
 * - TXT 轨  -> [TxtReaderCanvas]（基于 TextMeasurer 的离线分页与流式滚动引擎）。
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

    Box(modifier = modifier.fillMaxSize()) {
        if (book.format.equals("epub", ignoreCase = true)) {
            EpubReaderCanvas(
                state = state,
                dampedPullController = dampedPullController,
                volumeDispatcher = volumeDispatcher,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize(),
                pageWrapper = pageWrapper
            )
        } else {
            pageWrapper {
                TxtReaderCanvas(
                    state = state,
                    dampedPullController = dampedPullController,
                    volumeDispatcher = volumeDispatcher,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        DampedPullOverlay(controller = dampedPullController)
    }
}
