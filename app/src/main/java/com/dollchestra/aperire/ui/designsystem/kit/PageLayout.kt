package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

enum class AperireTopBarTier {
    Primary,
    Secondary,
}

enum class AperireBottomInset {
    SystemBar,
    MainFloatingBar,
}

object AperireScaffoldDefaults {
    val containerColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainer

    // 仅避让顶部状态栏，让列表与舞台画布天然通底至系统导航手势区。
    val contentWindowInsets: WindowInsets
        @Composable get() = WindowInsets.statusBars

    val ContentHorizontalPadding: Dp = 16.dp
    val TopBarContentSpacing: Dp = 8.dp
    val BottomContentSpacing: Dp = 32.dp
    val MainTabBottomContentSpacing: Dp = 16.dp
    val FeatherBleed: Dp = 20.dp
    val TopBarFadeInset: Dp = 8.dp
    val SubHeaderFeatherBleed: Dp = 14.dp
    val SubHeaderFadeInset: Dp = 4.dp
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireScaffold(
    title: String,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: (@Composable () -> Unit)? = null,
    subHeader: @Composable () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
    featherEnabled: Boolean = true,
    featherBleed: Dp = AperireScaffoldDefaults.FeatherBleed,
    bottomInset: AperireBottomInset = AperireBottomInset.SystemBar,
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = AperireScaffoldDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    contentWindowInsets: WindowInsets = AperireScaffoldDefaults.contentWindowInsets,
    contentHorizontalPadding: Dp = AperireScaffoldDefaults.ContentHorizontalPadding,
    contentTopSpacing: Dp = AperireScaffoldDefaults.TopBarContentSpacing,
    contentBottomSpacing: Dp? = null,
    content: @Composable (contentPadding: PaddingValues) -> Unit
) {
    AperireScaffold(
        title = { Text(title) },
        modifier = modifier,
        tier = tier,
        onBack = onBack,
        actions = actions,
        navigationIcon = navigationIcon,
        subHeader = subHeader,
        scrollBehavior = scrollBehavior,
        featherEnabled = featherEnabled,
        featherBleed = featherBleed,
        bottomInset = bottomInset,
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
        floatingActionButtonPosition = floatingActionButtonPosition,
        containerColor = containerColor,
        contentColor = contentColor,
        contentWindowInsets = contentWindowInsets,
        contentHorizontalPadding = contentHorizontalPadding,
        contentTopSpacing = contentTopSpacing,
        contentBottomSpacing = contentBottomSpacing,
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@JvmName("AperireScaffoldWithComposableTitle")
@Composable
fun AperireScaffold(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: (@Composable () -> Unit)? = null,
    subHeader: @Composable () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
    featherEnabled: Boolean = true,
    featherBleed: Dp = AperireScaffoldDefaults.FeatherBleed,
    bottomInset: AperireBottomInset = AperireBottomInset.SystemBar,
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    floatingActionButtonPosition: FabPosition = FabPosition.End,
    containerColor: Color = AperireScaffoldDefaults.containerColor,
    contentColor: Color = contentColorFor(containerColor),
    contentWindowInsets: WindowInsets = AperireScaffoldDefaults.contentWindowInsets,
    contentHorizontalPadding: Dp = AperireScaffoldDefaults.ContentHorizontalPadding,
    contentTopSpacing: Dp = AperireScaffoldDefaults.TopBarContentSpacing,
    contentBottomSpacing: Dp? = null,
    content: @Composable (contentPadding: PaddingValues) -> Unit
) {
    var topBarHeightPx by remember { mutableIntStateOf(0) }
    var totalHeaderHeightPx by remember { mutableIntStateOf(0) }

    val rawFraction = if (featherEnabled) {
        scrollBehavior.state.overlappedFraction.coerceIn(0f, 1f)
    } else {
        0f
    }
    val featherAlpha by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "aperire_header_feather_alpha"
    )

    val scaffoldModifier = if (featherEnabled) {
        modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    } else {
        modifier.fillMaxSize()
    }

    Scaffold(
        modifier = scaffoldModifier,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { totalHeaderHeightPx = it.height }
            ) {
                AperireTopAppBar(
                    title = title,
                    tier = tier,
                    onBack = onBack,
                    navigationIcon = navigationIcon,
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                    featherEnabled = false,
                    modifier = Modifier.onSizeChanged { topBarHeightPx = it.height }
                )
                subHeader()
            }
        },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        floatingActionButton = floatingActionButton,
        floatingActionButtonPosition = floatingActionButtonPosition,
        containerColor = containerColor,
        contentColor = contentColor,
        contentWindowInsets = contentWindowInsets,
        content = { innerPadding ->
            val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
            val resolvedBottomBase = when (bottomInset) {
                AperireBottomInset.SystemBar -> navBarsBottom
                AperireBottomInset.MainFloatingBar -> maxOf(navBarsBottom, mandatoryGesturesBottom) +
                    DockMetrics.Height + DockMetrics.BottomMargin + DockMetrics.ContentGap
            }
            val resolvedBottomSpacing = contentBottomSpacing ?: when (bottomInset) {
                AperireBottomInset.SystemBar -> AperireScaffoldDefaults.BottomContentSpacing
                AperireBottomInset.MainFloatingBar -> AperireScaffoldDefaults.MainTabBottomContentSpacing
            }
            val pageContentPadding = remember(
                innerPadding,
                contentHorizontalPadding,
                contentTopSpacing,
                resolvedBottomBase,
                resolvedBottomSpacing
            ) {
                PaddingValues(
                    start = contentHorizontalPadding,
                    end = contentHorizontalPadding,
                    top = innerPadding.calculateTopPadding() + contentTopSpacing,
                    bottom = maxOf(innerPadding.calculateBottomPadding(), resolvedBottomBase) + resolvedBottomSpacing
                )
            }

            val featherColor = MaterialTheme.colorScheme.surfaceContainerHigh

            Box(modifier = Modifier.fillMaxSize()) {
                content(pageContentPadding)

                // 在滚动舞台上方、透明 TopBar+subHeader 下方绘制无碰撞羽化层，突破 topBar 测量边界防裁剪。
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val alpha = featherAlpha.coerceIn(0f, 1f)
                            if (alpha <= 0.001f || totalHeaderHeightPx <= 0) return@drawBehind

                            val hasSubHeader = totalHeaderHeightPx > topBarHeightPx + 2
                            val fadeStartPx = if (hasSubHeader) {
                                (topBarHeightPx.toFloat() - AperireScaffoldDefaults.SubHeaderFadeInset.toPx()).coerceAtLeast(0f)
                            } else {
                                (totalHeaderHeightPx.toFloat() - AperireScaffoldDefaults.TopBarFadeInset.toPx()).coerceAtLeast(0f)
                            }
                            val effectiveBleedPx = if (hasSubHeader) {
                                minOf(featherBleed.toPx(), AperireScaffoldDefaults.SubHeaderFeatherBleed.toPx())
                            } else {
                                featherBleed.toPx()
                            }
                            val fadeEndPx = (totalHeaderHeightPx.toFloat() + effectiveBleedPx).coerceAtLeast(fadeStartPx + 1f)
                            val startFraction = (fadeStartPx / fadeEndPx).coerceIn(0f, 0.96f)
                            val span = 1f - startFraction

                            val brush = Brush.verticalGradient(
                                0.00f to featherColor.copy(alpha = alpha),
                                startFraction to featherColor.copy(alpha = alpha),
                                (startFraction + span * 0.38f) to featherColor.copy(alpha = alpha * 0.78f),
                                (startFraction + span * 0.72f) to featherColor.copy(alpha = alpha * 0.32f),
                                1.00f to featherColor.copy(alpha = 0f),
                                startY = 0f,
                                endY = fadeEndPx
                            )
                            drawRect(
                                brush = brush,
                                size = Size(size.width, fadeEndPx)
                            )
                        }
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    featherEnabled: Boolean = true,
) {
    val rawFraction = if (featherEnabled) {
        scrollBehavior?.state?.overlappedFraction?.coerceIn(0f, 1f) ?: 0f
    } else {
        0f
    }
    val featherAlpha by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "aperire_topbar_feather_alpha"
    )
    val solidColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val defaultColors = TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val titleStyle = when (tier) {
        AperireTopBarTier.Primary -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
        AperireTopBarTier.Secondary -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
    }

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
        title = {
            ProvideTextStyle(value = titleStyle) {
                title()
            }
        },
        navigationIcon = resolvedNavigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        scrollBehavior = scrollBehavior,
        colors = colors ?: defaultColors,
        modifier = modifier.drawBehind {
            val alpha = featherAlpha.coerceIn(0f, 1f)
            if (featherEnabled && alpha > 0.001f) {
                val bleedPx = AperireScaffoldDefaults.FeatherBleed.toPx()
                val fadeStartPx = (size.height - AperireScaffoldDefaults.TopBarFadeInset.toPx()).coerceAtLeast(0f)
                val fadeEndPx = (size.height + bleedPx).coerceAtLeast(fadeStartPx + 1f)
                val startFraction = (fadeStartPx / fadeEndPx).coerceIn(0f, 0.96f)
                val span = 1f - startFraction
                val brush = Brush.verticalGradient(
                    0.00f to solidColor.copy(alpha = alpha),
                    startFraction to solidColor.copy(alpha = alpha),
                    (startFraction + span * 0.38f) to solidColor.copy(alpha = alpha * 0.78f),
                    (startFraction + span * 0.72f) to solidColor.copy(alpha = alpha * 0.32f),
                    1.00f to solidColor.copy(alpha = 0f),
                    startY = 0f,
                    endY = fadeEndPx
                )
                drawRect(
                    brush = brush,
                    size = Size(size.width, fadeEndPx)
                )
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    featherEnabled: Boolean = true,
) {
    AperireTopAppBar(
        title = { Text(title) },
        modifier = modifier,
        tier = tier,
        onBack = onBack,
        navigationIcon = navigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        colors = colors,
        scrollBehavior = scrollBehavior,
        featherEnabled = featherEnabled,
    )
}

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

@Preview(name = "Page Layout & TopAppBar - Light", showBackground = true)
@Composable
private fun PageLayoutPreview() {
    AperireTheme {
        AperireScaffold(
            title = "设置",
            onBack = {},
            actions = {
                IconButton(onClick = {}) {
                    Icon(Icons.Default.MoreVert, contentDescription = null)
                }
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                SectionHeader("阅读器偏好")
            }
        }
    }
}

@Preview(name = "Page Layout & TopAppBar - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PageLayoutDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AperireScaffold(
            title = "外观与排版",
            onBack = {}
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                SectionHeader("字体设置")
            }
        }
    }
}
