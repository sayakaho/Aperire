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
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * 空状态图形外围装饰类型预设。
 */
enum class EmptyStateDecoration {
    /** 灵动星芒：圆润四芒星、细线十字微星与双联星尘错峰闪烁呼吸。 */
    Sparkles,

    /** 书卷纸页：纸页带 3D 翻转感飘落，书签丝带轻摆，顶部时光表针微动。 */
    Reading,

    /** 思绪灵感：玻璃质感气泡升腾破裂，右上灵感射线，右下名句摘录双引号。 */
    Thought,

    /** 声呐雷达：波纹扩散 + 旋转扫描扇区，扫过时目标点被点亮。 */
    Radar,

    /** 堆叠归档：书架错落书脊与微倾文库本，伴随轻柔呼吸晃动。 */
    Stacked
}

/**
 * Material 3 Expressive 统一空状态占位视图。
 * 针对阅读场景定制外围装饰微元素与底座几何图案，动画状态严格保持零重组开销。
 */
@Composable
fun ExpressiveEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
    decoration: EmptyStateDecoration = EmptyStateDecoration.Sparkles,
    action: (@Composable () -> Unit)? = null
) {
    val isInspection = LocalInspectionMode.current
    val coroutineScope = rememberCoroutineScope()

    // 1. 弹性进场控制器 (0f -> 1f，弹簧会轻微过冲)
    val enterProgress = remember { Animatable(if (isInspection) 1f else 0f) }

    // 2. 外部粒子错峰向外爆炸弹射入场
    val burstProgress = remember { Animatable(if (isInspection) 1f else 0f) }

    // 3. 点击底座等比缩放形变控制器 (保持预制图案完美几何比例，避免非等比挤压拉扁)
    val bounceScale = remember { Animatable(1f) }

    // 4. 图标瞬态机械微旋冲量 (Punch Kick: 点击时轻快微旋并敏捷回弹)
    val iconKickAngle = remember { Animatable(0f) }

    // 5. 点击震波外推距离 (0 -> 7dp -> 0)
    val shockwavePush = remember { Animatable(0f) }

    // 6. 点击情境微彩蛋脉冲 (1f -> 0f 瞬发衰减冲量)
    val clickImpulse = remember { Animatable(0f) }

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

    // 触碰回弹等比呼吸、图标冲量回弹与情境叙事微彩蛋
    val triggerBounce = remember(coroutineScope, isInspection) {
        {
            if (!isInspection) {
                coroutineScope.launch {
                    // 1. 底座整体等比微缩蓄力，随后经物理弹簧过冲回弹
                    launch {
                        bounceScale.animateTo(0.92f, tween(durationMillis = 70, easing = EaseOutQuad))
                        bounceScale.animateTo(1f, MotionTokens.bouncyInteractive())
                    }
                    // 2. 内部图标瞬态机械冲量微旋与敏捷复位 (保持 1:1 几何比例，绝不被压扁)
                    launch {
                        iconKickAngle.animateTo(12f, tween(durationMillis = 50, easing = EaseOutQuad))
                        iconKickAngle.animateTo(0f, MotionTokens.snappyToggle())
                    }
                    // 3. 粒子震波外推
                    launch {
                        shockwavePush.animateTo(7f, tween(durationMillis = 70, easing = EaseOutQuad))
                        shockwavePush.animateTo(0f, MotionTokens.bouncyInteractive())
                    }
                    // 4. 专属情境微彩蛋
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

    // ===== 常驻环境动效控制器 =====
    val ambientTransition = rememberInfiniteTransition(label = "EmptyStateAmbient")

    // 1. Thought / Reading: 升腾 / 飘落循环相位 (3.6s)
    val riseLoop by if (isInspection) remember { mutableFloatStateOf(0.4f) } else {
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

    // 2. Radar: 波纹扩散 / 扫描一圈 (2.8s)
    val radarLoop by if (isInspection) remember { mutableFloatStateOf(0.45f) } else {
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

    // 3. 通用：正弦柔和往复摆动相位 (-1f 到 1f)
    val sinePhase by if (isInspection) remember { mutableFloatStateOf(0.5f) } else {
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

    // 4. 慢速自转角度 (14s 一圈)；同时作为各粒子"闪烁"的无缝多倍频时钟
    val slowSpinAngle by if (isInspection) remember { mutableFloatStateOf(20f) } else {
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(32.dp)
    ) {
        if (icon != null) {
            val colors = MaterialTheme.colorScheme
            val palette = remember(colors) {
                DecorPalette(
                    primary = colors.primary,
                    secondary = colors.secondary,
                    tertiary = colors.tertiary,
                    primaryContainer = colors.primaryContainer,
                    tertiaryContainer = colors.tertiaryContainer
                )
            }
            val heroColor = colors.secondaryContainer
            val heroShape = heroShapeFor(decoration)
            val reusableFrame = remember { DecorFrame() }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(124.dp)
            ) {
                // 外围装饰层：状态仅在 draw 阶段读取，动画期间零重组
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val enter = enterProgress.value
                    val frame = reusableFrame.update(
                        scale = enter.coerceAtLeast(0f),
                        alpha = ((enter - 0.2f) / 0.8f).coerceIn(0f, 1f),
                        burst = burstProgress.value,
                        push = shockwavePush.value.dp.toPx(),
                        sine = sinePhase,
                        spin = slowSpinAngle,
                        riseLoop = riseLoop,
                        radarLoop = radarLoop,
                        impulse = clickImpulse.value
                    )
                    when (decoration) {
                        EmptyStateDecoration.Sparkles -> drawSparklesDecoration(palette, frame)
                        EmptyStateDecoration.Reading -> drawReadingDecoration(palette, frame)
                        EmptyStateDecoration.Thought -> drawThoughtDecoration(palette, frame)
                        EmptyStateDecoration.Radar -> drawRadarDecoration(palette, frame)
                        EmptyStateDecoration.Stacked -> drawStackedDecoration(palette, frame)
                    }
                }

                // 核心底座：官方 MD3E 预制图案，等比呼吸 + 轻微悬浮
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
                            translationY = sinePhase * 1.5.dp.toPx()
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
                                    // 图标保持 1:1 几何比例，仅在触碰时产生敏捷机械微摆 (Punch Kick)
                                    rotationZ = iconKickAngle.value
                                },
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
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

// ============================================================================
// 内部数据结构与通用工具
// ============================================================================

private class DecorPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val primaryContainer: Color,
    val tertiaryContainer: Color
)

/** 单帧动画快照（在 draw 阶段重用，消除高频分配） */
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
    EmptyStateDecoration.Thought -> MaterialShapes.Puffy.toShape()
    EmptyStateDecoration.Radar -> MaterialShapes.Circle.toShape()
    EmptyStateDecoration.Stacked -> CardShape
}

private val DEG_TO_RAD = (PI / 180.0).toFloat()
private val TWO_PI = (2.0 * PI).toFloat()
private val SupernovaSparkAngles = floatArrayOf(20f, 80f, 140f, 200f, 260f, 320f)

private val sparkleReusablePath = Path()
private val quoteMarkReusablePath1 = Path()
private val quoteMarkReusablePath2 = Path()
private val ribbonReusablePath = Path()
private val noteReusablePath = Path()
private val flapReusablePath = Path()
private val clipReusablePath = Path()

/** 粒子入场错峰：index 越大越晚弹出，保留弹簧过冲 */
private fun stagger(burst: Float, index: Int): Float {
    val delay = index.coerceAtMost(6) * 0.07f
    return ((burst - delay) / (1f - delay)).coerceAtLeast(0f)
}

/** 多倍频"闪烁"：cycles 为整数时在 spin 一圈内无缝循环，不同 cycles/offset 让每个粒子节奏不同 */
private fun twinkle(spinDeg: Float, cycles: Int, offsetDeg: Float): Float =
    0.5f + 0.5f * sin((spinDeg * cycles + offsetDeg) * DEG_TO_RAD)

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}

/** 粒子在爆裂与震波外推影响下的动态绝对坐标 */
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

/** 底座背后的柔和径向光晕（使用主题容器色，亮暗色自适应） */
private fun DrawScope.drawHalo(center: Offset, color: Color, radius: Float, alpha: Float) {
    if (radius <= 0f || alpha <= 0f) return
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.75f * alpha), color.copy(alpha = 0f)),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

/** 圆润的四芒星：填充 + 同色圆角描边，让尖端变得柔和 */
private fun DrawScope.drawSparkle(center: Offset, radius: Float, rotationDeg: Float, color: Color) {
    if (radius <= 0.5f) return
    rotate(rotationDeg, pivot = center) {
        val path = updateSparklePath(sparkleReusablePath, center.x, center.y, radius)
        drawPath(path, color = color)
        drawPath(path, color = color, style = Stroke(width = radius * 0.18f, join = StrokeJoin.Round))
    }
}

/** 构造丰满的四芒星路径（控制点略偏向象限，腰部比纯尖角星更厚实） */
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

/** 构造优雅的西文闭合双引号单体路径（上圆下钩，尾端向左轻弯） */
private fun updateQuoteMarkPath(path: Path, cx: Float, cy: Float, radius: Float, tailLen: Float): Path {
    val headY = cy - tailLen * 0.28f
    path.rewind()
    path.moveTo(cx, headY - radius)
    path.quadraticTo(cx + radius, headY - radius, cx + radius, headY)
    path.quadraticTo(cx + radius * 0.7f, headY + tailLen * 0.5f, cx - radius * 0.3f, headY + tailLen)
    path.quadraticTo(cx - radius * 0.7f, headY + tailLen * 0.4f, cx - radius, headY + radius * 0.2f)
    path.quadraticTo(cx - radius, headY - radius, cx, headY - radius)
    path.close()
    return path
}

// ============================================================================
// 1. Sparkles：灵动星芒
// 三颗大小不同的圆润星芒各自以不同频率"闪烁呼吸"并缓慢自转，伴随柔和光点
// ============================================================================
private fun DrawScope.drawSparklesDecoration(p: DecorPalette, f: DecorFrame) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val center = Offset(w / 2, h / 2)

    fun star(
        index: Int, fx: Float, fy: Float, radiusDp: Float, color: Color,
        rotation: Float, cycles: Int, phase: Float, drift: Float
    ) {
        val b = stagger(f.burst, index)
        val pos = particlePos(center, Offset(w * fx, h * fy + f.sine * 2f * d * drift), b, f.push)
        val pulse = twinkle(f.spin, cycles, phase)
        val r = radiusDp * d * (0.78f + 0.22f * pulse) * f.scale * b.coerceAtMost(1.2f)
        drawSparkle(pos, r, rotation + f.impulse * 120f, color.copy(alpha = (0.8f + 0.2f * pulse) * f.alpha))
    }

    star(0, 0.86f, 0.15f, 13f, p.tertiary, f.spin * 0.5f, 4, 0f, 1f)
    star(1, 0.14f, 0.80f, 8.5f, p.primary, -f.spin * 0.8f, 5, 120f, -1f)
    star(2, 0.17f, 0.21f, 5f, p.secondary, f.spin, 6, 240f, 0.6f)

    // 点击彩蛋：星华爆裂（Supernova Burst · 6 颗微星屑向外迸发渐隐）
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
                drawSparkle(sparkPos, sparkR, st * 90f + i * 30f, sparkColor.copy(alpha = sparkAlpha))
            } else {
                drawCircle(color = sparkColor.copy(alpha = sparkAlpha), radius = sparkR * 0.65f, center = sparkPos)
            }
        }
    }

    // 右下：细线圆角十字微星（Mini Spark Cross，带圆角端点与自转）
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

    // 左中：双联星尘（Twin Stardust · 四芒微星 + 相依微星屑）
    val twinB = stagger(f.burst, 4)
    val twinPos = particlePos(center, Offset(w * 0.08f, h * 0.50f), twinB, f.push)
    val twinPulse = twinkle(f.spin, 7, 200f)
    val twinS = f.scale * twinB.coerceAtMost(1.2f)

    // 主微星 (✦)
    val star1Pos = twinPos + Offset(1.5f * d * twinS, -1.8f * d * twinS)
    val star1R = (2.2f + 0.6f * twinPulse) * d * twinS
    drawSparkle(
        center = star1Pos,
        radius = star1R,
        rotationDeg = -f.spin * 0.8f,
        color = p.primary.copy(alpha = (0.75f + 0.25f * twinPulse) * f.alpha)
    )

    // 伴随微星屑 (·)
    val star2Pos = twinPos + Offset(-2.2f * d * twinS, 2.5f * d * twinS)
    val star2R = 1.2f * d * twinS * (0.8f + 0.4f * twinPulse)
    drawCircle(
        color = p.tertiary.copy(alpha = (0.60f + 0.35f * twinPulse) * f.alpha),
        radius = star2R,
        center = star2Pos
    )
}

// ============================================================================
// 2. Reading：书卷纸页
// 两张纸页沿两侧通道带 3D 翻转感飘落（宽度随翻转压缩），左上书签丝带轻摆
// ============================================================================
private class FallingPage(
    val phase: Float,
    val lane: Float,
    val top: Float,
    val bottom: Float,
    val widthDp: Float,
    val heightDp: Float,
    val useTertiary: Boolean
)

private val readingPages = listOf(
    FallingPage(0f, 0.87f, 0.24f, 0.92f, 12f, 16f, true),
    FallingPage(0.5f, 0.13f, 0.34f, 0.92f, 10f, 13f, false)
)

private fun DrawScope.drawReadingDecoration(p: DecorPalette, f: DecorFrame) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val center = Offset(w / 2, h / 2)

    drawHalo(center, p.primaryContainer, 60 * d * f.scale, f.alpha)

    readingPages.forEachIndexed { i, page ->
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
        // 纸页翻转：宽度在 0.4~1.0 间周期压缩，模拟绕竖轴翻转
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
                // 两行"文字"
                val lineW = pw * 0.55f
                for (k in 0..1) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.6f * a * flip),
                        topLeft = Offset(pos.x - lineW / 2, pos.y - ph * 0.18f + k * ph * 0.24f),
                        size = Size(lineW, 1.3f * d * s),
                        cornerRadius = CornerRadius(0.65f * d)
                    )
                }
            }
        }
    }

    // 左上：书签丝带（V 型下切口，缓慢摇摆）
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
        val ribbonPath = ribbonReusablePath.apply {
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

    // 顶部右侧：时光留痕指针（呼应 History 阅读历史，极简虚线刻度环 + 10:10 黄金角时分针）
    val clockB = stagger(f.burst, 3)
    val clockPos = particlePos(center, Offset(w * 0.64f, h * 0.09f), clockB, f.push)
    val cs = f.scale * clockB.coerceAtMost(1.2f)
    val dialR = 7.5f * d * cs
    val pulse = twinkle(f.spin, 4, 90f)
    val clockAlpha = (0.75f + 0.25f * pulse) * f.alpha

    // 1. 虚线微光刻度环
    drawCircle(
        color = p.secondary.copy(alpha = 0.28f * clockAlpha),
        radius = dialR,
        center = clockPos,
        style = Stroke(
            width = 0.9f * d,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * d * cs, 3f * d * cs))
        )
    )

    // 2. 经典 10:10 黄金角时分针（点击触发时光飞逝 360° 自转彩蛋）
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

    // 3. 中心同心轴心点
    drawCircle(
        color = p.secondary.copy(alpha = clockAlpha),
        radius = 1.3f * d * cs,
        center = clockPos
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.75f * clockAlpha),
        radius = 0.6f * d * cs,
        center = clockPos
    )
}

// ============================================================================
// 3. Thought：思绪灵感
// 玻璃质感气泡沿左侧升腾并逐渐变大，顶端破裂迸溅小水珠；右上灵感射线节奏脉冲
// ============================================================================
private val thoughtBubbles = listOf(
    Triple(0f, 0.15f, 4.5f),
    Triple(0.34f, 0.11f, 6.5f),
    Triple(0.67f, 0.17f, 8f)
)

private val sparkAngles = floatArrayOf(-42f, 0f, 42f)

private fun DrawScope.drawThoughtDecoration(p: DecorPalette, f: DecorFrame) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val center = Offset(w / 2, h / 2)

    drawHalo(center, p.primaryContainer, 60 * d * f.scale, f.alpha)

    thoughtBubbles.forEachIndexed { index, (offset, lane, maxR) ->
        val t = (f.riseLoop + offset) % 1f
        val wobble = sin((t * 1.4f + offset) * TWO_PI) * 3f * d
        val b = stagger(f.burst, index)
        val pos = particlePos(
            center,
            Offset(w * lane + wobble, h * (0.70f - 0.60f * t)),
            b,
            f.push
        )
        val popScale = b.coerceAtMost(1.2f)
        val r = maxR * d * (0.45f + 0.55f * easeOutCubic((t / 0.8f).coerceAtMost(1f))) *
                f.scale * popScale

        if (t < 0.82f) {
            // 升腾阶段：气泡由小变大、微晃上浮
            val life = if (t < 0.15f) (t / 0.15f) else 1f
            val a = life * f.alpha

            if (a > 0.03f) {
                // 临近破裂前的微小弹性膨胀预备 (Anticipation)
                val puff = if (t > 0.76f) 1f + 0.08f * ((t - 0.76f) / 0.06f) else 1f
                val bubbleR = r * puff

                // 玻璃质感气泡：半透内底 + 清脆外描边 + 左上弧光高光
                drawCircle(color = p.primary.copy(alpha = 0.20f * a), radius = bubbleR, center = pos)
                drawCircle(
                    color = p.primary.copy(alpha = 0.82f * a),
                    radius = bubbleR,
                    center = pos,
                    style = Stroke(width = 1.4f * d)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.55f * a),
                    radius = bubbleR * 0.22f,
                    center = pos + Offset(-bubbleR * 0.35f, -bubbleR * 0.35f)
                )
            }
        } else {
            // 破裂升华瞬态 (t >= 0.82f)：主气泡瞬灭，转化为向上飘散的灵感四芒微星 (✦) 与伴随星屑
            val pt = (t - 0.82f) / 0.18f // 0f -> 1f 归一化进度

            // 1. 瞬态声波微环（前 30% 时间极速消隐）
            if (pt < 0.30f) {
                val ringQ = pt / 0.30f
                val ringAlpha = (1f - ringQ) * 0.45f * f.alpha
                drawCircle(
                    color = p.primary.copy(alpha = ringAlpha),
                    radius = r * (1f + 0.35f * ringQ),
                    center = pos,
                    style = Stroke(width = 0.9f * d)
                )
            }

            // 2. 思绪升华为四芒微星尘（✦），向上轻盈漂浮、微自转并柔和消融
            val starScale = sin(pt * PI.toFloat()) * 1.15f
            if (starScale > 0.05f) {
                val starPos = pos + Offset(
                    x = sin(pt * PI.toFloat() * 1.5f) * 2.5f * d,
                    y = -9f * d * pt
                )
                val starR = 3.5f * d * starScale * f.scale * popScale
                val starAlpha = (1f - pt * pt) * f.alpha * 0.92f
                drawSparkle(
                    center = starPos,
                    radius = starR,
                    rotationDeg = pt * 60f + index * 30f,
                    color = p.tertiary.copy(alpha = starAlpha)
                )
            }

            // 3. 伴随的一枚微小星屑点
            val driftPos = pos + Offset(-3.5f * d * pt, -6f * d * pt)
            val driftAlpha = (1f - pt) * 0.60f * f.alpha
            if (driftAlpha > 0.03f) {
                drawCircle(
                    color = p.primary.copy(alpha = driftAlpha),
                    radius = 1.2f * d * (1f - pt * 0.4f) * f.scale * popScale,
                    center = driftPos
                )
            }
        }
    }

    // 右上：灵感射线（圆角端点，长度随各自节奏脉冲）
    val sparkB = stagger(f.burst, 3)
    val sparkPivot = particlePos(center, Offset(w * 0.80f, h * 0.22f), sparkB, f.push)
    val sparkScale = f.scale * sparkB.coerceAtMost(1.2f)
    for (i in sparkAngles.indices) {
        val ang = (-45f + sparkAngles[i]) * DEG_TO_RAD
        val dirX = cos(ang)
        val dirY = sin(ang)
        val pulse = twinkle(f.spin, 5, i * 120f)
        val inner = (3f + 1.5f * pulse) * d * sparkScale
        val len = (5f + 4f * pulse + 4.5f * f.impulse) * d * sparkScale
        val rayAlpha = ((0.7f + 0.3f * pulse) * f.alpha + 0.3f * f.impulse).coerceIn(0f, 1f)
        drawLine(
            color = p.tertiary.copy(alpha = rayAlpha),
            start = Offset(sparkPivot.x + dirX * inner, sparkPivot.y + dirY * inner),
            end = Offset(sparkPivot.x + dirX * (inner + len), sparkPivot.y + dirY * (inner + len)),
            strokeWidth = (2f + 0.6f * f.impulse) * d,
            cap = StrokeCap.Round
        )
    }

    // 右下：名句摘录双引号（一对精致的闭合双引号 ”，点击时心跳放大）
    val quoteB = stagger(f.burst, 4)
    val quotePos = particlePos(center, Offset(w * 0.84f, h * 0.82f), quoteB, f.push)
    val qs = f.scale * quoteB.coerceAtMost(1.2f)
    val quotePop = sin(f.impulse * PI.toFloat()) * 0.40f
    val quoteR = 1.6f * d * qs * (1f + quotePop)
    val tailLen = 3.8f * d * qs * (1f + quotePop)
    val spacing = 4.4f * d * qs * (1f + quotePop * 0.6f)
    val pulse = twinkle(f.spin, 3, 40f)
    val quoteAlpha = ((0.75f + 0.25f * pulse) * f.alpha + 0.25f * f.impulse).coerceIn(0f, 1f)

    rotate(8f + f.sine * 3f, pivot = quotePos) {
        val q1 = updateQuoteMarkPath(quoteMarkReusablePath1, quotePos.x - spacing / 2, quotePos.y, quoteR, tailLen)
        val q2 = updateQuoteMarkPath(quoteMarkReusablePath2, quotePos.x + spacing / 2, quotePos.y, quoteR, tailLen)
        drawPath(q1, color = p.secondary.copy(alpha = quoteAlpha))
        drawPath(q2, color = p.secondary.copy(alpha = quoteAlpha))
    }
}

// ============================================================================
// 4. Radar：声呐雷达
// 三道实线波纹缓出扩散 + 旋转扫描扇区（带拖尾），两个目标点被扫过时点亮并逐渐熄灭
// ============================================================================
private fun DrawScope.drawRadarDecoration(p: DecorPalette, f: DecorFrame) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val center = Offset(w / 2, h / 2)

    drawHalo(center, p.primaryContainer, 60 * d * f.scale, f.alpha)

    // 旋转扫描扇区（底座遮住内部，仅外圈可见）
    val sweepAngle = f.radarLoop * 360f
    rotate(sweepAngle, pivot = center) {
        drawCircle(
            brush = Brush.sweepGradient(
                0f to p.primary.copy(alpha = 0f),
                0.78f to p.primary.copy(alpha = 0f),
                1f to p.primary.copy(alpha = 0.34f * f.alpha),
                center = center
            ),
            radius = 62f * d * f.scale,
            center = center
        )
    }

    // 3 道均匀错相的波纹：缓出扩散 + 渐隐，起始处淡入避免突兀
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
            style = Stroke(width = 1.6f * d)
        )
    }

    // 目标点：被扫描扇区扫过后点亮，随后逐渐熄灭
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

    // 点击彩蛋：主动声呐强脉冲扩散 + 瞬间探测定位隐藏目标点
    if (f.impulse > 0.01f) {
        val pingT = 1f - f.impulse
        val pingR = (22f + 40f * easeOutCubic(pingT)) * d * f.scale
        val pingAlpha = (1f - pingT) * 0.85f * f.alpha

        // 高能量主动扩散环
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

        // 探测点亮目标点
        fun pingTarget(fx: Float, fy: Float, color: Color) {
            val tPos = Offset(w * fx, h * fy)
            val litA = pingAlpha * 0.90f
            drawCircle(color = color.copy(alpha = litA * 0.25f), radius = 6f * d * f.scale, center = tPos)
            drawCircle(color = color.copy(alpha = litA), radius = 2.4f * d * f.scale, center = tPos)
            drawCircle(color = Color.White.copy(alpha = litA * 0.75f), radius = 1f * d * f.scale, center = tPos)
        }
        pingTarget(0.24f, 0.32f, p.tertiary)
        pingTarget(0.78f, 0.70f, p.secondary)
    }
}

// ============================================================================
// 5. Stacked：堆叠归档
// 右上角排架三册微型书脊（其中一册文库本微倾，伴随书签与呼吸微晃），左下分类索引签
// ============================================================================
private fun DrawScope.drawStackedDecoration(p: DecorPalette, f: DecorFrame) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val d = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val center = Offset(w / 2, h / 2)

    drawHalo(center, p.primaryContainer, 46f * d * f.scale, f.alpha * 0.7f)

    // 右上：书架书脊群（三册错落排次，一本文库本微倾）
    val booksB = stagger(f.burst, 0)
    val clusterTarget = Offset(w * 0.78f, h * 0.22f)
    val clusterCenter = particlePos(center, clusterTarget, booksB, f.push)
    val s = f.scale * booksB.coerceAtMost(1.2f)
    val shelfY = clusterCenter.y + 11f * d * s

    // 书架托板微线
    drawLine(
        color = p.primary.copy(alpha = 0.35f * f.alpha),
        start = Offset(clusterCenter.x - 14f * d * s, shelfY),
        end = Offset(clusterCenter.x + 14f * d * s, shelfY),
        strokeWidth = 1.2f * d,
        cap = StrokeCap.Round
    )

    val cornerR = 1.6f * d * s

    // 第一册（左侧：直立文库本，带书脊压痕线）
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
        style = Stroke(width = 1f * d)
    )
    // 烫金凸脊微线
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

    // 第二册（中间：最高主卷，带飘垂丝带书签）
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
        style = Stroke(width = 1f * d)
    )
    // 丝带书签垂落（随呼吸轻摆）
    val ribbonX = b2X + b2W * 0.45f
    drawLine(
        color = p.tertiary.copy(alpha = 0.85f * f.alpha),
        start = Offset(ribbonX, b2Y),
        end = Offset(ribbonX + f.sine * 1.2f * d * s, b2Y + 6.5f * d * s),
        strokeWidth = 1.4f * d,
        cap = StrokeCap.Round
    )

    // 第三册（右侧：文库本以底左角为支点向左微倾，优雅倚靠在第二册主卷肩上，呈 \ 形状；点击时物理晃动）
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
            style = Stroke(width = 1f * d)
        )
    }

    // 左下：分类索引便签（文件夹标签卡，微倾）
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
            style = Stroke(width = 1f * d)
        )
        // 索引卡内的两道迷你分类线
        val lineW = tabW * 0.55f
        for (k in 0..1) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.65f * f.alpha),
                topLeft = Offset(tabPos.x - lineW / 2, tabPos.y - tabH * 0.18f + k * tabH * 0.32f),
                size = Size(lineW, 1.1f * d * ts),
                cornerRadius = CornerRadius(0.5f * d)
            )
        }
    }

    // 左上：迷你折角便签纸（10dp × 10dp，右下带立体翻折角）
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

        // 主体便签（缺右下角）
        val notePath = noteReusablePath.apply {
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
            style = Stroke(width = 0.9f * d)
        )

        // 翻折角（小三角形）
        val flapPath = flapReusablePath.apply {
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
            style = Stroke(width = 0.9f * d)
        )

        // 便签上的一道微细横线
        drawLine(
            color = p.tertiary.copy(alpha = 0.50f * f.alpha),
            start = Offset(nL + 2.2f * d * ns, nT + 3.5f * d * ns),
            end = Offset(nR - 2.2f * d * ns, nT + 3.5f * d * ns),
            strokeWidth = 0.8f * d,
            cap = StrokeCap.Round
        )
    }

    // 右下：精巧黄铜回形针（6.5dp × 13dp，嵌套双环纸夹）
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

        val clipPath = clipReusablePath.apply {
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
            style = Stroke(width = 1.1f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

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

