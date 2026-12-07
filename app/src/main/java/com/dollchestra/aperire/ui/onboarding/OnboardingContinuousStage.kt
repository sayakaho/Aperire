package com.dollchestra.aperire.ui.onboarding

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.kit.AperireBrandFlowerEmblem
import kotlin.math.PI
import kotlin.math.sin

// region 1. Stage Keyframes & Bookbinding Proportions

private const val MAX_STAGE_PROGRESS = 3f
private const val STEP_TRANSITION_SEGMENTS = 3
private const val BOOK_CAMERA_DISTANCE_MULTIPLIER = 16f

private val MONOGRAPH_BASE_WIDTH = 156.dp
private val MONOGRAPH_BASE_HEIGHT = 224.dp
private val RIBBON_EXTRA_HEIGHT = 22.dp
// Reserves margin inside the offscreen graphicsLayer for cast shadow overflow and swaying ribbon tips.
private val MONOGRAPH_LAYER_BLEED = 16.dp
private val DEBOSS_FLOWER_SIZE = 304.dp

@Immutable
private data class PrintSpreadKeyframe(
    val foldXRatio: Float,
    val ruleYRatio: Float,
    val sunShaftCenterXRatio: Float,
    val sunShaftAngleDeg: Float,
    val debossXRatio: Float,
    val debossYRatio: Float,
    val debossRotationDeg: Float,
)

@Immutable
private data class MonographPoseKeyframe(
    val anchorXRatioInContent: Float,
    val fallbackTopOffsetDp: Float,
    val scale: Float,
    val rotationZDeg: Float,
    val rotationYDeg: Float,
    val alpha: Float,
    val scrollFollowFactor: Float,
    val companionSpread: Float,
    val ribbonSwayDeg: Float,
)

private val PRINT_SPREAD_KEYFRAMES = listOf(
    // 0: Welcome — Open Japanese folio spread (right 55% warm tinted leaf)
    PrintSpreadKeyframe(
        foldXRatio = 0.45f,
        ruleYRatio = 0.45f,
        sunShaftCenterXRatio = 0.72f,
        sunShaftAngleDeg = 26f,
        debossXRatio = 0.06f,
        debossYRatio = 0.88f,
        debossRotationDeg = -18f,
    ),
    // 1: Appearance — Fold tracks the docked bound specimen on the right
    PrintSpreadKeyframe(
        foldXRatio = 0.67f,
        ruleYRatio = 0.34f,
        sunShaftCenterXRatio = 0.82f,
        sunShaftAngleDeg = 31f,
        debossXRatio = 0.12f,
        debossYRatio = 0.92f,
        debossRotationDeg = 10f,
    ),
    // 2: CloudSync — Wide editorial margin sheet giving clean canvas to cloud cards
    PrintSpreadKeyframe(
        foldXRatio = 0.14f,
        ruleYRatio = 0.24f,
        sunShaftCenterXRatio = 0.34f,
        sunShaftAngleDeg = 36f,
        debossXRatio = 0.92f,
        debossYRatio = 0.86f,
        debossRotationDeg = 42f,
    ),
    // 3: Storage — Calm monograph archive spread
    PrintSpreadKeyframe(
        foldXRatio = 0.36f,
        ruleYRatio = 0.24f,
        sunShaftCenterXRatio = 0.76f,
        sunShaftAngleDeg = 22f,
        debossXRatio = 0.88f,
        debossYRatio = 0.90f,
        debossRotationDeg = 68f,
    ),
)

private val MONOGRAPH_KEYFRAMES = listOf(
    // 0: Welcome — Sculptural bunkobon resting on upper-right tinted spread
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.68f,
        fallbackTopOffsetDp = 196f,
        scale = 1.00f,
        rotationZDeg = -4.2f,
        rotationYDeg = -13f,
        alpha = 1.00f,
        scrollFollowFactor = 0.42f,
        companionSpread = 0f,
        ribbonSwayDeg = 3.5f,
    ),
    // 1: Appearance — Straightens and docks seamlessly into the measured specimen slot
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.85f,
        fallbackTopOffsetDp = 250f,
        scale = 0.60f,
        rotationZDeg = 2.0f,
        rotationYDeg = 0f,
        alpha = 1.00f,
        scrollFollowFactor = 1.00f,
        companionSpread = 0f,
        ribbonSwayDeg = -1.5f,
    ),
    // 2: CloudSync — Quiet thumbnail book silhouette beside chapter masthead
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.89f,
        fallbackTopOffsetDp = 114f,
        scale = 0.40f,
        rotationZDeg = 5.5f,
        rotationYDeg = 14f,
        alpha = 0.68f,
        scrollFollowFactor = 0.75f,
        companionSpread = 0f,
        ribbonSwayDeg = 5.0f,
    ),
    // 3: Storage — Stands upright on a hairline shelf with companion clothbound spines
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.86f,
        fallbackTopOffsetDp = 112f,
        scale = 0.44f,
        rotationZDeg = 0f,
        rotationYDeg = 0f,
        alpha = 0.92f,
        scrollFollowFactor = 0.75f,
        companionSpread = 1f,
        ribbonSwayDeg = 0f,
    ),
)

// endregion

// region 2. Public Continuous Print Stage Layers

/**
 * 纸本对开舞台背景：
 * 1) 真实书页对开双纸色调 + 中缝凹陷暗影 + 纸面拱起高光带（Paper Crown Highlight）；
 * 2) 极克制的午后书窗单斜受光面，赋予纸面自然温润空气感；
 * 3) 印刷版心发丝线、动态交点十字套准标与四角落裁切角标；
 * 4) 极低对比度棉纸盲压花影。
 */
@Composable
internal fun OnboardingPrintSpreadBackdrop(
    stageProgress: () -> Float,
    scrollParallaxPx: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val amberPair = MaterialTheme.accentColors[ExpressiveAccent.Amber]

    val foldPaperColor = remember(colorScheme, isDark) {
        if (isDark) {
            lerp(colorScheme.canvasContainer, colorScheme.surfaceContainer, 0.66f)
        } else {
            lerp(colorScheme.canvasContainer, colorScheme.surfaceContainerLow, 0.84f)
        }
    }
    val gutterShadowColor = remember(colorScheme, isDark) {
        colorScheme.onSurface.copy(alpha = if (isDark) 0.22f else 0.068f)
    }
    val paperCrownHighlight = remember(colorScheme, isDark) {
        if (isDark) {
            Color.White.copy(alpha = 0.032f)
        } else {
            Color.White.copy(alpha = 0.42f)
        }
    }
    val warmWindowShaftColor = remember(colorScheme, amberPair, isDark) {
        lerp(colorScheme.primaryContainer, amberPair.container, 0.42f)
            .copy(alpha = if (isDark) 0.065f else 0.14f)
    }
    val hairlineColor = remember(colorScheme, isDark) {
        colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.38f)
    }
    val registrationColor = remember(colorScheme, isDark) {
        colorScheme.primary.copy(alpha = if (isDark) 0.56f else 0.48f)
    }
    val debossTint = remember(colorScheme, isDark) {
        colorScheme.onSurface.copy(alpha = if (isDark) 0.048f else 0.038f)
    }
    val hostSizePx = remember { FloatArray(2) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { measured ->
                hostSizePx[0] = measured.width.toFloat()
                hostSizePx[1] = measured.height.toFloat()
            },
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    val scroll = scrollParallaxPx()
                    val frame = samplePrintSpread(progress)

                    val foldX = size.width * frame.foldXRatio
                    val ruleY = size.height * frame.ruleYRatio - scroll * 0.10f

                    // 1. 对开次级纸面
                    drawRect(
                        color = foldPaperColor,
                        topLeft = Offset(foldX, 0f),
                        size = Size((size.width - foldX).coerceAtLeast(0f), size.height),
                    )

                    // 2. 极柔单道书窗午后斜光（无边界硬感，仅烘托纸面温润质感）
                    val shaftW = size.width * 0.44f
                    val shaftL = size.maxDimension * 1.7f
                    val shaftCenter = Offset(size.width * frame.sunShaftCenterXRatio, size.height * 0.34f)
                    rotate(degrees = frame.sunShaftAngleDeg, pivot = shaftCenter) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.48f to warmWindowShaftColor,
                                1.0f to Color.Transparent,
                                startX = shaftCenter.x - shaftW * 0.5f,
                                endX = shaftCenter.x + shaftW * 0.5f,
                            ),
                            topLeft = Offset(shaftCenter.x - shaftW * 0.5f, shaftCenter.y - shaftL * 0.5f),
                            size = Size(shaftW, shaftL),
                        )
                    }

                    // 3. 真实书页中缝凹影 + 紧邻中缝的纸面拱起受光高光（Paper Crown）
                    val gutterLeftW = 14.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            1.0f to gutterShadowColor.copy(alpha = gutterShadowColor.alpha * 0.55f),
                            startX = foldX - gutterLeftW,
                            endX = foldX,
                        ),
                        topLeft = Offset(foldX - gutterLeftW, 0f),
                        size = Size(gutterLeftW, size.height),
                    )
                    val gutterRightW = 28.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to gutterShadowColor,
                            0.32f to gutterShadowColor.copy(alpha = gutterShadowColor.alpha * 0.28f),
                            0.62f to paperCrownHighlight,
                            1.0f to Color.Transparent,
                            startX = foldX,
                            endX = foldX + gutterRightW,
                        ),
                        topLeft = Offset(foldX, 0f),
                        size = Size(gutterRightW, size.height),
                    )

                    // 4. 印刷版心发丝基准线 + 动态交点十字套准标
                    val strokePx = 0.75.dp.toPx()
                    drawLine(
                        color = hairlineColor,
                        start = Offset(foldX, 0f),
                        end = Offset(foldX, size.height),
                        strokeWidth = strokePx,
                    )
                    drawLine(
                        color = hairlineColor.copy(alpha = hairlineColor.alpha * 0.85f),
                        start = Offset(0f, ruleY),
                        end = Offset(size.width, ruleY),
                        strokeWidth = strokePx,
                    )

                    val arm = 6.5.dp.toPx()
                    val ringRadius = 2.6.dp.toPx()
                    drawLine(
                        color = registrationColor,
                        start = Offset(foldX - arm, ruleY),
                        end = Offset(foldX + arm, ruleY),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = registrationColor,
                        start = Offset(foldX, ruleY - arm),
                        end = Offset(foldX, ruleY + arm),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = registrationColor,
                        radius = ringRadius,
                        center = Offset(foldX, ruleY),
                        style = Stroke(width = 0.9.dp.toPx()),
                    )

                    // 5. 版面边角极简印刷裁切角标（仅右下/左上点缀，强化独立出版物格调）
                    val margin = 16.dp.toPx()
                    val cropLen = 8.dp.toPx()
                    val cropColor = hairlineColor.copy(alpha = hairlineColor.alpha * 0.95f)
                    drawLine(
                        color = cropColor,
                        start = Offset(margin, ruleY - cropLen),
                        end = Offset(margin, ruleY),
                        strokeWidth = strokePx,
                    )
                    drawLine(
                        color = cropColor,
                        start = Offset(size.width - margin, ruleY),
                        end = Offset(size.width - margin, ruleY + cropLen),
                        strokeWidth = strokePx,
                    )
                },
        )

        // 6. 棉纸盲压花影（Blind Deboss）
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
            contentDescription = null,
            colorFilter = ColorFilter.tint(debossTint),
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(DEBOSS_FLOWER_SIZE)
                .graphicsLayer {
                    val w = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 2f
                    val h = if (hostSizePx[1] > 1f) hostSizePx[1] else size.height * 3f
                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    val scroll = scrollParallaxPx().coerceAtLeast(0f)
                    val frame = samplePrintSpread(progress)
                    translationX = w * frame.debossXRatio - size.width * 0.5f
                    translationY = h * frame.debossYRatio - size.height * 0.5f - scroll * 0.08f
                    rotationZ = frame.debossRotationDeg + scroll * 0.015f
                },
        )
    }
}

/**
 * 全流程唯一共享的精装实体文库本主角。
 * [appearanceSlotCenterInStage] 由 Step 1 样张展台实测上报，确保跨页飞行后像素级严丝合缝落位。
 */
@Composable
internal fun OnboardingSharedMonograph(
    stageProgress: () -> Float,
    scrollForStepPx: (Int) -> Float,
    tapNudgeDeg: () -> Float,
    appearanceSlotCenterYInStage: () -> Float?,
    skeuomorphicCover: Boolean,
    topSystemInset: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val maxContentWidthPx = with(density) { AdaptiveBreakpoints.EditorialContentMaxWidth.toPx() }
    val topInsetPx = with(density) { topSystemInset.toPx() }
    val hostSizePx = remember { FloatArray(2) }
    val totalLayerWidth = MONOGRAPH_BASE_WIDTH + MONOGRAPH_LAYER_BLEED * 2
    val totalLayerHeight = MONOGRAPH_BASE_HEIGHT + RIBBON_EXTRA_HEIGHT + MONOGRAPH_LAYER_BLEED * 2

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { measured ->
                hostSizePx[0] = measured.width.toFloat()
                hostSizePx[1] = measured.height.toFloat()
            },
    ) {
        // Step 3 终章：微缩书架托板线 + 两册带烫印横线的精装伴随书脊
        val storageScrollPx = { scrollForStepPx(MONOGRAPH_KEYFRAMES.lastIndex) }
        MonographShelfRule(
            stageProgress = stageProgress,
            scrollParallaxPx = storageScrollPx,
            hostSizePx = hostSizePx,
            maxContentWidthPx = maxContentWidthPx,
            topInsetPx = topInsetPx,
            modifier = Modifier.align(Alignment.TopStart),
        )
        MonographCompanionSpine(
            index = 2,
            stageProgress = stageProgress,
            scrollParallaxPx = storageScrollPx,
            hostSizePx = hostSizePx,
            maxContentWidthPx = maxContentWidthPx,
            topInsetPx = topInsetPx,
            skeuomorphicCover = skeuomorphicCover,
            modifier = Modifier.align(Alignment.TopStart),
        )
        MonographCompanionSpine(
            index = 1,
            stageProgress = stageProgress,
            scrollParallaxPx = storageScrollPx,
            hostSizePx = hostSizePx,
            maxContentWidthPx = maxContentWidthPx,
            topInsetPx = topInsetPx,
            skeuomorphicCover = skeuomorphicCover,
            modifier = Modifier.align(Alignment.TopStart),
        )

        // 主角精装实体文库本（含垂坠燕尾丝带书签、浮起日式书腰、双层立体影）
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(width = totalLayerWidth, height = totalLayerHeight)
                .graphicsLayer {
                    val hostW = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 2.5f
                    val contentW = hostW.coerceAtMost(maxContentWidthPx)
                    val contentStartX = (hostW - contentW) * 0.5f

                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    val pose = sampleMonographPose(
                        progress = progress,
                        contentStartX = contentStartX,
                        contentWidth = contentW,
                        topInsetPx = topInsetPx,
                        density = this.density,
                        measuredAppearanceSlotY = appearanceSlotCenterYInStage(),
                        scrollForStepPx = scrollForStepPx,
                    )

                    val localFrac = progress - progress.toInt().coerceAtMost(STEP_TRANSITION_SEGMENTS - 1)
                    val arcSin = sin(localFrac * PI.toFloat())
                    val arcLiftPx = -(arcSin * arcSin) * 16.dp.toPx()

                    // 视觉中心与缩放/旋转锚点均以书本本体（不含下方丝带与外圈出血）为基准
                    val bleedPx = MONOGRAPH_LAYER_BLEED.toPx()
                    val bookVisualCenterOffsetY = bleedPx + MONOGRAPH_BASE_HEIGHT.toPx() * 0.5f
                    compositingStrategy = CompositingStrategy.Offscreen
                    transformOrigin = TransformOrigin(
                        pivotFractionX = 0.5f,
                        pivotFractionY = bookVisualCenterOffsetY / size.height,
                    )
                    cameraDistance = BOOK_CAMERA_DISTANCE_MULTIPLIER * this.density
                    translationX = pose.centerX - size.width * 0.5f
                    translationY = pose.centerY - bookVisualCenterOffsetY + arcLiftPx
                    scaleX = pose.scale
                    scaleY = pose.scale
                    rotationZ = pose.rotationZDeg
                    rotationY = pose.rotationYDeg + tapNudgeDeg()
                    alpha = pose.alpha
                },
        ) {
            PhysicalMonographBook(
                skeuomorphic = skeuomorphicCover,
                ribbonSwayProvider = {
                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    sampleRibbonSway(progress) + tapNudgeDeg() * 0.35f
                },
                modifier = Modifier.padding(MONOGRAPH_LAYER_BLEED),
            )
        }
    }
}

// endregion

// region 3. Luxury Bookbinding Craft (Ribbon, Obi, Cloth, Spine & Shelf)

@Composable
private fun PhysicalMonographBook(
    skeuomorphic: Boolean,
    ribbonSwayProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val coralPair = MaterialTheme.accentColors[ExpressiveAccent.Coral]
    val coverShape = bookCoverShape(skeuomorphic)

    val pageBlockOffset by animateDpAsState(
        targetValue = if (skeuomorphic) 5.dp else 0.dp,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "monograph_page_block_offset",
    )

    val clothTop = lerp(
        colorScheme.surfaceContainerHighest,
        colorScheme.primaryContainer,
        if (isDark) 0.52f else 0.64f,
    )
    val clothBottom = lerp(clothTop, colorScheme.primary, if (isDark) 0.22f else 0.16f)
    val foilInk = lerp(colorScheme.onPrimaryContainer, colorScheme.primary, 0.28f)
    val obiSurface = if (isDark) {
        lerp(colorScheme.surfaceContainerLow, colorScheme.surfaceBright, 0.05f)
    } else {
        colorScheme.surfaceContainerLowest
    }
    val pageBlockBase = if (isDark) {
        lerp(colorScheme.surfaceContainerHigh, Color.White, 0.10f)
    } else {
        lerp(colorScheme.surfaceContainerLowest, colorScheme.surfaceContainerHigh, 0.30f)
    }
    val ribbonColor = lerp(colorScheme.primary, coralPair.onContainer, 0.35f)
    val spineDark = colorScheme.scrim.copy(alpha = if (isDark) 0.42f else 0.20f)
    val spineLight = Color.White.copy(alpha = if (isDark) 0.14f else 0.55f)
    val castShadowColor = colorScheme.scrim.copy(alpha = if (isDark) 0.44f else 0.16f)
    val contactShadowColor = colorScheme.scrim.copy(alpha = if (isDark) 0.56f else 0.22f)

    Box(modifier = modifier.fillMaxSize()) {
        MonographSilkRibbon(
            ribbonColor = ribbonColor,
            shadowColor = castShadowColor,
            swayDegProvider = ribbonSwayProvider,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 34.dp, top = MONOGRAPH_BASE_HEIGHT - 12.dp),
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT)
                .drawBehind {
                    val radius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    val spreadOffsetX = if (skeuomorphic) 8.dp.toPx() else 4.dp.toPx()
                    val spreadOffsetY = if (skeuomorphic) 14.dp.toPx() else 8.dp.toPx()
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(castShadowColor, Color.Transparent),
                            center = Offset(size.width * 0.54f + spreadOffsetX, size.height * 0.54f + spreadOffsetY),
                            radius = size.maxDimension * 0.72f,
                        ),
                        topLeft = Offset(spreadOffsetX * 0.4f, spreadOffsetY * 0.55f),
                        size = Size(size.width * 1.02f, size.height * 0.98f),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        color = contactShadowColor.copy(alpha = contactShadowColor.alpha * 0.42f),
                        topLeft = Offset(3.dp.toPx(), 5.dp.toPx()),
                        size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                        cornerRadius = radius,
                    )
                },
        ) {
            if (pageBlockOffset > 0.5.dp) {
                MonographPageBlock(
                    pageBlockBase = pageBlockBase,
                    edgeLineColor = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.46f),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = pageBlockOffset, top = pageBlockOffset),
                )
            }

            Surface(
                shape = coverShape,
                color = clothTop,
                border = BorderStroke(
                    width = 0.75.dp,
                    color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.36f else 0.32f),
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = pageBlockOffset, bottom = pageBlockOffset)
                    .clip(coverShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(clothTop, clothBottom),
                                    start = Offset(0f, 0f),
                                    end = Offset(size.width, size.height),
                                ),
                            )

                            val frameLeft = if (skeuomorphic) 20.dp.toPx() else 12.dp.toPx()
                            val frameRight = size.width - 11.dp.toPx()
                            val frameTop = 12.dp.toPx()
                            val frameBottom = size.height - 12.dp.toPx()
                            val frameColor = foilInk.copy(alpha = if (isDark) 0.28f else 0.24f)
                            drawRect(
                                color = frameColor,
                                topLeft = Offset(frameLeft, frameTop),
                                size = Size(frameRight - frameLeft, frameBottom - frameTop),
                                style = Stroke(width = 0.8.dp.toPx()),
                            )
                            val inset = 3.dp.toPx()
                            drawRect(
                                color = frameColor.copy(alpha = frameColor.alpha * 0.55f),
                                topLeft = Offset(frameLeft + inset, frameTop + inset),
                                size = Size(frameRight - frameLeft - inset * 2, frameBottom - frameTop - inset * 2),
                                style = Stroke(width = 0.6.dp.toPx()),
                            )

                            if (skeuomorphic) {
                                val grooveX = 12.dp.toPx()
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0.0f to spineDark,
                                        0.38f to spineLight.copy(alpha = spineLight.alpha * 0.30f),
                                        0.85f to Color.Transparent,
                                        startX = 0f,
                                        endX = grooveX,
                                    ),
                                    topLeft = Offset.Zero,
                                    size = Size(grooveX, size.height),
                                )
                                drawLine(
                                    color = spineDark,
                                    start = Offset(grooveX, 0f),
                                    end = Offset(grooveX, size.height),
                                    strokeWidth = 1.1.dp.toPx(),
                                )
                                drawLine(
                                    color = spineLight,
                                    start = Offset(grooveX + 1.1.dp.toPx(), 0f),
                                    end = Offset(grooveX + 1.1.dp.toPx(), size.height),
                                    strokeWidth = 0.85.dp.toPx(),
                                )
                            }
                        },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.60f)
                            .padding(
                                start = if (skeuomorphic) 18.dp else 10.dp,
                                end = 10.dp,
                                top = 16.dp,
                            ),
                    ) {
                        Text(
                            text = stringResource(R.string.app_name).uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                letterSpacing = 2.6.sp,
                                fontFamily = FontFamily.Serif,
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = foilInk.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        AperireBrandFlowerEmblem(
                            isDark = isDark,
                            modifier = Modifier.size(56.dp),
                        )
                    }

                    MonographObiBand(
                        obiSurface = obiSurface,
                        spineDark = spineDark,
                        skeuomorphic = skeuomorphic,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MonographSilkRibbon(
    ribbonColor: Color,
    shadowColor: Color,
    swayDegProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val ribbonPath = remember { Path() }
    Spacer(
        modifier = modifier
            .size(width = 16.dp, height = RIBBON_EXTRA_HEIGHT + 12.dp)
            .graphicsLayer { rotationZ = swayDegProvider() }
            .drawBehind {
                val w = size.width
                val h = size.height
                val notchDepth = 6.dp.toPx()
                ribbonPath.reset()
                ribbonPath.moveTo(0f, 0f)
                ribbonPath.lineTo(w, 0f)
                ribbonPath.lineTo(w, h)
                ribbonPath.lineTo(w * 0.5f, h - notchDepth)
                ribbonPath.lineTo(0f, h)
                ribbonPath.close()

                drawPath(path = ribbonPath, color = shadowColor.copy(alpha = shadowColor.alpha * 0.55f))
                drawPath(
                    path = ribbonPath,
                    brush = Brush.horizontalGradient(
                        0.0f to lerp(ribbonColor, Color.Black, 0.18f),
                        0.42f to lerp(ribbonColor, Color.White, 0.12f),
                        1.0f to lerp(ribbonColor, Color.Black, 0.12f),
                    ),
                )
            },
    )
}

@Composable
private fun MonographPageBlock(
    pageBlockBase: Color,
    edgeLineColor: Color,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier.drawBehind {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0.0f to lerp(pageBlockBase, Color.Black, 0.08f),
                    0.75f to pageBlockBase,
                    1.0f to lerp(pageBlockBase, Color.Black, 0.12f),
                ),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            val strokeW = 0.6.dp.toPx()
            for (i in 1..3) {
                val x = size.width - (i * 1.35f).dp.toPx()
                drawLine(
                    color = edgeLineColor,
                    start = Offset(x, 5.dp.toPx()),
                    end = Offset(x, size.height - 5.dp.toPx()),
                    strokeWidth = strokeW,
                )
            }
            val bottomLineY = size.height - 2.dp.toPx()
            drawLine(
                color = edgeLineColor,
                start = Offset(6.dp.toPx(), bottomLineY),
                end = Offset(size.width - 4.dp.toPx(), bottomLineY),
                strokeWidth = strokeW,
            )
        },
    )
}

@Composable
private fun MonographObiBand(
    obiSurface: Color,
    spineDark: Color,
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .drawBehind {
                val topShadowH = 3.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        1.0f to spineDark.copy(alpha = spineDark.alpha * 0.45f),
                        startY = -topShadowH,
                        endY = 0f,
                    ),
                    topLeft = Offset(0f, -topShadowH),
                    size = Size(size.width, topShadowH),
                )
                val bottomShadowH = 4.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to spineDark.copy(alpha = spineDark.alpha * 0.52f),
                        1.0f to Color.Transparent,
                        startY = size.height,
                        endY = size.height + bottomShadowH,
                    ),
                    topLeft = Offset(0f, size.height),
                    size = Size(size.width, bottomShadowH),
                )
            }
            .background(obiSurface)
            .drawBehind {
                val borderColor = colorScheme.outlineVariant.copy(alpha = 0.42f)
                drawLine(borderColor, Offset.Zero, Offset(size.width, 0f), strokeWidth = 0.6.dp.toPx())
                drawLine(borderColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 0.6.dp.toPx())
                if (skeuomorphic) {
                    val grooveX = 12.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to spineDark.copy(alpha = spineDark.alpha * 0.55f),
                            1.0f to Color.Transparent,
                            startX = 0f,
                            endX = grooveX,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(grooveX, size.height),
                    )
                    drawLine(
                        color = spineDark.copy(alpha = spineDark.alpha * 0.7f),
                        start = Offset(grooveX, 0f),
                        end = Offset(grooveX, size.height),
                        strokeWidth = 0.9.dp.toPx(),
                    )
                }
            }
            .padding(
                start = if (skeuomorphic) 20.dp else 14.dp,
                end = 12.dp,
                top = 10.dp,
                bottom = 10.dp,
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.onboarding_appearance_preview_book_title),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Serif,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.onboarding_appearance_preview_book_author),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        letterSpacing = 0.4.sp,
                    ),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(2.dp)
                        .background(colorScheme.primary),
                )
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(2.dp)
                        .background(colorScheme.tertiary.copy(alpha = 0.72f)),
                )
            }
        }
    }
}

@Composable
private fun MonographShelfRule(
    stageProgress: () -> Float,
    scrollParallaxPx: () -> Float,
    hostSizePx: FloatArray,
    maxContentWidthPx: Float,
    topInsetPx: Float,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val accentDot = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val shelfWidth = 108.dp

    Spacer(
        modifier = modifier
            .requiredSize(width = shelfWidth, height = 4.dp)
            .graphicsLayer {
                val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                val pose = MONOGRAPH_KEYFRAMES.last()
                val reveal = sampleCompanionSpread(progress)
                if (reveal <= 0.01f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val hostW = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 3.5f
                val contentW = hostW.coerceAtMost(maxContentWidthPx)
                val contentStartX = (hostW - contentW) * 0.5f
                val scroll = scrollParallaxPx().coerceAtLeast(0f)

                val shelfCenterX = contentStartX + contentW * pose.anchorXRatioInContent - 18.dp.toPx()
                val shelfY = topInsetPx + pose.fallbackTopOffsetDp.dp.toPx() +
                    MONOGRAPH_BASE_HEIGHT.toPx() * pose.scale * 0.5f + 4.dp.toPx() -
                    scroll * pose.scrollFollowFactor

                translationX = shelfCenterX - size.width * 0.5f
                translationY = shelfY
                scaleX = reveal
                alpha = reveal * 0.85f
            }
            .drawBehind {
                drawLine(
                    color = lineColor,
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accentDot,
                    radius = 1.8.dp.toPx(),
                    center = Offset(size.width, size.height * 0.5f),
                )
            },
    )
}

@Composable
private fun MonographCompanionSpine(
    index: Int,
    stageProgress: () -> Float,
    scrollParallaxPx: () -> Float,
    hostSizePx: FloatArray,
    maxContentWidthPx: Float,
    topInsetPx: Float,
    skeuomorphicCover: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val spineShape = remember(skeuomorphicCover) {
        if (skeuomorphicCover) {
            RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp)
        } else {
            RoundedCornerShape(6.dp)
        }
    }
    val spineColor = if (index == 1) {
        lerp(colorScheme.surfaceContainerHigh, colorScheme.secondaryContainer, 0.62f)
    } else {
        lerp(colorScheme.surfaceContainerHigh, colorScheme.tertiaryContainer, 0.56f)
    }
    val bandColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.34f else 0.26f)
    val heightScale = if (index == 1) 0.93f else 0.84f
    val lateralShiftDp = if (index == 1) -22f else -42f

    Surface(
        shape = spineShape,
        color = spineColor,
        border = BorderStroke(
            width = 0.75.dp,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.34f else 0.38f),
        ),
        modifier = modifier
            .requiredSize(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT)
            .graphicsLayer {
                val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                val reveal = sampleCompanionSpread(progress)
                if (reveal <= 0.01f) {
                    alpha = 0f
                    return@graphicsLayer
                }

                val hostW = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 2.5f
                val contentW = hostW.coerceAtMost(maxContentWidthPx)
                val contentStartX = (hostW - contentW) * 0.5f
                val scroll = scrollParallaxPx().coerceAtLeast(0f)
                val pose = MONOGRAPH_KEYFRAMES.last()

                val centerX = contentStartX + contentW * pose.anchorXRatioInContent +
                    (lateralShiftDp * reveal).dp.toPx()
                val heightDiffPx = size.height * pose.scale * (1f - heightScale) * 0.5f
                val centerY = topInsetPx + pose.fallbackTopOffsetDp.dp.toPx() + heightDiffPx -
                    scroll * pose.scrollFollowFactor

                translationX = centerX - size.width * 0.5f
                translationY = centerY - size.height * 0.5f
                scaleX = pose.scale * 0.92f
                scaleY = pose.scale * heightScale
                rotationZ = (-1.8f * index) * reveal
                alpha = pose.alpha * reveal * (if (index == 1) 0.90f else 0.74f)
            },
    ) {
        // 精装书脊烫印横线装饰（Raised Spine Bands）
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val spineBandW = 36.dp.toPx()
                    val strokeW = 1.4.dp.toPx()
                    listOf(0.14f, 0.19f, 0.80f, 0.85f).forEach { yRatio ->
                        val y = size.height * yRatio
                        drawLine(
                            color = bandColor,
                            start = Offset(4.dp.toPx(), y),
                            end = Offset(spineBandW, y),
                            strokeWidth = strokeW,
                        )
                    }
                },
        )
    }
}

// endregion

// region 4. Continuous Keyframe Samplers

private data class ResolvedMonographPose(
    val centerX: Float,
    val centerY: Float,
    val scale: Float,
    val rotationZDeg: Float,
    val rotationYDeg: Float,
    val alpha: Float,
)

private fun samplePrintSpread(progress: Float): PrintSpreadKeyframe {
    val idx = progress.toInt().coerceIn(0, PRINT_SPREAD_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    val a = PRINT_SPREAD_KEYFRAMES[idx]
    val b = PRINT_SPREAD_KEYFRAMES[idx + 1]
    return PrintSpreadKeyframe(
        foldXRatio = lerp(a.foldXRatio, b.foldXRatio, t),
        ruleYRatio = lerp(a.ruleYRatio, b.ruleYRatio, t),
        sunShaftCenterXRatio = lerp(a.sunShaftCenterXRatio, b.sunShaftCenterXRatio, t),
        sunShaftAngleDeg = lerp(a.sunShaftAngleDeg, b.sunShaftAngleDeg, t),
        debossXRatio = lerp(a.debossXRatio, b.debossXRatio, t),
        debossYRatio = lerp(a.debossYRatio, b.debossYRatio, t),
        debossRotationDeg = lerp(a.debossRotationDeg, b.debossRotationDeg, t),
    )
}

private fun sampleMonographPose(
    progress: Float,
    contentStartX: Float,
    contentWidth: Float,
    topInsetPx: Float,
    density: Float,
    measuredAppearanceSlotY: Float?,
    scrollForStepPx: (Int) -> Float,
): ResolvedMonographPose {
    val idx = progress.toInt().coerceIn(0, MONOGRAPH_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    val a = MONOGRAPH_KEYFRAMES[idx]
    val b = MONOGRAPH_KEYFRAMES[idx + 1]

    // Appearance 书槽右边缘距离内容区右端固定为 20dp padding + 58dp 半槽宽，首帧即精确无漂移
    val appearanceSlotOffsetFromRightPx = 78f * density

    fun resolveCenter(stepIndex: Int, keyframe: MonographPoseKeyframe): Offset {
        val scrollOffset = scrollForStepPx(stepIndex).coerceAtLeast(0f) * keyframe.scrollFollowFactor
        if (stepIndex == 1) {
            val baseY = measuredAppearanceSlotY ?: (topInsetPx + keyframe.fallbackTopOffsetDp * density)
            return Offset(
                x = contentStartX + contentWidth - appearanceSlotOffsetFromRightPx,
                y = baseY - scrollOffset,
            )
        }
        return Offset(
            x = contentStartX + contentWidth * keyframe.anchorXRatioInContent,
            y = topInsetPx + keyframe.fallbackTopOffsetDp * density - scrollOffset,
        )
    }

    val centerA = resolveCenter(idx, a)
    val centerB = resolveCenter(idx + 1, b)
    return ResolvedMonographPose(
        centerX = lerp(centerA.x, centerB.x, t),
        centerY = lerp(centerA.y, centerB.y, t),
        scale = lerp(a.scale, b.scale, t),
        rotationZDeg = lerp(a.rotationZDeg, b.rotationZDeg, t),
        rotationYDeg = lerp(a.rotationYDeg, b.rotationYDeg, t),
        alpha = lerp(a.alpha, b.alpha, t),
    )
}

private fun sampleCompanionSpread(progress: Float): Float {
    val idx = progress.toInt().coerceIn(0, MONOGRAPH_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    return lerp(MONOGRAPH_KEYFRAMES[idx].companionSpread, MONOGRAPH_KEYFRAMES[idx + 1].companionSpread, t)
}

private fun sampleRibbonSway(progress: Float): Float {
    val idx = progress.toInt().coerceIn(0, MONOGRAPH_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    return lerp(MONOGRAPH_KEYFRAMES[idx].ribbonSwayDeg, MONOGRAPH_KEYFRAMES[idx + 1].ribbonSwayDeg, t)
}

// endregion
