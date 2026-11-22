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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedListItemShapes
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private val SECTION_GROUP_GAP = 8.dp
private const val STAGE_FADE_OUT_MS = 110

internal sealed interface BookImportModal {
    data object None : BookImportModal
    data class Settings(
        val initialTab: BookImportSettingsTab = BookImportSettingsTab.Sort
    ) : BookImportModal
    data object CreateCategory : BookImportModal
}

private enum class ImportStageKind {
    Scanning,
    Importing,
    NoDirectories,
    Empty,
    Ready
}

private class RetainedStagePayload {
    var scanning: ImportWorkspaceStage.Scanning = ImportWorkspaceStage.Scanning()
    var importing: ImportWorkspaceStage.Importing = ImportWorkspaceStage.Importing()
    var ready: ImportWorkspaceStage.Ready? = null
}

internal fun resolveBookImportModalOnStage(
    current: BookImportModal,
    stage: ImportWorkspaceStage
): BookImportModal = if (stage is ImportWorkspaceStage.Importing) BookImportModal.None else current

internal fun openBookImportModal(
    current: BookImportModal,
    target: BookImportModal,
    stage: ImportWorkspaceStage
): BookImportModal {
    if (stage is ImportWorkspaceStage.Importing) return BookImportModal.None
    if (target == BookImportModal.None) return BookImportModal.None
    return if (current == BookImportModal.None) target else current
}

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
        // Subscribe to the full library only while the category rule preview sheet is actually open.
        bookshelfBooksProvider = { viewModel.bookshelfBooks.collectAsState().value },
        onBack = onBack,
        onRefreshScan = viewModel::refreshScan,
        onOpenFilePicker = {
            filePicker.launch(
                arrayOf(
                    "text/plain",
                    "application/epub+zip",
                    "application/x-mobipocket-ebook",
                    "application/vnd.amazon.ebook",
                    "application/octet-stream",
                    "*/*"
                )
            )
        },
        onSelectAll = viewModel::selectAll,
        onClearSelection = viewModel::clearSelection,
        onToggleBook = viewModel::toggleBook,
        onToggleGroup = viewModel::toggleGroup,
        onToggleCategory = viewModel::toggleCategory,
        onConfirmImport = { viewModel.executeConfirmedImport(onBack) },
        onCreateCategory = { name, autoRule, applyToExistingBooks, onCreated ->
            viewModel.createCategoryForImport(
                name = name,
                autoRule = autoRule,
                applyToExistingBooks = applyToExistingBooks,
                onCreated = onCreated
            )
        },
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportContent(
    state: BookImportUiState,
    modifier: Modifier = Modifier,
    bookshelfBooks: List<Book> = emptyList(),
    bookshelfBooksProvider: @Composable () -> List<Book> = { bookshelfBooks },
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
    onCreateCategory: (String, CategoryAutoRule?, Boolean, (Long) -> Unit) -> Unit = { _, _, _, _ -> },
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
    var activeModal by remember { mutableStateOf<BookImportModal>(BookImportModal.None) }
    val isImporting = state.stage is ImportWorkspaceStage.Importing
    LaunchedEffect(isImporting) {
        if (isImporting) {
            activeModal = BookImportModal.None
        }
    }
    val effectiveModal = resolveBookImportModalOnStage(activeModal, state.stage)

    val retainedPayload = remember { RetainedStagePayload() }
    val stageKind = when (val current = state.stage) {
        is ImportWorkspaceStage.Scanning -> {
            retainedPayload.scanning = current
            ImportStageKind.Scanning
        }
        is ImportWorkspaceStage.Importing -> {
            retainedPayload.importing = current
            ImportStageKind.Importing
        }
        ImportWorkspaceStage.NoDirectories -> ImportStageKind.NoDirectories
        ImportWorkspaceStage.Empty -> ImportStageKind.Empty
        is ImportWorkspaceStage.Ready -> {
            retainedPayload.ready = current
            ImportStageKind.Ready
        }
    }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_import_cd),
        actions = {
            ImportTopBarActions(
                canSelect = !state.isBusy && state.allSelectableBooks.isNotEmpty(),
                isAllSelected = !state.isBusy &&
                    state.allSelectableBooks.isNotEmpty() &&
                    state.selectedUris.size == state.allSelectableBooks.size,
                hasSelection = state.selectedUris.isNotEmpty(),
                isBusy = state.isBusy,
                isImporting = isImporting,
                onSelectAll = onSelectAll,
                onClearSelection = onClearSelection,
                onRefreshScan = onRefreshScan,
                onOpenSettings = {
                    activeModal = openBookImportModal(
                        current = activeModal,
                        target = BookImportModal.Settings(BookImportSettingsTab.Sort),
                        stage = state.stage
                    )
                }
            )
        },
        bottomBar = {
            ImportBottomBar(
                isImporting = isImporting,
                selectedBookCount = state.selectedUris.size,
                selectedCategoryIds = state.selectedCategoryIds,
                categories = allCategories,
                importEnabled = state.selectedUris.isNotEmpty() && !state.isBusy,
                onBack = onBack,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = {
                    activeModal = openBookImportModal(
                        current = activeModal,
                        target = BookImportModal.CreateCategory,
                        stage = state.stage
                    )
                },
                onConfirmImport = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onConfirmImport()
                }
            )
        },
        modifier = modifier,
    ) { contentPadding ->
        AnimatedContent(
            targetState = stageKind,
            transitionSpec = {
                val enter = if (targetState == ImportStageKind.Ready) {
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                        slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it / 20 }
                } else {
                    fadeIn(animationSpec = MotionTokens.smoothPlacement())
                }
                enter.togetherWith(
                    fadeOut(animationSpec = tween(durationMillis = STAGE_FADE_OUT_MS))
                )
            },
            label = "import_stage_transition",
            modifier = Modifier.fillMaxSize()
        ) { targetKind ->
            when (targetKind) {
                ImportStageKind.Scanning -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    ) {
                        WorkspaceLoadingIndicator(
                            stage = (state.stage as? ImportWorkspaceStage.Scanning) ?: retainedPayload.scanning
                        )
                    }
                }
                ImportStageKind.Importing -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    ) {
                        WorkspaceLoadingIndicator(
                            stage = (state.stage as? ImportWorkspaceStage.Importing) ?: retainedPayload.importing
                        )
                    }
                }
                ImportStageKind.NoDirectories -> {
                    ImportEmptyStageContainer(
                        contentPadding = contentPadding,
                        title = stringResource(R.string.book_management_scan_dirs_empty),
                        icon = Icons.Default.FolderOff,
                        decoration = EmptyStateDecoration.Stacked,
                        primaryLabel = stringResource(R.string.book_management_add_scan_dir),
                        primaryIcon = Icons.Default.Add,
                        onPrimaryClick = {
                            activeModal = openBookImportModal(
                                current = activeModal,
                                target = BookImportModal.Settings(BookImportSettingsTab.Directories),
                                stage = state.stage
                            )
                        },
                        onOpenFilePicker = onOpenFilePicker
                    )
                }
                ImportStageKind.Empty -> {
                    ImportEmptyStageContainer(
                        contentPadding = contentPadding,
                        title = stringResource(R.string.bookshelf_import_scan_none),
                        icon = Icons.Default.Search,
                        decoration = EmptyStateDecoration.Radar,
                        primaryLabel = stringResource(R.string.bookshelf_import_settings_title),
                        primaryIcon = Icons.Default.Tune,
                        onPrimaryClick = {
                            activeModal = openBookImportModal(
                                current = activeModal,
                                target = BookImportModal.Settings(BookImportSettingsTab.Filter),
                                stage = state.stage
                            )
                        },
                        onOpenFilePicker = onOpenFilePicker
                    )
                }
                ImportStageKind.Ready -> {
                    val readyStage = (state.stage as? ImportWorkspaceStage.Ready) ?: retainedPayload.ready
                    if (readyStage != null) {
                        ImportCandidateList(
                            layout = readyStage.layout,
                            selectedUris = state.selectedUris,
                            collapsedGroupKeys = collapsedGroupKeys,
                            filePickerEnabled = !state.isBusy,
                            contentPadding = contentPadding,
                            onOpenFilePicker = onOpenFilePicker,
                            onToggleExpandGroup = { key ->
                                collapsedGroupKeys = if (key in collapsedGroupKeys) {
                                    collapsedGroupKeys - key
                                } else {
                                    collapsedGroupKeys + key
                                }
                            },
                            onToggleBook = onToggleBook,
                            onToggleGroup = onToggleGroup
                        )
                    }
                }
            }
        }
    }

    when (val modal = effectiveModal) {
        BookImportModal.None -> Unit
        BookImportModal.CreateCategory -> {
            val modalBooks = bookshelfBooksProvider()
            val existingNames = remember(allCategories) { allCategories.map { it.name }.toSet() }
            CategoryEditorSheet(
                books = modalBooks,
                existingCategoryNames = existingNames,
                onDismissRequest = { activeModal = BookImportModal.None },
                onConfirm = { result ->
                    onCreateCategory(result.name, result.autoRule, result.applyToExistingBooks) { _ -> }
                    activeModal = BookImportModal.None
                }
            )
        }
        is BookImportModal.Settings -> {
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
                initialTab = modal.initialTab,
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
                onDismissRequest = { activeModal = BookImportModal.None }
            )
        }
    }
}

@Composable
private fun ImportTopBarActions(
    canSelect: Boolean,
    isAllSelected: Boolean,
    hasSelection: Boolean,
    isBusy: Boolean,
    isImporting: Boolean,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRefreshScan: () -> Unit,
    onOpenSettings: () -> Unit
) {
    IconButton(
        onClick = onSelectAll,
        enabled = canSelect
    ) {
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
        enabled = canSelect && hasSelection
    ) {
        Icon(
            imageVector = Icons.Default.Deselect,
            contentDescription = stringResource(R.string.book_import_select_none),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    IconButton(
        onClick = onRefreshScan,
        enabled = !isBusy
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = stringResource(R.string.book_management_scan_now_button),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    IconButton(
        onClick = onOpenSettings,
        enabled = !isImporting
    ) {
        Icon(
            imageVector = Icons.Default.Tune,
            contentDescription = stringResource(R.string.bookshelf_import_settings_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ImportBottomBar(
    isImporting: Boolean,
    selectedBookCount: Int,
    selectedCategoryIds: Set<Long>,
    categories: List<Category>,
    importEnabled: Boolean,
    onBack: () -> Unit,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    onConfirmImport: () -> Unit
) {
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
                enabled = !isImporting
            ) {
                Text(stringResource(R.string.action_cancel))
            }

            ImportSplitButton(
                selectedBookCount = selectedBookCount,
                selectedCategoryCount = selectedCategoryIds.size,
                categories = categories,
                selectedCategoryIds = selectedCategoryIds,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = onAddCategoryClick,
                onConfirmImport = onConfirmImport,
                enabled = importEnabled
            )
        }
    }
}

@Composable
private fun ImportEmptyStageContainer(
    contentPadding: PaddingValues,
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    decoration: EmptyStateDecoration,
    primaryLabel: String,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPrimaryClick: () -> Unit,
    onOpenFilePicker: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        ExpressiveEmptyState(
            title = title,
            icon = icon,
            decoration = decoration,
            action = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 160.dp)
                ) {
                    Button(
                        onClick = onPrimaryClick,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = primaryIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = primaryLabel,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportCandidateList(
    layout: ImportListLayout,
    selectedUris: Set<String>,
    collapsedGroupKeys: Set<String>,
    filePickerEnabled: Boolean,
    contentPadding: PaddingValues,
    onOpenFilePicker: () -> Unit,
    onToggleExpandGroup: (String) -> Unit,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleGroup: (Set<String>, Boolean) -> Unit
) {
    val manualGroupLabel = stringResource(R.string.book_import_files_group)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        item(key = "_import_from_file_button", contentType = "file_picker_button") {
            FilePickerButton(
                onClick = onOpenFilePicker,
                enabled = filePickerEnabled,
                modifier = Modifier.padding(bottom = SECTION_GROUP_GAP)
            )
        }

        when (layout) {
            is ImportListLayout.Grouped -> {
                val hasStandaloneSection = layout.standaloneBooks.isNotEmpty()
                val hasFolderGroups = layout.groups.isNotEmpty()

                if (layout.manualBooks.isNotEmpty()) {
                    importFolderSection(
                        sectionKey = "_manual",
                        folderName = manualGroupLabel,
                        books = layout.manualBooks,
                        selectableUris = layout.manualSelectableUris,
                        isFilePath = false,
                        isExpanded = "_manual" !in collapsedGroupKeys,
                        addSectionBottomGap = hasStandaloneSection || hasFolderGroups,
                        selectedUris = selectedUris,
                        onToggleExpand = { onToggleExpandGroup("_manual") },
                        onToggleBook = onToggleBook,
                        onToggleAllInGroup = onToggleGroup
                    )
                }

                if (hasStandaloneSection) {
                    if (hasFolderGroups) {
                        importFolderSection(
                            sectionKey = "/",
                            folderName = "/",
                            books = layout.standaloneBooks,
                            selectableUris = layout.standaloneSelectableUris,
                            isFilePath = true,
                            isExpanded = "/" !in collapsedGroupKeys,
                            addSectionBottomGap = true,
                            selectedUris = selectedUris,
                            onToggleExpand = { onToggleExpandGroup("/") },
                            onToggleBook = onToggleBook,
                            onToggleAllInGroup = onToggleGroup
                        )
                    } else {
                        itemsIndexed(
                            items = layout.standaloneBooks,
                            key = { _, book -> book.uriString },
                            contentType = { _, _ -> "import_candidate_book" }
                        ) { index, book ->
                            BookCandidateListItem(
                                book = book,
                                isChecked = book.uriString in selectedUris,
                                shapes = ListItemDefaults.expressiveSegmentedShapes(
                                    index = index,
                                    count = layout.standaloneBooks.size
                                ),
                                onToggle = { checked -> onToggleBook(book.uriString, checked) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                layout.groups.forEachIndexed { groupIdx, group ->
                    val isLastGroup = groupIdx == layout.groups.lastIndex
                    importFolderSection(
                        sectionKey = group.directoryName,
                        folderName = group.directoryName,
                        books = group.books,
                        selectableUris = group.selectableUris,
                        isFilePath = true,
                        isExpanded = group.directoryName !in collapsedGroupKeys,
                        addSectionBottomGap = !isLastGroup,
                        selectedUris = selectedUris,
                        onToggleExpand = { onToggleExpandGroup(group.directoryName) },
                        onToggleBook = onToggleBook,
                        onToggleAllInGroup = onToggleGroup
                    )
                }
            }
            is ImportListLayout.Flat -> {
                itemsIndexed(
                    items = layout.books,
                    key = { _, book -> book.uriString },
                    contentType = { _, _ -> "import_candidate_book" }
                ) { index, book ->
                    BookCandidateListItem(
                        book = book,
                        isChecked = book.uriString in selectedUris,
                        shapes = ListItemDefaults.expressiveSegmentedShapes(
                            index = index,
                            count = layout.books.size
                        ),
                        onToggle = { checked -> onToggleBook(book.uriString, checked) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.importFolderSection(
    sectionKey: String,
    folderName: String,
    books: List<ImportCandidateBook>,
    selectableUris: Set<String>,
    isFilePath: Boolean,
    isExpanded: Boolean,
    addSectionBottomGap: Boolean,
    selectedUris: Set<String>,
    onToggleExpand: () -> Unit,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleAllInGroup: (Set<String>, Boolean) -> Unit
) {
    item(key = "hdr_$sectionKey", contentType = "import_group_header") {
        val selectedCount = remember(selectedUris, selectableUris) {
            var count = 0
            for (uri in selectableUris) {
                if (uri in selectedUris) count++
            }
            count
        }
        ImportFolderHeaderItem(
            folderName = folderName,
            totalBookCount = books.size,
            selectableCount = selectableUris.size,
            selectedCount = selectedCount,
            isFilePath = isFilePath,
            isExpanded = isExpanded,
            onToggleExpand = onToggleExpand,
            onToggleAll = { selectAll -> onToggleAllInGroup(selectableUris, selectAll) },
            modifier = if (!isExpanded && addSectionBottomGap) {
                Modifier.padding(bottom = SECTION_GROUP_GAP)
            } else {
                Modifier
            }
        )
    }

    if (isExpanded) {
        val totalSectionCount = 1 + books.size
        itemsIndexed(
            items = books,
            key = { _, book -> "${sectionKey}_${book.uriString}" },
            contentType = { _, _ -> "import_candidate_book" }
        ) { subIndex, book ->
            val isLast = subIndex == books.lastIndex
            BookCandidateListItem(
                book = book,
                isChecked = book.uriString in selectedUris,
                shapes = ListItemDefaults.expressiveSegmentedShapes(
                    index = subIndex + 1,
                    count = totalSectionCount
                ),
                onToggle = { checked -> onToggleBook(book.uriString, checked) },
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = MotionTokens.SmoothPlacementFloat,
                        placementSpec = MotionTokens.SmoothPlacementIntOffset,
                        fadeOutSpec = tween(durationMillis = STAGE_FADE_OUT_MS)
                    )
                    .then(
                        if (isLast && addSectionBottomGap) Modifier.padding(bottom = SECTION_GROUP_GAP)
                        else Modifier
                    )
            )
        }
    }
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

        val showCountPill = when (stage) {
            is ImportWorkspaceStage.Scanning -> stage.scannedCount > 0
            is ImportWorkspaceStage.Importing -> stage.totalCount > 0
            else -> false
        }

        AnimatedVisibility(
            visible = showCountPill,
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
                    when (stage) {
                        is ImportWorkspaceStage.Scanning -> {
                            Text(
                                text = stringResource(R.string.bookshelf_sync_scanned_count_prefix),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            NumberTickerText(
                                count = stage.scannedCount,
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
                        is ImportWorkspaceStage.Importing -> {
                            NumberTickerText(
                                count = stage.processedCount,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                label = "workspace_importing_number_ticker"
                            )
                            Text(
                                text = " / ${stage.totalCount}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportFolderHeaderItem(
    folderName: String,
    totalBookCount: Int,
    selectableCount: Int,
    selectedCount: Int,
    isFilePath: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleAll: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val toggleState = when {
        selectableCount == 0 -> ToggleableState.Off
        selectedCount == selectableCount -> ToggleableState.On
        selectedCount > 0 -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }

    val arrowRotationState = animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "folder_arrow_rotation"
    )

    val morphProgressState = animateFloatAsState(
        targetValue = if (isExpanded && totalBookCount > 0) 0f else 1f,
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

    val canToggle = selectableCount > 0
    val toggleFolder = { onToggleAll(toggleState != ToggleableState.On) }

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
                            ToggleableState.On -> stringResource(R.string.book_import_badge_all, totalBookCount)
                            ToggleableState.Indeterminate -> stringResource(R.string.book_import_badge_selected, selectedCount, totalBookCount)
                            ToggleableState.Off -> stringResource(R.string.book_import_badge_count, totalBookCount)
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
                        .graphicsLayer { rotationZ = arrowRotationState.value }
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val bottomRadius = lerp(4.dp.toPx(), 16.dp.toPx(), morphProgressState.value)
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
                    text = book.displayTitle,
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
                            text = book.extension,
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
                            text = book.formattedSize,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = sizeContentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (book.formattedDate != null) {
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = book.formattedDate,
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
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false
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
                Text(
                    text = stringResource(R.string.book_import_action_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(4.dp))
                NumberTickerText(
                    count = selectedBookCount,
                    style = MaterialTheme.typography.labelLarge,
                    label = "split_confirm_number_ticker"
                )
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
    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.book_import_category_section),
        alignment = PopoverAlignment.End,
        width = 260.dp,
        gap = 8.dp,
        maxHeight = 240.dp,
        footer = {
            AperireMenuAction(
                text = stringResource(R.string.bookshelf_category_add),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onAddCategoryClick()
                }
            )
        },
        modifier = modifier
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
                AperireMenuItem(
                    text = category.name,
                    selected = isSelected,
                    onClick = { onToggleCategory(category.id) }
                )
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
