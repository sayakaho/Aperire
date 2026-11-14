package com.dollchestra.aperire.ui.settings

import android.content.Intent
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AutoBackupInterval
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireLargeTitle
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BYTES_PER_MIB_FLOAT = 1024f * 1024f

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

/**
 * 存储分析与本地数据备份恢复设置页面。
 */
@Composable
fun StorageSettingsScreen(
    onBack: () -> Unit,
    viewModel: StorageSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val localBackupSettings by viewModel.localBackupSettings.collectAsState()
    val isAutoBackupRunning by viewModel.isAutoBackupRunning.collectAsState()
    val autoBackupMessage by viewModel.autoBackupMessage.collectAsState()
    val context = LocalContext.current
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
        uri?.let { viewModel.exportBackup(it, context) }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.prepareRestore(it, context) }
    }

    val autoBackupDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                viewModel.setAutoBackupDirectory(it)
            } catch (_: SecurityException) {
                viewModel.onAutoBackupDirectoryPermissionFailed()
            }
        }
    }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            val text = if (msg.arg != null) {
                context.getString(msg.resId, msg.arg)
            } else {
                context.getString(msg.resId)
            }
            snackbarHostState.showSnackbar(text)
            viewModel.clearUserMessage()
        }
    }

    LaunchedEffect(autoBackupMessage) {
        autoBackupMessage?.let { msg ->
            val text = if (msg.arg != null) {
                context.getString(msg.resId, msg.arg)
            } else {
                context.getString(msg.resId)
            }
            snackbarHostState.showSnackbar(text)
            viewModel.clearAutoBackupMessage()
        }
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
            item(key = "storage_large_title") {
                AperireLargeTitle(title = stringResource(R.string.data_backup_title))
            }

            item(key = "storage_hero") {
                StorageDonutHero(
                    items = uiState.storageCategories,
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
                outerCorner = 22.dp,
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

            item(key = "auto_backup_section") {
                val canEditAutoBackup = isOperationIdle && !isAutoBackupRunning
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    SectionHeader(title = stringResource(R.string.data_backup_auto_title))
                    AutoBackupSectionGroup(
                        settings = localBackupSettings,
                        enabled = canEditAutoBackup,
                        onToggleEnabled = viewModel::setAutoBackupEnabled,
                        onSelectFolder = { autoBackupDirLauncher.launch(null) },
                        onEditScope = {
                            activeModal = openStorageSettingsModal(
                                current = activeModal,
                                target = StorageSettingsModal.AutoBackupScope,
                                operation = uiState.operation
                            )
                        },
                        onSelectInterval = viewModel::setAutoBackupInterval,
                        onSelectRetention = viewModel::setAutoBackupRetention
                    )

                    if (localBackupSettings.lastAutoBackupTime > 0L) {
                        val backupAgo = DateUtils.getRelativeTimeSpanString(localBackupSettings.lastAutoBackupTime).toString()
                        Text(
                            text = stringResource(R.string.data_backup_auto_last, backupAgo),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    Button(
                        onClick = viewModel::runAutoBackupNow,
                        enabled = canEditAutoBackup && localBackupSettings.hasDirectory && localBackupSettings.scope.hasAnySelected,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth()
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
            }

            item(key = "cleanup_header") {
                SectionHeader(
                    title = stringResource(R.string.data_backup_section_cleanup),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            segmentedGroup(
                keyPrefix = "storage_cleanup",
                outerCorner = 22.dp,
            ) {
                item(key = "clear_cache") {
                    val cacheMb = String.format(
                        Locale.getDefault(),
                        "%.1f",
                        uiState.storageBreakdown.cacheBytes / BYTES_PER_MIB_FLOAT
                    )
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
                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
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
        val summaryDesc = stringResource(
            R.string.data_backup_restore_summary_desc,
            sheet.summary.progressCount,
            sheet.summary.bookmarkCount,
            sheet.summary.categoryCount
        )

        DataScopeBottomSheet(
            scope = sheet.scope,
            onScopeChange = { viewModel.updateRestoreScope(it) },
            onDismissRequest = {
                if (!sheet.isRestoring) {
                    viewModel.cancelRestore()
                }
            },
            title = stringResource(R.string.data_backup_restore_scope_title) + " ($summaryDesc)",
            confirmText = stringResource(R.string.data_backup_action_restore),
            onConfirm = { viewModel.confirmRestore() },
            isBusy = sheet.isRestoring
        )
    }
}

@Composable
private fun AutoBackupInterval.label(): String = when (this) {
    AutoBackupInterval.EVERY_12_HOURS -> stringResource(R.string.data_backup_auto_interval_12h)
    AutoBackupInterval.DAILY -> stringResource(R.string.data_backup_auto_interval_daily)
    AutoBackupInterval.EVERY_3_DAYS -> stringResource(R.string.data_backup_auto_interval_3d)
    AutoBackupInterval.WEEKLY -> stringResource(R.string.data_backup_auto_interval_weekly)
}

@Composable
private fun AutoBackupSectionGroup(
    settings: LocalBackupSettings,
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectFolder: () -> Unit,
    onEditScope: () -> Unit,
    onSelectInterval: (AutoBackupInterval) -> Unit,
    onSelectRetention: (Int) -> Unit
) {
    SegmentedGroup(
        outerCorner = 22.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "auto_backup_enabled") {
            SegmentedSwitchItem(
                title = stringResource(R.string.data_backup_auto_switch),
                subtitle = stringResource(R.string.data_backup_auto_switch_desc),
                icon = Icons.Default.Save,
                checked = settings.autoBackupEnabled,
                enabled = enabled,
                onCheckedChange = onToggleEnabled
            )
        }

        item(key = "auto_backup_folder") {
            SegmentedNavigationItem(
                title = stringResource(R.string.data_backup_auto_folder),
                subtitle = settings.directoryDisplayName.ifBlank {
                    stringResource(R.string.data_backup_auto_folder_unset)
                },
                icon = Icons.Default.Folder,
                enabled = enabled,
                onClick = onSelectFolder
            )
        }

        item(key = "auto_backup_scope") {
            SegmentedNavigationItem(
                title = stringResource(R.string.data_backup_auto_scope),
                subtitle = formatDataScopeSummary(settings.scope),
                icon = Icons.Default.Tune,
                enabled = enabled,
                onClick = onEditScope
            )
        }

        item(key = "auto_backup_interval") {
            SegmentedDropdownItem(
                title = stringResource(R.string.data_backup_auto_interval),
                selectedValue = settings.interval,
                options = AutoBackupInterval.entries,
                onOptionSelected = onSelectInterval,
                icon = Icons.Default.Schedule,
                enabled = enabled,
                labelProvider = { it.label() }
            )
        }

        item(key = "auto_backup_retention") {
            SegmentedDropdownItem(
                title = stringResource(R.string.data_backup_auto_retention),
                selectedValue = settings.maxRetainedBackups,
                options = LocalBackupSettings.RETAINED_COUNT_OPTIONS,
                onOptionSelected = onSelectRetention,
                icon = Icons.Default.History,
                enabled = enabled,
                labelProvider = { count ->
                    stringResource(R.string.data_backup_auto_retention_value, count)
                }
            )
        }
    }
}

@Preview(name = "Storage Settings Preview", showBackground = true)
@Composable
private fun StorageSettingsContentPreview() {
    AperireTheme {
        StorageSettingsScreen(onBack = {})
    }
}
