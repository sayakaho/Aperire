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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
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
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.LocalSegmentedListItemShapes
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape

/**
 * 书架书籍导入与目录同步全屏工作台界面。
 */
@Composable
fun BookshelfImportScreen(
    viewModel: BookImportViewModel,
    onBack: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val allCategories by viewModel.roomCategories.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()
    val mgmtSettings by viewModel.bookManagementSettings.collectAsState()

    LaunchedEffect(
        mgmtSettings.scanDirectories,
        mgmtSettings.excludedDirectories,
        mgmtSettings.supportedExtensions,
        mgmtSettings.minFileSizeKb
    ) {
        viewModel.prepareImportFromDirectory()
    }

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

    val supportedExtensions = remember(mgmtSettings.supportedExtensions) {
        mgmtSettings.supportedExtensions.map { it.lowercase() }.toSet()
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val validFiles = uris.mapNotNull { uri ->
                val info = getFileInfoFromUri(context, uri)
                val ext = info.name.substringAfterLast('.', "").lowercase()
                if (ext in supportedExtensions) {
                    info
                } else null
            }
            if (validFiles.isNotEmpty()) {
                viewModel.prepareImportFromFiles(items = validFiles)
            }
        }
    }

    val persistedUris = remember(mgmtSettings.scanDirectories) {
        runCatching {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        }.getOrNull() ?: emptySet()
    }

    BookshelfImportContent(
        state = state,
        allCategories = allCategories,
        mgmtSettings = mgmtSettings,
        isImporting = isImporting,
        persistedUris = persistedUris,
        onBack = onBack,
        onRefreshScan = viewModel::prepareImportFromDirectory,
        onOpenFilePicker = {
            filePicker.launch(arrayOf("text/plain", "application/epub+zip", "application/octet-stream", "*/*"))
        },
        onConfirmImport = { books, categoryIds ->
            viewModel.executeConfirmedImport(books, categoryIds) { onBack() }
        },
        onCreateCategory = { name, onCreated ->
            viewModel.createCategoryForImport(name, onCreated)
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

/**
 * 书架书籍导入工作台内容区。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfImportContent(
    state: BookImportUiState,
    allCategories: List<Category>,
    mgmtSettings: BookManagementSettings,
    isImporting: Boolean = false,
    persistedUris: Set<String> = emptySet(),
    onBack: () -> Unit = {},
    onRefreshScan: () -> Unit = {},
    onOpenFilePicker: () -> Unit = {},
    onConfirmImport: (List<Pair<Uri, String>>, List<Long>) -> Unit = { _, _ -> },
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
    onRemoveExcludedDirectory: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val selectableBooks = state.allSelectableBooks

    var selectedUris by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(selectableBooks) {
        val validUris = selectableBooks.map { it.uriString }.toSet()
        val retained = selectedUris.intersect(validUris)
        val newBooks = validUris - selectedUris
        selectedUris = retained + newBooks
    }

    var selectedCategoryIds by remember {
        mutableStateOf(state.initialSelectedCategoryIds)
    }

    LaunchedEffect(state.initialSelectedCategoryIds) {
        if (selectedCategoryIds.isEmpty() && state.initialSelectedCategoryIds.isNotEmpty()) {
            selectedCategoryIds = state.initialSelectedCategoryIds
        }
    }

    val expandedMap = remember { mutableStateMapOf<String, Boolean>() }
    var isManualGroupExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(state.scanStage) {
        val groups = (state.scanStage as? DirectoryScanStage.Ready)?.groups.orEmpty()
        groups.forEach { group ->
            if (group.directoryName !in expandedMap) expandedMap[group.directoryName] = true
        }
        if ("/" !in expandedMap) expandedMap["/"] = true
    }

    var showCreateCategoryDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var sheetInitialTab by remember { mutableStateOf(BookImportSettingsTab.Sort) }

    val bookComparator = remember(mgmtSettings.importSortBy, mgmtSettings.importSortOrder) {
        val fieldComparator: Comparator<ImportCandidateBook> = when (mgmtSettings.importSortBy) {
            ImportSortBy.Name -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            ImportSortBy.Date -> compareBy<ImportCandidateBook> { it.lastModified }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            ImportSortBy.Size -> compareBy<ImportCandidateBook> { it.size }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val directed = if (mgmtSettings.importSortOrder == ImportSortOrder.Descending) {
            fieldComparator.reversed()
        } else {
            fieldComparator
        }
        compareBy<ImportCandidateBook> { it.isAlreadyInBookshelf }.then(directed)
    }

    val filterAndSort: (List<ImportCandidateBook>) -> List<ImportCandidateBook> = remember(mgmtSettings.hideImportedBooks, bookComparator) {
        { books ->
            val filtered = if (mgmtSettings.hideImportedBooks) {
                books.filter { !it.isAlreadyInBookshelf }
            } else {
                books
            }
            filtered.sortedWith(bookComparator)
        }
    }

    val displayManual = remember(state.manualPickedBooks, filterAndSort) {
        filterAndSort(state.manualPickedBooks)
    }

    val readyStage = state.scanStage as? DirectoryScanStage.Ready

    val displayStandalone = remember(readyStage?.standaloneBooks, filterAndSort) {
        readyStage?.standaloneBooks?.let { filterAndSort(it) }.orEmpty()
    }

    val displayGroups = remember(readyStage?.groups, filterAndSort) {
        readyStage?.groups?.mapNotNull { group ->
            val sortedBooks = filterAndSort(group.books)
            if (sortedBooks.isNotEmpty()) group.copy(books = sortedBooks) else null
        }.orEmpty()
    }

    val allFlatBooks = remember(
        state.manualPickedBooks,
        readyStage?.standaloneBooks,
        readyStage?.groups,
        filterAndSort
    ) {
        val raw = state.manualPickedBooks +
            (readyStage?.let { ready ->
                ready.standaloneBooks + ready.groups.flatMap { it.books }
            }.orEmpty())
        filterAndSort(raw)
    }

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
                    val canSelect = !isImporting && !state.isScanning && selectableBooks.isNotEmpty()

                    IconButton(
                        onClick = {
                            selectedUris = selectableBooks.map { it.uriString }.toSet()
                        },
                        enabled = canSelect
                    ) {
                        val isAllSelected = canSelect && selectedUris.size == selectableBooks.size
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
                        onClick = {
                            val allUris = selectableBooks.map { it.uriString }.toSet()
                            selectedUris = allUris - selectedUris
                        },
                        enabled = canSelect
                    ) {
                        Icon(
                            imageVector = Icons.Default.Flip,
                            contentDescription = stringResource(R.string.book_import_invert_selection),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { selectedUris = emptySet() },
                        enabled = canSelect && selectedUris.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Deselect,
                            contentDescription = stringResource(R.string.book_import_select_none),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onRefreshScan,
                        enabled = !isImporting && !state.isScanning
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
            AnimatedVisibility(
                visible = !state.isScanning && state.hasAnyCandidates,
                enter = slideInVertically(
                    animationSpec = MotionTokens.smoothPlacement(),
                    initialOffsetY = { it }
                ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
                exit = slideOutVertically(
                    animationSpec = MotionTokens.smoothPlacement(),
                    targetOffsetY = { it }
                ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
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
                            .padding(horizontal = 16.dp, vertical = 10.dp),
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
                            selectedBookCount = selectedUris.size,
                            selectedCategoryCount = selectedCategoryIds.size,
                            categories = allCategories,
                            selectedCategoryIds = selectedCategoryIds,
                            onToggleCategory = { catId ->
                                selectedCategoryIds = if (catId in selectedCategoryIds) {
                                    selectedCategoryIds - catId
                                } else {
                                    selectedCategoryIds + catId
                                }
                            },
                            onAddCategoryClick = { showCreateCategoryDialog = true },
                            onConfirmImport = {
                                val toImport = selectableBooks
                                    .filter { it.uriString in selectedUris }
                                    .map { Uri.parse(it.uriString) to it.name }
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onConfirmImport(toImport, selectedCategoryIds.toList())
                            },
                            isImporting = isImporting,
                            enabled = selectedUris.isNotEmpty() && !isImporting
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(modifier = Modifier.height(2.dp)) }

            item(key = "_import_from_file_button") {
                OutlinedButton(
                    onClick = onOpenFilePicker,
                    modifier = Modifier.fillMaxWidth(),
                    shape = PillShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    enabled = !isImporting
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

            if (mgmtSettings.importGroupByDirectory) {
                if (displayManual.isNotEmpty()) {
                    item(key = "_manual_picked_books_group") {
                        ImportFolderGroupCard(
                            folderName = stringResource(R.string.book_import_files_group),
                            books = displayManual,
                            isFilePath = false,
                            isExpanded = isManualGroupExpanded,
                            onToggleExpand = { isManualGroupExpanded = !isManualGroupExpanded },
                            selectedUris = selectedUris,
                            onToggleBook = { uri, checked ->
                                selectedUris = if (checked) selectedUris + uri else selectedUris - uri
                            },
                            onToggleAllInGroup = { selectAll ->
                                val selectable = displayManual.filter { !it.isAlreadyInBookshelf }.map { it.uriString }.toSet()
                                selectedUris = if (selectAll) selectedUris + selectable else selectedUris - selectable
                            },
                            isImporting = isImporting
                        )
                    }
                }

                when (val stage = state.scanStage) {
                    is DirectoryScanStage.Scanning -> {
                        item(key = "_scanning_box") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    ContainedLoadingIndicator()
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Text(
                                        text = if (stage.scannedCount > 0) {
                                            stringResource(R.string.bookshelf_sync_scanned_count, stage.scannedCount)
                                        } else {
                                            stringResource(R.string.bookshelf_sync_scanning)
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    is DirectoryScanStage.NoDirectories -> {
                        if (displayManual.isEmpty()) {
                            item(key = "_no_directories_card") {
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceBright,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOff,
                                            contentDescription = null,
                                            modifier = Modifier.size(44.dp),
                                            tint = MaterialTheme.colorScheme.outline
                                        )
                                        Text(
                                            text = stringResource(R.string.bookshelf_import_no_directory_hint),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = {
                                                sheetInitialTab = BookImportSettingsTab.Directories
                                                showSettingsSheet = true
                                            },
                                            shape = PillShape
                                        ) {
                                            Text(stringResource(R.string.bookshelf_import_settings_title))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is DirectoryScanStage.Empty -> {
                        if (displayManual.isEmpty()) {
                            item(key = "_no_files_card") {
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceBright,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.bookshelf_import_scan_none),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is DirectoryScanStage.Ready -> {
                        if (displayStandalone.isEmpty() && displayGroups.isEmpty() && displayManual.isEmpty()) {
                            item(key = "_no_filtered_files_card") {
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceBright,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.bookshelf_import_scan_none),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (displayStandalone.isNotEmpty()) {
                            item(key = "_standalone_books_section") {
                                if (displayGroups.isNotEmpty()) {
                                    ImportFolderGroupCard(
                                        folderName = "/",
                                        books = displayStandalone,
                                        isExpanded = expandedMap["/"] ?: true,
                                        onToggleExpand = {
                                            expandedMap["/"] = !(expandedMap["/"] ?: true)
                                        },
                                        selectedUris = selectedUris,
                                        onToggleBook = { uri, checked ->
                                            selectedUris = if (checked) selectedUris + uri else selectedUris - uri
                                        },
                                        onToggleAllInGroup = { selectAll ->
                                            val selectable = displayStandalone.filter { !it.isAlreadyInBookshelf }.map { it.uriString }.toSet()
                                            selectedUris = if (selectAll) selectedUris + selectable else selectedUris - selectable
                                        },
                                        isImporting = isImporting
                                    )
                                } else {
                                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                        items(displayStandalone, key = { it.uriString }) { book ->
                                            val isChecked = book.uriString in selectedUris
                                            BookCandidateListItem(
                                                book = book,
                                                isChecked = isChecked,
                                                isImporting = isImporting,
                                                onToggle = { checked ->
                                                    selectedUris = if (checked) {
                                                        selectedUris + book.uriString
                                                    } else {
                                                        selectedUris - book.uriString
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(displayGroups, key = { it.directoryName }) { group ->
                            ImportFolderGroupCard(
                                folderName = group.directoryName,
                                books = group.books,
                                isExpanded = expandedMap[group.directoryName] ?: true,
                                onToggleExpand = {
                                    expandedMap[group.directoryName] = !(expandedMap[group.directoryName] ?: true)
                                },
                                selectedUris = selectedUris,
                                onToggleBook = { uri, checked ->
                                    selectedUris = if (checked) selectedUris + uri else selectedUris - uri
                                },
                                onToggleAllInGroup = { selectAll ->
                                    val selectable = group.books.filter { !it.isAlreadyInBookshelf }.map { it.uriString }.toSet()
                                    selectedUris = if (selectAll) selectedUris + selectable else selectedUris - selectable
                                },
                                isImporting = isImporting
                            )
                        }
                    }
                }
            } else {
                when (val stage = state.scanStage) {
                    is DirectoryScanStage.Scanning -> {
                        item(key = "_scanning_box") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    ContainedLoadingIndicator()
                                    Spacer(modifier = Modifier.height(20.dp))
                                    Text(
                                        text = if (stage.scannedCount > 0) {
                                            stringResource(R.string.bookshelf_sync_scanned_count, stage.scannedCount)
                                        } else {
                                            stringResource(R.string.bookshelf_sync_scanning)
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                    is DirectoryScanStage.NoDirectories -> {
                        if (allFlatBooks.isEmpty()) {
                            item(key = "_no_directories_card") {
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceBright,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOff,
                                            contentDescription = null,
                                            modifier = Modifier.size(44.dp),
                                            tint = MaterialTheme.colorScheme.outline
                                        )
                                        Text(
                                            text = stringResource(R.string.bookshelf_import_no_directory_hint),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = {
                                                sheetInitialTab = BookImportSettingsTab.Directories
                                                showSettingsSheet = true
                                            },
                                            shape = PillShape
                                        ) {
                                            Text(stringResource(R.string.bookshelf_import_settings_title))
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "_flat_books_group") {
                                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                    items(allFlatBooks, key = { it.uriString }) { book ->
                                        val isChecked = book.uriString in selectedUris
                                        BookCandidateListItem(
                                            book = book,
                                            isChecked = isChecked,
                                            isImporting = isImporting,
                                            onToggle = { checked ->
                                                selectedUris = if (checked) {
                                                    selectedUris + book.uriString
                                                } else {
                                                    selectedUris - book.uriString
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is DirectoryScanStage.Empty -> {
                        if (allFlatBooks.isEmpty()) {
                            item(key = "_no_files_card") {
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceBright,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.bookshelf_import_scan_none),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            item(key = "_flat_books_group") {
                                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                    items(allFlatBooks, key = { it.uriString }) { book ->
                                        val isChecked = book.uriString in selectedUris
                                        BookCandidateListItem(
                                            book = book,
                                            isChecked = isChecked,
                                            isImporting = isImporting,
                                            onToggle = { checked ->
                                                selectedUris = if (checked) {
                                                    selectedUris + book.uriString
                                                } else {
                                                    selectedUris - book.uriString
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is DirectoryScanStage.Ready -> {
                        if (allFlatBooks.isEmpty()) {
                            item(key = "_no_files_card") {
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceBright,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.bookshelf_import_scan_none),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            item(key = "_flat_books_group") {
                                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                    items(allFlatBooks, key = { it.uriString }) { book ->
                                        val isChecked = book.uriString in selectedUris
                                        BookCandidateListItem(
                                            book = book,
                                            isChecked = isChecked,
                                            isImporting = isImporting,
                                            onToggle = { checked ->
                                                selectedUris = if (checked) {
                                                    selectedUris + book.uriString
                                                } else {
                                                    selectedUris - book.uriString
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showCreateCategoryDialog) {
        CreateCategoryDialog(
            onDismiss = { showCreateCategoryDialog = false },
            onConfirm = { name ->
                onCreateCategory(name) { newCatId ->
                    selectedCategoryIds = selectedCategoryIds + newCatId
                }
            }
        )
    }

    if (showSettingsSheet) {
        BookImportSettingsBottomSheet(
            settings = mgmtSettings,
            initialTab = sheetInitialTab,
            persistedUris = persistedUris,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportFolderGroupCard(
    folderName: String,
    books: List<ImportCandidateBook>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    selectedUris: Set<String>,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleAllInGroup: (Boolean) -> Unit,
    isImporting: Boolean,
    modifier: Modifier = Modifier,
    isFilePath: Boolean = true
) {
    val selectableBooks = remember(books) {
        books.filter { !it.isAlreadyInBookshelf }
    }
    val selectedCount = selectableBooks.count { it.uriString in selectedUris }

    val toggleState = when {
        selectableBooks.isEmpty() -> ToggleableState.Off
        selectedCount == selectableBooks.size -> ToggleableState.On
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

    val canToggle = !isImporting && selectableBooks.isNotEmpty()
    val toggleFolder = {
        onToggleAllInGroup(toggleState != ToggleableState.On)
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
                            text = when {
                                selectableBooks.isEmpty() -> stringResource(
                                    R.string.book_import_badge_count,
                                    books.size
                                )
                                selectedCount == selectableBooks.size -> stringResource(
                                    R.string.book_import_badge_all,
                                    books.size
                                )
                                selectedCount > 0 -> stringResource(
                                    R.string.book_import_badge_selected,
                                    selectedCount,
                                    books.size
                                )
                                else -> stringResource(
                                    R.string.book_import_badge_count,
                                    books.size
                                )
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
                    val isChecked = book.uriString in selectedUris
                    BookCandidateListItem(
                        book = book,
                        isChecked = isChecked,
                        isImporting = isImporting,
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
    isImporting: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = LocalSegmentedListItemShapes.current ?: ListItemDefaults.shapes()
) {
    val isAlreadyExists = book.isAlreadyInBookshelf
    val cleanTitle = remember(book.name) { book.name.substringBeforeLast('.', book.name) }
    val ext = remember(book.name) { book.name.substringAfterLast('.', "").uppercase() }

    ExpressiveSegmentedListItem(
        onClick = if (!isAlreadyExists && !isImporting) {
            { onToggle(!isChecked) }
        } else null,
        shapes = shapes,
        leadingContent = {
            Checkbox(
                checked = if (isAlreadyExists) false else isChecked,
                onCheckedChange = if (!isAlreadyExists && !isImporting) onToggle else null,
                enabled = !isAlreadyExists && !isImporting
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
                    color = if (isAlreadyExists) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = PillShape,
                        color = if (isAlreadyExists) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        }
                    ) {
                        Text(
                            text = ext,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isAlreadyExists) {
                                MaterialTheme.colorScheme.outline
                            } else {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = PillShape,
                        color = if (isAlreadyExists) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    ) {
                        Text(
                            text = book.size.formatFileSize(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (isAlreadyExists) {
                                MaterialTheme.colorScheme.outline
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        },
        trailingContent = if (isAlreadyExists) {
            {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.outline
                ) {
                    Text(
                        text = stringResource(R.string.book_import_already_exists),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        } else null,
        modifier = modifier.fillMaxWidth()
    )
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
    isImporting: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val isTrailingSelected = menuExpanded || selectedCategoryIds.isNotEmpty()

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
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                AnimatedContent(
                    targetState = selectedBookCount,
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        (slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it } +
                            fadeIn(animationSpec = MotionTokens.smoothPlacement()))
                            .togetherWith(
                                slideOutVertically(animationSpec = MotionTokens.smoothPlacement()) { -it } +
                                    fadeOut(animationSpec = MotionTokens.smoothPlacement())
                            )
                    },
                    label = "split_confirm_count"
                ) { count ->
                    Text(
                        text = stringResource(R.string.book_import_action_confirm, count),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = isTrailingSelected,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    menuExpanded = it
                },
                enabled = !isImporting
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (selectedCategoryCount > 0) {
                        Text(
                            text = "+$selectedCategoryCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Category,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.book_import_category_section),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (selectedCategoryIds.isNotEmpty()) {
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Text(
                                text = "${selectedCategoryIds.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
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
                                enabled = expanded,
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
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = expanded) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismissRequest()
                            onAddCategoryClick()
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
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
    enabled: Boolean,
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
    val iconTint = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Category,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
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

@Preview(name = "Bookshelf Import Screen - Ready (Light)", showBackground = true)
@Composable
private fun BookshelfImportScreenPreview() {
    AperireTheme {
        BookshelfImportContent(
            state = BookImportUiState(
                scanStage = DirectoryScanStage.Ready(
                    standaloneBooks = listOf(
                        ImportCandidateBook(
                            uriString = "content://media/external/file/1",
                            name = "百年孤独.txt",
                            size = 820 * 1024L
                        ),
                        ImportCandidateBook(
                            uriString = "content://media/external/file/2",
                            name = "银河铁道之夜.epub",
                            size = 1024 * 1024L
                        )
                    ),
                    groups = listOf(
                        ImportCandidateGroup(
                            directoryName = "轻小说",
                            books = listOf(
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
                        )
                    )
                ),
                manualPickedBooks = emptyList(),
                initialSelectedCategoryIds = setOf(1L)
            ),
            allCategories = listOf(
                Category(id = 1L, name = "科幻"),
                Category(id = 2L, name = "轻小说"),
                Category(id = 3L, name = "文学")
            ),
            mgmtSettings = BookManagementSettings(
                importGroupByDirectory = true
            )
        )
    }
}

@Preview(name = "Bookshelf Import Screen - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookshelfImportScreenDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        BookshelfImportContent(
            state = BookImportUiState(
                scanStage = DirectoryScanStage.Ready(
                    standaloneBooks = listOf(
                        ImportCandidateBook(
                            uriString = "content://media/external/file/1",
                            name = "百年孤独.txt",
                            size = 820 * 1024L
                        )
                    ),
                    groups = listOf(
                        ImportCandidateGroup(
                            directoryName = "轻小说",
                            books = listOf(
                                ImportCandidateBook(
                                    uriString = "content://media/external/file/3",
                                    name = "刀剑神域 01.epub",
                                    size = 2048 * 1024L
                                )
                            )
                        )
                    )
                ),
                manualPickedBooks = emptyList(),
                initialSelectedCategoryIds = setOf(1L)
            ),
            allCategories = listOf(
                Category(id = 1L, name = "科幻"),
                Category(id = 2L, name = "轻小说")
            ),
            mgmtSettings = BookManagementSettings(
                importGroupByDirectory = true
            )
        )
    }
}

@Preview(name = "Bookshelf Import Screen - Scanning", showBackground = true)
@Composable
private fun BookshelfImportScreenScanningPreview() {
    AperireTheme {
        BookshelfImportContent(
            state = BookImportUiState(
                scanStage = DirectoryScanStage.Scanning(scannedCount = 42),
                manualPickedBooks = emptyList()
            ),
            allCategories = emptyList(),
            mgmtSettings = BookManagementSettings()
        )
    }
}
