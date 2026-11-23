package com.dollchestra.aperire.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.FileSizeOption
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.components.import.BookFormatFilterGrid
import com.dollchestra.aperire.ui.components.import.CloudDirectoryListSection
import com.dollchestra.aperire.ui.components.import.CloudDirectoryPickerSheet
import com.dollchestra.aperire.ui.components.import.formatDisplayPath
import com.dollchestra.aperire.ui.components.import.formatFileSizeLabel
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch

private val FILE_SIZE_OPTIONS = FileSizeOption.PRESETS.map { it.sizeKb }

sealed interface BookManagementAction {
    data object RequestAddScanDirectory : BookManagementAction
    data class RemoveScanDirectory(val path: String) : BookManagementAction
    data class RequestAddCloudScanDirectory(val serviceType: CloudServiceType) : BookManagementAction
    data class RemoveCloudScanDirectory(val directoryId: String) : BookManagementAction
    data object RequestAddExcludedDirectory : BookManagementAction
    data class RemoveExcludedDirectory(val path: String) : BookManagementAction
    data class ToggleExtension(val extension: String) : BookManagementAction
    data class SetMinFileSizeKb(val sizeKb: Int) : BookManagementAction
    data class ToggleAutoSyncOnLaunch(val enabled: Boolean) : BookManagementAction
    data class ToggleSyncCloudOnRefresh(val enabled: Boolean) : BookManagementAction
    data class ToggleSingleFileDirectImport(val enabled: Boolean) : BookManagementAction
    data object NavigateToImport : BookManagementAction
    data object NavigateToAccounts : BookManagementAction
    data object NavigateBack : BookManagementAction
}

@Composable
fun BookManagementSettingsScreen(
    viewModel: BookManagementSettingsViewModel,
    onBack: () -> Unit,
    onNavigateToImport: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val persistedUris by viewModel.persistedUris.collectAsStateWithLifecycle()
    val isWebDavConfigured by viewModel.isWebDavConfigured.collectAsStateWithLifecycle()
    val isGoogleConfigured by viewModel.isGoogleConfigured.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var pickingCloudService by remember { mutableStateOf<CloudServiceType?>(null) }

    val permissionRevokedMsg = stringResource(R.string.bookshelf_import_permission_revoked)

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
            viewModel.addExcludedDirectory(it.toString())
        }
    }

    BookManagementSettingsContent(
        settings = settings,
        persistedUris = persistedUris,
        isWebDavConfigured = isWebDavConfigured,
        isGoogleConfigured = isGoogleConfigured,
        onAction = { action ->
            when (action) {
                BookManagementAction.NavigateBack -> onBack()
                BookManagementAction.RequestAddScanDirectory -> scanDirLauncher.launch(null)
                is BookManagementAction.RemoveScanDirectory -> viewModel.removeScanDirectory(action.path)
                is BookManagementAction.RequestAddCloudScanDirectory -> pickingCloudService = action.serviceType
                is BookManagementAction.RemoveCloudScanDirectory -> viewModel.removeCloudScanDirectory(action.directoryId)
                BookManagementAction.RequestAddExcludedDirectory -> excludedDirLauncher.launch(null)
                is BookManagementAction.RemoveExcludedDirectory -> viewModel.removeExcludedDirectory(action.path)
                is BookManagementAction.ToggleExtension -> viewModel.toggleExtension(action.extension)
                is BookManagementAction.SetMinFileSizeKb -> viewModel.setMinFileSizeKb(action.sizeKb)
                is BookManagementAction.ToggleAutoSyncOnLaunch -> viewModel.setAutoSyncOnLaunch(action.enabled)
                is BookManagementAction.ToggleSyncCloudOnRefresh -> viewModel.setSyncCloudOnRefresh(action.enabled)
                is BookManagementAction.ToggleSingleFileDirectImport -> viewModel.setSingleFileDirectImport(action.enabled)
                BookManagementAction.NavigateToImport -> onNavigateToImport()
                BookManagementAction.NavigateToAccounts -> onNavigateToAccounts()
            }
        },
        snackbarHostState = snackbarHostState
    )

    pickingCloudService?.let { serviceType ->
        CloudDirectoryPickerSheet(
            serviceType = serviceType,
            onDirectorySelected = { dir ->
                viewModel.addCloudScanDirectory(dir)
                pickingCloudService = null
            },
            onDismissRequest = { pickingCloudService = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookManagementSettingsContent(
    settings: BookManagementSettings,
    persistedUris: Set<String> = emptySet(),
    isWebDavConfigured: Boolean = false,
    isGoogleConfigured: Boolean = false,
    onAction: (BookManagementAction) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    modifier: Modifier = Modifier
) {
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
            // 1. 扫描目录
            item(key = "scan_dirs_header") {
                SectionHeader(title = stringResource(R.string.book_management_section_scan_dirs))
            }

            if (settings.scanDirectories.isEmpty()) {
                item(key = "scan_dirs_empty") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.book_management_scan_dirs_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                segmentedGroup(
                    keyPrefix = "scan_dirs",
                    bottomSpacing = 12.dp
                ) {
                    items(
                        items = settings.scanDirectories,
                        key = { it }
                    ) { path ->
                        val isRevoked = path !in persistedUris
                        ExpressiveSegmentedListItem(
                            onClick = {
                                if (isRevoked) {
                                    onAction(BookManagementAction.RequestAddScanDirectory)
                                }
                            },
                            leadingContent = {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isRevoked) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isRevoked) Icons.Default.FolderOff else Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = if (isRevoked) {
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
                                IconButton(onClick = { onAction(BookManagementAction.RemoveScanDirectory(path)) }) {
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

            item(key = "scan_dirs_add_btn") {
                OutlinedButton(
                    onClick = { onAction(BookManagementAction.RequestAddScanDirectory) },
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.book_management_add_scan_dir))
                }
            }

            // 1.5 云端扫描目录
            item(key = "cloud_scan_dirs_header") {
                SectionHeader(title = stringResource(R.string.cloud_import_section_cloud_dirs))
            }

            item(key = "cloud_scan_dirs_section") {
                CloudDirectoryListSection(
                    directories = settings.cloudScanDirectories,
                    isWebDavConfigured = isWebDavConfigured,
                    isGoogleConfigured = isGoogleConfigured,
                    onAddWebDavClick = {
                        onAction(BookManagementAction.RequestAddCloudScanDirectory(CloudServiceType.WebDAV))
                    },
                    onAddGoogleDriveClick = {
                        onAction(BookManagementAction.RequestAddCloudScanDirectory(CloudServiceType.GoogleDrive))
                    },
                    onRemoveClick = { id ->
                        onAction(BookManagementAction.RemoveCloudScanDirectory(id))
                    },
                    onConfigureCloudAccounts = {
                        onAction(BookManagementAction.NavigateToAccounts)
                    },
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            // 2. 排除目录
            item(key = "excluded_dirs_header") {
                SectionHeader(title = stringResource(R.string.book_management_section_excluded_dirs))
            }

            if (settings.excludedDirectories.isEmpty()) {
                item(key = "excluded_dirs_empty") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.book_management_excluded_dirs_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                segmentedGroup(
                    keyPrefix = "excluded_dirs",
                    bottomSpacing = 12.dp
                ) {
                    items(
                        items = settings.excludedDirectories,
                        key = { it }
                    ) { path ->
                        ExpressiveSegmentedListItem(
                            leadingContent = {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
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
                            trailingContent = {
                                IconButton(onClick = { onAction(BookManagementAction.RemoveExcludedDirectory(path)) }) {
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

            item(key = "excluded_dirs_add_btn") {
                OutlinedButton(
                    onClick = { onAction(BookManagementAction.RequestAddExcludedDirectory) },
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.book_management_add_excluded_dir))
                }
            }

            // 3. 过滤选项
            item(key = "filters_header") {
                SectionHeader(title = stringResource(R.string.book_management_section_filters))
            }

            item(key = "filters_format_grid") {
                Text(
                    text = stringResource(R.string.book_management_extensions_title),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                )

                BookFormatFilterGrid(
                    supportedExtensions = settings.supportedExtensions,
                    onToggleExtension = { onAction(BookManagementAction.ToggleExtension(it)) },
                    modifier = Modifier.padding(bottom = 12.dp)
                )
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
                        options = FILE_SIZE_OPTIONS,
                        onOptionSelected = { onAction(BookManagementAction.SetMinFileSizeKb(it)) },
                        labelProvider = { formatFileSizeLabel(it) }
                    )
                }
            }

            // 4. 同步与导入控制
            item(key = "sync_controls_header") {
                SectionHeader(title = stringResource(R.string.book_management_section_sync_controls))
            }

            segmentedGroup(
                keyPrefix = "book_management_controls",
                bottomSpacing = 12.dp,
            ) {
                item(key = "auto_sync_on_launch") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.book_management_auto_sync_title),
                        subtitle = stringResource(R.string.book_management_auto_sync_desc),
                        icon = Icons.Default.Sync,
                        checked = settings.autoSyncOnLaunch,
                        onCheckedChange = { onAction(BookManagementAction.ToggleAutoSyncOnLaunch(it)) }
                    )
                }
                item(key = "sync_cloud_on_refresh") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.book_management_sync_cloud_title),
                        subtitle = stringResource(R.string.book_management_sync_cloud_desc),
                        icon = Icons.Default.CloudSync,
                        checked = settings.syncCloudOnRefresh,
                        onCheckedChange = { onAction(BookManagementAction.ToggleSyncCloudOnRefresh(it)) }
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

            // 5. 前往导入界面
            item(key = "open_import_btn") {
                FilledTonalButton(
                    onClick = { onAction(BookManagementAction.NavigateToImport) },
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.book_management_open_import_button),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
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
            onAction = {}
        )
    }
}
