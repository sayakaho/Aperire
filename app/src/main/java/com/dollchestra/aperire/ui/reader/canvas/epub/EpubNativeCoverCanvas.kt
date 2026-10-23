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
import com.dollchestra.aperire.ui.reader.shell.DampedPullDirection
import com.dollchestra.aperire.ui.reader.shell.DampedPullIndicator
import com.dollchestra.aperire.ui.reader.canvas.resolveTapAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.dollchestra.aperire.domain.model.book.Book
import com.dollchestra.aperire.domain.model.settings.PageMode
import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.reader.math.DampedOverscrollMath
import com.dollchestra.aperire.ui.components.coverMemoryCache
import com.dollchestra.aperire.ui.theme.bookCoverShape

/**
 * EPUB 原生全屏封面专属画布。
 *
 * 承担职责：
 * 解耦 Chromium WebView，由 Compose 原生高速承接第 0 章封面渲染。
 * 内存直通复用已解码的硬件位图，支持书架到阅读器的无缝共享元素（Shared Bounds）连续飞行过渡，
 * 并支持双侧系统返回手势穿透与进章阻尼拉动手势（[DampedPullIndicator]）。
 * 边界声明：仅负责封面展示，正文进入第一章后切换至 WebView 渲染。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun EpubNativeCoverCanvas(
    book: Book,
    settings: ReadingSettings,
    isSkeuomorphicCover: Boolean = true,
    onResolveCoverBitmap: (suspend (reqWidth: Int, reqHeight: Int) -> Bitmap?)? = null,
    onToggleControls: () -> Unit,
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
    val coroutineScope = rememberCoroutineScope()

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
    val maxPullPx = DampedOverscrollMath.maxPullPx(pullThresholdPx)

    var isDampedPulling by remember { mutableStateOf(false) }
    var dampedPullProgress by remember { mutableFloatStateOf(0f) }
    var accumulatedPullDistance by remember { mutableFloatStateOf(0f) }
    var hapticTriggered by remember { mutableStateOf(false) }

    fun performHaptic(type: HapticFeedbackType) {
        if (settings.hapticFeedback) {
            haptic.performHapticFeedback(type)
        }
    }

    fun handleDragStart() {
        isDampedPulling = false
        dampedPullProgress = 0f
        accumulatedPullDistance = 0f
        hapticTriggered = false
    }

    fun handleDragDelta(delta: Float) {
        accumulatedPullDistance = (accumulatedPullDistance - delta).coerceIn(0f, maxPullPx)
        if (accumulatedPullDistance > 0f) {
            isDampedPulling = true
            val progress = DampedOverscrollMath.progress(accumulatedPullDistance, pullThresholdPx)
            dampedPullProgress = progress
            if (progress >= 1f && !hapticTriggered) {
                hapticTriggered = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            } else if (progress < 1f && hapticTriggered) {
                hapticTriggered = false
            }
        } else {
            isDampedPulling = false
            dampedPullProgress = 0f
            hapticTriggered = false
        }
    }

    var lastTurnTime by remember { mutableStateOf(0L) }
    val edgeSlopPx = with(density) { 36.dp.toPx() }
    val forwardPullDirection = if (isVertical) DampedPullDirection.Up else DampedPullDirection.Left

    fun handleDragFinish() {
        val triggered = dampedPullProgress >= 1f
        isDampedPulling = false
        dampedPullProgress = 0f
        accumulatedPullDistance = 0f
        hapticTriggered = false
        if (triggered) {
            val now = System.currentTimeMillis()
            if (now - lastTurnTime > 500L) {
                lastTurnTime = now
                performHaptic(HapticFeedbackType.TextHandleMove)
                onNextChapter()
            }
        }
    }

    val gestureModifier = Modifier.pointerInput(isVertical, edgeSlopPx) {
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

        DampedPullIndicator(
            progress = dampedPullProgress,
            visible = isDampedPulling,
            direction = forwardPullDirection,
            modifier = Modifier
                .align(if (isVertical) Alignment.BottomCenter else Alignment.CenterEnd)
                .then(
                    if (isVertical) Modifier.navigationBarsPadding().padding(bottom = 32.dp)
                    else Modifier.padding(end = 32.dp)
                )
        )
    }
}
