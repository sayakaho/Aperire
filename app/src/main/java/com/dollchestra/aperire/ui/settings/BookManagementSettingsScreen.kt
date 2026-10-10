package com.dollchestra.aperire.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookFormat
import com.dollchestra.aperire.domain.model.FileSizeOption
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedDropdownItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.theme.PillShape
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 书籍管理设置页面
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookManagementSettingsScreen(
    viewModel: BookManagementSettingsViewModel,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    val scanTriggeredMsg = stringResource(R.string.book_management_scan_triggered)
    val scanResultTemplate = stringResource(R.string.bookshelf_import_scan_result)
    val scanNoneMsg = stringResource(R.string.bookshelf_import_scan_none)
    val permissionRevokedMsg = stringResource(R.string.bookshelf_import_permission_revoked)
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        viewModel.scanMessageEvent.collect { event ->
            if (event.startsWith("SCAN_COMPLETED:")) {
                val count = event.substringAfter("SCAN_COMPLETED:").toIntOrNull() ?: 0
                val msg = if (count > 0) {
                    scanResultTemplate.format(count)
                } else {
                    scanNoneMsg
                }
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(msg)
            } else if (event.startsWith("SCAN_PERMISSION_REVOKED")) {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(permissionRevokedMsg)
            }
        }
    }

    val context = LocalContext.current

    // SAF 目录选择器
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
            } catch (e: SecurityException) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(permissionRevokedMsg)
                }
            }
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
            } catch (_: SecurityException) {
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.book_management_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.book_management_back)
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // ================= 1. 扫描目录区块 =================
            item {
                SectionHeader(title = stringResource(R.string.book_management_section_scan_dirs))

                val persistedUris = remember(settings.scanDirectories) {
                    runCatching {
                        context.contentResolver.persistedUriPermissions
                            .filter { it.isReadPermission }
                            .map { it.uri.toString() }
                            .toSet()
                    }.getOrNull() ?: emptySet()
                }

                DirectoryListSection(
                    directories = settings.scanDirectories,
                    isExcluded = false,
                    emptyHint = stringResource(R.string.book_management_scan_dirs_empty),
                    addBtnLabel = stringResource(R.string.book_management_add_scan_dir),
                    persistedUris = persistedUris,
                    onAddClick = { scanDirLauncher.launch(null) },
                    onRemoveClick = { viewModel.removeScanDirectory(it) }
                )
            }

            // ================= 2. 排除目录区块 =================
            item {
                SectionHeader(title = stringResource(R.string.book_management_section_excluded_dirs))

                DirectoryListSection(
                    directories = settings.excludedDirectories,
                    isExcluded = true,
                    emptyHint = stringResource(R.string.book_management_excluded_dirs_empty),
                    addBtnLabel = stringResource(R.string.book_management_add_excluded_dir),
                    onAddClick = { excludedDirLauncher.launch(null) },
                    onRemoveClick = { viewModel.removeExcludedDirectory(it) }
                )
            }

            // ================= 3. 文件过滤区块 =================
            item {
                SectionHeader(title = stringResource(R.string.book_management_section_filters))

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // 3.1 扩展名自适应等宽网格 (带 MD3E Corner Morphing)
                    Text(
                        text = stringResource(R.string.book_management_extensions_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                    )

                    AdaptiveExtensionGrid(
                        supportedExtensions = settings.supportedExtensions,
                        onToggleExtension = { viewModel.toggleExtension(it) }
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // 3.2 最小文件大小过滤 (通过轻量右侧锚定 DropdownMenu 弹出菜单选择)
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        item {
                            SegmentedDropdownItem(
                                title = stringResource(R.string.book_management_min_size_title),
                                subtitle = stringResource(R.string.book_management_min_size_desc),
                                icon = Icons.Default.FilterAlt,
                                selectedValue = settings.minFileSizeKb,
                                options = FileSizeOption.PRESETS.map { it.sizeKb },
                                onOptionSelected = { viewModel.setMinFileSizeKb(it) },
                                labelProvider = { formatFileSizeLabel(it) }
                            )
                        }
                    }
                }
            }

            // ================= 4. 扫描控制区块 =================
            item {
                SectionHeader(title = stringResource(R.string.book_management_section_scan_controls))

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // 4.1 启动与导入开关设置
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        item {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.book_management_auto_scan_title),
                                subtitle = stringResource(R.string.book_management_auto_scan_desc),
                                icon = Icons.Default.Sync,
                                checked = settings.autoScanOnLaunch,
                                onCheckedChange = { viewModel.setAutoScanOnLaunch(it) }
                            )
                        }
                        item {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.book_management_single_file_direct_import_title),
                                subtitle = stringResource(R.string.book_management_single_file_direct_import_desc),
                                icon = Icons.AutoMirrored.Filled.MenuBook,
                                checked = settings.singleFileDirectImport,
                                onCheckedChange = { viewModel.setSingleFileDirectImport(it) }
                            )
                        }
                    }

                    // 4.2 立即全量扫描主操作卡片
                    ScanNowActionCard(
                        lastScanTimestamp = settings.lastScanTimestamp,
                        isScanning = isScanning,
                        onScanClick = {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(scanTriggeredMsg)
                            }
                            viewModel.triggerScanNow()
                        }
                    )
                }
            }
        }
    }
}


/**
 * 目录列表组件（包含平铺条目与添加按钮）
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DirectoryListSection(
    directories: List<String>,
    isExcluded: Boolean,
    emptyHint: String,
    addBtnLabel: String,
    persistedUris: Set<String> = emptySet(),
    onAddClick: () -> Unit,
    onRemoveClick: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (directories.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = directories,
                    key = { it }
                ) { path ->
                    val isRevoked = !isExcluded && path !in persistedUris
                    ExpressiveSegmentedListItem(
                        onClick = {
                            if (isRevoked) {
                                onAddClick()
                            }
                        },
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = if (isExcluded || isRevoked) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isExcluded || isRevoked) Icons.Default.FolderOff else Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = if (isExcluded || isRevoked) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        content = {
                            Text(
                                text = formatDisplayPath(path),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingContent = if (isRevoked) {
                            {
                                Text(
                                    text = stringResource(R.string.book_management_dir_permission_revoked),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        } else null,
                        trailingContent = {
                            IconButton(onClick = { onRemoveClick(path) }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.book_management_remove_dir),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onAddClick,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = addBtnLabel)
        }
    }
}

/**
 * 自适应扩展名等宽网格 (占 100% 宽度，带 MD3E Corner Morphing)
 * 竖屏手机（< 600dp）自适应为 2 列；大屏/横屏自适应为 3~4 列
 */
@Composable
private fun AdaptiveExtensionGrid(
    supportedExtensions: Set<String>,
    onToggleExtension: (String) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth < 600.dp -> 2
            maxWidth < 840.dp -> 3
            else -> 4
        }
        val formats = BookFormat.entries
        val chunkedFormats = formats.chunked(columns)

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            chunkedFormats.forEach { rowItems ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowItems.forEach { format ->
                        val isSelected = supportedExtensions.contains(format.extension)
                        Box(modifier = Modifier.weight(1f)) {
                            FilterChip(
                                selected = isSelected,
                                onClick = { onToggleExtension(format.extension) },
                                label = {
                                    Text(
                                        text = format.displayName,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                shapes = FilterChipDefaults.shapes(),
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (rowItems.size < columns) {
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * 立即扫描卡片
 */
@Composable
private fun ScanNowActionCard(
    lastScanTimestamp: Long,
    isScanning: Boolean,
    onScanClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                val lastScanText = if (lastScanTimestamp <= 0L) {
                    stringResource(R.string.book_management_last_scan_never)
                } else {
                    stringResource(
                        R.string.book_management_last_scan_prefix,
                        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(lastScanTimestamp))
                    )
                }
                Text(
                    text = lastScanText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FilledTonalButton(
                onClick = onScanClick,
                enabled = !isScanning,
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = stringResource(R.string.book_management_scan_now_button),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * 格式化文件大小标签
 */
@Composable
private fun formatFileSizeLabel(sizeKb: Int): String {
    return when {
        sizeKb <= 0 -> stringResource(R.string.book_management_size_unlimited)
        sizeKb >= 1024 -> stringResource(R.string.book_management_size_mb, sizeKb / 1024)
        else -> stringResource(R.string.book_management_size_kb, sizeKb)
    }
}

/**
 * 解码并格式化 SAF URI 显示路径
 */
private fun formatDisplayPath(uriOrPath: String): String {
    return runCatching {
        val decoded = URLDecoder.decode(uriOrPath, "UTF-8")
        when {
            decoded.contains("primary:") -> {
                decoded.substringAfter("primary:")
            }
            decoded.contains("document/") -> {
                decoded.substringAfter("document/")
            }
            decoded.contains("tree/") -> {
                decoded.substringAfter("tree/")
            }
            else -> decoded
        }
    }.getOrDefault(uriOrPath)
}
