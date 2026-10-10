package com.dollchestra.aperire.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 复合海拔规范定义（色调映射海拔与物理阴影海拔）
 */
@Immutable
data class ElevationLevel(
    val tonal: Dp,
    val shadow: Dp
)

/**
 * Material 3 Expressive 悬浮外壳与表面物理海拔令牌
 */
object ElevationTokens {
    /** 基础卡片与内容分块 (Level 1) */
    val Card = ElevationLevel(tonal = 1.dp, shadow = 2.dp)

    /** 对话框、浮动选项与弹出层 (Dialog / Popup) */
    val Dialog = ElevationLevel(tonal = 6.dp, shadow = 6.dp)

    /** 紧凑型分类坞与快捷滑条 (Compact Floating Dock) */
    val CompactDock = ElevationLevel(tonal = 6.dp, shadow = 6.dp)

    /** 顶部沉浸浮动栏与悬浮提示气泡 (Floating Bar / Bubble) */
    val FloatingBar = ElevationLevel(tonal = 6.dp, shadow = 8.dp)

    /** 常驻浮动导航坞、顶部沉浸栏与设置坞 (Elevated Floating Dock) */
    val ElevatedDock = ElevationLevel(tonal = 8.dp, shadow = 10.dp)

    /** 展开态高层级浮动控制台与设置浮层 (Modal Focus Dock) */
    val ModalDock = ElevationLevel(tonal = 8.dp, shadow = 12.dp)
}
