package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

private val AUTO_TURN_PRESET_SECONDS = listOf(3, 5, 10, 15, 20)

@Composable
fun ReaderAutoTurnPanel(
    enabled: Boolean,
    intervalSeconds: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onCommitIntervalSeconds: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val clamped = intervalSeconds.coerceIn(
        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
        ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
    )
    var previewInterval by remember(clamped) { mutableIntStateOf(clamped) }

    val commitStep: (Int) -> Unit = { target ->
        val next = target.coerceIn(
            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
        )
        if (next != previewInterval || next != clamped) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            previewInterval = next
            onCommitIntervalSeconds(next)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (enabled) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.reader_action_auto_turn),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.reader_settings_auto_turn_interval_val, previewInterval),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            AutoTurnToggleButton(
                enabled = enabled,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (previewInterval != clamped) {
                        onCommitIntervalSeconds(previewInterval)
                    }
                    onToggleEnabled(!enabled)
                }
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = { commitStep(previewInterval - 1) },
                enabled = previewInterval > ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = stringResource(R.string.reader_auto_turn_decrease_interval),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            val intervalSliderState = rememberSliderState(
                value = previewInterval.toFloat(),
                trackRange = ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS.toFloat()..ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS.toFloat()
            )
            LaunchedEffect(previewInterval) {
                val target = previewInterval.toFloat()
                if (intervalSliderState.value != target) {
                    intervalSliderState.value = target
                }
            }
            Slider(
                state = intervalSliderState,
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(
                        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
                        ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
                    )
                    intervalSliderState.value = next.toFloat()
                    if (next != previewInterval) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        previewInterval = next
                    }
                },
                onValueChangeFinished = {
                    onCommitIntervalSeconds(previewInterval)
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = { commitStep(previewInterval + 1) },
                enabled = previewInterval < ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.reader_auto_turn_increase_interval),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AUTO_TURN_PRESET_SECONDS.forEach { preset ->
                AutoTurnPresetChip(
                    seconds = preset,
                    selected = previewInterval == preset,
                    onClick = { commitStep(preset) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun AutoTurnToggleButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "auto_turn_toggle_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "auto_turn_toggle_content"
    )

    Surface(
        onClick = onClick,
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.height(32.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = if (enabled) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = stringResource(
                    if (enabled) R.string.reader_auto_turn_stop else R.string.reader_auto_turn_start
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun AutoTurnPresetChip(
    seconds: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "auto_turn_preset_container_$seconds"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "auto_turn_preset_content_$seconds"
    )

    Surface(
        onClick = onClick,
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.height(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.reader_settings_auto_turn_interval_val, seconds),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}
