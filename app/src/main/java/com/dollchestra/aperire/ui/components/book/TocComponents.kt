package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.designsystem.icons.MyLocationIcon
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 扁平化目录节点条目模型，记录视觉缩进层级与顶层分卷归属。
 */
data class FlatTocItem(
    val node: TocNode,
    val topLevelId: String,
    val visualDepth: Int
)

/**
 * 将多叉树状目录结构递归展平为适合 [LazyColumn] 高性能渲染的一维扁平列表。
 */
fun flattenAllNodes(nodes: List<TocNode>): List<FlatTocItem> {
    val result = mutableListOf<FlatTocItem>()
    for (topNode in nodes) {
        val topId = topNode.id
        fun traverse(item: TocNode, currentVisualDepth: Int) {
            val isDivider = item.targetChapterIndex == null
            val selfDepth = if (isDivider) 0 else currentVisualDepth
            result.add(
                FlatTocItem(
                    node = item,
                    topLevelId = topId,
                    visualDepth = selfDepth
                )
            )

            val nextDepth = if (isDivider) 0 else currentVisualDepth + 1
            for (child in item.children) {
                traverse(child, nextDepth)
            }
        }
        traverse(topNode, 0)
    }
    return result
}

private const val PRE_JUMP_WINDOW_ITEMS = 8

/**
 * 列表平滑滚动定位。
 * 跨距超出阈值时先预置视口锚点，再通过物理弹簧减速平滑落位，消除超长跨距滚动时的中间项连续测量与渲染掉帧。
 */
suspend fun LazyListState.smoothJumpToItem(targetIndex: Int) {
    if (targetIndex < 0) return

    val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visibleItem != null) {
        if (visibleItem.offset != 0) {
            animateScrollBy(
                value = visibleItem.offset.toFloat(),
                animationSpec = MotionTokens.SmoothPlacementFloat
            )
        }
        return
    }

    val currentFirst = firstVisibleItemIndex
    val delta = targetIndex - currentFirst
    if (abs(delta) > PRE_JUMP_WINDOW_ITEMS) {
        val preJumpIndex = if (delta > 0) {
            (targetIndex - PRE_JUMP_WINDOW_ITEMS).coerceAtLeast(0)
        } else {
            targetIndex + PRE_JUMP_WINDOW_ITEMS
        }
        scrollToItem(preJumpIndex)
    }

    val settledVisibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (settledVisibleItem != null) {
        if (settledVisibleItem.offset != 0) {
            animateScrollBy(
                value = settledVisibleItem.offset.toFloat(),
                animationSpec = MotionTokens.SmoothPlacementFloat
            )
        }
    } else {
        animateScrollToItem(targetIndex)
    }
}

/**
 * 将横向滚动条平滑居中对齐至指定的 Tab 标签项。
 */
suspend fun ScrollState.animateCenterToTab(tabIndex: Int, totalTabs: Int, animate: Boolean = true) {
    if (tabIndex < 0 || totalTabs <= 0) return
    val maxScroll = maxValue
    if (maxScroll > 0) {
        val targetScroll = maxScroll * tabIndex / (totalTabs - 1).coerceAtLeast(1)
        if (animate) {
            animateScrollTo(targetScroll, animationSpec = tween(220, easing = FastOutSlowInEasing))
        } else {
            scrollTo(targetScroll)
        }
    }
}

/**
 * 顶层大卷（分卷）横向胶囊导航栏。
 */
@Composable
fun TopNodeRail(
    topNodes: List<TocNode>,
    activeTopNodeId: String?,
    scrollState: ScrollState,
    onSelectTopNode: (TocNode) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            topNodes.forEach { node ->
                val isCurrentReading = node.id == activeTopNodeId

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(PillShape)
                        .background(
                            color = if (isCurrentReading) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceBright
                            },
                            shape = PillShape
                        )
                        .clickable { onSelectTopNode(node) }
                        .padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = node.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isCurrentReading) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

/**
 * 树状目录滚动面板。
 * 展示层级缩进引线、大卷分割线、当前阅读章节高亮聚焦胶囊与悬浮快速定位按钮。
 */
@Composable
fun TocListPane(
    flatItems: List<FlatTocItem>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    showLocateFab: Boolean = false,
    topNodes: List<TocNode> = emptyList(),
    activeTopNodeId: String? = null,
    topRailScrollState: ScrollState? = null,
    isolateNestedScroll: Boolean = true
) {
    val coroutineScope = rememberCoroutineScope()
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }

    val currentReadingPos by remember(flatItems, currentChapterIndex) {
        derivedStateOf {
            flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        }
    }

    LaunchedEffect(currentChapterIndex, flatItems) {
        val targetPos = currentReadingPos
        if (targetPos >= 0) {
            val targetScrollIndex = (targetPos - 2).coerceAtLeast(0)
            if (listState.firstVisibleItemIndex != targetScrollIndex) {
                listState.scrollToItem(targetScrollIndex)
            }
            if (topRailScrollState != null && activeTopNodeId != null && topNodes.isNotEmpty()) {
                val tabIndex = topNodes.indexOfFirst { it.id == activeTopNodeId }
                topRailScrollState.animateCenterToTab(tabIndex, topNodes.size, animate = false)
            }
        }
    }

    val showLocatePill by remember(currentReadingPos, showLocateFab) {
        derivedStateOf {
            if (!showLocateFab || currentReadingPos < 0) {
                false
            } else {
                val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
                visibleIndices.isNotEmpty() && !visibleIndices.contains(currentReadingPos)
            }
        }
    }

    val listOverscrollEffect = rememberOverscrollEffect()
    val listNestedScrollConnection = remember(listOverscrollEffect, isolateNestedScroll) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y != 0f && (isolateNestedScroll || source == NestedScrollSource.SideEffect)) {
                    listOverscrollEffect?.applyToScroll(available, source) { Offset.Zero }
                    return Offset(x = 0f, y = available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity {
                if (available.y != 0f) {
                    listOverscrollEffect?.applyToFling(available) { Velocity.Zero }
                    return Velocity(x = 0f, y = available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val guideLineColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val dividerLineColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)

    val chapterTextStyle = MaterialTheme.typography.bodyLarge.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )
    val sectionHeaderTextStyle = MaterialTheme.typography.labelLarge.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )

    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            overscrollEffect = listOverscrollEffect,
            contentPadding = contentPadding,
            modifier = Modifier
                .fillMaxWidth()
                .nestedScroll(listNestedScrollConnection)
        ) {
            items(flatItems, key = { it.node.id }) { item ->
                val node = item.node
                val isCurrent = node.targetChapterIndex == currentChapterIndex
                val isSectionDivider = node.targetChapterIndex == null

                if (isSectionDivider) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 4.dp,
                                end = 4.dp,
                                top = 16.dp,
                                bottom = 8.dp
                            )
                    ) {
                        Text(
                            text = node.title,
                            style = sectionHeaderTextStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 0.8.dp,
                            color = dividerLineColor
                        )
                    }
                } else {
                    val visualDepth = item.visualDepth
                    val baseIndentDp = (visualDepth * 18).dp

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                for (depth in 1..visualDepth) {
                                    val lineX = ((depth - 1) * 18 + 14).dp.toPx()
                                    drawLine(
                                        color = guideLineColor,
                                        start = Offset(lineX, 0f),
                                        end = Offset(lineX, size.height),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                }
                            }
                            .padding(vertical = 1.dp)
                    ) {
                        Surface(
                            onClick = {
                                onSelectChapter(node.targetChapterIndex)
                            },
                            shape = PillShape,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = baseIndentDp)
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = node.title,
                                    style = chapterTextStyle,
                                    fontWeight = when {
                                        isCurrent -> FontWeight.SemiBold
                                        visualDepth == 0 -> FontWeight.Medium
                                        else -> FontWeight.Normal
                                    },
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showLocateFab) {
            AnimatedVisibility(
                visible = showLocatePill,
                enter = scaleIn(animationSpec = MotionTokens.snappyToggle()) + fadeIn(),
                exit = scaleOut(animationSpec = MotionTokens.snappyToggle()) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 16.dp, end = 16.dp)
            ) {
                FloatingActionButton(
                    onClick = {
                        val targetPos = currentReadingPos
                        if (targetPos >= 0) {
                            activeScrollJob?.cancel()
                            activeScrollJob = coroutineScope.launch {
                                launch {
                                    listState.smoothJumpToItem((targetPos - 2).coerceAtLeast(0))
                                }
                                if (topRailScrollState != null && activeTopNodeId != null && topNodes.isNotEmpty()) {
                                    val tabIndex = topNodes.indexOfFirst { it.id == activeTopNodeId }
                                    launch {
                                        topRailScrollState.animateCenterToTab(tabIndex, topNodes.size)
                                    }
                                }
                            }
                        }
                    },
                    shape = PillShape,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp)
                ) {
                    Icon(
                        imageVector = MyLocationIcon,
                        contentDescription = stringResource(R.string.reader_toc_current_reading),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

private val previewMockTocNodes = listOf(
    TocNode(
        id = "vol_1",
        title = "第一卷 · 暮秋之章",
        targetChapterIndex = null,
        children = listOf(
            TocNode(id = "ch_1", title = "第一章 初始之旅", targetChapterIndex = 0),
            TocNode(id = "ch_2", title = "第二章 林中回响", targetChapterIndex = 1)
        )
    ),
    TocNode(
        id = "vol_2",
        title = "第二卷 · 凛冬之境",
        targetChapterIndex = null,
        children = listOf(
            TocNode(id = "ch_3", title = "第三章 冰晶城堡", targetChapterIndex = 2)
        )
    )
)

@Preview(name = "TOC Components - Normal", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun TocComponentsPreview() {
    AperireTheme {
        val flatItems = remember { flattenAllNodes(previewMockTocNodes) }
        val topRailScrollState = rememberScrollState()

        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp)
        ) {
            TocListPane(
                flatItems = flatItems,
                currentChapterIndex = 1,
                onSelectChapter = {},
                topNodes = previewMockTocNodes,
                activeTopNodeId = "vol_1",
                topRailScrollState = topRailScrollState,
                showLocateFab = true
            )
        }
    }
}

@Preview(name = "TOC Components - Dark", showBackground = true, widthDp = 360, heightDp = 480, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TocComponentsDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val flatItems = remember { flattenAllNodes(previewMockTocNodes) }
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp)
        ) {
            TocListPane(
                flatItems = flatItems,
                currentChapterIndex = 2,
                onSelectChapter = {},
                showLocateFab = true
            )
        }
    }
}

