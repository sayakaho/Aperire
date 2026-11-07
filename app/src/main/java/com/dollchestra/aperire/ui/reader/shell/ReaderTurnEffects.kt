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
import com.dollchestra.aperire.ui.reader.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.VolumeKeyDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 物理音量键翻页生命周期监听与副作用绑定组件。
 *
 * 监听全局 [VolumeKeyDispatcher] 分发的硬件音量加减按键，根据 [reverse]
 * 方向反转配置，向当前活动画布派发向后或向前翻页意图。
 */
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

/**
 * 定时自动翻页生命周期副作用组件。
 *
 * 当自动翻页功能开启、未处于临时暂停态（如正在呼出控制栏或未完成初始化），
 * 且页面生命周期处于 [Lifecycle.State.RESUMED] 活跃前台时，按设定间隔时间循环触发向后翻页。
 * 离开前台时自动挂起协程，杜绝后台空转。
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
