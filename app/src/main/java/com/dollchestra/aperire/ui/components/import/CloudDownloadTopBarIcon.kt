package com.dollchestra.aperire.ui.components.import

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.CloudTopBarIndicatorState
import com.dollchestra.aperire.domain.library.CloudTransferSnapshot
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.delay

private val RING_SIZE = 32.dp
private val CENTER_ICON_SIZE = 15.dp
private val RING_STROKE_WIDTH = 2.6.dp
private val RING_WAVELENGTH = 12.dp
private val RING_WAVE_SPEED = 4.dp
private const val RING_WAVE_AMPLITUDE = 0.4f
private const val COMPLETION_HOLD_DURATION_MS = 2000L
private const val ENTER_FADE_MS = 200
private const val EXIT_FADE_MS = 160
private const val ICON_SWAP_DURATION_MS = 180
private const val DOWNLOAD_BOB_PERIOD_MS = 1500
private const val DOWNLOAD_BOB_DISTANCE_DP = 1.0f
private const val COMPLETION_PULSE_SCALE = 1.14f

/**
 * 独立订阅全局云端下载队列快照的 TopAppBar 入口，将高频字节进度刷新隔离在图标内部，避免触发父级页面整树重组。
 */
@Composable
fun CloudDownloadTopBarAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val transferManager = remember(context) {
        AppDataRegistry.cloudImportTransferManager(context.applicationContext)
    }
    val snapshot by transferManager.snapshot.collectAsStateWithLifecycle()
    CloudDownloadTopBarIcon(
        snapshot = snapshot,
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * 主界面与设置子界面 TopAppBar 全局云端下载进度指示图标（MD3E 环形 Wavy 进度条 + 中心态图标）。
 *
 * 仅在存在活跃下载、已暂停任务、未处理失败项或刚完成过渡期时展开显示，进度环与真实传输字节进度严格对齐：
 * - [CloudTopBarIndicatorState.Downloading]：MD3E 动态波浪进度环 + 中心微动下载箭头；
 * - [CloudTopBarIndicatorState.Paused]：真实进度静止环（波幅收敛至 0）+ 中心暂停图标；
 * - [CloudTopBarIndicatorState.Completed]：满环 + 中心切换对勾并轻弹性脉冲，停留后自动退场；
 * - [CloudTopBarIndicatorState.CompletedWithErrors]：错误色环（反映真实完成比例）+ 中心警示图标，常驻至用户处理。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudDownloadTopBarIcon(
    snapshot: CloudTransferSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rawState = snapshot.indicatorState
    var dismissedCompletionToken by remember { mutableLongStateOf(0L) }
    var lastDisplayedState by remember { mutableStateOf(CloudTopBarIndicatorState.Downloading) }

    val isVisible = when (rawState) {
        CloudTopBarIndicatorState.Hidden -> false
        CloudTopBarIndicatorState.Completed -> snapshot.batchCompletionToken > dismissedCompletionToken
        CloudTopBarIndicatorState.Downloading,
        CloudTopBarIndicatorState.Paused,
        CloudTopBarIndicatorState.CompletedWithErrors -> true
    }

    if (isVisible) {
        lastDisplayedState = rawState
    }

    val completionPulse = remember { Animatable(1f) }
    LaunchedEffect(rawState, snapshot.batchCompletionToken) {
        if (rawState == CloudTopBarIndicatorState.Completed &&
            snapshot.batchCompletionToken > dismissedCompletionToken
        ) {
            completionPulse.snapTo(1f)
            completionPulse.animateTo(
                targetValue = COMPLETION_PULSE_SCALE,
                animationSpec = MotionTokens.snappyToggle()
            )
            completionPulse.animateTo(
                targetValue = 1f,
                animationSpec = MotionTokens.bouncyInteractive()
            )
            delay(COMPLETION_HOLD_DURATION_MS)
            dismissedCompletionToken = snapshot.batchCompletionToken
        }
    }

    val contentDescription = when (lastDisplayedState) {
        CloudTopBarIndicatorState.Downloading -> stringResource(R.string.cloud_downloads_indicator_downloading_cd)
        CloudTopBarIndicatorState.Paused -> stringResource(R.string.cloud_downloads_indicator_paused_cd)
        CloudTopBarIndicatorState.Completed -> stringResource(R.string.cloud_downloads_indicator_completed_cd)
        CloudTopBarIndicatorState.CompletedWithErrors -> stringResource(R.string.cloud_downloads_indicator_failed_cd)
        CloudTopBarIndicatorState.Hidden -> stringResource(R.string.cloud_downloads_title)
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = expandHorizontally(
            animationSpec = MotionTokens.bouncyInteractive(),
            expandFrom = Alignment.End
        ) + scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            initialScale = 0.72f
        ) + fadeIn(
            animationSpec = tween(durationMillis = ENTER_FADE_MS)
        ),
        exit = shrinkHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            shrinkTowards = Alignment.End
        ) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = 0.72f
        ) + fadeOut(
            animationSpec = tween(durationMillis = EXIT_FADE_MS)
        ),
        modifier = modifier
    ) {
        val displayState = if (isVisible) rawState else lastDisplayedState
        val targetProgress = when (displayState) {
            CloudTopBarIndicatorState.Completed -> 1f
            CloudTopBarIndicatorState.Downloading,
            CloudTopBarIndicatorState.Paused,
            CloudTopBarIndicatorState.CompletedWithErrors -> snapshot.overallProgress ?: 0f
            CloudTopBarIndicatorState.Hidden -> 0f
        }
        val animatedProgress by animateFloatAsState(
            targetValue = targetProgress.coerceIn(0f, 1f),
            animationSpec = MotionTokens.SmoothPlacementFloat,
            label = "cloud_download_ring_progress"
        )
        val ringColor by animateColorAsState(
            targetValue = when (displayState) {
                CloudTopBarIndicatorState.Downloading,
                CloudTopBarIndicatorState.Completed -> MaterialTheme.colorScheme.primary
                CloudTopBarIndicatorState.Paused -> MaterialTheme.colorScheme.secondary
                CloudTopBarIndicatorState.CompletedWithErrors -> MaterialTheme.colorScheme.error
                CloudTopBarIndicatorState.Hidden -> MaterialTheme.colorScheme.primary
            },
            animationSpec = tween(durationMillis = ICON_SWAP_DURATION_MS),
            label = "cloud_download_ring_color"
        )
        val trackColor by animateColorAsState(
            targetValue = when (displayState) {
                CloudTopBarIndicatorState.CompletedWithErrors -> MaterialTheme.colorScheme.errorContainer
                CloudTopBarIndicatorState.Completed -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            },
            animationSpec = tween(durationMillis = ICON_SWAP_DURATION_MS),
            label = "cloud_download_track_color"
        )

        val density = LocalDensity.current
        val strokePx = with(density) { RING_STROKE_WIDTH.toPx() }
        val ringStroke = remember(strokePx) {
            Stroke(width = strokePx, cap = StrokeCap.Round)
        }

        val isDownloadingIndeterminate =
            displayState == CloudTopBarIndicatorState.Downloading && snapshot.overallProgress == null
        val waveAmplitude by animateFloatAsState(
            targetValue = if (displayState == CloudTopBarIndicatorState.Downloading) RING_WAVE_AMPLITUDE else 0f,
            animationSpec = MotionTokens.SmoothPlacementFloat,
            label = "cloud_download_wave_amplitude"
        )

        IconButton(
            onClick = onClick,
            modifier = Modifier.graphicsLayer {
                val scale = completionPulse.value
                scaleX = scale
                scaleY = scale
            }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(RING_SIZE)
            ) {
                if (isDownloadingIndeterminate) {
                    CircularWavyProgressIndicator(
                        color = ringColor,
                        trackColor = trackColor,
                        stroke = ringStroke,
                        trackStroke = ringStroke,
                        wavelength = RING_WAVELENGTH,
                        waveSpeed = RING_WAVE_SPEED,
                        amplitude = RING_WAVE_AMPLITUDE,
                        modifier = Modifier.size(RING_SIZE)
                    )
                } else {
                    CircularWavyProgressIndicator(
                        progress = { animatedProgress },
                        color = ringColor,
                        trackColor = trackColor,
                        stroke = ringStroke,
                        trackStroke = ringStroke,
                        wavelength = RING_WAVELENGTH,
                        waveSpeed = RING_WAVE_SPEED,
                        amplitude = { progress ->
                            if (progress <= 0.01f || progress >= 0.99f) 0f else waveAmplitude
                        },
                        modifier = Modifier.size(RING_SIZE)
                    )
                }

                AnimatedContent(
                    targetState = displayState,
                    transitionSpec = {
                        (scaleIn(
                            animationSpec = MotionTokens.snappyToggle(),
                            initialScale = 0.6f
                        ) + fadeIn(animationSpec = tween(ICON_SWAP_DURATION_MS)))
                            .togetherWith(
                                scaleOut(
                                    animationSpec = tween(120),
                                    targetScale = 0.6f
                                ) + fadeOut(animationSpec = tween(120))
                            )
                    },
                    label = "cloud_download_center_icon"
                ) { state ->
                    when (state) {
                        CloudTopBarIndicatorState.Downloading -> {
                            val infiniteTransition = rememberInfiniteTransition(label = "download_arrow_bob")
                            val bobOffsetDp by infiniteTransition.animateFloat(
                                initialValue = -DOWNLOAD_BOB_DISTANCE_DP * 0.4f,
                                targetValue = DOWNLOAD_BOB_DISTANCE_DP,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(
                                        durationMillis = DOWNLOAD_BOB_PERIOD_MS,
                                        easing = LinearEasing
                                    ),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "download_arrow_y"
                            )
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier
                                    .size(CENTER_ICON_SIZE)
                                    .graphicsLayer {
                                        translationY = with(density) { bobOffsetDp.dp.toPx() }
                                    }
                            )
                        }
                        CloudTopBarIndicatorState.Paused -> {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                        }
                        CloudTopBarIndicatorState.Completed -> {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                        }
                        CloudTopBarIndicatorState.CompletedWithErrors -> {
                            Icon(
                                imageVector = Icons.Rounded.PriorityHigh,
                                contentDescription = contentDescription,
                                tint = ringColor,
                                modifier = Modifier.size(CENTER_ICON_SIZE)
                            )
                        }
                        CloudTopBarIndicatorState.Hidden -> Unit
                    }
                }
            }
        }
    }
}
