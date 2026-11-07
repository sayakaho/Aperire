package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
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
    val SmoothPlacementIntOffset = smoothPlacement<IntOffset>()
    val SmoothPlacementIntSize = smoothPlacement<IntSize>()
    val SmoothPlacementOffset = spring<Offset>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = Offset.VisibilityThreshold
    )
    val SnappyToggleFloat = snappyToggle<Float>()

    val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val M3DecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val M3AccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}
