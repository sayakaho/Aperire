package com.dollchestra.aperire.ui.library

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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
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
    viewModel: BookshelfViewModel,
    onBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenBook: (bookId: Long, chapterIndex: Int, isOpeningAsCover: Boolean) -> Unit
) {
    val context = LocalContext.current
    val importConfirmState by viewModel.importConfirmState.collectAsState()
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

    val state = importConfirmState ?: ImportConfirmUiState(isScanning = true)
    val manualGroupKey = stringResource(R.string.book_import_files_group)
    val hasAnyCandidates = state.manualPickedBooks.isNotEmpty() || state.standaloneBooks.isNotEmpty() || state.groups.isNotEmpty()

    // 收集所有可导入书籍（未在书架中）
    val allSelectableBooks = remember(state.manualPickedBooks, state.standaloneBooks, state.groups) {
        (state.manualPickedBooks + state.standaloneBooks + state.groups.flatMap { it.books })
            .filter { !it.isAlreadyInBookshelf }
    }

    val selectedUris = remember {
        mutableStateMapOf<String, String>()
    }

    // 响应候选书籍列表更新，新加入且未在书架中的书籍自动加入选中
    LaunchedEffect(state.manualPickedBooks, state.standaloneBooks, state.groups) {
        allSelectableBooks.forEach { book ->
            if (book.uriString !in selectedUris) {
                selectedUris[book.uriString] = book.name
            }
        }
    }

    var selectedCategoryIds by remember(state.initialSelectedCategoryIds) {
        mutableStateOf(state.initialSelectedCategoryIds)
    }

    val expandedMap = remember(state.groups, state.standaloneBooks, state.manualPickedBooks) {
        mutableStateMapOf<String, Boolean>().apply {
            state.groups.forEach { put(it.directoryName, true) }
            put("/", true)
            put(manualGroupKey, true)
        }
    }

    var showCreateCategoryDialog by remember { mutableStateOf(false) }

    // 系统文件选择器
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
                viewModel.prepareImportFromFiles(
                    items = validFiles,
                    defaultGroupTitle = "",
                    onSingleFileFastTrack = { newBookId ->
                        onBack()
                        onOpenBook(newBookId, 0, true)
                    }
                )
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val subtitleText = if (state.isScanning) {
        if (state.scannedCount > 0) {
            stringResource(R.string.bookshelf_sync_scanned_count, state.scannedCount)
        } else {
            stringResource(R.string.bookshelf_sync_scanning)
        }
    } else if (state.hasNoDirectories && state.manualPickedBooks.isEmpty()) {
        stringResource(R.string.bookshelf_import_no_directory_hint)
    } else if (!hasAnyCandidates) {
        stringResource(R.string.bookshelf_import_scan_none)
    } else {
        stringResource(
            R.string.book_import_selected_count,
            selectedUris.size,
            allSelectableBooks.size
        )
    }

    AperireScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.book_import_confirm_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                onBack = onBack,
                actions = {
                    if (!state.isScanning && allSelectableBooks.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                allSelectableBooks.forEach { selectedUris[it.uriString] = it.name }
                            },
                            enabled = !isImporting
                        ) {
                            val isAllSelected = selectedUris.size == allSelectableBooks.size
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
                                allSelectableBooks.forEach { book ->
                                    if (book.uriString in selectedUris) {
                                        selectedUris.remove(book.uriString)
                                    } else {
                                        selectedUris[book.uriString] = book.name
                                    }
                                }
                            },
                            enabled = !isImporting
                        ) {
                            Icon(
                                imageVector = Icons.Default.Flip,
                                contentDescription = stringResource(R.string.book_import_invert_selection),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { selectedUris.clear() },
                            enabled = !isImporting && selectedUris.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Deselect,
                                contentDescription = stringResource(R.string.book_import_select_none),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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

                    IconButton(onClick = onNavigateToSettings) {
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (!state.isScanning && hasAnyCandidates) {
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
                    }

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
                                val toImport = selectedUris.map { (uriStr, name) -> Uri.parse(uriStr) to name }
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

            if (state.manualPickedBooks.isNotEmpty()) {
                item(key = "_manual_picked_books_group") {
                    ImportFolderGroupCard(
                        folderName = manualGroupKey,
                        books = state.manualPickedBooks,
                        isExpanded = expandedMap[manualGroupKey] ?: true,
                        onToggleExpand = {
                            expandedMap[manualGroupKey] = !(expandedMap[manualGroupKey] ?: true)
                        },
                        selectedUris = selectedUris,
                        isImporting = isImporting
                    )
                }
            }

            if (state.isScanning) {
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
                                text = if (state.scannedCount > 0) {
                                    stringResource(R.string.bookshelf_sync_scanned_count, state.scannedCount)
                                } else {
                                    stringResource(R.string.bookshelf_sync_scanning)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else if (state.hasNoDirectories && state.manualPickedBooks.isEmpty()) {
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
                                onClick = onNavigateToSettings,
                                shape = PillShape
                            ) {
                                Text(stringResource(R.string.bookshelf_import_settings_title))
                            }
                        }
                    }
                }
            } else if (!hasAnyCandidates) {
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
                if (state.standaloneBooks.isNotEmpty()) {
                    item(key = "_standalone_books_section") {
                        val sortedStandaloneBooks = remember(state.standaloneBooks) {
                            state.standaloneBooks.sortedBy { it.isAlreadyInBookshelf }
                        }

                        if (state.groups.isNotEmpty()) {
                            ImportFolderGroupCard(
                                folderName = "/",
                                books = sortedStandaloneBooks,
                                isExpanded = expandedMap["/"] ?: true,
                                onToggleExpand = {
                                    expandedMap["/"] = !(expandedMap["/"] ?: true)
                                },
                                selectedUris = selectedUris,
                                isImporting = isImporting
                            )
                        } else {
                            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                items(sortedStandaloneBooks, key = { it.uriString }) { book ->
                                    val isChecked = book.uriString in selectedUris
                                    BookCandidateListItem(
                                        book = book,
                                        isChecked = isChecked,
                                        isImporting = isImporting,
                                        onToggle = { checked ->
                                            if (checked) {
                                                selectedUris[book.uriString] = book.name
                                            } else {
                                                selectedUris.remove(book.uriString)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                items(state.groups, key = { it.directoryName }) { group ->
                    ImportFolderGroupCard(
                        folderName = group.directoryName,
                        books = group.books,
                        isExpanded = expandedMap[group.directoryName] ?: true,
                        onToggleExpand = {
                            expandedMap[group.directoryName] = !(expandedMap[group.directoryName] ?: true)
                        },
                        selectedUris = selectedUris,
                        isImporting = isImporting
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showCreateCategoryDialog) {
        var newCatName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateCategoryDialog = false },
            title = { Text(stringResource(R.string.bookshelf_add_category_title)) },
            text = {
                OutlinedTextField(
                    value = newCatName,
                    onValueChange = { newCatName = it },
                    label = { Text(stringResource(R.string.bookshelf_add_category_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createCategoryForImport(newCatName.trim()) { newCatId ->
                            selectedCategoryIds = selectedCategoryIds + newCatId
                        }
                        showCreateCategoryDialog = false
                    },
                    enabled = newCatName.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateCategoryDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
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
    selectedUris: SnapshotStateMap<String, String>,
    isImporting: Boolean,
    modifier: Modifier = Modifier
) {
    val sortedBooks = remember(books) {
        books.sortedBy { it.isAlreadyInBookshelf }
    }
    val selectableBooks = remember(sortedBooks) {
        sortedBooks.filter { !it.isAlreadyInBookshelf }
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

    // 底部圆角半径平滑插值（折叠 16dp -> 展开 4dp），消除圆角突变并与子项展开动效同步
    val bottomCornerRadius by animateDpAsState(
        targetValue = if (isExpanded) 4.dp else 16.dp,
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

    val manualGroupKey = stringResource(R.string.book_import_files_group)
    val slashColor = MaterialTheme.colorScheme.outline
    val titleAnnotated = remember(folderName, manualGroupKey, slashColor) {
        buildAnnotatedString {
            if (folderName == manualGroupKey) {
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
        if (toggleState == ToggleableState.On) {
            selectableBooks.forEach { selectedUris.remove(it.uriString) }
        } else {
            selectableBooks.forEach { selectedUris[it.uriString] = it.name }
        }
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
                                    sortedBooks.size
                                )
                                selectedCount == selectableBooks.size -> stringResource(
                                    R.string.book_import_badge_all,
                                    sortedBooks.size
                                )
                                selectedCount > 0 -> stringResource(
                                    R.string.book_import_badge_selected,
                                    selectedCount,
                                    sortedBooks.size
                                )
                                else -> stringResource(
                                    R.string.book_import_badge_count,
                                    sortedBooks.size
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
                sortedBooks.forEachIndexed { subIndex, book ->
                    val isChecked = book.uriString in selectedUris
                    BookCandidateListItem(
                        book = book,
                        isChecked = isChecked,
                        isImporting = isImporting,
                        shapes = segmentedListItemShapes(
                            index = subIndex + 1,
                            count = 1 + sortedBooks.size
                        ),
                        onToggle = { checked ->
                            if (checked) {
                                selectedUris[book.uriString] = book.name
                            } else {
                                selectedUris.remove(book.uriString)
                            }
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
