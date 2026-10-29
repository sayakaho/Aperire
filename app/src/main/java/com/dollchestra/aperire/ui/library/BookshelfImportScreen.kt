package com.dollchestra.aperire.ui.library

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import com.dollchestra.aperire.ui.components.CreateCategoryDialog
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.LocalSegmentedListItemShapes
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape

/**
 * 书架书籍导入与目录同步全屏工作台界面。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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

    // 监听扫描目录配置流变化（初次进入或从设置页增删目录返回时，自动重新扫描）
    LaunchedEffect(
        mgmtSettings.scanDirectories,
        mgmtSettings.excludedDirectories,
        mgmtSettings.supportedExtensions,
        mgmtSettings.minFileSizeKb
    ) {
        viewModel.prepareImportFromDirectory()
    }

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

    val persistedUris = remember(mgmtSettings.scanDirectories) {
        runCatching {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        }.getOrNull() ?: emptySet()
    }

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

    // 系统文件选择器
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val validFiles = uris.mapNotNull { uri ->
                val info = getFileInfoFromUri(context, uri)
                val ext = info.name.substringAfterLast('.', "").lowercase()
                if (ext == "txt" || ext == "epub") {
                    info
                } else null
            }
            if (validFiles.isNotEmpty()) {
                viewModel.prepareImportFromFiles(items = validFiles)
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    AperireScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
                        onClick = { viewModel.prepareImportFromDirectory() },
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
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.book_import_category_section),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            allCategories.forEach { category ->
                                val isSelected = category.id in selectedCategoryIds
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedCategoryIds = if (isSelected) {
                                            selectedCategoryIds - category.id
                                        } else {
                                            selectedCategoryIds + category.id
                                        }
                                    },
                                    label = { Text(category.name) },
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                                            )
                                        }
                                    } else null,
                                    shapes = FilterChipDefaults.shapes()
                                )
                            }

                            FilterChip(
                                selected = false,
                                onClick = { showCreateCategoryDialog = true },
                                label = { Text(stringResource(R.string.bookshelf_category_add)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                },
                                shapes = FilterChipDefaults.shapes(),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    iconColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onBack,
                                enabled = !isImporting
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                            Button(
                                onClick = {
                                    val toImport = selectableBooks
                                        .filter { it.uriString in selectedUris }
                                        .map { Uri.parse(it.uriString) to it.name }
                                    viewModel.executeConfirmedImport(toImport, selectedCategoryIds.toList()) { _ ->
                                        onBack()
                                    }
                                },
                                enabled = selectedUris.isNotEmpty() && !isImporting,
                                shape = PillShape
                            ) {
                                if (isImporting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = stringResource(R.string.book_import_action_confirm, selectedUris.size)
                                )
                            }
                        }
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
                    onClick = {
                        filePicker.launch(arrayOf("text/plain", "application/epub+zip", "application/octet-stream", "*/*"))
                    },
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
                // 平铺显示模式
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
                viewModel.createCategoryForImport(name) { newCatId ->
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
            onImportGroupByDirectoryChange = viewModel::updateImportGroupByDirectory,
            onImportSortByChange = viewModel::updateImportSortBy,
            onImportSortOrderChange = viewModel::updateImportSortOrder,
            onHideImportedBooksChange = viewModel::updateHideImportedBooks,
            onToggleExtension = viewModel::toggleExtension,
            onMinFileSizeKbChange = viewModel::setMinFileSizeKb,
            onRequestAddScanDirectory = { scanDirLauncher.launch(null) },
            onRemoveScanDirectory = viewModel::removeScanDirectory,
            onRequestAddExcludedDirectory = { excludedDirLauncher.launch(null) },
            onRemoveExcludedDirectory = viewModel::removeExcludedDirectory,
            onDismissRequest = { showSettingsSheet = false }
        )
    }
}

/**
 * 通用目录折叠展开分段卡片组组件
 */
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

    val bottomCornerRadius by animateDpAsState(
        targetValue = if (isExpanded && books.isNotEmpty()) 4.dp else 16.dp,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy
        ),
        label = "folder_bottom_corner_morph"
    )

    val headerShape = remember(bottomCornerRadius) {
        RoundedCornerShape(
            topStart = 16.dp,
            topEnd = 16.dp,
            bottomStart = bottomCornerRadius,
            bottomEnd = bottomCornerRadius
        )
    }
    val defaultShapes = ListItemDefaults.shapes()
    val headerShapes = remember(headerShape, defaultShapes) {
        defaultShapes.copy(shape = headerShape)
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
            shapes = headerShapes,
            leadingContent = null,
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

                    TriStateCheckbox(
                        state = toggleState,
                        onClick = toggleFolder,
                        enabled = canToggle
                    )

                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(arrowRotation)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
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

/**
 * 候选书籍分段列表项
 */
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
        leadingContent = null,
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
        trailingContent = {
            if (isAlreadyExists) {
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
            } else {
                Checkbox(
                    checked = isChecked,
                    onCheckedChange = onToggle,
                    enabled = !isImporting
                )
            }
        },
        modifier = modifier.fillMaxWidth()
    )
}
