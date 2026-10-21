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
 * 物理音量键翻页生命周期监听与副作用绑定组件。
 *
 * 监听全局 [VolumeKeyDispatcher] 分发的硬件音量加减按键，根据 [reverse]
 * 方向反转配置，向当前活动画布派发向后或向前翻页意图。
 *
 * @param volumeDispatcher 全局音量按键事件分发器；若为 null 则静默不生效
 * @param enabled 是否启用音量按键翻页
 * @param reverse 是否反转音量键方向（即音量加翻下一页、音量减翻上一页）
 * @param onTurnPage 触发翻页时的回调函数，`forward = true` 代表向后翻页（下一页），`false` 代表向前翻页（上一页）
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
 * 定时自动翻页生命周期副作用组件。
 *
 * 当自动翻页功能开启、未处于临时暂停态（如正在呼出控制栏或未完成初始化），
 * 且页面生命周期处于 [Lifecycle.State.RESUMED] 活跃前台时，按设定间隔时间循环触发向后翻页。
 * 离开前台时自动挂起协程，杜绝后台空转。
 *
 * @param enabled 是否开启定时自动翻页
 * @param intervalSeconds 自动翻页间隔秒数（生效范围限制在 3 ~ 30 秒）
 * @param paused 当前是否因呼出菜单或首屏加载中而临时暂停翻页
 * @param onTurnPage 到达翻页间隔触发时的执行回调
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
