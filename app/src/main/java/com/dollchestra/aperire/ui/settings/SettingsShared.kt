package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.previewColorsForStyle

internal const val SETTINGS_FLOW_STOP_TIMEOUT_MS = 5_000L
internal const val BYTES_PER_MIB = 1024L * 1024L
internal const val BYTES_PER_MIB_FLOAT = 1024f * 1024f

internal fun Throwable.describe(): String =
    message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

@Composable
internal fun BusyButtonIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    strokeWidth: Dp = 2.dp,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        strokeWidth = strokeWidth,
        color = LocalContentColor.current,
    )
}

@Composable
internal fun StyleFourZoneSwatch(
    seedColor: Color,
    style: PaletteStylePreference,
    specVersion: ColorSpecVersion,
    contrastLevel: ContrastLevelPreference,
    tertiarySeedColor: Color?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    discSize: Dp = 18.dp,
    coreSize: Dp = 7.dp,
) {
    val effectiveTertiary = if (style == PaletteStylePreference.Cmf) tertiarySeedColor else null
    val previewColors = remember(seedColor, style, specVersion, contrastLevel, effectiveTertiary) {
        previewColorsForStyle(
            seed = seedColor,
            style = style,
            specVersion = specVersion,
            contrastLevel = contrastLevel,
            tertiarySeedColor = effectiveTertiary,
        )
    }
    FourZoneSquareSwatch(
        colors = previewColors,
        isSelected = false,
        size = size,
        discSize = discSize,
        coreSize = coreSize,
        modifier = modifier,
    )
}
