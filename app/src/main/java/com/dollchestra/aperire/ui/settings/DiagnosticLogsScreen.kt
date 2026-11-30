package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.data.diagnostics.DiagnosticPreviewContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.launch

private object DiagnosticLogsDefaults {
    const val TAG = "DiagnosticLogsScreen"
    const val REPORT_MIME_TYPE = "text/plain"
    val TabSpacing = 8.dp
    val HeaderHorizontalPadding = 16.dp
    val HeaderVerticalPadding = 4.dp
    val LogContainerPadding = 14.dp
}

enum class DiagnosticLogTab {
    Crash,
    Runtime,
    ExitHistory,
}

sealed interface DiagnosticLogsAction {
    data object NavigateBack : DiagnosticLogsAction
    data object ShareReport : DiagnosticLogsAction
    data class ExportReport(val uri: Uri) : DiagnosticLogsAction
    data class CopyText(val text: String) : DiagnosticLogsAction
    data object Refresh : DiagnosticLogsAction
    data object ClearLogs : DiagnosticLogsAction
}

@Composable
fun DiagnosticLogsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DiagnosticLogsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val currentResources by rememberUpdatedState(resources)

    fun copyTextToClipboard(text: String) {
        runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Aperire Diagnostics", text))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        currentResources.getString(R.string.developer_msg_log_copied),
                    )
                }
            }
        }.onFailure { error ->
            AppLog.w(DiagnosticLogsDefaults.TAG, "Failed to copy diagnostic log", error)
        }
    }

    val exportReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DiagnosticLogsDefaults.REPORT_MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            viewModel.exportReport(uri)
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.uiEvents.collect { event ->
                when (event) {
                    is DiagnosticLogsUiEvent.ShareReportFile -> {
                        runCatching {
                            val shareUri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                event.file,
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = DiagnosticLogsDefaults.REPORT_MIME_TYPE
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                putExtra(Intent.EXTRA_SUBJECT, event.file.name)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    shareIntent,
                                    currentResources.getString(R.string.developer_logs_action_share),
                                ),
                            )
                        }.onFailure { error ->
                            AppLog.e(DiagnosticLogsDefaults.TAG, "Failed to share diagnostic report", error)
                            snackbarHostState.showSnackbar(
                                currentResources.getString(R.string.developer_msg_export_failed),
                            )
                        }
                    }

                    is DiagnosticLogsUiEvent.ShowSnackbar -> {
                        snackbarHostState.showSnackbar(currentResources.getString(event.messageRes))
                    }
                }
            }
        }
    }

    DiagnosticLogsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onLaunchExportReport = {
            exportReportLauncher.launch(viewModel.createSuggestedReportFileName())
        },
        onAction = { action ->
            when (action) {
                DiagnosticLogsAction.NavigateBack -> onBack()
                DiagnosticLogsAction.ShareReport -> viewModel.shareReport()
                is DiagnosticLogsAction.ExportReport -> viewModel.exportReport(action.uri)
                is DiagnosticLogsAction.CopyText -> copyTextToClipboard(action.text)
                DiagnosticLogsAction.Refresh -> viewModel.refresh()
                DiagnosticLogsAction.ClearLogs -> viewModel.clearLogs()
            }
        },
        modifier = modifier,
    )
}

@Composable
fun DiagnosticLogsContent(
    uiState: DiagnosticLogsUiState,
    snackbarHostState: SnackbarHostState,
    onLaunchExportReport: () -> Unit,
    onAction: (DiagnosticLogsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableStateOf(DiagnosticLogTab.Crash) }
    var initializedDefaultTab by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isLoading, uiState.content) {
        if (!uiState.isLoading && !initializedDefaultTab) {
            initializedDefaultTab = true
            selectedTab = when {
                uiState.content.latestCrashText.isNotBlank() -> DiagnosticLogTab.Crash
                uiState.content.runtimeLogText.isNotBlank() -> DiagnosticLogTab.Runtime
                uiState.content.exitHistoryText.isNotBlank() -> DiagnosticLogTab.ExitHistory
                else -> DiagnosticLogTab.Runtime
            }
        }
    }

    val rawTabText = when (selectedTab) {
        DiagnosticLogTab.Crash -> uiState.content.latestCrashText
        DiagnosticLogTab.Runtime -> uiState.content.runtimeLogText
        DiagnosticLogTab.ExitHistory -> uiState.content.exitHistoryText
    }
    val emptyPlaceholder = when (selectedTab) {
        DiagnosticLogTab.Crash -> stringResource(R.string.developer_preview_empty_crash)
        DiagnosticLogTab.Runtime -> stringResource(R.string.developer_preview_empty_runtime)
        DiagnosticLogTab.ExitHistory -> stringResource(R.string.developer_preview_empty_exits)
    }

    AperireScaffold(
        title = stringResource(R.string.developer_logs_title),
        onBack = { onAction(DiagnosticLogsAction.NavigateBack) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        actions = {
            IconButton(
                onClick = { onAction(DiagnosticLogsAction.ShareReport) },
                enabled = !uiState.isBusy,
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(R.string.developer_logs_action_share),
                )
            }
            IconButton(
                onClick = onLaunchExportReport,
                enabled = !uiState.isBusy,
            ) {
                Icon(
                    imageVector = Icons.Default.Save,
                    contentDescription = stringResource(R.string.developer_logs_action_export),
                )
            }
            Box {
                IconButton(onClick = { showOverflowMenu = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.developer_logs_action_more),
                    )
                }
                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.developer_action_copy)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null)
                        },
                        enabled = rawTabText.isNotBlank(),
                        onClick = {
                            showOverflowMenu = false
                            onAction(DiagnosticLogsAction.CopyText(rawTabText))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.developer_logs_action_refresh)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                        },
                        onClick = {
                            showOverflowMenu = false
                            onAction(DiagnosticLogsAction.Refresh)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.developer_clear_logs)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Default.DeleteOutline, contentDescription = null)
                        },
                        enabled = uiState.hasLogsToClear,
                        onClick = {
                            showOverflowMenu = false
                            showClearConfirmDialog = true
                        },
                    )
                }
            }
        },
        extendedHeader = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(DiagnosticLogsDefaults.TabSpacing),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(
                        horizontal = DiagnosticLogsDefaults.HeaderHorizontalPadding,
                        vertical = DiagnosticLogsDefaults.HeaderVerticalPadding,
                    ),
            ) {
                FilterChip(
                    selected = selectedTab == DiagnosticLogTab.Crash,
                    onClick = { selectedTab = DiagnosticLogTab.Crash },
                    label = { Text(stringResource(R.string.developer_preview_tab_crash)) },
                )
                FilterChip(
                    selected = selectedTab == DiagnosticLogTab.Runtime,
                    onClick = { selectedTab = DiagnosticLogTab.Runtime },
                    label = { Text(stringResource(R.string.developer_preview_tab_runtime)) },
                )
                FilterChip(
                    selected = selectedTab == DiagnosticLogTab.ExitHistory,
                    onClick = { selectedTab = DiagnosticLogTab.ExitHistory },
                    label = { Text(stringResource(R.string.developer_preview_tab_exits)) },
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            if (rawTabText.isBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(DiagnosticLogsDefaults.LogContainerPadding),
                ) {
                    Text(
                        text = emptyPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(DiagnosticLogsDefaults.LogContainerPadding),
                ) {
                    SelectionContainer {
                        Text(
                            text = rawTabText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.developer_clear_logs_confirm_title),
            message = stringResource(R.string.developer_clear_logs_confirm_message),
            icon = Icons.Default.DeleteOutline,
            isDestructive = true,
            confirmText = stringResource(R.string.developer_action_clear),
            onConfirm = {
                showClearConfirmDialog = false
                onAction(DiagnosticLogsAction.ClearLogs)
            },
            onDismiss = { showClearConfirmDialog = false },
        )
    }
}

@Preview(name = "Diagnostic Logs Preview", showBackground = true)
@Composable
private fun DiagnosticLogsContentPreview() {
    AperireTheme {
        DiagnosticLogsContent(
            uiState = DiagnosticLogsUiState(
                isLoading = false,
                logBytes = 12_345L,
                crashCount = 1,
                content = DiagnosticPreviewContent(
                    latestCrashFileName = "crash_20261130_140000.txt",
                    latestCrashText = "=== Aperire Uncaught Exception ===\njava.lang.IllegalStateException: Sample",
                    runtimeLogText = "2026-11-30 14:00:00.000 W/ReaderConsole: Sample warning",
                    exitHistoryText = "",
                ),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onLaunchExportReport = {},
            onAction = {},
        )
    }
}
