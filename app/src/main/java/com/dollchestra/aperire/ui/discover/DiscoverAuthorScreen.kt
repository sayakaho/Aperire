package com.dollchestra.aperire.ui.discover

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.extension.RemoteAuthorProfile
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptySectionCard
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class DiscoverAuthorUiState(
    val extensionId: String,
    val authorId: String,
    val initialAuthorName: String,
    val profile: RemoteAuthorProfile? = null,
    val works: List<RemoteWorkSummary> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: Throwable? = null,
    val libraryStatusByWorkKey: Map<String, RemoteWorkLibraryStatus> = emptyMap(),
) {
    val displayName: String
        get() = profile?.name?.takeIf { it.isNotBlank() } ?: initialAuthorName
}

class DiscoverAuthorViewModel(
    application: Application,
    private val extensionId: String,
    private val authorId: String,
    initialAuthorName: String,
) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)
    private val downloadExecutor = AppDataRegistry.extensionDownloadExecutor(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)

    private val _uiState = MutableStateFlow(
        DiscoverAuthorUiState(
            extensionId = extensionId,
            authorId = authorId,
            initialAuthorName = initialAuthorName,
        )
    )
    val uiState: StateFlow<DiscoverAuthorUiState> = _uiState.asStateFlow()

    init {
        observeLibraryBindings()
        loadPage(page = 1, append = false)
    }

    fun refresh() = loadPage(page = 1, append = false)

    fun loadNextPage() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasNextPage) return
        loadPage(page = state.page + 1, append = true)
    }

    private fun loadPage(page: Int, append: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                if (append) it.copy(isLoadingMore = true) else it.copy(isLoading = true, error = null)
            }
            val result = runCatching { extensionRepository.getAuthor(extensionId, authorId, page) }
            result.onSuccess { profile ->
                _uiState.update { current ->
                    val merged = if (append) {
                        val seen = current.works.mapTo(HashSet(current.works.size)) { it.workId }
                        current.works + profile.works.filter { seen.add(it.workId) }
                    } else {
                        profile.works
                    }
                    current.copy(
                        profile = profile,
                        works = merged,
                        page = page,
                        hasNextPage = profile.hasNextPage,
                        isLoading = false,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(isLoading = false, isLoadingMore = false, error = err) }
            }
        }
    }

    private fun observeLibraryBindings() {
        viewModelScope.launch {
            combine(
                downloadExecutor.observeAllBindings(),
                bookRepository.observeAllBooksIncludingArchived(),
            ) { bindings, books ->
                val bookIdByUuid = books
                    .filter { it.shelfState == ShelfState.ON_SHELF }
                    .associate { it.bookUuid to it.id }
                bindings.mapNotNull { binding ->
                    val bookId = bookIdByUuid[binding.bookUuid] ?: return@mapNotNull null
                    remoteWorkKey(binding.extensionId, binding.remoteWorkId) to RemoteWorkLibraryStatus(
                        bookId = bookId,
                        hasUnreadUpdate = binding.hasUnreadRemoteUpdate,
                    )
                }.toMap()
            }.collect { map ->
                _uiState.update { it.copy(libraryStatusByWorkKey = map) }
            }
        }
    }

    companion object {
        fun provideFactory(
            application: Application,
            extensionId: String,
            authorId: String,
            initialAuthorName: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DiscoverAuthorViewModel(
                    application = application,
                    extensionId = extensionId,
                    authorId = authorId,
                    initialAuthorName = initialAuthorName,
                ) as T
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverAuthorScreen(
    viewModel: DiscoverAuthorViewModel,
    onBack: () -> Unit,
    onOpenWorkDetail: (extensionId: String, workId: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    AperireScaffold(
        title = state.displayName.ifBlank { stringResource(R.string.discover_author_title) },
        modifier = modifier,
        onBack = onBack,
        contentWidth = AperireContentWidth.Readable,
        actions = {
            val webUrl = state.profile?.webUrl
            if (!webUrl.isNullOrBlank()) {
                ExpressiveToggleIconButton(
                    icon = AperireIcons.OpenInNew,
                    contentDescription = stringResource(R.string.discover_work_open_in_browser),
                    tooltip = stringResource(R.string.discover_work_open_in_browser),
                    onClick = { openExternalBrowser(context, webUrl) },
                )
            }
        },
    ) { contentPadding ->
        val profile = state.profile
        val error = state.error

        when {
            state.isLoading && profile == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    CircularProgressIndicator()
                }
            }

            error != null && profile == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    AperireEmptyState(
                        title = stringResource(R.string.discover_error_title),
                        description = resolveDiscoverErrorMessage(context, error),
                        icon = AperireIcons.ErrorOutline,
                        decoration = AperireEmptyStateDecoration.Interrupted,
                        tone = AperireEmptyStateTone.Error,
                        action = {
                            Button(onClick = viewModel::refresh, shape = PillShape) {
                                Text(stringResource(R.string.discover_retry))
                            }
                        },
                    )
                }
            }

            else -> {
                LazyColumn(
                    contentPadding = contentPadding,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (profile != null) {
                        item(key = "author_header") {
                            SegmentedGroup(
                                modifier = Modifier.padding(bottom = AperireListSpacing.SectionGap),
                            ) {
                                item(key = "author_profile") {
                                    ExpressiveSegmentedListItem(
                                        leadingContent = {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.size(48.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = AperireIcons.Person,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(26.dp),
                                                    )
                                                }
                                            }
                                        },
                                        content = {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = profile.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                if (!profile.bio.isNullOrBlank()) {
                                                    Text(
                                                        text = profile.bio,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    item(key = "author_works_header") {
                        SectionHeader(title = stringResource(R.string.discover_author_works))
                    }

                    if (state.works.isEmpty()) {
                        item(key = "author_works_empty") {
                            AperireEmptySectionCard(
                                title = stringResource(R.string.discover_author_empty_works),
                                icon = AperireIcons.MenuBook,
                            )
                        }
                    } else {
                        segmentedGroup(
                            keyPrefix = "author_works",
                            bottomSpacing = AperireListSpacing.BlockGap,
                        ) {
                            state.works.forEachIndexed { index, work ->
                                item(key = work.workId) {
                                    if (index >= state.works.lastIndex - 2 && state.hasNextPage && !state.isLoadingMore) {
                                        LaunchedEffect(state.page, state.works.size) {
                                            viewModel.loadNextPage()
                                        }
                                    }
                                    RemoteWorkSegmentedRow(
                                        work = work,
                                        libraryStatus = state.libraryStatusByWorkKey[remoteWorkKey(state.extensionId, work.workId)],
                                        onClick = { onOpenWorkDetail(state.extensionId, work.workId, work.title) },
                                    )
                                }
                            }
                        }

                        if (state.isLoadingMore || state.hasNextPage) {
                            item(key = "author_footer") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                ) {
                                    if (state.isLoadingMore) {
                                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                                    } else {
                                        TextButton(onClick = viewModel::loadNextPage, shape = PillShape) {
                                            Text(stringResource(R.string.discover_load_more))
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
