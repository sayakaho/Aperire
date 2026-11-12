package com.dollchestra.aperire.ui.reader.canvas.epub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import com.dollchestra.aperire.ui.navigation.epubNativeCoverSharedBounds
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.navigation.epubNativeCoverSharedBounds
import com.dollchestra.aperire.ui.reader.canvas.resolveTapAction
import com.dollchestra.aperire.ui.reader.chrome.DampedPullController

/**
 * EPUB 原生全屏封面专属画布。
 *
 * 承担职责：
 * 解耦 Chromium WebView，由 Compose 原生高速承接第 0 章封面渲染。
 * 内存直通复用已解码的硬件位图，支持书架到阅读器的无缝共享元素（Shared Bounds）连续飞行过渡，
 * 并支持双侧系统返回手势穿透与进章阻尼拉动手势。
 * 边界声明：仅负责封面展示，正文进入第一章后切换至 WebView 渲染。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun EpubNativeCoverCanvas(
    book: Book,
    settings: ReadingSettings,
    dampedPullController: DampedPullController,
    isSkeuomorphicCover: Boolean = true,
    isInteractive: Boolean = true,
    onPeekCoverBitmaps: (() -> BookRepository.CoverBitmapBundle?)? = null,
    onResolveCoverBitmaps: (suspend (reqWidth: Int, reqHeight: Int) -> BookRepository.CoverBitmapBundle?)? = null,
    onToggleControls: () -> Unit,
    onDoubleTap: (() -> Unit)? = null,
    onNextChapter: () -> Unit,
    onPrevChapter: () -> Unit,
    onBack: (() -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val transitionCoverShape = bookCoverShape(isSkeuomorphicCover)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize

    val initialBundle = remember(book.id, book.coverPath) {
        onPeekCoverBitmaps?.invoke()
    }
    val coverBundle by produceState(
        initialValue = initialBundle,
        key1 = book.id,
        key2 = book.coverPath
    ) {
        if (value == null) {
            val displayMetrics = context.resources.displayMetrics
            val reqWidth = displayMetrics.widthPixels.coerceAtLeast(720)
            val reqHeight = displayMetrics.heightPixels.coerceAtLeast(1280)
            value = onResolveCoverBitmaps?.invoke(reqWidth, reqHeight)
        }
    }
    val coverBitmap = remember(coverBundle) { coverBundle?.cover?.asImageBitmap() }
    val backdropBitmap = remember(coverBundle) { coverBundle?.backdrop?.asImageBitmap() }

    val isVertical = settings.pageMode == PageMode.Vertical
    val pullThresholdPx = DampedOverscrollMath.thresholdPx(density.density, settings.dampedPullSensitivity.thresholdDp)
    val edgeSlopPx = with(density) { 36.dp.toPx() }
    val forwardPullDirection = if (isVertical) DampedPullDirection.Up else DampedPullDirection.Left

    fun performHaptic(type: HapticFeedbackType) {
        if (settings.hapticFeedback) {
            haptic.performHapticFeedback(type)
        }
    }

    fun handleDragStart() {
        dampedPullController.reset()
    }

    fun handleDragDelta(delta: Float) {
        dampedPullController.onPullDelta(
            rawDeltaPx = -delta,
            pullDirection = forwardPullDirection,
            thresholdPx = pullThresholdPx,
            onBoundaryHaptic = {
                if (settings.boundaryHapticFeedback) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        )
    }

    fun handleDragFinish() {
        dampedPullController.onRelease(
            onTurnHaptic = { performHaptic(HapticFeedbackType.TextHandleMove) },
            onPrevChapter = onPrevChapter,
            onNextChapter = onNextChapter
        )
    }

    LaunchedEffect(isInteractive) {
        if (!isInteractive) {
            dampedPullController.reset()
        }
    }

    // 退场淡出期不挂载 pointerInput，避免中止后的残余修饰符阻挡底层 WebView 命中测试
    val gestureModifier = if (isInteractive) {
        Modifier.pointerInput(isVertical, edgeSlopPx, pullThresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val screenWidth = size.width

                // 1. Android 双侧系统手势区（左边缘 <= 32dp 或 右边缘 >= screenWidth - 32dp）彻底放行！
                // Compose 绝不监听、不拦截、不消费任何事件，完整保障系统原生双侧侧滑返回（含 Predictive Back）
                if (down.position.x <= edgeSlopPx || down.position.x >= (screenWidth - edgeSlopPx)) {
                    return@awaitEachGesture
                }

                var accumulated = 0f
                var isDragging = false
                var isFinished = false

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (isDragging) {
                                handleDragFinish()
                                isFinished = true
                            }
                            break
                        }

                        // 统一取当前进章主轴位移 (垂直模式取 dy，水平模式取 dx)
                        val primaryDelta = if (isVertical) {
                            change.position.y - change.previousPosition.y
                        } else {
                            change.position.x - change.previousPosition.x
                        }

                        if (!isDragging) {
                            // 仅向进章方向滑动 (向上 dy < 0 或 向左 dx < 0) 累加位移
                            if (primaryDelta > 0f) continue
                            accumulated += primaryDelta
                            if (accumulated < -viewConfiguration.touchSlop) {
                                isDragging = true
                                handleDragStart()
                                change.consume()
                                handleDragDelta(accumulated)
                            }
                        } else {
                            // 进入进章阻尼拉动：继续拉动增加进度，回推减少进度
                            change.consume()
                            handleDragDelta(primaryDelta)
                        }
                    }
                } finally {
                    if (isDragging && !isFinished) {
                        dampedPullController.reset()
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val tapModifier = if (isInteractive) {
        Modifier.pointerInput(settings) {
            detectTapGestures(
                onDoubleTap = if (settings.doubleTapAction != com.dollchestra.aperire.domain.reader.DoubleTapAction.None) {
                    { onDoubleTap?.invoke() }
                } else null,
                onTap = { offset ->
                    when (resolveTapAction(offset, size, settings)) {
                        ReaderTapAction.PrevPage -> {
                            if (settings.boundaryHapticFeedback) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                        ReaderTapAction.NextPage -> {
                            performHaptic(HapticFeedbackType.TextHandleMove)
                            onNextChapter()
                        }
                        ReaderTapAction.ToggleControls -> {
                            onToggleControls()
                        }
                    }
                }
            )
        }
    } else {
        Modifier
    }

    val transition = animatedVisibilityScope?.transition
    val backdropAlpha by (transition?.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) {
                tween(durationMillis = 240, easing = FastOutSlowInEasing)
            } else {
                tween(durationMillis = 160, easing = FastOutLinearInEasing)
            }
        },
        label = "cover_backdrop_alpha"
    ) { state ->
        if (state == EnterExitState.Visible) 1f else 0f
    } ?: remember { mutableFloatStateOf(1f) })

    val coverModifier = Modifier.epubNativeCoverSharedBounds(
        bookId = book.id,
        transitionShape = transitionCoverShape,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(gestureModifier)
            .then(tapModifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backdropAlpha }
                .background(Color.Black)
        ) {
            CoverBlurBackdrop(
                coverBitmap = backdropBitmap ?: coverBitmap,
                scrim = CoverBlurScrim.ReaderDark(),
                blurRadius = if (backdropBitmap != null) 0.dp else 24.dp,
                isPreblurred = backdropBitmap != null,
                modifier = Modifier.fillMaxSize()
            )
        }

        val containerRatio = if (containerSize.width > 0 && containerSize.height > 0) {
            containerSize.width.toFloat() / containerSize.height.toFloat()
        } else {
            9f / 16f
        }
        val targetRatio = coverBitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: BUNKOBON_ASPECT_RATIO
        val fitModifier = if (targetRatio > containerRatio) {
            Modifier.fillMaxWidth().aspectRatio(targetRatio)
        } else {
            Modifier.fillMaxHeight().aspectRatio(targetRatio)
        }

        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap,
                contentDescription = book.title,
                contentScale = ContentScale.Fit,
                modifier = fitModifier.then(coverModifier)
            )
        } else {
            Box(
                modifier = fitModifier
                    .then(coverModifier)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            )
        }
    }
}
