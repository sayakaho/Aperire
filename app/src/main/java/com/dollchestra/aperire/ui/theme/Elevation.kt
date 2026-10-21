package com.dollchestra.aperire.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 复合海拔高度规范模型。
 *
 * @property tonal 驱动 Material 3 表面色调叠加的逻辑海拔高度 [Dp]
 * @property shadow 驱动渲染管线绘制投影轮廓的物理阴影海拔高度 [Dp]
 */
@Immutable
data class ElevationLevel(
    val tonal: Dp,
    val shadow: Dp
)

/**
 * Material 3 Expressive 悬浮外壳与表面物理海拔令牌集合。
 */
object ElevationTokens {
    /** 基础卡片与内容分块层级（Level 1：Tonal 1dp, Shadow 2dp）。 */
    val Card = ElevationLevel(tonal = 1.dp, shadow = 2.dp)

    /** 对话框与弹出层级（Dialog / Popup：Tonal 6dp, Shadow 6dp）。 */
    val Dialog = ElevationLevel(tonal = 6.dp, shadow = 6.dp)

    /** 紧凑型分类坞与快捷滑条层级（Compact Floating Dock：Tonal 6dp, Shadow 6dp）。 */
    val CompactDock = ElevationLevel(tonal = 6.dp, shadow = 6.dp)

    /** 顶部沉浸浮动栏与悬浮提示气泡层级（Floating Bar / Bubble：Tonal 6dp, Shadow 8dp）。 */
    val FloatingBar = ElevationLevel(tonal = 6.dp, shadow = 8.dp)

    /** 常驻浮动导航坞与设置坞层级（Elevated Floating Dock：Tonal 8dp, Shadow 10dp）。 */
    val ElevatedDock = ElevationLevel(tonal = 8.dp, shadow = 10.dp)

    /** 展开态高层级浮动控制台与模态设置浮层（Modal Focus Dock：Tonal 8dp, Shadow 12dp）。 */
    val ModalDock = ElevationLevel(tonal = 8.dp, shadow = 12.dp)
}
