package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsErrorReason
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import java.util.Locale
import kotlin.math.roundToInt

private val TTS_TIMER_PRESETS_MIN = listOf(0, 15, 30, 60)
private const val TTS_SPEED_STEP = 0.1f

private enum class TtsExpandedPicker {
    None,
    Engine,
    Voice
}

// region 1. Dock 内联朗读控制面板

@Composable
fun ReaderTtsPanel(
    state: TtsPlaybackState,
    isCurrentBookActive: Boolean,
    onEnsureCatalogLoaded: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onLocateCurrentSentence: () -> Unit,
    onCommitSpeechRate: (Float) -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onSelectEngine: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        onEnsureCatalogLoaded()
    }

    val haptic = LocalHapticFeedback.current
    val clampedRate = state.speechRate.coerceIn(
        ReadingSettings.MIN_TTS_SPEECH_RATE,
        ReadingSettings.MAX_TTS_SPEECH_RATE
    )
    var previewRate by remember(clampedRate) { mutableFloatStateOf(clampedRate) }
    var expandedPicker by remember { mutableStateOf(TtsExpandedPicker.None) }

    val commitRate: (Float) -> Unit = { raw ->
        val snapped = snapSpeechRate(raw)
        if (snapped != previewRate || snapped != clampedRate) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            previewRate = snapped
            onCommitSpeechRate(snapped)
        }
    }

    val isPlayingThisBook = isCurrentBookActive && state.isPlaying
    val isPreparingThisBook = isCurrentBookActive && state.status == TtsPlaybackStatus.Preparing

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.reader_action_read_aloud),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = stringResource(R.string.reader_tts_speed_val, formatSpeechRate(previewRate)),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (state.sleepTimerRemainingSec > 0) {
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = formatTimerRemaining(state.sleepTimerRemainingSec),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (state.isActive) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onStop()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.reader_tts_stop),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        val currentSegmentText = if (isCurrentBookActive) state.currentSegment?.text.orEmpty() else ""
        when {
            state.status == TtsPlaybackStatus.Error && state.errorReason != null -> {
                Text(
                    text = stringResource(errorMessageRes(state.errorReason)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            isPreparingThisBook -> {
                Text(
                    text = stringResource(R.string.reader_tts_status_preparing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            currentSegmentText.isNotBlank() -> {
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLocateCurrentSentence()
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = stringResource(R.string.reader_tts_auto_follow),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = currentSegmentText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = { commitRate(previewRate - TTS_SPEED_STEP) },
                enabled = previewRate > ReadingSettings.MIN_TTS_SPEECH_RATE,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = stringResource(R.string.reader_tts_decrease_speed),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            val speedSliderState = rememberSliderState(
                value = previewRate,
                trackRange = ReadingSettings.MIN_TTS_SPEECH_RATE..ReadingSettings.MAX_TTS_SPEECH_RATE
            )
            LaunchedEffect(previewRate) {
                if (speedSliderState.value != previewRate) {
                    speedSliderState.value = previewRate
                }
            }
            Slider(
                state = speedSliderState,
                onValueChange = { raw ->
                    val snapped = snapSpeechRate(raw)
                    speedSliderState.value = snapped
                    if (snapped != previewRate) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        previewRate = snapped
                    }
                },
                onValueChangeFinished = {
                    onCommitSpeechRate(previewRate)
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
                onClick = { commitRate(previewRate + TTS_SPEED_STEP) },
                enabled = previewRate < ReadingSettings.MAX_TTS_SPEECH_RATE,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.reader_tts_increase_speed),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = stringResource(R.string.reader_tts_sleep_timer),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            TTS_TIMER_PRESETS_MIN.forEach { minutes ->
                val selected = state.sleepTimerMinutes == minutes
                val label = if (minutes == 0) {
                    stringResource(R.string.reader_tts_timer_off)
                } else {
                    stringResource(R.string.reader_tts_timer_minutes, minutes)
                }
                TtsSelectableChip(
                    label = label,
                    selected = selected,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectSleepTimer(minutes)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPrevSentence()
                },
                enabled = isCurrentBookActive && state.isActive,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.reader_tts_prev_sentence),
                    modifier = Modifier.size(22.dp)
                )
            }

            TtsPrimaryPlayButton(
                isPlaying = isPlayingThisBook,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTogglePlayPause()
                },
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onNextSentence()
                },
                enabled = isCurrentBookActive && state.isActive,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.reader_tts_next_sentence),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        val currentEngineLabel = state.availableEngines
            .firstOrNull { it.packageName == state.activeEnginePackage }
            ?.label
            ?: stringResource(R.string.reader_tts_system_default)
        val currentVoiceLabel = state.availableVoices
            .firstOrNull { it.id == state.activeVoiceId }
            ?.displayName
            ?: stringResource(R.string.reader_tts_system_default)

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TtsPickerTrigger(
                icon = Icons.Default.Tune,
                label = stringResource(R.string.reader_tts_engine),
                value = currentEngineLabel,
                expanded = expandedPicker == TtsExpandedPicker.Engine,
                onClick = {
                    expandedPicker = if (expandedPicker == TtsExpandedPicker.Engine) {
                        TtsExpandedPicker.None
                    } else {
                        TtsExpandedPicker.Engine
                    }
                },
                modifier = Modifier.weight(1f)
            )
            TtsPickerTrigger(
                icon = Icons.Default.RecordVoiceOver,
                label = stringResource(R.string.reader_tts_voice),
                value = currentVoiceLabel,
                expanded = expandedPicker == TtsExpandedPicker.Voice,
                onClick = {
                    expandedPicker = if (expandedPicker == TtsExpandedPicker.Voice) {
                        TtsExpandedPicker.None
                    } else {
                        TtsExpandedPicker.Voice
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedVisibility(
            visible = expandedPicker != TtsExpandedPicker.None,
            enter = expandVertically(animationSpec = MotionTokens.smoothPlacement()) +
                fadeIn(animationSpec = MotionTokens.smoothPlacement()),
            exit = shrinkVertically(animationSpec = MotionTokens.smoothPlacement()) +
                fadeOut(animationSpec = MotionTokens.smoothPlacement())
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                when (expandedPicker) {
                    TtsExpandedPicker.Engine -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            item(key = "engine_default") {
                                TtsPickerOptionRow(
                                    title = stringResource(R.string.reader_tts_system_default),
                                    subtitle = null,
                                    selected = state.activeEnginePackage.isBlank(),
                                    onClick = {
                                        onSelectEngine("")
                                        expandedPicker = TtsExpandedPicker.None
                                    }
                                )
                            }
                            items(
                                items = state.availableEngines,
                                key = { it.packageName }
                            ) { engine ->
                                TtsPickerOptionRow(
                                    title = engine.label,
                                    subtitle = engine.packageName,
                                    selected = state.activeEnginePackage == engine.packageName,
                                    onClick = {
                                        onSelectEngine(engine.packageName)
                                        expandedPicker = TtsExpandedPicker.None
                                    }
                                )
                            }
                        }
                    }
                    TtsExpandedPicker.Voice -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            item(key = "voice_default") {
                                TtsPickerOptionRow(
                                    title = stringResource(R.string.reader_tts_system_default),
                                    subtitle = null,
                                    selected = state.activeVoiceId.isBlank(),
                                    onClick = {
                                        onSelectVoice("")
                                        expandedPicker = TtsExpandedPicker.None
                                    }
                                )
                            }
                            items(
                                items = state.availableVoices,
                                key = { it.id }
                            ) { voice ->
                                val subtitle = if (voice.isNetworkRequired) {
                                    "${voice.localeTag} · ${stringResource(R.string.reader_tts_voice_online_tag)}"
                                } else {
                                    voice.localeTag
                                }
                                TtsPickerOptionRow(
                                    title = voice.displayName,
                                    subtitle = subtitle,
                                    selected = state.activeVoiceId == voice.id,
                                    onClick = {
                                        onSelectVoice(voice.id)
                                        expandedPicker = TtsExpandedPicker.None
                                    }
                                )
                            }
                        }
                    }
                    TtsExpandedPicker.None -> Unit
                }
            }
        }
    }
}

// endregion

// region 2. 沉浸式底部迷你朗读条

@Composable
fun ReaderTtsMiniBar(
    visible: Boolean,
    state: TtsPlaybackState,
    onOpenPanel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { it }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = DockMetrics.BottomMargin),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                onClick = onOpenPanel,
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )

                    val caption = when (state.status) {
                        TtsPlaybackStatus.Preparing -> stringResource(R.string.reader_tts_status_preparing)
                        TtsPlaybackStatus.Paused -> stringResource(R.string.reader_tts_status_paused)
                        else -> state.currentSegment?.text?.ifBlank { state.chapterTitle }
                            ?: state.chapterTitle
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePlayPause()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isPlaying) R.string.reader_tts_pause else R.string.reader_tts_play
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStop()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.reader_tts_stop),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region 3. 子控件与格式化工具

@Composable
private fun TtsPrimaryPlayButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = MotionTokens.snappyToggle(),
        label = "tts_play_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = MotionTokens.snappyToggle(),
        label = "tts_play_content"
    )

    Surface(
        onClick = onClick,
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.height(38.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    fadeIn(MotionTokens.snappyToggle()).togetherWith(fadeOut(MotionTokens.snappyToggle()))
                },
                label = "tts_play_icon"
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(if (isPlaying) R.string.reader_tts_pause else R.string.reader_tts_play),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TtsSelectableChip(
    label: String,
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
        label = "tts_chip_container_$label"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "tts_chip_content_$label"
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
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TtsPickerTrigger(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (expanded) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "tts_picker_trigger_$label"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        modifier = modifier.height(40.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun TtsPickerOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun snapSpeechRate(raw: Float): Float {
    val clamped = raw.coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE)
    return (clamped * 20f).roundToInt() / 20f
}

private fun formatSpeechRate(rate: Float): String {
    val rounded = (rate * 100f).roundToInt()
    return when {
        rounded % 100 == 0 -> String.format(Locale.US, "%.1f", rate)
        rounded % 10 == 0 -> String.format(Locale.US, "%.1f", rate)
        else -> String.format(Locale.US, "%.2f", rate)
    }
}

private fun formatTimerRemaining(totalSeconds: Int): String {
    val clamped = totalSeconds.coerceAtLeast(0)
    val minutes = clamped / 60
    val seconds = clamped % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

private fun errorMessageRes(reason: TtsErrorReason): Int = when (reason) {
    TtsErrorReason.EngineInitFailed -> R.string.reader_tts_error_engine_init
    TtsErrorReason.NoReadableContent -> R.string.reader_tts_error_no_content
    TtsErrorReason.SynthesisFailed -> R.string.reader_tts_error_synthesis
}

// endregion
