package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.model.findAncestorsForChapter
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.SheetShape
import kotlinx.coroutines.launch

private data class FlatTocItem(
    val node: TocNode,
    val isExpanded: Boolean,
    val isCurrent: Boolean,
    val containsCurrentInCollapsed: Boolean,
    val childCount: Int
)

private fun countLeaves(node: TocNode): Int {
    if (node.children.isEmpty()) return 1
    var count = 0
    for (child in node.children) {
        count += countLeaves(child)
    }
    return count
}

private fun containsIndex(node: TocNode, currentIndex: Int): Boolean {
    if (node.targetChapterIndex == currentIndex) return true
    for (child in node.children) {
        if (containsIndex(child, currentIndex)) return true
    }
    return false
}

private fun collectAllExpandableIds(nodes: List<TocNode>): Set<String> {
    val result = mutableSetOf<String>()
    fun traverse(items: List<TocNode>) {
        for (item in items) {
            if (item.hasChildren) {
                result.add(item.id)
                traverse(item.children)
            }
        }
    }
    traverse(nodes)
    return result
}

private fun flattenVisibleNodes(
    nodes: List<TocNode>,
    expandedIds: Set<String>,
    currentIndex: Int
): List<FlatTocItem> {
    val result = mutableListOf<FlatTocItem>()
    fun traverse(items: List<TocNode>) {
        for (item in items) {
            val isExpanded = expandedIds.contains(item.id)
            val isCurrent = item.targetChapterIndex == currentIndex
            val containsCurrentInCollapsed = !isExpanded && item.hasChildren && containsIndex(item, currentIndex)
            val childCount = if (item.hasChildren) countLeaves(item) else 0

            result.add(
                FlatTocItem(
                    node = item,
                    isExpanded = isExpanded,
                    isCurrent = isCurrent,
                    containsCurrentInCollapsed = containsCurrentInCollapsed,
                    childCount = childCount
                )
            )

            if (item.hasChildren && isExpanded) {
                traverse(item.children)
            }
        }
    }
    traverse(nodes)
    return result
}

private fun countTotalChapters(nodes: List<TocNode>): Int {
    val uniqueIndices = mutableSetOf<Int>()
    fun countRecursive(items: List<TocNode>) {
        for (item in items) {
            item.targetChapterIndex?.let { uniqueIndices.add(it) }
            countRecursive(item.children)
        }
    }
    countRecursive(nodes)
    return uniqueIndices.size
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

    val initialAncestors = remember(tocTree, currentChapterIndex) {
        tocTree.findAncestorsForChapter(currentChapterIndex)
    }
    var expandedIds by remember { mutableStateOf(initialAncestors) }

    val allExpandableIds = remember(tocTree) { collectAllExpandableIds(tocTree) }
    val isAllExpanded = allExpandableIds.isNotEmpty() && expandedIds.containsAll(allExpandableIds)

    val flatItems = remember(tocTree, expandedIds, currentChapterIndex) {
        flattenVisibleNodes(tocTree, expandedIds, currentChapterIndex)
    }

    val totalChapters = remember(tocTree) {
        val count = countTotalChapters(tocTree)
        if (count > 0) count else tocTree.size
    }

    LaunchedEffect(currentChapterIndex) {
        val ancestors = tocTree.findAncestorsForChapter(currentChapterIndex)
        val targetExpandedIds = if (ancestors.isNotEmpty()) {
            expandedIds = expandedIds + ancestors
            expandedIds + ancestors
        } else {
            expandedIds
        }
        val visibleNodes = flattenVisibleNodes(tocTree, targetExpandedIds, currentChapterIndex)
        val targetPos = visibleNodes.indexOfFirst { it.isCurrent }
        if (targetPos >= 0) {
            listState.scrollToItem((targetPos - 2).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            // 顶部大纲控制栏
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.reader_toc),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = stringResource(R.string.book_total_chapters, totalChapters),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                if (allExpandableIds.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            expandedIds = if (isAllExpanded) {
                                initialAncestors
                            } else {
                                allExpandableIds
                            }
                        }
                    ) {
                        Text(
                            text = if (isAllExpanded) {
                                stringResource(R.string.reader_toc_collapse_all)
                            } else {
                                stringResource(R.string.reader_toc_expand_all)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val guideLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(flatItems, key = { it.node.id }) { item ->
                    val node = item.node
                    val isCurrent = item.isCurrent
                    val hasChildren = node.hasChildren
                    val isTopLevelSection = node.level == 0 && (node.isCategoryHeader || hasChildren)

                    // 展开箭头旋转角度：未展开指向右 -90°，展开指向下 0°
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (item.isExpanded) 0f else -90f,
                        animationSpec = MotionTokens.snappyToggle(),
                        label = "ChevronRotation"
                    )

                    if (isTopLevelSection) {
                        // 顶层分段卡片 (MD3E Section Card / Volume Header)
                        Surface(
                            onClick = {
                                if (node.targetChapterIndex != null) {
                                    onSelectChapter(node.targetChapterIndex)
                                    coroutineScope.launch {
                                        sheetState.hide()
                                        onDismiss()
                                    }
                                } else {
                                    expandedIds = if (item.isExpanded) expandedIds - node.id else expandedIds + node.id
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceBright
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                // 左侧折叠箭头
                                if (hasChildren) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clickable {
                                                expandedIds = if (item.isExpanded) {
                                                    expandedIds - node.id
                                                } else {
                                                    expandedIds + node.id
                                                }
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .rotate(chevronRotation)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                }

                                Text(
                                    text = node.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                // 折叠态章节数徽章与在读指示器
                                val showCurrentBadge = item.containsCurrentInCollapsed || isCurrent
                                if (showCurrentBadge) {
                                    Surface(
                                        shape = PillShape,
                                        color = if (isCurrent) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = stringResource(R.string.reader_toc_current_reading),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCurrent) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            },
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (item.childCount > 0) {
                                    Surface(
                                        shape = PillShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = stringResource(R.string.reader_toc_child_count, item.childCount),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // 子章节 / 叶子章节行（带树形层级导向线）
                        val baseIndentDp = (node.level * 20).dp
                        val guideDepths = (1..node.level).toList()

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    // 绘制左侧树形引导竖线
                                    guideDepths.forEach { depth ->
                                        val lineX = ((depth - 1) * 20 + 20).dp.toPx()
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
                                    if (node.targetChapterIndex != null) {
                                        onSelectChapter(node.targetChapterIndex)
                                        coroutineScope.launch {
                                            sheetState.hide()
                                            onDismiss()
                                        }
                                    } else if (hasChildren) {
                                        expandedIds = if (item.isExpanded) {
                                            expandedIds - node.id
                                        } else {
                                            expandedIds + node.id
                                        }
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    // 左侧指示器：有子级显示折叠箭头，无子级显示微型树节点分支点
                                    if (hasChildren) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clickable {
                                                    expandedIds = if (item.isExpanded) {
                                                        expandedIds - node.id
                                                    } else {
                                                        expandedIds + node.id
                                                    }
                                                }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.ExpandMore,
                                                contentDescription = null,
                                                tint = if (isCurrent) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .rotate(chevronRotation)
                                            )
                                        }
                                    } else {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .background(
                                                        color = if (isCurrent) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            guideLineColor
                                                        },
                                                        shape = CircleShape
                                                    )
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Text(
                                        text = node.title,
                                        style = if (node.level == 1) {
                                            MaterialTheme.typography.bodyLarge
                                        } else {
                                            MaterialTheme.typography.bodyMedium
                                        },
                                        fontWeight = if (isCurrent || node.level == 1) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = when {
                                            isCurrent -> MaterialTheme.colorScheme.onPrimaryContainer
                                            node.level > 1 -> MaterialTheme.colorScheme.onSurfaceVariant
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )

                                    // 折叠态子项数量统计
                                    if (hasChildren && !item.isExpanded && item.childCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = PillShape,
                                            color = if (item.containsCurrentInCollapsed) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            }
                                        ) {
                                            Text(
                                                text = if (item.containsCurrentInCollapsed) {
                                                    stringResource(R.string.reader_toc_current_reading)
                                                } else {
                                                    stringResource(R.string.reader_toc_child_count, item.childCount)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (item.containsCurrentInCollapsed) FontWeight.Bold else FontWeight.Normal,
                                                color = if (item.containsCurrentInCollapsed) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
