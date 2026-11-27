package com.dollchestra.aperire.ui.settings

import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AutoBackupInterval
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import com.dollchestra.aperire.domain.system.StorageBreakdown
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BYTES_PER_MIB_FLOAT = 1024f * 1024f

// region 1. Entry Screen

@Composable
fun StorageSettingsScreen(
    onBack: () -> Unit,
    viewModel: StorageSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val localBackupSettings by viewModel.localBackupSettings.collectAsStateWithLifecycle()
    val isAutoBackupRunning = uiState.isAutoBackupRunning
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }

    var activeModal by remember { mutableStateOf<StorageSettingsModal>(StorageSettingsModal.None) }
    val isOperationIdle = uiState.isIdle

    LaunchedEffect(isOperationIdle) {
        if (!isOperationIdle) {
            activeModal = StorageSettingsModal.None
        }
    }

    val effectiveModal = resolveStorageSettingsModal(activeModal, uiState.operation)

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportBackup(it) }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.prepareRestore(it) }
    }

    val autoBackupDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.setAutoBackupDirectory(it) }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is StorageUiEvent.ShowSnackbar -> {
                    val text = if (event.arg != null) {
                        currentResources.getString(event.messageRes, event.arg)
                    } else {
                        currentResources.getString(event.messageRes)
                    }
                    snackbarHostState.showSnackbar(text)
                }
                is StorageUiEvent.ShowPluralSnackbar -> {
                    val text = currentResources.getQuantityString(
                        event.messageRes,
                        event.quantity,
                        event.quantity
                    )
                    snackbarHostState.showSnackbar(text)
                }
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val themedCategories = remember(uiState.storageBreakdown, colorScheme) {
        uiState.storageBreakdown.toThemedStorageCategories(colorScheme)
    }

    AperireScaffold(
        title = stringResource(R.string.data_backup_title),
        collapsingTitle = true,
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "storage_hero") {
                StorageDonutHero(
                    items = themedCategories,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            item(key = "backup_header") {
                SectionHeader(
                    title = stringResource(R.string.data_backup_section_backup),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            segmentedGroup(
                keyPrefix = "storage_backup",
                bottomSpacing = 16.dp,
            ) {
                item(key = "export") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_export_title),
                        subtitle = stringResource(R.string.data_backup_export_desc),
                        icon = Icons.Default.CloudUpload,
                        enabled = isOperationIdle,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = activeModal,
                                target = StorageSettingsModal.ExportScope,
                                operation = uiState.operation
                            )
                        }
                    )
                }

                item(key = "restore") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_restore_title),
                        subtitle = stringResource(R.string.data_backup_restore_desc),
                        icon = Icons.Default.FileOpen,
                        enabled = isOperationIdle,
                        onClick = {
                            if (uiState.operation is StorageOperationState.Idle &&
                                effectiveModal == StorageSettingsModal.None
                            ) {
                                openDocumentLauncher.launch(
                                    arrayOf("application/json", "text/*", "*/*")
                                )
                            }
                        }
                    )
                }
            }

            item(key = "auto_backup_header") {
                SectionHeader(
                    title = stringResource(R.string.data_backup_auto_title),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            val canEditAutoBackup = isOperationIdle
            segmentedGroup(
                keyPrefix = "storage_auto_backup",
                bottomSpacing = 8.dp,
            ) {
                item(key = "auto_backup_enabled") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.data_backup_auto_switch),
                        subtitle = stringResource(R.string.data_backup_auto_switch_desc),
                        icon = Icons.Default.Save,
                        checked = localBackupSettings.autoBackupEnabled,
                        enabled = canEditAutoBackup,
                        onCheckedChange = viewModel::setAutoBackupEnabled
                    )
                }
                item(key = "auto_backup_folder") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_auto_folder),
                        subtitle = localBackupSettings.directoryDisplayName.ifBlank {
                            stringResource(R.string.data_backup_auto_folder_unset)
                        },
                        icon = Icons.Default.Folder,
                        enabled = canEditAutoBackup,
                        onClick = { autoBackupDirLauncher.launch(null) }
                    )
                }
                item(key = "auto_backup_scope") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_auto_scope),
                        subtitle = formatDataScopeSummary(localBackupSettings.scope),
                        icon = Icons.Default.Tune,
                        enabled = canEditAutoBackup,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = activeModal,
                                target = StorageSettingsModal.AutoBackupScope,
                                operation = uiState.operation
                            )
                        }
                    )
                }
                item(key = "auto_backup_interval") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.data_backup_auto_interval),
                        selectedValue = localBackupSettings.interval,
                        options = AutoBackupInterval.entries,
                        onOptionSelected = viewModel::setAutoBackupInterval,
                        icon = Icons.Default.Schedule,
                        enabled = canEditAutoBackup,
                        labelProvider = { it.label() }
                    )
                }
                item(key = "auto_backup_retention") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.data_backup_auto_retention),
                        selectedValue = localBackupSettings.maxRetainedBackups,
                        options = LocalBackupSettings.RETAINED_COUNT_OPTIONS,
                        onOptionSelected = viewModel::setAutoBackupRetention,
                        icon = Icons.Default.History,
                        enabled = canEditAutoBackup,
                        labelProvider = { count ->
                            pluralStringResource(R.plurals.data_backup_auto_retention_value, count, count)
                        }
                    )
                }
            }

            if (localBackupSettings.lastAutoBackupTime > 0L) {
                item(key = "auto_backup_last_time") {
                    val lastBackupTime = localBackupSettings.lastAutoBackupTime
                    val backupAgo = remember(lastBackupTime) {
                        DateUtils.getRelativeTimeSpanString(lastBackupTime).toString()
                    }
                    Text(
                        text = stringResource(R.string.data_backup_auto_last, backupAgo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            item(key = "auto_backup_run_button") {
                Button(
                    onClick = viewModel::runAutoBackupNow,
                    enabled = canEditAutoBackup && localBackupSettings.hasDirectory && localBackupSettings.scope.hasAnySelected,
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    if (isAutoBackupRunning) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = LocalContentColor.current,
                            trackColor = Color.Transparent,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(text = stringResource(R.string.data_backup_auto_run_now))
                }
            }

            item(key = "cleanup_header") {
                SectionHeader(
                    title = stringResource(R.string.data_backup_section_cleanup),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            segmentedGroup(
                keyPrefix = "storage_cleanup",
            ) {
                item(key = "clear_cache") {
                    val cacheBytes = uiState.storageBreakdown.cacheBytes
                    val cacheMb = remember(cacheBytes) {
                        String.format(
                            Locale.US,
                            "%.1f",
                            cacheBytes / BYTES_PER_MIB_FLOAT
                        )
                    }
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_clear_cache_title),
                        subtitle = stringResource(R.string.data_backup_clear_cache_desc, cacheMb),
                        icon = Icons.Default.DeleteOutline,
                        enabled = isOperationIdle,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = activeModal,
                                target = StorageSettingsModal.ClearCacheConfirm,
                                operation = uiState.operation
                            )
                        }
                    )
                }

                item(key = "clean_covers") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_clean_orphan_covers_title),
                        subtitle = stringResource(R.string.data_backup_clean_orphan_covers_desc),
                        icon = Icons.Default.Image,
                        enabled = isOperationIdle,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = activeModal,
                                target = StorageSettingsModal.CleanCoversConfirm,
                                operation = uiState.operation
                            )
                        }
                    )
                }
            }
        }
    }

    when (effectiveModal) {
        StorageSettingsModal.None -> Unit
        StorageSettingsModal.ExportScope -> {
            DataScopeBottomSheet(
                scope = uiState.exportScope,
                onScopeChange = { viewModel.updateExportScope(it) },
                onDismissRequest = { activeModal = StorageSettingsModal.None },
                title = stringResource(R.string.data_backup_export_scope_title),
                confirmText = stringResource(R.string.data_backup_action_export),
                onConfirm = {
                    activeModal = StorageSettingsModal.None
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    createDocumentLauncher.launch("Aperire_Backup_$timestamp.json")
                }
            )
        }
        StorageSettingsModal.AutoBackupScope -> {
            DataScopeBottomSheet(
                scope = localBackupSettings.scope,
                onScopeChange = viewModel::setAutoBackupScope,
                onDismissRequest = { activeModal = StorageSettingsModal.None },
                title = stringResource(R.string.data_backup_auto_scope)
            )
        }
        StorageSettingsModal.ClearCacheConfirm -> {
            AperireConfirmDialog(
                title = stringResource(R.string.data_backup_clear_cache_title),
                message = stringResource(R.string.data_backup_clear_cache_confirm),
                isDestructive = false,
                confirmText = stringResource(R.string.action_confirm),
                dismissText = stringResource(R.string.action_cancel),
                onConfirm = {
                    activeModal = StorageSettingsModal.None
                    viewModel.clearCache()
                },
                onDismiss = {
                    activeModal = StorageSettingsModal.None
                }
            )
        }
        StorageSettingsModal.CleanCoversConfirm -> {
            AperireConfirmDialog(
                title = stringResource(R.string.data_backup_clean_orphan_covers_title),
                message = stringResource(R.string.data_backup_clean_covers_confirm),
                isDestructive = false,
                confirmText = stringResource(R.string.action_confirm),
                dismissText = stringResource(R.string.action_cancel),
                onConfirm = {
                    activeModal = StorageSettingsModal.None
                    viewModel.cleanOrphanCovers()
                },
                onDismiss = {
                    activeModal = StorageSettingsModal.None
                }
            )
        }
    }

    val restoreSheet = when (val op = uiState.operation) {
        is StorageOperationState.AwaitingRestoreConfirmation ->
            RestoreSheetState(op.summary, op.scope, isRestoring = false)
        is StorageOperationState.Restoring ->
            RestoreSheetState(op.summary, op.scope, isRestoring = true)
        else -> null
    }
    restoreSheet?.let { sheet ->
        val booksSummary = pluralStringResource(
            R.plurals.data_backup_restore_summary_books,
            sheet.summary.progressCount,
            sheet.summary.progressCount
        )
        val notesSummary = pluralStringResource(
            R.plurals.data_backup_restore_summary_notes,
            sheet.summary.bookmarkCount,
            sheet.summary.bookmarkCount
        )
        val categoriesSummary = pluralStringResource(
            R.plurals.data_backup_restore_summary_categories,
            sheet.summary.categoryCount,
            sheet.summary.categoryCount
        )
        val summaryDesc = stringResource(
            R.string.data_backup_restore_summary_desc,
            booksSummary,
            notesSummary,
            categoriesSummary
        )

        val sheetTitle = stringResource(
            R.string.data_backup_restore_scope_title_with_summary,
            stringResource(R.string.data_backup_restore_scope_title),
            summaryDesc
        )

        DataScopeBottomSheet(
            scope = sheet.scope,
            onScopeChange = { viewModel.updateRestoreScope(it) },
            onDismissRequest = {
                if (!sheet.isRestoring) {
                    viewModel.cancelRestore()
                }
            },
            title = sheetTitle,
            confirmText = stringResource(R.string.data_backup_action_restore),
            onConfirm = { viewModel.confirmRestore() },
            isBusy = sheet.isRestoring
        )
    }
}

// endregion

// region 2. Components & Category Helpers

private fun StorageBreakdown.toThemedStorageCategories(
    colorScheme: androidx.compose.material3.ColorScheme,
): List<StorageCategoryItem> = listOf(
    StorageCategoryItem(
        id = "books",
        nameRes = R.string.storage_category_books,
        bytes = bookBytes,
        color = colorScheme.primary,
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    StorageCategoryItem(
        id = "covers",
        nameRes = R.string.storage_category_covers,
        bytes = coverBytes,
        color = colorScheme.tertiary,
        icon = Icons.Default.Image
    ),
    StorageCategoryItem(
        id = "records",
        nameRes = R.string.storage_category_records,
        bytes = databaseBytes,
        color = colorScheme.secondary,
        icon = Icons.Default.Bookmark
    ),
    StorageCategoryItem(
        id = "app_data",
        nameRes = R.string.storage_category_app_data,
        bytes = cacheBytes,
        color = colorScheme.outline,
        icon = Icons.Default.Settings
    )
)

@Composable
private fun AutoBackupInterval.label(): String = when (this) {
    AutoBackupInterval.EVERY_12_HOURS -> stringResource(R.string.data_backup_auto_interval_12h)
    AutoBackupInterval.DAILY -> stringResource(R.string.data_backup_auto_interval_daily)
    AutoBackupInterval.EVERY_3_DAYS -> stringResource(R.string.data_backup_auto_interval_3d)
    AutoBackupInterval.WEEKLY -> stringResource(R.string.data_backup_auto_interval_weekly)
}

// endregion

// region 3. Modal State & Helpers

internal sealed interface StorageSettingsModal {
    data object None : StorageSettingsModal
    data object ExportScope : StorageSettingsModal
    data object AutoBackupScope : StorageSettingsModal
    data object ClearCacheConfirm : StorageSettingsModal
    data object CleanCoversConfirm : StorageSettingsModal
}

internal fun resolveStorageSettingsModal(
    current: StorageSettingsModal,
    operation: StorageOperationState
): StorageSettingsModal = if (operation is StorageOperationState.Idle) current else StorageSettingsModal.None

internal fun openStorageSettingsModal(
    current: StorageSettingsModal,
    target: StorageSettingsModal,
    operation: StorageOperationState
): StorageSettingsModal {
    if (operation !is StorageOperationState.Idle) return StorageSettingsModal.None
    if (target == StorageSettingsModal.None) return StorageSettingsModal.None
    return if (current == StorageSettingsModal.None) target else current
}

private data class RestoreSheetState(
    val summary: BackupSnapshotSummary,
    val scope: DataScopeOptions,
    val isRestoring: Boolean
)

// endregion

@Preview(name = "Storage Settings Preview", showBackground = true)
@Composable
private fun StorageSettingsContentPreview() {
    AperireTheme {
        StorageSettingsScreen(onBack = {})
    }
}
