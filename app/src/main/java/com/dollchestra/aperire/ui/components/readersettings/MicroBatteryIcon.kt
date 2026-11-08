package com.dollchestra.aperire.ui.components.readersettings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 状态栏原生微缩电池图符组件。
 */
@Composable
fun MicroBatteryIcon(
    level: Int,
    isCharging: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(width = 18.dp, height = 9.dp)) {
        val strokeWidthPx = 1.dp.toPx()
        val cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        val bodyWidth = size.width - 2.5.dp.toPx()
        val bodyHeight = size.height

        drawRoundRect(
            color = color,
            topLeft = Offset(0f, 0f),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = cornerRadius,
            style = Stroke(width = strokeWidthPx)
        )

        val capWidth = 1.5.dp.toPx()
        val capHeight = bodyHeight * 0.45f
        val capTop = (bodyHeight - capHeight) / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyWidth + 0.5.dp.toPx(), capTop),
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(0.8.dp.toPx(), 0.8.dp.toPx())
        )

        val fillPadding = 1.5.dp.toPx()
        val maxFillWidth = (bodyWidth - fillPadding * 2f).coerceAtLeast(0f)
        val fillWidth = (maxFillWidth * (level / 100f)).coerceIn(0f, maxFillWidth)
        val fillHeight = (bodyHeight - fillPadding * 2f).coerceAtLeast(0f)

        if (fillWidth > 0f && fillHeight > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(fillPadding, fillPadding),
                size = Size(fillWidth, fillHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

fun getFormattedTime(): String {
    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    return formatter.format(Date())
}
