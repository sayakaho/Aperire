package com.dollchestra.aperire.ui.library

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopAppBar
import com.dollchestra.aperire.ui.components.book.BookCard
import com.dollchestra.aperire.ui.components.book.BookCardStyle
import com.dollchestra.aperire.ui.components.book.BookGroupCard
import com.dollchestra.aperire.ui.designsystem.kit.CreateCategoryDialog
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

sealed interface BookshelfAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : BookshelfAction
    data class OpenBookDetail(val bookId: Long) : BookshelfAction
    data object Refresh : BookshelfAction
    data class SelectCategory(val category: BookshelfCategory) : BookshelfAction
    data class AddCategory(val name: String, val selectAfterCreate: Boolean = true) : BookshelfAction
    data class SetBooksCategories(val bookIds: Set<Long>, val categoryIds: List<Long>) : BookshelfAction
    data class DeleteBooks(val bookIds: Set<Long>) : BookshelfAction
    data class SetGroupBy(val groupBy: BookshelfGroupBy) : BookshelfAction
    data class SetSortBy(val sortBy: BookshelfSortBy) : BookshelfAction
    data class SetSortOrder(val order: BookshelfSortOrder) : BookshelfAction
    data class SetGridColumns(val columns: Int) : BookshelfAction
    data class SetActiveGroup(val group: BookGroup?) : BookshelfAction
    data object NavigateToBookManagement : BookshelfAction
}

internal sealed interface BookshelfModal {
    data object None : BookshelfModal
    data object SortBottomSheet : BookshelfModal

    data class AddCategoryDialog(val returnToSelectionIds: Set<Long>? = null) : BookshelfModal {
        init {
            require(returnToSelectionIds == null || returnToSelectionIds.isNotEmpty()) {
                "returnToSelectionIds must be null or non-empty"
            }
        }
    }

    data class CategoryAssignment(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "CategoryAssignment requires non-empty bookIds"
            }
        }
    }

    data class DeleteConfirm(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "DeleteConfirm requires non-empty bookIds"
            }
        }
    }
}

internal data class BookshelfInteractionState(
    val selectedBookIds: Set<Long> = emptySet(),
    val activeModal: BookshelfModal = BookshelfModal.None
) {
    val isInSelectionMode: Boolean get() = selectedBookIds.isNotEmpty()
}

internal fun BookshelfInteractionState.reconcile(
    validBookIds: Set<Long>
): BookshelfInteractionState {
    val prunedSelection = selectedBookIds.intersect(validBookIds)
    val reconciledModal = when (val modal = activeModal) {
        BookshelfModal.None -> BookshelfModal.None
        BookshelfModal.SortBottomSheet -> {
            if (prunedSelection.isNotEmpty()) BookshelfModal.None else BookshelfModal.SortBottomSheet
        }
        is BookshelfModal.AddCategoryDialog -> {
            val returnIds = modal.returnToSelectionIds
            if (returnIds == null) {
                modal
            } else if (prunedSelection.isEmpty()) {
                BookshelfModal.None
            } else {
                val validReturnIds = returnIds.intersect(validBookIds).intersect(prunedSelection)
                if (validReturnIds.isEmpty()) BookshelfModal.None
                else BookshelfModal.AddCategoryDialog(validReturnIds)
            }
        }
        is BookshelfModal.CategoryAssignment -> {
            if (prunedSelection.isEmpty()) {
                BookshelfModal.None
            } else {
                val validModalIds = modal.bookIds.intersect(validBookIds).intersect(prunedSelection)
                if (validModalIds.isEmpty()) BookshelfModal.None
                else BookshelfModal.CategoryAssignment(validModalIds)
            }
        }
        is BookshelfModal.DeleteConfirm -> {
            if (prunedSelection.isEmpty()) {
                BookshelfModal.None
            } else {
                val validModalIds = modal.bookIds.intersect(validBookIds).intersect(prunedSelection)
                if (validModalIds.isEmpty()) BookshelfModal.None
                else BookshelfModal.DeleteConfirm(validModalIds)
            }
        }
    }
    return BookshelfInteractionState(
        selectedBookIds = prunedSelection,
        activeModal = reconciledModal
    )
}

private fun BookshelfInteractionState.withUpdatedSelection(
    nextSelected: Set<Long>
): BookshelfInteractionState {
    val nextModal = when (val modal = activeModal) {
        BookshelfModal.None -> BookshelfModal.None
        BookshelfModal.SortBottomSheet -> BookshelfModal.None
        is BookshelfModal.AddCategoryDialog -> {
            if (modal.returnToSelectionIds == null) modal else BookshelfModal.None
        }
        is BookshelfModal.CategoryAssignment,
        is BookshelfModal.DeleteConfirm -> BookshelfModal.None
    }
    return BookshelfInteractionState(
        selectedBookIds = nextSelected,
        activeModal = nextModal
    )
}

internal fun BookshelfInteractionState.toggleBookSelection(bookId: Long): BookshelfInteractionState {
    val nextSelected = if (bookId in selectedBookIds) {
        selectedBookIds - bookId
    } else {
        selectedBookIds + bookId
    }
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.toggleGroupSelection(group: BookGroup): BookshelfInteractionState {
    val groupBookIds = group.books.map { it.id }.toSet()
    if (groupBookIds.isEmpty()) return this
    val allInGroupSelected = groupBookIds.all { it in selectedBookIds }
    val nextSelected = if (allInGroupSelected) {
        selectedBookIds - groupBookIds
    } else {
        selectedBookIds + groupBookIds
    }
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.toggleSelectAll(targetBooks: List<Book>): BookshelfInteractionState {
    val targetIds = targetBooks.map { it.id }.toSet()
    if (targetIds.isEmpty()) return clearSelection()
    val allSelected = targetIds.all { it in selectedBookIds }
    val nextSelected = if (allSelected) emptySet() else targetIds
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.clearSelection(): BookshelfInteractionState =
    withUpdatedSelection(emptySet())

internal fun BookshelfInteractionState.openSortBottomSheet(): BookshelfInteractionState {
    if (isInSelectionMode) return this
    return copy(activeModal = BookshelfModal.SortBottomSheet)
}

internal fun BookshelfInteractionState.openAddCategoryDialog(): BookshelfInteractionState {
    return copy(activeModal = BookshelfModal.AddCategoryDialog(returnToSelectionIds = null))
}

internal fun BookshelfInteractionState.openCategoryAssignment(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.CategoryAssignment(snapshot)
    )
}

internal fun BookshelfInteractionState.openDeleteConfirm(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.DeleteConfirm(snapshot)
    )
}

internal fun BookshelfInteractionState.openAddCategoryFromAssignment(): BookshelfInteractionState {
    val assignment = activeModal as? BookshelfModal.CategoryAssignment ?: return this
    val returnIds = assignment.bookIds.intersect(selectedBookIds)
    if (returnIds.isEmpty()) return clearSelection()
    return copy(activeModal = BookshelfModal.AddCategoryDialog(returnToSelectionIds = returnIds))
}

internal fun BookshelfInteractionState.dismissModal(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val modal = activeModal
    if (modal is BookshelfModal.AddCategoryDialog && modal.returnToSelectionIds != null) {
        val candidateIds = modal.returnToSelectionIds.intersect(selectedBookIds)
        val validReturnIds = if (validBookIds != null) {
            candidateIds.intersect(validBookIds)
        } else {
            candidateIds
        }
        return if (validReturnIds.isNotEmpty()) {
            copy(
                selectedBookIds = if (validBookIds != null) selectedBookIds.intersect(validBookIds) else selectedBookIds,
                activeModal = BookshelfModal.CategoryAssignment(validReturnIds)
            )
        } else {
            copy(activeModal = BookshelfModal.None)
        }
    }
    return copy(activeModal = BookshelfModal.None)
}

internal fun BookshelfInteractionState.completeModalAction(): BookshelfInteractionState =
    BookshelfInteractionState()

// ============================================================================
// 1. 入口调度层 (BookshelfScreen)
// ============================================================================

/**
 * 书架主界面，负责 ViewModel 状态订阅、Snackbar 提示与业务事件路由。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfScreen(
    viewModel: BookshelfViewModel,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    onOpenBookDetail: (Long) -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    onNavigateToBookManagement: () -> Unit = {},
    onNavigateToCategoryManagement: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    isTopActive: Boolean = true
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsState()

    val refreshHealedTemplate = stringResource(R.string.bookshelf_refresh_healed_count)
    val refreshImportedTemplate = stringResource(R.string.bookshelf_refresh_imported_count)
    val refreshMissingTemplate = stringResource(R.string.bookshelf_refresh_missing_count)
    val refreshCloudSyncedMsg = stringResource(R.string.bookshelf_refresh_cloud_synced)
    val refreshCloudFailedMsg = stringResource(R.string.bookshelf_refresh_cloud_failed)
    val refreshUpToDateMsg = stringResource(R.string.bookshelf_refresh_up_to_date)

    LaunchedEffect(Unit) {
        viewModel.refreshSummary.collect { summary ->
            val parts = mutableListOf<String>()
            if (summary.importedCount > 0) {
                parts.add(refreshImportedTemplate.format(summary.importedCount))
            }
            if (summary.inspection.healedCount > 0) {
                parts.add(refreshHealedTemplate.format(summary.inspection.healedCount))
            }
            if (summary.inspection.missingCount > 0) {
                parts.add(refreshMissingTemplate.format(summary.inspection.missingCount))
            }
            when (summary.cloudSyncOutcome) {
                is CloudSyncOutcome.Success -> parts.add(refreshCloudSyncedMsg)
                is CloudSyncOutcome.Failed -> parts.add(refreshCloudFailedMsg)
                is CloudSyncOutcome.Skipped -> Unit
            }
            if (parts.isNotEmpty()) {
                snackbarHostState.showSnackbar(parts.joinToString(" · "), withDismissAction = true)
            } else {
                snackbarHostState.showSnackbar(refreshUpToDateMsg, withDismissAction = true)
            }
        }
    }

    BookshelfContent(
        uiState = uiState,
        onAction = { action ->
            when (action) {
                is BookshelfAction.OpenBook -> onOpenBook(action.bookId, action.chapterIndex, action.isCover)
                is BookshelfAction.OpenBookDetail -> onOpenBookDetail(action.bookId)
                BookshelfAction.Refresh -> viewModel.refreshBookshelf()
                is BookshelfAction.SelectCategory -> viewModel.selectCategory(action.category)
                is BookshelfAction.AddCategory -> viewModel.addCategory(action.name, action.selectAfterCreate)
                is BookshelfAction.SetBooksCategories -> {
                    val count = action.bookIds.size
                    viewModel.setBooksCategories(action.bookIds, action.categoryIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.bookshelf_set_category_batch_success, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.DeleteBooks -> {
                    val count = action.bookIds.size
                    viewModel.deleteBooks(action.bookIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.bookshelf_delete_batch_success, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.SetGroupBy -> viewModel.setGroupBy(action.groupBy)
                is BookshelfAction.SetSortBy -> viewModel.setSortBy(action.sortBy)
                is BookshelfAction.SetSortOrder -> viewModel.setSortOrder(action.order)
                is BookshelfAction.SetGridColumns -> viewModel.setGridColumns(action.columns)
                is BookshelfAction.SetActiveGroup -> viewModel.setActiveGroup(action.group)
                BookshelfAction.NavigateToBookManagement -> onNavigateToBookManagement()
            }
        },
        actions = actions,
        isTopActive = isTopActive,
        snackbarHostState = snackbarHostState,
        getCategoriesForBook = { viewModel.getCategoriesForBook(it) },
        onNavigateToCategoryManagement = onNavigateToCategoryManagement,
        onNavigateToImport = onNavigateToImport
    )
}

// ============================================================================
// 2. 主装配中枢 (BookshelfContent)
// ============================================================================

/**
 * 书架主体内容，协调脚手架、顶栏、物理钻取容器、悬浮分类坞与对话框。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfContent(
    uiState: BookshelfUiState,
    onAction: (BookshelfAction) -> Unit,
    modifier: Modifier = Modifier,
    isTopActive: Boolean = true,
    onNavigateToImport: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    getCategoriesForBook: (Long) -> Flow<List<Category>> = { emptyFlow() },
    onNavigateToCategoryManagement: () -> Unit = {}
) {
    val books = uiState.books
    val readingProgressMap = uiState.readingProgressMap
    val selectedCategory = uiState.selectedCategory
    val allCategories = uiState.allCategories
    val categoryBookCounts = uiState.categoryBookCounts
    val roomCategories = uiState.roomCategories
    val settings = uiState.settings
    val isInitialDataLoaded = uiState.isInitialDataLoaded
    val isRefreshing = uiState.isRefreshing

    val pullRefreshState = rememberPullToRefreshState()

    val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val safeBottomInset = maxOf(navBarsBottom, mandatoryGesturesBottom)
    val contentBottomPadding = remember(safeBottomInset) {
        safeBottomInset + DockMetrics.Height + DockMetrics.BottomMargin + DockMetrics.ContentGap + 16.dp
    }

    var interactionState by remember { mutableStateOf(BookshelfInteractionState()) }
    var isPinchingGrid by remember { mutableStateOf(false) }

    // 钻取目标分组与自愈机制
    val activeGroupKey = uiState.activeGroupKey
    val currentActiveGroup = remember(uiState.displayItems, activeGroupKey) {
        if (activeGroupKey == null) null
        else {
            val found = uiState.displayItems.filterIsInstance<BookshelfDisplayItem.Group>()
                .find { it.group.type == activeGroupKey.type && it.group.name == activeGroupKey.name }
            found?.group
        }
    }

    val targetSelectableBooks = currentActiveGroup?.books ?: books
    val validBookIds = remember(targetSelectableBooks) {
        targetSelectableBooks.map { it.id }.toSet()
    }
    val reconciledState = remember(interactionState, validBookIds) {
        interactionState.reconcile(validBookIds)
    }
    LaunchedEffect(reconciledState) {
        if (interactionState != reconciledState) {
            interactionState = reconciledState
        }
    }

    val selectedBookIds = reconciledState.selectedBookIds
    val isInSelectionMode = reconciledState.isInSelectionMode
    val activeModal = reconciledState.activeModal

    // 缓存最后一次激活的分组，确保退出动画期间内容不闪白
    var cachedDetailGroup by remember { mutableStateOf<BookGroup?>(null) }
    if (currentActiveGroup != null) {
        cachedDetailGroup = currentActiveGroup
    }

    val haptic = LocalHapticFeedback.current
    val currentInteractionState by rememberUpdatedState(reconciledState)
    val currentValidBookIds by rememberUpdatedState(validBookIds)

    // 多选态手势优先拦截
    var selectionBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(
        enabled = isTopActive && isInSelectionMode && activeModal == BookshelfModal.None
    ) { progress ->
        try {
            progress.collect { backEvent ->
                selectionBackProgress = backEvent.progress
            }
            interactionState = currentInteractionState.clearSelection()
        } finally {
            selectionBackProgress = 0f
        }
    }

    val toggleBookSelection: (Long) -> Unit = remember {
        { bookId ->
            interactionState = currentInteractionState.toggleBookSelection(bookId)
        }
    }

    val toggleGroupSelection: (BookGroup) -> Unit = remember {
        { group ->
            interactionState = currentInteractionState.toggleGroupSelection(group)
        }
    }

    val onBookLongClick: (Long) -> Unit = remember {
        { bookId ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            toggleBookSelection(bookId)
        }
    }

    val onGroupLongClick: (BookGroup) -> Unit = remember {
        { group ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            toggleGroupSelection(group)
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var drillDownGestureProgress by remember { mutableFloatStateOf(0f) }

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BookshelfTopBar(
                isInSelectionMode = isInSelectionMode,
                selectedBookIds = selectedBookIds,
                activeGroup = currentActiveGroup,
                drillDownGestureProgress = drillDownGestureProgress,
                selectionBackProgress = selectionBackProgress,
                scrollBehavior = scrollBehavior,
                targetSelectableBooks = targetSelectableBooks,
                onCloseSelection = { interactionState = currentInteractionState.clearSelection() },
                onSelectAllToggle = { targetBooks ->
                    interactionState = currentInteractionState.toggleSelectAll(targetBooks)
                },
                onOpenBookDetail = { bookId -> onAction(BookshelfAction.OpenBookDetail(bookId)) },
                onOpenCategoryAssignment = {
                    interactionState = currentInteractionState.openCategoryAssignment(currentValidBookIds)
                },
                onOpenDeleteConfirm = {
                    interactionState = currentInteractionState.openDeleteConfirm(currentValidBookIds)
                },
                onBackFromGroup = { onAction(BookshelfAction.SetActiveGroup(null)) },
                onOpenSort = { interactionState = currentInteractionState.openSortBottomSheet() },
                onNavigateToImport = onNavigateToImport,
                actions = actions
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { onAction(BookshelfAction.Refresh) },
                state = pullRefreshState,
                enabled = !isInSelectionMode && activeModal == BookshelfModal.None && !isPinchingGrid,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val availableWidth = maxWidth
                    val adaptiveColumns = when {
                        availableWidth < 600.dp -> 3
                        availableWidth < 840.dp -> 4
                        availableWidth < 1200.dp -> 6
                        else -> 8
                    }
                    val columnCount = if (settings.gridColumns in 2..8) {
                        settings.gridColumns
                    } else {
                        adaptiveColumns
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

                    val categoryDockModifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .padding(horizontal = 16.dp, vertical = 4.dp)

                    BookshelfDrillDownContainer(
                        isDetailActive = currentActiveGroup != null,
                        enabled = isTopActive && !isInSelectionMode && activeModal == BookshelfModal.None,
                        onDismissRequest = { onAction(BookshelfAction.SetActiveGroup(null)) },
                        onGestureProgressChange = { drillDownGestureProgress = it },
                        modifier = Modifier.fillMaxSize(),
                        masterContent = {
                            val isContentEmpty = isInitialDataLoaded && books.isEmpty()
                            if (isContentEmpty) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ExpressiveEmptyState(
                                        icon = Icons.Default.Explore,
                                        title = stringResource(R.string.bookshelf_empty_title),
                                        description = stringResource(R.string.bookshelf_empty_desc)
                                    )
                                }
                            } else {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    BookshelfItemCanvas(
                                        items = uiState.displayItems,
                                        viewMode = settings.viewMode,
                                        gridColumns = columnCount,
                                        cardStyle = cardStyle,
                                        isInitialDataLoaded = isInitialDataLoaded,
                                        readingProgressMap = readingProgressMap,
                                        selectedBookIds = selectedBookIds,
                                        isInSelectionMode = isInSelectionMode,
                                        directReading = settings.directReading,
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 50.dp, bottom = contentBottomPadding),
                                        onBookClick = { book, lastChapter, isOpeningAsCover ->
                                            if (isInSelectionMode) {
                                                toggleBookSelection(book.id)
                                            } else if (settings.directReading) {
                                                onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                            } else {
                                                onAction(BookshelfAction.OpenBookDetail(book.id))
                                            }
                                        },
                                        onBookLongClick = onBookLongClick,
                                        onGroupClick = { group -> onAction(BookshelfAction.SetActiveGroup(group)) },
                                        onGroupLongClick = onGroupLongClick,
                                        onColumnsChange = { cols -> onAction(BookshelfAction.SetGridColumns(cols)) },
                                        onPinchingChange = { isPinchingGrid = it }
                                    )

                                    Box(modifier = categoryDockModifier) {
                                        BookshelfCategoryFloatingDock(
                                            categories = allCategories,
                                            selectedCategory = selectedCategory,
                                            onCategorySelect = { onAction(BookshelfAction.SelectCategory(it)) },
                                            onAddCategoryClick = {
                                                interactionState = currentInteractionState.openAddCategoryDialog()
                                            },
                                            onManageCategoriesClick = onNavigateToCategoryManagement,
                                            counts = if (settings.showCategoryCount) categoryBookCounts else emptyMap()
                                        )
                                    }
                                }
                            }
                        },
                        detailContent = {
                            val groupToRender = currentActiveGroup ?: cachedDetailGroup
                            if (groupToRender != null) {
                                key(groupToRender.type, groupToRender.name) {
                                    BookshelfItemCanvas(
                                        items = groupToRender.books.map { BookshelfDisplayItem.SingleBook(it) },
                                        viewMode = settings.viewMode,
                                        gridColumns = columnCount,
                                        cardStyle = cardStyle,
                                        isInitialDataLoaded = isInitialDataLoaded,
                                        readingProgressMap = readingProgressMap,
                                        selectedBookIds = selectedBookIds,
                                        isInSelectionMode = isInSelectionMode,
                                        directReading = settings.directReading,
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = contentBottomPadding),
                                        onBookClick = { book, lastChapter, isOpeningAsCover ->
                                            if (isInSelectionMode) {
                                                toggleBookSelection(book.id)
                                            } else if (settings.directReading) {
                                                onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                            } else {
                                                onAction(BookshelfAction.OpenBookDetail(book.id))
                                            }
                                        },
                                        onBookLongClick = onBookLongClick,
                                        onGroupClick = null,
                                        onGroupLongClick = null,
                                        onColumnsChange = { cols -> onAction(BookshelfAction.SetGridColumns(cols)) },
                                        onPinchingChange = { isPinchingGrid = it }
                                    )
                                }
                            }
                        }
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeBottomInset + DockMetrics.Height + DockMetrics.BottomMargin + DockMetrics.ContentGap)
                    .zIndex(2f)
            )
        }
    }

    when (val modal = activeModal) {
        BookshelfModal.None -> Unit
        is BookshelfModal.AddCategoryDialog -> {
            CreateCategoryDialog(
                onDismiss = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                },
                onConfirm = { name ->
                    onAction(
                        BookshelfAction.AddCategory(
                            name = name,
                            selectAfterCreate = modal.returnToSelectionIds == null
                        )
                    )
                }
            )
        }
        is BookshelfModal.CategoryAssignment -> {
            CategoryAssignmentDialog(
                selectedBookIds = modal.bookIds,
                roomCategories = roomCategories,
                getCategoriesForBook = getCategoriesForBook,
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                },
                onAddNewCategory = {
                    interactionState = currentInteractionState.openAddCategoryFromAssignment()
                },
                onConfirm = { bookIds, categoryIds ->
                    onAction(BookshelfAction.SetBooksCategories(bookIds, categoryIds))
                    interactionState = currentInteractionState.completeModalAction()
                }
            )
        }
        is BookshelfModal.DeleteConfirm -> {
            val count = modal.bookIds.size
            val confirmMessage = if (count == 1) {
                val singleBook = books.firstOrNull { it.id in modal.bookIds }
                stringResource(R.string.bookshelf_delete_confirm, singleBook?.title ?: "")
            } else {
                stringResource(R.string.bookshelf_delete_multiple_confirm, count)
            }

            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_delete_title),
                message = confirmMessage,
                icon = Icons.Default.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(BookshelfAction.DeleteBooks(modal.bookIds))
                    interactionState = currentInteractionState.completeModalAction()
                },
                onDismiss = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                }
            )
        }
        BookshelfModal.SortBottomSheet -> {
            BookshelfSortBottomSheet(
                groupBy = settings.groupBy,
                sortBy = settings.sortBy,
                sortOrder = settings.sortOrder,
                onGroupByChange = { newGroupBy -> onAction(BookshelfAction.SetGroupBy(newGroupBy)) },
                onSortByChange = { newSortBy -> onAction(BookshelfAction.SetSortBy(newSortBy)) },
                onSortOrderChange = { newSortOrder -> onAction(BookshelfAction.SetSortOrder(newSortOrder)) },
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                }
            )
        }
    }
}

// ============================================================================
// 3. 顶栏私有组件 (BookshelfTopBar)
// ============================================================================

/**
 * 书架顶栏组件，收敛常态、选择态、分组态三种模式的图标、平滑标题 Crossfade 及操作菜单。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfTopBar(
    isInSelectionMode: Boolean,
    selectedBookIds: Set<Long>,
    activeGroup: BookGroup?,
    drillDownGestureProgress: Float,
    selectionBackProgress: Float,
    scrollBehavior: TopAppBarScrollBehavior,
    targetSelectableBooks: List<Book>,
    onCloseSelection: () -> Unit,
    onSelectAllToggle: (targetBooks: List<Book>) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    onOpenCategoryAssignment: () -> Unit,
    onOpenDeleteConfirm: () -> Unit,
    onBackFromGroup: () -> Unit,
    onOpenSort: () -> Unit,
    onNavigateToImport: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    AperireTopAppBar(
        navigationIcon = {
            if (isInSelectionMode) {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                            scaleIn(
                                initialScale = 0.6f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ),
                    exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                            scaleOut(
                                targetScale = 0.6f,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                            )
                ) {
                    IconButton(
                        onClick = onCloseSelection,
                        modifier = Modifier.graphicsLayer {
                            if (selectionBackProgress > 0f) {
                                val s = 1f - selectionBackProgress * 0.25f
                                scaleX = s
                                scaleY = s
                                alpha = (1f - selectionBackProgress * 0.85f).coerceIn(0f, 1f)
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.bookshelf_action_close_selection)
                        )
                    }
                }
            } else if (activeGroup != null) {
                IconButton(
                    onClick = onBackFromGroup,
                    modifier = Modifier.graphicsLayer {
                        if (drillDownGestureProgress > 0f) {
                            val s = 1f - drillDownGestureProgress * 0.25f
                            scaleX = s
                            scaleY = s
                            alpha = (1f - drillDownGestureProgress * 0.85f).coerceIn(0f, 1f)
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
        },
        title = {
            AnimatedContent(
                targetState = when {
                    isInSelectionMode -> 1
                    activeGroup != null -> 2
                    else -> 0
                },
                transitionSpec = {
                    fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                        .togetherWith(
                            fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                        )
                },
                label = "bookshelf_title_anim"
            ) { mode ->
                when (mode) {
                    1 -> {
                        Text(
                            text = stringResource(R.string.bookshelf_selection_count, selectedBookIds.size),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.graphicsLayer {
                                if (selectionBackProgress > 0f) {
                                    alpha = (1f - selectionBackProgress * 0.75f).coerceIn(0f, 1f)
                                    translationX = -selectionBackProgress * 16.dp.toPx()
                                }
                            }
                        )
                    }
                    2 -> {
                        activeGroup?.let { grp ->
                            Column(
                                modifier = Modifier.graphicsLayer {
                                    if (drillDownGestureProgress > 0f) {
                                        alpha = (1f - drillDownGestureProgress * 0.75f).coerceIn(0f, 1f)
                                        translationX = -drillDownGestureProgress * 16.dp.toPx()
                                    }
                                }
                            ) {
                                Text(
                                    text = grp.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.bookshelf_group_book_count, grp.bookCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.bookshelf_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        actions = {
            AnimatedContent(
                targetState = isInSelectionMode,
                transitionSpec = {
                    (fadeIn(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) +
                            scaleIn(
                                initialScale = 0.72f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                )
                            ))
                        .togetherWith(
                            fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                                    scaleOut(
                                        targetScale = 0.72f,
                                        animationSpec = spring(stiffness = Spring.StiffnessMedium)
                                    )
                        )
                },
                label = "bookshelf_top_bar_actions"
            ) { inSelection ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (inSelection) {
                        Modifier.graphicsLayer {
                            if (selectionBackProgress > 0f) {
                                val s = 1f - selectionBackProgress * 0.15f
                                scaleX = s
                                scaleY = s
                                alpha = (1f - selectionBackProgress * 0.85f).coerceIn(0f, 1f)
                            }
                        }
                    } else {
                        Modifier
                    }
                ) {
                    if (inSelection) {
                        val allSelected = targetSelectableBooks.isNotEmpty() && targetSelectableBooks.all { it.id in selectedBookIds }
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = {
                                PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                                    Text(
                                        if (allSelected) stringResource(R.string.bookshelf_action_deselect_all)
                                        else stringResource(R.string.bookshelf_action_select_all)
                                    )
                                }
                            },
                            state = rememberTooltipState()
                        ) {
                            IconButton(onClick = { onSelectAllToggle(targetSelectableBooks) }) {
                                Icon(
                                    imageVector = if (allSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                    contentDescription = if (allSelected) stringResource(R.string.bookshelf_action_deselect_all)
                                    else stringResource(R.string.bookshelf_action_select_all)
                                )
                            }
                        }

                        if (selectedBookIds.size == 1) {
                            val singleBookId = selectedBookIds.first()
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                tooltip = {
                                    PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                                        Text(stringResource(R.string.bookshelf_action_detail))
                                    }
                                },
                                state = rememberTooltipState()
                            ) {
                                IconButton(onClick = { onOpenBookDetail(singleBookId) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = stringResource(R.string.bookshelf_action_detail)
                                    )
                                }
                            }
                        }

                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = {
                                PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                                    Text(stringResource(R.string.bookshelf_book_action_set_category))
                                }
                            },
                            state = rememberTooltipState()
                        ) {
                            IconButton(
                                onClick = onOpenCategoryAssignment,
                                enabled = selectedBookIds.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Category,
                                    contentDescription = stringResource(R.string.bookshelf_book_action_set_category),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = {
                                PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                                    Text(stringResource(R.string.bookshelf_book_action_delete))
                                }
                            },
                            state = rememberTooltipState()
                        ) {
                            IconButton(
                                onClick = onOpenDeleteConfirm,
                                enabled = selectedBookIds.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.bookshelf_book_action_delete),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    } else {
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = {
                                PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                                    Text(stringResource(R.string.bookshelf_action_sort))
                                }
                            },
                            state = rememberTooltipState()
                        ) {
                            IconButton(onClick = onOpenSort) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = stringResource(R.string.bookshelf_action_sort)
                                )
                            }
                        }

                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = {
                                PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                                    Text(stringResource(R.string.bookshelf_import_cd))
                                }
                            },
                            state = rememberTooltipState()
                        ) {
                            IconButton(onClick = onNavigateToImport) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(R.string.bookshelf_import_cd)
                                )
                            }
                        }
                        actions()
                    }
                }
            }
        },
        scrollBehavior = scrollBehavior
    )
}

// ============================================================================
// 4. 下钻与物理手势容器 (BookshelfDrillDownContainer)
// ============================================================================

/**
 * 书架双层原位钻取容器，采用 Material 3 Expressive Shared Axis Z（景深缩放与下潜）空间模型，
 * 支持进出场同轴景深聚焦，与 Android 系统级自适应预测式返回手势（微阻尼牵引、平滑大圆角与背景浮现）。
 */
@Composable
private fun BookshelfDrillDownContainer(
    isDetailActive: Boolean,
    onDismissRequest: () -> Unit,
    onGestureProgressChange: (Float) -> Unit,
    masterContent: @Composable () -> Unit,
    detailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val fractionAnimatable = remember { Animatable(if (isDetailActive) 1f else 0f) }
    var isGesturing by remember { mutableStateOf(false) }
    var gestureProgress by remember { mutableFloatStateOf(0f) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    LaunchedEffect(isDetailActive) {
        if (!isGesturing) {
            val target = if (isDetailActive) 1f else 0f
            if (fractionAnimatable.value != target) {
                val spec = if (target == 1f) {
                    spring<Float>(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                } else {
                    spring<Float>(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                }
                fractionAnimatable.animateTo(target, spec)
            }
        }
    }

    PredictiveBackHandler(enabled = enabled && isDetailActive) { progressFlow ->
        isGesturing = true
        try {
            progressFlow.collect { backEvent ->
                swipeEdge = backEvent.swipeEdge
                gestureProgress = backEvent.progress.coerceIn(0f, 1f)
                onGestureProgressChange(gestureProgress)
            }
            // 用户松手确认退出：从当前手势深度平滑收敛归零
            isGesturing = false
            onGestureProgressChange(0f)
            fractionAnimatable.snapTo((1f - gestureProgress).coerceIn(0f, 1f))
            fractionAnimatable.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
            onDismissRequest()
        } catch (_: CancellationException) {
            // 用户取消手势：弹性回弹至 Detail 视口
            isGesturing = false
            onGestureProgressChange(0f)
            fractionAnimatable.snapTo((1f - gestureProgress).coerceIn(0f, 1f))
            fractionAnimatable.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } finally {
            isGesturing = false
            gestureProgress = 0f
            onGestureProgressChange(0f)
        }
    }

    val currentFraction = if (isGesturing) {
        (1f - gestureProgress).coerceIn(0f, 1f)
    } else {
        fractionAnimatable.value.coerceIn(0f, 1f)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. 底层 (Master Layer): 当 Detail 激活时平稳下沉至 0.93f 并渐隐，返回时自深处前推浮现至 1.0f
        val masterScale = 0.93f + 0.07f * (1f - currentFraction)
        val masterAlpha = (1f - currentFraction).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = masterScale
                    scaleY = masterScale
                    alpha = masterAlpha
                }
        ) {
            masterContent()
        }

        // 2. 景深遮罩层 (Scrim): 随下钻淡入微弱暗色遮罩，增加 Z 轴纵深反差
        if (currentFraction > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f * currentFraction))
            )
        }

        // 3. 顶层 (Detail Layer): 同轴前景落位与阻尼收缩
        if (currentFraction > 0.001f) {
            val detailScale = 0.90f + 0.10f * currentFraction
            val cornerRadius = (20.dp * (1f - currentFraction)).coerceAtLeast(0.dp)
            val elevation = (10.dp * (1f - currentFraction)).coerceAtLeast(0.dp)
            val detailAlpha = currentFraction.coerceIn(0f, 1f)

            // 侧滑手势时，沿手势拖拽方向提供极微弱的弹性牵引（最大 24dp，严禁大幅甩卡片）
            val tensionOffset = if (isGesturing) {
                val dir = if (swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                with(LocalDensity.current) { 24.dp.toPx() } * gestureProgress * dir
            } else {
                0f
            }

            Surface(
                shape = RoundedCornerShape(cornerRadius),
                shadowElevation = elevation,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = tensionOffset
                        scaleX = detailScale
                        scaleY = detailScale
                        alpha = detailAlpha
                    }
            ) {
                detailContent()
            }
        }
    }
}

// ============================================================================
// 5. 统一图书陈列画布 (BookshelfItemCanvas)
// ============================================================================

/**
 * 纯粹的图书陈列画布，合并网格/列表渲染管线、双指捏合缩放（Pinch-to-zoom）与骨架屏，供 Master 与 Detail 双层复用。
 */
@Composable
private fun BookshelfItemCanvas(
    items: List<BookshelfDisplayItem>,
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    cardStyle: BookCardStyle,
    isInitialDataLoaded: Boolean,
    readingProgressMap: Map<Long, ReadingProgress>,
    selectedBookIds: Set<Long>,
    isInSelectionMode: Boolean,
    directReading: Boolean,
    contentPadding: PaddingValues,
    onBookClick: (Book, lastChapter: Int, isOpeningAsCover: Boolean) -> Unit,
    onBookLongClick: (Long) -> Unit,
    onGroupClick: ((BookGroup) -> Unit)? = null,
    onGroupLongClick: ((BookGroup) -> Unit)? = null,
    onColumnsChange: (Int) -> Unit,
    onPinchingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentColumnCount by rememberUpdatedState(gridColumns)
    val currentOnColumnsChange by rememberUpdatedState(onColumnsChange)
    val currentOnPinchingChange by rememberUpdatedState(onPinchingChange)

    val pinchToZoomModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            var zoomAccumulator = 1f
            var isPinching = false
            try {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    val canceled = event.changes.any { it.isConsumed }
                    if (canceled) break

                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount >= 2) {
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) {
                            if (!isPinching) {
                                isPinching = true
                                currentOnPinchingChange(true)
                            }
                            zoomAccumulator *= zoom
                            if (zoomAccumulator > 1.28f) {
                                val cols = currentColumnCount
                                if (cols > 2) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnColumnsChange(cols - 1)
                                    zoomAccumulator = 1f
                                }
                            } else if (zoomAccumulator < 0.78f) {
                                val cols = currentColumnCount
                                if (cols < 8) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnColumnsChange(cols + 1)
                                    zoomAccumulator = 1f
                                }
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                if (isPinching) {
                    currentOnPinchingChange(false)
                }
            }
        }
    }

    if (!isInitialDataLoaded) {
        if (viewMode == BookshelfViewMode.Grid) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = modifier
                    .fillMaxSize()
                    .then(pinchToZoomModifier)
            ) {
                items(gridColumns * 2) {
                    GridSkeletonCard(coverOnly = cardStyle.coverOnly)
                }
            }
        } else {
            LazyColumn(
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = modifier.fillMaxSize()
            ) {
                items(6) {
                    ListSkeletonCard()
                }
            }
        }
    } else if (viewMode == BookshelfViewMode.Grid) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(gridColumns),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = modifier
                .fillMaxSize()
                .then(pinchToZoomModifier)
        ) {
            items(
                items = items,
                key = { it.id },
                contentType = { if (it is BookshelfDisplayItem.SingleBook) "single_book" else "group" }
            ) { item ->
                when (item) {
                    is BookshelfDisplayItem.SingleBook -> {
                        val book = item.book
                        val lastChapter = readingProgressMap[book.id]?.resumeChapterIndex ?: 0
                        val isOpeningAsCover = book.isOpeningAsCover(lastChapter)
                        val progress = readingProgressMap[book.id]?.readProgressPercent ?: 0f
                        val isSelected = book.id in selectedBookIds
                        BookCard(
                            book = book,
                            onClick = { onBookClick(book, lastChapter, isOpeningAsCover) },
                            onLongClick = { onBookLongClick(book.id) },
                            viewMode = BookshelfViewMode.Grid,
                            style = cardStyle,
                            progressPercent = progress,
                            isOpeningAsCover = isOpeningAsCover,
                            isSelected = isSelected,
                            isInSelectionMode = isInSelectionMode,
                            modifier = Modifier.animateItem()
                        )
                    }
                    is BookshelfDisplayItem.Group -> {
                        BookGroupCard(
                            group = item.group,
                            onClick = {
                                if (isInSelectionMode) {
                                    onGroupLongClick?.invoke(item.group)
                                } else {
                                    onGroupClick?.invoke(item.group)
                                }
                            },
                            onLongClick = { onGroupLongClick?.invoke(item.group) },
                            selectedBookIds = selectedBookIds,
                            isInSelectionMode = isInSelectionMode,
                            viewMode = BookshelfViewMode.Grid,
                            style = cardStyle,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    } else {
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier.fillMaxSize()
        ) {
            items(
                items = items,
                key = { it.id },
                contentType = { if (it is BookshelfDisplayItem.SingleBook) "single_book" else "group" }
            ) { item ->
                when (item) {
                    is BookshelfDisplayItem.SingleBook -> {
                        val book = item.book
                        val lastChapter = readingProgressMap[book.id]?.resumeChapterIndex ?: 0
                        val isOpeningAsCover = book.isOpeningAsCover(lastChapter)
                        val progress = readingProgressMap[book.id]?.readProgressPercent ?: 0f
                        val isSelected = book.id in selectedBookIds
                        BookCard(
                            book = book,
                            onClick = { onBookClick(book, lastChapter, isOpeningAsCover) },
                            onLongClick = { onBookLongClick(book.id) },
                            viewMode = BookshelfViewMode.List,
                            style = cardStyle,
                            progressPercent = progress,
                            isOpeningAsCover = isOpeningAsCover,
                            isSelected = isSelected,
                            isInSelectionMode = isInSelectionMode
                        )
                    }
                    is BookshelfDisplayItem.Group -> {
                        BookGroupCard(
                            group = item.group,
                            onClick = {
                                if (isInSelectionMode) {
                                    onGroupLongClick?.invoke(item.group)
                                } else {
                                    onGroupClick?.invoke(item.group)
                                }
                            },
                            onLongClick = { onGroupLongClick?.invoke(item.group) },
                            onBookClick = { clickedBook ->
                                val lastChapter = readingProgressMap[clickedBook.id]?.resumeChapterIndex ?: 0
                                val isOpeningAsCover = clickedBook.isOpeningAsCover(lastChapter)
                                onBookClick(clickedBook, lastChapter, isOpeningAsCover)
                            },
                            onBookLongClick = { clickedBook -> onBookLongClick(clickedBook.id) },
                            selectedBookIds = selectedBookIds,
                            isInSelectionMode = isInSelectionMode,
                            viewMode = BookshelfViewMode.List,
                            style = cardStyle
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 6. 对话框与辅助组件 (BookshelfDialogs)
// ============================================================================

/**
 * 书籍分类分配对话框，封装多选与分类状态维护。
 */
@Composable
private fun CategoryAssignmentDialog(
    selectedBookIds: Set<Long>,
    roomCategories: List<Category>,
    getCategoriesForBook: (Long) -> Flow<List<Category>>,
    onDismissRequest: () -> Unit,
    onAddNewCategory: () -> Unit,
    onConfirm: (Set<Long>, List<Long>) -> Unit
) {
    val singleBookId = if (selectedBookIds.size == 1) selectedBookIds.first() else null
    val singleBookCategories by if (singleBookId != null) {
        getCategoriesForBook(singleBookId).collectAsState(initial = emptyList())
    } else {
        remember { mutableStateOf<List<Category>>(emptyList()) }
    }

    var selectedCategoryIds by remember(singleBookCategories) {
        mutableStateOf(singleBookCategories.map { it.id }.toSet())
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = { Icon(Icons.Default.Category, contentDescription = null) },
        title = { Text(stringResource(R.string.bookshelf_set_category_title)) },
        text = {
            if (roomCategories.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.bookshelf_no_custom_categories),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilledTonalButton(onClick = onAddNewCategory) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.bookshelf_category_add))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    roomCategories.forEach { cat ->
                        val isChecked = cat.id in selectedCategoryIds
                        Surface(
                            onClick = {
                                selectedCategoryIds = if (isChecked) {
                                    selectedCategoryIds - cat.id
                                } else {
                                    selectedCategoryIds + cat.id
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isChecked) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        selectedCategoryIds = if (checked) {
                                            selectedCategoryIds + cat.id
                                        } else {
                                            selectedCategoryIds - cat.id
                                        }
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedBookIds, selectedCategoryIds.toList()) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun GridSkeletonCard(coverOnly: Boolean) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = CardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
        ) {}
        if (!coverOnly) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(14.dp)
            ) {}
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.3f),
                modifier = Modifier
                    .fillMaxWidth(0.5f)
                    .height(11.dp)
            ) {}
        }
    }
}

@Composable
private fun ListSkeletonCard(cardHeight: Dp = 140.dp) {
    ElevatedCard(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 6.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(BUNKOBON_ASPECT_RATIO)
            ) {}

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(18.dp)
                    ) {}
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(13.dp)
                    ) {}
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth(0.3f)
                            .height(11.dp)
                    ) {}
                }

                Surface(
                    shape = RoundedCornerShape(2.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.3f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                ) {}
            }
        }
    }
}
