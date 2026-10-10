package com.dollchestra.aperire.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Aperire 全局物理动效令牌 (PixelMotion)
 * 严格遵从 MD3E 规范，以物理弹簧 (Spring Physics) 代替线性时间曲线，确保触觉反馈一致性。
 */
object MotionTokens {
    /**
     * 主动交互与回弹令牌 (BouncyInteractive):
     * 中等弹性微回弹，用于卡片点击/缩放、微交互展开、浮动 Dock 显隐。
     */
    fun <T> bouncyInteractive(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * 平稳贴合令牌 (SmoothPlacement):
     * 无回弹平滑位移，用于全屏页面导航 (Shared Axis)、列表重排 (animateItem)、抽屉滑动。
     */
    fun <T> smoothPlacement(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * 敏捷微交互令牌 (SnappyToggle):
     * 高刚度微弹性，用于状态开关微回弹、图标 180° 翻转、边框弹性弹出。
     */
    fun <T> snappyToggle(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium
    )

    /**
     * 阻尼柔和令牌 (SubtleSquash):
     * 低刚度高阻尼，用于手势边缘阻尼拉伸、过冲形变恢复。
     */
    fun <T> subtleSquash(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessVeryLow
    )

    // 常用类型特化实例（避免重复创建）
    val BouncyInteractiveFloat = bouncyInteractive<Float>()
    val SmoothPlacementFloat = smoothPlacement<Float>()
    val SmoothPlacementIntOffset = smoothPlacement<IntOffset>()
    val SmoothPlacementDp = smoothPlacement<Dp>()
    val SnappyToggleFloat = snappyToggle<Float>()
    val SnappyToggleDp = snappyToggle<Dp>()

    // MD3E 标准缓动曲线 (仅在与 Android 系统级规范强绑定或时间类过渡时使用)
    val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val M3DecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val M3AccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}
