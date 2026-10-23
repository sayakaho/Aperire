package com.dollchestra.aperire.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.settings.AppearanceSettings
import com.dollchestra.aperire.domain.model.settings.DarkModePreference
import com.dollchestra.aperire.ui.theme.AperireTheme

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
 * 默认底色为沉静柔和的 [MaterialTheme.colorScheme.surfaceContainer]，使内部卡片与分段列表天然凸显。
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
 * 滚动时启用垂直梯度消融羽化，顶部遮蔽内容，底部快速羽化至完全透明。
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
 * 分区小标题，标准搭配分段列表或卡片组使用。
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

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Page Layout & TopAppBar - Light", showBackground = true)
@Composable
private fun PageLayoutPreview() {
    AperireTheme {
        AperireScaffold(
            topBar = {
                AperireTopAppBar(
                    title = { Text("设置") },
                    onBack = {},
                    actions = {
                        IconButton(onClick = {}) {
                            Icon(Icons.Default.MoreVert, contentDescription = null)
                        }
                    }
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp)
            ) {
                SectionHeader("阅读器偏好")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Page Layout & TopAppBar - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PageLayoutDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AperireScaffold(
            topBar = {
                AperireTopAppBar(
                    title = { Text("外观与排版") },
                    onBack = {}
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp)
            ) {
                SectionHeader("字体设置")
            }
        }
    }
}

