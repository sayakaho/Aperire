package com.dollchestra.aperire.ui.reader.canvas

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.reader.math.ReaderTapZoneMath
import com.dollchestra.aperire.ui.reader.canvas.epub.EpubReaderCanvas
import com.dollchestra.aperire.ui.reader.canvas.txt.TxtReaderCanvas

/**
 * 根据坐标、视口尺寸和阅读器控制设置，解析点击手势意图（Compose 坐标胶水函数，委托给领域纯计算）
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
 * 阅读器格式分发顶层路由器 (ReaderCanvas)
 *
 * 极薄的无状态格式分发器，根据书籍格式（EPUB 还是 TXT）路由至专职的画布渲染层：
 * 1. EPUB 轨 -> EpubReaderCanvas (双层转场协调器 + Chromium Web 引擎)
 * 2. TXT 轨  -> TxtReaderCanvas (TextMeasurer 离线分页引擎)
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
