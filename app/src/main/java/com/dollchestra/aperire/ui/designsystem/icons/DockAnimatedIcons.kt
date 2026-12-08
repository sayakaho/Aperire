package com.dollchestra.aperire.ui.designsystem.icons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// region 1. 主界面 Dock 局部展开矢量图标

/**
 * 书架图标：双页自书脊向外柔和展开，左页填实，右页 3 行文字线错峰向右依次展开绘出。
 */
@Composable
fun AnimatedBookshelfIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)
    val leftPagePath = remember { Path() }
    val rightPagePath = remember { Path() }

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val lift = state.emphasis * 0.55f
        val spread = lerp(0f, 1.05f, p)
        val leftX = 3.8f - spread
        val rightX = 20.2f + spread
        val spineTopY = 6.7f - lift * 0.35f
        val spineBottomY = 19.3f
        val outerTopY = 5.3f - lift
        val outerBottomY = 17.8f - lift * 0.25f

        leftPagePath.reset()
        leftPagePath.moveTo(12f, spineTopY)
        leftPagePath.quadraticTo(8.2f, outerTopY - 0.5f, leftX, outerTopY + 0.5f)
        leftPagePath.lineTo(leftX, outerBottomY)
        leftPagePath.quadraticTo(8.2f, outerBottomY - 0.4f, 12f, spineBottomY)
        leftPagePath.close()

        rightPagePath.reset()
        rightPagePath.moveTo(12f, spineTopY)
        rightPagePath.quadraticTo(15.8f, outerTopY - 0.5f, rightX, outerTopY + 0.5f)
        rightPagePath.lineTo(rightX, outerBottomY)
        rightPagePath.quadraticTo(15.8f, outerBottomY - 0.4f, 12f, spineBottomY)
        rightPagePath.close()

        val stroke = Stroke(
            width = lerp(ICON_STROKE_WIDTH, ICON_ACTIVE_STROKE_WIDTH, p),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        if (p > 0.01f) {
            drawPath(leftPagePath, color = color.withMultipliedAlpha(p), style = Fill)
        }
        drawPath(leftPagePath, color = color, style = stroke)
        drawPath(rightPagePath, color = color, style = stroke)

        val lineStartX = 14.3f
        val lineEndX = rightX - 2.3f
        val lineYs = floatArrayOf(9.5f - lift * 0.45f, 12.2f - lift * 0.3f, 14.9f - lift * 0.15f)
        val lineStarts = floatArrayOf(0.12f, 0.28f, 0.44f)
        val lineEnds = floatArrayOf(0.62f, 0.78f, 0.96f)
        val lineStrokeWidth = 1.55f

        for (i in lineYs.indices) {
            val seg = segmentProgress(p, lineStarts[i], lineEnds[i])
            val lengthFraction = lerp(0.32f, 1f, seg)
            val endX = lerp(lineStartX, lineEndX, lengthFraction)
            val lineAlpha = lerp(0.45f, 1f, seg)
            drawLine(
                color = color.withMultipliedAlpha(lineAlpha),
                start = Offset(lineStartX, lineYs[i]),
                end = Offset(endX, lineYs[i]),
                strokeWidth = lineStrokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * 足迹图标：外圈保持稳重并通过圆弧尾部轻扫展开，表盘内部时针与分针围绕圆心独立回拨转动。
 */
@Composable
fun AnimatedHistoryIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)
    val handRewindDeg = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    var wasSelected by remember { mutableStateOf(isSelected) }
    var rewindTarget by remember { mutableIntStateOf(0) }
    val arrowPath = remember { Path() }

    LaunchedEffect(isSelected, pulseTick) {
        val isRetriggered = !wasSelected || pulseTick > 0
        if (initialized && isSelected && isRetriggered) {
            rewindTarget -= 360
            handRewindDeg.animateTo(
                targetValue = rewindTarget.toFloat(),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 220f),
            )
        }
        initialized = true
        wasSelected = isSelected
    }

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val emphasis = state.emphasis
        val center = Offset(12.6f, 12f)
        val radius = 8.1f
        val strokeWidth = lerp(ICON_STROKE_WIDTH, 2.2f, p)

        // 外圈保持固定位置，仅在选中瞬间沿弧线尾部轻扫舒展
        val arcGapTrim = emphasis * 22f
        val startAngle = -150f + arcGapTrim
        val sweepAngle = 300f - arcGapTrim
        drawArc(
            color = color,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )

        // 左上角逆时针回溯箭头随圆弧端点贴合
        val tipAngleRad = (-150.0 + arcGapTrim * 0.4) * PI / 180.0
        val tipX = center.x + (radius * cos(tipAngleRad)).toFloat()
        val tipY = center.y + (radius * sin(tipAngleRad)).toFloat()
        arrowPath.reset()
        arrowPath.moveTo(tipX - 0.6f, tipY - 3.3f)
        arrowPath.lineTo(tipX - 0.4f, tipY + 0.5f)
        arrowPath.lineTo(tipX + 3.4f, tipY + 0.3f)
        drawPath(
            path = arrowPath,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // 内部指针围绕圆心独立转动（分针回拨一整圈，时针随动 1/12）
        val minuteDeg = handRewindDeg.value
        val hourDeg = minuteDeg / 6f
        val handStroke = lerp(1.75f, 2.0f, p)

        rotate(degrees = minuteDeg, pivot = center) {
            drawLine(
                color = color,
                start = center,
                end = Offset(center.x, center.y - 4.5f),
                strokeWidth = handStroke,
                cap = StrokeCap.Round,
            )
        }
        rotate(degrees = 128f + hourDeg, pivot = center) {
            drawLine(
                color = color,
                start = center,
                end = Offset(center.x, center.y - 3.3f),
                strokeWidth = handStroke,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            color = color,
            radius = lerp(1.0f, 1.35f, p),
            center = center,
        )
    }
}

/**
 * 发现图标：罗盘外环稳重舒张，内部菱形指南针选中或复点时顺滑旋转定格，中心以 EvenOdd 留出精致轴孔。
 */
@Composable
fun AnimatedDiscoverIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)
    val needleSpin = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    var wasSelected by remember { mutableStateOf(isSelected) }
    var targetSpin by remember { mutableIntStateOf(0) }
    val needlePath = remember { Path() }
    val needleEvenOddPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }

    LaunchedEffect(isSelected, pulseTick) {
        val isRetriggered = !wasSelected || pulseTick > 0
        if (initialized && isSelected && isRetriggered) {
            targetSpin += 360
            needleSpin.animateTo(
                targetValue = targetSpin.toFloat(),
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 210f),
            )
        }
        initialized = true
        wasSelected = isSelected
    }

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val emphasis = state.emphasis
        val center = Offset(12f, 12f)
        val outerRadius = 8.4f + emphasis * 0.35f
        val strokeWidth = lerp(ICON_STROKE_WIDTH, ICON_ACTIVE_STROKE_WIDTH, p)

        drawCircle(
            color = color,
            radius = outerRadius,
            center = center,
            style = Stroke(width = strokeWidth),
        )

        val needleLen = lerp(4.75f, 5.25f, p) + emphasis * 0.35f
        val needleHalfW = lerp(1.95f, 2.25f, p)
        val pivotRadius = lerp(0.85f, 1.15f, p)

        needlePath.reset()
        needlePath.moveTo(center.x, center.y - needleLen)
        needlePath.lineTo(center.x + needleHalfW, center.y)
        needlePath.lineTo(center.x, center.y + needleLen)
        needlePath.lineTo(center.x - needleHalfW, center.y)
        needlePath.close()

        rotate(degrees = 45f + needleSpin.value, pivot = center) {
            if (p > 0.01f) {
                needleEvenOddPath.reset()
                needleEvenOddPath.addPath(needlePath)
                needleEvenOddPath.addOval(
                    androidx.compose.ui.geometry.Rect(
                        center = center,
                        radius = pivotRadius,
                    )
                )
                drawPath(
                    path = needleEvenOddPath,
                    color = color.withMultipliedAlpha(p),
                    style = Fill,
                )
            }
            if (p < 0.99f) {
                val outlineAlpha = 1f - p * 0.75f
                drawPath(
                    path = needlePath,
                    color = color.withMultipliedAlpha(outlineAlpha),
                    style = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/**
 * 设置图标：6 齿外环围绕圆心顺滑累加咬合旋转 60°，齿体由空心轮廓平滑填实，中心轴孔独立微幅舒张。
 */
@Composable
fun AnimatedSettingsIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)
    val gearAngle = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    var wasSelected by remember { mutableStateOf(isSelected) }
    var targetAngle by remember { mutableIntStateOf(0) }
    val gearOuterPath = remember { buildSixToothGearPath() }
    val gearEvenOddPath = remember { Path().apply { fillType = PathFillType.EvenOdd } }

    LaunchedEffect(isSelected, pulseTick) {
        val isRetriggered = !wasSelected || pulseTick > 0
        if (initialized && isSelected && isRetriggered) {
            targetAngle += 60
            gearAngle.animateTo(
                targetValue = targetAngle.toFloat(),
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 260f),
            )
        }
        initialized = true
        wasSelected = isSelected
    }

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val hubRadius = lerp(3.15f, 3.45f, p) + state.emphasis * 0.45f
        val center = Offset(12f, 12f)

        rotate(degrees = gearAngle.value, pivot = center) {
            if (p > 0.01f) {
                gearEvenOddPath.reset()
                gearEvenOddPath.addPath(gearOuterPath)
                gearEvenOddPath.addOval(
                    androidx.compose.ui.geometry.Rect(
                        center = center,
                        radius = hubRadius,
                    )
                )
                drawPath(
                    path = gearEvenOddPath,
                    color = color.withMultipliedAlpha(p),
                    style = Fill,
                )
            }
            if (p < 0.99f) {
                val outlineAlpha = 1f - p * 0.85f
                drawPath(
                    path = gearOuterPath,
                    color = color.withMultipliedAlpha(outlineAlpha),
                    style = Stroke(width = 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(
                    color = color.withMultipliedAlpha(outlineAlpha),
                    radius = hubRadius,
                    center = center,
                    style = Stroke(width = 1.75f),
                )
            }
        }
    }
}

// endregion

// region 2. 阅读器设置 Dock 局部展开矢量图标

/**
 * 排版图标：大 T 横梁自中心向两侧展开、字干挺立；小 T 错峰自基线向上舒展拉开字号层次。
 */
@Composable
fun AnimatedTypographyIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val emphasis = state.emphasis
        val bigProgress = segmentProgress(p, 0f, 0.78f)
        val smallProgress = segmentProgress(p, 0.22f, 1f)

        val bigStroke = lerp(1.9f, 2.35f, bigProgress)
        val smallStroke = lerp(1.75f, 2.1f, smallProgress)
        val baselineY = 18.6f

        // 大 T：顶横自中心向两侧展开，竖干向上轻拔
        val bigCenterX = 8.9f
        val bigTopY = lerp(6.2f, 5.2f, bigProgress) - emphasis * 0.55f
        val bigHalfWidth = lerp(4.1f, 5.45f, bigProgress) + emphasis * 0.4f
        drawLine(
            color = color,
            start = Offset(bigCenterX - bigHalfWidth, bigTopY),
            end = Offset(bigCenterX + bigHalfWidth, bigTopY),
            strokeWidth = bigStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(bigCenterX, bigTopY),
            end = Offset(bigCenterX, baselineY),
            strokeWidth = bigStroke,
            cap = StrokeCap.Round,
        )

        // 小 T：错峰展开顶横并自基线轻盈拔起
        val smallCenterX = lerp(17.1f, 17.8f, smallProgress)
        val smallTopY = lerp(12.2f, 10.9f, smallProgress) - emphasis * 0.35f
        val smallHalfWidth = lerp(2.2f, 3.25f, smallProgress) + emphasis * 0.25f
        drawLine(
            color = color,
            start = Offset(smallCenterX - smallHalfWidth, smallTopY),
            end = Offset(smallCenterX + smallHalfWidth, smallTopY),
            strokeWidth = smallStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(smallCenterX, smallTopY),
            end = Offset(smallCenterX, baselineY),
            strokeWidth = smallStroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * 页面与主题图标：翻开的书本中央多出一页活页，选中时活页沿书脊向左上方舒展翻起。
 */
@Composable
fun AnimatedPageThemeIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)
    val leftBasePath = remember { Path() }
    val rightBasePath = remember { Path() }
    val turningLeafPath = remember { Path() }

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val emphasis = state.emphasis
        val spineTopY = 7.4f
        val spineBottomY = 19.6f
        val leftX = 3.2f
        val rightX = 20.8f
        val baseTopY = 6.2f
        val baseBottomY = 18.2f

        leftBasePath.reset()
        leftBasePath.moveTo(12f, spineTopY)
        leftBasePath.quadraticTo(7.8f, baseTopY - 0.4f, leftX, baseTopY + 0.5f)
        leftBasePath.lineTo(leftX, baseBottomY)
        leftBasePath.quadraticTo(7.8f, baseBottomY - 0.5f, 12f, spineBottomY)
        leftBasePath.close()

        rightBasePath.reset()
        rightBasePath.moveTo(12f, spineTopY)
        rightBasePath.quadraticTo(16.2f, baseTopY - 0.4f, rightX, baseTopY + 0.5f)
        rightBasePath.lineTo(rightX, baseBottomY)
        rightBasePath.quadraticTo(16.2f, baseBottomY - 0.5f, 12f, spineBottomY)
        rightBasePath.close()

        val stroke = Stroke(
            width = lerp(ICON_STROKE_WIDTH, ICON_ACTIVE_STROKE_WIDTH, p),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        if (p > 0.01f) {
            drawPath(leftBasePath, color = color.withMultipliedAlpha(p), style = Fill)
        }
        drawPath(leftBasePath, color = color, style = stroke)
        drawPath(rightBasePath, color = color, style = stroke)

        // 中央翻起的活页：随选中进度从右侧页缘向上方展开立起（透视余弦投影）
        val turnFraction = (p + emphasis * 0.14f).coerceIn(0f, 1.12f)
        val angleRad = lerp(0.18f, 1.05f, turnFraction).toDouble()
        val leafWidth = 8.4f
        val leafOuterX = 12f + (cos(angleRad) * leafWidth).toFloat()
        val leafArchLift = (sin(angleRad) * 3.4f).toFloat()
        val leafTopY = spineTopY - leafArchLift
        val leafBottomY = spineBottomY - 1.3f - leafArchLift * 0.48f

        turningLeafPath.reset()
        turningLeafPath.moveTo(12f, spineTopY)
        turningLeafPath.quadraticTo(
            (12f + leafOuterX) / 2f,
            leafTopY - 0.6f,
            leafOuterX,
            leafTopY,
        )
        turningLeafPath.lineTo(leafOuterX, leafBottomY)
        turningLeafPath.quadraticTo(
            (12f + leafOuterX) / 2f,
            leafBottomY - 0.2f,
            12f,
            spineBottomY,
        )
        turningLeafPath.close()

        val leafFillAlpha = segmentProgress(p, 0.2f, 1f) * 0.32f
        if (leafFillAlpha > 0.01f) {
            drawPath(turningLeafPath, color = color.withMultipliedAlpha(leafFillAlpha), style = Fill)
        }
        drawPath(
            path = turningLeafPath,
            color = color.withMultipliedAlpha(lerp(0.65f, 1f, p)),
            style = Stroke(width = 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * 交互控制图标：手指主体保持沉稳并在激活瞬间轻按，指尖上方双层触控波纹由内向外错峰扩散展开。
 */
@Composable
fun AnimatedControlsIcon(
    isSelected: Boolean,
    tintProvider: () -> Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    pulseTick: Int = 0,
) {
    val state = rememberAnimatedIconState(isSelected = isSelected, pulseTick = pulseTick)
    val handPath = remember { Path() }

    AnimatedVectorIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
        size = size,
    ) {
        val color = tintProvider()
        val p = state.progress
        val emphasis = state.emphasis
        val tapDepth = emphasis * 0.85f
        val fingerTip = Offset(11.3f, 8.9f + tapDepth)

        // 指尖上方双层同心触控波纹弧线：内圈舒展，外圈错峰向外绽放
        val innerArcProgress = segmentProgress(p, 0f, 0.75f)
        val outerArcProgress = segmentProgress(p, 0.25f, 1f)
        val rippleCenter = Offset(11.3f, 8.9f)

        drawTouchRippleArc(
            center = rippleCenter,
            radius = lerp(3.3f, 4.15f, innerArcProgress) + emphasis * 0.5f,
            color = color.withMultipliedAlpha(lerp(0.62f, 1f, innerArcProgress)),
            strokeWidth = lerp(1.55f, 1.8f, innerArcProgress),
        )
        if (outerArcProgress > 0.02f) {
            drawTouchRippleArc(
                center = rippleCenter,
                radius = lerp(4.4f, 6.65f, outerArcProgress) + emphasis * 0.65f,
                color = color.withMultipliedAlpha(outerArcProgress * 0.85f),
                strokeWidth = 1.6f,
            )
        }

        // 食指与手掌轮廓：保持端正不摇晃，选中态丝滑填实
        buildHandTapPath(path = handPath, tipX = fingerTip.x, tipY = fingerTip.y)
        if (p > 0.01f) {
            drawPath(handPath, color = color.withMultipliedAlpha(p), style = Fill)
        }
        drawPath(
            path = handPath,
            color = color,
            style = Stroke(
                width = lerp(ICON_STROKE_WIDTH, 1.85f, p),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

// endregion

// region 3. 矢量几何构建辅助

private fun DrawScope.drawTouchRippleArc(
    center: Offset,
    radius: Float,
    color: Color,
    strokeWidth: Float,
) {
    drawArc(
        color = color,
        startAngle = -152f,
        sweepAngle = 124f,
        useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
    )
}

private fun buildHandTapPath(path: Path, tipX: Float, tipY: Float) {
    val dx = tipX - 11.3f
    val dy = tipY - 8.9f
    path.reset()
    // 食指指尖起笔，顺时针勾勒食指、弯曲余指与手掌外廓
    path.moveTo(9.8f + dx, 14.3f + dy)
    path.lineTo(9.8f + dx, 8.9f + dy)
    path.quadraticTo(9.8f + dx, 7.2f + dy, 11.3f + dx, 7.2f + dy)
    path.quadraticTo(12.8f + dx, 7.2f + dy, 12.8f + dx, 8.9f + dy)
    path.lineTo(12.8f + dx, 12.2f + dy)
    path.lineTo(16.6f + dx, 13.4f + dy)
    path.quadraticTo(18.0f + dx, 13.9f + dy, 17.8f + dx, 15.6f + dy)
    path.lineTo(17.1f + dx, 19.3f + dy)
    path.quadraticTo(16.8f + dx, 20.6f + dy, 15.4f + dx, 20.6f + dy)
    path.lineTo(10.5f + dx, 20.6f + dy)
    path.quadraticTo(9.3f + dx, 20.6f + dy, 8.7f + dx, 19.6f + dy)
    path.lineTo(6.6f + dx, 16.0f + dy)
    path.quadraticTo(6.0f + dx, 15.0f + dy, 6.9f + dx, 14.2f + dy)
    path.quadraticTo(7.7f + dx, 13.6f + dy, 8.8f + dx, 14.2f + dy)
    path.lineTo(9.8f + dx, 14.9f + dy)
    path.close()
}

private fun buildSixToothGearPath(): Path {
    val path = Path()
    val cx = 12f
    val cy = 12f
    val teeth = 6
    val outerR = 9.35f
    val rootR = 7.05f
    val halfToothSpan = 0.205
    val rampSpan = 0.145
    val step = 2.0 * PI / teeth

    for (i in 0 until teeth) {
        val centerAngle = i * step - PI / 2.0
        val a0 = centerAngle - halfToothSpan - rampSpan
        val a1 = centerAngle - halfToothSpan
        val a2 = centerAngle + halfToothSpan
        val a3 = centerAngle + halfToothSpan + rampSpan
        val nextA0 = (i + 1) * step - PI / 2.0 - halfToothSpan - rampSpan
        val midValley = (a3 + nextA0) / 2.0

        val p0x = cx + (rootR * cos(a0)).toFloat()
        val p0y = cy + (rootR * sin(a0)).toFloat()
        val p1x = cx + (outerR * cos(a1)).toFloat()
        val p1y = cy + (outerR * sin(a1)).toFloat()
        val p2x = cx + (outerR * cos(a2)).toFloat()
        val p2y = cy + (outerR * sin(a2)).toFloat()
        val p3x = cx + (rootR * cos(a3)).toFloat()
        val p3y = cy + (rootR * sin(a3)).toFloat()
        val tipMidX = cx + ((outerR + 0.35f) * cos(centerAngle)).toFloat()
        val tipMidY = cy + ((outerR + 0.35f) * sin(centerAngle)).toFloat()
        val valleyCtrlX = cx + ((rootR - 0.15f) * cos(midValley)).toFloat()
        val valleyCtrlY = cy + ((rootR - 0.15f) * sin(midValley)).toFloat()
        val nextP0x = cx + (rootR * cos(nextA0)).toFloat()
        val nextP0y = cy + (rootR * sin(nextA0)).toFloat()

        if (i == 0) {
            path.moveTo(p0x, p0y)
        }
        path.lineTo(p1x, p1y)
        path.quadraticTo(tipMidX, tipMidY, p2x, p2y)
        path.lineTo(p3x, p3y)
        path.quadraticTo(valleyCtrlX, valleyCtrlY, nextP0x, nextP0y)
    }
    path.close()
    return path
}

// endregion

@Preview(name = "Dock Animated Icons Showcase", showBackground = true)
@Composable
private fun DockAnimatedIconsPreview() {
    AperireTheme {
        var selected by remember { mutableStateOf(true) }
        val activeColor = MaterialTheme.colorScheme.onSecondaryContainer
        val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
        val tintProvider = { if (selected) activeColor else inactiveColor }

        Surface(
            modifier = Modifier
                .clickable { selected = !selected }
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(text = if (selected) "Selected (Unfolded)" else "Unselected (Resting)")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedBookshelfIcon(isSelected = selected, tintProvider = tintProvider, contentDescription = null)
                    AnimatedHistoryIcon(isSelected = selected, tintProvider = tintProvider, contentDescription = null)
                    AnimatedSettingsIcon(isSelected = selected, tintProvider = tintProvider, contentDescription = null)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedTypographyIcon(isSelected = selected, tintProvider = tintProvider, contentDescription = null)
                    AnimatedPageThemeIcon(isSelected = selected, tintProvider = tintProvider, contentDescription = null)
                    AnimatedControlsIcon(isSelected = selected, tintProvider = tintProvider, contentDescription = null)
                }
            }
        }
    }
}
