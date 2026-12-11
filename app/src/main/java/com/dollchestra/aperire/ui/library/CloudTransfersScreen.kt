package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.CloudTransferDirection
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.library.CloudTransferStatus
import com.dollchestra.aperire.domain.library.CloudTransferTask
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptySectionCard
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlin.math.roundToInt

private val LINEAR_DETERMINATE_WAVELENGTH = 36.dp
private val LINEAR_DETERMINATE_WAVE_SPEED = 16.dp
private val LINEAR_INDETERMINATE_WAVELENGTH = 24.dp
private val LINEAR_INDETERMINATE_WAVE_SPEED = 12.dp
private const val LINEAR_WAVE_AMPLITUDE = 0.8f

private enum class CloudTransferFilter {
    All,
    LocalImports,
    Downloads,
    Uploads;
}

@Composable
fun CloudTransfersScreen(
    onBack: () -> Unit,
    onOpenBook: (Long) -> Unit = {},
    onOpenBookDetail: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val transferManager = remember(context) {
        AppDataRegistry.cloudTransferManager(context.applicationContext)
    }
    val googleAuthManager = remember(context) {
        AppDataRegistry.googleAuthManager(context.applicationContext)
    }
    val snapshot by transferManager.snapshot.collectAsStateWithLifecycle()
    val pendingAuthScopes by transferManager.pendingGoogleAuthScopes.collectAsStateWithLifecycle()

    LifecycleResumeEffect(googleAuthManager) {
        googleAuthManager.cancelAwaitingBrowserOnResume()
        onPauseOrDispose {}
    }

    LaunchedEffect(pendingAuthScopes) {
        val scopes = pendingAuthScopes ?: return@LaunchedEffect
        transferManager.consumePendingGoogleAuthScopes()
        val activity = context.findActivity() ?: return@LaunchedEffect
        if (googleAuthManager.authorizeScopes(activity, scopes).isSuccess) {
            transferManager.retryAllFailed()
        }
    }

    CloudTransfersContent(
        snapshot = snapshot,
        onBack = onBack,
        onPauseTask = transferManager::pauseTask,
        onResumeTask = transferManager::resumeTask,
        onCancelTask = transferManager::cancelTask,
        onRetryTask = transferManager::retryTask,
        onRemoveTask = transferManager::removeTask,
        onPauseAll = transferManager::pauseAll,
        onResumeAll = transferManager::resumeAll,
        onCancelAll = transferManager::cancelAllActive,
        onRetryAllFailed = transferManager::retryAllFailed,
        onClearCompleted = transferManager::clearCompleted,
        onClearFailed = transferManager::clearFailed,
        onOpenBook = onOpenBook,
        onOpenBookDetail = onOpenBookDetail,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudTransfersContent(
    snapshot: CloudTransferSnapshot,
    onBack: () -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    onClearFailed: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedFilter by remember { mutableStateOf(CloudTransferFilter.All) }

    val availableFilters = remember(snapshot.tasks) {
        buildList {
            add(CloudTransferFilter.All)
            if (snapshot.localImportTasks.isNotEmpty()) add(CloudTransferFilter.LocalImports)
            if (snapshot.downloadTasks.isNotEmpty()) add(CloudTransferFilter.Downloads)
            if (snapshot.uploadTasks.isNotEmpty()) add(CloudTransferFilter.Uploads)
        }
    }
    val effectiveFilter = if (selectedFilter in availableFilters) selectedFilter else CloudTransferFilter.All

    val filteredTasks = remember(snapshot.tasks, effectiveFilter) {
        when (effectiveFilter) {
            CloudTransferFilter.All -> snapshot.tasks
            CloudTransferFilter.LocalImports ->
                snapshot.tasks.filter { it.direction == CloudTransferDirection.LocalImport }
            CloudTransferFilter.Downloads ->
                snapshot.tasks.filter { it.direction == CloudTransferDirection.Download }
            CloudTransferFilter.Uploads ->
                snapshot.tasks.filter { it.direction == CloudTransferDirection.Upload }
        }
    }
    val runningTasks = remember(filteredTasks) { filteredTasks.filter { it.status.isRunning } }
    val pausedTasks = remember(filteredTasks) { filteredTasks.filter { it.status == CloudTransferStatus.Paused } }
    val failedTasks = remember(filteredTasks) { filteredTasks.filter { it.status == CloudTransferStatus.Failed } }
    val finishedTasks = remember(filteredTasks) {
        filteredTasks.filter {
            it.status == CloudTransferStatus.Completed || it.status == CloudTransferStatus.Cancelled
        }
    }
    val anyFinishedGlobal = snapshot.completedTasks.isNotEmpty() || snapshot.cancelledTasks.isNotEmpty()

    AperireScaffold(
        title = stringResource(R.string.cloud_transfers_title),
        collapsingTitle = true,
        onBack = onBack,
        actions = {
            if (snapshot.isAnyRunning) {
                IconButton(onClick = onPauseAll) {
                    Icon(
                        imageVector = AperireIcons.Pause,
                        contentDescription = stringResource(R.string.cloud_transfers_action_pause_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (snapshot.isAnyPaused) {
                IconButton(onClick = onResumeAll) {
                    Icon(
                        imageVector = AperireIcons.PlayArrow,
                        contentDescription = stringResource(R.string.cloud_transfers_action_resume_all),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (anyFinishedGlobal) {
                IconButton(onClick = onClearCompleted) {
                    Icon(
                        imageVector = AperireIcons.DeleteSweep,
                        contentDescription = stringResource(R.string.cloud_transfers_action_clear_finished),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        if (snapshot.tasks.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
            ) {
                AperireEmptyState(
                    title = stringResource(R.string.cloud_transfers_empty_title),
                    description = stringResource(R.string.cloud_transfers_empty_subtitle),
                    icon = AperireIcons.CloudDone,
                    decoration = AperireEmptyStateDecoration.Sparkles,
                )
            }
            return@AperireScaffold
        }

        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            if (snapshot.isAnyRunning || snapshot.isAnyPaused) {
                item(key = "_summary_card") {
                    TransferSummaryCard(
                        snapshot = snapshot,
                        onPauseAll = onPauseAll,
                        onResumeAll = onResumeAll,
                        onCancelAll = onCancelAll,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    )
                }
            }

            if (availableFilters.size > 2) {
                item(key = "_direction_filter") {
                    ButtonGroup(
                        items = availableFilters,
                        selectedItem = effectiveFilter,
                        onItemSelected = { selectedFilter = it },
                        variant = ButtonGroupVariant.Standard,
                        customIcon = { filter ->
                            Icon(
                                imageVector = when (filter) {
                                    CloudTransferFilter.All -> AperireIcons.SwapVert
                                    CloudTransferFilter.LocalImports -> AperireIcons.MenuBook
                                    CloudTransferFilter.Downloads -> AperireIcons.Download
                                    CloudTransferFilter.Uploads -> AperireIcons.Upload
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        itemLabel = { filter ->
                            when (filter) {
                                CloudTransferFilter.All -> stringResource(R.string.cloud_transfers_filter_all)
                                CloudTransferFilter.LocalImports -> stringResource(R.string.cloud_transfers_filter_imports)
                                CloudTransferFilter.Downloads -> stringResource(R.string.cloud_transfers_filter_downloads)
                                CloudTransferFilter.Uploads -> stringResource(R.string.cloud_transfers_filter_uploads)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    )
                }
            }

            if (filteredTasks.isEmpty()) {
                item(key = "_filtered_empty") {
                    AperireEmptySectionCard(
                        title = when (effectiveFilter) {
                            CloudTransferFilter.LocalImports -> stringResource(R.string.cloud_transfers_empty_imports)
                            CloudTransferFilter.Downloads -> stringResource(R.string.cloud_transfers_empty_downloads)
                            CloudTransferFilter.Uploads -> stringResource(R.string.cloud_transfers_empty_uploads)
                            CloudTransferFilter.All -> stringResource(R.string.cloud_transfers_empty_title)
                        },
                        description = stringResource(R.string.cloud_transfers_empty_subtitle),
                        icon = when (effectiveFilter) {
                            CloudTransferFilter.LocalImports -> AperireIcons.MenuBook
                            CloudTransferFilter.Downloads -> AperireIcons.CloudDownload
                            CloudTransferFilter.Uploads -> AperireIcons.CloudUpload
                            CloudTransferFilter.All -> AperireIcons.CloudDone
                        },
                    )
                }
            }

            if (runningTasks.isNotEmpty()) {
                item(key = "_header_running") {
                    SectionHeader(
                        title = stringResource(R.string.cloud_transfers_section_active, runningTasks.size),
                        animateNumbers = true,
                    )
                }
                segmentedGroup(
                    keyPrefix = "active_tasks",
                    bottomSpacing = 14.dp
                ) {
                    items(
                        items = runningTasks,
                        key = { it.taskId }
                    ) { task ->
                        CloudTransferTaskRow(
                            task = task,
                            onPause = { onPauseTask(task.taskId) },
                            onResume = { onResumeTask(task.taskId) },
                            onCancel = { onCancelTask(task.taskId) },
                            onRetry = { onRetryTask(task.taskId) },
                            onRemove = { onRemoveTask(task.taskId) },
                            onOpenBook = onOpenBook,
                            onOpenBookDetail = onOpenBookDetail,
                        )
                    }
                }
            }

            if (pausedTasks.isNotEmpty()) {
                item(key = "_header_paused") {
                    SectionHeaderRow(
                        title = stringResource(R.string.cloud_transfers_section_paused, pausedTasks.size),
                        actionLabel = stringResource(R.string.cloud_transfers_action_resume_all),
                        onActionClick = onResumeAll,
                    )
                }
                segmentedGroup(
                    keyPrefix = "paused_tasks",
                    bottomSpacing = 14.dp
                ) {
                    items(
                        items = pausedTasks,
                        key = { it.taskId }
                    ) { task ->
                        CloudTransferTaskRow(
                            task = task,
                            onPause = { onPauseTask(task.taskId) },
                            onResume = { onResumeTask(task.taskId) },
                            onCancel = { onCancelTask(task.taskId) },
                            onRetry = { onRetryTask(task.taskId) },
                            onRemove = { onRemoveTask(task.taskId) },
                            onOpenBook = onOpenBook,
                            onOpenBookDetail = onOpenBookDetail,
                        )
                    }
                }
            }

            if (failedTasks.isNotEmpty()) {
                item(key = "_header_failed") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(
                            title = stringResource(R.string.cloud_transfers_section_failed, failedTasks.size),
                            animateNumbers = true,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onRetryAllFailed) {
                                Text(stringResource(R.string.cloud_transfers_action_retry_all))
                            }
                            TextButton(onClick = onClearFailed) {
                                Text(stringResource(R.string.cloud_transfers_action_clear))
                            }
                        }
                    }
                }
                segmentedGroup(
                    keyPrefix = "failed_tasks",
                    bottomSpacing = 14.dp
                ) {
                    items(
                        items = failedTasks,
                        key = { it.taskId }
                    ) { task ->
                        CloudTransferTaskRow(
                            task = task,
                            onPause = { onPauseTask(task.taskId) },
                            onResume = { onResumeTask(task.taskId) },
                            onCancel = { onCancelTask(task.taskId) },
                            onRetry = { onRetryTask(task.taskId) },
                            onRemove = { onRemoveTask(task.taskId) },
                            onOpenBook = onOpenBook,
                            onOpenBookDetail = onOpenBookDetail,
                        )
                    }
                }
            }

            if (finishedTasks.isNotEmpty()) {
                item(key = "_header_finished") {
                    SectionHeaderRow(
                        title = stringResource(R.string.cloud_transfers_section_completed, finishedTasks.size),
                        actionLabel = stringResource(R.string.cloud_transfers_action_clear),
                        onActionClick = onClearCompleted,
                    )
                }
                segmentedGroup(
                    keyPrefix = "finished_tasks",
                    bottomSpacing = 24.dp
                ) {
                    items(
                        items = finishedTasks,
                        key = { it.taskId }
                    ) { task ->
                        CloudTransferTaskRow(
                            task = task,
                            onPause = { onPauseTask(task.taskId) },
                            onResume = { onResumeTask(task.taskId) },
                            onCancel = { onCancelTask(task.taskId) },
                            onRetry = { onRetryTask(task.taskId) },
                            onRemove = { onRemoveTask(task.taskId) },
                            onOpenBook = onOpenBook,
                            onOpenBookDetail = onOpenBookDetail,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeader(
            title = title,
            animateNumbers = true,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onActionClick) {
            Text(text = actionLabel)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferSummaryCard(
    snapshot: CloudTransferSnapshot,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRunning = snapshot.isAnyRunning
    val batch = snapshot.activeBatchTasks.filter { it.status != CloudTransferStatus.Cancelled }
    val doneCount = batch.count { it.status == CloudTransferStatus.Completed }
    val totalCount = batch.size.coerceAtLeast(snapshot.runningTasks.size + snapshot.pausedTasks.size)
    val rawProgress = snapshot.overallProgress
    val animatedProgress by animateFloatAsState(
        targetValue = (rawProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "summary_progress"
    )

    val activeTypeCount = listOf(
        snapshot.hasRunningDownloads,
        snapshot.hasRunningUploads,
        snapshot.hasRunningLocalImports,
    ).count { it }
    val summaryTitle = when {
        !isRunning -> stringResource(R.string.cloud_transfers_summary_paused, snapshot.pausedTasks.size)
        activeTypeCount > 1 ->
            stringResource(R.string.cloud_transfers_summary_transferring, doneCount, totalCount)
        snapshot.hasRunningUploads ->
            stringResource(R.string.cloud_transfers_summary_uploading, doneCount, totalCount)
        snapshot.hasRunningLocalImports ->
            stringResource(R.string.cloud_transfers_summary_importing, doneCount, totalCount)
        else ->
            stringResource(R.string.cloud_transfers_summary_downloading, doneCount, totalCount)
    }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AperireTickerText(
                        text = summaryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        label = "cloud_transfers_summary_title_ticker",
                    )
                    if (snapshot.batchTotalBytes > 0L) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${snapshot.batchTransferredBytes.formatFileSize()} / ${snapshot.batchTotalBytes.formatFileSize()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (rawProgress != null) {
                    AperireTickerText(
                        text = "${(rawProgress.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        label = "cloud_transfers_summary_percent_ticker",
                    )
                }
            }

            val summaryWaveAmplitude by animateFloatAsState(
                targetValue = if (isRunning) LINEAR_WAVE_AMPLITUDE else 0f,
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "summary_wave_amplitude"
            )
            if (isRunning && rawProgress == null) {
                LinearWavyProgressIndicator(
                    wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                    waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                    amplitude = LINEAR_WAVE_AMPLITUDE,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearWavyProgressIndicator(
                    progress = { animatedProgress },
                    color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    wavelength = LINEAR_DETERMINATE_WAVELENGTH,
                    waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
                    amplitude = { summaryWaveAmplitude },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isRunning) {
                    FilledTonalButton(
                        onClick = onPauseAll,
                        shape = PillShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.cloud_transfers_action_pause_all))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onResumeAll,
                        shape = PillShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = AperireIcons.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.cloud_transfers_action_resume_all))
                    }
                }

                OutlinedButton(
                    onClick = onCancelAll,
                    shape = PillShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.cloud_transfers_action_cancel_all))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloudTransferTaskRow(
    task: CloudTransferTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
) {
    val isUpload = task.direction == CloudTransferDirection.Upload
    val isLocalImport = task.direction == CloudTransferDirection.LocalImport
    val serviceLabel = task.extensionDownload?.extensionName ?: when (task.serviceType) {
        CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_source_webdav)
        CloudServiceType.S3 -> stringResource(R.string.cloud_import_source_s3)
        CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_source_google_drive)
        CloudServiceType.OneDrive -> stringResource(R.string.cloud_import_source_onedrive)
        null -> stringResource(R.string.cloud_transfers_source_local)
    }

    val statusSubtitle = when (task.status) {
        CloudTransferStatus.Queued -> {
            val queuedText = when (task.direction) {
                CloudTransferDirection.Upload -> stringResource(R.string.cloud_transfers_status_queued_upload)
                CloudTransferDirection.LocalImport -> stringResource(R.string.cloud_transfers_status_queued_import)
                CloudTransferDirection.Download -> stringResource(R.string.cloud_transfers_status_queued_download)
            }
            "$serviceLabel · $queuedText"
        }
        CloudTransferStatus.Downloading -> {
            val progressText = if (task.isUnitProgress) {
                stringResource(
                    R.string.discover_transfer_units_progress,
                    task.completedUnits,
                    task.totalUnits,
                )
            } else {
                formatTransferBytesText(
                    transferred = task.transferredBytes,
                    total = task.totalBytes,
                    fallback = stringResource(R.string.cloud_transfers_status_downloading)
                )
            }
            "$serviceLabel · $progressText"
        }
        CloudTransferStatus.Uploading -> {
            val bytesText = formatTransferBytesText(
                transferred = task.transferredBytes,
                total = task.totalBytes,
                fallback = stringResource(R.string.cloud_transfers_status_uploading)
            )
            "$serviceLabel · $bytesText"
        }
        CloudTransferStatus.Importing -> {
            val importingLabel = if (task.extensionDownload != null) {
                stringResource(R.string.discover_transfer_building_epub)
            } else {
                stringResource(R.string.cloud_transfers_status_importing)
            }
            "$serviceLabel · $importingLabel"
        }
        CloudTransferStatus.Paused -> {
            val pausedLabel = stringResource(R.string.cloud_transfers_status_paused)
            when {
                task.isUnitProgress && task.completedUnits > 0 -> {
                    val unitsText = stringResource(
                        R.string.discover_transfer_units_progress,
                        task.completedUnits,
                        task.totalUnits,
                    )
                    "$serviceLabel · $pausedLabel · $unitsText"
                }
                task.totalBytes > 0L && task.transferredBytes > 0L ->
                    "$serviceLabel · $pausedLabel · ${task.transferredBytes.formatFileSize()} / ${task.totalBytes.formatFileSize()}"
                else -> "$serviceLabel · $pausedLabel"
            }
        }
        CloudTransferStatus.Completed -> {
            val completedLabel = if (isUpload) {
                stringResource(R.string.cloud_transfers_status_uploaded)
            } else {
                stringResource(R.string.cloud_transfers_status_imported)
            }
            val sizePart = if (task.totalBytes > 0L) " · ${task.totalBytes.formatFileSize()}" else ""
            "$serviceLabel · $completedLabel$sizePart"
        }
        CloudTransferStatus.Failed -> {
            val reason = task.errorMessage?.takeIf { it.isNotBlank() }
                ?: when (task.direction) {
                    CloudTransferDirection.Upload -> stringResource(R.string.cloud_transfers_status_upload_failed)
                    CloudTransferDirection.LocalImport -> stringResource(R.string.cloud_transfers_status_import_failed)
                    CloudTransferDirection.Download -> stringResource(R.string.cloud_transfers_status_download_failed)
                }
            "$serviceLabel · $reason"
        }
        CloudTransferStatus.Cancelled -> "$serviceLabel · ${stringResource(R.string.cloud_transfers_status_cancelled)}"
    }

    val leadingContainerColor = when (task.status) {
        CloudTransferStatus.Completed -> MaterialTheme.colorScheme.primaryContainer
        CloudTransferStatus.Failed -> MaterialTheme.colorScheme.errorContainer
        CloudTransferStatus.Paused -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val leadingIconTint = when (task.status) {
        CloudTransferStatus.Completed -> MaterialTheme.colorScheme.onPrimaryContainer
        CloudTransferStatus.Failed -> MaterialTheme.colorScheme.onErrorContainer
        CloudTransferStatus.Paused -> MaterialTheme.colorScheme.onSecondaryContainer
        CloudTransferStatus.Downloading,
        CloudTransferStatus.Uploading,
        CloudTransferStatus.Importing -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val leadingIcon = when (task.status) {
        CloudTransferStatus.Completed -> AperireIcons.Check
        CloudTransferStatus.Failed -> AperireIcons.ErrorOutline
        CloudTransferStatus.Paused -> AperireIcons.Pause
        CloudTransferStatus.Queued -> AperireIcons.Schedule
        CloudTransferStatus.Importing -> AperireIcons.MenuBook
        CloudTransferStatus.Downloading -> AperireIcons.CloudDownload
        CloudTransferStatus.Uploading -> AperireIcons.CloudUpload
        CloudTransferStatus.Cancelled -> when (task.direction) {
            CloudTransferDirection.Upload -> AperireIcons.CloudUpload
            CloudTransferDirection.LocalImport -> AperireIcons.Folder
            CloudTransferDirection.Download -> AperireIcons.CloudDownload
        }
    }

    ExpressiveSegmentedListItem(
        onClick = {
            val bookId = task.bookId
            if (task.status == CloudTransferStatus.Completed && bookId != null) {
                onOpenBookDetail(bookId)
            }
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = leadingContainerColor,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = leadingIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        content = {
            Text(
                text = task.displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = statusSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == CloudTransferStatus.Failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                when (task.status) {
                    CloudTransferStatus.Downloading,
                    CloudTransferStatus.Uploading -> {
                        val p = task.progress
                        if (p != null) {
                            val animP by animateFloatAsState(
                                targetValue = p,
                                animationSpec = MotionTokens.SmoothPlacementFloat,
                                label = "task_progress_${task.taskId}"
                            )
                            LinearWavyProgressIndicator(
                                progress = { animP },
                                wavelength = LINEAR_DETERMINATE_WAVELENGTH,
                                waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
                                amplitude = { LINEAR_WAVE_AMPLITUDE },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearWavyProgressIndicator(
                                wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                                waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                                amplitude = LINEAR_WAVE_AMPLITUDE,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    CloudTransferStatus.Importing -> {
                        LinearWavyProgressIndicator(
                            wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                            waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                            amplitude = LINEAR_WAVE_AMPLITUDE,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    CloudTransferStatus.Paused -> if (!isLocalImport) {
                        val p = task.progress ?: 0f
                        LinearWavyProgressIndicator(
                            progress = { p },
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            wavelength = LINEAR_DETERMINATE_WAVELENGTH,
                            waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
                            amplitude = { 0f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> Unit
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (task.status) {
                    CloudTransferStatus.Queued,
                    CloudTransferStatus.Downloading,
                    CloudTransferStatus.Uploading -> {
                        IconButton(onClick = onPause) {
                            Icon(
                                imageVector = AperireIcons.Pause,
                                contentDescription = stringResource(R.string.cloud_transfers_action_pause),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.cloud_transfers_action_cancel),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    CloudTransferStatus.Importing -> Unit
                    CloudTransferStatus.Paused -> {
                        IconButton(onClick = onResume) {
                            Icon(
                                imageVector = AperireIcons.PlayArrow,
                                contentDescription = stringResource(R.string.cloud_transfers_action_resume),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.cloud_transfers_action_cancel),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    CloudTransferStatus.Failed,
                    CloudTransferStatus.Cancelled -> {
                        IconButton(onClick = onRetry) {
                            Icon(
                                imageVector = AperireIcons.Refresh,
                                contentDescription = stringResource(R.string.cloud_transfers_action_retry),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.cloud_transfers_action_remove),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    CloudTransferStatus.Completed -> {
                        task.bookId?.let { bookId ->
                            IconButton(onClick = { onOpenBook(bookId) }) {
                                Icon(
                                    imageVector = AperireIcons.MenuBook,
                                    contentDescription = stringResource(R.string.cloud_transfers_action_open_book),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.cloud_transfers_action_remove),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .let { base ->
                val bookId = task.bookId
                if (task.status == CloudTransferStatus.Completed && bookId != null) {
                    val context = LocalContext.current
                    base.onPressDownPrewarm(
                        onPressDown = { AppWarmupCoordinator.prewarmBookDetail(context, bookId) },
                        guardScroll = true
                    )
                } else {
                    base
                }
            }
    )
}

private fun formatTransferBytesText(
    transferred: Long,
    total: Long,
    fallback: String
): String = when {
    total > 0L -> "${transferred.formatFileSize()} / ${total.formatFileSize()}"
    transferred > 0L -> transferred.formatFileSize()
    else -> fallback
}
