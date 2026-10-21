package com.dollchestra.aperire.ui.reader.shell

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
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.ui.components.TocListPane
import com.dollchestra.aperire.ui.components.TopNodeRail
import com.dollchestra.aperire.ui.components.flattenAllNodes
import com.dollchestra.aperire.ui.components.smoothJumpToItem
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.SheetShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 阅读器章节目录抽屉底部弹窗。
 *
 * 承担职责：
 * 呈现整书目录树结构。若存在卷/部等宏观层级，展示顶部横向分卷轨道（[TopNodeRail]）；
 * 主体使用扁平化列表视图（[TocListPane]）展示层级缩进的章节项，支持快速平滑滚动定位至当前阅读章节。
 * 边界声明：不负责加载具体章节正文块。
 *
 * @param tocTree 完整的目录树节点列表 [TocNode]
 * @param currentChapterIndex 当前视口正在阅读的章节索引
 * @param onSelectChapter 用户点击选中某一章节时的跳转回调
 * @param onDismiss 关闭抽屉面板的回调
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
    val flatItems = remember(tocTree) {
        flattenAllNodes(tocTree)
    }

    val initialTocIndex = remember(flatItems, currentChapterIndex) {
        val pos = flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        if (pos >= 0) (pos - 2).coerceAtLeast(0) else 0
    }
    val listState = remember(flatItems.isNotEmpty()) {
        androidx.compose.foundation.lazy.LazyListState(firstVisibleItemIndex = initialTocIndex)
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

                TocListPane(
                    flatItems = flatItems,
                    currentChapterIndex = currentChapterIndex,
                    onSelectChapter = { index ->
                        onSelectChapter(index)
                        coroutineScope.launch {
                            sheetState.hide()
                            onDismiss()
                        }
                    },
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
}
