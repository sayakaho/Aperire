package com.dollchestra.aperire.ui.reader.canvas.epub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import com.dollchestra.aperire.ui.motion.epubNativeCoverSharedBounds
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import android.graphics.Bitmap
import androidx.compose.material3.CircularProgressIndicator
import com.dollchestra.aperire.ui.components.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.CoverBlurScrim
import com.dollchestra.aperire.ui.reader.canvas.resolveTapAction
import com.dollchestra.aperire.ui.reader.shell.DampedPullController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.components.coverMemoryCache
import com.dollchestra.aperire.ui.theme.bookCoverShape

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
    onResolveCoverBitmap: (suspend (reqWidth: Int, reqHeight: Int) -> Bitmap?)? = null,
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

    val targetRelative = remember(book.id, book.coverPath, book.bookUuid) {
        if (!book.coverPath.isNullOrEmpty()) book.coverPath
        else "covers/${book.bookUuid.ifBlank { book.id.toString() }}.jpg"
    }
    val fullscreenCacheKey = remember(targetRelative) { "$targetRelative#fullscreen" }
    val thumbnailCacheKey = remember(book.id, book.coverPath) {
        if (!book.coverPath.isNullOrEmpty()) book.coverPath
        else if (book.id != 0L) "covers/${book.id}.jpg"
        else null
    }
    val fallbackInitialBitmap = remember(fullscreenCacheKey, thumbnailCacheKey) {
        coverMemoryCache[fullscreenCacheKey] ?: (thumbnailCacheKey?.let { coverMemoryCache[it] })
    }

    val coverBitmap by produceState<ImageBitmap?>(
        initialValue = fallbackInitialBitmap,
        key1 = fullscreenCacheKey
    ) {
        if (coverMemoryCache[fullscreenCacheKey] != null) return@produceState
        val displayMetrics = context.resources.displayMetrics
        val reqWidth = displayMetrics.widthPixels.coerceAtLeast(720)
        val reqHeight = displayMetrics.heightPixels.coerceAtLeast(1280)
        val bitmap = onResolveCoverBitmap?.invoke(reqWidth, reqHeight)?.asImageBitmap()
        if (bitmap != null) {
            coverMemoryCache.put(fullscreenCacheKey, bitmap)
        }
        value = bitmap
    }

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

    val gestureModifier = Modifier.pointerInput(isVertical, edgeSlopPx, pullThresholdPx) {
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

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (isDragging) {
                        handleDragFinish()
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
        }
    }

    val tapModifier = Modifier.pointerInput(settings) {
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

    val transition = animatedVisibilityScope?.transition
    val backdropAlpha by (transition?.animateFloat(
        transitionSpec = {
            if (targetState == EnterExitState.Visible) {
                tween(durationMillis = 260, easing = LinearOutSlowInEasing)
            } else {
                tween(durationMillis = 180, easing = FastOutLinearInEasing)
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
                coverBitmap = coverBitmap,
                scrim = CoverBlurScrim.ReaderDark(),
                modifier = Modifier.fillMaxSize()
            )
        }

        if (coverBitmap != null) {
            val img = coverBitmap!!

            // 原生封面主体（居中 Fit 渲染，挂载 1:1 纯位图连续滑翔共享边界）
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val imageRatio = img.width.toFloat() / img.height.toFloat()
                val containerRatio = maxWidth / maxHeight
                val imageModifier = if (imageRatio > containerRatio) {
                    Modifier.fillMaxWidth().aspectRatio(imageRatio)
                } else {
                    Modifier.fillMaxHeight().aspectRatio(imageRatio)
                }
                Image(
                    bitmap = img,
                    contentDescription = book.title,
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier.then(coverModifier)
                )
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
