package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.OverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * 抽屉内嵌列表的嵌套滚动隔离连接，防止内层滚动穿透触发外层 BottomSheet 折叠。
 */
@Composable
fun rememberIsolatedNestedScrollConnection(
    overscrollEffect: OverscrollEffect?,
    isolateNestedScroll: Boolean
): NestedScrollConnection {
    val currentOverscrollEffect by rememberUpdatedState(overscrollEffect)
    val currentIsolateNestedScroll by rememberUpdatedState(isolateNestedScroll)

    return remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y != 0f && (currentIsolateNestedScroll || source == NestedScrollSource.SideEffect)) {
                    currentOverscrollEffect?.applyToScroll(available, source) { Offset.Zero }
                    return Offset(x = 0f, y = available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity
            ): Velocity {
                if (available.y != 0f && currentIsolateNestedScroll) {
                    currentOverscrollEffect?.applyToFling(available) { Velocity.Zero }
                    return Velocity(x = 0f, y = available.y)
                }
                return Velocity.Zero
            }
        }
    }
}
