package com.dollchestra.aperire.ui.components.stats

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.BookReadingRankItem
import com.dollchestra.aperire.domain.stats.GroupReadingRankItem
import com.dollchestra.aperire.domain.stats.PeriodReadingRankings
import com.dollchestra.aperire.domain.stats.StatsRankDimension
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.BookCoverCollage
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

// region 1. LazyColumn 原生懒加载排行项入口

private const val PERCENT_SCALE = 100f

private object StatsTopRankDefaults {
    val HorizontalPadding = 16.dp
    val SectionTopGap = 14.dp
    val HeaderGap = 10.dp
    val ListTopGap = 12.dp
    val CoverWidth = 38.dp
    val SubBookCoverWidth = 32.dp
    val CollageTilePadding = 2.dp
    val CollageTileSpacing = 2.dp
    val CollageTileCorner = 2.dp
    val OuterCorner = 16.dp
    val InnerCorner = 4.dp
    val MinTabWidth = 56.dp
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun LazyListScope.statsTopRankItems(
    rankings: PeriodReadingRankings,
    selectedDimension: StatsRankDimension,
    onSelectDimension: (StatsRankDimension) -> Unit,
    expandedGroupKey: String?,
    onToggleGroup: (String) -> Unit,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
) {
    item(key = "stats_rank_header", contentType = "stats_rank_header") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsTopRankDefaults.HorizontalPadding)
                .padding(top = StatsTopRankDefaults.SectionTopGap, bottom = StatsTopRankDefaults.ListTopGap),
        ) {
            SectionHeader(title = stringResource(R.string.stats_section_rankings))
            Spacer(modifier = Modifier.height(StatsTopRankDefaults.HeaderGap))
            ButtonGroup(
                items = StatsRankDimension.entries,
                selectedItem = selectedDimension,
                onItemSelected = onSelectDimension,
                variant = ButtonGroupVariant.Scrollable,
                minItemWidth = StatsTopRankDefaults.MinTabWidth,
                modifier = Modifier.fillMaxWidth(),
                itemLabel = { stringResource(it.labelRes) },
            )
        }
    }

    when (selectedDimension) {
        StatsRankDimension.Books -> {
            val books = rankings.topBooks
            if (books.isEmpty()) {
                item(key = "stats_rank_empty_books", contentType = "stats_rank_empty") {
                    StatsRankEmptyCard(
                        message = stringResource(R.string.stats_rank_empty_books),
                        modifier = Modifier.padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
                    )
                }
            } else {
                val totalCount = books.size
                itemsIndexed(
                    items = books,
                    key = { _, item -> "stats_rank_book_${item.book.id}" },
                    contentType = { _, _ -> "stats_rank_book" },
                ) { index, item ->
                    BookRankRow(
                        item = item,
                        shapes = ListItemDefaults.expressiveSegmentedShapes(index = index, count = totalCount),
                        skeuomorphicCover = skeuomorphicCover,
                        onClick = { onOpenBookDetail(item.book.id) },
                        modifier = Modifier
                            .padding(horizontal = StatsTopRankDefaults.HorizontalPadding)
                            .padding(bottom = if (index < totalCount - 1) ListItemDefaults.SegmentedGap else 0.dp),
                    )
                }
            }
        }

        StatsRankDimension.Creators -> {
            groupRankLazyItems(
                dimensionTag = "creator",
                groups = rankings.topCreators,
                emptyMessageRes = R.string.stats_rank_empty_creators,
                isSeries = false,
                expandedGroupKey = expandedGroupKey,
                onToggleGroup = onToggleGroup,
                skeuomorphicCover = skeuomorphicCover,
                onOpenBookDetail = onOpenBookDetail,
            )
        }

        StatsRankDimension.Series -> {
            groupRankLazyItems(
                dimensionTag = "series",
                groups = rankings.topSeries,
                emptyMessageRes = R.string.stats_rank_empty_series,
                isSeries = true,
                expandedGroupKey = expandedGroupKey,
                onToggleGroup = onToggleGroup,
                skeuomorphicCover = skeuomorphicCover,
                onOpenBookDetail = onOpenBookDetail,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.groupRankLazyItems(
    dimensionTag: String,
    groups: List<GroupReadingRankItem>,
    emptyMessageRes: Int,
    isSeries: Boolean,
    expandedGroupKey: String?,
    onToggleGroup: (String) -> Unit,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
) {
    if (groups.isEmpty()) {
        item(key = "stats_rank_empty_$dimensionTag", contentType = "stats_rank_empty") {
            StatsRankEmptyCard(
                message = stringResource(emptyMessageRes),
                modifier = Modifier.padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
            )
        }
        return
    }

    val expandedIndex = groups.indexOfFirst { it.key == expandedGroupKey && it.books.isNotEmpty() }
    val lastGroupIndex = groups.lastIndex

    groups.forEachIndexed { index, group ->
        val isExpanded = index == expandedIndex
        val isSegmentTop = isExpanded || index == 0 || (expandedIndex != -1 && index - 1 == expandedIndex)
        val isSegmentBottom = !isExpanded &&
            (index == lastGroupIndex || (expandedIndex != -1 && index + 1 == expandedIndex))
        val hasTrailingGap = isExpanded || index < lastGroupIndex

        item(
            key = "stats_rank_group_${dimensionTag}_${group.key}",
            contentType = "stats_rank_group",
        ) {
            GroupRankHeaderRow(
                group = group,
                isSeries = isSeries,
                isExpanded = isExpanded,
                isSegmentTop = isSegmentTop,
                isSegmentBottom = isSegmentBottom,
                skeuomorphicCover = skeuomorphicCover,
                onClick = { onToggleGroup(group.key) },
                modifier = Modifier
                    .animateItem(placementSpec = MotionTokens.SmoothPlacementIntOffset)
                    .padding(horizontal = StatsTopRankDefaults.HorizontalPadding)
                    .padding(bottom = if (hasTrailingGap) ListItemDefaults.SegmentedGap else 0.dp),
            )
        }

        if (isExpanded) {
            val segmentCount = 1 + group.books.size
            val lastSubIndex = group.books.lastIndex
            itemsIndexed(
                items = group.books,
                key = { _, sub -> "stats_rank_sub_${dimensionTag}_${group.key}_${sub.book.id}" },
                contentType = { _, _ -> "stats_rank_sub_book" },
            ) { subIndex, subBook ->
                val needsBottomGap = subIndex < lastSubIndex || index < lastGroupIndex
                GroupExpandedBookRow(
                    item = subBook,
                    isSeries = isSeries,
                    shapes = ListItemDefaults.expressiveSegmentedShapes(
                        index = subIndex + 1,
                        count = segmentCount,
                    ),
                    skeuomorphicCover = skeuomorphicCover,
                    onClick = { onOpenBookDetail(subBook.book.id) },
                    modifier = Modifier
                        .animateItem(placementSpec = MotionTokens.SmoothPlacementIntOffset)
                        .padding(horizontal = StatsTopRankDefaults.HorizontalPadding)
                        .padding(bottom = if (needsBottomGap) ListItemDefaults.SegmentedGap else 0.dp),
                )
            }
        }
    }
}

// endregion

// region 2. 排行条目组件

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookRankRow(
    item: BookReadingRankItem,
    shapes: ListItemShapes,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val progressPct = (item.progressPercent * PERCENT_SCALE).roundToInt()

    ExpressiveSegmentedListItem(
        selected = false,
        onClick = onClick,
        interactionSource = interactionSource,
        shapes = shapes,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = {
            BookCover(
                book = item.book,
                skeuomorphic = skeuomorphicCover,
                isOpeningAsCover = false,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            )
        },
        content = {
            Text(
                text = item.book.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = formatRankMeta(item.totalDurationMs, item.sessionCount),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            ProgressPercentPill(progressPct = progressPct)
        },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GroupRankHeaderRow(
    group: GroupReadingRankItem,
    isSeries: Boolean,
    isExpanded: Boolean,
    isSegmentTop: Boolean,
    isSegmentBottom: Boolean,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val coverBooks = remember(group.books) { group.books.map { it.book } }
    val defaultShapes = ListItemDefaults.shapes()
    // 底层交付直角并在 Draw 阶段执行动态圆角裁剪，避免默认圆角与动态分组切分冲突
    val unclippedShapes = remember(defaultShapes) {
        defaultShapes.copy(
            shape = RectangleShape,
            selectedShape = PillShape,
            focusedShape = RectangleShape,
            hoveredShape = RectangleShape,
            pressedShape = RectangleShape,
        )
    }

    val topCornerDp by animateDpAsState(
        targetValue = if (isSegmentTop) StatsTopRankDefaults.OuterCorner else StatsTopRankDefaults.InnerCorner,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "group_rank_top_corner",
    )
    val bottomCornerDp by animateDpAsState(
        targetValue = if (isSegmentBottom) StatsTopRankDefaults.OuterCorner else StatsTopRankDefaults.InnerCorner,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "group_rank_bottom_corner",
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "group_rank_arrow_rotation",
    )

    val allSeriesCompleted = isSeries &&
        group.libraryBookCount > 0 &&
        group.completedBookCount >= group.libraryBookCount

    ExpressiveSegmentedListItem(
        selected = false,
        onClick = onClick,
        interactionSource = interactionSource,
        shapes = unclippedShapes,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = {
            BookCoverCollage(
                books = coverBooks,
                skeuomorphic = skeuomorphicCover,
                tilePadding = StatsTopRankDefaults.CollageTilePadding,
                tileSpacing = StatsTopRankDefaults.CollageTileSpacing,
                tileCorner = StatsTopRankDefaults.CollageTileCorner,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            )
        },
        content = {
            Text(
                text = group.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = formatRankMeta(group.totalDurationMs, group.sessionCount),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = PillShape,
                    color = if (allSeriesCompleted) colorScheme.primaryContainer else colorScheme.secondaryContainer,
                ) {
                    val badgeText = if (isSeries && group.completedBookCount > 0) {
                        stringResource(
                            R.string.stats_rank_series_completed_ratio,
                            group.completedBookCount,
                            group.libraryBookCount,
                        )
                    } else {
                        pluralStringResource(
                            R.plurals.stats_rank_book_count,
                            group.books.size,
                            group.books.size,
                        )
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (allSeriesCompleted) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colorScheme.outline,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = arrowRotation },
                )
            }
        },
        modifier = modifier.graphicsLayer {
            val topPx = with(density) { topCornerDp.toPx().coerceAtLeast(0f) }
            val bottomPx = with(density) { bottomCornerDp.toPx().coerceAtLeast(0f) }
            shape = RoundedCornerShape(
                topStart = topPx,
                topEnd = topPx,
                bottomStart = bottomPx,
                bottomEnd = bottomPx,
            )
            clip = true
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GroupExpandedBookRow(
    item: BookReadingRankItem,
    isSeries: Boolean,
    shapes: ListItemShapes,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val progressPct = (item.progressPercent * PERCENT_SCALE).roundToInt()
    val displayTitle = if (isSeries) {
        val pos = item.book.seriesPosition
        if (pos != null && pos > 0f) {
            val posText = if (pos % 1f == 0f) pos.toInt().toString() else pos.toString()
            stringResource(R.string.stats_rank_series_book_title, posText, item.book.title)
        } else {
            item.book.title
        }
    } else {
        item.book.title
    }

    ExpressiveSegmentedListItem(
        selected = false,
        onClick = onClick,
        interactionSource = interactionSource,
        shapes = shapes,
        colors = ListItemDefaults.expressiveSegmentedColors(),
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            ) {
                BookCover(
                    book = item.book,
                    skeuomorphic = skeuomorphicCover,
                    isOpeningAsCover = false,
                    modifier = Modifier.width(StatsTopRankDefaults.SubBookCoverWidth),
                )
            }
        },
        content = {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = formatRankMeta(item.totalDurationMs, item.sessionCount),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            ProgressPercentPill(progressPct = progressPct)
        },
        modifier = modifier,
    )
}

// endregion

// region 3. 辅助微组件与空状态

@Composable
private fun ProgressPercentPill(progressPct: Int) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(shape = PillShape, color = colorScheme.primaryContainer) {
        Text(
            text = stringResource(R.string.stats_progress_percent, progressPct),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun StatsRankEmptyCard(
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 22.dp),
        )
    }
}

@Composable
private fun formatRankMeta(durationMs: Long, sessionCount: Int): String {
    val durationText = formatReadingDuration(durationMs)
    val sessionsText = pluralStringResource(R.plurals.stats_rank_sessions, sessionCount, sessionCount)
    return stringResource(R.string.stats_rank_meta_duration_sessions, durationText, sessionsText)
}

// endregion
