package com.dollchestra.aperire.ui.library

import android.content.Context
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.ui.components.BookCard
import com.dollchestra.aperire.ui.components.BookCardStyle
import com.dollchestra.aperire.ui.theme.BUNKOBON_ASPECT_RATIO
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import com.dollchestra.aperire.ui.components.AperireConfirmDialog
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import com.dollchestra.aperire.ui.components.CreateCategoryDialog
import com.dollchestra.aperire.ui.components.ExpressiveEmptyState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.ui.components.BookGroupCard
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.components.DockMetrics
import com.dollchestra.aperire.ui.theme.PillShape
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

sealed interface BookshelfAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : BookshelfAction
    data class OpenBookDetail(val bookId: Long) : BookshelfAction
    data object Refresh : BookshelfAction
    data class SelectCategory(val category: BookshelfCategory) : BookshelfAction
    data class AddCategory(val name: String) : BookshelfAction
    data class SetBooksCategories(val bookIds: Set<Long>, val categoryIds: List<Long>) : BookshelfAction
    data class DeleteBooks(val bookIds: Set<Long>) : BookshelfAction
    data class SetGroupBy(val groupBy: BookshelfGroupBy) : BookshelfAction
    data class SetSortBy(val sortBy: BookshelfSortBy) : BookshelfAction
    data class SetSortOrder(val order: BookshelfSortOrder) : BookshelfAction
    data class SetGridColumns(val columns: Int) : BookshelfAction
    data object NavigateToBookManagement : BookshelfAction
}

/**
 * 书架主界面，负责状态流绑定与交互事件分发。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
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
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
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
                is BookshelfAction.AddCategory -> viewModel.addCategory(action.name)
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
                BookshelfAction.NavigateToBookManagement -> onNavigateToBookManagement()
            }
        },
        actions = actions,
        snackbarHostState = snackbarHostState,
        getCategoriesForBook = { viewModel.getCategoriesForBook(it) },
        onNavigateToCategoryManagement = onNavigateToCategoryManagement,
        onNavigateToImport = onNavigateToImport,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope
    )
}

/**
 * 书架页面展示内容，包含顶部栏、分类坞、书籍网格/列表与导入交互。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfContent(
    uiState: BookshelfUiState,
    onAction: (BookshelfAction) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToImport: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    getCategoriesForBook: (Long) -> Flow<List<Category>> = { emptyFlow() },
    onNavigateToCategoryManagement: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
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

    val context = LocalContext.current
    val pullRefreshState = rememberPullToRefreshState()

    val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val safeBottomInset = if (navBarsBottom > mandatoryGesturesBottom) navBarsBottom else mandatoryGesturesBottom

    var selectedBookIds by remember { mutableStateOf(emptySet<Long>()) }
    val isInSelectionMode = selectedBookIds.isNotEmpty()
    var showCategoryAssignmentDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showSortBottomSheet by remember { mutableStateOf(false) }
    var isPinchingGrid by remember { mutableStateOf(false) }

    var activeGroup by remember { mutableStateOf<BookGroup?>(null) }
    val currentActiveGroup = remember(uiState.displayItems, activeGroup) {
        if (activeGroup == null) null
        else {
            val found = uiState.displayItems.filterIsInstance<BookshelfDisplayItem.Group>()
                .find { it.group.type == activeGroup!!.type && it.group.name == activeGroup!!.name }
            found?.group
        }
    }

    val haptic = LocalHapticFeedback.current

    var selectionBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = isInSelectionMode) { progress ->
        try {
            progress.collect { backEvent ->
                selectionBackProgress = backEvent.progress
            }
            selectedBookIds = emptySet()
        } finally {
            selectionBackProgress = 0f
        }
    }

    var groupBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = !isInSelectionMode && currentActiveGroup != null) { progress ->
        try {
            progress.collect { backEvent ->
                groupBackProgress = backEvent.progress
            }
            activeGroup = null
        } finally {
            groupBackProgress = 0f
        }
    }

    val currentSelectedBookIds by rememberUpdatedState(selectedBookIds)

    val toggleBookSelection: (Long) -> Unit = remember {
        { bookId ->
            selectedBookIds = if (bookId in currentSelectedBookIds) {
                currentSelectedBookIds - bookId
            } else {
                currentSelectedBookIds + bookId
            }
        }
    }

    val toggleGroupSelection: (BookGroup) -> Unit = remember {
        { group ->
            val groupBookIds = group.books.map { it.id }.toSet()
            val allInGroupSelected = groupBookIds.isNotEmpty() && groupBookIds.all { it in currentSelectedBookIds }
            selectedBookIds = if (allInGroupSelected) {
                currentSelectedBookIds - groupBookIds
            } else {
                currentSelectedBookIds + groupBookIds
            }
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

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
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
                                onClick = { selectedBookIds = emptySet() },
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
                    } else if (currentActiveGroup != null) {
                        IconButton(
                            onClick = { activeGroup = null },
                            modifier = Modifier.graphicsLayer {
                                if (groupBackProgress > 0f) {
                                    val s = 1f - groupBackProgress * 0.25f
                                    scaleX = s
                                    scaleY = s
                                    alpha = (1f - groupBackProgress * 0.85f).coerceIn(0f, 1f)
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
                            currentActiveGroup != null -> 2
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
                                currentActiveGroup?.let { grp ->
                                    Column(
                                        modifier = Modifier.graphicsLayer {
                                            if (groupBackProgress > 0f) {
                                                alpha = (1f - groupBackProgress * 0.75f).coerceIn(0f, 1f)
                                                translationX = -groupBackProgress * 16.dp.toPx()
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
                                val targetSelectableBooks = currentActiveGroup?.books ?: books
                                val allSelected = targetSelectableBooks.isNotEmpty() && selectedBookIds.size >= targetSelectableBooks.size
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
                                    IconButton(
                                        onClick = {
                                            selectedBookIds = if (allSelected) {
                                                emptySet()
                                            } else {
                                                targetSelectableBooks.map { it.id }.toSet()
                                            }
                                        }
                                    ) {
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
                                        IconButton(
                                            onClick = {
                                                onAction(BookshelfAction.OpenBookDetail(singleBookId))
                                            }
                                        ) {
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
                                        onClick = { showCategoryAssignmentDialog = true },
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
                                        onClick = { showDeleteConfirmDialog = true },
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
                                        PlainTooltip(
                                            caretShape = TooltipDefaults.caretShape()
                                        ) {
                                            Text(stringResource(R.string.bookshelf_action_sort))
                                        }
                                    },
                                    state = rememberTooltipState()
                                ) {
                                    IconButton(
                                        onClick = { showSortBottomSheet = true }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Sort,
                                            contentDescription = stringResource(R.string.bookshelf_action_sort)
                                        )
                                    }
                                }

                                TooltipBox(
                                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                    tooltip = {
                                        PlainTooltip(
                                            caretShape = TooltipDefaults.caretShape()
                                        ) {
                                            Text(stringResource(R.string.bookshelf_import_cd))
                                        }
                                    },
                                    state = rememberTooltipState()
                                ) {
                                    IconButton(
                                        onClick = onNavigateToImport
                                    ) {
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
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { onAction(BookshelfAction.Refresh) },
                state = pullRefreshState,
                enabled = !isInSelectionMode && !showSortBottomSheet && !isPinchingGrid,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val currentDisplayItems = if (currentActiveGroup != null) {
                    currentActiveGroup.books.map { BookshelfDisplayItem.SingleBook(it) }
                } else {
                    uiState.displayItems
                }
                val isContentEmpty = isInitialDataLoaded && (if (currentActiveGroup != null) currentActiveGroup.books.isEmpty() else books.isEmpty())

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
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val availableWidth = maxWidth
                        val adaptiveColumns = when {
                            availableWidth < 600.dp -> 3 // 竖屏标准手机默认 3 列排版
                            availableWidth < 840.dp -> 4 // 折叠屏 / 小平板 4 列
                            availableWidth < 1200.dp -> 6 // 平板 6 列
                            else -> 8 // 超大屏 8 列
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

                        val currentColumnCount by rememberUpdatedState(columnCount)
                        val currentAvailableWidth by rememberUpdatedState(availableWidth)
                        val currentOnAction by rememberUpdatedState(onAction)

                        val pinchToZoomModifier = Modifier.pointerInput(Unit) {
                            var zoomAccumulator = 1f
                            detectTransformGestures { _, _, zoom, _ ->
                                zoomAccumulator *= zoom
                                if (zoomAccumulator > 1.28f) {
                                    val cols = currentColumnCount
                                    if (cols > 2) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentOnAction(BookshelfAction.SetGridColumns(cols - 1))
                                        zoomAccumulator = 1f
                                    }
                                } else if (zoomAccumulator < 0.78f) {
                                    val cols = currentColumnCount
                                    val maxAllowed = if (currentAvailableWidth >= 840.dp) 8 else 5
                                    if (cols < maxAllowed) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentOnAction(BookshelfAction.SetGridColumns(cols + 1))
                                        zoomAccumulator = 1f
                                    }
                                }
                            }
                        }

                        val listTopPadding = if (currentActiveGroup != null) 12.dp else 50.dp

                        if (!isInitialDataLoaded) {
                            if (settings.viewMode == BookshelfViewMode.Grid) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(columnCount),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = listTopPadding, bottom = 108.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(pinchToZoomModifier)
                                ) {
                                    items(columnCount * 2) {
                                        GridSkeletonCard(coverOnly = cardStyle.coverOnly)
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = listTopPadding, bottom = 108.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(6) {
                                        ListSkeletonCard()
                                    }
                                }
                            }
                        } else if (settings.viewMode == BookshelfViewMode.Grid) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(columnCount),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = listTopPadding, bottom = 108.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(pinchToZoomModifier)
                            ) {
                                items(
                                    items = currentDisplayItems,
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
                                                onClick = {
                                                    if (isInSelectionMode) {
                                                        toggleBookSelection(book.id)
                                                    } else if (settings.directReading) {
                                                        onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                                    } else {
                                                        onAction(BookshelfAction.OpenBookDetail(book.id))
                                                    }
                                                },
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
                                                        toggleGroupSelection(item.group)
                                                    } else {
                                                        activeGroup = item.group
                                                    }
                                                },
                                                onLongClick = { onGroupLongClick(item.group) },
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
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = listTopPadding, bottom = 108.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    items = currentDisplayItems,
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
                                                onClick = {
                                                    if (isInSelectionMode) {
                                                        toggleBookSelection(book.id)
                                                    } else if (settings.directReading) {
                                                        onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                                    } else {
                                                        onAction(BookshelfAction.OpenBookDetail(book.id))
                                                    }
                                                },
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
                                                        toggleGroupSelection(item.group)
                                                    } else {
                                                        activeGroup = item.group
                                                    }
                                                },
                                                onLongClick = { onGroupLongClick(item.group) },
                                                onBookClick = { clickedBook ->
                                                    if (isInSelectionMode) {
                                                        toggleBookSelection(clickedBook.id)
                                                    } else if (settings.directReading) {
                                                        val lastChapter = readingProgressMap[clickedBook.id]?.resumeChapterIndex ?: 0
                                                        val isOpeningAsCover = clickedBook.isOpeningAsCover(lastChapter)
                                                        onAction(BookshelfAction.OpenBook(clickedBook.id, lastChapter, isOpeningAsCover))
                                                    } else {
                                                        onAction(BookshelfAction.OpenBookDetail(clickedBook.id))
                                                    }
                                                },
                                                onBookLongClick = { clickedBook ->
                                                    onBookLongClick(clickedBook.id)
                                                },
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
                }

                val categoryDockModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                    with(sharedTransitionScope) {
                        with(animatedVisibilityScope) {
                            Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopStart)
                                .renderInSharedTransitionScopeOverlay(
                                    zIndexInOverlay = 1f
                                )
                                .animateEnterExit(
                                    enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                            slideInVertically(
                                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                                initialOffsetY = { -it / 3 }
                                            ),
                                    exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                            slideOutVertically(
                                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                                targetOffsetY = { -it / 3 }
                                            )
                                )
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        }
                    }
                } else {
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                }

                // 悬浮分类坞：置于上层，书架内容向上滚动时在其背后若隐若现透出（钻取到具体作者/系列次级界面时隐藏）
                if (currentActiveGroup == null) {
                    Box(
                        modifier = categoryDockModifier
                    ) {
                        BookshelfCategoryFloatingDock(
                            categories = allCategories,
                            selectedCategory = selectedCategory,
                            onCategorySelect = { onAction(BookshelfAction.SelectCategory(it)) },
                            onAddCategoryClick = { showAddCategoryDialog = true },
                            onManageCategoriesClick = onNavigateToCategoryManagement,
                            counts = if (settings.showCategoryCount) categoryBookCounts else emptyMap()
                        )
                    }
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

    if (showAddCategoryDialog) {
        CreateCategoryDialog(
            onDismiss = { showAddCategoryDialog = false },
            onConfirm = { name ->
                onAction(BookshelfAction.AddCategory(name))
            }
        )
    }

    if (showCategoryAssignmentDialog && selectedBookIds.isNotEmpty()) {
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
            onDismissRequest = { showCategoryAssignmentDialog = false },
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
                        FilledTonalButton(
                            onClick = {
                                showCategoryAssignmentDialog = false
                                showAddCategoryDialog = true
                            }
                        ) {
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
                TextButton(
                    onClick = {
                        onAction(BookshelfAction.SetBooksCategories(selectedBookIds, selectedCategoryIds.toList()))
                        selectedBookIds = emptySet()
                        showCategoryAssignmentDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryAssignmentDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showDeleteConfirmDialog && selectedBookIds.isNotEmpty()) {
        val count = selectedBookIds.size
        val confirmMessage = if (count == 1) {
            val singleBook = books.firstOrNull { it.id in selectedBookIds }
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
                val idsToDelete = selectedBookIds
                onAction(BookshelfAction.DeleteBooks(idsToDelete))
                selectedBookIds = emptySet()
                showDeleteConfirmDialog = false
            },
            onDismiss = { showDeleteConfirmDialog = false }
        )
    }

    if (showSortBottomSheet) {
        BookshelfSortBottomSheet(
            groupBy = settings.groupBy,
            sortBy = settings.sortBy,
            sortOrder = settings.sortOrder,
            onGroupByChange = { newGroupBy ->
                onAction(BookshelfAction.SetGroupBy(newGroupBy))
            },
            onSortByChange = { newSortBy ->
                onAction(BookshelfAction.SetSortBy(newSortBy))
            },
            onSortOrderChange = { newSortOrder ->
                onAction(BookshelfAction.SetSortOrder(newSortOrder))
            },
            onDismissRequest = { showSortBottomSheet = false }
        )
    }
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
private fun ListSkeletonCard(cardHeight: androidx.compose.ui.unit.Dp = 140.dp) {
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



