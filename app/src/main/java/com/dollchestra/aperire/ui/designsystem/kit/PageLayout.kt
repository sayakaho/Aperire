package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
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
    val ExtendedHeaderFeatherBleed: Dp = 14.dp
    val ExtendedHeaderFadeInset: Dp = 4.dp

    val CollapsingTitleRange: Dp = 58.dp
    const val CollapsingTitleExpandedScale: Float = 1.30f
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireScaffold(
    title: String,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: (@Composable () -> Unit)? = null,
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
        collapsingTitle = collapsingTitle,
        onBack = onBack,
        actions = actions,
        navigationIcon = navigationIcon,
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

private class IntRef(var value: Int = 0)

private val DefaultTopBarHeight = 64.dp
private val FabEdgeSpacing = 16.dp

@Stable
private class DynamicScaffoldPaddingValues(
    horizontalPadding: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
) : PaddingValues {
    var horizontalState: MutableState<Dp> = mutableStateOf(horizontalPadding)
    var topState: MutableState<Dp> = mutableStateOf(topPadding)
    var bottomState: MutableState<Dp> = mutableStateOf(bottomPadding)

    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = horizontalState.value
    override fun calculateTopPadding(): Dp = topState.value
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = horizontalState.value
    override fun calculateBottomPadding(): Dp = bottomState.value
}

@OptIn(ExperimentalMaterial3Api::class)
@JvmName("AperireScaffoldWithComposableTitle")
@Composable
fun AperireScaffold(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    tier: AperireTopBarTier = AperireTopBarTier.Secondary,
    collapsingTitle: Boolean = false,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    navigationIcon: (@Composable () -> Unit)? = null,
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
    val density = LocalDensity.current
    val topBarHeightRef = remember { IntRef() }

    val navigationBarsInsets = WindowInsets.navigationBars
    val navBarsBottom = navigationBarsInsets.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val topBarInsetTop = TopAppBarDefaults.windowInsets.asPaddingValues().calculateTopPadding()
    val resolvedBottomBase = when (bottomInset) {
        AperireBottomInset.SystemBar -> navBarsBottom
        AperireBottomInset.MainFloatingBar -> maxOf(navBarsBottom, mandatoryGesturesBottom) +
            DockMetrics.Height + DockMetrics.BottomMargin + DockMetrics.ContentGap
    }
    val resolvedBottomSpacing = contentBottomSpacing ?: when (bottomInset) {
        AperireBottomInset.SystemBar -> AperireScaffoldDefaults.BottomContentSpacing
        AperireBottomInset.MainFloatingBar -> AperireScaffoldDefaults.MainTabBottomContentSpacing
    }

    val measuredTopBarDp = remember { mutableStateOf(topBarInsetTop + DefaultTopBarHeight) }
    val measuredBottomBarDp = remember { mutableStateOf(0.dp) }

    val targetTopPadding = measuredTopBarDp.value + contentTopSpacing
    val targetBottomPadding = maxOf(measuredBottomBarDp.value, resolvedBottomBase) + resolvedBottomSpacing
    val pageContentPadding = remember {
        DynamicScaffoldPaddingValues(
            horizontalPadding = contentHorizontalPadding,
            topPadding = targetTopPadding,
            bottomPadding = targetBottomPadding,
        )
    }
    pageContentPadding.horizontalState.value = contentHorizontalPadding
    pageContentPadding.topState.value = targetTopPadding
    pageContentPadding.bottomState.value = targetBottomPadding

    val scaffoldModifier = if (featherEnabled) {
        modifier
            .fillMaxSize()
            .background(containerColor)
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    } else {
        modifier
            .fillMaxSize()
            .background(containerColor)
    }

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Layout(
            modifier = scaffoldModifier,
            contents = listOf(
                { content(pageContentPadding) },
                {
                    if (featherEnabled) {
                        AperireHeaderFeatherOverlay(
                            scrollBehavior = scrollBehavior,
                            headerHeightPxProvider = { topBarHeightRef.value },
                            featherBleed = featherBleed,
                        )
                    }
                },
                {
                    AperireTopAppBar(
                        title = if (collapsingTitle) ({}) else title,
                        tier = tier,
                        collapsingTitle = false,
                        onBack = onBack,
                        navigationIcon = navigationIcon,
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                        featherEnabled = false,
                        modifier = Modifier.onSizeChanged { size ->
                            topBarHeightRef.value = size.height
                            val newTopDp = with(density) { size.height.toDp() }
                            if (abs(newTopDp.value - measuredTopBarDp.value.value) > 0.5f) {
                                measuredTopBarDp.value = newTopDp
                            }
                        }
                    )
                },
                {
                    Box(
                        modifier = Modifier.onSizeChanged { size ->
                            val newBottomDp = with(density) { size.height.toDp() }
                            if (abs(newBottomDp.value - measuredBottomBarDp.value.value) > 0.5f) {
                                measuredBottomBarDp.value = newBottomDp
                            }
                        }
                    ) {
                        bottomBar()
                    }
                },
                { snackbarHost() },
                { floatingActionButton() },
                {
                    if (collapsingTitle) {
                        val titleStyle = when (tier) {
                            AperireTopBarTier.Primary -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                            AperireTopBarTier.Secondary -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        }
                        CollapsingMorphingTitle(
                            title = title,
                            scrollBehavior = scrollBehavior,
                            hasNavigationIcon = navigationIcon != null || onBack != null,
                            topBarInsetTop = topBarInsetTop,
                            titleStyle = titleStyle,
                        )
                    }
                },
            ),
        ) { measurables, constraints ->
            val layoutWidth = constraints.maxWidth
            val layoutHeight = constraints.maxHeight
            val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)

            val contentMeasurables = measurables[0]
            val featherMeasurables = measurables[1]
            val topBarMeasurables = measurables[2]
            val bottomBarMeasurables = measurables[3]
            val snackbarMeasurables = measurables[4]
            val fabMeasurables = measurables[5]
            val morphingTitleMeasurables = if (measurables.size > 6) measurables[6] else emptyList()

            val topBarPlaceables = topBarMeasurables.map { it.measure(looseConstraints) }
            val topBarHeight = topBarPlaceables.maxOfOrNull { it.height } ?: 0
            topBarHeightRef.value = topBarHeight

            val bottomBarPlaceables = bottomBarMeasurables.map { it.measure(looseConstraints) }
            val bottomBarHeight = bottomBarPlaceables.maxOfOrNull { it.height } ?: 0

            val fabPlaceables = fabMeasurables.map { it.measure(looseConstraints) }
            val fabWidth = fabPlaceables.maxOfOrNull { it.width } ?: 0
            val fabHeight = fabPlaceables.maxOfOrNull { it.height } ?: 0

            val morphingTitlePlaceables = morphingTitleMeasurables.map { it.measure(looseConstraints) }

            val leftInsetPx = contentWindowInsets.getLeft(this, layoutDirection)
            val rightInsetPx = contentWindowInsets.getRight(this, layoutDirection)
            val systemBottomPx = maxOf(
                contentWindowInsets.getBottom(this),
                navigationBarsInsets.getBottom(this),
            )
            val fabSpacingPx = FabEdgeSpacing.roundToPx()

            val snackbarPlaceables = snackbarMeasurables.map {
                it.measure(
                    looseConstraints.copy(
                        maxWidth = (looseConstraints.maxWidth - leftInsetPx - rightInsetPx).coerceAtLeast(0),
                    )
                )
            }
            val snackbarWidth = snackbarPlaceables.maxOfOrNull { it.width } ?: 0
            val snackbarHeight = snackbarPlaceables.maxOfOrNull { it.height } ?: 0

            val contentPlaceables = contentMeasurables.map { it.measure(constraints) }
            val featherPlaceables = featherMeasurables.map { it.measure(constraints) }

            val fabOffsetFromBottom = if (fabHeight > 0) {
                if (bottomBarHeight > 0) {
                    bottomBarHeight + fabSpacingPx
                } else {
                    systemBottomPx + fabSpacingPx
                }
            } else {
                0
            }

            val snackbarOffsetFromBottom = if (snackbarHeight > 0) {
                when {
                    fabHeight > 0 -> fabOffsetFromBottom + fabHeight + fabSpacingPx
                    bottomBarHeight > 0 -> bottomBarHeight + fabSpacingPx
                    else -> systemBottomPx + fabSpacingPx
                }
            } else {
                0
            }

            layout(layoutWidth, layoutHeight) {
                contentPlaceables.forEach { it.place(0, 0) }
                featherPlaceables.forEach { it.place(0, 0) }
                topBarPlaceables.forEach { it.place(0, 0) }
                bottomBarPlaceables.forEach { it.place(0, layoutHeight - bottomBarHeight) }
                morphingTitlePlaceables.forEach { it.place(0, 0) }

                if (snackbarHeight > 0) {
                    val snackbarX = leftInsetPx + ((layoutWidth - leftInsetPx - rightInsetPx - snackbarWidth) / 2).coerceAtLeast(0)
                    snackbarPlaceables.forEach {
                        it.place(snackbarX, layoutHeight - snackbarOffsetFromBottom - snackbarHeight)
                    }
                }

                if (fabHeight > 0) {
                    val fabX = when (floatingActionButtonPosition) {
                        FabPosition.Start -> if (layoutDirection == LayoutDirection.Ltr) {
                            fabSpacingPx + leftInsetPx
                        } else {
                            layoutWidth - fabSpacingPx - rightInsetPx - fabWidth
                        }
                        FabPosition.Center -> (layoutWidth - fabWidth) / 2
                        else -> if (layoutDirection == LayoutDirection.Ltr) {
                            layoutWidth - fabSpacingPx - rightInsetPx - fabWidth
                        } else {
                            fabSpacingPx + leftInsetPx
                        }
                    }
                    fabPlaceables.forEach {
                        it.place(fabX, layoutHeight - fabOffsetFromBottom - fabHeight)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireHeaderFeatherOverlay(
    scrollBehavior: TopAppBarScrollBehavior,
    headerHeightPxProvider: () -> Int,
    modifier: Modifier = Modifier,
    topBarHeightPxProvider: () -> Int = headerHeightPxProvider,
    enabled: Boolean = true,
    featherBleed: Dp = AperireScaffoldDefaults.FeatherBleed,
) {
    val featherAlpha = remember {
        Animatable(
            if (enabled) scrollBehavior.state.overlappedFraction.coerceIn(0f, 1f) else 0f
        )
    }
    LaunchedEffect(scrollBehavior, enabled) {
        snapshotFlow {
            if (enabled) scrollBehavior.state.overlappedFraction.coerceIn(0f, 1f) else 0f
        }
            .distinctUntilChanged()
            .collectLatest { target ->
                featherAlpha.animateTo(
                    targetValue = target,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                )
            }
    }
    val featherColor = MaterialTheme.colorScheme.surfaceContainerHigh

    // 在滚动舞台上方、透明顶栏下方绘制无碰撞羽化层，突破 topBar 测量边界防裁剪。
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val headerHeightPx = headerHeightPxProvider()
                val topBarHeightPx = topBarHeightPxProvider()
                if (headerHeightPx <= 0) {
                    return@drawWithCache onDrawBehind {}
                }

                val hasExtendedHeader = headerHeightPx > topBarHeightPx + 2
                val fadeStartPx = if (hasExtendedHeader) {
                    (topBarHeightPx.toFloat() - AperireScaffoldDefaults.ExtendedHeaderFadeInset.toPx())
                        .coerceAtLeast(0f)
                } else {
                    (headerHeightPx.toFloat() - AperireScaffoldDefaults.TopBarFadeInset.toPx())
                        .coerceAtLeast(0f)
                }
                val effectiveBleedPx = if (hasExtendedHeader) {
                    minOf(featherBleed.toPx(), AperireScaffoldDefaults.ExtendedHeaderFeatherBleed.toPx())
                } else {
                    featherBleed.toPx()
                }
                val fadeEndPx = (headerHeightPx.toFloat() + effectiveBleedPx)
                    .coerceAtLeast(fadeStartPx + 1f)
                val startFraction = (fadeStartPx / fadeEndPx).coerceIn(0f, 0.96f)
                val span = 1f - startFraction

                val brush = Brush.verticalGradient(
                    0.00f to featherColor,
                    startFraction to featherColor,
                    (startFraction + span * 0.38f) to featherColor.copy(alpha = 0.78f),
                    (startFraction + span * 0.72f) to featherColor.copy(alpha = 0.32f),
                    1.00f to featherColor.copy(alpha = 0f),
                    startY = 0f,
                    endY = fadeEndPx
                )
                val rectSize = Size(size.width, fadeEndPx)

                onDrawBehind {
                    val alpha = featherAlpha.value.coerceIn(0f, 1f)
                    if (alpha > 0.001f) {
                        drawRect(
                            brush = brush,
                            size = rectSize,
                            alpha = alpha
                        )
                    }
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
    collapsingTitle: Boolean = false,
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    featherEnabled: Boolean = true,
) {
    val featherAlpha = remember {
        Animatable(
            if (featherEnabled) scrollBehavior?.state?.overlappedFraction?.coerceIn(0f, 1f) ?: 0f else 0f
        )
    }
    LaunchedEffect(scrollBehavior, featherEnabled) {
        snapshotFlow {
            if (featherEnabled) scrollBehavior?.state?.overlappedFraction?.coerceIn(0f, 1f) ?: 0f else 0f
        }
            .distinctUntilChanged()
            .collectLatest { target ->
                featherAlpha.animateTo(
                    targetValue = target,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                )
            }
    }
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
        modifier = modifier.drawWithCache {
            if (!featherEnabled || size.height <= 0f) {
                return@drawWithCache onDrawBehind {}
            }
            val bleedPx = AperireScaffoldDefaults.FeatherBleed.toPx()
            val fadeStartPx = (size.height - AperireScaffoldDefaults.TopBarFadeInset.toPx()).coerceAtLeast(0f)
            val fadeEndPx = (size.height + bleedPx).coerceAtLeast(fadeStartPx + 1f)
            val startFraction = (fadeStartPx / fadeEndPx).coerceIn(0f, 0.96f)
            val span = 1f - startFraction
            val brush = Brush.verticalGradient(
                0.00f to solidColor,
                startFraction to solidColor,
                (startFraction + span * 0.38f) to solidColor.copy(alpha = 0.78f),
                (startFraction + span * 0.72f) to solidColor.copy(alpha = 0.32f),
                1.00f to solidColor.copy(alpha = 0f),
                startY = 0f,
                endY = fadeEndPx
            )
            val rectSize = Size(size.width, fadeEndPx)

            onDrawBehind {
                val alpha = featherAlpha.value.coerceIn(0f, 1f)
                if (alpha > 0.001f) {
                    drawRect(
                        brush = brush,
                        size = rectSize,
                        alpha = alpha
                    )
                }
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
    collapsingTitle: Boolean = false,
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
        collapsingTitle = collapsingTitle,
        onBack = onBack,
        navigationIcon = navigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        colors = colors,
        scrollBehavior = scrollBehavior,
        featherEnabled = featherEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapsingMorphingTitle(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    hasNavigationIcon: Boolean,
    topBarInsetTop: Dp,
    titleStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.graphicsLayer {
            val scrollOffset = -(scrollBehavior.state.contentOffset)
            val rangePx = AperireScaffoldDefaults.CollapsingTitleRange.toPx()
            val progress = (scrollOffset / rangePx).coerceIn(0f, 1f)

            val startXPx = AperireScaffoldDefaults.ContentHorizontalPadding.toPx()
            val endXPx = if (hasNavigationIcon) {
                56.dp.toPx()
            } else {
                AperireScaffoldDefaults.ContentHorizontalPadding.toPx()
            }

            val startYPx = (topBarInsetTop + 76.dp).toPx()
            val endYPx = (topBarInsetTop + 18.dp).toPx()

            translationX = startXPx + (endXPx - startXPx) * progress
            translationY = startYPx - (startYPx - endYPx) * progress
            val scale = 1f + (AperireScaffoldDefaults.CollapsingTitleExpandedScale - 1f) * (1f - progress)
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
    ) {
        ProvideTextStyle(value = titleStyle) {
            title()
        }
    }
}

@Composable
fun AperireLargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = AperireScaffoldDefaults.ContentHorizontalPadding,
                end = AperireScaffoldDefaults.ContentHorizontalPadding,
                top = 4.dp,
                bottom = 12.dp,
            )
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = Color.Transparent,
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
