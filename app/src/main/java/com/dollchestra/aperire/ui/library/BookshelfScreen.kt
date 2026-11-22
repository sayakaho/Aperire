package com.dollchestra.aperire.ui.library

import android.os.SystemClock
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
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
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireHeaderFeatherOverlay
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.components.book.BookCard
import com.dollchestra.aperire.ui.components.book.BookCardDefaults
import com.dollchestra.aperire.ui.components.book.BookCardStyle
import com.dollchestra.aperire.ui.components.book.BookGroupCard
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import kotlin.math.roundToInt
import com.dollchestra.aperire.ui.designsystem.kit.AperireInputDialog
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.ACTIVITY_OFFSET_DP
import com.dollchestra.aperire.ui.navigation.ACTIVITY_TRANSITION_MILLIS
import com.dollchestra.aperire.ui.navigation.computeAospVerticalShift
import com.dollchestra.aperire.ui.navigation.createAospGestureInterpolator
import com.dollchestra.aperire.ui.navigation.rememberAospEmphasizedEasing
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private val BOOKSHELF_CONTENT_TOP_SPACING = 6.dp
private val BOOKSHELF_GRID_ITEM_SPACING = 12.dp
private val BOOKSHELF_LIST_ITEM_SPACING = 10.dp
private val BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT = AperireScaffoldDefaults.FeatherThreshold
private const val BOOKSHELF_TOP_ANCHOR_KEY = "_bookshelf_top_anchor"

sealed interface BookshelfAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : BookshelfAction
    data class PrewarmBook(val bookId: Long, val isCover: Boolean) : BookshelfAction
    data class OpenBookDetail(val bookId: Long) : BookshelfAction
    data object Refresh : BookshelfAction
    data class SelectCategory(val category: BookshelfCategory) : BookshelfAction
    data class AddCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null,
        val applyToExistingBooks: Boolean = false,
        val selectAfterCreate: Boolean = true
    ) : BookshelfAction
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
    data object ViewOptionsBottomSheet : BookshelfModal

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
        BookshelfModal.ViewOptionsBottomSheet -> {
            if (prunedSelection.isNotEmpty()) BookshelfModal.None else BookshelfModal.ViewOptionsBottomSheet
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
        BookshelfModal.ViewOptionsBottomSheet -> BookshelfModal.None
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

internal fun BookshelfInteractionState.openViewOptionsBottomSheet(): BookshelfInteractionState {
    if (isInSelectionMode) return this
    return copy(activeModal = BookshelfModal.ViewOptionsBottomSheet)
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
    onPrewarmBook: (Long, Boolean) -> Unit = { _, _ -> },
    onOpenBookDetail: (Long) -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    onNavigateToBookManagement: () -> Unit = {},
    onNavigateToCategoryManagement: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    isTopActiveProvider: () -> Boolean = { true }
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

    val onBookshelfAction: (BookshelfAction) -> Unit = remember(
        viewModel,
        onOpenBook,
        onPrewarmBook,
        onOpenBookDetail,
        onNavigateToBookManagement,
        snackbarHostState,
        coroutineScope,
        context
    ) {
        { action: BookshelfAction ->
            when (action) {
                is BookshelfAction.OpenBook -> onOpenBook(action.bookId, action.chapterIndex, action.isCover)
                is BookshelfAction.PrewarmBook -> onPrewarmBook(action.bookId, action.isCover)
                is BookshelfAction.OpenBookDetail -> onOpenBookDetail(action.bookId)
                BookshelfAction.Refresh -> viewModel.refreshBookshelf()
                is BookshelfAction.SelectCategory -> viewModel.selectCategory(action.category)
                is BookshelfAction.AddCategory -> viewModel.addCategory(
                    categoryName = action.name,
                    autoRule = action.autoRule,
                    applyToExistingBooks = action.applyToExistingBooks,
                    selectAfterCreate = action.selectAfterCreate
                )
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
        }
    }
    val getCategoriesForBook = remember(viewModel) {
        { bookId: Long -> viewModel.getCategoriesForBook(bookId) }
    }

    BookshelfContent(
        uiState = uiState,
        onAction = onBookshelfAction,
        actions = actions,
        isTopActiveProvider = isTopActiveProvider,
        snackbarHostState = snackbarHostState,
        getCategoriesForBook = getCategoriesForBook,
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
    isTopActiveProvider: () -> Boolean = { true },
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

    val masterPullRefreshState = rememberPullToRefreshState()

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
    val focusManager = LocalFocusManager.current
    val dismissKeyboardOnScroll = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }
    val currentInteractionState by rememberUpdatedState(reconciledState)
    val currentValidBookIds by rememberUpdatedState(validBookIds)

    val currentIsTopActiveProvider by rememberUpdatedState(isTopActiveProvider)
    val isSelectionBackEnabled by remember(isInSelectionMode, activeModal) {
        derivedStateOf {
            currentIsTopActiveProvider() && isInSelectionMode && activeModal == BookshelfModal.None
        }
    }

    // 多选态手势优先拦截
    var selectionBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(
        enabled = isSelectionBackEnabled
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

    val onBookLongClick: (Long) -> Unit = remember(focusManager) {
        { bookId ->
            focusManager.clearFocus()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            toggleBookSelection(bookId)
        }
    }

    val onGroupLongClick: (BookGroup) -> Unit = remember(focusManager) {
        { group ->
            focusManager.clearFocus()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            toggleGroupSelection(group)
        }
    }

    var drillDownGestureProgress by remember { mutableFloatStateOf(0f) }

    val trimmedSearchQuery = uiState.searchQuery.trim()
    val isSearchFiltering = trimmedSearchQuery.isNotEmpty()
    val isContentEmpty = isInitialDataLoaded && books.isEmpty()
    val showCategoryDock = !isInitialDataLoaded ||
        uiState.totalBookCount > 0 ||
        isSearchFiltering ||
        selectedCategory != BookshelfCategory.All
    val currentViewMode by rememberUpdatedState(settings.viewMode)
    val currentInitialDataLoaded by rememberUpdatedState(isInitialDataLoaded)

    AperireScaffold(
        title = {
            BookshelfTopBarTitle(
                isInSelectionMode = isInSelectionMode,
                selectedCount = selectedBookIds.size,
                activeGroup = currentActiveGroup,
                cachedGroup = cachedDetailGroup,
                drillDownGestureProgress = drillDownGestureProgress,
                selectionBackProgress = selectionBackProgress,
            )
        },
        tier = if (currentActiveGroup != null && !isInSelectionMode) {
            AperireTopBarTier.Secondary
        } else {
            AperireTopBarTier.Primary
        },
        navigationIcon = {
            BookshelfTopBarNavigationIcon(
                isInSelectionMode = isInSelectionMode,
                activeGroup = currentActiveGroup,
                drillDownGestureProgress = drillDownGestureProgress,
                selectionBackProgress = selectionBackProgress,
                onCloseSelection = { interactionState = currentInteractionState.clearSelection() },
                onBackFromGroup = { onAction(BookshelfAction.SetActiveGroup(null)) },
            )
        },
        actions = {
            BookshelfTopBarActions(
                isInSelectionMode = isInSelectionMode,
                selectedBookIds = selectedBookIds,
                selectionBackProgress = selectionBackProgress,
                targetSelectableBooks = targetSelectableBooks,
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
                onOpenViewOptions = {
                    focusManager.clearFocus()
                    interactionState = currentInteractionState.openViewOptionsBottomSheet()
                },
                onNavigateToImport = onNavigateToImport,
                actions = actions,
            )
        },
        // 外层仅固定纯顶栏，羽化由 Master/Detail 各自绑定自身真实滚动偏移绘制，避免跨层高度耦合。
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        featherEnabled = false,
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentTopSpacing = 0.dp,
        modifier = modifier,
    ) { innerPadding ->
        val density = LocalDensity.current
        val windowInfo = LocalWindowInfo.current
        val topBarBottomDp = innerPadding.calculateTopPadding()
        val topBarHeightPx = with(density) { topBarBottomDp.roundToPx() }
        val contentBottomPadding = innerPadding.calculateBottomPadding()
        val horizontalPadding = AperireScaffoldDefaults.ContentHorizontalPadding

        Box(modifier = Modifier.fillMaxSize()) {
            val availableWidth = with(density) { windowInfo.containerSize.width.toDp() }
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

            BookshelfDrillDownContainer(
                isDetailActive = currentActiveGroup != null,
                enabled = !isInSelectionMode && activeModal == BookshelfModal.None,
                isTopActiveProvider = currentIsTopActiveProvider,
                onDismissRequest = { onAction(BookshelfAction.SetActiveGroup(null)) },
                onGestureProgressChange = { drillDownGestureProgress = it },
                modifier = Modifier.fillMaxSize(),
                masterContent = {
                        val masterGridState = rememberLazyGridState()
                        val masterListState = rememberLazyListState()
                        var lastScrolledQuery by remember { mutableStateOf(trimmedSearchQuery) }
                        LaunchedEffect(trimmedSearchQuery) {
                            if (lastScrolledQuery != trimmedSearchQuery) {
                                lastScrolledQuery = trimmedSearchQuery
                                if (masterGridState.firstVisibleItemIndex > 0 || masterGridState.firstVisibleItemScrollOffset > 0) {
                                    masterGridState.animateScrollToItem(0)
                                }
                                if (masterListState.firstVisibleItemIndex > 0 || masterListState.firstVisibleItemScrollOffset > 0) {
                                    masterListState.animateScrollToItem(0)
                                }
                            }
                        }
                        val masterFeatherScrollOffsetProvider = remember(masterGridState, masterListState) {
                            {
                                if (!currentInitialDataLoaded) 0f
                                else if (currentViewMode == BookshelfViewMode.Grid) masterGridState.headerFeatherScrollOffsetPx()
                                else masterListState.headerFeatherScrollOffsetPx()
                            }
                        }
                        val defaultCategoryDockHeightPx = with(density) { CategoryDockMetrics.SlotHeight.roundToPx() }
                        var categoryDockHeightPx by remember { mutableIntStateOf(defaultCategoryDockHeightPx) }
                        val categoryDockHeightDp = with(density) { categoryDockHeightPx.toDp() }
                        val masterTopPadding = if (!showCategoryDock) {
                            topBarBottomDp + BOOKSHELF_CONTENT_TOP_SPACING
                        } else {
                            topBarBottomDp + categoryDockHeightDp + BOOKSHELF_CONTENT_TOP_SPACING
                        }
                        val masterContentPadding = remember(horizontalPadding, masterTopPadding, contentBottomPadding) {
                            PaddingValues(
                                start = horizontalPadding,
                                end = horizontalPadding,
                                top = masterTopPadding,
                                bottom = contentBottomPadding
                            )
                        }
                        val masterIndicatorTopPadding = if (!showCategoryDock) {
                            topBarBottomDp
                        } else {
                            topBarBottomDp + categoryDockHeightDp
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            PullToRefreshBox(
                                isRefreshing = isRefreshing,
                                onRefresh = { onAction(BookshelfAction.Refresh) },
                                state = masterPullRefreshState,
                                enabled = currentActiveGroup == null &&
                                    !isInSelectionMode &&
                                    activeModal == BookshelfModal.None &&
                                    !isPinchingGrid &&
                                    !isSearchFiltering,
                                indicator = {
                                    PullToRefreshDefaults.LoadingIndicator(
                                        state = masterPullRefreshState,
                                        isRefreshing = isRefreshing,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .padding(top = masterIndicatorTopPadding)
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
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
                                    contentPadding = masterContentPadding,
                                    gridState = masterGridState,
                                    listState = masterListState,
                                    onBookClick = { book, lastChapter, isOpeningAsCover ->
                                        if (isInSelectionMode) {
                                            toggleBookSelection(book.id)
                                        } else if (settings.directReading) {
                                            onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                        } else {
                                            onAction(BookshelfAction.OpenBookDetail(book.id))
                                        }
                                    },
                                    onBookPrewarm = { book, isOpeningAsCover ->
                                        if (!isInSelectionMode && settings.directReading) {
                                            onAction(BookshelfAction.PrewarmBook(book.id, isOpeningAsCover))
                                        }
                                    },
                                    onBookLongClick = onBookLongClick,
                                    onGroupClick = { group ->
                                        focusManager.clearFocus()
                                        onAction(BookshelfAction.SetActiveGroup(group))
                                    },
                                    onGroupLongClick = onGroupLongClick,
                                    onColumnsChange = { cols -> onAction(BookshelfAction.SetGridColumns(cols)) },
                                    onPinchingChange = { isPinchingGrid = it },
                                    modifier = Modifier.nestedScroll(dismissKeyboardOnScroll)
                                )

                                AnimatedVisibility(
                                    visible = isContentEmpty,
                                    enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
                                        scaleIn(initialScale = 0.94f, animationSpec = MotionTokens.SmoothPlacementFloat),
                                    exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
                                        scaleOut(targetScale = 0.96f, animationSpec = MotionTokens.SnappyNoBounceFloat),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .imePadding()
                                            .verticalScroll(rememberScrollState())
                                            .padding(masterContentPadding),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSearchFiltering) {
                                            val allMatchedCount = categoryBookCounts[BookshelfCategory.All.key] ?: 0
                                            val showSwitchToAllAction = selectedCategory != BookshelfCategory.All && allMatchedCount > 0
                                            ExpressiveEmptyState(
                                                icon = Icons.Default.Search,
                                                title = stringResource(R.string.search_not_found, trimmedSearchQuery),
                                                decoration = EmptyStateDecoration.Radar,
                                                action = if (showSwitchToAllAction) {
                                                    {
                                                        FilledTonalButton(
                                                            onClick = {
                                                                onAction(BookshelfAction.SelectCategory(BookshelfCategory.All))
                                                            }
                                                        ) {
                                                            Text(stringResource(R.string.search_view_all_results, allMatchedCount))
                                                        }
                                                    }
                                                } else {
                                                    null
                                                }
                                            )
                                        } else {
                                            ExpressiveEmptyState(
                                                icon = Icons.Default.Explore,
                                                title = stringResource(R.string.bookshelf_empty_title),
                                                description = stringResource(R.string.bookshelf_empty_desc)
                                            )
                                        }
                                    }
                                }
                            }

                            if (showCategoryDock) {
                                AperireHeaderFeatherOverlay(
                                    scrollOffsetPxProvider = masterFeatherScrollOffsetProvider,
                                    headerHeightPxProvider = { topBarHeightPx + categoryDockHeightPx },
                                    topBarHeightPxProvider = { topBarHeightPx },
                                )

                                BookshelfCategoryFloatingDock(
                                    categories = allCategories,
                                    selectedCategory = selectedCategory,
                                    onCategorySelect = { onAction(BookshelfAction.SelectCategory(it)) },
                                    onAddCategoryClick = {
                                        focusManager.clearFocus()
                                        interactionState = currentInteractionState.openAddCategoryDialog()
                                    },
                                    onManageCategoriesClick = {
                                        focusManager.clearFocus()
                                        onNavigateToCategoryManagement()
                                    },
                                    counts = if (settings.showCategoryCount) categoryBookCounts else emptyMap(),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .fillMaxWidth()
                                        .padding(top = topBarBottomDp)
                                        .onSizeChanged { categoryDockHeightPx = it.height }
                                        .padding(
                                            horizontal = horizontalPadding,
                                            vertical = CategoryDockMetrics.VerticalPadding
                                        )
                                )
                            }
                        }
                    },
                    detailContent = {
                        val groupToRender = currentActiveGroup ?: cachedDetailGroup
                        if (groupToRender != null) {
                            key(groupToRender.type, groupToRender.name) {
                                val detailPullRefreshState = rememberPullToRefreshState()
                                val detailGridState = rememberLazyGridState()
                                val detailListState = rememberLazyListState()
                                val detailFeatherScrollOffsetProvider = remember(detailGridState, detailListState) {
                                    {
                                        if (!currentInitialDataLoaded) 0f
                                        else if (currentViewMode == BookshelfViewMode.Grid) detailGridState.headerFeatherScrollOffsetPx()
                                        else detailListState.headerFeatherScrollOffsetPx()
                                    }
                                }
                                val detailContentPadding = remember(horizontalPadding, topBarBottomDp, contentBottomPadding) {
                                    PaddingValues(
                                        start = horizontalPadding,
                                        end = horizontalPadding,
                                        top = topBarBottomDp + BOOKSHELF_CONTENT_TOP_SPACING,
                                        bottom = contentBottomPadding
                                    )
                                }

                                Box(modifier = Modifier.fillMaxSize()) {
                                    PullToRefreshBox(
                                        isRefreshing = isRefreshing,
                                        onRefresh = { onAction(BookshelfAction.Refresh) },
                                        state = detailPullRefreshState,
                                        enabled = currentActiveGroup != null &&
                                            !isInSelectionMode &&
                                            activeModal == BookshelfModal.None &&
                                            !isPinchingGrid &&
                                            !isSearchFiltering,
                                        indicator = {
                                            PullToRefreshDefaults.LoadingIndicator(
                                                state = detailPullRefreshState,
                                                isRefreshing = isRefreshing,
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .padding(top = topBarBottomDp)
                                            )
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    ) {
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
                                            contentPadding = detailContentPadding,
                                            gridState = detailGridState,
                                            listState = detailListState,
                                            onBookClick = { book, lastChapter, isOpeningAsCover ->
                                                if (isInSelectionMode) {
                                                    toggleBookSelection(book.id)
                                                } else if (settings.directReading) {
                                                    onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                                } else {
                                                    onAction(BookshelfAction.OpenBookDetail(book.id))
                                                }
                                            },
                                            onBookPrewarm = { book, isOpeningAsCover ->
                                                if (!isInSelectionMode && settings.directReading) {
                                                    onAction(BookshelfAction.PrewarmBook(book.id, isOpeningAsCover))
                                                }
                                            },
                                            onBookLongClick = onBookLongClick,
                                            onGroupClick = null,
                                            onGroupLongClick = null,
                                            onColumnsChange = { cols -> onAction(BookshelfAction.SetGridColumns(cols)) },
                                            onPinchingChange = { isPinchingGrid = it },
                                            modifier = Modifier.nestedScroll(dismissKeyboardOnScroll)
                                        )
                                    }

                                    AperireHeaderFeatherOverlay(
                                        scrollOffsetPxProvider = detailFeatherScrollOffsetProvider,
                                        headerHeightPxProvider = { topBarHeightPx },
                                    )
                                }
                            }
                        }
                    }
            )
        }
    }

    when (val modal = activeModal) {
        BookshelfModal.None -> Unit
        is BookshelfModal.AddCategoryDialog -> {
            val existingNames = remember(roomCategories) { roomCategories.map { it.name }.toSet() }
            CategoryEditorSheet(
                books = books,
                existingCategoryNames = existingNames,
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                },
                onConfirm = { result ->
                    onAction(
                        BookshelfAction.AddCategory(
                            name = result.name,
                            autoRule = result.autoRule,
                            applyToExistingBooks = result.applyToExistingBooks,
                            selectAfterCreate = modal.returnToSelectionIds == null
                        )
                    )
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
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
        BookshelfModal.ViewOptionsBottomSheet -> {
            ViewOptionsBottomSheet(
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
// 3. 顶栏槽位组件 (BookshelfTopBar Slots)
// ============================================================================

@Composable
private fun BookshelfTopBarNavigationIcon(
    isInSelectionMode: Boolean,
    activeGroup: BookGroup?,
    drillDownGestureProgress: Float,
    selectionBackProgress: Float,
    onCloseSelection: () -> Unit,
    onBackFromGroup: () -> Unit,
) {
    AnimatedVisibility(
        visible = isInSelectionMode || activeGroup != null,
        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
            expandHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
            shrinkHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMedium)),
    ) {
        AnimatedContent(
            targetState = isInSelectionMode,
            transitionSpec = {
                (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                    scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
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
            label = "bookshelf_nav_icon_mode",
        ) { inSelection ->
            if (inSelection) {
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
            } else {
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
        }
    }
}

@Composable
private fun BookshelfTopBarTitle(
    isInSelectionMode: Boolean,
    selectedCount: Int,
    activeGroup: BookGroup?,
    cachedGroup: BookGroup?,
    drillDownGestureProgress: Float,
    selectionBackProgress: Float,
) {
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
                    text = stringResource(R.string.bookshelf_selection_count, selectedCount),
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
                val displayGroup = activeGroup ?: cachedGroup
                displayGroup?.let { grp ->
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfTopBarActions(
    isInSelectionMode: Boolean,
    selectedBookIds: Set<Long>,
    selectionBackProgress: Float,
    targetSelectableBooks: List<Book>,
    onSelectAllToggle: (targetBooks: List<Book>) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    onOpenCategoryAssignment: () -> Unit,
    onOpenDeleteConfirm: () -> Unit,
    onOpenViewOptions: () -> Unit,
    onNavigateToImport: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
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
                    IconButton(onClick = onOpenViewOptions) {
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
}

// ============================================================================
// 4. 下钻与物理手势容器 (BookshelfDrillDownContainer)
// ============================================================================

private const val DRILL_DOWN_BACKWARD_CLOSE_MS = 280
private const val DRILL_DOWN_TARGET_SCALE = 0.90f
private const val DRILL_DOWN_CLOSE_END_SCALE = 0.92f
private const val DRILL_DOWN_MASTER_SINK_SCALE = 0.93f
private val DRILL_DOWN_EDGE_MARGIN = 8.dp
private val DRILL_DOWN_MAX_Y_SHIFT = 16.dp
private val DRILL_DOWN_MAX_CORNER = 24.dp
private val DRILL_DOWN_MAX_ELEVATION = 10.dp
private const val DRILL_DOWN_SCRIM_LIGHT = 0.22f
private const val DRILL_DOWN_SCRIM_DARK = 0.65f

@Stable
private class BookshelfDrillDownController(
    initialActive: Boolean,
    private val scope: CoroutineScope,
    private val emphasizedEasing: Easing,
    private val onChromeProgressChange: (Float) -> Unit,
) {
    enum class Phase {
        Idle,
        Opening,
        Closing,
        PredictiveGesture,
        PredictiveCommit,
        PredictiveCancel,
    }

    var phase by mutableStateOf(Phase.Idle)
        private set
    var isDetailVisible by mutableStateOf(initialActive)
        private set

    var masterScale by mutableFloatStateOf(if (initialActive) DRILL_DOWN_MASTER_SINK_SCALE else 1f)
        private set
    var masterAlpha by mutableFloatStateOf(if (initialActive) 0f else 1f)
        private set

    var detailScale by mutableFloatStateOf(1f)
        private set
    var detailTranslationX by mutableFloatStateOf(0f)
        private set
    var detailTranslationY by mutableFloatStateOf(0f)
        private set
    var detailAlpha by mutableFloatStateOf(if (initialActive) 1f else 0f)
        private set
    var detailCornerRadiusPx by mutableFloatStateOf(0f)
        private set
    var detailShadowElevationPx by mutableFloatStateOf(0f)
        private set
    var scrimAlpha by mutableFloatStateOf(0f)
        private set

    private val gestureInterpolator = createAospGestureInterpolator()
    private val animatorInterpolator = AccelerateDecelerateInterpolator()
    private val linearInterpolator = LinearInterpolator()

    private var animationJob: Job? = null
    private var containerSize = IntSize.Zero
    private var density = 1f
    private var maxCornerPx = 0f
    private var maxElevationPx = 0f
    private var marginPx = 0f
    private var maxYShiftPx = 0f
    private var maxScrimAlpha = DRILL_DOWN_SCRIM_LIGHT

    private var startY = 0f
    private var touchY = 0f
    private var swipeEdge = BackEventCompat.EDGE_LEFT
    private var rawProgress = 0f
    private var gestureProgress = 0f
    private var velocity = 0f
    private var lastEventTime = 0L
    private var chromeExitProgress = 0f

    fun updateMetrics(
        size: IntSize,
        density: Float,
        windowCornerRadiusPx: Float,
        darkTheme: Boolean,
    ) {
        if (size.width > 0 && size.height > 0) {
            containerSize = size
        }
        this.density = density
        marginPx = DRILL_DOWN_EDGE_MARGIN.value * density
        maxYShiftPx = DRILL_DOWN_MAX_Y_SHIFT.value * density
        maxElevationPx = DRILL_DOWN_MAX_ELEVATION.value * density
        maxCornerPx = minOf(windowCornerRadiusPx, DRILL_DOWN_MAX_CORNER.value * density)
        maxScrimAlpha = if (darkTheme) DRILL_DOWN_SCRIM_DARK else DRILL_DOWN_SCRIM_LIGHT
    }

    fun syncActiveState(active: Boolean) {
        if (active) {
            when (phase) {
                Phase.Opening, Phase.PredictiveGesture, Phase.PredictiveCancel -> Unit
                Phase.Idle -> if (!isDetailVisible) startOpening()
                Phase.Closing, Phase.PredictiveCommit -> startOpening()
            }
        } else {
            when (phase) {
                Phase.Closing, Phase.PredictiveCommit -> Unit
                Phase.Idle -> if (isDetailVisible) startBackwardClose()
                Phase.Opening, Phase.PredictiveGesture, Phase.PredictiveCancel -> startBackwardClose()
            }
        }
    }

    fun startPredictiveGesture(touchY: Float, swipeEdge: Int) {
        if (containerSize.width <= 0 || containerSize.height <= 0) return
        animationJob?.cancel()
        animationJob = null
        this.startY = touchY
        this.touchY = touchY
        this.swipeEdge = swipeEdge
        rawProgress = 0f
        gestureProgress = 0f
        velocity = 0f
        lastEventTime = SystemClock.uptimeMillis()
        isDetailVisible = true
        phase = Phase.PredictiveGesture
        updatePredictiveGestureFrame(0f)
    }

    fun updatePredictiveGesture(progress: Float, touchY: Float) {
        if (phase != Phase.PredictiveGesture) return
        val now = SystemClock.uptimeMillis()
        val dt = now - lastEventTime
        val clamped = progress.coerceIn(0f, 1f)
        if (dt > 0L) {
            velocity = (clamped - rawProgress) * 1000f / dt
        }
        lastEventTime = now
        this.touchY = touchY
        updatePredictiveGestureFrame(clamped)
    }

    fun commitPredictiveBack(onDismissRequest: () -> Unit) {
        if (phase != Phase.PredictiveGesture) {
            onDismissRequest()
            return
        }
        animationJob?.cancel()
        val startScale = detailScale
        val startX = detailTranslationX
        val startY = detailTranslationY
        val startCorner = detailCornerRadiusPx
        val startElevation = detailShadowElevationPx
        val startMasterScale = masterScale
        val startScrimAlpha = scrimAlpha
        val startVelocity = if (gestureProgress < 0.1f) -1.2f else (-velocity).coerceIn(-10f, 0f)
        val dir = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
        val targetX = startX + (ACTIVITY_OFFSET_DP * 0.45f * density) * dir

        // 必须先切入 PredictiveCommit 并独立于 PredictiveBackHandler 作用域启动动画，再立即派发退栈状态。
        phase = Phase.PredictiveCommit
        animationJob = scope.launch {
            coroutineScope {
                val fling = Animatable(1f)
                val flingJob = launch {
                    fling.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                            visibilityThreshold = 0.0075f,
                        ),
                        initialVelocity = startVelocity,
                    )
                }
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = ACTIVITY_TRANSITION_MILLIS,
                        easing = { animatorInterpolator.getInterpolation(it) },
                    ),
                ) { fraction, _ ->
                    val spatialProgress = emphasizedEasing.transform(fraction)
                    val flingScale = min(fling.value, 1f)
                    detailScale = lerp(startScale, DRILL_DOWN_TARGET_SCALE, spatialProgress) * flingScale
                    detailTranslationX = lerp(startX, targetX, spatialProgress)
                    detailTranslationY = startY
                    detailAlpha = max(1f - fraction * 5f, 0f)
                    detailCornerRadiusPx = startCorner
                    detailShadowElevationPx = startElevation * max(1f - fraction * 3f, 0f)
                    masterScale = lerp(startMasterScale, 1f, spatialProgress)
                    masterAlpha = 1f
                    scrimAlpha = startScrimAlpha * (1f - fraction)
                }
                flingJob.cancel()
            }
            settleMasterIdle()
        }
        onDismissRequest()
    }

    fun cancelPredictiveBack() {
        if (phase != Phase.PredictiveGesture) return
        animationJob?.cancel()
        phase = Phase.PredictiveCancel
        animationJob = scope.launch {
            if (rawProgress > 0f) {
                animate(
                    initialValue = rawProgress,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                        visibilityThreshold = 0.0075f,
                    ),
                ) { value, _ ->
                    updatePredictiveGestureFrame(value.coerceIn(0f, 1f))
                }
            }
            settleDetailIdle()
        }
    }

    private fun startOpening() {
        animationJob?.cancel()
        val startP = if (phase == Phase.Idle) {
            0f
        } else {
            ((detailScale - DRILL_DOWN_TARGET_SCALE) / (1f - DRILL_DOWN_TARGET_SCALE)).coerceIn(0f, 0.5f)
        }
        phase = Phase.Opening
        isDetailVisible = true
        detailTranslationX = 0f
        detailTranslationY = 0f
        updateChromeProgress(0f)

        animationJob = scope.launch {
            animate(
                initialValue = startP,
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { value, _ ->
                val clamped = value.coerceIn(0f, 1f)
                detailScale = DRILL_DOWN_TARGET_SCALE + (1f - DRILL_DOWN_TARGET_SCALE) * value
                detailAlpha = (clamped / 0.55f).coerceIn(0f, 1f)
                detailCornerRadiusPx = (maxCornerPx * 0.8f * (1f - clamped)).coerceAtLeast(0f)
                detailShadowElevationPx = (maxElevationPx * (1f - clamped)).coerceAtLeast(0f)
                masterScale = lerp(1f, DRILL_DOWN_MASTER_SINK_SCALE, clamped)
                masterAlpha = (1f - clamped * 1.4f).coerceIn(0f, 1f)
                scrimAlpha = maxScrimAlpha * clamped
            }
            settleDetailIdle()
        }
    }

    private fun startBackwardClose() {
        animationJob?.cancel()
        val startScale = detailScale
        val startAlpha = detailAlpha
        val startMasterScale = masterScale
        val startMasterAlpha = masterAlpha
        phase = Phase.Closing
        isDetailVisible = true
        detailTranslationX = 0f
        detailTranslationY = 0f
        updateChromeProgress(0f)

        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = DRILL_DOWN_BACKWARD_CLOSE_MS,
                    easing = { linearInterpolator.getInterpolation(it) },
                ),
            ) { fraction, _ ->
                val spatial = emphasizedEasing.transform(fraction)
                detailScale = lerp(startScale, DRILL_DOWN_CLOSE_END_SCALE, spatial)
                detailAlpha = max(startAlpha * (1f - fraction * 3.5f), 0f)
                detailCornerRadiusPx = maxCornerPx * 0.75f * spatial
                detailShadowElevationPx = maxElevationPx * (1f - fraction)
                masterScale = lerp(startMasterScale, 1f, spatial)
                masterAlpha = lerp(startMasterAlpha, 1f, (fraction * 2f).coerceIn(0f, 1f))
                scrimAlpha = maxScrimAlpha * (1f - fraction)
            }
            settleMasterIdle()
        }
    }

    private fun updatePredictiveGestureFrame(progress: Float) {
        rawProgress = progress
        gestureProgress = gestureInterpolator.getInterpolation(progress)

        val scale = lerp(1f, DRILL_DOWN_TARGET_SCALE, gestureProgress)
        val width = containerSize.width.toFloat()
        val height = containerSize.height.toFloat()
        val dir = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
        val maxLateralShift = max(0f, width * (1f - DRILL_DOWN_TARGET_SCALE) / 2f - marginPx)
        val maxAllowedYShift = min(
            maxYShiftPx,
            max(0f, height * (1f - scale) / 2f - marginPx),
        )

        detailScale = scale
        detailTranslationX = maxLateralShift * gestureProgress * dir
        detailTranslationY = computeAospVerticalShift(
            touchY = touchY,
            startY = startY,
            containerHeight = height,
            maxShiftPx = maxAllowedYShift,
        )
        // 手势预测期顶层卡片始终保持完全不透明，避免两层封面重影。
        detailAlpha = 1f
        detailCornerRadiusPx = maxCornerPx * gestureProgress
        detailShadowElevationPx = maxElevationPx * gestureProgress

        masterScale = DRILL_DOWN_MASTER_SINK_SCALE +
            (1f - DRILL_DOWN_MASTER_SINK_SCALE) * (0.45f * gestureProgress)
        masterAlpha = 1f
        scrimAlpha = maxScrimAlpha * (1f - 0.35f * gestureProgress)
        updateChromeProgress(gestureProgress)
    }

    private fun settleDetailIdle() {
        phase = Phase.Idle
        isDetailVisible = true
        detailScale = 1f
        detailTranslationX = 0f
        detailTranslationY = 0f
        detailAlpha = 1f
        detailCornerRadiusPx = 0f
        detailShadowElevationPx = 0f
        masterScale = DRILL_DOWN_MASTER_SINK_SCALE
        masterAlpha = 0f
        scrimAlpha = 0f
        rawProgress = 0f
        gestureProgress = 0f
        updateChromeProgress(0f)
    }

    private fun settleMasterIdle() {
        phase = Phase.Idle
        isDetailVisible = false
        detailScale = DRILL_DOWN_TARGET_SCALE
        detailTranslationX = 0f
        detailTranslationY = 0f
        detailAlpha = 0f
        detailCornerRadiusPx = 0f
        detailShadowElevationPx = 0f
        masterScale = 1f
        masterAlpha = 1f
        scrimAlpha = 0f
        rawProgress = 0f
        gestureProgress = 0f
        updateChromeProgress(0f)
    }

    private fun updateChromeProgress(value: Float) {
        if (chromeExitProgress != value) {
            chromeExitProgress = value
            onChromeProgressChange(value)
        }
    }
}

/**
 * 书架双层原位钻取容器，在保留外层固定顶栏的前提下承接 AOSP 非线性预测式返回与同轴景深钻取。
 */
@Composable
private fun BookshelfDrillDownContainer(
    isDetailActive: Boolean,
    onDismissRequest: () -> Unit,
    onGestureProgressChange: (Float) -> Unit,
    masterContent: @Composable () -> Unit,
    detailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isTopActiveProvider: () -> Boolean = { true }
) {
    val scope = rememberCoroutineScope()
    val emphasizedEasing = rememberAospEmphasizedEasing()
    val currentIsTopActiveProvider by rememberUpdatedState(isTopActiveProvider)
    val isDrillDownBackEnabled by remember(enabled, isDetailActive) {
        derivedStateOf { enabled && isDetailActive && currentIsTopActiveProvider() }
    }
    val currentOnGestureProgressChange by rememberUpdatedState(onGestureProgressChange)
    val controller = remember(scope, emphasizedEasing) {
        BookshelfDrillDownController(
            initialActive = isDetailActive,
            scope = scope,
            emphasizedEasing = emphasizedEasing,
            onChromeProgressChange = { currentOnGestureProgressChange(it) },
        )
    }

    val view = LocalView.current
    val density = LocalDensity.current.density
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val cornerRadiusPx = remember(view, density) { view.windowCornerRadius() }

    controller.updateMetrics(
        size = containerSize,
        density = density,
        windowCornerRadiusPx = cornerRadiusPx,
        darkTheme = isDarkTheme,
    )

    LaunchedEffect(isDetailActive) {
        controller.syncActiveState(isDetailActive)
    }

    PredictiveBackHandler(enabled = isDrillDownBackEnabled) { progressFlow ->
        var gestureStarted = false
        try {
            progressFlow.collect { backEvent ->
                if (!gestureStarted) {
                    gestureStarted = true
                    controller.startPredictiveGesture(
                        touchY = backEvent.touchY,
                        swipeEdge = backEvent.swipeEdge,
                    )
                }
                controller.updatePredictiveGesture(
                    progress = backEvent.progress,
                    touchY = backEvent.touchY,
                )
            }
            if (gestureStarted) {
                controller.commitPredictiveBack(onDismissRequest)
            } else {
                onDismissRequest()
            }
        } catch (e: CancellationException) {
            if (gestureStarted) {
                controller.cancelPredictiveBack()
            }
            throw e
        }
    }

    val blockMasterInput = isDetailActive ||
        controller.phase == BookshelfDrillDownController.Phase.Opening ||
        controller.detailAlpha > 0.2f

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = controller.masterScale
                    scaleY = controller.masterScale
                    alpha = controller.masterAlpha
                }
                .pointerInput(blockMasterInput) {
                    if (blockMasterInput) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
        ) {
            val parentAnchorVisible = LocalCoverAnchorVisibleProvider.current
            val masterAnchorVisibleProvider: () -> Boolean = remember(parentAnchorVisible, isDetailActive) {
                { parentAnchorVisible() && !isDetailActive }
            }
            CompositionLocalProvider(LocalCoverAnchorVisibleProvider provides masterAnchorVisibleProvider) {
                masterContent()
            }
        }

        if (controller.scrimAlpha > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = controller.scrimAlpha))
            )
        }

        val showDetailLayer = controller.isDetailVisible && (
            controller.phase == BookshelfDrillDownController.Phase.Opening ||
                controller.detailAlpha > 0.001f
            )
        if (showDetailLayer) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = controller.detailTranslationX
                        translationY = controller.detailTranslationY
                        scaleX = controller.detailScale
                        scaleY = controller.detailScale
                        alpha = controller.detailAlpha
                        shadowElevation = controller.detailShadowElevationPx
                        if (controller.detailCornerRadiusPx > 0.5f) {
                            shape = RoundedCornerShape(controller.detailCornerRadiusPx)
                            clip = true
                        } else {
                            shape = RectangleShape
                            clip = false
                        }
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
    gridState: LazyGridState,
    listState: LazyListState,
    onBookClick: (Book, lastChapter: Int, isOpeningAsCover: Boolean) -> Unit,
    onBookPrewarm: ((Book, isOpeningAsCover: Boolean) -> Unit)? = null,
    onBookLongClick: (Long) -> Unit,
    onGroupClick: ((BookGroup) -> Unit)? = null,
    onGroupLongClick: ((BookGroup) -> Unit)? = null,
    onColumnsChange: (Int) -> Unit,
    onPinchingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val haptic = LocalHapticFeedback.current
    val currentColumnCount by rememberUpdatedState(gridColumns)
    val currentOnColumnsChange by rememberUpdatedState(onColumnsChange)
    val currentOnPinchingChange by rememberUpdatedState(onPinchingChange)
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnBookPrewarm by rememberUpdatedState(onBookPrewarm)
    val currentOnBookLongClick by rememberUpdatedState(onBookLongClick)
    val currentOnGroupClick by rememberUpdatedState(onGroupClick)
    val currentOnGroupLongClick by rememberUpdatedState(onGroupLongClick)
    val currentReadingProgressMap by rememberUpdatedState(readingProgressMap)

    val gridCoverSizePx = remember(containerWidthPx, gridColumns, density) {
        val horizontalPaddingPx = with(density) {
            (AperireScaffoldDefaults.ContentHorizontalPadding * 2).toPx()
        }
        val spacingPx = with(density) { 12.dp.toPx() * (gridColumns - 1).coerceAtLeast(0) }
        val cellWidthPx = ((containerWidthPx - horizontalPaddingPx - spacingPx) / gridColumns.coerceAtLeast(1))
            .roundToInt()
            .coerceAtLeast(1)
        val cellHeightPx = (cellWidthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(cellWidthPx, cellHeightPx)
    }
    val listCoverSizePx = remember(density) {
        BookCardDefaults.resolveListCoverSizePx(density)
    }

    LaunchedEffect(items, viewMode, gridColumns, gridCoverSizePx, listCoverSizePx, isInitialDataLoaded) {
        if (!isInitialDataLoaded || items.isEmpty()) return@LaunchedEffect
        val targetSize = if (viewMode == BookshelfViewMode.Grid) gridCoverSizePx else listCoverSizePx
        val lookaheadCount = if (viewMode == BookshelfViewMode.Grid) gridColumns * 3 else 8
        var highestPrefetched = -1
        snapshotFlow {
            val rawLastVisible = if (viewMode == BookshelfViewMode.Grid) {
                gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: (gridColumns * 2)
            } else {
                listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 6
            }
            (rawLastVisible - 1).coerceAtLeast(0)
        }.collect { lastVisible ->
            val endExclusive = (lastVisible + 1 + lookaheadCount).coerceAtMost(items.size)
            if (endExclusive <= highestPrefetched + 1) return@collect
            val startIndex = (highestPrefetched + 1).coerceAtLeast(0)
            val coverFiles = buildList {
                for (index in startIndex until endExclusive) {
                    when (val displayItem = items[index]) {
                        is BookshelfDisplayItem.SingleBook -> {
                            resolveCoverFileHandle(context, displayItem.book.coverPath)?.let(::add)
                        }
                        is BookshelfDisplayItem.Group -> {
                            displayItem.group.books.take(4).forEach { groupBook ->
                                resolveCoverFileHandle(context, groupBook.coverPath)?.let(::add)
                            }
                        }
                    }
                }
            }
            highestPrefetched = endExclusive - 1
            if (coverFiles.isNotEmpty()) {
                preloadBookCovers(context, coverFiles, targetSize)
            }
        }
    }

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

    val anchoredGridPadding = remember(contentPadding, layoutDirection) {
        PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = (contentPadding.calculateTopPadding() - BOOKSHELF_GRID_ITEM_SPACING).coerceAtLeast(0.dp),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding()
        )
    }
    val anchoredListPadding = remember(contentPadding, layoutDirection) {
        PaddingValues(
            start = (contentPadding.calculateStartPadding(layoutDirection) - BookCardDefaults.ListShadowBleedHorizontal).coerceAtLeast(0.dp),
            top = (contentPadding.calculateTopPadding() - BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT - BookCardDefaults.ListShadowBleedTop).coerceAtLeast(0.dp),
            end = (contentPadding.calculateEndPadding(layoutDirection) - BookCardDefaults.ListShadowBleedHorizontal).coerceAtLeast(0.dp),
            bottom = (contentPadding.calculateBottomPadding() - BookCardDefaults.ListShadowBleedBottom).coerceAtLeast(0.dp)
        )
    }

    if (!isInitialDataLoaded) {
        if (viewMode == BookshelfViewMode.Grid) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(gridColumns),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(BOOKSHELF_GRID_ITEM_SPACING),
                verticalArrangement = Arrangement.spacedBy(BOOKSHELF_GRID_ITEM_SPACING),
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
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(BOOKSHELF_LIST_ITEM_SPACING),
                modifier = modifier.fillMaxSize()
            ) {
                items(6) {
                    ListSkeletonCard()
                }
            }
        }
    } else if (viewMode == BookshelfViewMode.Grid) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(gridColumns),
            contentPadding = anchoredGridPadding,
            horizontalArrangement = Arrangement.spacedBy(BOOKSHELF_GRID_ITEM_SPACING),
            verticalArrangement = Arrangement.spacedBy(BOOKSHELF_GRID_ITEM_SPACING),
            modifier = modifier
                .fillMaxSize()
                .then(pinchToZoomModifier)
        ) {
            // 零高度稳定顶部锚点，防止排序/搜索导致首项移位时 LazyGrid 追随旧首项 key 瞬移滚动位置，确保重排动画完整播放。
            item(
                key = BOOKSHELF_TOP_ANCHOR_KEY,
                span = { GridItemSpan(maxLineSpan) },
                contentType = "top_anchor"
            ) {
                Spacer(modifier = Modifier.fillMaxWidth().height(0.dp))
            }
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
                        val itemOnClick = remember(book, lastChapter, isOpeningAsCover) {
                            { currentOnBookClick(book, lastChapter, isOpeningAsCover) }
                        }
                        val itemOnLongClick = remember(book.id) {
                            { currentOnBookLongClick(book.id) }
                        }
                        val canPrewarm = directReading && !isInSelectionMode && onBookPrewarm != null
                        val itemOnPressDown = remember(canPrewarm, book, isOpeningAsCover) {
                            if (canPrewarm) {
                                { currentOnBookPrewarm?.invoke(book, isOpeningAsCover); Unit }
                            } else {
                                null
                            }
                        }
                        BookCard(
                            book = book,
                            onClick = itemOnClick,
                            onLongClick = itemOnLongClick,
                            onPressDown = itemOnPressDown,
                            viewMode = BookshelfViewMode.Grid,
                            style = cardStyle,
                            progressPercent = progress,
                            isOpeningAsCover = isOpeningAsCover,
                            isSelected = isSelected,
                            isInSelectionMode = isInSelectionMode,
                            coverTargetSizePx = gridCoverSizePx,
                            modifier = Modifier.animateItem(
                                fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                placementSpec = MotionTokens.ItemReorderPlacement,
                                fadeOutSpec = MotionTokens.ItemReorderFadeOut,
                            )
                        )
                    }
                    is BookshelfDisplayItem.Group -> {
                        val group = item.group
                        val itemOnClick = remember(group, isInSelectionMode) {
                            {
                                if (isInSelectionMode) {
                                    currentOnGroupLongClick?.invoke(group)
                                } else {
                                    currentOnGroupClick?.invoke(group)
                                }
                                Unit
                            }
                        }
                        val itemOnLongClick = remember(group) {
                            { currentOnGroupLongClick?.invoke(group); Unit }
                        }
                        BookGroupCard(
                            group = group,
                            onClick = itemOnClick,
                            onLongClick = itemOnLongClick,
                            selectedBookIds = selectedBookIds,
                            isInSelectionMode = isInSelectionMode,
                            viewMode = BookshelfViewMode.Grid,
                            style = cardStyle,
                            coverTargetSizePx = gridCoverSizePx,
                            modifier = Modifier.animateItem(
                                fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                placementSpec = MotionTokens.ItemReorderPlacement,
                                fadeOutSpec = MotionTokens.ItemReorderFadeOut,
                            )
                        )
                    }
                }
            }
        }
    } else {
        LazyColumn(
            state = listState,
            contentPadding = anchoredListPadding,
            modifier = modifier.fillMaxSize()
        ) {
            // 高度匹配顶栏羽化阈值，同时稳定首项锚点并保持顶部羽化滚动偏移连续递进。
            item(key = BOOKSHELF_TOP_ANCHOR_KEY, contentType = "top_anchor") {
                Spacer(modifier = Modifier.fillMaxWidth().height(BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT))
            }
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
                        val itemOnClick = remember(book, lastChapter, isOpeningAsCover) {
                            { currentOnBookClick(book, lastChapter, isOpeningAsCover) }
                        }
                        val itemOnLongClick = remember(book.id) {
                            { currentOnBookLongClick(book.id) }
                        }
                        val canPrewarm = directReading && !isInSelectionMode && onBookPrewarm != null
                        val itemOnPressDown = remember(canPrewarm, book, isOpeningAsCover) {
                            if (canPrewarm) {
                                { currentOnBookPrewarm?.invoke(book, isOpeningAsCover); Unit }
                            } else {
                                null
                            }
                        }
                        BookCard(
                            book = book,
                            onClick = itemOnClick,
                            onLongClick = itemOnLongClick,
                            onPressDown = itemOnPressDown,
                            viewMode = BookshelfViewMode.List,
                            style = cardStyle,
                            progressPercent = progress,
                            isOpeningAsCover = isOpeningAsCover,
                            isSelected = isSelected,
                            isInSelectionMode = isInSelectionMode,
                            coverTargetSizePx = listCoverSizePx,
                            modifier = Modifier.animateItem(
                                fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                placementSpec = MotionTokens.ItemReorderPlacement,
                                fadeOutSpec = MotionTokens.ItemReorderFadeOut,
                            )
                        )
                    }
                    is BookshelfDisplayItem.Group -> {
                        val group = item.group
                        val itemOnClick = remember(group, isInSelectionMode) {
                            {
                                if (isInSelectionMode) {
                                    currentOnGroupLongClick?.invoke(group)
                                } else {
                                    currentOnGroupClick?.invoke(group)
                                }
                                Unit
                            }
                        }
                        val itemOnLongClick = remember(group) {
                            { currentOnGroupLongClick?.invoke(group); Unit }
                        }
                        val itemOnBookClick = remember(item.id) {
                            { clickedBook: Book ->
                                val lastChapter = currentReadingProgressMap[clickedBook.id]?.resumeChapterIndex ?: 0
                                val isOpeningAsCover = clickedBook.isOpeningAsCover(lastChapter)
                                currentOnBookClick(clickedBook, lastChapter, isOpeningAsCover)
                            }
                        }
                        val itemOnBookLongClick = remember(item.id) {
                            { clickedBook: Book -> currentOnBookLongClick(clickedBook.id) }
                        }
                        val itemIsBookOpeningAsCover = remember(item.id) {
                            { clickedBook: Book ->
                                val lastChapter = currentReadingProgressMap[clickedBook.id]?.resumeChapterIndex ?: 0
                                clickedBook.isOpeningAsCover(lastChapter)
                            }
                        }
                        val canPrewarm = directReading && !isInSelectionMode && onBookPrewarm != null
                        val itemOnBookPrewarm = remember(canPrewarm, item.id) {
                            if (canPrewarm) {
                                { clickedBook: Book, isOpeningAsCover: Boolean ->
                                    currentOnBookPrewarm?.invoke(clickedBook, isOpeningAsCover)
                                    Unit
                                }
                            } else {
                                null
                            }
                        }
                        BookGroupCard(
                            group = group,
                            onClick = itemOnClick,
                            onLongClick = itemOnLongClick,
                            onBookClick = itemOnBookClick,
                            onBookLongClick = itemOnBookLongClick,
                            isBookOpeningAsCover = itemIsBookOpeningAsCover,
                            onBookPrewarm = itemOnBookPrewarm,
                            selectedBookIds = selectedBookIds,
                            isInSelectionMode = isInSelectionMode,
                            viewMode = BookshelfViewMode.List,
                            style = cardStyle,
                            modifier = Modifier.animateItem(
                                fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                placementSpec = MotionTokens.ItemReorderPlacement,
                                fadeOutSpec = MotionTokens.ItemReorderFadeOut,
                            )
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
