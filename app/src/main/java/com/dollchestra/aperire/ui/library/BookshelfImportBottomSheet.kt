package com.dollchestra.aperire.ui.library

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.SheetShape

/**
 * 书籍导入确认底栏，展示扫描或待导入书籍树状列表与分类绑定。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookshelfImportBottomSheet(
    state: ImportConfirmUiState,
    allCategories: List<Category>,
    isImporting: Boolean,
    onDismissRequest: () -> Unit,
    onImportFromFile: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onCreateCategory: (String, (Long) -> Unit) -> Unit,
    onConfirmImport: (selectedBooks: List<Pair<Uri, String>>, categoryIds: List<Long>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val manualGroupKey = stringResource(R.string.book_import_files_group)
    val hasAnyCandidates = state.manualPickedBooks.isNotEmpty() || state.standaloneBooks.isNotEmpty() || state.groups.isNotEmpty()

    // 收集所有可导入书籍（未在书架中）的初始选中状态（包含手动选择书籍、根级独立书籍与子目录书籍）
    val allSelectableBooks = remember(state.manualPickedBooks, state.standaloneBooks, state.groups) {
        (state.manualPickedBooks + state.standaloneBooks + state.groups.flatMap { it.books })
            .filter { !it.isAlreadyInBookshelf }
    }

    // 已选书籍的 URI 集合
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

    // 已选分类 ID 集合（初始采用传入的 active 目录或空）
    var selectedCategoryIds by remember(state.initialSelectedCategoryIds) {
        mutableStateOf(state.initialSelectedCategoryIds)
    }

    // 目录折叠展开状态映射（默认所有目录与根级分组均展开）
    val expandedMap = remember(state.groups, state.standaloneBooks, state.manualPickedBooks) {
        mutableStateMapOf<String, Boolean>().apply {
            state.groups.forEach { put(it.directoryName, true) }
            put("/", true)
            put(manualGroupKey, true)
        }
    }

    var showCreateCategoryDialog by remember { mutableStateOf(false) }

    // 拦截书籍列表向下的未消费滚动（例如触顶后继续下拉），防止向上传递给 ModalBottomSheet 导致误触发收起
    val listNestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                return if (available.y > 0f) {
                    Offset(x = 0f, y = available.y)
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity {
                return if (available.y > 0f) {
                    Velocity(x = 0f, y = available.y)
                } else {
                    Velocity.Zero
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            // 1. 顶部标题与全选/设置图标控制栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.book_import_confirm_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (state.isScanning) {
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
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!state.isScanning && allSelectableBooks.isNotEmpty()) {
                        // 全选
                        IconButton(
                            onClick = {
                                if (!isImporting && allSelectableBooks.isNotEmpty()) {
                                    allSelectableBooks.forEach { selectedUris[it.uriString] = it.name }
                                }
                            },
                            enabled = !isImporting && allSelectableBooks.isNotEmpty()
                        ) {
                            val isAllSelected = allSelectableBooks.isNotEmpty() && selectedUris.size == allSelectableBooks.size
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

                        // 反选
                        IconButton(
                            onClick = {
                                if (!isImporting && allSelectableBooks.isNotEmpty()) {
                                    allSelectableBooks.forEach { book ->
                                        if (book.uriString in selectedUris) {
                                            selectedUris.remove(book.uriString)
                                        } else {
                                            selectedUris[book.uriString] = book.name
                                        }
                                    }
                                }
                            },
                            enabled = !isImporting && allSelectableBooks.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Flip,
                                contentDescription = stringResource(R.string.book_import_invert_selection),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // 全不选
                        IconButton(
                            onClick = {
                                if (!isImporting && selectedUris.isNotEmpty()) {
                                    selectedUris.clear()
                                }
                            },
                            enabled = !isImporting && selectedUris.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Deselect,
                                contentDescription = stringResource(R.string.book_import_select_none),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 导入设置入口
                    IconButton(
                        onClick = {
                            onDismissRequest()
                            onNavigateToSettings()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = stringResource(R.string.bookshelf_import_settings_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. 中间滚动区域：置顶文件选择 OutlinedButton 与扫描/书籍列表
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .nestedScroll(listNestedScrollConnection),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 置顶从系统文件导入按钮
                item(key = "_import_from_file_button") {
                    OutlinedButton(
                        onClick = onImportFromFile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp),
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

                // 2. 手动从系统文件选择的书籍专属分组（置顶展示）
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
                            isImporting = isImporting,
                            haptic = haptic,
                            customIcon = Icons.Default.FileOpen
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
                                    onClick = {
                                        onDismissRequest()
                                        onNavigateToSettings()
                                    },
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
                    // 根级独立书籍固定置顶展示
                    if (state.standaloneBooks.isNotEmpty()) {
                        item(key = "_standalone_books_section") {
                            val sortedStandaloneBooks = remember(state.standaloneBooks) {
                                state.standaloneBooks.sortedBy { it.isAlreadyInBookshelf }
                            }

                            if (state.groups.isNotEmpty()) {
                                // 既有子目录又有根级独立书籍：包装为名为 "/" 的专属折叠分组
                                ImportFolderGroupCard(
                                    folderName = "/",
                                    books = sortedStandaloneBooks,
                                    isExpanded = expandedMap["/"] ?: true,
                                    onToggleExpand = {
                                        expandedMap["/"] = !(expandedMap["/"] ?: true)
                                    },
                                    selectedUris = selectedUris,
                                    isImporting = isImporting,
                                    haptic = haptic
                                )
                            } else {
                                // 无子目录仅有根级书籍：直接平铺分段列表展示
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    sortedStandaloneBooks.forEachIndexed { index, book ->
                                        val isChecked = book.uriString in selectedUris
                                        BookCandidateListItem(
                                            book = book,
                                            isChecked = isChecked,
                                            isImporting = isImporting,
                                            shapes = segmentedListItemShapes(
                                                index = index,
                                                count = sortedStandaloneBooks.size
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

                    // 子目录分组紧随其后 (呈现为可折叠卡片)
                    items(state.groups, key = { it.directoryName }) { group ->
                        ImportFolderGroupCard(
                            folderName = group.directoryName,
                            books = group.books,
                            isExpanded = expandedMap[group.directoryName] ?: true,
                            onToggleExpand = {
                                expandedMap[group.directoryName] = !(expandedMap[group.directoryName] ?: true)
                            },
                            selectedUris = selectedUris,
                            isImporting = isImporting,
                            haptic = haptic
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. 紧凑单行横向分类选择区 (带 Corner Morphing 特性与快捷添加)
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
                        Icon(
                            imageVector = Icons.Default.Category,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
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

                    // 快捷新建分类 Chip（样式与基准完全对齐 FilterChip）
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

                Spacer(modifier = Modifier.height(10.dp))
            }

            // 4. 操作确认栏 (取消在左，确认导入在右)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismissRequest,
                    enabled = !isImporting
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val toImport = selectedUris.map { (uriStr, name) -> Uri.parse(uriStr) to name }
                        onConfirmImport(toImport, selectedCategoryIds.toList())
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
                        val trimmed = newCatName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateCategory(trimmed) { newCatId ->
                                selectedCategoryIds = selectedCategoryIds + newCatId
                            }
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
    haptic: HapticFeedback,
    modifier: Modifier = Modifier,
    customIcon: ImageVector? = null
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

    val totalItemCount = if (isExpanded) 1 + sortedBooks.size else 1
    val headerShapes = segmentedListItemShapes(index = 0, count = totalItemCount)

    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "folder_arrow_rotation"
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = modifier.fillMaxWidth()
    ) {
        // 目录 Header 项 (SegmentedListItem)
        SegmentedListItem(
            onClick = onToggleExpand,
            onLongClick = {
                if (!isImporting && selectableBooks.isNotEmpty()) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (toggleState == ToggleableState.On) {
                        selectableBooks.forEach { selectedUris.remove(it.uriString) }
                    } else {
                        selectableBooks.forEach { selectedUris[it.uriString] = it.name }
                    }
                }
            },
            shapes = headerShapes,
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceBright
            ),
            leadingContent = {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = customIcon ?: if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            content = {
                Text(
                    text = folderName,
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
                    // 1. 数量与已选状态 PillBadge (自适应语义着色)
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

                    // 2. 三态全选勾选框
                    TriStateCheckbox(
                        state = toggleState,
                        onClick = {
                            if (toggleState == ToggleableState.On) {
                                selectableBooks.forEach { selectedUris.remove(it.uriString) }
                            } else {
                                selectableBooks.forEach { selectedUris[it.uriString] = it.name }
                            }
                        },
                        enabled = selectableBooks.isNotEmpty() && !isImporting
                    )

                    // 3. 展开折叠 180° 弹簧旋转箭头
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

        // 展开书籍子项 (AnimatedVisibility 配合动态圆角闭合，已在书架的书籍沉底展示)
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
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookCandidateListItem(
    book: ImportCandidateBook,
    isChecked: Boolean,
    isImporting: Boolean,
    shapes: ListItemShapes,
    onToggle: (Boolean) -> Unit
) {
    val isAlreadyExists = book.isAlreadyInBookshelf
    val ext = book.name.substringAfterLast('.', "").uppercase()

    SegmentedListItem(
        onClick = {
            if (!isAlreadyExists && !isImporting) {
                onToggle(!isChecked)
            }
        },
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceBright,
            contentColor = MaterialTheme.colorScheme.onSurface,
            trailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        leadingContent = null,
        content = {
            Text(
                text = book.name,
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
        },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (ext.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isAlreadyExists) {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Text(
                            text = ext,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isAlreadyExists) {
                                MaterialTheme.colorScheme.outline
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                if (book.size > 0L) {
                    Text(
                        text = book.size.formatFileSize(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isAlreadyExists) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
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
                    onCheckedChange = { checked ->
                        if (!isImporting) {
                            onToggle(checked)
                        }
                    },
                    enabled = !isImporting
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
