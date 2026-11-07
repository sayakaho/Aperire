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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape
import kotlinx.coroutines.launch

/**
 * 阅读器书签管理底部弹窗抽屉（BookmarkSheet）。
 *
 * 独立承载全书书签列表：
 * - 顶栏呈现书签标题与数量徽章；
 * - 主体通过 [BookmarkListPane] 展示分段书签卡片，支持三段式手势滑动删除、长按菜单与空状态；
 * - 点击书签项平滑收起弹窗并执行正文定位寻址。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkSheet(
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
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
        BookmarkSheetContent(
            bookmarks = bookmarks,
            chapterByteOffsets = chapterByteOffsets,
            totalBytes = totalBytes,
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

/**
 * 书签弹窗内容容器。
 */
@Composable
fun BookmarkSheetContent(
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            // 顶栏 Header：书签标题 + 数量徽章胶囊
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_drawer_tab_bookmarks),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = stringResource(R.string.reader_bookmark_count, bookmarks.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            // 主体：书签列表分段滚动面板
            BookmarkListPane(
                bookmarks = bookmarks,
                chapterByteOffsets = chapterByteOffsets,
                totalBytes = totalBytes,
                onSelectBookmark = onSelectBookmark,
                onDeleteBookmark = onDeleteBookmark,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BookmarkSheetContentPreview() {
    AperireTheme {
        BookmarkSheetContent(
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
            chapterByteOffsets = longArrayOf(0L, 5000L, 12000L, 20000L),
            totalBytes = 20000L,
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}
