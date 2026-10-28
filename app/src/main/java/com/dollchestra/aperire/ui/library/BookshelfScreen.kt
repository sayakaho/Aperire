package com.dollchestra.aperire.ui.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import com.dollchestra.aperire.ui.components.AperireConfirmDialog
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.DockMetrics
import com.dollchestra.aperire.ui.theme.PillShape
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

private fun getFileInfoFromUri(context: Context, uri: Uri): Triple<Uri, String, Long> {
    var name = context.getString(R.string.bookshelf_unknown_book)
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1) {
                name = cursor.getString(nameIndex)
            }
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                size = cursor.getLong(sizeIndex)
            }
        }
    }
    return Triple(uri, name, size)
}

sealed interface BookshelfAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : BookshelfAction
    data class OpenBookDetail(val bookId: Long) : BookshelfAction
    data object Refresh : BookshelfAction
    data class SelectCategory(val category: BookshelfCategory) : BookshelfAction
    data class AddCategory(val name: String) : BookshelfAction
    data class SetBooksCategories(val bookIds: Set<Long>, val categoryIds: List<Long>) : BookshelfAction
    data class DeleteBooks(val bookIds: Set<Long>) : BookshelfAction
    data class SetSortBy(val sortBy: BookshelfSortBy) : BookshelfAction
    data class SetSortOrder(val order: BookshelfSortOrder) : BookshelfAction
    data class SetGridColumns(val columns: Int) : BookshelfAction
    data object NavigateToBookManagement : BookshelfAction
    data class PrepareImportFromFiles(val items: List<Triple<Uri, String, Long>>) : BookshelfAction
    data object PrepareImportFromDirectory : BookshelfAction
    data object DismissImportConfirm : BookshelfAction
    data class CreateCategoryForImport(val name: String, val onCreated: (Long) -> Unit) : BookshelfAction
    data class ExecuteConfirmedImport(val selectedBooks: List<Pair<Uri, String>>, val categoryIds: List<Long>) : BookshelfAction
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

    val noDirHint = stringResource(R.string.bookshelf_import_no_directory_hint)
    val scanNoneMsg = stringResource(R.string.bookshelf_import_scan_none)
    val permissionRevokedMsg = stringResource(R.string.bookshelf_import_permission_revoked)
    val scanResultTemplate = stringResource(R.string.bookshelf_import_scan_result)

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
                is BookshelfAction.SetSortBy -> viewModel.setSortBy(action.sortBy)
                is BookshelfAction.SetSortOrder -> viewModel.setSortOrder(action.order)
                is BookshelfAction.SetGridColumns -> viewModel.setGridColumns(action.columns)
                BookshelfAction.NavigateToBookManagement -> onNavigateToBookManagement()
                is BookshelfAction.PrepareImportFromFiles -> {
                    val groupTitle = context.getString(R.string.book_import_files_group)
                    viewModel.prepareImportFromFiles(
                        items = action.items,
                        defaultGroupTitle = groupTitle,
                        onSingleFileFastTrack = { newBookId ->
                            onOpenBook(newBookId, 0, true)
                        }
                    )
                }
                BookshelfAction.PrepareImportFromDirectory -> {
                    viewModel.prepareImportFromDirectory(
                        onNoDirectories = {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(noDirHint, withDismissAction = true)
                                onNavigateToBookManagement()
                            }
                        },
                        onPermissionRevoked = {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(permissionRevokedMsg, withDismissAction = true)
                                onNavigateToBookManagement()
                            }
                        },
                        onNoFilesFound = {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(scanNoneMsg, withDismissAction = true)
                            }
                        }
                    )
                }
                BookshelfAction.DismissImportConfirm -> viewModel.dismissImportConfirm()
                is BookshelfAction.CreateCategoryForImport -> viewModel.createCategoryForImport(action.name, action.onCreated)
                is BookshelfAction.ExecuteConfirmedImport -> {
                    viewModel.executeConfirmedImport(action.selectedBooks, action.categoryIds) { count ->
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                scanResultTemplate.format(count),
                                withDismissAction = true
                            )
                        }
                    }
                }
            }
        },
        actions = actions,
        snackbarHostState = snackbarHostState,
        getCategoriesForBook = { viewModel.getCategoriesForBook(it) },
        onNavigateToCategoryManagement = onNavigateToCategoryManagement,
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
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    getCategoriesForBook: (Long) -> Flow<List<Category>> = { emptyFlow() },
    onNavigateToCategoryManagement: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val books = uiState.books
    val readingProgressMap = uiState.readingProgressMap
    val isImporting = uiState.isImporting
    val importConfirmState = uiState.importConfirmState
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
    var showImportDialog by remember { mutableStateOf(false) }
    var showSortBottomSheet by remember { mutableStateOf(false) }
    var isPinchingGrid by remember { mutableStateOf(false) }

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

    val toggleBookSelection: (Long) -> Unit = { bookId ->
        selectedBookIds = if (bookId in selectedBookIds) {
            selectedBookIds - bookId
        } else {
            selectedBookIds + bookId
        }
    }

    val onBookLongClick: (Long) -> Unit = { bookId ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        toggleBookSelection(bookId)
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val validFiles = uris.mapNotNull { uri ->
                val (u, fileName, size) = getFileInfoFromUri(context, uri)
                val ext = fileName.substringAfterLast('.', "").lowercase()
                if (ext == "txt" || ext == "epub") {
                    Triple(u, fileName, size)
                } else null
            }
            if (validFiles.isNotEmpty()) {
                onAction(BookshelfAction.PrepareImportFromFiles(validFiles))
            }
        }
    }

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                navigationIcon = {
                    AnimatedVisibility(
                        visible = isInSelectionMode,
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
                },
                title = {
                    AnimatedContent(
                        targetState = isInSelectionMode,
                        transitionSpec = {
                            fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                                .togetherWith(
                                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                                )
                        },
                        label = "bookshelf_title_anim"
                    ) { inSelection ->
                        if (inSelection) {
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
                        } else {
                            Text(
                                text = stringResource(R.string.bookshelf_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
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
                                val allSelected = books.isNotEmpty() && selectedBookIds.size >= books.size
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
                                                books.map { it.id }.toSet()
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
                                        onClick = { showImportDialog = true }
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
                enabled = !isInSelectionMode && !isImporting && importConfirmState == null && !showSortBottomSheet && !showImportDialog && !isPinchingGrid,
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
                if (isInitialDataLoaded && books.isEmpty() && !isImporting) {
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

                        val pinchToZoomModifier = Modifier.pointerInput(columnCount, availableWidth) {
                            awaitEachGesture {
                                var zoomAccumulator = 1f

                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val downCount = event.changes.count { it.pressed }

                                    if (downCount >= 2) {
                                        if (!isPinchingGrid) {
                                            isPinchingGrid = true
                                        }
                                        // 关键：消费双指事件，彻底阻断位移泄漏至父级嵌套滚动与下拉刷新
                                        event.changes.forEach { it.consume() }

                                        val zoomChange = event.calculateZoom()
                                        zoomAccumulator *= zoomChange

                                        if (zoomAccumulator > 1.28f) {
                                            if (columnCount > 2) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onAction(BookshelfAction.SetGridColumns(columnCount - 1))
                                                zoomAccumulator = 1f
                                            }
                                        } else if (zoomAccumulator < 0.78f) {
                                            val maxAllowed = if (availableWidth >= 840.dp) 8 else 5
                                            if (columnCount < maxAllowed) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onAction(BookshelfAction.SetGridColumns(columnCount + 1))
                                                zoomAccumulator = 1f
                                            }
                                        }
                                    } else if (downCount == 0) {
                                        if (isPinchingGrid) {
                                            isPinchingGrid = false
                                        }
                                        break
                                    } else if (isPinchingGrid && downCount == 1) {
                                        // 双指捏合后手指先后离屏的残余过渡帧，消费并平滑复位，杜绝跳变为单指微拖拽
                                        event.changes.forEach { it.consume() }
                                        isPinchingGrid = false
                                        break
                                    }
                                }
                            }
                        }

                        if (!isInitialDataLoaded) {
                            if (settings.viewMode == BookshelfViewMode.Grid) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(columnCount),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 50.dp, bottom = 108.dp),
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
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 50.dp, bottom = 108.dp),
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
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 50.dp, bottom = 108.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(pinchToZoomModifier)
                            ) {
                                items(books, key = { it.id }) { book ->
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
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 50.dp, bottom = 108.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(books, key = { it.id }) { book ->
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

                // 悬浮分类坞：置于上层，书架内容向上滚动时在其背后若隐若现透出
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

                if (isImporting && importConfirmState == null) {
                    Surface(
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                shape = CardShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 6.dp,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Text(
                                        text = stringResource(R.string.bookshelf_parsing),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = safeBottomInset + DockMetrics.Height + DockMetrics.ContentGap)
                    .zIndex(2f)
            )
        }
    }

    if (showAddCategoryDialog) {
        var newCategoryName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text(stringResource(R.string.bookshelf_add_category_title)) },
            text = {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    label = { Text(stringResource(R.string.bookshelf_add_category_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newCategoryName.trim()
                        if (trimmed.isNotEmpty()) {
                            onAction(BookshelfAction.AddCategory(trimmed))
                        }
                        showAddCategoryDialog = false
                    },
                    enabled = newCategoryName.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategoryDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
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
            sortBy = settings.sortBy,
            sortOrder = settings.sortOrder,
            onSortByChange = { newSortBy ->
                onAction(BookshelfAction.SetSortBy(newSortBy))
            },
            onSortOrderChange = { newSortOrder ->
                onAction(BookshelfAction.SetSortOrder(newSortOrder))
            },
            onDismissRequest = { showSortBottomSheet = false }
        )
    }

    if (showImportDialog) {
        BookshelfImportDialog(
            onDismissRequest = { showImportDialog = false },
            onImportFromFile = {
                filePicker.launch(arrayOf("text/plain", "application/epub+zip", "application/octet-stream", "*/*"))
            },
            onSyncLibrary = {
                onAction(BookshelfAction.PrepareImportFromDirectory)
            },
            onNavigateToSettings = {
                onAction(BookshelfAction.NavigateToBookManagement)
            }
        )
    }

    if (importConfirmState != null) {
        val confirmState = importConfirmState
        BookImportConfirmBottomSheet(
            state = confirmState,
            allCategories = roomCategories,
            isImporting = isImporting,
            onDismissRequest = { onAction(BookshelfAction.DismissImportConfirm) },
            onCreateCategory = { name, onCreated ->
                onAction(BookshelfAction.CreateCategoryForImport(name, onCreated))
            },
            onConfirmImport = { selectedBooks, categoryIds ->
                onAction(BookshelfAction.ExecuteConfirmedImport(selectedBooks, categoryIds))
            }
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



