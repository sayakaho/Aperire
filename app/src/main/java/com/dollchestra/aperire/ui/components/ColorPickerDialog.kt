package com.dollchestra.aperire.ui.components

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.parseHexColor
import com.dollchestra.aperire.ui.theme.toHex
import kotlin.math.abs
import kotlin.math.roundToInt


/**
 * 将 Compose [Color] 转换为 HSV 浮点数组。
 *
 * @param color 待转换的原始 [Color]
 * @return 长度为 3 的浮点数组：[0] 为色相 Hue (0~360f)，[1] 为饱和度 Saturation (0~1f)，[2] 为明度 Value (0~1f)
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
 *
 * @param hue 色相值（0~360f）
 * @param saturation 饱和度比率（0~1f）
 * @param value 明度比率（0~1f）
 * @return 对应的 Compose [Color] 实例（不透明度固定为 1f）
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
 * 通用 Material 3 Expressive 颜色选择器对话框。
 *
 * 包含：标题、顶部当前色预览条、2D HSV 饱和度-明度画板、色相彩虹滑块、饱和度滑块、亮度滑块、HEX 编码输入框与取消/确定按钮。
 *
 * @param title 对话框主标题
 * @param initialColorHex 初始颜色 HEX 字符串（如 "#FF0000" 或 "FF0000"）
 * @param onConfirm 用户确认选取颜色时的回调，回传标准化 6 位 HEX 字符串（如 "#FF0000"）
 * @param onDismiss 用户点击取消或关闭遮罩时的回调
 * @param modifier 外部布局修饰符
 */
@Composable
fun ColorPickerDialog(
    title: String,
    initialColorHex: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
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
        onDismissRequest = onDismiss,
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
                        if (clean.length == 6 && clean.all { it in "0123456789ABCDEFabcdef" }) {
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
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            onConfirm(currentColor.toHex())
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
 * 独立的颜色选择器交互面板。
 *
 * 可供对话框或任意抽屉、全屏设置页复用。
 *
 * @param hue 当前色相值（0~360f）
 * @param onHueChange 色相值滑动变更回调
 * @param saturation 当前饱和度值（0~1f）
 * @param onSaturationChange 饱和度滑动变更回调
 * @param value 当前明度值（0~1f）
 * @param onValueChange 明度滑动变更回调
 * @param currentColor 根据 HSV 实时合成的当前目标颜色
 * @param hexInput 当前文本输入框中的 HEX 字符串
 * @param onHexInputChange HEX 文本输入框变更回调
 * @param modifier 外部布局修饰符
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

    val rainbowBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xFFFF0000), // 0 Red
                Color(0xFFFFFF00), // 60 Yellow
                Color(0xFF00FF00), // 120 Green
                Color(0xFF00FFFF), // 180 Cyan
                Color(0xFF0000FF), // 240 Blue
                Color(0xFFFF00FF), // 300 Magenta
                Color(0xFFFF0000)  // 360 Red
            )
        )
    }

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

        // 2D HSV 饱和度-明度交互画板
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .clip(RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        onSaturationChange((down.position.x / size.width).coerceIn(0f, 1f))
                        onValueChange((1f - (down.position.y / size.height)).coerceIn(0f, 1f))
                        drag(down.id) { change ->
                            change.consume()
                            onSaturationChange((change.position.x / size.width).coerceIn(0f, 1f))
                            onValueChange((1f - (change.position.y / size.height)).coerceIn(0f, 1f))
                        }
                    }
                }
        ) {
            // 1. 横向渐变：白色 -> 当前纯色相
            val satBrush = Brush.horizontalGradient(
                colors = listOf(Color.White, hueColor),
                startX = 0f,
                endX = size.width
            )
            drawRect(brush = satBrush)

            // 2. 纵向渐变覆盖：透明 -> 纯黑色
            val valBrush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = 0f,
                endY = size.height
            )
            drawRect(brush = valBrush)

            // 3. 高对比度环形准心游标 (外圈暗影 + 内圈高光白)
            val cx = saturation * size.width
            val cy = (1f - value) * size.height
            val centerOffset = Offset(cx, cy)

            drawCircle(
                color = Color.Black.copy(alpha = 0.5f),
                radius = 11.dp.toPx(),
                center = centerOffset,
                style = Stroke(width = 3.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = 10.dp.toPx(),
                center = centerOffset,
                style = Stroke(width = 2.dp.toPx())
            )
        }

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
                            .background(rainbowBrush)
                    )
                },
                thumb = {
                    SliderDefaults.Thumb(
                        interactionSource = remember { MutableInteractionSource() },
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
