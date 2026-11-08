package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.components.book.BookmarkPane
import com.dollchestra.aperire.ui.components.book.FlatTocItem
import com.dollchestra.aperire.ui.components.book.TocPane
import com.dollchestra.aperire.ui.components.book.TopNodeRail
import com.dollchestra.aperire.ui.components.book.flattenAllNodes
import com.dollchestra.aperire.ui.components.book.smoothJumpToItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 阅读器全书导航 Tab（目录与书签） */
enum class ReaderNavigationTab {
    Toc,
    Bookmarks
}

/**
 * 阅读器统一全书导航底部抽屉。
 *
 * 采用同轴字阶升降梯与两行式排版 Header：
 * - 第一行：主标题左对齐，数量右对齐；
 * - 第二行：次级标题正下方放置（支持按压微回弹与流转提示，点击升格为主标题）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderNavigationSheet(
    initialTab: ReaderNavigationTab,
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectChapter: (Int) -> Unit,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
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
        ReaderNavigationSheetContent(
            initialTab = initialTab,
            tocTree = tocTree,
            currentChapterIndex = currentChapterIndex,
            bookmarks = bookmarks,
            chapterByteOffsets = chapterByteOffsets,
            totalBytes = totalBytes,
            onSelectChapter = { index ->
                onSelectChapter(index)
                coroutineScope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            },
            onSelectBookmark = { bookmark ->
                onSelectBookmark(bookmark)
                coroutineScope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            },
            onDeleteBookmark = onDeleteBookmark,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
        )
    }
}

@Composable
fun ReaderNavigationSheetContent(
    initialTab: ReaderNavigationTab,
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectChapter: (Int) -> Unit,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    val coroutineScope = rememberCoroutineScope()

    // 目录树扁平化与状态衍生
    val flatItems = remember(tocTree) { flattenAllNodes(tocTree) }
    val initialTocIndex = remember(flatItems, currentChapterIndex) {
        val pos = flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        if (pos >= 0) (pos - 2).coerceAtLeast(0) else 0
    }
    val tocListState = remember(flatItems.isNotEmpty()) {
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        // 同轴字阶升降梯两行式 Header
        TypographicLiftOrbitHeader(
            currentTab = currentTab,
            totalChapters = totalChapters,
            bookmarksCount = bookmarks.size,
            onTabChange = { currentTab = it }
        )

        Spacer(modifier = Modifier.height(6.dp))

        // 内容区基于当前 Tab 平滑左右切页
        AnimatedContent(
            targetState = currentTab,
            transitionSpec = {
                val direction = when {
                    targetState.ordinal > initialState.ordinal -> 1
                    targetState.ordinal < initialState.ordinal -> -1
                    else -> 0
                }
                if (direction != 0) {
                    (slideInHorizontally(
                        animationSpec = MotionTokens.SmoothPlacementIntOffset,
                        initialOffsetX = { fullWidth -> (fullWidth * 0.25f * direction).toInt() }
                    ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)).togetherWith(
                        slideOutHorizontally(
                            animationSpec = MotionTokens.SmoothPlacementIntOffset,
                            targetOffsetX = { fullWidth -> (-fullWidth * 0.25f * direction).toInt() }
                        ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                    )
                } else {
                    fadeIn(MotionTokens.SmoothPlacementFloat) togetherWith fadeOut(MotionTokens.SmoothPlacementFloat)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            label = "ReaderNavigationTabContent"
        ) { tab ->
            when (tab) {
                ReaderNavigationTab.Toc -> {
                    Column(modifier = Modifier.fillMaxSize()) {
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
                                            tocListState.smoothJumpToItem(targetIndex)
                                        }
                                    }
                                },
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }

                        TocPane(
                            flatItems = flatItems,
                            currentChapterIndex = currentChapterIndex,
                            onSelectChapter = onSelectChapter,
                            listState = tocListState,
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
                ReaderNavigationTab.Bookmarks -> {
                    BookmarkPane(
                        bookmarks = bookmarks,
                        chapterByteOffsets = chapterByteOffsets,
                        totalBytes = totalBytes,
                        onSelectBookmark = onSelectBookmark,
                        onDeleteBookmark = onDeleteBookmark,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/**
 * 同轴字阶升降梯两行式 Header。
 *
 * 核心动效：
 * - 目录与书签两个词项共用垂直轴轨道，通过 GPU 加速的 [graphicsLayer] 平滑执行位移与字阶缩放；
 * - 激活项升格至第一行（22sp Bold，100% 实色），未激活项降格至第二行（15sp SemiBold，48% 灰度）；
 * - 次位项按下时伴随弹簧微缩回弹（Scale 0.94f），右侧优雅伴随微型指示箭号；
 * - 第一行右侧数量采用垂直流式切换，永不产生水平折行挤压。
 */
@Composable
private fun TypographicLiftOrbitHeader(
    currentTab: ReaderNavigationTab,
    totalChapters: Int,
    bookmarksCount: Int,
    onTabChange: (ReaderNavigationTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tocTitle = stringResource(R.string.reader_drawer_tab_toc)
    val bookmarkTitle = stringResource(R.string.reader_drawer_tab_bookmarks)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 4.dp)
    ) {
        // 第一行右侧：数量纵向流式切换
        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        ) {
            AnimatedContent(
                targetState = if (currentTab == ReaderNavigationTab.Toc) {
                    totalChapters to R.string.book_total_chapters
                } else {
                    bookmarksCount to R.string.reader_bookmark_count
                },
                transitionSpec = {
                    (slideInVertically(
                        animationSpec = MotionTokens.smoothPlacement(),
                        initialOffsetY = { it / 2 }
                    ) + fadeIn(MotionTokens.SmoothPlacementFloat)).togetherWith(
                        slideOutVertically(
                            animationSpec = MotionTokens.smoothPlacement(),
                            targetOffsetY = { -it / 2 }
                        ) + fadeOut(MotionTokens.SmoothPlacementFloat)
                    )
                },
                label = "HeaderCountRollingTicker"
            ) { (count, formatRes) ->
                Text(
                    text = stringResource(formatRes, count),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1
                )
            }
        }

        // 同轴字阶升降项：目录
        OrbitTitleNode(
            title = tocTitle,
            isPrimary = currentTab == ReaderNavigationTab.Toc,
            onClick = { onTabChange(ReaderNavigationTab.Toc) }
        )

        // 同轴字阶升降项：书签
        OrbitTitleNode(
            title = bookmarkTitle,
            isPrimary = currentTab == ReaderNavigationTab.Bookmarks,
            onClick = { onTabChange(ReaderNavigationTab.Bookmarks) }
        )
    }
}

/**
 * 升降梯词项节点。
 */
@Composable
private fun OrbitTitleNode(
    title: String,
    isPrimary: Boolean,
    onClick: () -> Unit
) {
    val targetY = if (isPrimary) 0.dp else 26.dp
    val targetScale = if (isPrimary) 1f else 0.72f
    val targetAlpha = if (isPrimary) 1f else 0.48f

    val offsetY by animateDpAsState(
        targetValue = targetY,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "OrbitOffsetY"
    )
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "OrbitScale"
    )
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "OrbitAlpha"
    )
    val affordanceAlpha by animateFloatAsState(
        targetValue = if (isPrimary) 0f else 0.7f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "AffordanceAlpha"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!isPrimary && isPressed) 0.94f else 1f,
        animationSpec = MotionTokens.snappyToggle(),
        label = "OrbitPressScale"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .offset(y = offsetY)
            .graphicsLayer {
                scaleX = scale * pressScale
                scaleY = scale * pressScale
                transformOrigin = TransformOrigin(0f, 0f)
                this.alpha = alpha
            }
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (!isPrimary) {
                    Modifier
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                        .padding(horizontal = 2.dp, vertical = 2.dp)
                } else {
                    Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                }
            )
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )

        if (affordanceAlpha > 0.05f) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(13.dp)
                    .graphicsLayer { this.alpha = affordanceAlpha }
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderNavigationSheetContentPreview() {
    AperireTheme {
        ReaderNavigationSheetContent(
            initialTab = ReaderNavigationTab.Toc,
            tocTree = listOf(
                TocNode(
                    id = "v1",
                    title = "第一卷 旅途启程",
                    children = listOf(
                        TocNode(id = "c1", title = "第一章 初始之地", targetChapterIndex = 0),
                        TocNode(id = "c2", title = "第二章 异界之风", targetChapterIndex = 1)
                    )
                )
            ),
            currentChapterIndex = 0,
            bookmarks = listOf(
                Bookmark(
                    id = 1L,
                    bookId = 1L,
                    chapterIndex = 0,
                    charOffset = 10,
                    title = "第一章 初始之地",
                    snippet = "少年站在山崖边缘，凝望着被银色迷雾笼罩的远方大地。"
                )
            ),
            chapterByteOffsets = longArrayOf(0L, 5000L, 12000L),
            totalBytes = 12000L,
            onSelectChapter = {},
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}
