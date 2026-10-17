package com.dollchestra.aperire.ui.reader.canvas.epub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.graphics.graphicsLayer
import com.dollchestra.aperire.VolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasState

/**
 * EPUB 专用阅读画布 (EpubReaderCanvas)
 *
 * 专职负责协调管理 EPUB 双层转场结构：
 * 1. 底层：EpubWebViewCanvas 承载 Web Reader 渲染正文
 * 2. 顶层：EpubNativeCoverCanvas 承载 120fps 原生第 0 章封面
 * 3. 协调两者之间的 150ms 淡入淡出视觉转场与封面模式状态上报
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun EpubReaderCanvas(
    state: ReaderCanvasState,
    volumeDispatcher: VolumeKeyDispatcher?,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier,
    pageWrapper: @Composable (@Composable () -> Unit) -> Unit = { it() }
) {
    val book = state.uiState.book ?: return
    val currentChapter = state.uiState.chapters.getOrNull(state.uiState.currentChapterIndex) ?: return

    val isInitialCover = currentChapter.isCover

    // 当用户处于第 0 章封面时，底层 WebView 提前静默挂载排版第一篇正文章节，实现真正的 0 白屏瞬时转场
    val effectiveWebState = if (isInitialCover) {
        val firstTextChapterIndex = state.uiState.chapters.indexOfFirst { !it.isCover }.takeIf { it >= 0 } ?: 0
        state.copy(
            uiState = state.uiState.copy(
                currentChapterIndex = firstTextChapterIndex,
                initialCharOffset = 0,
                initialChapterProgress = 0f,
                seekRequestId = 0L
            ),
            settings = state.settings.copy(autoTurnEnabled = false),
            onProgressUpdate = { _, _, _ -> },
            onChapterIndexChanged = null,
            onPageProgressChanged = null,
            onImageLongPress = null
        )
    } else {
        state
    }

    val webViewAlpha by animateFloatAsState(
        targetValue = if (isInitialCover) 0f else 1f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "epub_web_alpha"
    )

    // 阶梯式激活：当首章为原生封面时，首帧优先让出给封面渲染，次帧通过 withFrameNanos 激活 WebView 预排版
    var isWebWarmupReady by remember { mutableStateOf(!isInitialCover) }
    LaunchedEffect(isInitialCover) {
        if (isInitialCover && !isWebWarmupReady) {
            withFrameNanos { }
            isWebWarmupReady = true
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        pageWrapper {
            if (isWebWarmupReady) {
                EpubWebViewCanvas(
                    state = effectiveWebState,
                    volumeDispatcher = if (isInitialCover) null else volumeDispatcher,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = webViewAlpha
                        }
                )
            }
        }

        AnimatedVisibility(
            visible = isInitialCover,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing))
        ) {
            EpubNativeCoverCanvas(
                book = book,
                settings = state.settings,
                isSkeuomorphicCover = state.uiState.isSkeuomorphicCover,
                onResolveCoverBitmap = state.onResolveCoverBitmap,
                onToggleControls = state.onToggleControls,
                onNextChapter = state.onNextChapter,
                onPrevChapter = state.onPrevChapter,
                onBack = state.onBack,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
