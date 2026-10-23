package com.dollchestra.aperire.ui.reader.canvas

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.reader.math.ReaderTapZoneMath
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubReaderCanvas
import com.dollchestra.aperire.ui.reader.canvas.txt.TxtReaderCanvas

/**
 * 根据点击相对坐标、视口像素尺寸与用户阅读器偏好，解析用户点击手势意图。
 *
 * 委托领域层 [ReaderTapZoneMath] 纯函数进行百分比网格与手势行为映射。
 */
fun resolveTapAction(
    offset: Offset,
    size: IntSize,
    settings: ReadingSettings
): ReaderTapAction {
    if (!settings.tapSidesToTurn || size.width <= 0 || size.height <= 0) {
        return ReaderTapAction.ToggleControls
    }

    val fractionX = offset.x / size.width
    val fractionY = offset.y / size.height

    return ReaderTapZoneMath.resolveTapActionByFraction(fractionX, fractionY, settings)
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

    if (book.format.equals("epub", ignoreCase = true)) {
        EpubReaderCanvas(
            state = state,
            volumeDispatcher = volumeDispatcher,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            modifier = modifier,
            pageWrapper = pageWrapper
        )
    } else {
        pageWrapper {
            TxtReaderCanvas(
                state = state,
                volumeDispatcher = volumeDispatcher,
                modifier = modifier
            )
        }
    }
}
