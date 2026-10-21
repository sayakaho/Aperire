package com.dollchestra.aperire.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R

/* =========================================================================
 * 1. 页面级脚手架 (AperireScaffold)
 * ========================================================================= */

/**
 * Aperire 页面级脚手架默认行为与样式配置。
 */
object AperireScaffoldDefaults {
    /** 页面标准沉静低对比画布底色。 */
    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainer

    /** 默认内容安全内边距 WindowInsets。 */
    val contentWindowInsets: WindowInsets
        @Composable get() = ScaffoldDefaults.contentWindowInsets
}

/**
 * Aperire 全局统一页面脚手架。
 *
 * 核心设计约定：
 * 1. 默认底色收口为沉静柔和的 [MaterialTheme.colorScheme.surfaceContainer]，
 *    使内部的浮岛卡片与分段列表（采用 surfaceBright）天然凸显；
 * 2. 默认填满可用屏幕 ([Modifier.fillMaxSize])；
 * 3. 保持官方 Scaffold 的所有槽位能力（topBar, bottomBar, snackbarHost 等）；
 * 4. 特殊页面（如全屏毛玻璃、阅读器沉浸模式）支持显式传入 [containerColor] 进行覆盖。
 *
 * @param modifier 外部布局修饰符
 * @param topBar 页面顶部应用栏插槽 Composable
 * @param bottomBar 页面底部导航栏或控制条插槽 Composable
 * @param snackbarHost 轻量提示条插槽 Composable
 * @param floatingActionButton 悬浮操作按钮插槽 Composable
 * @param floatingActionButtonPosition 悬浮按钮在屏幕上的定位方式（默认为右下角 [FabPosition.End]）
 * @param containerColor 脚手架画布背景底色（默认为 [AperireScaffoldDefaults.containerColor]）
 * @param contentColor 内容默认绘制颜色
 * @param contentWindowInsets 系统窗口边距策略
 * @param content 页面主体内容 Composable，提供经过 topBar/bottomBar 计算后的 [PaddingValues]
 */
@Composable
fun AperireScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = AperireScaffoldDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    contentWindowInsets: WindowInsets = AperireScaffoldDefaults.contentWindowInsets,
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = topBar,
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
        floatingActionButtonPosition = floatingActionButtonPosition,
        containerColor = containerColor,
        contentColor = contentColor,
        contentWindowInsets = contentWindowInsets,
        content = content
    )
}

/* =========================================================================
 * 2. 统一沉浸顶栏 (AperireTopAppBar - 垂直梯度消融羽化)
 * ========================================================================= */

/**
 * Aperire 全局统一沉浸式顶栏。
 *
 * 核心设计约定：
 * 1. 初始未滚动状态完全透明，无缝透出底层 [AperireScaffold] 的 surfaceContainer 画布；
 * 2. 内容向上滚动时，顶栏背景启用垂直梯度消融羽化（Vertical Gradient Falloff）：
 *    - 顶部 0% ~ 85% 高度（状态栏与标题区）：实体遮蔽，彻底阻断下方文字与杂色穿透；
 *    - 底部 85% ~ 100% 高度：快速羽化消融至完全透明，与下方的浮动坞及内容形成优雅呼吸感；
 * 3. 纯原生 Brush.verticalGradient 绘制，零外部依赖，GPU 硬件级高帧率合成。
 *
 * @param title 顶栏标题 Composable
 * @param modifier 外部布局修饰符
 * @param onBack 快捷返回回调（当 [navigationIcon] 为 null 且 [onBack] 不为 null 时自动生成标准返回按钮）
 * @param navigationIcon 导航区自定义图标插槽 Composable
 * @param actions 顶栏右侧操作按钮组插槽 Composable
 * @param windowInsets 系统窗口内边距（默认为 [TopAppBarDefaults.windowInsets]）
 * @param colors 顶栏颜色方案，为 null 时自动使用沉浸式透明+动态渐变方案
 * @param scrollBehavior 滚动行为关联状态 [TopAppBarScrollBehavior]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    val fraction = scrollBehavior?.state?.overlappedFraction ?: 0f
    val solidColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val gradientBrush = remember(fraction, solidColor) {
        val currentAlpha = fraction.coerceIn(0f, 1f)
        Brush.verticalGradient(
            0.00f to solidColor.copy(alpha = currentAlpha),
            0.85f to solidColor.copy(alpha = currentAlpha),
            1.00f to solidColor.copy(alpha = 0f)
        )
    }

    val defaultColors = TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val resolvedNavigationIcon: @Composable () -> Unit = when {
        navigationIcon != null -> navigationIcon
        onBack != null -> {
            {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
        }
        else -> { {} }
    }

    TopAppBar(
        title = title,
        navigationIcon = resolvedNavigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        scrollBehavior = scrollBehavior,
        colors = colors ?: defaultColors,
        modifier = modifier.drawBehind {
            if (fraction > 0.001f) {
                drawRect(brush = gradientBrush)
            }
        }
    )
}

/* =========================================================================
 * 3. 页面分区结构标题 (SectionHeader)
 * ========================================================================= */

/**
 * 分区小标题，标准搭配分段列表（SegmentedList）或内容卡片组使用。
 *
 * @param title 分区标题文案
 * @param modifier 外部布局修饰符
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 6.dp, top = 8.dp, bottom = 4.dp)
    )
}
