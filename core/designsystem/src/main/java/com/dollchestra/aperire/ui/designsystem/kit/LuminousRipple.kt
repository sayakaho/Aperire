package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val FADE_IN_DURATION_MS = 75
private const val HOLD_EXPAND_DURATION_MS = 380
private const val RELEASE_FINISH_SCALE_MS = 260
private const val RELEASE_FINISH_MIN_MS = 100
private const val RELEASE_FINISH_MAX_MS = 230
private const val RELEASE_FADE_OUT_MS = 220
private const val CANCEL_FADE_OUT_MS = 120
private const val STATE_LAYER_DURATION_MS = 140

private const val AMBIENT_PRESSED_ALPHA = 0.04f
private const val WAVE_BODY_ALPHA = 0.09f
private const val WAVE_CREST_BOOST_ALPHA = 0.10f
private const val HOVER_FOCUS_ALPHA = 0.06f
private const val CREST_ATTENUATION_START = 0.78f

private val InitialBloomMaxRadius = 14.dp
private val RingMinWidth = 28.dp
private val RingMaxWidth = 64.dp
private val CornerOvershoot = 24.dp

private val HoldExpandEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1.0f)
private val ReleaseFinishEasing = CubicBezierEasing(0.18f, 0.55f, 0.30f, 1.0f)
private val FadeOutEasing = CubicBezierEasing(0.30f, 0.0f, 0.80f, 1.0f)

@Composable
fun rememberLuminousRipple(
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.primary,
): IndicationNodeFactory {
    val latestColor by rememberUpdatedState(color)
    val latestShape by rememberUpdatedState(shape)
    return remember {
        LuminousRippleIndication(
            colorProducer = ColorProducer { latestColor },
            shapeProvider = { latestShape },
        )
    }
}

@Composable
internal fun rememberMorphingCornerShape(
    restShape: Shape,
    pressedShape: Shape,
    progress: State<Float>,
): Shape = remember(restShape, pressedShape, progress) {
    if (restShape == pressedShape || restShape !is CornerBasedShape || pressedShape !is CornerBasedShape) {
        restShape
    } else {
        MorphingCornerShape(
            start = restShape,
            end = pressedShape,
            progress = progress,
        )
    }
}

@Stable
internal class MorphingCornerShape(
    val start: CornerBasedShape,
    val end: CornerBasedShape,
    private val progress: State<Float>,
) : Shape {
    fun currentProgress(): Float = progress.value.coerceIn(0f, 1f)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val p = currentProgress()
        val ts: Float
        val te: Float
        val be: Float
        val bs: Float
        when {
            p <= 0.001f -> {
                ts = start.topStart.toPx(size, density)
                te = start.topEnd.toPx(size, density)
                be = start.bottomEnd.toPx(size, density)
                bs = start.bottomStart.toPx(size, density)
            }
            p >= 0.999f -> {
                ts = end.topStart.toPx(size, density)
                te = end.topEnd.toPx(size, density)
                be = end.bottomEnd.toPx(size, density)
                bs = end.bottomStart.toPx(size, density)
            }
            else -> {
                ts = lerp(start.topStart.toPx(size, density), end.topStart.toPx(size, density), p)
                te = lerp(start.topEnd.toPx(size, density), end.topEnd.toPx(size, density), p)
                be = lerp(start.bottomEnd.toPx(size, density), end.bottomEnd.toPx(size, density), p)
                bs = lerp(start.bottomStart.toPx(size, density), end.bottomStart.toPx(size, density), p)
            }
        }
        return createRoundedOutline(size, layoutDirection, ts, te, be, bs)
    }
}

internal class LuminousRippleOutlineCache {
    private var cachedSize = Size.Unspecified
    private var cachedLayoutDirection: LayoutDirection? = null
    private var cachedShape: Shape? = null
    private var cachedTopStartPx = Float.NaN
    private var cachedTopEndPx = Float.NaN
    private var cachedBottomEndPx = Float.NaN
    private var cachedBottomStartPx = Float.NaN
    private var cachedOutline: Outline? = null

    fun reset() {
        cachedOutline = null
        cachedShape = null
        cachedSize = Size.Unspecified
        cachedLayoutDirection = null
        cachedTopStartPx = Float.NaN
        cachedTopEndPx = Float.NaN
        cachedBottomEndPx = Float.NaN
        cachedBottomStartPx = Float.NaN
    }

    fun resolve(
        shape: Shape,
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
        onRoundedOutlineRebuilt: (Outline.Rounded) -> Unit = {},
    ): Outline {
        // 对 CornerBasedShape / MorphingCornerShape 在绘制期直接求值实时圆角半径，
        // 以订阅动态 CornerSize 中的动画 State，同时在 4 角未变时零分配复用 Outline 与 clipPath。
        val topStartPx: Float
        val topEndPx: Float
        val bottomEndPx: Float
        val bottomStartPx: Float
        val hasResolvedCorners: Boolean

        when (shape) {
            is MorphingCornerShape -> {
                val p = shape.currentProgress()
                when {
                    p <= 0.001f -> {
                        topStartPx = shape.start.topStart.toPx(size, density)
                        topEndPx = shape.start.topEnd.toPx(size, density)
                        bottomEndPx = shape.start.bottomEnd.toPx(size, density)
                        bottomStartPx = shape.start.bottomStart.toPx(size, density)
                    }
                    p >= 0.999f -> {
                        topStartPx = shape.end.topStart.toPx(size, density)
                        topEndPx = shape.end.topEnd.toPx(size, density)
                        bottomEndPx = shape.end.bottomEnd.toPx(size, density)
                        bottomStartPx = shape.end.bottomStart.toPx(size, density)
                    }
                    else -> {
                        topStartPx = lerp(shape.start.topStart.toPx(size, density), shape.end.topStart.toPx(size, density), p)
                        topEndPx = lerp(shape.start.topEnd.toPx(size, density), shape.end.topEnd.toPx(size, density), p)
                        bottomEndPx = lerp(shape.start.bottomEnd.toPx(size, density), shape.end.bottomEnd.toPx(size, density), p)
                        bottomStartPx = lerp(shape.start.bottomStart.toPx(size, density), shape.end.bottomStart.toPx(size, density), p)
                    }
                }
                hasResolvedCorners = true
            }
            is CornerBasedShape -> {
                topStartPx = shape.topStart.toPx(size, density)
                topEndPx = shape.topEnd.toPx(size, density)
                bottomEndPx = shape.bottomEnd.toPx(size, density)
                bottomStartPx = shape.bottomStart.toPx(size, density)
                hasResolvedCorners = true
            }
            else -> {
                topStartPx = Float.NaN
                topEndPx = Float.NaN
                bottomEndPx = Float.NaN
                bottomStartPx = Float.NaN
                hasResolvedCorners = false
            }
        }

        val existing = cachedOutline
        if (
            existing != null &&
            matchesBaseCache(size, layoutDirection, shape) &&
            matchesCachedCorners(hasResolvedCorners, topStartPx, topEndPx, bottomEndPx, bottomStartPx)
        ) {
            return existing
        }

        val outline = if (shape is MorphingCornerShape) {
            createRoundedOutline(size, layoutDirection, topStartPx, topEndPx, bottomEndPx, bottomStartPx)
        } else {
            shape.createOutline(size, layoutDirection, density)
        }
        if (outline is Outline.Rounded) {
            onRoundedOutlineRebuilt(outline)
        }
        cachedSize = size
        cachedLayoutDirection = layoutDirection
        cachedShape = shape
        cachedTopStartPx = topStartPx
        cachedTopEndPx = topEndPx
        cachedBottomEndPx = bottomEndPx
        cachedBottomStartPx = bottomStartPx
        cachedOutline = outline
        return outline
    }

    private fun matchesBaseCache(
        size: Size,
        layoutDirection: LayoutDirection,
        shape: Shape,
    ): Boolean = cachedSize == size && cachedLayoutDirection == layoutDirection && cachedShape == shape

    private fun matchesCachedCorners(
        hasResolvedCorners: Boolean,
        topStartPx: Float,
        topEndPx: Float,
        bottomEndPx: Float,
        bottomStartPx: Float,
    ): Boolean = if (hasResolvedCorners) {
        val topMatches = topStartPx == cachedTopStartPx && topEndPx == cachedTopEndPx
        val bottomMatches = bottomEndPx == cachedBottomEndPx && bottomStartPx == cachedBottomStartPx
        topMatches && bottomMatches
    } else {
        cachedTopStartPx.isNaN()
    }
}

private fun createRoundedOutline(
    size: Size,
    layoutDirection: LayoutDirection,
    topStart: Float,
    topEnd: Float,
    bottomEnd: Float,
    bottomStart: Float,
): Outline.Rounded {
    val isLtr = layoutDirection == LayoutDirection.Ltr
    return Outline.Rounded(
        RoundRect(
            rect = size.toRect(),
            topLeft = CornerRadius(if (isLtr) topStart else topEnd),
            topRight = CornerRadius(if (isLtr) topEnd else topStart),
            bottomRight = CornerRadius(if (isLtr) bottomEnd else bottomStart),
            bottomLeft = CornerRadius(if (isLtr) bottomStart else bottomEnd),
        )
    )
}

@Stable
private class LuminousRippleIndication(
    private val colorProducer: ColorProducer,
    private val shapeProvider: () -> Shape,
) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        LuminousRippleNode(
            interactionSource = interactionSource,
            colorProducer = colorProducer,
            shapeProvider = shapeProvider,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LuminousRippleIndication) return false
        return colorProducer == other.colorProducer && shapeProvider == other.shapeProvider
    }

    override fun hashCode(): Int {
        var result = colorProducer.hashCode()
        result = 31 * result + shapeProvider.hashCode()
        return result
    }
}

private class LuminousRippleNode(
    private val interactionSource: InteractionSource,
    private val colorProducer: ColorProducer,
    private val shapeProvider: () -> Shape,
) : Modifier.Node(), DrawModifierNode {

    private val activeRipples = ArrayList<RippleWave>(2)
    private val stateLayerAlpha = Animatable(0f)
    private val clipPath = Path()
    private val outlineCache = LuminousRippleOutlineCache()
    private val onRoundedOutlineRebuilt: (Outline.Rounded) -> Unit = { rounded ->
        clipPath.rewind()
        clipPath.addRoundRect(rounded.roundRect)
    }
    private var hoverCount = 0
    private var focusCount = 0
    private var resetStateLayerOnAttach = false

    override fun onAttach() {
        coroutineScope.launch {
            if (resetStateLayerOnAttach) {
                stateLayerAlpha.snapTo(0f)
                resetStateLayerOnAttach = false
            }
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> startWave(interaction)
                    is PressInteraction.Release -> finishWave(interaction.press, cancelled = false)
                    is PressInteraction.Cancel -> finishWave(interaction.press, cancelled = true)
                    is HoverInteraction.Enter -> {
                        hoverCount++
                        updateStateLayer()
                    }
                    is HoverInteraction.Exit -> {
                        hoverCount = (hoverCount - 1).coerceAtLeast(0)
                        updateStateLayer()
                    }
                    is FocusInteraction.Focus -> {
                        focusCount++
                        updateStateLayer()
                    }
                    is FocusInteraction.Unfocus -> {
                        focusCount = (focusCount - 1).coerceAtLeast(0)
                        updateStateLayer()
                    }
                }
            }
        }
    }

    override fun onDetach() {
        activeRipples.clear()
        hoverCount = 0
        focusCount = 0
        resetStateLayerOnAttach = true
        outlineCache.reset()
    }

    private fun startWave(press: PressInteraction.Press) {
        val wave = RippleWave(
            press = press,
            color = colorProducer(),
        )
        activeRipples.add(wave)
        invalidateDraw()

        coroutineScope.launch {
            try {
                val expandJob = launch {
                    wave.radiusProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = HOLD_EXPAND_DURATION_MS,
                            easing = HoldExpandEasing,
                        ),
                    )
                }

                val fadeInJob = launch {
                    wave.alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = FADE_IN_DURATION_MS,
                            easing = LinearEasing,
                        ),
                    )
                }

                val cancelled = wave.releaseSignal.await()
                if (cancelled) {
                    fadeInJob.cancel()
                    wave.alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = CANCEL_FADE_OUT_MS,
                            easing = LinearEasing,
                        ),
                    )
                    expandJob.cancel()
                } else {
                    val remaining = (1f - wave.radiusProgress.value).coerceIn(0f, 1f)
                    if (remaining > 0.01f) {
                        expandJob.cancel()
                        val finishMs = (remaining * RELEASE_FINISH_SCALE_MS)
                            .toInt()
                            .coerceIn(RELEASE_FINISH_MIN_MS, RELEASE_FINISH_MAX_MS)
                        wave.radiusProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = finishMs,
                                easing = ReleaseFinishEasing,
                            ),
                        )
                    } else {
                        expandJob.join()
                    }

                    fadeInJob.join()
                    wave.alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = RELEASE_FADE_OUT_MS,
                            easing = FadeOutEasing,
                        ),
                    )
                }
            } finally {
                activeRipples.remove(wave)
                if (isAttached) {
                    invalidateDraw()
                }
            }
        }
    }

    private fun finishWave(press: PressInteraction.Press, cancelled: Boolean) {
        for (i in activeRipples.lastIndex downTo 0) {
            val wave = activeRipples[i]
            if (wave.press === press) {
                wave.releaseSignal.complete(cancelled)
                break
            }
        }
    }

    private fun updateStateLayer() {
        val target = if (hoverCount > 0 || focusCount > 0) HOVER_FOCUS_ALPHA else 0f
        coroutineScope.launch {
            stateLayerAlpha.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = STATE_LAYER_DURATION_MS, easing = LinearEasing),
            )
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()

        val hoverAlpha = if (resetStateLayerOnAttach) 0f else stateLayerAlpha.value
        if (activeRipples.isEmpty() && hoverAlpha <= 0f) return

        val outline = outlineCache.resolve(
            shape = shapeProvider(),
            size = size,
            layoutDirection = layoutDirection,
            density = this,
            onRoundedOutlineRebuilt = onRoundedOutlineRebuilt,
        )
        drawWithinOutline(outline) {
            if (hoverAlpha > 0f) {
                drawRect(color = colorProducer().copy(alpha = hoverAlpha))
            }
            if (activeRipples.isNotEmpty()) {
                var maxWaveAlpha = 0f
                var ambientColor = colorProducer()
                for (i in activeRipples.indices) {
                    val wave = activeRipples[i]
                    val a = wave.alpha.value
                    if (a > maxWaveAlpha) {
                        maxWaveAlpha = a
                        ambientColor = wave.color
                    }
                }
                if (maxWaveAlpha > 0.001f) {
                    drawRect(color = ambientColor.copy(alpha = AMBIENT_PRESSED_ALPHA * maxWaveAlpha))
                }
                for (i in activeRipples.indices) {
                    drawWave(activeRipples[i])
                }
            }
        }
    }

    private inline fun DrawScope.drawWithinOutline(
        outline: Outline,
        block: DrawScope.() -> Unit,
    ) {
        when (outline) {
            is Outline.Rectangle -> clipRect(
                left = outline.rect.left,
                top = outline.rect.top,
                right = outline.rect.right,
                bottom = outline.rect.bottom,
                block = block,
            )

            is Outline.Rounded -> clipPath(clipPath, block = block)

            is Outline.Generic -> clipPath(outline.path, block = block)
        }
    }

    private fun DrawScope.drawWave(wave: RippleWave) {
        val alphaFactor = wave.alpha.value
        if (alphaFactor <= 0.001f) return

        val progress = wave.radiusProgress.value
        val origin = resolveOrigin(wave.press.pressPosition, size)
        val maxCornerDistance = maxCornerDistance(origin, size)
        val ringMinPx = RingMinWidth.toPx()
        val ringMaxPx = RingMaxWidth.toPx()

        val startRadius = min(size.height * 0.20f, InitialBloomMaxRadius.toPx()).coerceAtLeast(1f)
        val targetRadius = maxCornerDistance + CornerOvershoot.toPx()
        val currentRadius = startRadius + (targetRadius - startRadius) * progress
        if (currentRadius <= 0.5f) return

        val ringWidth = (currentRadius * 0.34f).coerceIn(ringMinPx, ringMaxPx)
        val ringInnerStop = ((currentRadius - ringWidth) / currentRadius).coerceIn(0f, 0.92f)
        val ringPeakStop = ((currentRadius - ringWidth * 0.26f) / currentRadius).coerceIn(ringInnerStop, 0.96f)
        val ringShoulderStop = ((currentRadius - ringWidth * 0.08f) / currentRadius).coerceIn(ringPeakStop, 0.99f)

        // 波前逼近远端边界时自然衰减融入按压底色，避免在角隅处生硬定格
        val tailRatio = ((progress - CREST_ATTENUATION_START) / (1f - CREST_ATTENUATION_START)).coerceIn(0f, 1f)
        val crestBoost = WAVE_CREST_BOOST_ALPHA * (1f - tailRatio * 0.65f)

        val bodyAlpha = WAVE_BODY_ALPHA * alphaFactor
        val crestAlpha = (WAVE_BODY_ALPHA + crestBoost) * alphaFactor
        val shoulderAlpha = crestAlpha * 0.48f

        val brush = Brush.radialGradient(
            0f to wave.color.copy(alpha = bodyAlpha),
            ringInnerStop to wave.color.copy(alpha = bodyAlpha),
            ringPeakStop to wave.color.copy(alpha = crestAlpha),
            ringShoulderStop to wave.color.copy(alpha = shoulderAlpha),
            1f to Color.Transparent,
            center = origin,
            radius = currentRadius,
        )
        drawCircle(
            brush = brush,
            radius = currentRadius,
            center = origin,
        )
    }
}

private class RippleWave(
    val press: PressInteraction.Press,
    val color: Color,
) {
    val radiusProgress = Animatable(0f)
    val alpha = Animatable(0f)
    val releaseSignal = CompletableDeferred<Boolean>()
}

private fun resolveOrigin(raw: Offset, size: Size): Offset {
    if (raw.isUnspecified) return Offset(size.width * 0.5f, size.height * 0.5f)
    return Offset(
        x = raw.x.coerceIn(0f, size.width),
        y = raw.y.coerceIn(0f, size.height),
    )
}

private fun maxCornerDistance(origin: Offset, size: Size): Float {
    val dx = max(origin.x, size.width - origin.x)
    val dy = max(origin.y, size.height - origin.y)
    return hypot(dx, dy)
}
