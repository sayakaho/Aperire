package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

enum class AperireTopBarTier {
    Primary,
    Secondary,
}

@Composable
fun AperireTopBarTier.titleStyle(): androidx.compose.ui.text.TextStyle = when (this) {
    AperireTopBarTier.Primary -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
    AperireTopBarTier.Secondary -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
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
    val DefaultTopBarHeight: Dp = 64.dp
    val DefaultExtendedHeaderHeight: Dp = 56.dp
    val FeatherThreshold: Dp = 20.dp
    val CollapsingTitleExpandedSpacing: Dp = 12.dp
    val NavigationIconReservedOffset: Dp = 56.dp
    val FabEdgeSpacing: Dp = 16.dp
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
    extendedHeader: (@Composable () -> Unit)? = null,
    extendedHeaderEstimatedHeight: Dp = AperireScaffoldDefaults.DefaultExtendedHeaderHeight,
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
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
        extendedHeader = extendedHeader,
        extendedHeaderEstimatedHeight = extendedHeaderEstimatedHeight,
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

private const val SlotContent = 0
private const val SlotFeather = 1
private const val SlotTopBar = 2
private const val SlotBottomBar = 3
private const val SlotSnackbar = 4
private const val SlotFab = 5
private const val SlotMorphingTitle = 6
private const val SlotExtendedHeader = 7

@Stable
private class DynamicScaffoldPaddingValues(
    horizontal: Dp,
    top: Dp,
    bottom: Dp,
) : PaddingValues {
    var horizontal: Dp by mutableStateOf(horizontal)
        internal set
    var top: Dp by mutableStateOf(top)
        internal set
    var bottom: Dp by mutableStateOf(bottom)
        internal set

    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = horizontal
    override fun calculateTopPadding(): Dp = top
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = horizontal
    override fun calculateBottomPadding(): Dp = bottom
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
    extendedHeader: (@Composable () -> Unit)? = null,
    extendedHeaderEstimatedHeight: Dp = AperireScaffoldDefaults.DefaultExtendedHeaderHeight,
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

    val navigationBarsInsets = WindowInsets.navigationBars
    val navBarsBottom = navigationBarsInsets.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val topBarInsetTop = TopAppBarDefaults.windowInsets.asPaddingValues().calculateTopPadding()
    val topBarHeightDp = topBarInsetTop + AperireScaffoldDefaults.DefaultTopBarHeight
    val resolvedBottomBase = when (bottomInset) {
        AperireBottomInset.SystemBar -> navBarsBottom
        AperireBottomInset.MainFloatingBar -> maxOf(navBarsBottom, mandatoryGesturesBottom) +
            DockMetrics.Height + DockMetrics.BottomMargin + DockMetrics.ContentGap
    }
    val resolvedBottomSpacing = contentBottomSpacing ?: when (bottomInset) {
        AperireBottomInset.SystemBar -> AperireScaffoldDefaults.BottomContentSpacing
        AperireBottomInset.MainFloatingBar -> AperireScaffoldDefaults.MainTabBottomContentSpacing
    }

    val measuredExtendedHeaderDp = remember(extendedHeader, extendedHeaderEstimatedHeight) {
        mutableStateOf(if (extendedHeader != null) extendedHeaderEstimatedHeight else 0.dp)
    }
    val measuredActionsWidthDp = remember { mutableStateOf(0.dp) }
    val measuredBottomBarDp = remember { mutableStateOf(0.dp) }

    val collapsingRangeDp = if (collapsingTitle) AperireScaffoldDefaults.CollapsingTitleRange else 0.dp
    val extendedHeaderDp = if (extendedHeader != null) measuredExtendedHeaderDp.value else 0.dp
    val resolvedTopHeaderDp = if (extendedHeader != null || collapsingTitle) {
        topBarHeightDp + collapsingRangeDp + extendedHeaderDp
    } else {
        topBarHeightDp
    }
    val targetTopPadding = resolvedTopHeaderDp + contentTopSpacing
    val targetBottomPadding = maxOf(measuredBottomBarDp.value, resolvedBottomBase) + resolvedBottomSpacing
    val pageContentPadding = remember {
        DynamicScaffoldPaddingValues(
            horizontal = contentHorizontalPadding,
            top = targetTopPadding,
            bottom = targetBottomPadding,
        )
    }
    pageContentPadding.horizontal = contentHorizontalPadding
    pageContentPadding.top = targetTopPadding
    pageContentPadding.bottom = targetBottomPadding

    val tracksScroll = featherEnabled || collapsingTitle || extendedHeader != null
    val scaffoldModifier = if (tracksScroll) {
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
                        val collapseRangePx = if (collapsingTitle) {
                            with(density) { AperireScaffoldDefaults.CollapsingTitleRange.toPx() }
                        } else {
                            0f
                        }
                        val featherScrollOffsetProvider = remember(scrollBehavior, collapseRangePx) {
                            { -(scrollBehavior.state.contentOffset) - collapseRangePx }
                        }
                        AperireHeaderFeatherOverlay(
                            scrollOffsetPxProvider = featherScrollOffsetProvider,
                            headerHeightPxProvider = {
                                val baseTopPx = with(density) { topBarHeightDp.roundToPx() }
                                val extendedPx = with(density) { measuredExtendedHeaderDp.value.roundToPx() }
                                if (extendedHeader != null) baseTopPx + extendedPx else baseTopPx
                            },
                            topBarHeightPxProvider = { with(density) { topBarHeightDp.roundToPx() } },
                            featherBleed = featherBleed,
                        )
                    }
                },
                {
                    AperireTopAppBar(
                        title = if (collapsingTitle) ({}) else title,
                        tier = tier,
                        onBack = onBack,
                        navigationIcon = navigationIcon,
                        actions = {
                            Row(
                                modifier = Modifier.onSizeChanged { size ->
                                    val newDp = with(density) { size.width.toDp() }
                                    if (abs(newDp.value - measuredActionsWidthDp.value.value) > 0.5f) {
                                        measuredActionsWidthDp.value = newDp
                                    }
                                },
                                verticalAlignment = Alignment.CenterVertically,
                                content = actions
                            )
                        },
                        scrollBehavior = if (tracksScroll) scrollBehavior else null,
                        modifier = Modifier.fillMaxWidth()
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
                        val actionsReservedPadding = if (measuredActionsWidthDp.value > 0.dp) {
                            measuredActionsWidthDp.value + 16.dp
                        } else {
                            contentHorizontalPadding
                        }
                        CollapsingMorphingTitle(
                            title = title,
                            scrollBehavior = scrollBehavior,
                            hasNavigationIcon = navigationIcon != null || onBack != null,
                            topBarInsetTop = topBarInsetTop,
                            contentHorizontalPadding = contentHorizontalPadding,
                            actionsReservedPadding = actionsReservedPadding,
                            titleStyle = tier.titleStyle(),
                        )
                    }
                },
                {
                    if (extendedHeader != null) {
                        val baseTopBarDp = topBarInsetTop + AperireScaffoldDefaults.DefaultTopBarHeight
                        val rangePx = with(density) { AperireScaffoldDefaults.CollapsingTitleRange.toPx() }
                        val topBarHeightPx = with(density) { baseTopBarDp.toPx() }
                        val startYPx = topBarHeightPx + (if (collapsingTitle) rangePx else 0f)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val scrollOffset = -(scrollBehavior.state.contentOffset)
                                    val overScrollPx = (-scrollOffset).coerceAtLeast(0f)
                                    val elasticTranslationY = if (scrollOffset < 0f) overScrollPx * 0.28f else 0f
                                    val currentY = if (scrollOffset < 0f) {
                                        startYPx + elasticTranslationY
                                    } else {
                                        (startYPx - scrollOffset).coerceAtLeast(topBarHeightPx)
                                    }
                                    translationY = currentY
                                }
                                .onSizeChanged { size ->
                                    val newDp = with(density) { size.height.toDp() }
                                    if (abs(newDp.value - measuredExtendedHeaderDp.value.value) > 0.5f) {
                                        measuredExtendedHeaderDp.value = newDp
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            extendedHeader()
                        }
                    }
                },
            ),
        ) { measurables, constraints ->
            val layoutWidth = constraints.maxWidth
            val layoutHeight = constraints.maxHeight
            val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)

            val contentMeasurables = measurables[SlotContent]
            val featherMeasurables = measurables[SlotFeather]
            val topBarMeasurables = measurables[SlotTopBar]
            val bottomBarMeasurables = measurables[SlotBottomBar]
            val snackbarMeasurables = measurables[SlotSnackbar]
            val fabMeasurables = measurables[SlotFab]
            val morphingTitleMeasurables = if (measurables.size > SlotMorphingTitle) measurables[SlotMorphingTitle] else emptyList()
            val extendedHeaderMeasurables = if (measurables.size > SlotExtendedHeader) measurables[SlotExtendedHeader] else emptyList()

            val topBarPlaceables = topBarMeasurables.map { it.measure(looseConstraints) }
            val topBarHeight = topBarPlaceables.maxOfOrNull { it.height } ?: 0

            val extendedHeaderPlaceables = extendedHeaderMeasurables.map { it.measure(looseConstraints) }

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
            val fabSpacingPx = AperireScaffoldDefaults.FabEdgeSpacing.roundToPx()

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

            val fabBottomBasePx = when (bottomInset) {
                AperireBottomInset.SystemBar -> systemBottomPx
                AperireBottomInset.MainFloatingBar -> resolvedBottomBase.roundToPx()
            }
            val fabOffsetFromBottom = if (fabHeight > 0) {
                if (bottomBarHeight > 0) {
                    bottomBarHeight + fabSpacingPx
                } else {
                    fabBottomBasePx + fabSpacingPx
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
                extendedHeaderPlaceables.forEach { it.place(0, 0) }
                morphingTitlePlaceables.forEach { it.place(0, 0) }
                topBarPlaceables.forEach { it.place(0, 0) }
                bottomBarPlaceables.forEach { it.place(0, layoutHeight - bottomBarHeight) }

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

private const val FEATHER_SATURATED_SCROLL_OFFSET_PX = 10_000f

fun LazyListState.headerFeatherScrollOffsetPx(): Float =
    if (firstVisibleItemIndex > 0) FEATHER_SATURATED_SCROLL_OFFSET_PX else firstVisibleItemScrollOffset.toFloat()

fun LazyGridState.headerFeatherScrollOffsetPx(): Float =
    if (firstVisibleItemIndex > 0) FEATHER_SATURATED_SCROLL_OFFSET_PX else firstVisibleItemScrollOffset.toFloat()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AperireHeaderFeatherOverlay(
    scrollBehavior: TopAppBarScrollBehavior,
    headerHeightPxProvider: () -> Int,
    modifier: Modifier = Modifier,
    topBarHeightPxProvider: () -> Int = headerHeightPxProvider,
    collapseRangePxProvider: () -> Float = { 0f },
    enabled: Boolean = true,
    featherBleed: Dp = AperireScaffoldDefaults.FeatherBleed,
) {
    val collapseRangePx = collapseRangePxProvider()
    AperireHeaderFeatherOverlay(
        scrollOffsetPxProvider = { -(scrollBehavior.state.contentOffset) - collapseRangePx },
        headerHeightPxProvider = headerHeightPxProvider,
        modifier = modifier,
        topBarHeightPxProvider = topBarHeightPxProvider,
        enabled = enabled,
        featherBleed = featherBleed,
    )
}

@Composable
fun AperireHeaderFeatherOverlay(
    scrollOffsetPxProvider: () -> Float,
    headerHeightPxProvider: () -> Int,
    modifier: Modifier = Modifier,
    topBarHeightPxProvider: () -> Int = headerHeightPxProvider,
    enabled: Boolean = true,
    featherBleed: Dp = AperireScaffoldDefaults.FeatherBleed,
) {
    val featherColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val currentScrollOffsetPxProvider by rememberUpdatedState(scrollOffsetPxProvider)

    // 在滚动舞台上方、透明顶栏下方绘制无碰撞羽化层，突破 topBar 测量边界防裁剪。
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val headerHeightPx = headerHeightPxProvider()
                val topBarHeightPx = topBarHeightPxProvider()
                if (!enabled || headerHeightPx <= 0) {
                    return@drawWithCache onDrawBehind {}
                }

                val hasExtendedHeader = headerHeightPx > topBarHeightPx + 2
                val fadeInsetPx = if (hasExtendedHeader) {
                    AperireScaffoldDefaults.ExtendedHeaderFadeInset.toPx()
                } else {
                    AperireScaffoldDefaults.TopBarFadeInset.toPx()
                }
                val fadeStartPx = (headerHeightPx.toFloat() - fadeInsetPx).coerceAtLeast(0f)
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
                val thresholdPx = AperireScaffoldDefaults.FeatherThreshold.toPx()

                onDrawBehind {
                    if (!enabled) return@onDrawBehind
                    val scrollOffsetPx = currentScrollOffsetPxProvider()
                    val alpha = if (thresholdPx > 0f) {
                        (scrollOffsetPx / thresholdPx).coerceIn(0f, 1f)
                    } else if (scrollOffsetPx > 0f) {
                        1f
                    } else {
                        0f
                    }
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
    onBack: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    val resolvedColors = colors ?: TopAppBarDefaults.topAppBarColors(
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
        title = {
            ProvideTextStyle(value = tier.titleStyle()) {
                title()
            }
        },
        navigationIcon = resolvedNavigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        scrollBehavior = scrollBehavior,
        colors = resolvedColors,
        modifier = modifier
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
) {
    AperireTopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        tier = tier,
        onBack = onBack,
        navigationIcon = navigationIcon,
        actions = actions,
        windowInsets = windowInsets,
        colors = colors,
        scrollBehavior = scrollBehavior,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapsingMorphingTitle(
    title: @Composable () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    hasNavigationIcon: Boolean,
    topBarInsetTop: Dp,
    contentHorizontalPadding: Dp,
    actionsReservedPadding: Dp,
    titleStyle: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val rangePx = with(density) { AperireScaffoldDefaults.CollapsingTitleRange.toPx() }
    val startXPx = with(density) { contentHorizontalPadding.toPx() }
    val navOffsetPx = with(density) { AperireScaffoldDefaults.NavigationIconReservedOffset.toPx() }
    val endXPx = if (hasNavigationIcon) navOffsetPx else startXPx
    val startYPx = with(density) {
        (topBarInsetTop + AperireScaffoldDefaults.DefaultTopBarHeight + AperireScaffoldDefaults.CollapsingTitleExpandedSpacing).toPx()
    }
    val topBarHeightPx = with(density) { AperireScaffoldDefaults.DefaultTopBarHeight.toPx() }
    val topBarInsetTopPx = with(density) { topBarInsetTop.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
            .layout { measurable, constraints ->
                val layoutWidth = constraints.maxWidth
                val startX = contentHorizontalPadding.roundToPx()
                val navOffset = AperireScaffoldDefaults.NavigationIconReservedOffset.roundToPx()
                val endX = if (hasNavigationIcon) navOffset else startX
                val rightPaddingPx = contentHorizontalPadding.roundToPx()
                val actionsReservedPx = actionsReservedPadding.roundToPx()

                val maxExpandedAvailablePx = ((layoutWidth - startX - rightPaddingPx) / AperireScaffoldDefaults.CollapsingTitleExpandedScale).toInt()
                val maxCollapsedAvailablePx = layoutWidth - endX - actionsReservedPx

                val maxTitleWidthPx = minOf(maxExpandedAvailablePx, maxCollapsedAvailablePx).coerceAtLeast(0)
                val maxTitleHeightPx = minOf(48.dp.roundToPx(), constraints.maxHeight).coerceAtLeast(0)
                val titleConstraints = constraints.copy(minWidth = 0, maxWidth = maxTitleWidthPx, maxHeight = maxTitleHeightPx)
                val placeable = measurable.measure(titleConstraints)

                layout(layoutWidth, placeable.height) {
                    placeable.place(0, 0)
                }
            }
            .graphicsLayer {
                val scrollOffset = -(scrollBehavior.state.contentOffset)
                val progress = if (scrollOffset >= 0f) (scrollOffset / rangePx).coerceIn(0f, 1f) else 0f

                val centeredOffsetPx = ((topBarHeightPx - size.height) / 2f).coerceAtLeast(0f)
                val endYPx = topBarInsetTopPx + centeredOffsetPx

                val overScrollPx = (-scrollOffset).coerceAtLeast(0f)
                val elasticTranslationY = if (scrollOffset < 0f) overScrollPx * 0.28f else 0f
                val elasticScale = if (scrollOffset < 0f) (overScrollPx * 0.0006f).coerceAtMost(0.08f) else 0f

                translationX = startXPx + (endXPx - startXPx) * progress
                translationY = (startYPx - (startYPx - endYPx) * progress) + elasticTranslationY
                val scale = (1f + (AperireScaffoldDefaults.CollapsingTitleExpandedScale - 1f) * (1f - progress)) + elasticScale
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
    ) {
        ProvideTextStyle(value = titleStyle) {
            title()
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

@Preview(name = "AperireScaffold - Light", showBackground = true)
@Composable
private fun AperireScaffoldPreview() {
    AperireTheme {
        AperireScaffold(
            title = "外观与排版",
            collapsingTitle = true,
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

@Preview(name = "AperireScaffold - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AperireScaffoldDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AperireScaffold(
            title = "阅读数据与偏好",
            collapsingTitle = true,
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
