package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import kotlin.math.abs
import kotlin.math.roundToInt

private val ValueOverlayBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))

private val RainbowBrush = Brush.horizontalGradient(
    listOf(
        Color(0xFFFF0000), // 0 Red
        Color(0xFFFFFF00), // 60 Yellow
        Color(0xFF00FF00), // 120 Green
        Color(0xFF00FFFF), // 180 Cyan
        Color(0xFF0000FF), // 240 Blue
        Color(0xFFFF00FF), // 300 Magenta
        Color(0xFFFF0000)  // 360 Red
    )
)

private val CursorShadowColor = Color.Black.copy(alpha = 0.5f)

/**
 * 将 Compose [Color] 转换为 HSV 浮点数组（[0] 为色相 0~360f，[1] 为饱和度 0~1f，[2] 为明度 0~1f）。
 */
fun colorToHsv(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue

    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min

    val v = max
    val s = if (max == 0f) 0f else delta / max

    val h = when {
        delta == 0f -> 0f
        max == r -> ((g - b) / delta).let { if (it < 0f) it + 6f else it } * 60f
        max == g -> (((b - r) / delta) + 2f) * 60f
        else -> (((r - g) / delta) + 4f) * 60f
    }

    return floatArrayOf(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
}

/**
 * 根据 HSV 三要素生成 Compose [Color]。
 */
fun hsvToColor(hue: Float, saturation: Float, value: Float): Color {
    val h = (hue % 360f).let { if (it < 0f) it + 360f else it }
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)

    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c

    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }

    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f
    )
}

/**
 * 统一颜色选择器对话框，集成 HSV 调色板、滑块组与 HEX 输入。
 */
@Composable
fun ColorPickerDialog(
    title: String,
    initialColorHex: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    val initialColor = remember(initialColorHex) { parseHexColor(initialColorHex) }
    val initialHsv = remember(initialColor) { colorToHsv(initialColor) }

    var hue by rememberSaveable { mutableFloatStateOf(initialHsv[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initialHsv[1]) }
    var value by rememberSaveable { mutableFloatStateOf(initialHsv[2]) }
    var hexInput by rememberSaveable { mutableStateOf(initialColor.toHex()) }

    val currentColor = remember(hue, saturation, value) {
        hsvToColor(hue, saturation, value)
    }

    Dialog(
        onDismissRequest = currentOnDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = modifier
                .fillMaxWidth(0.92f)
                .widthIn(min = 280.dp, max = 460.dp)
                .padding(vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // 1. 标题
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 2. 颜色选择器内容画板主体
                ColorPickerContent(
                    hue = hue,
                    onHueChange = { newHue ->
                        hue = newHue
                        hexInput = hsvToColor(newHue, saturation, value).toHex()
                    },
                    saturation = saturation,
                    onSaturationChange = { newSat ->
                        saturation = newSat
                        hexInput = hsvToColor(hue, newSat, value).toHex()
                    },
                    value = value,
                    onValueChange = { newVal ->
                        value = newVal
                        hexInput = hsvToColor(hue, saturation, newVal).toHex()
                    },
                    currentColor = currentColor,
                    hexInput = hexInput,
                    onHexInputChange = { newHexText ->
                        hexInput = newHexText
                        val clean = newHexText.trim().removePrefix("#")
                        if (clean.length == 6) {
                            val parsed = parseHexColor(clean)
                            val hsv = colorToHsv(parsed)
                            hue = hsv[0]
                            saturation = hsv[1]
                            value = hsv[2]
                        }
                    }
                )

                Spacer(modifier = Modifier.height(24.dp))

                // 3. 底部操作按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = currentOnDismiss) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            currentOnConfirm(currentColor.toHex())
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.action_confirm),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * 独立的颜色选择器交互面板，提供 2D 画板与 HSV 滑块控制。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ColorPickerContent(
    hue: Float,
    onHueChange: (Float) -> Unit,
    saturation: Float,
    onSaturationChange: (Float) -> Unit,
    value: Float,
    onValueChange: (Float) -> Unit,
    currentColor: Color,
    hexInput: String,
    onHexInputChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueColor = remember(hue) {
        hsvToColor(hue, 1f, 1f)
    }

    val currentOnSaturationChange by rememberUpdatedState(onSaturationChange)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val hueThumbInteractionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 顶部当前所选颜色动态预览色块
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(currentColor)
        )

        // 2D HSV 饱和度-明度交互画板（绘制阶段渐变缓存）
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .clip(RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        currentOnSaturationChange((down.position.x / size.width).coerceIn(0f, 1f))
                        currentOnValueChange((1f - (down.position.y / size.height)).coerceIn(0f, 1f))
                        drag(down.id) { change ->
                            change.consume()
                            currentOnSaturationChange((change.position.x / size.width).coerceIn(0f, 1f))
                            currentOnValueChange((1f - (change.position.y / size.height)).coerceIn(0f, 1f))
                        }
                    }
                }
                .drawWithCache {
                    val satBrush = Brush.horizontalGradient(listOf(Color.White, hueColor))
                    val outerStroke = 3.dp.toPx()
                    val innerStroke = 2.dp.toPx()
                    val outerRadius = 11.dp.toPx()
                    val innerRadius = 10.dp.toPx()

                    onDrawBehind {
                        // 1. 横向渐变：白色 -> 当前纯色相
                        drawRect(brush = satBrush)

                        // 2. 纵向渐变覆盖：透明 -> 纯黑色
                        drawRect(brush = ValueOverlayBrush)

                        // 3. 高对比度环形准心游标 (外圈暗影 + 内圈高光白)
                        val cx = saturation * size.width
                        val cy = (1f - value) * size.height
                        val centerOffset = Offset(cx, cy)

                        drawCircle(
                            color = CursorShadowColor,
                            radius = outerRadius,
                            center = centerOffset,
                            style = Stroke(width = outerStroke)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = innerRadius,
                            center = centerOffset,
                            style = Stroke(width = innerStroke)
                        )
                    }
                }
        )

        // 色相控制区 (Hue Slider)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.color_picker_hue),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "${hue.roundToInt()}°",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Slider(
                value = hue,
                onValueChange = onHueChange,
                valueRange = 0f..360f,
                track = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(RainbowBrush)
                    )
                },
                thumb = {
                    SliderDefaults.Thumb(
                        interactionSource = hueThumbInteractionSource,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 饱和度控制区 (Saturation Slider)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.color_picker_saturation),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "${(saturation * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Slider(
                value = saturation,
                onValueChange = onSaturationChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 亮度控制区 (Brightness Slider)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.color_picker_brightness),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "${(value * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // HEX 颜色输入框
        OutlinedTextField(
            value = hexInput,
            onValueChange = { input ->
                val filtered = input.filter { it == '#' || it in "0123456789ABCDEFabcdef" }.take(7).uppercase()
                val formatted = if (filtered.isNotEmpty() && !filtered.startsWith("#")) "#$filtered" else filtered
                onHexInputChange(formatted)
            },
            label = { Text("#RRGGBB") },
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.25f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Preview(name = "Color Picker Content - Normal", showBackground = true, widthDp = 360)
@Composable
private fun ColorPickerContentPreview() {
    AperireTheme {
        var hue by remember { mutableFloatStateOf(210f) }
        var saturation by remember { mutableFloatStateOf(0.8f) }
        var value by remember { mutableFloatStateOf(0.9f) }
        var hexInput by remember { mutableStateOf("#2E86DE") }
        val currentColor = remember(hue, saturation, value) { hsvToColor(hue, saturation, value) }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(16.dp)
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                ColorPickerContent(
                    hue = hue,
                    onHueChange = { hue = it },
                    saturation = saturation,
                    onSaturationChange = { saturation = it },
                    value = value,
                    onValueChange = { value = it },
                    currentColor = currentColor,
                    hexInput = hexInput,
                    onHexInputChange = { hexInput = it }
                )
            }
        }
    }
}

@Preview(name = "Color Picker Content - Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ColorPickerContentDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var hue by remember { mutableFloatStateOf(340f) }
        var saturation by remember { mutableFloatStateOf(0.7f) }
        var value by remember { mutableFloatStateOf(0.95f) }
        var hexInput by remember { mutableStateOf("#F368E0") }
        val currentColor = remember(hue, saturation, value) { hsvToColor(hue, saturation, value) }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(16.dp)
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                ColorPickerContent(
                    hue = hue,
                    onHueChange = { hue = it },
                    saturation = saturation,
                    onSaturationChange = { saturation = it },
                    value = value,
                    onValueChange = { value = it },
                    currentColor = currentColor,
                    hexInput = hexInput,
                    onHexInputChange = { hexInput = it }
                )
            }
        }
    }
}

