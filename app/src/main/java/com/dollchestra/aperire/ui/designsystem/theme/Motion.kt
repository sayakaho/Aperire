package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

object MotionTokens {
    /** 主动交互微回弹：通用卡片点击缩放、浮动 Dock 显隐 */
    fun <T> bouncyInteractive(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** 平稳贴合无回弹：列表重排、容器展开与平滑位移 */
    fun <T> smoothPlacement(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** 敏捷微交互微弹：开关切换、图标翻转、选中胶囊滑动 */
    fun <T> snappyToggle(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium
    )

    val BouncyInteractiveFloat = bouncyInteractive<Float>()
    val SmoothPlacementFloat = smoothPlacement<Float>()
    val SnappyNoBounceFloat = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 900f,
    )
    val SmoothPlacementIntOffset = smoothPlacement<IntOffset>()
    val SmoothPlacementIntSize = smoothPlacement<IntSize>()
    /** 列表/网格卡片重排位移：无回弹且刚度略低于 SmoothPlacement，使跨行跨列换位轨迹清晰可感知。 */
    val ItemReorderPlacement = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 320f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    /** 列表/网格条目退场淡出：快于淡入以便退场卡片利落让位，避免与移入卡片长时间重叠。 */
    val ItemReorderFadeOut = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )
    val SmoothPlacementOffset = spring<Offset>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = Offset.VisibilityThreshold
    )
    val SnappyToggleFloat = snappyToggle<Float>()

    val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val M3DecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val M3AccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 无回弹先快后慢的轻微横向切换，适用于同级内容翻页与日期切页。 */
    fun horizontalSlideTransition(
        direction: Int,
        slideRatio: Float = 0.15f,
        clip: Boolean = false,
    ): ContentTransform = ContentTransform(
        targetContentEnter = fadeIn(animationSpec = SmoothPlacementFloat) +
            slideInHorizontally(
                animationSpec = SmoothPlacementIntOffset,
                initialOffsetX = { (it * slideRatio * direction).toInt() },
            ),
        initialContentExit = fadeOut(animationSpec = SmoothPlacementFloat) +
            slideOutHorizontally(
                animationSpec = SmoothPlacementIntOffset,
                targetOffsetX = { (-it * slideRatio * direction).toInt() },
            ),
        sizeTransform = SizeTransform(
            clip = clip,
            sizeAnimationSpec = { _, _ -> SmoothPlacementIntSize },
        ),
    )
}
