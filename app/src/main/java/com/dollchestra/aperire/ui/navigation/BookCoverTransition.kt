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
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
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

// region 1. Contracts, Locals & Defaults

internal object BookCoverTransitionDefaults {
    const val EXPAND_VISIBILITY_THRESHOLD = 0.001f
    const val COVER_CROSSFADE_DURATION_MS = 200
    const val MAIN_SCREEN_FADE_OUT_MS = 200
    const val MAIN_SCREEN_FADE_IN_MS = 220
    const val READER_BACKDROP_FADE_IN_MS = 260
    const val READER_BACKDROP_FADE_OUT_MS = 180
    const val BLUR_BACKDROP_FADE_IN_MS = 240
    const val BLUR_BACKDROP_FADE_OUT_MS = 160
    const val MORPH_MIN_HEIGHT_DP = 180f
    const val MORPH_MAX_HEIGHT_DP = 400f
    const val PREDICTIVE_MIN_START_EXPAND = 0.05f
    const val PREDICTIVE_DT_MIN_SEC = 0.004f
    const val PREDICTIVE_DT_MAX_SEC = 0.1f
    const val PREDICTIVE_MAX_VELOCITY = 12f
    const val FALLBACK_SOURCE_SCALE = 0.42f
    const val SOURCE_REVEAL_START_PROGRESS = 0.70f
    const val MIN_ASPECT_RATIO = 0.1f
    const val NANOS_PER_SECOND = 1_000_000_000f

    // 高阻尼（0.90）消除落位过冲，高刚度（1800）保证开书轻快起飞、退书临近卡片疾速吸入。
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
 * 封面飞书期间向书架/历史页卡片透传的延迟读取契约；
 * 仅在活跃书目变更时更新实例，动画帧进度下沉至 Draw/graphicsLayer 阶段读取，避免全树重组。
 */
@Stable
class ActiveCoverTransition(
    val bookId: Long,
    val baseAlphaProvider: () -> Float,
    val hideSourceFaceProvider: () -> Boolean,
)

val LocalCoverFlightCoordinator = staticCompositionLocalOf<CoverFlightCoordinator?> { null }
val LocalCoverAnchorVisibleProvider = compositionLocalOf<() -> Boolean> { { true } }
val LocalActiveCoverTransition = compositionLocalOf<ActiveCoverTransition?> { null }

fun Modifier.coverAnchor(
    bookId: Long?,
    targetSizePx: IntSize? = null,
): Modifier = if (bookId == null) {
    this
} else {
    this then CoverAnchorElement(bookId = bookId, targetSizePx = targetSizePx)
}

// endregion

// region 2. Cover Transition Controller

/**
 * 封面展开与收合双端同步转场控制器：
 * 在单次 vsync 循环内用 [TargetBasedAnimation] 协同推进几何与透明通道，支持冷进场首帧对齐、任意时刻打断反转与手势速度继承。
 */
@Stable
internal class CoverTransitionController(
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

    private var expandVelocity = 0f
    private var navBarVelocity = 0f
    private var animationJob: Job? = null

    private var predictiveStartExpand = 1f
    private var predictiveStartCrossfade = 1f
    private var predictiveStartMainAlpha = 0f
    private var predictiveStartNavBarHide = 1f
    private var predictiveStartBackdrop = 1f
    private var predictiveStartBlur = 1f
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
        predictiveStartExpand = expandProgress.coerceIn(BookCoverTransitionDefaults.PREDICTIVE_MIN_START_EXPAND, 1f)
        predictiveStartCrossfade = crossfadeProgress.coerceIn(0f, 1f)
        predictiveStartMainAlpha = mainScreenAlpha.coerceIn(0f, 1f)
        predictiveStartNavBarHide = navBarHideProgress.coerceIn(0f, 1f)
        predictiveStartBackdrop = readerBackdropAlpha.coerceIn(0f, 1f)
        predictiveStartBlur = coverBlurAlpha.coerceIn(0f, 1f)
        lastPredictiveTimeNanos = System.nanoTime()
    }

    fun updatePredictiveBack(progress: Float) {
        if (mode != Mode.PredictiveBack) return
        val clamped = progress.coerceIn(0f, 1f)
        val now = System.nanoTime()
        val dtSec = ((now - lastPredictiveTimeNanos) / BookCoverTransitionDefaults.NANOS_PER_SECOND).coerceIn(
            BookCoverTransitionDefaults.PREDICTIVE_DT_MIN_SEC,
            BookCoverTransitionDefaults.PREDICTIVE_DT_MAX_SEC,
        )
        val nextExpand = (predictiveStartExpand * (1f - clamped)).coerceIn(0f, 1f)
        val nextNavBar = (predictiveStartNavBarHide * (1f - clamped)).coerceIn(0f, 1f)
        val maxVel = BookCoverTransitionDefaults.PREDICTIVE_MAX_VELOCITY
        expandVelocity = ((nextExpand - expandProgress) / dtSec).coerceIn(-maxVel, maxVel)
        navBarVelocity = ((nextNavBar - navBarHideProgress) / dtSec).coerceIn(-maxVel, maxVel)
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
                    baseDurationMs = BookCoverTransitionDefaults.COVER_CROSSFADE_DURATION_MS,
                    easing = FastOutSlowInEasing,
                )
                val mainAlphaAnim = createScaledTween(
                    start = mainScreenAlpha,
                    target = targetMainAlpha,
                    baseDurationMs = if (targetOpen) {
                        BookCoverTransitionDefaults.MAIN_SCREEN_FADE_OUT_MS
                    } else {
                        BookCoverTransitionDefaults.MAIN_SCREEN_FADE_IN_MS
                    },
                    easing = if (targetOpen) FastOutLinearInEasing else FastOutSlowInEasing,
                )
                val backdropAnim = createScaledTween(
                    start = readerBackdropAlpha,
                    target = targetBackdrop,
                    baseDurationMs = if (targetOpen) {
                        BookCoverTransitionDefaults.READER_BACKDROP_FADE_IN_MS
                    } else {
                        BookCoverTransitionDefaults.READER_BACKDROP_FADE_OUT_MS
                    },
                    easing = if (targetOpen) LinearOutSlowInEasing else FastOutLinearInEasing,
                )
                val blurAnim = createScaledTween(
                    start = coverBlurAlpha,
                    target = targetBlur,
                    baseDurationMs = if (targetOpen) {
                        BookCoverTransitionDefaults.BLUR_BACKDROP_FADE_IN_MS
                    } else {
                        BookCoverTransitionDefaults.BLUR_BACKDROP_FADE_OUT_MS
                    },
                    easing = if (targetOpen) FastOutSlowInEasing else FastOutLinearInEasing,
                )

                var startTimeNanos = Long.MIN_VALUE
                while (true) {
                    val finished = withFrameNanos { frameTimeNanos ->
                        if (startTimeNanos == Long.MIN_VALUE) {
                            startTimeNanos = frameTimeNanos - FIRST_FRAME_STEP_NANOS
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
        if (distance <= BookCoverTransitionDefaults.EXPAND_VISIBILITY_THRESHOLD) return null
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
internal fun rememberCoverTransitionController(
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

// endregion

// region 3. Cover Flight Coordinator & Overlay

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

@Composable
internal fun CoverFlightOverlay(
    bookId: Long,
    book: Book?,
    coverBitmap: ImageBitmap?,
    skeuomorphicCover: Boolean,
    coordinator: CoverFlightCoordinator,
    fallbackSourceRect: Rect?,
    stageSize: IntSize,
    expandProgressProvider: () -> Float,
    crossfadeProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
    fallbackSourceTargetSizePx: IntSize? = null,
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
                        ?: targetRect.scaleCentered(BookCoverTransitionDefaults.FALLBACK_SOURCE_SCALE)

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
            if (book != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val crossfade = if (coverBitmap != null) {
                                crossfadeProgressProvider().coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            alpha = 1f - crossfade
                        }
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
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = book?.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = crossfadeProgressProvider().coerceIn(0f, 1f)
                        }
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

// endregion

// region 4. Anchor ModifierNode & Geometry Helpers

private data class CoverAnchorElement(
    val bookId: Long,
    val targetSizePx: IntSize?,
) : ModifierNodeElement<CoverAnchorNode>() {
    override fun create(): CoverAnchorNode = CoverAnchorNode(bookId, targetSizePx)

    override fun update(node: CoverAnchorNode) {
        node.update(bookId, targetSizePx)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "coverAnchor"
        properties["bookId"] = bookId
        properties["targetSizePx"] = targetSizePx
    }
}

private class CoverAnchorNode(
    private var bookId: Long,
    private var targetSizePx: IntSize?,
) : Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var registeredCoordinator: CoverFlightCoordinator? = null
    private var lastCoordinates: LayoutCoordinates? = null

    fun update(bookId: Long, targetSizePx: IntSize?) {
        if (this.bookId == bookId && this.targetSizePx == targetSizePx) return
        this.bookId = bookId
        this.targetSizePx = targetSizePx
        val coords = lastCoordinates
        if (isAttached && coords != null && coords.isAttached) {
            register(coords)
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        lastCoordinates = coordinates
        register(coordinates)
    }

    override fun onDetach() {
        registeredCoordinator?.unregisterSourceAnchor(this)
        registeredCoordinator = null
        lastCoordinates = null
    }

    private fun register(coordinates: LayoutCoordinates) {
        val coordinator = currentValueOf(LocalCoverFlightCoordinator)
        if (registeredCoordinator != null && registeredCoordinator !== coordinator) {
            registeredCoordinator?.unregisterSourceAnchor(this)
        }
        registeredCoordinator = coordinator
        if (coordinator != null) {
            val isVisibleProvider = currentValueOf(LocalCoverAnchorVisibleProvider)
            coordinator.registerSourceAnchor(this, bookId, coordinates, isVisibleProvider, targetSizePx)
        }
    }
}

internal fun computeCoverSourceBaseAlpha(expandProgress: Float): Float {
    val bookshelfProgress = (1f - expandProgress).coerceIn(0f, 1f)
    val start = BookCoverTransitionDefaults.SOURCE_REVEAL_START_PROGRESS
    if (bookshelfProgress <= start) return 0f
    val t = (bookshelfProgress - start) / (1f - start)
    return (t * t).coerceIn(0f, 1f)
}

/**
 * 随封面实时高度平滑插值圆角的自适应 Shape：全屏大图输出纯直角，缩回卡片高度时沿二次曲线恢复目标圆角。
 */
private class MorphingBookCoverShape(
    private val targetShape: RoundedCornerShape,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val heightDp = size.height / density.density
        val minHeightDp = BookCoverTransitionDefaults.MORPH_MIN_HEIGHT_DP
        val maxHeightDp = BookCoverTransitionDefaults.MORPH_MAX_HEIGHT_DP

        val fraction = ((heightDp - minHeightDp) / (maxHeightDp - minHeightDp)).coerceIn(0f, 1f)
        val shapeFactor = (1f - fraction) * (1f - fraction)

        if (shapeFactor <= BookCoverTransitionDefaults.EXPAND_VISIBILITY_THRESHOLD) {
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

private fun Shape.toMorphingShape(): Shape =
    if (this is RoundedCornerShape) MorphingBookCoverShape(this) else this

private fun computeCenteredCoverRect(
    stageSize: IntSize,
    aspectRatio: Float,
): Rect {
    val containerW = stageSize.width.toFloat().coerceAtLeast(1f)
    val containerH = stageSize.height.toFloat().coerceAtLeast(1f)
    val safeRatio = aspectRatio.coerceAtLeast(BookCoverTransitionDefaults.MIN_ASPECT_RATIO)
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

// endregion
