package com.dollchestra.aperire.ui.reader.shell

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.VolumeKeyDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 硬件音量键翻页生命周期副作用
 *
 * 监听硬件音量键，根据设置的方向反转规则，向当前活动画布派发翻页意图 (forward)。
 */
@Composable
fun ReaderVolumeKeyEffect(
    volumeDispatcher: VolumeKeyDispatcher?,
    enabled: Boolean,
    reverse: Boolean,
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

/**
 * 定时自动翻页生命周期副作用
 *
 * 当自动翻页开启、未处于暂停状态且生命周期处于 RESUMED 时，按设定秒数间隔定时触发向下翻页。
 * 离开前台（锁屏、退后台、切应用）时自动挂起，绝不在后台空转翻书。
 */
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
            val intervalMs = intervalSeconds.coerceIn(3, 30) * 1000L
            while (isActive) {
                delay(intervalMs)
                currentOnTurnPage()
            }
        }
    }
}
