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
import com.dollchestra.aperire.ui.designsystem.kit.AperireLargeTitle
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.FileSizeOption
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.components.import.BookFormatFilterGrid
import com.dollchestra.aperire.ui.components.import.DirectoryListSection
import com.dollchestra.aperire.ui.components.import.formatFileSizeLabel
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

sealed interface BookManagementAction {
    data object RequestAddScanDirectory : BookManagementAction
    data class RemoveScanDirectory(val path: String) : BookManagementAction
    data object RequestAddExcludedDirectory : BookManagementAction
    data class RemoveExcludedDirectory(val path: String) : BookManagementAction
    data class ToggleExtension(val extension: String) : BookManagementAction
    data class SetMinFileSizeKb(val sizeKb: Int) : BookManagementAction
    data class ToggleAutoScanOnLaunch(val enabled: Boolean) : BookManagementAction
    data class ToggleSingleFileDirectImport(val enabled: Boolean) : BookManagementAction
    data object TriggerScanNow : BookManagementAction
    data object NavigateBack : BookManagementAction
}

/**
 * 书籍扫描与本地存储管理设置页面。
 */
@Composable
fun BookManagementSettingsScreen(
    viewModel: BookManagementSettingsViewModel,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val scanTriggeredMsg = stringResource(R.string.book_management_scan_triggered)
    val scanResultTemplate = stringResource(R.string.bookshelf_import_scan_result)
    val scanNoneMsg = stringResource(R.string.bookshelf_import_scan_none)
    val permissionRevokedMsg = stringResource(R.string.bookshelf_import_permission_revoked)
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.scanEvent.collect { event ->
            when (event) {
                is DirectoryScanEvent.Completed -> {
                    val msg = if (event.count > 0) scanResultTemplate.format(event.count) else scanNoneMsg
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
                DirectoryScanEvent.PermissionRevoked -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(permissionRevokedMsg)
                }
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

    BookManagementSettingsContent(
        settings = settings,
        isScanning = isScanning,
        onAction = { action ->
            when (action) {
                BookManagementAction.NavigateBack -> onBack()
                BookManagementAction.RequestAddScanDirectory -> scanDirLauncher.launch(null)
                is BookManagementAction.RemoveScanDirectory -> viewModel.removeScanDirectory(action.path)
                BookManagementAction.RequestAddExcludedDirectory -> excludedDirLauncher.launch(null)
                is BookManagementAction.RemoveExcludedDirectory -> viewModel.removeExcludedDirectory(action.path)
                is BookManagementAction.ToggleExtension -> viewModel.toggleExtension(action.extension)
                is BookManagementAction.SetMinFileSizeKb -> viewModel.setMinFileSizeKb(action.sizeKb)
                is BookManagementAction.ToggleAutoScanOnLaunch -> viewModel.setAutoScanOnLaunch(action.enabled)
                is BookManagementAction.ToggleSingleFileDirectImport -> viewModel.setSingleFileDirectImport(action.enabled)
                BookManagementAction.TriggerScanNow -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(scanTriggeredMsg)
                    }
                    viewModel.triggerScanNow()
                }
            }
        },
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookManagementSettingsContent(
    settings: BookManagementSettings,
    isScanning: Boolean,
    onAction: (BookManagementAction) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    AperireScaffold(
        title = stringResource(R.string.book_management_title),
        collapsingTitle = true,
        onBack = { onAction(BookManagementAction.NavigateBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "book_management_large_title") {
                AperireLargeTitle(title = stringResource(R.string.book_management_title))
            }

            // ================= 1. 扫描目录区块 =================
            item(key = "scan_dirs_section") {
                Column(modifier = Modifier.padding(bottom = 14.dp)) {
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
                        onAddClick = { onAction(BookManagementAction.RequestAddScanDirectory) },
                        onRemoveClick = { onAction(BookManagementAction.RemoveScanDirectory(it)) }
                    )
                }
            }

            // ================= 2. 排除目录区块 =================
            item(key = "excluded_dirs_section") {
                Column(modifier = Modifier.padding(bottom = 14.dp)) {
                    SectionHeader(title = stringResource(R.string.book_management_section_excluded_dirs))

                    DirectoryListSection(
                        directories = settings.excludedDirectories,
                        isExcluded = true,
                        emptyHint = stringResource(R.string.book_management_excluded_dirs_empty),
                        addBtnLabel = stringResource(R.string.book_management_add_excluded_dir),
                        onAddClick = { onAction(BookManagementAction.RequestAddExcludedDirectory) },
                        onRemoveClick = { onAction(BookManagementAction.RemoveExcludedDirectory(it)) }
                    )
                }
            }

            // ================= 3. 文件过滤区块 =================
            item(key = "filters_grid_section") {
                SectionHeader(title = stringResource(R.string.book_management_section_filters))

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.book_management_extensions_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                    )

                    BookFormatFilterGrid(
                        supportedExtensions = settings.supportedExtensions,
                        onToggleExtension = { onAction(BookManagementAction.ToggleExtension(it)) }
                    )
                }
            }

            segmentedGroup(
                keyPrefix = "book_management_min_size",
                bottomSpacing = 14.dp,
            ) {
                item(key = "min_size") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.book_management_min_size_title),
                        subtitle = stringResource(R.string.book_management_min_size_desc),
                        icon = Icons.Default.FilterAlt,
                        selectedValue = settings.minFileSizeKb,
                        options = FileSizeOption.PRESETS.map { it.sizeKb },
                        onOptionSelected = { onAction(BookManagementAction.SetMinFileSizeKb(it)) },
                        labelProvider = { formatFileSizeLabel(it) }
                    )
                }
            }

            // ================= 4. 扫描控制区块 =================
            item(key = "scan_controls_header") {
                SectionHeader(title = stringResource(R.string.book_management_section_scan_controls))
            }

            segmentedGroup(
                keyPrefix = "book_management_controls",
                bottomSpacing = 10.dp,
            ) {
                item(key = "auto_scan") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.book_management_auto_scan_title),
                        subtitle = stringResource(R.string.book_management_auto_scan_desc),
                        icon = Icons.Default.Sync,
                        checked = settings.autoScanOnLaunch,
                        onCheckedChange = { onAction(BookManagementAction.ToggleAutoScanOnLaunch(it)) }
                    )
                }
                item(key = "single_file_direct_import") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.book_management_single_file_direct_import_title),
                        subtitle = stringResource(R.string.book_management_single_file_direct_import_desc),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        checked = settings.singleFileDirectImport,
                        onCheckedChange = { onAction(BookManagementAction.ToggleSingleFileDirectImport(it)) }
                    )
                }
            }

            item(key = "scan_now_card") {
                ScanNowActionCard(
                    lastScanTimestamp = settings.lastScanTimestamp,
                    isScanning = isScanning,
                    onScanClick = { onAction(BookManagementAction.TriggerScanNow) }
                )
            }
        }
    }
}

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

@Preview(name = "Book Management Settings Preview", showBackground = true)
@Composable
private fun BookManagementSettingsContentPreview() {
    AperireTheme {
        BookManagementSettingsContent(
            settings = BookManagementSettings(),
            isScanning = false,
            onAction = {}
        )
    }
}
