package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// region 1. 入口与主布局

enum class EmptyStateDecoration {
    Sparkles,
    Reading,
    Radar,
    Stacked
}

@Composable
fun ExpressiveEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
    decoration: EmptyStateDecoration = EmptyStateDecoration.Sparkles,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(32.dp)
    ) {
        if (icon != null) {
            EmptyStateHero(
                icon = icon,
                decoration = decoration,
            )
            Spacer(modifier = Modifier.height(18.dp))
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        if (action != null) {
            Spacer(modifier = Modifier.height(18.dp))
            action()
        }
    }
}

// endregion

// region 2. Hero 动效与绘制宿主

@Composable
private fun EmptyStateHero(
    icon: ImageVector,
    decoration: EmptyStateDecoration,
) {
    val isInspection = LocalInspectionMode.current
    val coroutineScope = rememberCoroutineScope()

    val enterProgress = remember { Animatable(if (isInspection) 1f else 0f) }
    val burstProgress = remember { Animatable(if (isInspection) 1f else 0f) }
    val bounceScale = remember { Animatable(1f) }
    val iconKickAngle = remember { Animatable(0f) }
    val shockwavePush = remember { Animatable(0f) }
    val clickImpulse = remember { Animatable(0f) }
    var bounceJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) {
        if (!isInspection) {
            launch {
                enterProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = MotionTokens.bouncyInteractive()
                )
            }
            delay(40.milliseconds)
            launch {
                burstProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = MotionTokens.bouncyInteractive()
                )
            }
        }
    }

    val triggerBounce = remember(coroutineScope, isInspection) {
        {
            if (!isInspection) {
                bounceJob?.cancel()
                bounceJob = coroutineScope.launch {
                    launch {
                        bounceScale.animateTo(0.92f, tween(durationMillis = 70, easing = EaseOutQuad))
                        bounceScale.animateTo(1f, MotionTokens.bouncyInteractive())
                    }
                    launch {
                        iconKickAngle.animateTo(12f, tween(durationMillis = 50, easing = EaseOutQuad))
                        iconKickAngle.animateTo(0f, MotionTokens.snappyToggle())
                    }
                    launch {
                        shockwavePush.animateTo(7f, tween(durationMillis = 70, easing = EaseOutQuad))
                        shockwavePush.animateTo(0f, MotionTokens.bouncyInteractive())
                    }
                    launch {
                        clickImpulse.snapTo(1f)
                        clickImpulse.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 650, easing = EaseOutQuad)
                        )
                    }
                }
            }
        }
    }

    val ambientTransition = rememberInfiniteTransition(label = "EmptyStateAmbient")

    val needsRise = decoration == EmptyStateDecoration.Reading
    val needsRadar = decoration == EmptyStateDecoration.Radar
    val needsSine = decoration != EmptyStateDecoration.Radar
    val needsSpin = decoration == EmptyStateDecoration.Sparkles || decoration == EmptyStateDecoration.Reading

    val riseLoopState = if (isInspection || !needsRise) {
        remember { mutableFloatStateOf(0.4f) }
    } else {
        ambientTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "riseLoop"
        )
    }

    val radarLoopState = if (isInspection || !needsRadar) {
        remember { mutableFloatStateOf(0.45f) }
    } else {
        ambientTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "radarLoop"
        )
    }

    val sinePhaseState = if (isInspection || !needsSine) {
        remember { mutableFloatStateOf(0f) }
    } else {
        ambientTransition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sinePhase"
        )
    }

    val slowSpinAngleState = if (isInspection || !needsSpin) {
        remember { mutableFloatStateOf(0f) }
    } else {
        ambientTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "slowSpinAngle"
        )
    }

    val colors = MaterialTheme.colorScheme
    val palette = remember(colors) {
        DecorPalette(
            primary = colors.primary,
            secondary = colors.secondary,
            tertiary = colors.tertiary,
            primaryContainer = colors.primaryContainer,
            tertiaryContainer = colors.tertiaryContainer,
            onPrimaryContainer = colors.onPrimaryContainer,
            surface = colors.surface
        )
    }
    val heroColor = colors.secondaryContainer
    val heroShape = heroShapeFor(decoration)
    val reusableFrame = remember { DecorFrame() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(124.dp)
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val d = 1.dp.toPx()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val cache = DecorDrawCache(
                        center = center,
                        d = d,
                        palette = palette,
                        decoration = decoration,
                    )
                    onDrawBehind {
                        val enter = enterProgress.value
                        val frame = reusableFrame.update(
                            scale = enter.coerceAtLeast(0f),
                            alpha = ((enter - 0.2f) / 0.8f).coerceIn(0f, 1f),
                            burst = burstProgress.value,
                            push = shockwavePush.value * d,
                            sine = sinePhaseState.value,
                            spin = slowSpinAngleState.value,
                            riseLoop = riseLoopState.value,
                            radarLoop = radarLoopState.value,
                            impulse = clickImpulse.value
                        )
                        when (decoration) {
                            EmptyStateDecoration.Sparkles -> drawSparklesDecoration(palette, frame, cache)
                            EmptyStateDecoration.Reading -> drawReadingDecoration(palette, frame, cache)
                            EmptyStateDecoration.Radar -> drawRadarDecoration(palette, frame, cache)
                            EmptyStateDecoration.Stacked -> drawStackedDecoration(palette, frame, cache)
                        }
                    }
                }
        )

        Surface(
            shape = heroShape,
            color = heroColor,
            modifier = Modifier
                .size(80.dp)
                .graphicsLayer {
                    val enter = enterProgress.value
                    val base = 0.6f + 0.4f * enter
                    val currentScale = base * bounceScale.value
                    scaleX = currentScale
                    scaleY = currentScale
                    alpha = enter.coerceIn(0f, 1f)
                    translationY = sinePhaseState.value * 1.5.dp.toPx()
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = triggerBounce
                )
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            rotationZ = iconKickAngle.value
                        },
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

private class DecorPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val primaryContainer: Color,
    val tertiaryContainer: Color,
    val onPrimaryContainer: Color,
    val surface: Color
)

private class DecorDrawCache(
    val center: Offset,
    val d: Float,
    palette: DecorPalette,
    decoration: EmptyStateDecoration,
) {
    val scratchPath = Path()
    val haloRadiusPx: Float = when (decoration) {
        EmptyStateDecoration.Stacked -> 46f * d
        else -> 60f * d
    }
    val haloBrush: Brush? = if (decoration == EmptyStateDecoration.Sparkles) {
        null
    } else {
        Brush.radialGradient(
            colors = listOf(palette.primaryContainer.copy(alpha = 0.75f), palette.primaryContainer.copy(alpha = 0f)),
            center = center,
            radius = haloRadiusPx
        )
    }
    val radarSweepBrush: Brush? = if (decoration == EmptyStateDecoration.Radar) {
        Brush.sweepGradient(
            0f to palette.primary.copy(alpha = 0f),
            0.78f to palette.primary.copy(alpha = 0f),
            1f to palette.primary.copy(alpha = 0.34f),
            center = center
        )
    } else {
        null
    }
    val stroke09dp = Stroke(width = 0.9f * d)
    val stroke10dp = Stroke(width = 1f * d)
    val stroke11dpRound = Stroke(width = 1.1f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val stroke16dp = Stroke(width = 1.6f * d)
    val clockFullScaleDashStroke: Stroke? = if (decoration == EmptyStateDecoration.Reading) {
        Stroke(
            width = 0.9f * d,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * d, 3f * d))
        )
    } else {
        null
    }
}

private class DecorFrame(
    var scale: Float = 0f,
    var alpha: Float = 0f,
    var burst: Float = 0f,
    var push: Float = 0f,
    var sine: Float = 0f,
    var spin: Float = 0f,
    var riseLoop: Float = 0f,
    var radarLoop: Float = 0f,
    var impulse: Float = 0f
) {
    fun update(
        scale: Float,
        alpha: Float,
        burst: Float,
        push: Float,
        sine: Float,
        spin: Float,
        riseLoop: Float,
        radarLoop: Float,
        impulse: Float
    ): DecorFrame {
        this.scale = scale
        this.alpha = alpha
        this.burst = burst
        this.push = push
        this.sine = sine
        this.spin = spin
        this.riseLoop = riseLoop
        this.radarLoop = radarLoop
        this.impulse = impulse
        return this
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun heroShapeFor(decoration: EmptyStateDecoration): Shape = when (decoration) {
    EmptyStateDecoration.Sparkles -> MaterialShapes.Sunny.toShape()
    EmptyStateDecoration.Reading -> MaterialShapes.Arch.toShape()
    EmptyStateDecoration.Radar -> MaterialShapes.Circle.toShape()
    EmptyStateDecoration.Stacked -> CardShape
}

// endregion

// region 3. 装饰几何与粒子绘制

private val DEG_TO_RAD = (PI / 180.0).toFloat()
private val TWO_PI = (2.0 * PI).toFloat()
private val SupernovaSparkAngles = floatArrayOf(20f, 80f, 140f, 200f, 260f, 320f)

private class FallingPage(
    val phase: Float,
    val lane: Float,
    val top: Float,
    val bottom: Float,
    val widthDp: Float,
    val heightDp: Float,
    val useTertiary: Boolean
)

private val ReadingPages = listOf(
    FallingPage(0f, 0.87f, 0.24f, 0.92f, 12f, 16f, true),
    FallingPage(0.5f, 0.13f, 0.34f, 0.92f, 10f, 13f, false)
)

private fun stagger(burst: Float, index: Int): Float {
    val delay = index.coerceAtMost(6) * 0.07f
    return ((burst - delay) / (1f - delay)).coerceAtLeast(0f)
}

private fun twinkle(spinDeg: Float, cycles: Int, offsetDeg: Float): Float =
    0.5f + 0.5f * sin((spinDeg * cycles + offsetDeg) * DEG_TO_RAD)

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}

private fun particlePos(
    boxCenter: Offset,
    targetPos: Offset,
    burst: Float,
    shockwavePush: Float
): Offset {
    val dir = targetPos - boxCenter
    val dist = dir.getDistance()
    val norm = if (dist > 0.001f) dir / dist else Offset.Zero
    return boxCenter + dir * (0.25f + 0.75f * burst) + norm * shockwavePush
}

private fun DrawScope.drawCachedHalo(cache: DecorDrawCache, scaleFactor: Float, alpha: Float) {
    val brush = cache.haloBrush ?: return
    if (scaleFactor <= 0f || alpha <= 0f) return
    scale(scaleFactor, pivot = cache.center) {
        drawCircle(
            brush = brush,
            radius = cache.haloRadiusPx,
            center = cache.center,
            alpha = alpha.coerceIn(0f, 1f)
        )
    }
}

private fun DrawScope.drawSparkle(
    center: Offset,
    radius: Float,
    rotationDeg: Float,
    color: Color,
    path: Path
) {
    if (radius <= 0.5f) return
    rotate(rotationDeg, pivot = center) {
        val updated = updateSparklePath(path, center.x, center.y, radius)
        drawPath(updated, color = color)
        drawPath(updated, color = color, style = Stroke(width = radius * 0.18f, join = StrokeJoin.Round))
    }
}

private fun updateSparklePath(path: Path, cx: Float, cy: Float, radius: Float): Path {
    val k = radius * 0.16f
    path.rewind()
    path.moveTo(cx, cy - radius)
    path.quadraticTo(cx + k, cy - k, cx + radius, cy)
    path.quadraticTo(cx + k, cy + k, cx, cy + radius)
    path.quadraticTo(cx - k, cy + k, cx - radius, cy)
    path.quadraticTo(cx - k, cy - k, cx, cy - radius)
    path.close()
    return path
}

private fun DrawScope.drawSparklesDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = cache.d
    val w = size.width
    val h = size.height
    val center = cache.center

    fun star(
        index: Int, fx: Float, fy: Float, radiusDp: Float, color: Color,
        rotation: Float, cycles: Int, phase: Float, drift: Float
    ) {
        val b = stagger(f.burst, index)
        val pos = particlePos(center, Offset(w * fx, h * fy + f.sine * 2f * d * drift), b, f.push)
        val pulse = twinkle(f.spin, cycles, phase)
        val r = radiusDp * d * (0.78f + 0.22f * pulse) * f.scale * b.coerceAtMost(1.2f)
        drawSparkle(pos, r, rotation + f.impulse * 120f, color.copy(alpha = (0.8f + 0.2f * pulse) * f.alpha), cache.scratchPath)
    }

    star(0, 0.86f, 0.15f, 13f, p.tertiary, f.spin * 0.5f, 4, 0f, 1f)
    star(1, 0.14f, 0.80f, 8.5f, p.primary, -f.spin * 0.8f, 5, 120f, -1f)
    star(2, 0.17f, 0.21f, 5f, p.secondary, f.spin, 6, 240f, 0.6f)

    if (f.impulse > 0.01f) {
        val st = 1f - f.impulse
        val burstDist = (36f + 18f * easeOutCubic(st)) * d * f.scale
        val sparkR = (2.2f * (1f - st * 0.5f)) * d * f.scale
        val sparkAlpha = (1f - st * st) * f.alpha * 0.95f
        for (i in SupernovaSparkAngles.indices) {
            val angRad = (SupernovaSparkAngles[i] + st * 15f) * DEG_TO_RAD
            val sparkPos = center + Offset(cos(angRad) * burstDist, sin(angRad) * burstDist)
            val sparkColor = if (i % 2 == 0) p.tertiary else p.primary
            if (i % 2 == 0) {
                drawSparkle(sparkPos, sparkR, st * 90f + i * 30f, sparkColor.copy(alpha = sparkAlpha), cache.scratchPath)
            } else {
                drawCircle(color = sparkColor.copy(alpha = sparkAlpha), radius = sparkR * 0.65f, center = sparkPos)
            }
        }
    }

    val crossB = stagger(f.burst, 3)
    val crossPos = particlePos(center, Offset(w * 0.90f, h * 0.74f), crossB, f.push)
    val crossPulse = twinkle(f.spin, 3, 60f)
    val crossS = f.scale * crossB.coerceAtMost(1.2f)
    val crossArm = (3.2f + 0.8f * crossPulse) * d * crossS
    val crossAlpha = (0.65f + 0.35f * crossPulse) * f.alpha

    rotate(f.spin * 1.2f + 15f, pivot = crossPos) {
        drawLine(
            color = p.tertiary.copy(alpha = crossAlpha),
            start = Offset(crossPos.x - crossArm, crossPos.y),
            end = Offset(crossPos.x + crossArm, crossPos.y),
            strokeWidth = 1.1f * d,
            cap = StrokeCap.Round
        )
        drawLine(
            color = p.tertiary.copy(alpha = crossAlpha),
            start = Offset(crossPos.x, crossPos.y - crossArm),
            end = Offset(crossPos.x, crossPos.y + crossArm),
            strokeWidth = 1.1f * d,
            cap = StrokeCap.Round
        )
    }

    val twinB = stagger(f.burst, 4)
    val twinPos = particlePos(center, Offset(w * 0.08f, h * 0.50f), twinB, f.push)
    val twinPulse = twinkle(f.spin, 7, 200f)
    val twinS = f.scale * twinB.coerceAtMost(1.2f)

    val star1Pos = twinPos + Offset(1.5f * d * twinS, -1.8f * d * twinS)
    val star1R = (2.2f + 0.6f * twinPulse) * d * twinS
    drawSparkle(
        center = star1Pos,
        radius = star1R,
        rotationDeg = -f.spin * 0.8f,
        color = p.primary.copy(alpha = (0.75f + 0.25f * twinPulse) * f.alpha),
        path = cache.scratchPath
    )

    val star2Pos = twinPos + Offset(-2.2f * d * twinS, 2.5f * d * twinS)
    val star2R = 1.2f * d * twinS * (0.8f + 0.4f * twinPulse)
    drawCircle(
        color = p.tertiary.copy(alpha = (0.60f + 0.35f * twinPulse) * f.alpha),
        radius = star2R,
        center = star2Pos
    )
}

private fun DrawScope.drawReadingDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = cache.d
    val w = size.width
    val h = size.height
    val center = cache.center

    drawCachedHalo(cache, f.scale, f.alpha)

    ReadingPages.forEachIndexed { i, page ->
        val t = (f.riseLoop + page.phase) % 1f
        val life = when {
            t < 0.15f -> t / 0.15f
            t > 0.78f -> (1f - t) / 0.22f
            else -> 1f
        }
        val swing = (t * 1.5f + page.phase) * TWO_PI
        val pageFlutter = sin((1f - f.impulse) * PI.toFloat() * 2.5f) * f.impulse
        val sway = (sin(swing) * 5f + pageFlutter * 8f) * d
        val tilt = sin(swing + 0.8f) * 26f + pageFlutter * 16f
        val flip = 0.4f + 0.6f * abs(cos(t * 3f * PI.toFloat() + page.phase * PI.toFloat()))

        val b = stagger(f.burst, i)
        val target = Offset(w * page.lane + sway, h * (page.top + (page.bottom - page.top) * t))
        val pos = particlePos(center, target, b, f.push)
        val s = f.scale * b.coerceAtMost(1.2f)
        val pw = page.widthDp * d * s * flip
        val ph = page.heightDp * d * s
        val a = life * f.alpha
        val color = if (page.useTertiary) p.tertiary else p.primary

        if (a > 0.02f && pw > 0.5f) {
            rotate(tilt, pivot = pos) {
                drawRoundRect(
                    color = color.copy(alpha = 0.9f * a),
                    topLeft = Offset(pos.x - pw / 2, pos.y - ph / 2),
                    size = Size(pw, ph),
                    cornerRadius = CornerRadius(2.5f * d)
                )
                val lineW = pw * 0.55f
                for (k in 0..1) {
                    drawRoundRect(
                        color = p.surface.copy(alpha = 0.85f * a * flip),
                        topLeft = Offset(pos.x - lineW / 2, pos.y - ph * 0.18f + k * ph * 0.24f),
                        size = Size(lineW, 1.3f * d * s),
                        cornerRadius = CornerRadius(0.65f * d)
                    )
                }
            }
        }
    }

    val ribbonB = stagger(f.burst, 2)
    val ribbonPos = particlePos(center, Offset(w * 0.16f, h * 0.17f), ribbonB, f.push)
    val rs = f.scale * ribbonB.coerceAtMost(1.2f)
    val ribbonW = 9f * d * rs
    val ribbonH = 15f * d * rs
    val ribbonFlutter = sin((1f - f.impulse) * PI.toFloat() * 3f) * 16f * f.impulse
    rotate(10f - f.sine * 6f + ribbonFlutter, pivot = ribbonPos) {
        val left = ribbonPos.x - ribbonW / 2
        val right = ribbonPos.x + ribbonW / 2
        val top = ribbonPos.y - ribbonH / 2
        val bottom = ribbonPos.y + ribbonH / 2
        val ribbonPath = cache.scratchPath.apply {
            rewind()
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right, bottom)
            lineTo(ribbonPos.x, bottom - 3.5f * d * rs)
            lineTo(left, bottom)
            close()
        }
        drawPath(ribbonPath, color = p.primary.copy(alpha = 0.9f * f.alpha))
    }

    val clockB = stagger(f.burst, 3)
    val clockPos = particlePos(center, Offset(w * 0.64f, h * 0.09f), clockB, f.push)
    val cs = f.scale * clockB.coerceAtMost(1.2f)
    val dialR = 7.5f * d * cs
    val pulse = twinkle(f.spin, 4, 90f)
    val clockAlpha = (0.75f + 0.25f * pulse) * f.alpha

    val dashStroke = if (abs(cs - 1f) < 0.01f && cache.clockFullScaleDashStroke != null) {
        cache.clockFullScaleDashStroke
    } else {
        Stroke(
            width = 0.9f * d,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * d * cs, 3f * d * cs))
        )
    }
    drawCircle(
        color = p.secondary.copy(alpha = 0.28f * clockAlpha),
        radius = dialR,
        center = clockPos,
        style = dashStroke
    )

    val timeSpin = (1f - f.impulse) * 360f
    val minLen = 5.8f * d * cs
    val minAngle = (-52f + f.sine * 3.5f + timeSpin) * DEG_TO_RAD
    val minEnd = clockPos + Offset(cos(minAngle) * minLen, sin(minAngle) * minLen)
    drawLine(
        color = p.secondary.copy(alpha = clockAlpha),
        start = clockPos,
        end = minEnd,
        strokeWidth = 1.2f * d,
        cap = StrokeCap.Round
    )

    val hourLen = 4.0f * d * cs
    val hourAngle = (-142f + f.sine * 1.5f + timeSpin / 6f) * DEG_TO_RAD
    val hourEnd = clockPos + Offset(cos(hourAngle) * hourLen, sin(hourAngle) * hourLen)
    drawLine(
        color = p.secondary.copy(alpha = clockAlpha),
        start = clockPos,
        end = hourEnd,
        strokeWidth = 1.4f * d,
        cap = StrokeCap.Round
    )

    drawCircle(
        color = p.secondary.copy(alpha = clockAlpha),
        radius = 1.3f * d * cs,
        center = clockPos
    )
    drawCircle(
        color = p.surface.copy(alpha = 0.85f * clockAlpha),
        radius = 0.6f * d * cs,
        center = clockPos
    )
}

private fun DrawScope.drawRadarDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = cache.d
    val w = size.width
    val h = size.height
    val center = cache.center

    drawCachedHalo(cache, f.scale, f.alpha)

    val sweepAngle = f.radarLoop * 360f
    cache.radarSweepBrush?.let { sweepBrush ->
        rotate(sweepAngle, pivot = center) {
            drawCircle(
                brush = sweepBrush,
                radius = 62f * d * f.scale,
                center = center,
                alpha = f.alpha
            )
        }
    }

    val minR = 41f * d
    val maxR = 61f * d + f.push
    for (i in 0 until 3) {
        val pr = (f.radarLoop + i / 3f) % 1f
        val r = (minR + (maxR - minR) * easeOutCubic(pr)) * f.scale
        val fade = 1f - pr
        val a = fade * fade * (pr / 0.1f).coerceAtMost(1f) * f.alpha
        drawCircle(color = p.primary.copy(alpha = 0.08f * a), radius = r, center = center)
        drawCircle(
            color = p.primary.copy(alpha = 0.55f * a),
            radius = r,
            center = center,
            style = cache.stroke16dp
        )
    }

    fun blip(index: Int, fx: Float, fy: Float, color: Color, radiusDp: Float) {
        val b = stagger(f.burst, index)
        val target = Offset(w * fx, h * fy)
        val pos = particlePos(center, target, b, f.push)
        val blipAngle = (atan2(target.y - center.y, target.x - center.x) / DEG_TO_RAD + 360f) % 360f
        val diff = ((sweepAngle - blipAngle) % 360f + 360f) % 360f
        val lit = (1f - diff / 160f).coerceAtLeast(0f)
        val s = f.scale * b.coerceAtMost(1.2f)
        drawCircle(
            color = color.copy(alpha = 0.22f * lit * f.alpha),
            radius = (radiusDp + 5f * lit) * 1.6f * d * s,
            center = pos
        )
        drawCircle(
            color = color.copy(alpha = (0.3f + 0.7f * lit) * f.alpha),
            radius = (radiusDp + 0.8f * lit) * d * s,
            center = pos
        )
    }

    blip(0, 0.84f, 0.17f, p.tertiary, 2.4f)
    blip(1, 0.16f, 0.80f, p.secondary, 2.2f)

    if (f.impulse > 0.01f) {
        val pingT = 1f - f.impulse
        val pingR = (22f + 40f * easeOutCubic(pingT)) * d * f.scale
        val pingAlpha = (1f - pingT) * 0.85f * f.alpha

        drawCircle(
            color = p.primary.copy(alpha = pingAlpha * 0.15f),
            radius = pingR,
            center = center
        )
        drawCircle(
            color = p.primary.copy(alpha = pingAlpha),
            radius = pingR,
            center = center,
            style = Stroke(width = (2.2f - 1.2f * pingT) * d)
        )

        fun pingTarget(fx: Float, fy: Float, color: Color) {
            val tPos = Offset(w * fx, h * fy)
            val litA = pingAlpha * 0.90f
            drawCircle(color = color.copy(alpha = litA * 0.25f), radius = 6f * d * f.scale, center = tPos)
            drawCircle(color = color.copy(alpha = litA), radius = 2.4f * d * f.scale, center = tPos)
            drawCircle(color = p.surface.copy(alpha = litA * 0.85f), radius = 1f * d * f.scale, center = tPos)
        }
        pingTarget(0.24f, 0.32f, p.tertiary)
        pingTarget(0.78f, 0.70f, p.secondary)
    }
}

private fun DrawScope.drawStackedDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = cache.d
    val w = size.width
    val h = size.height
    val center = cache.center

    drawCachedHalo(cache, f.scale, f.alpha * 0.7f)

    val booksB = stagger(f.burst, 0)
    val clusterTarget = Offset(w * 0.78f, h * 0.22f)
    val clusterCenter = particlePos(center, clusterTarget, booksB, f.push)
    val s = f.scale * booksB.coerceAtMost(1.2f)
    val shelfY = clusterCenter.y + 11f * d * s

    drawLine(
        color = p.primary.copy(alpha = 0.35f * f.alpha),
        start = Offset(clusterCenter.x - 14f * d * s, shelfY),
        end = Offset(clusterCenter.x + 14f * d * s, shelfY),
        strokeWidth = 1.2f * d,
        cap = StrokeCap.Round
    )

    val cornerR = 1.6f * d * s

    val b1X = clusterCenter.x - 11f * d * s
    val b1W = 5.5f * d * s
    val b1H = 18f * d * s
    val b1Jiggle = sin((1f - f.impulse) * PI.toFloat() * 2f) * 1.8f * d * f.impulse
    val b1Y = shelfY - b1H + b1Jiggle

    drawRoundRect(
        color = p.primaryContainer.copy(alpha = 0.88f * f.alpha),
        topLeft = Offset(b1X, b1Y),
        size = Size(b1W, b1H),
        cornerRadius = CornerRadius(cornerR)
    )
    drawRoundRect(
        color = p.primary.copy(alpha = 0.50f * f.alpha),
        topLeft = Offset(b1X, b1Y),
        size = Size(b1W, b1H),
        cornerRadius = CornerRadius(cornerR),
        style = cache.stroke10dp
    )
    for (i in 0..1) {
        val ribY = b1Y + (5f + i * 4f) * d * s
        drawLine(
            color = p.primary.copy(alpha = 0.65f * f.alpha),
            start = Offset(b1X + 1.2f * d * s, ribY),
            end = Offset(b1X + b1W - 1.2f * d * s, ribY),
            strokeWidth = 0.9f * d,
            cap = StrokeCap.Round
        )
    }

    val b2X = clusterCenter.x - 4f * d * s
    val b2W = 6.5f * d * s
    val b2H = 23f * d * s
    val b2Jiggle = -sin((1f - f.impulse) * PI.toFloat() * 2f) * 2.2f * d * f.impulse
    val b2Y = shelfY - b2H + b2Jiggle

    drawRoundRect(
        color = p.tertiaryContainer.copy(alpha = 0.95f * f.alpha),
        topLeft = Offset(b2X, b2Y),
        size = Size(b2W, b2H),
        cornerRadius = CornerRadius(cornerR)
    )
    drawRoundRect(
        color = p.tertiary.copy(alpha = 0.65f * f.alpha),
        topLeft = Offset(b2X, b2Y),
        size = Size(b2W, b2H),
        cornerRadius = CornerRadius(cornerR),
        style = cache.stroke10dp
    )
    val ribbonX = b2X + b2W * 0.45f
    drawLine(
        color = p.tertiary.copy(alpha = 0.85f * f.alpha),
        start = Offset(ribbonX, b2Y),
        end = Offset(ribbonX + f.sine * 1.2f * d * s, b2Y + 6.5f * d * s),
        strokeWidth = 1.4f * d,
        cap = StrokeCap.Round
    )

    val b3W = 5.5f * d * s
    val b3H = 19f * d * s
    val b2Right = b2X + b2W
    val b3PivotX = b2Right + 4.6f * d * s
    val b3Jiggle = sin((1f - f.impulse) * PI.toFloat() * 3f) * 6.5f * f.impulse
    val tiltAngle = -13.5f + f.sine * 1.8f + b3Jiggle

    rotate(tiltAngle, pivot = Offset(b3PivotX, shelfY)) {
        val b3TopLeft = Offset(b3PivotX, shelfY - b3H)
        drawRoundRect(
            color = p.secondary.copy(alpha = 0.32f * f.alpha),
            topLeft = b3TopLeft,
            size = Size(b3W, b3H),
            cornerRadius = CornerRadius(cornerR)
        )
        drawRoundRect(
            color = p.secondary.copy(alpha = 0.65f * f.alpha),
            topLeft = b3TopLeft,
            size = Size(b3W, b3H),
            cornerRadius = CornerRadius(cornerR),
            style = cache.stroke10dp
        )
    }

    val tabB = stagger(f.burst, 1)
    val tabPos = particlePos(center, Offset(w * 0.17f, h * 0.78f), tabB, f.push)
    val ts = f.scale * tabB.coerceAtMost(1.2f)
    val tabW = 12f * d * ts
    val tabH = 8.5f * d * ts
    rotate(-10f + f.sine * 3f, pivot = tabPos) {
        val tabTopLeft = Offset(tabPos.x - tabW / 2, tabPos.y - tabH / 2)
        drawRoundRect(
            color = p.primaryContainer.copy(alpha = 0.85f * f.alpha),
            topLeft = tabTopLeft,
            size = Size(tabW, tabH),
            cornerRadius = CornerRadius(2f * d)
        )
        drawRoundRect(
            color = p.primary.copy(alpha = 0.45f * f.alpha),
            topLeft = tabTopLeft,
            size = Size(tabW, tabH),
            cornerRadius = CornerRadius(2f * d),
            style = cache.stroke10dp
        )
        val lineW = tabW * 0.55f
        for (k in 0..1) {
            drawRoundRect(
                color = p.onPrimaryContainer.copy(alpha = 0.65f * f.alpha),
                topLeft = Offset(tabPos.x - lineW / 2, tabPos.y - tabH * 0.18f + k * tabH * 0.32f),
                size = Size(lineW, 1.1f * d * ts),
                cornerRadius = CornerRadius(0.5f * d)
            )
        }
    }

    val noteB = stagger(f.burst, 2)
    val notePos = particlePos(center, Offset(w * 0.17f, h * 0.20f), noteB, f.push)
    val ns = f.scale * noteB.coerceAtMost(1.2f)
    val nSize = 10f * d * ns
    val fold = 3f * d * ns
    val noteFlutter = sin((1f - f.impulse) * PI.toFloat() * 3f) * 8f * f.impulse

    rotate(12f + f.sine * 4f + noteFlutter, pivot = notePos) {
        val nL = notePos.x - nSize / 2
        val nT = notePos.y - nSize / 2
        val nR = notePos.x + nSize / 2
        val nB = notePos.y + nSize / 2

        val notePath = cache.scratchPath.apply {
            rewind()
            moveTo(nL, nT)
            lineTo(nR, nT)
            lineTo(nR, nB - fold)
            lineTo(nR - fold, nB)
            lineTo(nL, nB)
            close()
        }
        drawPath(notePath, color = p.tertiaryContainer.copy(alpha = 0.90f * f.alpha))
        drawPath(
            notePath,
            color = p.tertiary.copy(alpha = 0.55f * f.alpha),
            style = cache.stroke09dp
        )

        val flapPath = cache.scratchPath.apply {
            rewind()
            moveTo(nR - fold, nB)
            lineTo(nR - fold, nB - fold)
            lineTo(nR, nB - fold)
            close()
        }
        drawPath(flapPath, color = p.tertiary.copy(alpha = 0.35f * f.alpha))
        drawPath(
            flapPath,
            color = p.tertiary.copy(alpha = 0.70f * f.alpha),
            style = cache.stroke09dp
        )

        drawLine(
            color = p.tertiary.copy(alpha = 0.50f * f.alpha),
            start = Offset(nL + 2.2f * d * ns, nT + 3.5f * d * ns),
            end = Offset(nR - 2.2f * d * ns, nT + 3.5f * d * ns),
            strokeWidth = 0.8f * d,
            cap = StrokeCap.Round
        )
    }

    val clipB = stagger(f.burst, 3)
    val clipPos = particlePos(center, Offset(w * 0.86f, h * 0.82f), clipB, f.push)
    val cs = f.scale * clipB.coerceAtMost(1.2f)
    val cw = 6.5f * d * cs
    val ch = 13f * d * cs
    val cr1 = cw * 0.5f
    val cr2 = cw * 0.30f
    val clipRattle = sin((1f - f.impulse) * PI.toFloat() * 4f) * 12f * f.impulse

    rotate(-26f + f.sine * 4f + clipRattle, pivot = clipPos) {
        val yT = clipPos.y - ch / 2 + cr1
        val yB = clipPos.y + ch / 2 - cr1
        val xR_out = clipPos.x + cw / 2
        val xL_out = clipPos.x - cw / 2
        val xR_in = clipPos.x + 0.6f * d * cs
        val xL_in = clipPos.x - cr2

        val clipPath = cache.scratchPath.apply {
            rewind()
            moveTo(xR_in, clipPos.y + 1f * d * cs)
            lineTo(xR_in, yB - 1f * d * cs)
            quadraticTo(xR_in, yB, (xR_in + xL_in) / 2, yB)
            quadraticTo(xL_in, yB, xL_in, yB - 1f * d * cs)
            lineTo(xL_in, yT)
            quadraticTo(xL_in, yT - cr1, (xL_in + xR_out) / 2, yT - cr1)
            quadraticTo(xR_out, yT - cr1, xR_out, yT)
            lineTo(xR_out, yB)
            quadraticTo(xR_out, yB + cr1, (xR_out + xL_out) / 2, yB + cr1)
            quadraticTo(xL_out, yB + cr1, xL_out, yB)
            lineTo(xL_out, clipPos.y - 1.5f * d * cs)
        }

        drawPath(
            path = clipPath,
            color = p.secondary.copy(alpha = 0.85f * f.alpha),
            style = cache.stroke11dpRound
        )
    }
}

// endregion

@Preview(name = "Empty State - Sparkles", showBackground = true)
@Composable
private fun ExpressiveEmptyStateSparklesPreview() {
    AperireTheme {
        ExpressiveEmptyState(
            title = "书架空空如也",
            description = "轻触下方按钮开始导入您的第一本书籍",
            icon = Icons.Default.AutoStories,
            decoration = EmptyStateDecoration.Sparkles,
            action = {
                Button(
                    onClick = {},
                    shape = PillShape
                ) {
                    Text("导入书籍")
                }
            }
        )
    }
}

@Preview(name = "Empty State - Reading", showBackground = true)
@Composable
private fun ExpressiveEmptyStateReadingPreview() {
    AperireTheme {
        ExpressiveEmptyState(
            title = "暂无阅读记录",
            description = "打开任意书籍开始阅读，历史将自动保存在这里",
            icon = Icons.Default.BookmarkBorder,
            decoration = EmptyStateDecoration.Reading
        )
    }
}

@Preview(name = "Empty State - Radar (Dark)", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExpressiveEmptyStateRadarDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        ExpressiveEmptyState(
            title = "未找到匹配书籍",
            description = "请检查搜索关键词或尝试其他书名",
            icon = Icons.Default.Search,
            decoration = EmptyStateDecoration.Radar
        )
    }
}
