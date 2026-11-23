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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.CloudDownloadStatus
import com.dollchestra.aperire.domain.library.CloudDownloadTask
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

private val LINEAR_DETERMINATE_WAVELENGTH = 36.dp
private val LINEAR_DETERMINATE_WAVE_SPEED = 16.dp
private val LINEAR_INDETERMINATE_WAVELENGTH = 24.dp
private val LINEAR_INDETERMINATE_WAVE_SPEED = 12.dp
private const val LINEAR_WAVE_AMPLITUDE = 0.8f

@Composable
fun CloudDownloadsScreen(
    onBack: () -> Unit,
    onOpenBook: (Long) -> Unit = {},
    onOpenBookDetail: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val transferManager = remember(context) {
        AppDataRegistry.cloudImportTransferManager(context.applicationContext)
    }
    val snapshot by transferManager.snapshot.collectAsStateWithLifecycle()

    CloudDownloadsContent(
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
fun CloudDownloadsContent(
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
    val runningTasks = snapshot.runningTasks
    val pausedTasks = snapshot.pausedTasks
    val failedTasks = snapshot.failedTasks
    val completedTasks = snapshot.completedTasks
    val cancelledTasks = snapshot.cancelledTasks
    val finishedTasks = remember(completedTasks, cancelledTasks) { completedTasks + cancelledTasks }

    AperireScaffold(
        title = stringResource(R.string.cloud_downloads_title),
        collapsingTitle = true,
        onBack = onBack,
        actions = {
            if (snapshot.isAnyRunning) {
                IconButton(onClick = onPauseAll) {
                    Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = stringResource(R.string.cloud_downloads_action_pause_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (snapshot.isAnyPaused) {
                IconButton(onClick = onResumeAll) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cloud_downloads_action_resume_all),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (finishedTasks.isNotEmpty()) {
                IconButton(onClick = onClearCompleted) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = stringResource(R.string.cloud_downloads_action_clear_finished),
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
                ExpressiveEmptyState(
                    title = stringResource(R.string.cloud_downloads_empty_title),
                    description = stringResource(R.string.cloud_downloads_empty_subtitle),
                    icon = Icons.Rounded.CloudDone,
                    decoration = EmptyStateDecoration.Sparkles,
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
                            .padding(bottom = 16.dp)
                    )
                }
            }

            if (runningTasks.isNotEmpty()) {
                item(key = "_header_running") {
                    SectionHeader(title = stringResource(R.string.cloud_downloads_section_active, runningTasks.size))
                }
                segmentedGroup(
                    keyPrefix = "active_tasks",
                    bottomSpacing = 14.dp
                ) {
                    items(
                        items = runningTasks,
                        key = { it.taskId }
                    ) { task ->
                        CloudDownloadTaskRow(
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
                        title = stringResource(R.string.cloud_downloads_section_paused, pausedTasks.size),
                        actionLabel = stringResource(R.string.cloud_downloads_action_resume_all),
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
                        CloudDownloadTaskRow(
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
                            title = stringResource(R.string.cloud_downloads_section_failed, failedTasks.size),
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onRetryAllFailed) {
                                Text(stringResource(R.string.cloud_downloads_action_retry_all))
                            }
                            TextButton(onClick = onClearFailed) {
                                Text(stringResource(R.string.cloud_downloads_action_clear))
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
                        CloudDownloadTaskRow(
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
                        title = stringResource(R.string.cloud_downloads_section_completed, finishedTasks.size),
                        actionLabel = stringResource(R.string.cloud_downloads_action_clear),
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
                        CloudDownloadTaskRow(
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
        SectionHeader(title = title, modifier = Modifier.weight(1f))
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
    val batch = snapshot.activeBatchTasks.filter { it.status != CloudDownloadStatus.Cancelled }
    val doneCount = batch.count { it.status == CloudDownloadStatus.Completed }
    val totalCount = batch.size.coerceAtLeast(snapshot.runningTasks.size + snapshot.pausedTasks.size)
    val rawProgress = snapshot.overallProgress
    val animatedProgress by animateFloatAsState(
        targetValue = (rawProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "summary_progress"
    )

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
                    Text(
                        text = if (isRunning) {
                            stringResource(R.string.cloud_downloads_summary_downloading, doneCount, totalCount)
                        } else {
                            stringResource(R.string.cloud_downloads_summary_paused, snapshot.pausedTasks.size)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (snapshot.batchTotalBytes > 0L) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${snapshot.batchDownloadedBytes.formatFileSize()} / ${snapshot.batchTotalBytes.formatFileSize()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (rawProgress != null) {
                    Text(
                        text = "${(animatedProgress * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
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
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.cloud_downloads_action_pause_all))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onResumeAll,
                        shape = PillShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.cloud_downloads_action_resume_all))
                    }
                }

                OutlinedButton(
                    onClick = onCancelAll,
                    shape = PillShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.cloud_downloads_action_cancel_all))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloudDownloadTaskRow(
    task: CloudDownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
) {
    val serviceLabel = when (task.source.serviceType) {
        CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_source_webdav)
        CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_source_google_drive)
    }

    val statusSubtitle = when (task.status) {
        CloudDownloadStatus.Queued -> "$serviceLabel · ${stringResource(R.string.cloud_downloads_status_queued)}"
        CloudDownloadStatus.Downloading -> {
            val bytesText = if (task.totalBytes > 0L) {
                "${task.downloadedBytes.formatFileSize()} / ${task.totalBytes.formatFileSize()}"
            } else if (task.downloadedBytes > 0L) {
                task.downloadedBytes.formatFileSize()
            } else {
                stringResource(R.string.cloud_downloads_status_downloading)
            }
            "$serviceLabel · $bytesText"
        }
        CloudDownloadStatus.Importing -> "$serviceLabel · ${stringResource(R.string.cloud_downloads_status_importing)}"
        CloudDownloadStatus.Paused -> {
            val bytesText = if (task.totalBytes > 0L) {
                "${task.downloadedBytes.formatFileSize()} / ${task.totalBytes.formatFileSize()}"
            } else {
                stringResource(R.string.cloud_downloads_status_paused)
            }
            "$serviceLabel · ${stringResource(R.string.cloud_downloads_status_paused)} · $bytesText"
        }
        CloudDownloadStatus.Completed -> {
            val sizePart = if (task.totalBytes > 0L) " · ${task.totalBytes.formatFileSize()}" else ""
            "$serviceLabel · ${stringResource(R.string.cloud_downloads_status_completed)}$sizePart"
        }
        CloudDownloadStatus.Failed -> {
            val reason = task.errorMessage?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.cloud_downloads_status_failed)
            "$serviceLabel · $reason"
        }
        CloudDownloadStatus.Cancelled -> "$serviceLabel · ${stringResource(R.string.cloud_downloads_status_cancelled)}"
    }

    val leadingContainerColor = when (task.status) {
        CloudDownloadStatus.Completed -> MaterialTheme.colorScheme.primaryContainer
        CloudDownloadStatus.Failed -> MaterialTheme.colorScheme.errorContainer
        CloudDownloadStatus.Paused -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val leadingIconTint = when (task.status) {
        CloudDownloadStatus.Completed -> MaterialTheme.colorScheme.onPrimaryContainer
        CloudDownloadStatus.Failed -> MaterialTheme.colorScheme.onErrorContainer
        CloudDownloadStatus.Paused -> MaterialTheme.colorScheme.onSecondaryContainer
        CloudDownloadStatus.Downloading,
        CloudDownloadStatus.Importing -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val leadingIcon = when (task.status) {
        CloudDownloadStatus.Completed -> Icons.Rounded.Check
        CloudDownloadStatus.Failed -> Icons.Rounded.ErrorOutline
        CloudDownloadStatus.Paused -> Icons.Rounded.Pause
        CloudDownloadStatus.Queued -> Icons.Rounded.Schedule
        CloudDownloadStatus.Importing -> Icons.AutoMirrored.Filled.MenuBook
        CloudDownloadStatus.Downloading,
        CloudDownloadStatus.Cancelled -> Icons.Rounded.CloudDownload
    }

    ExpressiveSegmentedListItem(
        onClick = {
            val bookId = task.importedBookId
            if (task.status == CloudDownloadStatus.Completed && bookId != null) {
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
                    color = if (task.status == CloudDownloadStatus.Failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                when (task.status) {
                    CloudDownloadStatus.Downloading -> {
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
                    CloudDownloadStatus.Importing -> {
                        LinearWavyProgressIndicator(
                            wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                            waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                            amplitude = LINEAR_WAVE_AMPLITUDE,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    CloudDownloadStatus.Paused -> {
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
                    CloudDownloadStatus.Queued,
                    CloudDownloadStatus.Downloading -> {
                        IconButton(onClick = onPause) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = stringResource(R.string.cloud_downloads_action_pause),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cloud_downloads_action_cancel),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    CloudDownloadStatus.Importing -> Unit
                    CloudDownloadStatus.Paused -> {
                        IconButton(onClick = onResume) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cloud_downloads_action_resume),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cloud_downloads_action_cancel),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    CloudDownloadStatus.Failed,
                    CloudDownloadStatus.Cancelled -> {
                        IconButton(onClick = onRetry) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cloud_downloads_action_retry),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cloud_downloads_action_remove),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    CloudDownloadStatus.Completed -> {
                        task.importedBookId?.let { bookId ->
                            IconButton(onClick = { onOpenBook(bookId) }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = stringResource(R.string.cloud_downloads_action_open_book),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cloud_downloads_action_remove),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
