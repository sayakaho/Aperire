package com.dollchestra.aperire.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.settings.DataScopeBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    var showExportScopeSheet by remember { mutableStateOf(false) }
    var showClearCacheConfirmDialog by remember { mutableStateOf(false) }
    var showCleanCoversConfirmDialog by remember { mutableStateOf(false) }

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

    if (showClearCacheConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.data_backup_clear_cache_title),
            message = stringResource(R.string.data_backup_clear_cache_confirm),
            isDestructive = false,
            confirmText = stringResource(R.string.action_confirm),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                showClearCacheConfirmDialog = false
                viewModel.clearCache()
            },
            onDismiss = {
                showClearCacheConfirmDialog = false
            }
        )
    }

    if (showCleanCoversConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.data_backup_clean_orphan_covers_title),
            message = stringResource(R.string.data_backup_clean_covers_confirm),
            isDestructive = false,
            confirmText = stringResource(R.string.action_confirm),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                showCleanCoversConfirmDialog = false
                viewModel.cleanOrphanCovers()
            },
            onDismiss = {
                showCleanCoversConfirmDialog = false
            }
        )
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
            // 1. 顶部存储与数据统计 Hero
            item {
                StorageDonutHero(
                    items = uiState.storageCategories
                )
            }

            // 2. 本地数据备份与恢复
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
                                enabled = !uiState.isExporting && !uiState.isRestoring,
                                onClick = { showExportScopeSheet = true }
                            )
                        }

                        item {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.data_backup_restore_title),
                                subtitle = stringResource(R.string.data_backup_restore_desc),
                                icon = Icons.Default.FileOpen,
                                enabled = !uiState.isExporting && !uiState.isRestoring,
                                onClick = {
                                    openDocumentLauncher.launch(
                                        arrayOf("application/json", "text/*", "*/*")
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 3. 本地存储空间治理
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
                                uiState.storageBreakdown.cacheBytes / (1024f * 1024f)
                            )
                            SegmentedNavigationItem(
                                title = stringResource(R.string.data_backup_clear_cache_title),
                                subtitle = stringResource(R.string.data_backup_clear_cache_desc, cacheMb),
                                icon = Icons.Default.DeleteOutline,
                                enabled = !uiState.isCleaningCache,
                                onClick = { showClearCacheConfirmDialog = true }
                            )
                        }

                        item {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.data_backup_clean_orphan_covers_title),
                                subtitle = stringResource(R.string.data_backup_clean_orphan_covers_desc),
                                icon = Icons.Default.Image,
                                enabled = !uiState.isCleaningCovers,
                                onClick = { showCleanCoversConfirmDialog = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExportScopeSheet) {
        DataScopeBottomSheet(
            scope = uiState.exportScope,
            onScopeChange = { viewModel.updateExportScope(it) },
            onDismissRequest = { showExportScopeSheet = false },
            title = stringResource(R.string.data_backup_export_scope_title),
            confirmText = stringResource(R.string.data_backup_action_export),
            onConfirm = {
                showExportScopeSheet = false
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                createDocumentLauncher.launch("Aperire_Backup_$timestamp.json")
            }
        )
    }

    uiState.pendingRestoreSummary?.let { summary ->
        val summaryDesc = stringResource(
            R.string.data_backup_restore_summary_desc,
            summary.progressCount,
            summary.bookmarkCount,
            summary.categoryCount
        )

        DataScopeBottomSheet(
            scope = uiState.restoreScope,
            onScopeChange = { viewModel.updateRestoreScope(it) },
            onDismissRequest = { viewModel.cancelRestore() },
            title = stringResource(R.string.data_backup_restore_scope_title) + " ($summaryDesc)",
            confirmText = stringResource(R.string.data_backup_action_restore),
            onConfirm = { viewModel.confirmRestore() }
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
