package com.dollchestra.aperire.ui.reader

import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val MIN_AUTO_TURN_INTERVAL_SECONDS = 3
private const val MAX_AUTO_TURN_INTERVAL_SECONDS = 30
private const val MILLIS_PER_SECOND = 1000L
private const val SYSTEM_BRIGHTNESS_MAX = 255f

fun interface VolumeKeyDispatcher {
    fun setListener(listener: ((keyCode: Int, isDown: Boolean) -> Boolean)?)
}

val LocalVolumeKeyDispatcher = staticCompositionLocalOf<VolumeKeyDispatcher?> { null }

class VolumeKeyManager : VolumeKeyDispatcher {
    private var listener: ((keyCode: Int, isDown: Boolean) -> Boolean)? = null

    override fun setListener(listener: ((keyCode: Int, isDown: Boolean) -> Boolean)?) {
        this.listener = listener
    }

    fun handleKeyEvent(keyCode: Int, isDown: Boolean): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return listener?.invoke(keyCode, isDown) == true
        }
        return false
    }
}

@Composable
fun ReaderVolumeKeyEffect(
    enabled: Boolean,
    reverse: Boolean,
    volumeDispatcher: VolumeKeyDispatcher? = LocalVolumeKeyDispatcher.current,
    onTurnPage: (forward: Boolean) -> Unit
) {
    val currentOnTurnPage by rememberUpdatedState(onTurnPage)
    DisposableEffect(volumeDispatcher, enabled, reverse) {
        if (enabled && volumeDispatcher != null) {
            volumeDispatcher.setListener { keyCode, isDown ->
                if (isDown) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_VOLUME_UP -> {
                            currentOnTurnPage(!reverse)
                            true
                        }
                        KeyEvent.KEYCODE_VOLUME_DOWN -> {
                            currentOnTurnPage(reverse)
                            true
                        }
                        else -> false
                    }
                } else {
                    true
                }
            }
        }
        onDispose {
            volumeDispatcher?.setListener(null)
        }
    }
}

@Composable
fun ReaderAutoTurnEffect(
    enabled: Boolean,
    intervalSeconds: Int,
    paused: Boolean,
    onTurnPage: () -> Unit
) {
    val currentOnTurnPage by rememberUpdatedState(onTurnPage)
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = event.targetState.isAtLeast(Lifecycle.State.RESUMED)
        }
        isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(enabled, intervalSeconds, paused, isResumed) {
        if (enabled && !paused && isResumed) {
            val intervalMs = intervalSeconds.coerceIn(
                MIN_AUTO_TURN_INTERVAL_SECONDS,
                MAX_AUTO_TURN_INTERVAL_SECONDS
            ) * MILLIS_PER_SECOND
            while (isActive) {
                delay(intervalMs)
                currentOnTurnPage()
            }
        }
    }
}

fun readSystemBrightnessFraction(context: Context): Float? {
    val raw = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrNull() ?: return null
    if (raw < 0) return null
    return (raw / SYSTEM_BRIGHTNESS_MAX).coerceIn(
        ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
        ReadingSettings.MAX_CUSTOM_BRIGHTNESS
    )
}

@Composable
fun ReaderBrightnessEffect(
    followSystem: Boolean,
    brightness: Float
) {
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }

    DisposableEffect(window) {
        val originalBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        onDispose {
            val targetWindow = window ?: return@onDispose
            val params = targetWindow.attributes
            if (params.screenBrightness != originalBrightness) {
                params.screenBrightness = originalBrightness
                targetWindow.attributes = params
            }
        }
    }

    LaunchedEffect(window, followSystem, brightness) {
        val targetWindow = window ?: return@LaunchedEffect
        val targetBrightness = if (followSystem) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            brightness.coerceIn(
                ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            )
        }
        val params = targetWindow.attributes
        if (params.screenBrightness != targetBrightness) {
            params.screenBrightness = targetBrightness
            targetWindow.attributes = params
        }
    }
}
