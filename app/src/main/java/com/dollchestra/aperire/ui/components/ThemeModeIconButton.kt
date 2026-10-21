package com.dollchestra.aperire.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.ui.settings.labelRes

/**
 * MD3E 规范全局主题模式切换按钮（跟随系统 -> 浅色 -> 深色循环切换）。
 *
 * 配备带有小三角指示（Caret）的动态说明 Tooltip。
 *
 * @param darkMode 当前生效的暗色主题偏好枚举 [DarkModePreference]
 * @param onToggle 用户点击图标时的循环切换回调
 * @param modifier 外部布局修饰符
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThemeModeIconButton(
    darkMode: DarkModePreference,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (darkMode) {
        DarkModePreference.System -> Icons.Default.BrightnessAuto
        DarkModePreference.Light -> Icons.Default.LightMode
        DarkModePreference.Dark -> Icons.Default.DarkMode
    }
    val tooltipText = stringResource(
        R.string.appearance_theme_mode_toggle,
        stringResource(darkMode.labelRes)
    )

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip(
                caretShape = TooltipDefaults.caretShape()
            ) {
                Text(tooltipText)
            }
        },
        state = rememberTooltipState()
    ) {
        IconButton(
            onClick = onToggle,
            modifier = modifier
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltipText
            )
        }
    }
}
