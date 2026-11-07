package com.dollchestra.aperire.ui.reader.shell

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.components.book.FlatTocItem
import com.dollchestra.aperire.ui.components.book.TocListPane
import com.dollchestra.aperire.ui.components.book.TopNodeRail
import com.dollchestra.aperire.ui.components.book.flattenAllNodes
import com.dollchestra.aperire.ui.components.book.smoothJumpToItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 阅读器章节目录抽屉底部弹窗。
 *
 * 呈现整书目录树结构。若存在卷/部等宏观层级，展示顶部横向分卷轨道（[TopNodeRail]）；
 * 主体使用扁平化列表视图（[TocListPane]）展示层级缩进的章节项，支持快速平滑滚动定位至当前阅读章节。
 * 边界声明：不负责加载具体章节正文块。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterDrawerSheet(
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val coroutineScope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        ChapterDrawerContent(
            tocTree = tocTree,
            currentChapterIndex = currentChapterIndex,
            onSelectChapter = { index ->
                onSelectChapter(index)
                coroutineScope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
        )
    }
}

/**
 * 章节目录抽屉内容容器。
 */
@Composable
fun ChapterDrawerContent(
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val flatItems = remember(tocTree) {
        flattenAllNodes(tocTree)
    }

    val initialTocIndex = remember(flatItems, currentChapterIndex) {
        val pos = flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        if (pos >= 0) (pos - 2).coerceAtLeast(0) else 0
    }
    val listState = remember(flatItems.isNotEmpty()) {
        LazyListState(firstVisibleItemIndex = initialTocIndex)
    }
    val topRailScrollState = rememberScrollState()

    val topNodes = remember(tocTree) { tocTree }
    val hasMacroStructure = remember(tocTree) {
        tocTree.any { it.hasChildren || it.targetChapterIndex == null }
    }
    val showTopRail = hasMacroStructure && topNodes.size > 1

    val totalChapters = remember(flatItems) {
        val navigableCount = flatItems.count { it.node.targetChapterIndex != null }
        if (navigableCount > 0) navigableCount else flatItems.size
    }

    val activeTopNodeId = remember(flatItems, currentChapterIndex) {
        flatItems.firstOrNull { it.node.targetChapterIndex == currentChapterIndex }?.topLevelId
    }
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }

    ChapterDrawerStatelessContent(
        flatItems = flatItems,
        topNodes = topNodes,
        showTopRail = showTopRail,
        totalChapters = totalChapters,
        currentChapterIndex = currentChapterIndex,
        activeTopNodeId = activeTopNodeId,
        listState = listState,
        topRailScrollState = topRailScrollState,
        onSelectTopNode = { targetNode ->
            val targetIndex = flatItems.indexOfFirst { it.node.id == targetNode.id }
            if (targetIndex >= 0) {
                activeScrollJob?.cancel()
                activeScrollJob = coroutineScope.launch {
                    listState.smoothJumpToItem(targetIndex)
                }
            }
        },
        onSelectChapter = onSelectChapter,
        modifier = modifier
    )
}

@Composable
internal fun ChapterDrawerStatelessContent(
    flatItems: List<FlatTocItem>,
    topNodes: List<TocNode>,
    showTopRail: Boolean,
    totalChapters: Int,
    currentChapterIndex: Int,
    activeTopNodeId: String?,
    listState: LazyListState,
    topRailScrollState: ScrollState,
    onSelectTopNode: (TocNode) -> Unit,
    onSelectChapter: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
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

            if (showTopRail) {
                TopNodeRail(
                    topNodes = topNodes,
                    activeTopNodeId = activeTopNodeId,
                    scrollState = topRailScrollState,
                    onSelectTopNode = onSelectTopNode,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            TocListPane(
                flatItems = flatItems,
                currentChapterIndex = currentChapterIndex,
                onSelectChapter = onSelectChapter,
                listState = listState,
                showLocateFab = true,
                topNodes = topNodes,
                activeTopNodeId = activeTopNodeId,
                topRailScrollState = topRailScrollState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ChapterDrawerContentPreview() {
    AperireTheme {
        ChapterDrawerContent(
            tocTree = listOf(
                TocNode(
                    id = "v1",
                    title = "第一卷 旅途启程",
                    children = listOf(
                        TocNode(id = "c1", title = "第一章 初始之地", targetChapterIndex = 0),
                        TocNode(id = "c2", title = "第二章 异界之风", targetChapterIndex = 1)
                    )
                ),
                TocNode(
                    id = "v2",
                    title = "第二卷 迷途探索",
                    children = listOf(
                        TocNode(id = "c3", title = "第三章 幽暗密林", targetChapterIndex = 2)
                    )
                )
            ),
            currentChapterIndex = 1,
            onSelectChapter = {}
        )
    }
}
