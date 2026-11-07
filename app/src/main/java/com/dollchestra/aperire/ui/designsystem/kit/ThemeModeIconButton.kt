package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

/**
 * 全局主题模式切换按钮，支持跟随系统、浅色与深色循环切换。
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

@Preview(name = "Theme Mode Icon Button - System / Light", showBackground = true)
@Composable
private fun ThemeModeIconButtonPreview() {
    AperireTheme {
        Row(modifier = Modifier.padding(16.dp)) {
            ThemeModeIconButton(
                darkMode = DarkModePreference.System,
                onToggle = {}
            )
            ThemeModeIconButton(
                darkMode = DarkModePreference.Light,
                onToggle = {}
            )
        }
    }
}

@Preview(name = "Theme Mode Icon Button - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ThemeModeIconButtonDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Row(modifier = Modifier.padding(16.dp)) {
            ThemeModeIconButton(
                darkMode = DarkModePreference.Dark,
                onToggle = {}
            )
        }
    }
}

