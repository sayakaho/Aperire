package com.dollchestra.aperire.ui.reader.engine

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.navigation.LocalCoverFlightCoordinator

private val SYSTEM_GESTURE_EDGE_SLOP = 36.dp
private class CoordinatesRef(var coords: LayoutCoordinates? = null)

@Composable
fun ReaderCoverCanvas(
    book: Book,
    settings: ReadingSettings,
    dampedPullController: DampedPullController,
    onToggleControls: () -> Unit,
    onNextChapter: () -> Unit,
    onPrevChapter: () -> Unit,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    onPeekCoverBitmaps: (() -> BookRepository.CoverBitmapBundle?)? = null,
    onResolveCoverBitmaps: (suspend (reqWidth: Int, reqHeight: Int) -> BookRepository.CoverBitmapBundle?)? = null,
    onTapAction: ((ReaderTapAction) -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onLongPress: ((coverRectInRoot: Rect?, coverBitmap: ImageBitmap?) -> Unit)? = null,
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false
) {
    val currentResources by rememberUpdatedState(LocalResources.current)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val flightCoordinator = LocalCoverFlightCoordinator.current

    val initialBundle = remember(book.id, book.coverPath) {
        onPeekCoverBitmaps?.invoke()
    }
    val coverBundle by produceState(
        initialValue = initialBundle,
        key1 = book.id,
        key2 = book.coverPath
    ) {
        if (value == null) {
            val displayMetrics = currentResources.displayMetrics
            val reqWidth = displayMetrics.widthPixels.coerceAtLeast(720)
            val reqHeight = displayMetrics.heightPixels.coerceAtLeast(1280)
            value = onResolveCoverBitmaps?.invoke(reqWidth, reqHeight)
        }
    }
    val coverBitmap = remember(coverBundle) { coverBundle?.cover?.asImageBitmap() }
    val backdropBitmap = remember(coverBundle) { coverBundle?.backdrop?.asImageBitmap() }

    val resolvedLayout = remember(book.primaryWritingMode, book.pageProgressionDirection, settings.writingMode) {
        book.resolveWritingLayout(settings.writingMode)
    }
    val isRtl = resolvedLayout.isRtl
    val isVerticalScroll = settings.pageMode == PageMode.Scroll && !resolvedLayout.isVertical
    val pullThresholdPx = DampedOverscrollMath.thresholdPx(density.density, settings.dampedPullSensitivity.thresholdDp)
    val edgeSlopPx = with(density) { SYSTEM_GESTURE_EDGE_SLOP.toPx() }
    val forwardPullDirection = when {
        isVerticalScroll -> DampedPullDirection.Up
        isRtl -> DampedPullDirection.Right
        else -> DampedPullDirection.Left
    }

    fun performHaptic(type: HapticFeedbackType) {
        if (settings.hapticFeedback) {
            haptic.performHapticFeedback(type)
        }
    }

    fun handleDragStart() {
        dampedPullController.reset()
    }

    fun handleDragDelta(rawPullDeltaPx: Float) {
        dampedPullController.onPullDelta(
            rawDeltaPx = rawPullDeltaPx,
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
            isRtl = isRtl,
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
        Modifier.pointerInput(isVerticalScroll, isRtl, edgeSlopPx, pullThresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val screenWidth = size.width

                // 边缘 36dp 彻底放行，完整保障系统原生双侧侧滑返回（含 Predictive Back）
                if (down.position.x <= edgeSlopPx || down.position.x >= (screenWidth - edgeSlopPx)) {
                    return@awaitEachGesture
                }

                var accumulatedPull = 0f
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

                        // 统一映射为沿翻入正文方向的正向增量：上拉 (-dy)、左拉 (-dx)、RTL 右拉 (+dx)
                        val pullDelta = when {
                            isVerticalScroll -> -(change.position.y - change.previousPosition.y)
                            isRtl -> change.position.x - change.previousPosition.x
                            else -> -(change.position.x - change.previousPosition.x)
                        }

                        if (!isDragging) {
                            if (pullDelta < 0f) continue
                            accumulatedPull += pullDelta
                            if (accumulatedPull > viewConfiguration.touchSlop) {
                                isDragging = true
                                handleDragStart()
                                change.consume()
                                handleDragDelta(accumulatedPull)
                            }
                        } else {
                            change.consume()
                            handleDragDelta(pullDelta)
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

    val targetCoordinates = remember { CoordinatesRef() }

    val tapModifier = if (isInteractive) {
        Modifier.pointerInput(settings, isRtl, onLongPress, coverBitmap) {
            detectTapGestures(
                onDoubleTap = if (settings.doubleTapAction != DoubleTapAction.None) {
                    { onDoubleTap?.invoke() }
                } else null,
                onLongPress = if (onLongPress != null) {
                    {
                        performHaptic(HapticFeedbackType.LongPress)
                        val rect = targetCoordinates.coords?.takeIf { it.isAttached }?.boundsInRoot()
                        onLongPress.invoke(rect, coverBitmap)
                    }
                } else null,
                onTap = { offset ->
                    when (val action = resolveTapAction(offset, size, settings, isRtl = isRtl)) {
                        ReaderTapAction.None -> Unit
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
                        ReaderTapAction.ToggleBookmark,
                        ReaderTapAction.ToggleTheme,
                        ReaderTapAction.ToggleTts,
                        ReaderTapAction.ToggleAutoTurn -> {
                            onTapAction?.invoke(action)
                        }
                    }
                }
            )
        }
    } else {
        Modifier
    }

    if (flightCoordinator != null) {
        DisposableEffect(flightCoordinator, book.id) {
            onDispose {
                val coords = targetCoordinates.coords
                if (coords != null) {
                    flightCoordinator.unregisterTargetAnchor(book.id, coords)
                }
            }
        }
    }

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
                .graphicsLayer { alpha = coverBlurAlphaProvider().coerceIn(0f, 1f) }
                .background(Color.Black)
        ) {
            CoverBlurBackdrop(
                coverBitmap = backdropBitmap ?: coverBitmap,
                scrim = CoverBlurScrim.ReaderDark(),
                blurRadius = if (backdropBitmap != null) 0.dp else 24.dp,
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

        val targetAnchorModifier = Modifier.onGloballyPositioned { coords ->
            targetCoordinates.coords = coords
            flightCoordinator?.registerTargetAnchor(book.id, coords)
        }

        Box(
            modifier = fitModifier
                .then(targetAnchorModifier)
                .graphicsLayer { alpha = if (isCoverFlightActive) 0f else 1f }
        ) {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = book.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
            }
        }
    }
}
