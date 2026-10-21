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
 * EPUB 格式专属阅读画布协调器。
 *
 * 承担职责：
 * 协调管理 EPUB 格式的双层架构与转场状态机：
 * 1. 顶层原生封面层：[EpubNativeCoverCanvas] 承载第 0 章原生封面，直通硬件位图并支持共享元素展开；
 * 2. 底层富文本引擎层：[EpubWebViewCanvas] 承载 Web Reader 正文排版与交互；
 * 3. 阶梯式激活与转场：在处于封面时静默向底层预排版正文第一章，实现封面到正文的平滑淡入淡出。
 * 边界声明：不负责 TXT 文本离线度量。
 *
 * @param state 统一阅读器画布状态与交互动作聚合容器 [ReaderCanvasState]
 * @param volumeDispatcher 全局物理音量键事件分发器 [VolumeKeyDispatcher]
 * @param sharedTransitionScope 外部导航共享元素动画作用域
 * @param animatedVisibilityScope 外部导航路由可见性作用域
 * @param modifier 外部布局修饰符
 * @param pageWrapper 外部状态栏遮罩与页眉页脚插槽包装器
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
