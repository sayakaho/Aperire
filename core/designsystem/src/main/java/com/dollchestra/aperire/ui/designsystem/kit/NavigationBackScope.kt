package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.NavigationEventState
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner

@Immutable
private data class WindowNavigationBackScope(
    val hostWindowOwner: NavigationEventDispatcherOwner?,
    val enabled: Boolean,
)

private val LocalWindowNavigationBackScope = compositionLocalOf<WindowNavigationBackScope?> { null }

/**
 * 为舞台槽位或标签页建立同窗口返回作用域；[enabled] 为 `false` 时自动级联禁用同窗口子树内的返回处理器。
 *
 * 刻意不覆写 [androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner]，
 * 避免 `ModalBottomSheet`、`Dialog` 等独立 `ComponentDialog` 窗口的子组合继承宿主窗口的分发器，
 * 导致弹窗获焦后系统返回手势无法派发至弹窗自身。
 */
@Composable
fun NavigationBackScope(
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val currentWindowOwner = LocalView.current.findViewTreeNavigationEventDispatcherOwner()
    val parentScope = LocalWindowNavigationBackScope.current
    val parentEnabled = if (parentScope != null && parentScope.hostWindowOwner === currentWindowOwner) {
        parentScope.enabled
    } else {
        true
    }
    val currentScope = remember(currentWindowOwner, parentEnabled, enabled) {
        WindowNavigationBackScope(
            hostWindowOwner = currentWindowOwner,
            enabled = parentEnabled && enabled,
        )
    }
    CompositionLocalProvider(
        LocalWindowNavigationBackScope provides currentScope,
        content = content,
    )
}

@Composable
fun isNavigationBackScopeEnabled(): Boolean {
    val scope = LocalWindowNavigationBackScope.current ?: return true
    val currentWindowOwner = LocalView.current.findViewTreeNavigationEventDispatcherOwner()
    return if (scope.hostWindowOwner === currentWindowOwner) scope.enabled else true
}

@Composable
fun ScopedNavigationBackHandler(
    state: NavigationEventState<out NavigationEventInfo>,
    isBackEnabled: Boolean = true,
    onBackCancel: () -> Unit = {},
    onBackComplete: () -> Unit,
) {
    val effectiveEnabled = isBackEnabled && isNavigationBackScopeEnabled()
    NavigationBackHandler(
        state = state,
        isBackEnabled = effectiveEnabled,
        onBackCancelled = onBackCancel,
        onBackCompleted = onBackComplete,
    )
}
