package com.dollchestra.aperire.ui.library

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import com.dollchestra.aperire.ui.components.SectionHeader
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.ReadingHistoryBucket
import com.dollchestra.aperire.domain.library.ReadingHistoryEntry
import com.dollchestra.aperire.domain.library.ReadingHistorySection
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.library.buildReadingHistorySections
import com.dollchestra.aperire.ui.components.BookCard
import com.dollchestra.aperire.ui.components.BookCardStyle
import com.dollchestra.aperire.ui.components.EmptyStateDecoration
import com.dollchestra.aperire.ui.components.ExpressiveEmptyState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface HistoryAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : HistoryAction
}

/**
 * 阅读历史屏幕，将历史记录按相对时间与月份划分为分段板块。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HistoryScreen(
    viewModel: BookshelfViewModel,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    contentPaddingBottom: PaddingValues = PaddingValues(bottom = 108.dp),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val history by viewModel.readingHistory.collectAsState()
    val readingProgressMap by viewModel.readingProgressMap.collectAsState()
    val settings by viewModel.settings.collectAsState()

    HistoryContent(
        history = history,
        progressMap = readingProgressMap,
        settings = settings,
        onOpenBook = onOpenBook,
        actions = actions,
        contentPaddingBottom = contentPaddingBottom,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope
    )
}

/**
 * 阅读历史内容展示，支持空状态提示与书籍卡片分段列表。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HistoryContent(
    history: List<ReadingHistoryEntry>,
    progressMap: Map<Long, ReadingProgress>,
    settings: BookshelfSettings,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    contentPaddingBottom: PaddingValues = PaddingValues(bottom = 108.dp),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val sections = remember(history) {
        buildReadingHistorySections(
            entries = history,
            now = System.currentTimeMillis(),
            zone = ZoneId.systemDefault()
        )
    }
    val monthFormatter = remember {
        val locale = Locale.getDefault()
        DateTimeFormatter.ofPattern(
            AndroidDateFormat.getBestDateTimePattern(locale, "yMMMM"),
            locale
        ).withZone(ZoneId.systemDefault())
    }
    val cardStyle = remember(
        settings.skeuomorphicCover,
        settings.showProgressIndicator,
        settings.showCardShadow,
        settings.twoLineTitle,
        settings.coverOnly
    ) {
        BookCardStyle(
            skeuomorphicCover = settings.skeuomorphicCover,
            showProgressIndicator = settings.showProgressIndicator,
            showCardShadow = settings.showCardShadow,
            twoLineTitle = settings.twoLineTitle,
            coverOnly = settings.coverOnly
        )
    }

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.history_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = actions,
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (sections.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                ExpressiveEmptyState(
                    icon = Icons.Default.HistoryEdu,
                    title = stringResource(R.string.history_empty_title),
                    description = stringResource(R.string.history_empty_desc),
                    decoration = EmptyStateDecoration.Stacked
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPaddingBottom.calculateBottomPadding()
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                sections.forEach { section ->
                    item(key = sectionKey(section)) {
                        SectionHeader(title = sectionTitle(section, monthFormatter))
                    }
                    items(section.entries, key = { it.book.id }) { entry ->
                        val book = entry.book
                        val lastChapter = progressMap[book.id]?.resumeChapterIndex ?: 0
                        val isOpeningAsCover = book.isOpeningAsCover(lastChapter)
                        val progress = progressMap[book.id]?.readProgressPercent ?: 0f
                        BookCard(
                            book = book,
                            onClick = { onOpenBook(book.id, lastChapter, isOpeningAsCover) },
                            viewMode = BookshelfViewMode.List,
                            style = cardStyle,
                            progressPercent = progress,
                            isOpeningAsCover = isOpeningAsCover
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HistoryContentPreview() {
    MaterialTheme {
        HistoryContent(
            history = emptyList(),
            progressMap = emptyMap(),
            settings = BookshelfSettings(),
            onOpenBook = { _, _, _ -> }
        )
    }
}

private fun sectionKey(section: ReadingHistorySection): String = when (section) {
    is ReadingHistorySection.Relative -> "relative_${section.bucket.name}"
    is ReadingHistorySection.Month -> "month_${section.monthStart}"
}

@Composable
private fun sectionTitle(
    section: ReadingHistorySection,
    monthFormatter: DateTimeFormatter
): String = when (section) {
    is ReadingHistorySection.Relative -> stringResource(
        when (section.bucket) {
            ReadingHistoryBucket.WithinHour -> R.string.history_section_within_hour
            ReadingHistoryBucket.WithinDay -> R.string.history_section_within_day
            ReadingHistoryBucket.WithinWeek -> R.string.history_section_within_week
            ReadingHistoryBucket.WithinMonth -> R.string.history_section_within_month
        }
    )
    is ReadingHistorySection.Month -> monthFormatter.format(Instant.ofEpochMilli(section.monthStart))
}
