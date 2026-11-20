package com.dollchestra.aperire.ui.components.history

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentColors
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val TWO_PI = (PI * 2.0).toFloat()
internal const val RAD_TO_DEG = (180.0 / PI).toFloat()

private const val WRAP_VERTICAL_PADDING_DP = 180f
private const val WRAP_TOP_MARGIN_DP = 90f
private const val WRAP_HORIZONTAL_MARGIN_DP = 64f
private const val MIN_TUMBLE_SCALE_Y = 0.16f
private const val SAFE_ZONE_CENTER_ALPHA = 0.32f
private const val SAFE_ZONE_INNER_RADIUS = 0.18f
private const val SAFE_ZONE_OUTER_RADIUS = 0.82f

// region Layer 1: 公共 Composable 入口与时段主题映射

/**
 * 三层景深前景植物志氛围层（远景呼吸微尘、中景 3D 翻滚异形花瓣、近景光学散景）。
 * 仅在活跃态推进微风时间线，全部坐标与变换在 Draw 阶段基于缓存几何执行，零重组与零分配。
 */
@Composable
fun ForegroundBokehPetalOverlay(
    scrollParallaxPx: () -> Float,
    timeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Day,
    isAmbientActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = rememberBotanicalAtmospherePalette(timeOfDay)
    val ambientSecondsState = remember { mutableFloatStateOf(0f) }
    val turbulenceTracker = remember { ScrollTurbulenceTracker() }

    LaunchedEffect(isAmbientActive) {
        if (!isAmbientActive) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    ambientSecondsState.floatValue += dtSec
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                if (size.width <= 1f || size.height <= 1f) {
                    return@drawWithCache onDrawBehind {}
                }
                val scene = buildCachedAtmosphereScene(
                    width = size.width,
                    height = size.height,
                    density = density,
                    palette = palette,
                )

                onDrawBehind {
                    val scrollPx = scrollParallaxPx()
                    val ambientSec = ambientSecondsState.floatValue
                    val turbulence = turbulenceTracker.sample(ambientSec = ambientSec, scrollPx = scrollPx)

                    drawPollenLayer(
                        motes = scene.pollenMotes,
                        scene = scene,
                        ambientSec = ambientSec,
                        scrollPx = scrollPx,
                    )
                    drawTumblingPetalLayer(
                        petals = scene.tumblingPetals,
                        scene = scene,
                        ambientSec = ambientSec,
                        scrollPx = scrollPx,
                        turbulence = turbulence,
                    )
                    drawMacroBokehLayer(
                        bokehList = scene.macroBokeh,
                        scene = scene,
                        ambientSec = ambientSec,
                        scrollPx = scrollPx,
                    )
                }
            }
    )
}

internal fun ExpressiveAccentColors.timeOfDayPair(timeOfDay: ReadingTimeOfDay): ExpressiveAccentPair =
    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> amber
        ReadingTimeOfDay.Day -> teal
        ReadingTimeOfDay.Dusk -> coral
        ReadingTimeOfDay.Night -> purple
    }

@Composable
@ReadOnlyComposable
internal fun rememberTimeOfDayPair(timeOfDay: ReadingTimeOfDay): ExpressiveAccentPair =
    MaterialTheme.accentColors.timeOfDayPair(timeOfDay)

internal fun buildBlossomPath(
    path: Path,
    center: Offset,
    outerRadius: Float,
    petalCount: Int = 5,
    innerRadiusRatio: Float = 0.20f,
    rotationRad: Float = (-PI / 2.0).toFloat(),
) {
    path.reset()
    val innerRadius = outerRadius * innerRadiusRatio
    val step = TWO_PI / petalCount
    val halfSpread = step * 0.56f
    for (i in 0 until petalCount) {
        appendPetalContour(
            path = path,
            center = center,
            innerRadius = innerRadius,
            outerRadius = outerRadius,
            angleRad = rotationRad + i * step,
            halfSpreadRad = halfSpread,
        )
    }
}

// endregion

// region Layer 2: 时段氛围色板与规格定义

@Immutable
private data class BotanicalAtmospherePalette(
    val primaryPetal: Color,
    val secondaryPetal: Color,
    val accentPetal: Color,
    val veinHighlight: Color,
    val pollenCore: Color,
    val macroBokehPrimary: Color,
    val macroBokehSecondary: Color,
    val isDarkSurface: Boolean,
)

@Composable
private fun rememberBotanicalAtmospherePalette(
    timeOfDay: ReadingTimeOfDay,
): BotanicalAtmospherePalette {
    val accents = MaterialTheme.accentColors
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f

    return remember(timeOfDay, accents, colorScheme.primaryContainer, isDark) {
        val coral = accents[ExpressiveAccent.Coral]
        val amber = accents[ExpressiveAccent.Amber]
        val teal = accents[ExpressiveAccent.Teal]
        val purple = accents[ExpressiveAccent.Purple]

        fun liftForTheme(pair: ExpressiveAccentPair): Color =
            if (isDark) lerp(pair.container, pair.onContainer, 0.36f) else pair.container

        val (p1, p2, p3, pollen) = when (timeOfDay) {
            ReadingTimeOfDay.Dawn -> listOf(
                lerp(liftForTheme(coral), liftForTheme(amber), 0.32f),
                liftForTheme(amber),
                colorScheme.primaryContainer,
                lerp(amber.onContainer, Color.White, 0.45f),
            )
            ReadingTimeOfDay.Day -> listOf(
                liftForTheme(coral),
                lerp(liftForTheme(teal), liftForTheme(amber), 0.42f),
                colorScheme.primaryContainer,
                lerp(amber.container, Color.White, 0.65f),
            )
            ReadingTimeOfDay.Dusk -> listOf(
                liftForTheme(coral),
                lerp(liftForTheme(amber), coral.onContainer, 0.18f),
                lerp(liftForTheme(purple), liftForTheme(coral), 0.55f),
                lerp(amber.container, Color.White, 0.38f),
            )
            ReadingTimeOfDay.Night -> listOf(
                lerp(liftForTheme(purple), colorScheme.primaryContainer, 0.32f),
                lerp(liftForTheme(coral), liftForTheme(purple), 0.45f),
                liftForTheme(amber),
                lerp(amber.container, Color.White, 0.55f),
            )
        }

        BotanicalAtmospherePalette(
            primaryPetal = p1,
            secondaryPetal = p2,
            accentPetal = p3,
            veinHighlight = Color.White,
            pollenCore = pollen,
            macroBokehPrimary = p1,
            macroBokehSecondary = p2,
            isDarkSurface = isDark,
        )
    }
}

private enum class PetalShapeKind {
    NotchedSakura,
    SlenderWillow,
    BroadRose,
}

@Immutable
private data class PollenSpec(
    val xRatio: Float,
    val yRatio: Float,
    val radiusDp: Float,
    val fallSpeedDpPerSec: Float,
    val driftSpeedDpPerSec: Float,
    val parallaxFactor: Float,
    val pulseFreq: Float,
    val phase: Float,
)

@Immutable
private data class TumblingPetalSpec(
    val shape: PetalShapeKind,
    val xRatio: Float,
    val yRatio: Float,
    val radiusDp: Float,
    val fallSpeedDpPerSec: Float,
    val windDriftDpPerSec: Float,
    val parallaxFactor: Float,
    val swayDp: Float,
    val swayFreq: Float,
    val tumbleFreq: Float,
    val spinSpeedRad: Float,
    val baseAngleRad: Float,
    val phase: Float,
    val tintSlot: Int,
)

@Immutable
private data class MacroBokehSpec(
    val xRatio: Float,
    val yRatio: Float,
    val radiusDp: Float,
    val fallSpeedDpPerSec: Float,
    val parallaxFactor: Float,
    val swayDp: Float,
    val phase: Float,
    val useSecondaryTint: Boolean,
)

private val POLLEN_SPECS = listOf(
    PollenSpec(0.11f, 0.16f, 2.6f, 6.5f, 1.4f, 0.36f, 1.3f, 0.4f),
    PollenSpec(0.88f, 0.28f, 3.2f, 5.2f, -1.1f, 0.42f, 1.0f, 1.7f),
    PollenSpec(0.22f, 0.48f, 2.0f, 7.4f, 1.8f, 0.30f, 1.6f, 2.9f),
    PollenSpec(0.79f, 0.61f, 2.8f, 5.8f, 0.9f, 0.45f, 1.1f, 4.1f),
    PollenSpec(0.06f, 0.77f, 2.2f, 6.2f, 1.5f, 0.38f, 1.4f, 5.2f),
    PollenSpec(0.93f, 0.86f, 3.0f, 4.8f, -0.8f, 0.33f, 0.9f, 0.9f),
    PollenSpec(0.35f, 0.11f, 1.8f, 7.0f, 1.2f, 0.28f, 1.8f, 3.6f),
    PollenSpec(0.68f, 0.39f, 2.1f, 6.0f, -1.3f, 0.40f, 1.5f, 2.2f),
    PollenSpec(0.14f, 0.91f, 2.4f, 5.5f, 1.1f, 0.35f, 1.2f, 4.8f),
    PollenSpec(0.84f, 0.08f, 2.3f, 6.8f, -1.6f, 0.44f, 1.3f, 5.9f),
)

private val TUMBLING_PETAL_SPECS = listOf(
    TumblingPetalSpec(PetalShapeKind.NotchedSakura, 0.09f, 0.22f, 19f, 14f, 4.2f, 1.15f, 16f, 0.85f, 1.25f, 0.28f, -0.5f, 0.3f, 0),
    TumblingPetalSpec(PetalShapeKind.BroadRose, 0.91f, 0.38f, 22f, 11f, 3.1f, 1.28f, 18f, 0.72f, 1.05f, -0.22f, 2.1f, 1.8f, 1),
    TumblingPetalSpec(PetalShapeKind.SlenderWillow, 0.16f, 0.68f, 17f, 17f, 5.0f, 1.38f, 13f, 1.05f, 1.55f, 0.36f, 0.9f, 3.1f, 2),
    TumblingPetalSpec(PetalShapeKind.NotchedSakura, 0.85f, 0.82f, 18f, 13f, 3.6f, 1.22f, 15f, 0.92f, 1.32f, -0.30f, -1.9f, 4.4f, 0),
    TumblingPetalSpec(PetalShapeKind.SlenderWillow, 0.77f, 0.14f, 14f, 16f, 4.5f, 1.08f, 11f, 1.12f, 1.65f, 0.40f, 1.3f, 2.5f, 1),
    TumblingPetalSpec(PetalShapeKind.BroadRose, 0.05f, 0.50f, 15f, 12f, 3.8f, 1.32f, 14f, 0.80f, 1.18f, -0.26f, 0.4f, 5.6f, 2),
)

private val MACRO_BOKEH_SPECS = listOf(
    MacroBokehSpec(xRatio = -0.02f, yRatio = 0.30f, radiusDp = 58f, fallSpeedDpPerSec = 9f, parallaxFactor = 1.90f, swayDp = 10f, phase = 0.7f, useSecondaryTint = false),
    MacroBokehSpec(xRatio = 1.01f, yRatio = 0.72f, radiusDp = 74f, fallSpeedDpPerSec = 7f, parallaxFactor = 2.15f, swayDp = 12f, phase = 2.4f, useSecondaryTint = true),
    MacroBokehSpec(xRatio = 0.96f, yRatio = 0.14f, radiusDp = 48f, fallSpeedDpPerSec = 10f, parallaxFactor = 1.78f, swayDp = 8f, phase = 4.2f, useSecondaryTint = false),
)

// endregion

// region Layer 3: 缓存构建与 Draw 阶段物理渲染

private class CachedPollenMote(
    val spec: PollenSpec,
    val baseX: Float,
    val initialY: Float,
    val fallSpeedPx: Float,
    val driftSpeedPx: Float,
    val haloRadius: Float,
    val coreRadius: Float,
    val haloBrush: Brush,
    val coreColor: Color,
)

private class CachedTumblingPetal(
    val spec: TumblingPetalSpec,
    val baseX: Float,
    val initialY: Float,
    val fallSpeedPx: Float,
    val windDriftPx: Float,
    val swayPx: Float,
    val glowRadius: Float,
    val glowBrush: Brush,
    val petalBrush: Brush,
    val veinPath: Path,
    val veinStroke: Stroke,
    val veinColor: Color,
    val petalPath: Path,
)

private class CachedMacroBokeh(
    val spec: MacroBokehSpec,
    val baseX: Float,
    val initialY: Float,
    val fallSpeedPx: Float,
    val swayPx: Float,
    val radiusPx: Float,
    val fillBrush: Brush,
    val rimColor: Color,
    val rimStroke: Stroke,
)

private class CachedAtmosphereScene(
    val width: Float,
    val wrapWidth: Float,
    val wrapHeight: Float,
    val horizontalMarginPx: Float,
    val topMarginPx: Float,
    val pollenMotes: List<CachedPollenMote>,
    val tumblingPetals: List<CachedTumblingPetal>,
    val macroBokeh: List<CachedMacroBokeh>,
)

private class ScrollTurbulenceTracker {
    private var hasLastSample = false
    private var lastScrollPx = 0f
    private var lastAmbientSec = 0f
    private var smoothedVelocity = 0f

    fun sample(ambientSec: Float, scrollPx: Float): Float {
        if (!hasLastSample) {
            hasLastSample = true
            lastScrollPx = scrollPx
            lastAmbientSec = ambientSec
            return 0f
        }
        val dt = (ambientSec - lastAmbientSec).coerceAtLeast(0.008f)
        val scrollDelta = abs(scrollPx - lastScrollPx)
        val decay = exp(-dt * 4.5f)
        smoothedVelocity = (smoothedVelocity * decay + scrollDelta * 0.018f).coerceAtMost(2.2f)
        lastScrollPx = scrollPx
        lastAmbientSec = ambientSec
        return smoothedVelocity
    }
}

private fun buildCachedAtmosphereScene(
    width: Float,
    height: Float,
    density: Float,
    palette: BotanicalAtmospherePalette,
): CachedAtmosphereScene {
    val wrapHeight = height + WRAP_VERTICAL_PADDING_DP * density
    val horizontalMarginPx = WRAP_HORIZONTAL_MARGIN_DP * density
    val wrapWidth = width + horizontalMarginPx * 2f
    val topMarginPx = WRAP_TOP_MARGIN_DP * density

    val pollenMotes = POLLEN_SPECS.map { spec ->
        val coreRadius = spec.radiusDp * density
        val haloRadius = coreRadius * 3.4f
        CachedPollenMote(
            spec = spec,
            baseX = width * spec.xRatio,
            initialY = wrapHeight * spec.yRatio,
            fallSpeedPx = spec.fallSpeedDpPerSec * density,
            driftSpeedPx = spec.driftSpeedDpPerSec * density,
            haloRadius = haloRadius,
            coreRadius = coreRadius,
            haloBrush = Brush.radialGradient(
                colors = listOf(palette.pollenCore.copy(alpha = 0.34f), Color.Transparent),
                center = Offset.Zero,
                radius = haloRadius,
            ),
            coreColor = palette.pollenCore.copy(alpha = 0.72f),
        )
    }

    val baseAlphaBoost = if (palette.isDarkSurface) 1.20f else 1.0f
    val tumblingPetals = TUMBLING_PETAL_SPECS.map { spec ->
        val tint = when (spec.tintSlot) {
            0 -> palette.primaryPetal
            1 -> palette.secondaryPetal
            else -> palette.accentPetal
        }
        val radiusPx = spec.radiusDp * density
        val glowRadius = radiusPx * 1.38f
        val petalPath = Path()
        val veinPath = Path()
        buildThemedPetalGeometry(
            shape = spec.shape,
            petalPath = petalPath,
            veinPath = veinPath,
            radiusPx = radiusPx,
        )
        val tipTint = lerp(tint, Color.White, 0.36f)
        CachedTumblingPetal(
            spec = spec,
            baseX = width * spec.xRatio,
            initialY = wrapHeight * spec.yRatio,
            fallSpeedPx = spec.fallSpeedDpPerSec * density,
            windDriftPx = spec.windDriftDpPerSec * density,
            swayPx = spec.swayDp * density,
            glowRadius = glowRadius,
            glowBrush = Brush.radialGradient(
                colors = listOf(tint.copy(alpha = 0.11f * baseAlphaBoost), Color.Transparent),
                center = Offset.Zero,
                radius = glowRadius,
            ),
            petalBrush = Brush.linearGradient(
                colors = listOf(
                    tint.copy(alpha = (0.30f * baseAlphaBoost).coerceAtMost(0.44f)),
                    tipTint.copy(alpha = (0.14f * baseAlphaBoost).coerceAtMost(0.26f)),
                ),
                start = Offset.Zero,
                end = Offset(radiusPx, 0f),
            ),
            veinPath = veinPath,
            veinStroke = Stroke(width = 0.9f * density, cap = StrokeCap.Round),
            veinColor = palette.veinHighlight.copy(alpha = 0.20f),
            petalPath = petalPath,
        )
    }

    val macroBokeh = MACRO_BOKEH_SPECS.map { spec ->
        val tint = if (spec.useSecondaryTint) palette.macroBokehSecondary else palette.macroBokehPrimary
        val radiusPx = spec.radiusDp * density
        CachedMacroBokeh(
            spec = spec,
            baseX = width * spec.xRatio,
            initialY = wrapHeight * spec.yRatio,
            fallSpeedPx = spec.fallSpeedDpPerSec * density,
            swayPx = spec.swayDp * density,
            radiusPx = radiusPx,
            fillBrush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to tint.copy(alpha = 0.03f),
                    0.72f to tint.copy(alpha = 0.085f),
                    0.94f to tint.copy(alpha = 0.11f),
                    1.0f to Color.Transparent,
                ),
                center = Offset.Zero,
                radius = radiusPx,
            ),
            rimColor = lerp(tint, Color.White, 0.35f).copy(alpha = 0.09f),
            rimStroke = Stroke(width = 1.3f * density),
        )
    }

    return CachedAtmosphereScene(
        width = width,
        wrapWidth = wrapWidth,
        wrapHeight = wrapHeight,
        horizontalMarginPx = horizontalMarginPx,
        topMarginPx = topMarginPx,
        pollenMotes = pollenMotes,
        tumblingPetals = tumblingPetals,
        macroBokeh = macroBokeh,
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPollenLayer(
    motes: List<CachedPollenMote>,
    scene: CachedAtmosphereScene,
    ambientSec: Float,
    scrollPx: Float,
) {
    for (mote in motes) {
        val spec = mote.spec
        val y = wrapCoordinate(
            value = mote.initialY + ambientSec * mote.fallSpeedPx - scrollPx * spec.parallaxFactor,
            span = scene.wrapHeight,
        ) - scene.topMarginPx
        val x = wrapCoordinate(
            value = mote.baseX + ambientSec * mote.driftSpeedPx + sin(ambientSec * 0.6f + spec.phase) * 8f,
            span = scene.wrapWidth,
        ) - scene.horizontalMarginPx

        val pulse = 0.25f + 0.75f * (0.5f + 0.5f * sin(ambientSec * spec.pulseFreq + spec.phase))
        val zoneAlpha = computeReadingSafeZoneAlpha(x = x, width = scene.width)
        val finalAlpha = pulse * zoneAlpha

        withTransform({
            translate(left = x, top = y)
        }) {
            drawCircle(
                brush = mote.haloBrush,
                radius = mote.haloRadius,
                center = Offset.Zero,
                alpha = finalAlpha,
            )
            drawCircle(
                color = mote.coreColor,
                radius = mote.coreRadius,
                center = Offset.Zero,
                alpha = finalAlpha,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTumblingPetalLayer(
    petals: List<CachedTumblingPetal>,
    scene: CachedAtmosphereScene,
    ambientSec: Float,
    scrollPx: Float,
    turbulence: Float,
) {
    for (petal in petals) {
        val spec = petal.spec
        val y = wrapCoordinate(
            value = petal.initialY + ambientSec * petal.fallSpeedPx - scrollPx * spec.parallaxFactor,
            span = scene.wrapHeight,
        ) - scene.topMarginPx

        val swayPhase = ambientSec * spec.swayFreq + scrollPx * 0.0024f + spec.phase
        val swayOffset = sin(swayPhase) * petal.swayPx * (1f + turbulence * 0.35f)
        val x = wrapCoordinate(
            value = petal.baseX + ambientSec * petal.windDriftPx + swayOffset,
            span = scene.wrapWidth,
        ) - scene.horizontalMarginPx

        val tumblePhase = ambientSec * spec.tumbleFreq + scrollPx * 0.0032f + spec.phase
        val rawScaleY = cos(tumblePhase)
        val tumbleScaleY = if (abs(rawScaleY) < MIN_TUMBLE_SCALE_Y) {
            if (rawScaleY >= 0f) MIN_TUMBLE_SCALE_Y else -MIN_TUMBLE_SCALE_Y
        } else {
            rawScaleY
        }
        val angleRad = spec.baseAngleRad +
            ambientSec * spec.spinSpeedRad +
            cos(swayPhase * 0.75f) * 0.42f +
            turbulence * 0.35f

        val zoneAlpha = computeReadingSafeZoneAlpha(x = x, width = scene.width)

        withTransform({
            translate(left = x, top = y)
        }) {
            drawCircle(
                brush = petal.glowBrush,
                radius = petal.glowRadius,
                center = Offset.Zero,
                alpha = zoneAlpha,
            )
            rotate(degrees = angleRad * RAD_TO_DEG, pivot = Offset.Zero) {
                scale(scaleX = 1f, scaleY = tumbleScaleY, pivot = Offset.Zero) {
                    drawPath(path = petal.petalPath, brush = petal.petalBrush, alpha = zoneAlpha)
                    drawPath(
                        path = petal.veinPath,
                        color = petal.veinColor,
                        alpha = zoneAlpha * abs(tumbleScaleY),
                        style = petal.veinStroke,
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMacroBokehLayer(
    bokehList: List<CachedMacroBokeh>,
    scene: CachedAtmosphereScene,
    ambientSec: Float,
    scrollPx: Float,
) {
    for (bokeh in bokehList) {
        val spec = bokeh.spec
        val y = wrapCoordinate(
            value = bokeh.initialY + ambientSec * bokeh.fallSpeedPx - scrollPx * spec.parallaxFactor,
            span = scene.wrapHeight,
        ) - scene.topMarginPx
        val x = bokeh.baseX + sin(ambientSec * 0.45f + scrollPx * 0.0014f + spec.phase) * bokeh.swayPx

        withTransform({
            translate(left = x, top = y)
        }) {
            drawCircle(brush = bokeh.fillBrush, radius = bokeh.radiusPx, center = Offset.Zero)
            drawCircle(
                color = bokeh.rimColor,
                radius = bokeh.radiusPx * 0.94f,
                center = Offset.Zero,
                style = bokeh.rimStroke,
            )
        }
    }
}

// endregion

// region Layer 4: 数学工具与花瓣矢量轮廓

private fun wrapCoordinate(value: Float, span: Float): Float {
    val wrapped = value % span
    return if (wrapped < 0f) wrapped + span else wrapped
}

private fun computeReadingSafeZoneAlpha(x: Float, width: Float): Float {
    if (width <= 1f) return 1f
    val nx = (x / width).coerceIn(0f, 1f)
    val distFromCenter = abs(nx - 0.5f) * 2f
    val t = ((distFromCenter - SAFE_ZONE_INNER_RADIUS) / (SAFE_ZONE_OUTER_RADIUS - SAFE_ZONE_INNER_RADIUS))
        .coerceIn(0f, 1f)
    val smooth = t * t * (3f - 2f * t)
    return SAFE_ZONE_CENTER_ALPHA + (1f - SAFE_ZONE_CENTER_ALPHA) * smooth
}

private fun buildThemedPetalGeometry(
    shape: PetalShapeKind,
    petalPath: Path,
    veinPath: Path,
    radiusPx: Float,
) {
    petalPath.reset()
    veinPath.reset()

    when (shape) {
        PetalShapeKind.NotchedSakura -> {
            val w = radiusPx * 0.56f
            petalPath.moveTo(0f, 0f)
            petalPath.cubicTo(radiusPx * 0.25f, -w * 0.72f, radiusPx * 0.78f, -w * 0.88f, radiusPx * 0.96f, -w * 0.28f)
            petalPath.lineTo(radiusPx * 0.82f, 0f)
            petalPath.lineTo(radiusPx * 0.96f, w * 0.28f)
            petalPath.cubicTo(radiusPx * 0.78f, w * 0.88f, radiusPx * 0.25f, w * 0.72f, 0f, 0f)
            petalPath.close()

            veinPath.moveTo(radiusPx * 0.14f, 0f)
            veinPath.quadraticTo(radiusPx * 0.45f, -w * 0.08f, radiusPx * 0.72f, 0f)
        }
        PetalShapeKind.SlenderWillow -> {
            val w = radiusPx * 0.34f
            petalPath.moveTo(0f, 0f)
            petalPath.cubicTo(radiusPx * 0.28f, -w * 0.95f, radiusPx * 0.74f, -w * 0.65f, radiusPx, 0f)
            petalPath.cubicTo(radiusPx * 0.74f, w * 0.65f, radiusPx * 0.28f, w * 0.95f, 0f, 0f)
            petalPath.close()

            veinPath.moveTo(radiusPx * 0.12f, 0f)
            veinPath.quadraticTo(radiusPx * 0.50f, w * 0.06f, radiusPx * 0.86f, 0f)
        }
        PetalShapeKind.BroadRose -> {
            appendPetalContour(
                path = petalPath,
                center = Offset.Zero,
                innerRadius = 0f,
                outerRadius = radiusPx,
                angleRad = 0f,
                halfSpreadRad = 0.64f,
            )
            veinPath.moveTo(radiusPx * 0.15f, 0f)
            veinPath.quadraticTo(radiusPx * 0.48f, -radiusPx * 0.06f, radiusPx * 0.80f, 0f)
        }
    }
}

private fun appendPetalContour(
    path: Path,
    center: Offset,
    innerRadius: Float,
    outerRadius: Float,
    angleRad: Float,
    halfSpreadRad: Float,
) {
    val startX = center.x + innerRadius * cos(angleRad - halfSpreadRad * 0.44f)
    val startY = center.y + innerRadius * sin(angleRad - halfSpreadRad * 0.44f)
    val endX = center.x + innerRadius * cos(angleRad + halfSpreadRad * 0.44f)
    val endY = center.y + innerRadius * sin(angleRad + halfSpreadRad * 0.44f)

    val tipX = center.x + outerRadius * cos(angleRad)
    val tipY = center.y + outerRadius * sin(angleRad)

    val bellyRadius = innerRadius + (outerRadius - innerRadius) * 0.68f
    val c1X = center.x + bellyRadius * cos(angleRad - halfSpreadRad)
    val c1Y = center.y + bellyRadius * sin(angleRad - halfSpreadRad)
    val c2X = center.x + outerRadius * 0.96f * cos(angleRad - halfSpreadRad * 0.35f)
    val c2Y = center.y + outerRadius * 0.96f * sin(angleRad - halfSpreadRad * 0.35f)

    val c3X = center.x + outerRadius * 0.96f * cos(angleRad + halfSpreadRad * 0.35f)
    val c3Y = center.y + outerRadius * 0.96f * sin(angleRad + halfSpreadRad * 0.35f)
    val c4X = center.x + bellyRadius * cos(angleRad + halfSpreadRad)
    val c4Y = center.y + bellyRadius * sin(angleRad + halfSpreadRad)

    path.moveTo(startX, startY)
    path.cubicTo(c1X, c1Y, c2X, c2Y, tipX, tipY)
    path.cubicTo(c3X, c3Y, c4X, c4Y, endX, endY)
    path.close()
}

// endregion
