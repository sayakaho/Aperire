package com.dollchestra.aperire.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BYTES_PER_MIB_FLOAT = 1024f * 1024f

internal sealed interface StorageSettingsModal {
    data object None : StorageSettingsModal
    data object ExportScope : StorageSettingsModal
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

    AperireScaffold(
        title = stringResource(R.string.data_backup_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                StorageDonutHero(
                    items = uiState.storageCategories
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = stringResource(R.string.data_backup_section_backup))
                    SegmentedGroup(
                        outerCorner = 22.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item {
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

                        item {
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
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = stringResource(R.string.data_backup_section_cleanup))
                    SegmentedGroup(
                        outerCorner = 22.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item {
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

                        item {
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

@Preview(name = "Storage Settings Preview", showBackground = true)
@Composable
private fun StorageSettingsContentPreview() {
    AperireTheme {
        StorageSettingsScreen(onBack = {})
    }
}
