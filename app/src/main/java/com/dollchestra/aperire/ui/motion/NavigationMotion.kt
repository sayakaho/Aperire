package com.dollchestra.aperire.ui.motion

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/**
 * 导航层页面转场规范 (Navigation Shared Axis & Parallax)
 * 实现 MD3E 横向非对称视差共享轴转场与二级设置页面路由注册。
 */
object NavigationMotionDefaults {
    /**
     * 前进转场：进入目标页面
     * 目标页从屏幕宽度的 +38% 深度滑入，配合无弹性平稳弹簧 (SmoothPlacement) 与淡入，营造非对称纵深感。
     */
    val SubSettingsEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Start,
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffset = { (it * 0.38f).toInt() }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement())
    }

    /**
     * 前进转场：退出源页面
     * 源页面仅向左微移 -20% 并淡出，作为视差背景层退入后景。
     */
    val SubSettingsExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.Start,
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffset = { (it * 0.20f).toInt() }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
    }

    /**
     * 返回转场：重新进入前序页面
     * 前序页面从左侧 -20% 处轻微滑回并淡入。
     */
    val SubSettingsPopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.End,
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffset = { (it * 0.20f).toInt() }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement())
    }

    /**
     * 返回转场：退出当前页面
     * 当前页面向右退出 +38% 距离并淡出。
     */
    val SubSettingsPopExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(
            towards = AnimatedContentTransitionScope.SlideDirection.End,
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffset = { (it * 0.38f).toInt() }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
    }
}

/**
 * 快捷注册具有统一 MD3E 非对称视差转场的二级设置页面路由。
 * 消除 NavGraph 中重复书写 enterTransition/exitTransition 等 25 行转场代码。
 */
inline fun <reified T : Any> NavGraphBuilder.subSettingsComposable(
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit
) {
    composable<T>(
        enterTransition = NavigationMotionDefaults.SubSettingsEnter,
        exitTransition = NavigationMotionDefaults.SubSettingsExit,
        popEnterTransition = NavigationMotionDefaults.SubSettingsPopEnter,
        popExitTransition = NavigationMotionDefaults.SubSettingsPopExit,
        content = content
    )
}
