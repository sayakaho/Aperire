package com.dollchestra.aperire.ui.reader.shell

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
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.ui.icons.MyLocationIcon
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.SheetShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class FlatTocItem(
    val node: TocNode,
    val topLevelId: String,
    val visualDepth: Int
)

private fun flattenAllNodes(nodes: List<TocNode>): List<FlatTocItem> {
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

            // 无页面分卷节点仅充当分组标头，不向其子章节传递缩进；
            // 仅当实体内容章节内部包含更深层子小节时，才递增视觉深度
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
 * 列表跨距平滑跳转：
 * 1. 目标已在当前可见视口内：直接按真实像素偏移执行 SmoothPlacement 临界阻尼弹簧滚动；
 * 2. 目标在视口外但距离较近（≤ 8 项）：直接启动短程平滑滚动；
 * 3. 目标跨距较大（> 8 项）：先无感预锚定至目标前/后 8 项处跳过中间无意义重组，再执行短程物理弹簧落位。
 */
private suspend fun LazyListState.smoothJumpToItem(targetIndex: Int) {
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

private suspend fun ScrollState.animateCenterToTab(tabIndex: Int, totalTabs: Int, animate: Boolean = true) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterDrawerSheet(
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val topRailScrollState = rememberScrollState()

    val topNodes = remember(tocTree) { tocTree }
    val hasMacroStructure = remember(tocTree) {
        tocTree.any { it.hasChildren || it.targetChapterIndex == null }
    }
    val showTopRail = hasMacroStructure && topNodes.size > 1

    // 扁平化数据仅由静态 tocTree 驱动，避免随阅读进度翻页而重复分配
    val flatItems = remember(tocTree) {
        flattenAllNodes(tocTree)
    }

    val totalChapters = remember(flatItems) {
        val navigableCount = flatItems.count { it.node.targetChapterIndex != null }
        if (navigableCount > 0) navigableCount else flatItems.size
    }

    val currentReadingPos by remember(flatItems, currentChapterIndex) {
        derivedStateOf {
            flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        }
    }

    val activeTopNodeId = remember(flatItems, currentChapterIndex) {
        flatItems.firstOrNull { it.node.targetChapterIndex == currentChapterIndex }?.topLevelId
    }
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }

    // 初始进入定位当前阅读章节，并将顶层导航栏对齐至在读分卷
    LaunchedEffect(currentChapterIndex) {
        val targetPos = currentReadingPos
        if (targetPos >= 0) {
            listState.scrollToItem((targetPos - 2).coerceAtLeast(0))
            if (showTopRail && activeTopNodeId != null) {
                val tabIndex = topNodes.indexOfFirst { it.id == activeTopNodeId }
                topRailScrollState.animateCenterToTab(tabIndex, topNodes.size, animate = false)
            }
        }
    }

    // 悬浮定位胶囊显隐判断：当前在读章节滑出屏幕视口时显示
    val showLocatePill by remember(currentReadingPos) {
        derivedStateOf {
            if (currentReadingPos < 0) {
                false
            } else {
                val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
                visibleIndices.isNotEmpty() && !visibleIndices.contains(currentReadingPos)
            }
        }
    }

    // 拦截目录列表向下的未消费滚动（触顶后继续下拉或惯性滑行），先交由列表自身的 OverscrollEffect 产生顶部弹性拉伸，再阻断向上传递给 ModalBottomSheet
    val listOverscrollEffect = rememberOverscrollEffect()
    val listNestedScrollConnection = remember(listOverscrollEffect) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                return if (available.y > 0f) {
                    listOverscrollEffect?.applyToScroll(available, source) { Offset.Zero }
                    Offset(x = 0f, y = available.y)
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity {
                return if (available.y > 0f) {
                    listOverscrollEffect?.applyToFling(available) { Velocity.Zero }
                    Velocity(x = 0f, y = available.y)
                } else {
                    Velocity.Zero
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                // 顶部大纲控制栏
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.reader_toc),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = stringResource(R.string.book_total_chapters, totalChapters),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                // 最外层节点（分卷/大部/序言等宏观篇章）快速定位栏（存在宏观结构时自适应激活）
                if (showTopRail) {
                    TopNodeRail(
                        topNodes = topNodes,
                        activeTopNodeId = activeTopNodeId,
                        scrollState = topRailScrollState,
                        onSelectTopNode = { targetNode ->
                            val targetIndex = flatItems.indexOfFirst { it.node.id == targetNode.id }
                            if (targetIndex >= 0) {
                                activeScrollJob?.cancel()
                                activeScrollJob = coroutineScope.launch {
                                    listState.smoothJumpToItem(targetIndex)
                                }
                            }
                        },
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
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

                // 树状章节流
                LazyColumn(
                    state = listState,
                    overscrollEffect = listOverscrollEffect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .nestedScroll(listNestedScrollConnection)
                ) {
                    items(flatItems, key = { it.node.id }) { item ->
                        val node = item.node
                        val isCurrent = node.targetChapterIndex == currentChapterIndex
                        val isSectionDivider = node.targetChapterIndex == null

                        if (isSectionDivider) {
                            // 无页面节点：纯粹的标题小字分卷标头 + 水平贯穿细线（最左侧齐平，不向子级传递缩进）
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
                            // 有对应页面的实体章节行（正文章节统一规范字号与字重，居中严格对齐）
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
                                        coroutineScope.launch {
                                            sheetState.hide()
                                            onDismiss()
                                        }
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
            }

            // 悬浮快速定位“回到在读” FAB
            androidx.compose.animation.AnimatedVisibility(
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
                                if (showTopRail && activeTopNodeId != null) {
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

/**
 * 最外层节点（分卷/大部）快速定位栏
 * 仅对当前在读章节所属分卷渲染强调色胶囊背景，点击任意分卷仅触发下方目录滚动定位
 */
@Composable
private fun TopNodeRail(
    topNodes: List<TocNode>,
    activeTopNodeId: String?,
    scrollState: ScrollState,
    onSelectTopNode: (TocNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    // 动态边缘羽化响应：仅在有超出内容且偏离边界时产生羽化，最左/最右侧时自然贴边消除羽化
    val fadeDistancePx = with(density) { 18.dp.toPx() }
    val leftFadeFraction by remember {
        derivedStateOf {
            if (fadeDistancePx <= 0f) 0f
            else (scrollState.value / fadeDistancePx).coerceIn(0f, 1f)
        }
    }
    val rightFadeFraction by remember {
        derivedStateOf {
            if (fadeDistancePx <= 0f || scrollState.maxValue <= 0) 0f
            else ((scrollState.maxValue - scrollState.value) / fadeDistancePx).coerceIn(0f, 1f)
        }
    }

    // 外层容器：带智能响应式动态边缘流体羽化遮罩 (Responsive Edge-Faded Gradient)
    val hasEdgeFade = leftFadeFraction > 0f || rightFadeFraction > 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                compositingStrategy = if (hasEdgeFade) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                drawContent()
                if (hasEdgeFade && size.width > 0f) {
                    val fadePx = 18.dp.toPx().coerceAtMost(size.width / 4)
                    val leftStop = (fadePx / size.width).coerceIn(0.01f, 0.25f)
                    val rightStop = 1f - leftStop

                    val leftStartColor = Color.Black.copy(alpha = 1f - leftFadeFraction)
                    val rightEndColor = Color.Black.copy(alpha = 1f - rightFadeFraction)

                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to leftStartColor,
                            leftStop to Color.Black,
                            rightStop to Color.Black,
                            1f to rightEndColor
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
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
                                MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.55f)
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
