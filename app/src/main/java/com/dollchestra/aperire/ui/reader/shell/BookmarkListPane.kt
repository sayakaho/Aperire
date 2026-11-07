package com.dollchestra.aperire.ui.reader.shell

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItemVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DRAG_RESISTANCE_RATIO = 0.33f
private const val DRAG_HAPTIC_THRESHOLD_DP = 60f
private const val DRAG_DISMISS_THRESHOLD_DP = 140f
private const val DRAG_VELOCITY_THRESHOLD_PX = 1000f

/**
 * 阅读器书签列表面板。
 * 遵循 Material 3 Expressive 分段列表规范，呈现章节、进度、摘录与时间戳；
 * 支持三段式张力手势滑动删除、长按管理菜单与空状态展示。
 */
@Composable
fun BookmarkListPane(
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
    isolateNestedScroll: Boolean = true
) {
    if (bookmarks.isEmpty()) {
        ExpressiveEmptyState(
            title = stringResource(R.string.reader_bookmark_empty_title),
            description = stringResource(R.string.reader_bookmark_empty_desc),
            icon = Icons.Default.BookmarkBorder,
            decoration = EmptyStateDecoration.Reading,
            modifier = modifier.fillMaxSize()
        )
        return
    }

    val listOverscrollEffect = rememberOverscrollEffect()
    val nestedScrollConnection = remember(listOverscrollEffect, isolateNestedScroll) {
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

    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier.nestedScroll(nestedScrollConnection)
    ) {
        itemsIndexed(
            items = bookmarks,
            key = { _, item -> item.id }
        ) { index, bookmark ->
            val percent = remember(bookmark.chapterIndex, chapterByteOffsets, totalBytes) {
                ReaderSeekMath.calculateGlobalProgress(
                    chapterIndex = bookmark.chapterIndex,
                    chapterProgress = 0f,
                    chapterByteOffsets = chapterByteOffsets,
                    totalBytes = totalBytes
                )
            }

            SwipeToDismissBookmarkItem(
                bookmark = bookmark,
                index = index,
                totalCount = bookmarks.size,
                globalProgressPercent = percent,
                onClick = { onSelectBookmark(bookmark) },
                onDelete = { onDeleteBookmark(bookmark.id) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SwipeToDismissBookmarkItem(
    bookmark: Bookmark,
    index: Int,
    totalCount: Int,
    globalProgressPercent: Float,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val thresholdPx = with(density) { DRAG_HAPTIC_THRESHOLD_DP.dp.toPx() }
    val dismissThresholdPx = with(density) { DRAG_DISMISS_THRESHOLD_DP.dp.toPx() }

    val offsetX = remember { Animatable(0f) }
    var rawDragX by remember { mutableFloatStateOf(0f) }
    var hasHapticTriggered by remember { mutableStateOf(false) }

    val itemShape = remember(index, totalCount) {
        segmentedShape(index = index, count = totalCount)
    }

    Box(
        modifier = modifier
            .clip(itemShape)
            .background(MaterialTheme.colorScheme.errorContainer)
    ) {
        // 底层滑动删除指示槽
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val progressFraction = (abs(offsetX.value) / dismissThresholdPx).coerceIn(0f, 1f)
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = stringResource(R.string.reader_bookmark_delete),
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        alpha = progressFraction
                        scaleX = 0.8f + 0.2f * progressFraction
                        scaleY = 0.8f + 0.2f * progressFraction
                    }
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.reader_bookmark_delete),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.graphicsLayer {
                    alpha = progressFraction
                }
            )
        }

        // 顶层书签内容卡片（响应三段式阻尼拖动）
        BookmarkItemCard(
            bookmark = bookmark,
            globalProgressPercent = globalProgressPercent,
            onClick = onClick,
            onDelete = onDelete,
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(bookmark.id) {
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            rawDragX = 0f
                            hasHapticTriggered = false
                            velocityTracker.resetTracking()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            // 仅支持向左滑动删除
                            rawDragX += dragAmount
                            if (rawDragX > 0f) rawDragX = 0f
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            val visualOffset = if (abs(rawDragX) <= thresholdPx) {
                                rawDragX * DRAG_RESISTANCE_RATIO
                            } else {
                                if (!hasHapticTriggered) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    hasHapticTriggered = true
                                }
                                -thresholdPx * DRAG_RESISTANCE_RATIO + (rawDragX + thresholdPx)
                            }

                            coroutineScope.launch {
                                offsetX.snapTo(visualOffset)
                            }
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity().x
                            val shouldDismiss = abs(offsetX.value) >= dismissThresholdPx || (velocity <= -DRAG_VELOCITY_THRESHOLD_PX && rawDragX < -30f)
                            coroutineScope.launch {
                                if (shouldDismiss) {
                                    offsetX.animateTo(
                                        targetValue = -1200f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                    onDelete()
                                } else {
                                    offsetX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = MotionTokens.bouncyInteractive()
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            coroutineScope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = MotionTokens.bouncyInteractive()
                                )
                            }
                        }
                    )
                }
        )
    }
}

@Composable
private fun BookmarkItemCard(
    bookmark: Bookmark,
    globalProgressPercent: Float,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                menuExpanded = true
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Header: 章节标题 + 全局阅读百分比
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = String.format(Locale.getDefault(), "%.1f%%", globalProgressPercent * 100f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Body: 正文摘录两行截断
            val snippetText = bookmark.snippet.ifBlank { bookmark.title }
            Text(
                text = snippetText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Footer: 创建时间与微型定位标记
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = formatBookmarkTimestamp(bookmark.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )

                Spacer(modifier = Modifier.weight(1f))

                Icon(
                    imageVector = Icons.Outlined.BookmarkBorder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(14.dp)
                )
            }

            // 长按菜单
            AperirePopoverMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                alignment = PopoverAlignment.End,
                width = 180.dp
            ) {
                AperireMenuItem(
                    text = stringResource(R.string.reader_bookmark_jump),
                    leadingIcon = {
                        Icon(Icons.Default.Navigation, contentDescription = null)
                    },
                    onClick = {
                        menuExpanded = false
                        onClick()
                    }
                )
                AperireMenuItem(
                    text = stringResource(R.string.reader_bookmark_copy_snippet),
                    leadingIcon = {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                    },
                    onClick = {
                        menuExpanded = false
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = ClipData.newPlainText("quote", snippetText)
                        clipboard?.setPrimaryClip(clip)
                        Toast.makeText(context, context.getString(R.string.reader_bookmark_copied_toast), Toast.LENGTH_SHORT).show()
                    }
                )
                AperireMenuItem(
                    text = stringResource(R.string.reader_bookmark_delete),
                    leadingIcon = {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null)
                    },
                    variant = AperireMenuItemVariant.Destructive,
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}

private fun formatBookmarkTimestamp(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val now = System.currentTimeMillis()
    val date = Date(timestamp)
    val nowDate = Date(now)

    val yearFormat = SimpleDateFormat("yyyy", Locale.getDefault())
    val sameYear = yearFormat.format(date) == yearFormat.format(nowDate)

    val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
    val sameDay = dayFormat.format(date) == dayFormat.format(nowDate)

    return when {
        sameDay -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        sameYear -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(date)
        else -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(date)
    }
}

@Preview(name = "Bookmark List Pane - Normal", showBackground = true)
@Composable
private fun BookmarkListPanePreview() {
    AperireTheme {
        BookmarkListPane(
            bookmarks = listOf(
                Bookmark(
                    id = 1L,
                    bookId = 1L,
                    chapterIndex = 0,
                    charOffset = 10,
                    title = "序章 迷失之风",
                    snippet = "少年站在山崖边缘，凝望着被银色迷雾笼罩的远方大地，耳边回荡着来自远古的声音。",
                    createdAt = System.currentTimeMillis() - 1000 * 60 * 5
                ),
                Bookmark(
                    id = 2L,
                    bookId = 1L,
                    chapterIndex = 3,
                    charOffset = 45,
                    title = "第三章 幽暗密林的相遇",
                    snippet = "树影婆娑之间，一道修长的身影轻巧跃下，手中所持长剑闪烁着淡淡的微光。",
                    createdAt = System.currentTimeMillis() - 1000 * 60 * 60 * 26
                )
            ),
            chapterByteOffsets = longArrayOf(0L, 5000L, 12000L, 20000L, 30000L),
            totalBytes = 30000L,
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}

@Preview(name = "Bookmark List Pane - Empty", showBackground = true)
@Composable
private fun BookmarkListPaneEmptyPreview() {
    AperireTheme {
        BookmarkListPane(
            bookmarks = emptyList(),
            chapterByteOffsets = longArrayOf(),
            totalBytes = 1L,
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}
