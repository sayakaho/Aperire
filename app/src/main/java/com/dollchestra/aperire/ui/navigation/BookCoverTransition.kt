package com.dollchestra.aperire.ui.navigation

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val COVER_FIRST_FRAME_STEP_NANOS = 8_333_333L
private const val EXPAND_VISIBILITY_THRESHOLD = 0.001f
private const val COVER_CROSSFADE_DURATION_MS = 200
private const val MAIN_SCREEN_FADE_OUT_MS = 200
private const val MAIN_SCREEN_FADE_IN_MS = 220
private const val READER_BACKDROP_FADE_IN_MS = 260
private const val READER_BACKDROP_FADE_OUT_MS = 180
private const val BLUR_BACKDROP_FADE_IN_MS = 240
private const val BLUR_BACKDROP_FADE_OUT_MS = 160

/**
 * 根据转场中的实时几何尺寸动态平滑插值圆角的自适应 Shape。
 * 在全屏大图尺寸（height >= 400dp）时输出纯正直角 Outline.Rectangle；
 * 随着缩减靠近卡片尺寸（height <= 180dp），圆角根据非线性加速曲线连续平滑演化为目标卡片圆角。
 */
class MorphingBookCoverShape(
    private val targetShape: RoundedCornerShape,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val heightDp = size.height / density.density
        val minHeightDp = 180f
        val maxHeightDp = 400f

        val fraction = ((heightDp - minHeightDp) / (maxHeightDp - minHeightDp)).coerceIn(0f, 1f)
        val shapeFactor = (1f - fraction) * (1f - fraction)

        if (shapeFactor <= 0.001f) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }

        val topStart = targetShape.topStart.toPx(size, density) * shapeFactor
        val topEnd = targetShape.topEnd.toPx(size, density) * shapeFactor
        val bottomEnd = targetShape.bottomEnd.toPx(size, density) * shapeFactor
        val bottomStart = targetShape.bottomStart.toPx(size, density) * shapeFactor

        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = CornerRadius(topStart),
                topRightCornerRadius = CornerRadius(topEnd),
                bottomRightCornerRadius = CornerRadius(bottomEnd),
                bottomLeftCornerRadius = CornerRadius(bottomStart),
            )
        )
    }
}

fun Shape.toMorphingShape(): Shape =
    if (this is RoundedCornerShape) MorphingBookCoverShape(this) else this

object BookCoverTransitionDefaults {
    /**
     * 封面卡片展开与收合的弹簧物理曲线。
     * dampingRatio = 0.90f (高阻尼平稳贴合，消除过冲抖动)
     * stiffness = 1800f (高响应轻快弹射，开书爆发起飞，退书临近卡片疾速吸入)
     */
    val StateSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 1800f,
        visibilityThreshold = EXPAND_VISIBILITY_THRESHOLD,
    )

    val NavBarSpring: FiniteAnimationSpec<Float> = spring(
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = EXPAND_VISIBILITY_THRESHOLD,
    )
}

/**
 * 封面展开与收合双端同步转场控制器：
 * 采用单一状态机在 vsync 帧循环内以 [TargetBasedAnimation] 协同推进几何与透明通道，
 * 支持冷进场首帧渲染对齐、任意时刻打断反转与手势速度继承。
 */
@Stable
class CoverTransitionController(
    private val scope: CoroutineScope,
    initialOpen: Boolean = false,
) {
    enum class Mode {
        IdleClosed,
        Opening,
        IdleOpen,
        PredictiveBack,
        Closing,
    }

    var mode: Mode by mutableStateOf(if (initialOpen) Mode.IdleOpen else Mode.IdleClosed)
        private set

    var expandProgress: Float by mutableFloatStateOf(if (initialOpen) 1f else 0f)
        private set
    var crossfadeProgress: Float by mutableFloatStateOf(if (initialOpen) 1f else 0f)
        private set
    var mainScreenAlpha: Float by mutableFloatStateOf(if (initialOpen) 0f else 1f)
        private set
    var navBarHideProgress: Float by mutableFloatStateOf(if (initialOpen) 1f else 0f)
        private set
    var readerBackdropAlpha: Float by mutableFloatStateOf(if (initialOpen) 1f else 0f)
        private set
    var coverBlurAlpha: Float by mutableFloatStateOf(if (initialOpen) 1f else 0f)
        private set

    val isActive: Boolean
        get() = mode == Mode.Opening || mode == Mode.PredictiveBack || mode == Mode.Closing

    private var expandVelocity = 0f
    private var navBarVelocity = 0f
    private var animationJob: Job? = null

    private var predictiveStartExpand = 1f
    private var predictiveStartCrossfade = 1f
    private var predictiveStartMainAlpha = 0f
    private var predictiveStartNavBarHide = 1f
    private var predictiveStartBackdrop = 1f
    private var predictiveStartBlur = 1f
    private var lastPredictiveProgress = 0f
    private var lastPredictiveTimeNanos = 0L

    fun startOpening(
        needsComposeSettle: Boolean,
        onFinished: () -> Unit = {},
    ) {
        cancelAnimationJob()
        mode = Mode.Opening
        launchTransitionJob(
            targetOpen = true,
            waitOneComposeFrame = needsComposeSettle,
        ) {
            mode = Mode.IdleOpen
            onFinished()
        }
    }

    fun startClosing(
        onFinished: () -> Unit = {},
    ) {
        cancelAnimationJob()
        mode = Mode.Closing
        launchTransitionJob(
            targetOpen = false,
            waitOneComposeFrame = false,
        ) {
            mode = Mode.IdleClosed
            onFinished()
        }
    }

    fun beginPredictiveBack() {
        cancelAnimationJob()
        mode = Mode.PredictiveBack
        predictiveStartExpand = expandProgress.coerceIn(0.05f, 1f)
        predictiveStartCrossfade = crossfadeProgress.coerceIn(0f, 1f)
        predictiveStartMainAlpha = mainScreenAlpha.coerceIn(0f, 1f)
        predictiveStartNavBarHide = navBarHideProgress.coerceIn(0f, 1f)
        predictiveStartBackdrop = readerBackdropAlpha.coerceIn(0f, 1f)
        predictiveStartBlur = coverBlurAlpha.coerceIn(0f, 1f)
        lastPredictiveProgress = 0f
        lastPredictiveTimeNanos = System.nanoTime()
    }

    fun updatePredictiveBack(progress: Float) {
        if (mode != Mode.PredictiveBack) return
        val clamped = progress.coerceIn(0f, 1f)
        val now = System.nanoTime()
        val dtSec = ((now - lastPredictiveTimeNanos) / 1_000_000_000f).coerceIn(0.004f, 0.1f)
        val nextExpand = (predictiveStartExpand * (1f - clamped)).coerceIn(0f, 1f)
        val nextNavBar = (predictiveStartNavBarHide * (1f - clamped)).coerceIn(0f, 1f)
        expandVelocity = ((nextExpand - expandProgress) / dtSec).coerceIn(-12f, 12f)
        navBarVelocity = ((nextNavBar - navBarHideProgress) / dtSec).coerceIn(-12f, 12f)
        lastPredictiveProgress = clamped
        lastPredictiveTimeNanos = now

        expandProgress = nextExpand
        crossfadeProgress = (predictiveStartCrossfade * (1f - clamped)).coerceIn(0f, 1f)
        mainScreenAlpha = lerp(predictiveStartMainAlpha, 1f, clamped)
        navBarHideProgress = nextNavBar
        readerBackdropAlpha = (predictiveStartBackdrop * (1f - clamped)).coerceIn(0f, 1f)
        coverBlurAlpha = (predictiveStartBlur * (1f - clamped)).coerceIn(0f, 1f)
    }

    fun commitPredictiveBack(onFinished: () -> Unit = {}) {
        startClosing(onFinished)
    }

    fun cancelPredictiveBack(onFinished: () -> Unit = {}) {
        startOpening(
            needsComposeSettle = false,
            onFinished = onFinished,
        )
    }

    fun snapOpen() {
        cancelAnimationJob()
        mode = Mode.IdleOpen
        applyOpenValues()
    }

    fun snapClosed() {
        cancelAnimationJob()
        mode = Mode.IdleClosed
        applyClosedValues()
    }

    fun cancel() {
        cancelAnimationJob()
        expandVelocity = 0f
        navBarVelocity = 0f
    }

    private fun cancelAnimationJob() {
        animationJob?.cancel()
        animationJob = null
    }

    private fun applyOpenValues() {
        expandProgress = 1f
        crossfadeProgress = 1f
        mainScreenAlpha = 0f
        navBarHideProgress = 1f
        readerBackdropAlpha = 1f
        coverBlurAlpha = 1f
        expandVelocity = 0f
        navBarVelocity = 0f
    }

    private fun applyClosedValues() {
        expandProgress = 0f
        crossfadeProgress = 0f
        mainScreenAlpha = 1f
        navBarHideProgress = 0f
        readerBackdropAlpha = 0f
        coverBlurAlpha = 0f
        expandVelocity = 0f
        navBarVelocity = 0f
    }

    private fun launchTransitionJob(
        targetOpen: Boolean,
        waitOneComposeFrame: Boolean,
        onSettled: () -> Unit,
    ) {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                if (waitOneComposeFrame) {
                    withFrameNanos { }
                }

                val targetExpand = if (targetOpen) 1f else 0f
                val targetCrossfade = if (targetOpen) 1f else 0f
                val targetMainAlpha = if (targetOpen) 0f else 1f
                val targetNavBar = if (targetOpen) 1f else 0f
                val targetBackdrop = if (targetOpen) 1f else 0f
                val targetBlur = if (targetOpen) 1f else 0f

                val expandAnim = TargetBasedAnimation(
                    animationSpec = BookCoverTransitionDefaults.StateSpring,
                    typeConverter = Float.VectorConverter,
                    initialValue = expandProgress,
                    targetValue = targetExpand,
                    initialVelocity = expandVelocity,
                )
                val navBarAnim = TargetBasedAnimation(
                    animationSpec = BookCoverTransitionDefaults.NavBarSpring,
                    typeConverter = Float.VectorConverter,
                    initialValue = navBarHideProgress,
                    targetValue = targetNavBar,
                    initialVelocity = navBarVelocity,
                )
                val crossfadeAnim = createScaledTween(
                    start = crossfadeProgress,
                    target = targetCrossfade,
                    baseDurationMs = COVER_CROSSFADE_DURATION_MS,
                    easing = FastOutSlowInEasing,
                )
                val mainAlphaAnim = createScaledTween(
                    start = mainScreenAlpha,
                    target = targetMainAlpha,
                    baseDurationMs = if (targetOpen) MAIN_SCREEN_FADE_OUT_MS else MAIN_SCREEN_FADE_IN_MS,
                    easing = if (targetOpen) FastOutLinearInEasing else FastOutSlowInEasing,
                )
                val backdropAnim = createScaledTween(
                    start = readerBackdropAlpha,
                    target = targetBackdrop,
                    baseDurationMs = if (targetOpen) READER_BACKDROP_FADE_IN_MS else READER_BACKDROP_FADE_OUT_MS,
                    easing = if (targetOpen) LinearOutSlowInEasing else FastOutLinearInEasing,
                )
                val blurAnim = createScaledTween(
                    start = coverBlurAlpha,
                    target = targetBlur,
                    baseDurationMs = if (targetOpen) BLUR_BACKDROP_FADE_IN_MS else BLUR_BACKDROP_FADE_OUT_MS,
                    easing = if (targetOpen) FastOutSlowInEasing else FastOutLinearInEasing,
                )

                var startTimeNanos = Long.MIN_VALUE
                while (true) {
                    val finished = withFrameNanos { frameTimeNanos ->
                        if (startTimeNanos == Long.MIN_VALUE) {
                            startTimeNanos = frameTimeNanos - COVER_FIRST_FRAME_STEP_NANOS
                        }
                        val playTimeNanos = (frameTimeNanos - startTimeNanos).coerceAtLeast(0L)

                        expandProgress = expandAnim.getValueFromNanos(playTimeNanos)
                        expandVelocity = expandAnim.getVelocityVectorFromNanos(playTimeNanos).value
                        navBarHideProgress = navBarAnim.getValueFromNanos(playTimeNanos).coerceIn(0f, 1f)
                        navBarVelocity = navBarAnim.getVelocityVectorFromNanos(playTimeNanos).value

                        crossfadeProgress = crossfadeAnim?.getValueFromNanos(playTimeNanos)?.coerceIn(0f, 1f) ?: targetCrossfade
                        mainScreenAlpha = mainAlphaAnim?.getValueFromNanos(playTimeNanos)?.coerceIn(0f, 1f) ?: targetMainAlpha
                        readerBackdropAlpha = backdropAnim?.getValueFromNanos(playTimeNanos)?.coerceIn(0f, 1f) ?: targetBackdrop
                        coverBlurAlpha = blurAnim?.getValueFromNanos(playTimeNanos)?.coerceIn(0f, 1f) ?: targetBlur

                        playTimeNanos >= expandAnim.durationNanos &&
                            playTimeNanos >= navBarAnim.durationNanos &&
                            (crossfadeAnim == null || playTimeNanos >= crossfadeAnim.durationNanos) &&
                            (mainAlphaAnim == null || playTimeNanos >= mainAlphaAnim.durationNanos) &&
                            (backdropAnim == null || playTimeNanos >= backdropAnim.durationNanos) &&
                            (blurAnim == null || playTimeNanos >= blurAnim.durationNanos)
                    }
                    if (finished) break
                }

                if (targetOpen) {
                    applyOpenValues()
                } else {
                    applyClosedValues()
                }
                onSettled()
            } finally {
                if (animationJob === self) {
                    animationJob = null
                }
            }
        }
        animationJob = job
        job.start()
    }

    private fun createScaledTween(
        start: Float,
        target: Float,
        baseDurationMs: Int,
        easing: Easing,
    ): TargetBasedAnimation<Float, *>? {
        val distance = abs(target - start).coerceIn(0f, 1f)
        if (distance <= 0.001f) return null
        val durationMs = (baseDurationMs * distance).roundToInt().coerceAtLeast(1)
        return TargetBasedAnimation(
            animationSpec = tween(durationMillis = durationMs, easing = easing),
            typeConverter = Float.VectorConverter,
            initialValue = start,
            targetValue = target,
        )
    }
}

@Composable
fun rememberCoverTransitionController(
    initialOpen: Boolean = false,
): CoverTransitionController {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        CoverTransitionController(
            scope = scope,
            initialOpen = initialOpen,
        )
    }
}

data class ActiveCoverTransition(
    val bookId: Long,
    val baseAlpha: Float,
    val hideSourceFace: Boolean,
)

internal class CoverAnchorEntry(
    val bookId: Long,
    var coordinates: LayoutCoordinates,
    var isVisibleProvider: () -> Boolean,
    var targetSizePx: IntSize? = null,
)

/**
 * 轻量书封舞台坐标注册表，仅在布局坐标变更与读写瞬间计算边界，避免列表滑动产生 Lookahead 或重组开销。
 */
@Stable
class CoverFlightCoordinator {
    var stageRootCoordinates: LayoutCoordinates? = null
    private val sourceAnchors = LinkedHashMap<Any, CoverAnchorEntry>()
    private var targetCoverAnchor: Pair<Long, LayoutCoordinates>? = null

    internal fun registerSourceAnchor(
        token: Any,
        bookId: Long,
        coordinates: LayoutCoordinates,
        isVisibleProvider: () -> Boolean,
        targetSizePx: IntSize? = null,
    ) {
        val existing = sourceAnchors[token]
        if (existing != null && existing.bookId == bookId) {
            existing.coordinates = coordinates
            existing.isVisibleProvider = isVisibleProvider
            existing.targetSizePx = targetSizePx
        } else {
            sourceAnchors[token] = CoverAnchorEntry(bookId, coordinates, isVisibleProvider, targetSizePx)
        }
    }

    internal fun unregisterSourceAnchor(token: Any) {
        sourceAnchors.remove(token)
    }

    fun registerTargetAnchor(bookId: Long, coordinates: LayoutCoordinates) {
        targetCoverAnchor = bookId to coordinates
    }

    fun unregisterTargetAnchor(bookId: Long, coordinates: LayoutCoordinates) {
        val current = targetCoverAnchor ?: return
        if (current.first == bookId && current.second === coordinates) {
            targetCoverAnchor = null
        }
    }

    fun resolveSourceRect(bookId: Long): Rect? {
        val root = stageRootCoordinates ?: return null
        if (!root.isAttached) return null
        var fallback: Rect? = null
        for (entry in sourceAnchors.values) {
            if (entry.bookId != bookId) continue
            val coords = entry.coordinates
            if (!coords.isAttached) continue
            val rect = root.localBoundingBoxOf(coords, clipBounds = false)
            if (rect.width <= 0f || rect.height <= 0f) continue
            if (entry.isVisibleProvider()) {
                return rect
            }
            if (fallback == null) {
                fallback = rect
            }
        }
        return fallback
    }

    fun resolveSourceTargetSizePx(bookId: Long): IntSize? {
        var fallback: IntSize? = null
        for (entry in sourceAnchors.values) {
            if (entry.bookId != bookId || !entry.coordinates.isAttached) continue
            if (entry.isVisibleProvider()) {
                return entry.targetSizePx
            }
            if (fallback == null) {
                fallback = entry.targetSizePx
            }
        }
        return fallback
    }

    fun resolveTargetRect(
        bookId: Long,
        stageSize: IntSize,
        aspectRatio: Float,
    ): Rect {
        val root = stageRootCoordinates
        val target = targetCoverAnchor
        if (root != null && root.isAttached && target != null && target.first == bookId && target.second.isAttached) {
            val rect = root.localBoundingBoxOf(target.second, clipBounds = false)
            if (rect.width > 0f && rect.height > 0f) {
                return rect
            }
        }
        return computeCenteredCoverRect(stageSize, aspectRatio)
    }
}

fun computeCenteredCoverRect(
    stageSize: IntSize,
    aspectRatio: Float,
): Rect {
    val containerW = stageSize.width.toFloat().coerceAtLeast(1f)
    val containerH = stageSize.height.toFloat().coerceAtLeast(1f)
    val safeRatio = aspectRatio.coerceAtLeast(0.1f)
    val containerRatio = containerW / containerH
    val targetW: Float
    val targetH: Float
    if (safeRatio > containerRatio) {
        targetW = containerW
        targetH = containerW / safeRatio
    } else {
        targetH = containerH
        targetW = containerH * safeRatio
    }
    val left = (containerW - targetW) / 2f
    val top = (containerH - targetH) / 2f
    return Rect(left, top, left + targetW, top + targetH)
}

val LocalCoverFlightCoordinator = staticCompositionLocalOf<CoverFlightCoordinator?> { null }
val LocalCoverAnchorVisibleProvider = compositionLocalOf<() -> Boolean> { { true } }
val LocalActiveCoverTransition = compositionLocalOf<ActiveCoverTransition?> { null }

fun Modifier.coverAnchor(
    bookId: Long?,
    targetSizePx: IntSize? = null,
): Modifier {
    if (bookId == null) return this
    return composed {
        val coordinator = LocalCoverFlightCoordinator.current ?: return@composed this
        val isVisibleProvider = LocalCoverAnchorVisibleProvider.current
        val token = remember { Any() }

        DisposableEffect(coordinator, bookId) {
            onDispose {
                coordinator.unregisterSourceAnchor(token)
            }
        }

        this.onGloballyPositioned { coords ->
            coordinator.registerSourceAnchor(token, bookId, coords, isVisibleProvider, targetSizePx)
        }
    }
}

@Composable
fun CoverFlightOverlay(
    bookId: Long,
    book: Book?,
    coverBitmap: ImageBitmap?,
    skeuomorphicCover: Boolean,
    coordinator: CoverFlightCoordinator,
    fallbackSourceRect: Rect?,
    fallbackSourceTargetSizePx: IntSize? = null,
    stageSize: IntSize,
    expandProgressProvider: () -> Float,
    crossfadeProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val coverAspectRatio = remember(coverBitmap) {
        coverBitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: BUNKOBON_ASPECT_RATIO
    }
    val baseShape = bookCoverShape(skeuomorphicCover)
    val morphingShape = remember(baseShape) { baseShape.toMorphingShape() }
    val sourceTargetSizePx = remember(coordinator, bookId, fallbackSourceTargetSizePx) {
        coordinator.resolveSourceTargetSizePx(bookId) ?: fallbackSourceTargetSizePx
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val progress = expandProgressProvider()
                    val targetRect = coordinator.resolveTargetRect(bookId, stageSize, coverAspectRatio)
                    val sourceRect = coordinator.resolveSourceRect(bookId)
                        ?: fallbackSourceRect
                        ?: targetRect.scaleAboutCenter(0.42f)

                    val left = lerp(sourceRect.left, targetRect.left, progress)
                    val top = lerp(sourceRect.top, targetRect.top, progress)
                    val right = lerp(sourceRect.right, targetRect.right, progress)
                    val bottom = lerp(sourceRect.bottom, targetRect.bottom, progress)

                    val widthPx = (right - left).roundToInt().coerceAtLeast(1)
                    val heightPx = (bottom - top).roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(left.roundToInt(), top.roundToInt())
                    }
                }
                .clip(morphingShape)
        ) {
            val crossfade = if (coverBitmap != null) crossfadeProgressProvider().coerceIn(0f, 1f) else 0f

            if (book != null && crossfade < 0.999f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - crossfade }
                ) {
                    BookCoverArtwork(
                        title = book.title,
                        bookId = bookId,
                        coverPath = book.coverPath,
                        shape = morphingShape,
                        showSpineLine = skeuomorphicCover,
                        targetSizePx = sourceTargetSizePx,
                        enforceAspectRatio = false,
                        crossfadeMillis = 0,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (coverBitmap != null && crossfade > 0.001f) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = book?.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = crossfade }
                )
            }

            if (book == null && coverBitmap == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
            }
        }
    }
}

private fun Rect.scaleAboutCenter(scale: Float): Rect {
    val halfW = width * scale / 2f
    val halfH = height * scale / 2f
    return Rect(
        left = center.x - halfW,
        top = center.y - halfH,
        right = center.x + halfW,
        bottom = center.y + halfH,
    )
}
