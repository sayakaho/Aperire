package com.dollchestra.aperire.ui.library

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import com.dollchestra.aperire.ui.components.BookCard
import com.dollchestra.aperire.ui.components.EmptyStateDecoration
import com.dollchestra.aperire.ui.components.ExpressiveEmptyState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HistoryScreen(
    viewModel: BookshelfViewModel,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    contentPaddingBottom: PaddingValues = PaddingValues(bottom = 96.dp),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val books by viewModel.historyBooks.collectAsState()
    val readingProgressMap by viewModel.readingProgressMap.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    AperireScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
        if (books.isEmpty()) {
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
                    bottom = contentPaddingBottom.calculateBottomPadding() + 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(books, key = { it.id }) { book ->
                    val lastChapter = readingProgressMap[book.id]?.chapterIndex ?: 0
                    val isOpeningAsCover = book.format.equals("epub", ignoreCase = true) && lastChapter == 0
                    val progress = readingProgressMap[book.id]?.progressPercent ?: 0f
                    BookCard(
                        book = book,
                        onClick = { onOpenBook(book.id, lastChapter, isOpeningAsCover) },
                        viewMode = BookshelfViewMode.List,
                        progressPercent = progress,
                        isOpeningAsCover = isOpeningAsCover,
                        skeuomorphicCover = settings.skeuomorphicCover,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }
            }
        }
    }
}
