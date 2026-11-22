package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.ui.components.history.HistoryBotanicalBackdrop
import com.dollchestra.aperire.ui.components.history.HistoryBotanicalForeground
import com.dollchestra.aperire.ui.components.history.HistoryStatsHeroCard
import com.dollchestra.aperire.ui.components.history.HistoryZineCallbacks
import com.dollchestra.aperire.ui.components.history.historyZineItems
import com.dollchestra.aperire.ui.components.history.rememberHistoryAtmosphereClock
import com.dollchestra.aperire.ui.components.history.rememberZineDateFormatters
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

private const val FALLBACK_ZINE_ITEM_HEIGHT_PX = 280f

@Composable
fun HistoryScreen(
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    viewModel: HistoryViewModel = viewModel(),
    onPrewarmBook: ((Long, Boolean) -> Unit)? = null,
    onOpenBookDetail: (Long) -> Unit = {},
    onOpenStats: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    isAmbientActive: Boolean = true,
) {
    val uiState by viewModel.uiState.collectAsState()

    HistoryContent(
        timeline = uiState.timeline,
        statistics = uiState.statistics,
        progressMap = uiState.progressMap,
        skeuomorphicCover = uiState.skeuomorphicCover,
        showProgressIndicator = uiState.showProgressIndicator,
        onOpenBook = onOpenBook,
        onPrewarmBook = onPrewarmBook,
        onOpenBookDetail = onOpenBookDetail,
        onOpenStats = onOpenStats,
        actions = actions,
        isAmbientActive = isAmbientActive,
    )
}

@Composable
fun HistoryContent(
    timeline: List<ReadingDayCluster>,
    statistics: ReadingStatisticsSummary,
    progressMap: Map<Long, ReadingProgress>,
    skeuomorphicCover: Boolean,
    showProgressIndicator: Boolean,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    onPrewarmBook: ((Long, Boolean) -> Unit)? = null,
    onOpenBookDetail: (Long) -> Unit = {},
    onOpenStats: () -> Unit = {},
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    isAmbientActive: Boolean = true,
) {
    val listState = rememberLazyListState()
    val formatters = rememberZineDateFormatters()
    val zineCallbacks = remember(progressMap, onOpenBook, onPrewarmBook, onOpenBookDetail) {
        HistoryZineCallbacks(
            resumeChapterProvider = { bookId -> progressMap[bookId]?.resumeChapterIndex ?: 0 },
            onOpenBook = onOpenBook,
            onPrewarmBook = onPrewarmBook,
            onOpenBookDetail = onOpenBookDetail,
        )
    }
    val horizontalSafePadding = AperireScaffoldDefaults.ContentHorizontalPadding
    val itemHeightsPx = remember { mutableMapOf<Int, Int>() }
    val scrollParallaxState = remember { mutableFloatStateOf(0f) }
    val ambientSecondsState = rememberHistoryAtmosphereClock(isAmbientActive = isAmbientActive)
    val latestTimeOfDay = timeline.firstOrNull()?.nodes?.firstOrNull()?.timeOfDay
        ?: ReadingTimeOfDay.Day

    // 缓存已滚过条目的实测像素高度，确保变高 Zine 跨栏滚动视差连续平滑且不触发重组。
    LaunchedEffect(listState, timeline) {
        itemHeightsPx.clear()
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo.forEach { info ->
                itemHeightsPx[info.index] = info.size
            }
            val firstIdx = listState.firstVisibleItemIndex
            var offsetPx = listState.firstVisibleItemScrollOffset.toFloat()
            for (idx in 0 until firstIdx) {
                offsetPx += itemHeightsPx[idx]?.toFloat() ?: FALLBACK_ZINE_ITEM_HEIGHT_PX
            }
            offsetPx
        }.collect { offsetPx ->
            scrollParallaxState.floatValue = offsetPx
        }
    }

    AperireScaffold(
        title = stringResource(R.string.history_title),
        tier = AperireTopBarTier.Primary,
        actions = actions,
        featherEnabled = true,
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentHorizontalPadding = 0.dp,
        modifier = modifier,
    ) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            HistoryBotanicalBackdrop(
                ambientSeconds = { ambientSecondsState.value },
                scrollParallaxPx = { scrollParallaxState.floatValue },
                timeOfDay = latestTimeOfDay,
            )

            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "history_stats_hero_card", contentType = "history_stats_hero_card") {
                    HistoryStatsHeroCard(
                        summary = statistics,
                        scrollParallaxPx = { scrollParallaxState.floatValue },
                        onOpenStats = onOpenStats,
                        isAmbientActive = isAmbientActive,
                        modifier = Modifier
                            .padding(horizontal = horizontalSafePadding)
                            .padding(top = 4.dp, bottom = 10.dp)
                    )
                }

                if (timeline.isEmpty()) {
                    item(key = "history_empty_garden", contentType = "empty_state") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalSafePadding)
                                .padding(top = 48.dp, bottom = 32.dp)
                        ) {
                            ExpressiveEmptyState(
                                icon = Icons.Default.LocalFlorist,
                                title = stringResource(R.string.history_empty_title),
                                description = stringResource(R.string.history_empty_desc),
                                decoration = EmptyStateDecoration.Stacked
                            )
                        }
                    }
                } else {
                    historyZineItems(
                        clusters = timeline,
                        listState = listState,
                        horizontalContentPadding = horizontalSafePadding,
                        skeuomorphicCover = skeuomorphicCover,
                        showProgressIndicator = showProgressIndicator,
                        formatters = formatters,
                        callbacks = zineCallbacks,
                    )

                    item(key = "history_zine_bottom_spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            if (timeline.isNotEmpty()) {
                HistoryBotanicalForeground(
                    ambientSeconds = { ambientSecondsState.value },
                    scrollParallaxPx = { scrollParallaxState.floatValue },
                    timeOfDay = latestTimeOfDay,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HistoryContentPreview() {
    AperireTheme {
        HistoryContent(
            timeline = emptyList(),
            statistics = ReadingStatisticsSummary(),
            progressMap = emptyMap(),
            skeuomorphicCover = true,
            showProgressIndicator = true,
            onOpenBook = { _, _, _ -> }
        )
    }
}
