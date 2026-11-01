package com.dollchestra.aperire.ui.library

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import com.dollchestra.aperire.ui.components.CreateCategoryDialog
import com.dollchestra.aperire.ui.components.EmptyStateDecoration
import com.dollchestra.aperire.ui.components.ExpressiveEmptyState
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.LocalSegmentedListItemShapes
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 书籍导入与目录同步全屏工作台界面。
 */
@Composable
fun BookImportScreen(
    viewModel: BookImportViewModel,
    onBack: () -> Unit,
    onNavigateToSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()

    val scanDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                viewModel.addScanDirectory(it.toString())
            } catch (_: SecurityException) {}
        }
    }

    val excludedDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                viewModel.addExcludedDirectory(it.toString())
            } catch (_: SecurityException) {}
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.onFilesPicked(uris)
        }
    }

    BookImportContent(
        state = state,
        onBack = onBack,
        onRefreshScan = viewModel::refreshScan,
        onOpenFilePicker = {
            filePicker.launch(arrayOf("text/plain", "application/epub+zip", "application/octet-stream", "*/*"))
        },
        onSelectAll = viewModel::selectAll,
        onClearSelection = viewModel::clearSelection,
        onToggleBook = viewModel::toggleBook,
        onToggleGroup = viewModel::toggleGroup,
        onToggleCategory = viewModel::toggleCategory,
        onConfirmImport = { viewModel.executeConfirmedImport(onBack) },
        onCreateCategory = viewModel::createCategoryForImport,
        onUpdateImportGroupByDirectory = viewModel::updateImportGroupByDirectory,
        onUpdateImportSortBy = viewModel::updateImportSortBy,
        onUpdateImportSortOrder = viewModel::updateImportSortOrder,
        onUpdateHideImportedBooks = viewModel::updateHideImportedBooks,
        onToggleExtension = viewModel::toggleExtension,
        onMinFileSizeKbChange = viewModel::setMinFileSizeKb,
        onRequestAddScanDirectory = { scanDirLauncher.launch(null) },
        onRemoveScanDirectory = viewModel::removeScanDirectory,
        onRequestAddExcludedDirectory = { excludedDirLauncher.launch(null) },
        onRemoveExcludedDirectory = viewModel::removeExcludedDirectory
    )
}

/**
 * 书籍导入工作台内容区。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportContent(
    state: BookImportUiState,
    modifier: Modifier = Modifier,
    allCategories: List<Category> = state.allCategories,
    mgmtSettings: BookManagementSettings = state.mgmtSettings,
    persistedUris: Set<String> = emptySet(),
    onBack: () -> Unit = {},
    onRefreshScan: () -> Unit = {},
    onOpenFilePicker: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onToggleBook: (String, Boolean) -> Unit = { _, _ -> },
    onToggleGroup: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onToggleCategory: (Long) -> Unit = {},
    onConfirmImport: () -> Unit = {},
    onCreateCategory: (String, (Long) -> Unit) -> Unit = { _, _ -> },
    onUpdateImportGroupByDirectory: (Boolean) -> Unit = {},
    onUpdateImportSortBy: (ImportSortBy) -> Unit = {},
    onUpdateImportSortOrder: (ImportSortOrder) -> Unit = {},
    onUpdateHideImportedBooks: (Boolean) -> Unit = {},
    onToggleExtension: (String) -> Unit = {},
    onMinFileSizeKbChange: (Int) -> Unit = {},
    onRequestAddScanDirectory: () -> Unit = {},
    onRemoveScanDirectory: (String) -> Unit = {},
    onRequestAddExcludedDirectory: () -> Unit = {},
    onRemoveExcludedDirectory: (String) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    var collapsedGroupKeys by remember { mutableStateOf(emptySet<String>()) }
    var showCreateCategoryDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var sheetInitialTab by remember { mutableStateOf(BookImportSettingsTab.Sort) }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.bookshelf_import_cd),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    val hasSelectable = state.allSelectableBooks.isNotEmpty()
                    val canSelect = !state.isBusy && hasSelectable

                    IconButton(
                        onClick = onSelectAll,
                        enabled = canSelect
                    ) {
                        val isAllSelected = canSelect && state.selectedUris.size == state.allSelectableBooks.size
                        Icon(
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = stringResource(R.string.book_import_select_all),
                            tint = if (isAllSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    IconButton(
                        onClick = onClearSelection,
                        enabled = canSelect && state.selectedUris.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Deselect,
                            contentDescription = stringResource(R.string.book_import_select_none),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onRefreshScan,
                        enabled = !state.isBusy
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.book_management_scan_now_button),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(onClick = {
                        sheetInitialTab = BookImportSettingsTab.Sort
                        showSettingsSheet = true
                    }) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = stringResource(R.string.bookshelf_import_settings_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onBack,
                        enabled = !state.isImporting
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }

                    ImportSplitButton(
                        selectedBookCount = state.selectedUris.size,
                        selectedCategoryCount = state.selectedCategoryIds.size,
                        categories = allCategories,
                        selectedCategoryIds = state.selectedCategoryIds,
                        onToggleCategory = onToggleCategory,
                        onAddCategoryClick = { showCreateCategoryDialog = true },
                        onConfirmImport = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onConfirmImport()
                        },
                        enabled = state.selectedUris.isNotEmpty() && !state.isBusy
                    )
                }
            }
        }
    ) { innerPadding ->
        val isReadyStage = state.stage is ImportWorkspaceStage.Ready
        val isInspection = LocalInspectionMode.current
        val readyEntranceProgress by animateFloatAsState(
            targetValue = if (isReadyStage) 1f else 0f,
            animationSpec = if (isInspection) snap() else MotionTokens.smoothPlacement(),
            label = "ready_entrance_progress"
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isReadyStage) {
                item(key = "_import_from_file_button") {
                    FilePickerButton(
                        onClick = onOpenFilePicker,
                        enabled = !state.isBusy,
                        modifier = readyItemModifier(readyEntranceProgress)
                    )
                }
            }

            when (val stage = state.stage) {
                is ImportWorkspaceStage.Scanning -> {
                    item(key = "_workspace_scanning") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillParentMaxSize()
                                .animateItem(
                                    fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                    placementSpec = MotionTokens.SmoothPlacementIntOffset,
                                    fadeOutSpec = tween(durationMillis = 150)
                                )
                        ) {
                            WorkspaceLoadingIndicator(stage = stage)
                        }
                    }
                }
                is ImportWorkspaceStage.Importing -> {
                    item(key = "_workspace_importing") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillParentMaxSize()
                                .animateItem(
                                    fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                    placementSpec = MotionTokens.SmoothPlacementIntOffset,
                                    fadeOutSpec = tween(durationMillis = 150)
                                )
                        ) {
                            WorkspaceLoadingIndicator(stage = stage)
                        }
                    }
                }
                is ImportWorkspaceStage.NoDirectories -> {
                    item(key = "_no_directories_empty_state") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillParentMaxSize()
                                .animateItem(
                                    fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                    placementSpec = MotionTokens.SmoothPlacementIntOffset,
                                    fadeOutSpec = tween(durationMillis = 120)
                                )
                        ) {
                            ExpressiveEmptyState(
                                title = stringResource(R.string.book_management_scan_dirs_empty),
                                icon = Icons.Default.FolderOff,
                                decoration = EmptyStateDecoration.Stacked,
                                action = {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .width(IntrinsicSize.Max)
                                            .widthIn(min = 160.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                sheetInitialTab = BookImportSettingsTab.Directories
                                                showSettingsSheet = true
                                            },
                                            shape = PillShape,
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.book_management_add_scan_dir),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = onOpenFilePicker,
                                            shape = PillShape,
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.FileOpen,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.bookshelf_import_from_file_title),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                is ImportWorkspaceStage.Empty -> {
                    item(key = "_empty_books_empty_state") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillParentMaxSize()
                                .animateItem(
                                    fadeInSpec = MotionTokens.SmoothPlacementFloat,
                                    placementSpec = MotionTokens.SmoothPlacementIntOffset,
                                    fadeOutSpec = tween(durationMillis = 120)
                                )
                        ) {
                            ExpressiveEmptyState(
                                title = stringResource(R.string.bookshelf_import_scan_none),
                                icon = Icons.Default.Search,
                                decoration = EmptyStateDecoration.Radar,
                                action = {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .width(IntrinsicSize.Max)
                                            .widthIn(min = 160.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                sheetInitialTab = BookImportSettingsTab.Filter
                                                showSettingsSheet = true
                                            },
                                            shape = PillShape,
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Tune,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.bookshelf_import_settings_title),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = onOpenFilePicker,
                                            shape = PillShape,
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.FileOpen,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.bookshelf_import_from_file_title),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
                is ImportWorkspaceStage.Ready -> {
                    when (val layout = stage.layout) {
                        is ImportListLayout.Grouped -> {
                            if (layout.manualBooks.isNotEmpty()) {
                                item(key = "_manual_picked_books_group") {
                                    val isExpanded = "_manual" !in collapsedGroupKeys
                                    ImportFolderGroupCard(
                                        folderName = stringResource(R.string.book_import_files_group),
                                        books = layout.manualBooks,
                                        isFilePath = false,
                                        isExpanded = isExpanded,
                                        onToggleExpand = {
                                            collapsedGroupKeys = if (isExpanded) {
                                                collapsedGroupKeys + "_manual"
                                            } else {
                                                collapsedGroupKeys - "_manual"
                                            }
                                        },
                                        selectedUris = state.selectedUris,
                                        onToggleBook = onToggleBook,
                                        onToggleAllInGroup = onToggleGroup,
                                        modifier = readyItemModifier(readyEntranceProgress)
                                    )
                                }
                            }

                            if (layout.standaloneBooks.isNotEmpty()) {
                                item(key = "_standalone_books_section") {
                                    val sectionModifier = readyItemModifier(readyEntranceProgress)
                                    if (layout.groups.isNotEmpty()) {
                                        val isExpanded = "/" !in collapsedGroupKeys
                                        ImportFolderGroupCard(
                                            folderName = "/",
                                            books = layout.standaloneBooks,
                                            isExpanded = isExpanded,
                                            onToggleExpand = {
                                                collapsedGroupKeys = if (isExpanded) {
                                                    collapsedGroupKeys + "/"
                                                } else {
                                                    collapsedGroupKeys - "/"
                                                }
                                            },
                                            selectedUris = state.selectedUris,
                                            onToggleBook = onToggleBook,
                                            onToggleAllInGroup = onToggleGroup,
                                            modifier = sectionModifier
                                        )
                                    } else {
                                        SegmentedGroup(modifier = sectionModifier.fillMaxWidth()) {
                                            items(layout.standaloneBooks, key = { it.uriString }) { book ->
                                                BookCandidateListItem(
                                                    book = book,
                                                    isChecked = book.uriString in state.selectedUris,
                                                    onToggle = { checked ->
                                                        onToggleBook(book.uriString, checked)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            items(layout.groups, key = { it.directoryName }) { group ->
                                val isExpanded = group.directoryName !in collapsedGroupKeys
                                ImportFolderGroupCard(
                                    folderName = group.directoryName,
                                    books = group.books,
                                    isExpanded = isExpanded,
                                    onToggleExpand = {
                                        collapsedGroupKeys = if (isExpanded) {
                                            collapsedGroupKeys + group.directoryName
                                        } else {
                                            collapsedGroupKeys - group.directoryName
                                        }
                                    },
                                    selectedUris = state.selectedUris,
                                    onToggleBook = onToggleBook,
                                    onToggleAllInGroup = onToggleGroup,
                                    modifier = readyItemModifier(readyEntranceProgress)
                                )
                            }
                        }
                        is ImportListLayout.Flat -> {
                            item(key = "_flat_books_group") {
                                SegmentedGroup(
                                    modifier = readyItemModifier(readyEntranceProgress).fillMaxWidth()
                                ) {
                                    items(layout.books, key = { it.uriString }) { book ->
                                        BookCandidateListItem(
                                            book = book,
                                            isChecked = book.uriString in state.selectedUris,
                                            onToggle = { checked ->
                                                onToggleBook(book.uriString, checked)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateCategoryDialog) {
        CreateCategoryDialog(
            onDismiss = { showCreateCategoryDialog = false },
            onConfirm = { name ->
                onCreateCategory(name) { _ -> }
            }
        )
    }

    if (showSettingsSheet) {
        val sheetContext = LocalContext.current
        val resolvedPersistedUris = remember(sheetContext, mgmtSettings.scanDirectories, persistedUris) {
            if (persistedUris.isNotEmpty()) {
                persistedUris
            } else {
                runCatching {
                    sheetContext.contentResolver.persistedUriPermissions
                        .filter { it.isReadPermission }
                        .map { it.uri.toString() }
                        .toSet()
                }.getOrNull() ?: emptySet()
            }
        }
        BookImportSettingsBottomSheet(
            settings = mgmtSettings,
            initialTab = sheetInitialTab,
            persistedUris = resolvedPersistedUris,
            onImportGroupByDirectoryChange = onUpdateImportGroupByDirectory,
            onImportSortByChange = onUpdateImportSortBy,
            onImportSortOrderChange = onUpdateImportSortOrder,
            onHideImportedBooksChange = onUpdateHideImportedBooks,
            onToggleExtension = onToggleExtension,
            onMinFileSizeKbChange = onMinFileSizeKbChange,
            onRequestAddScanDirectory = onRequestAddScanDirectory,
            onRemoveScanDirectory = onRemoveScanDirectory,
            onRequestAddExcludedDirectory = onRequestAddExcludedDirectory,
            onRemoveExcludedDirectory = onRemoveExcludedDirectory,
            onDismissRequest = { showSettingsSheet = false }
        )
    }
}

private fun LazyItemScope.readyItemModifier(progress: Float): Modifier = Modifier
    .animateItem(
        fadeInSpec = MotionTokens.SmoothPlacementFloat,
        placementSpec = MotionTokens.SmoothPlacementIntOffset,
        fadeOutSpec = tween(durationMillis = 120)
    )
    .graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 24.dp.toPx()
    }

@Composable
private fun FilePickerButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = PillShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        enabled = enabled
    ) {
        Icon(
            imageVector = Icons.Default.FileOpen,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.bookshelf_import_from_file_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkspaceLoadingIndicator(
    stage: ImportWorkspaceStage,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp)
    ) {
        ContainedLoadingIndicator()

        Spacer(modifier = Modifier.height(20.dp))

        val titleText = when (stage) {
            is ImportWorkspaceStage.Scanning -> stringResource(R.string.bookshelf_sync_scanning)
            is ImportWorkspaceStage.Importing -> stringResource(R.string.bookshelf_sync_importing)
            else -> ""
        }

        Text(
            text = titleText,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        val scannedCount = (stage as? ImportWorkspaceStage.Scanning)?.scannedCount ?: 0

        AnimatedVisibility(
            visible = scannedCount > 0,
            enter = fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                scaleIn(
                    initialScale = 0.8f,
                    animationSpec = MotionTokens.bouncyInteractive()
                ),
            exit = fadeOut(animationSpec = MotionTokens.smoothPlacement()) +
                scaleOut(
                    targetScale = 0.8f,
                    animationSpec = MotionTokens.smoothPlacement()
                )
        ) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.bookshelf_sync_scanned_count_prefix),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    NumberTickerText(
                        count = scannedCount,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        label = "workspace_scanning_number_ticker"
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.bookshelf_sync_scanned_count_suffix),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportFolderGroupCard(
    folderName: String,
    books: List<ImportCandidateBook>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    selectedUris: Set<String>,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleAllInGroup: (Set<String>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isFilePath: Boolean = true
) {
    val selectableUris = remember(books) {
        books.filter { !it.isAlreadyInBookshelf }.map { it.uriString }.toSet()
    }
    val selectedCount = remember(selectedUris, selectableUris) {
        selectableUris.count { it in selectedUris }
    }

    val toggleState = when {
        selectableUris.isEmpty() -> ToggleableState.Off
        selectedCount == selectableUris.size -> ToggleableState.On
        selectedCount > 0 -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }

    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "folder_arrow_rotation"
    )

    val morphProgress by animateFloatAsState(
        targetValue = if (isExpanded && books.isNotEmpty()) 0f else 1f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "folder_bottom_corner_morph"
    )

    val defaultShapes = ListItemDefaults.shapes()
    val baseHeaderShapes = remember(defaultShapes) {
        defaultShapes.copy(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = 4.dp,
                bottomEnd = 4.dp
            )
        )
    }

    val slashColor = MaterialTheme.colorScheme.outline
    val titleAnnotated = remember(folderName, isFilePath, slashColor) {
        buildAnnotatedString {
            if (!isFilePath) {
                append(folderName)
            } else if (folderName == "/") {
                withStyle(SpanStyle(color = slashColor, fontWeight = FontWeight.Normal)) {
                    append("/")
                }
            } else {
                append(folderName.trimEnd('/'))
                withStyle(SpanStyle(color = slashColor, fontWeight = FontWeight.Normal)) {
                    append("/")
                }
            }
        }
    }

    val canToggle = selectableUris.isNotEmpty()
    val toggleFolder = {
        onToggleAllInGroup(selectableUris, toggleState != ToggleableState.On)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = modifier.fillMaxWidth()
    ) {
        ExpressiveSegmentedListItem(
            onClick = onToggleExpand,
            onLongClick = if (canToggle) toggleFolder else null,
            shapes = baseHeaderShapes,
            leadingContent = {
                TriStateCheckbox(
                    state = toggleState,
                    onClick = toggleFolder,
                    enabled = canToggle
                )
            },
            content = {
                Text(
                    text = titleAnnotated,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = PillShape,
                        color = when (toggleState) {
                            ToggleableState.On -> MaterialTheme.colorScheme.primaryContainer
                            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.tertiaryContainer
                            ToggleableState.Off -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        contentColor = when (toggleState) {
                            ToggleableState.On -> MaterialTheme.colorScheme.onPrimaryContainer
                            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.onTertiaryContainer
                            ToggleableState.Off -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ) {
                        Text(
                            text = when (toggleState) {
                                ToggleableState.On -> stringResource(R.string.book_import_badge_all, books.size)
                                ToggleableState.Indeterminate -> stringResource(R.string.book_import_badge_selected, selectedCount, books.size)
                                ToggleableState.Off -> stringResource(R.string.book_import_badge_count, books.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }

                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = arrowRotation }
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val bottomRadius = lerp(4.dp.toPx(), 16.dp.toPx(), morphProgress)
                    val topRadius = 16.dp.toPx()
                    shape = RoundedCornerShape(
                        topStart = topRadius,
                        topEnd = topRadius,
                        bottomStart = bottomRadius,
                        bottomEnd = bottomRadius
                    )
                    clip = true
                }
        )

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                books.forEachIndexed { subIndex, book ->
                    BookCandidateListItem(
                        book = book,
                        isChecked = book.uriString in selectedUris,
                        shapes = segmentedListItemShapes(
                            index = subIndex + 1,
                            count = 1 + books.size
                        ),
                        onToggle = { checked ->
                            onToggleBook(book.uriString, checked)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCandidateListItem(
    book: ImportCandidateBook,
    isChecked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = LocalSegmentedListItemShapes.current ?: ListItemDefaults.shapes()
) {
    val isAlreadyExists = book.isAlreadyInBookshelf
    val cleanTitle = remember(book.name) { book.name.substringBeforeLast('.', book.name) }
    val ext = remember(book.name) { book.name.substringAfterLast('.', "").uppercase() }
    val sizeFormatted = remember(book.size) { book.size.formatFileSize() }
    val formattedDate = remember(book.lastModified) {
        if (book.lastModified > 0L) {
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(book.lastModified))
        } else null
    }

    val titleColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val extContainerColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val extContentColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.outline
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val sizeContainerColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val sizeContentColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.outline
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dateColor = if (isAlreadyExists) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.outline
    }

    ExpressiveSegmentedListItem(
        onClick = if (!isAlreadyExists) {
            { onToggle(!isChecked) }
        } else null,
        shapes = shapes,
        leadingContent = {
            Checkbox(
                checked = if (isAlreadyExists) false else isChecked,
                onCheckedChange = if (!isAlreadyExists) onToggle else null,
                enabled = !isAlreadyExists
            )
        },
        supportingContent = null,
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                Text(
                    text = cleanTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = titleColor
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = PillShape,
                        color = extContainerColor
                    ) {
                        Text(
                            text = ext,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = extContentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = PillShape,
                        color = sizeContainerColor
                    ) {
                        Text(
                            text = sizeFormatted,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = sizeContentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (formattedDate != null) {
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = dateColor
                        )
                    }
                }
            }
        },
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun NumberTickerText(
    count: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.SemiBold,
    label: String = "number_ticker"
) {
    AnimatedContent(
        targetState = count,
        contentAlignment = Alignment.Center,
        modifier = modifier,
        transitionSpec = {
            if (targetState > initialState) {
                (slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it } +
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()))
                    .togetherWith(
                        slideOutVertically(animationSpec = MotionTokens.smoothPlacement()) { -it } +
                            fadeOut(animationSpec = MotionTokens.smoothPlacement())
                    )
            } else {
                (slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { -it } +
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()))
                    .togetherWith(
                        slideOutVertically(animationSpec = MotionTokens.smoothPlacement()) { it } +
                            fadeOut(animationSpec = MotionTokens.smoothPlacement())
                    )
            }
        },
        label = label
    ) { value ->
        Text(
            text = "$value",
            style = style,
            fontWeight = fontWeight
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportSplitButton(
    selectedBookCount: Int,
    selectedCategoryCount: Int,
    categories: List<Category>,
    selectedCategoryIds: Set<Long>,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    onConfirmImport: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val arrowRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "split_arrow_rotation"
    )

    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onConfirmImport,
                enabled = enabled
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.book_import_action_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alignByBaseline()
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    NumberTickerText(
                        count = selectedBookCount,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.alignByBaseline(),
                        label = "split_confirm_number_ticker"
                    )
                }
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = menuExpanded,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    menuExpanded = !menuExpanded
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.book_import_category_section),
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                rotationZ = arrowRotation
                                transformOrigin = TransformOrigin.Center
                            }
                    )

                    AnimatedVisibility(
                        visible = selectedCategoryCount > 0,
                        enter = expandHorizontally(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            expandFrom = Alignment.Start
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 120, easing = LinearOutSlowInEasing)
                        ) + scaleIn(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioLowBouncy
                            ),
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        ),
                        exit = shrinkHorizontally(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            shrinkTowards = Alignment.Start
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 90, easing = FastOutLinearInEasing)
                        ) + scaleOut(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        )
                    ) {
                        val pillContainerColor = if (menuExpanded) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                        val pillContentColor = if (menuExpanded) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                        Surface(
                            shape = PillShape,
                            color = pillContainerColor,
                            contentColor = pillContentColor,
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            NumberTickerText(
                                count = selectedCategoryCount,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                label = "category_count_ticker"
                            )
                        }
                    }
                }
            }

            CategorySelectionPopover(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                categories = categories,
                selectedCategoryIds = selectedCategoryIds,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = onAddCategoryClick
            )
        }
    )
}

@Composable
private fun CategorySelectionPopover(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    categories: List<Category>,
    selectedCategoryIds: Set<Long>,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (LocalInspectionMode.current) return

    val expandedStates = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        expandedStates.targetState = expanded
    }

    if (!expandedStates.currentState && !expandedStates.targetState) return

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val transition = rememberTransition(expandedStates, label = "category_popover_transition")

    val scale by transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            } else {
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            }
        },
        label = "popover_scale"
    ) { isExp ->
        if (isExp) 1f else 0.8f
    }

    val alpha by transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                tween(durationMillis = 80, easing = LinearOutSlowInEasing)
            } else {
                tween(durationMillis = 120, easing = FastOutLinearInEasing)
            }
        },
        label = "popover_alpha"
    ) { isExp ->
        if (isExp) 1f else 0f
    }

    Popup(
        alignment = Alignment.BottomEnd,
        offset = IntOffset(x = 0, y = with(density) { (-48).dp.roundToPx() }),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = expanded,
            dismissOnClickOutside = expanded
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = ElevationTokens.Dialog.tonal,
            shadowElevation = ElevationTokens.Dialog.shadow,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f * alpha)
            ),
            modifier = modifier
                .width(260.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                    transformOrigin = TransformOrigin(1f, 1f)
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = stringResource(R.string.book_import_category_section),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(6.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (categories.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.bookshelf_settings_category_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    } else {
                        categories.forEach { category ->
                            val isSelected = category.id in selectedCategoryIds
                            CategoryPopoverItem(
                                categoryName = category.name,
                                isSelected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleCategory(category.id)
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismissRequest()
                            onAddCategoryClick()
                        }
                        .padding(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.bookshelf_category_add),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPopoverItem(
    categoryName: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    } else {
        Color.Transparent
    }
    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        Text(
            text = categoryName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        AnimatedVisibility(
            visible = isSelected,
            enter = scaleIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeIn(),
            exit = scaleOut(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) + fadeOut()
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Preview(name = "Book Import Screen - Ready (Light)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenPreview() {
    AperireTheme {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "轻小说"),
            Category(id = 3L, name = "文学")
        )
        val settings = BookManagementSettings(importGroupByDirectory = true)
        val candidates = listOf(
            ImportCandidateBook(
                uriString = "content://media/external/file/1",
                name = "百年孤独.txt",
                size = 820 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/2",
                name = "银河铁道之夜.epub",
                size = 1024 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/3",
                name = "刀剑神域 01.epub",
                size = 2048 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/4",
                name = "关于我转生变成史莱姆这档事 01.epub",
                size = 3072 * 1024L,
                isAlreadyInBookshelf = true
            )
        )

        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Ready(
                    layout = ImportListLayout.Grouped(
                        standaloneBooks = candidates.take(2),
                        groups = listOf(
                            ImportCandidateGroup(
                                directoryName = "轻小说",
                                books = candidates.drop(2)
                            )
                        )
                    )
                ),
                selectedCategoryIds = setOf(1L),
                selectedUris = setOf("content://media/external/file/1"),
                allCategories = categories,
                mgmtSettings = settings,
                allSelectableBooks = candidates.filter { !it.isAlreadyInBookshelf }
            ),
            allCategories = categories,
            mgmtSettings = settings
        )
    }
}

@Preview(name = "Book Import Screen - Dark", showBackground = true, widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookImportScreenDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "轻小说")
        )
        val settings = BookManagementSettings(importGroupByDirectory = true)
        val candidates = listOf(
            ImportCandidateBook(
                uriString = "content://media/external/file/1",
                name = "百年孤独.txt",
                size = 820 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/3",
                name = "刀剑神域 01.epub",
                size = 2048 * 1024L
            )
        )

        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Ready(
                    layout = ImportListLayout.Grouped(
                        standaloneBooks = candidates.take(1),
                        groups = listOf(
                            ImportCandidateGroup(
                                directoryName = "轻小说",
                                books = candidates.drop(1)
                            )
                        )
                    )
                ),
                selectedCategoryIds = setOf(1L),
                selectedUris = setOf("content://media/external/file/1"),
                allCategories = categories,
                mgmtSettings = settings,
                allSelectableBooks = candidates
            ),
            allCategories = categories,
            mgmtSettings = settings
        )
    }
}

@Preview(name = "Book Import Screen - Scanning", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenScanningPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Scanning(scannedCount = 42),
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}

@Preview(name = "Book Import Screen - No Directories", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenNoDirectoriesPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.NoDirectories,
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}

@Preview(name = "Book Import Screen - Empty", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenEmptyPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Empty,
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}
