package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val currentColor = remember(hue, saturation, value) { hsvToColor(hue, saturation, value) }

    val updateHsv: (Float, Float, Float) -> Unit = { h, s, v ->
        hue = h
        saturation = s
        value = v
        hexInput = hsvToColor(h, s, v).toHex()
    }

    Dialog(
        onDismissRequest = currentOnDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = ExpressiveShapes.extraLarge,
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
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(16.dp))

                ColorPickerContent(
                    hue = hue,
                    onHueChange = { updateHsv(it, saturation, value) },
                    saturation = saturation,
                    onSaturationChange = { updateHsv(hue, it, value) },
                    value = value,
                    onValueChange = { updateHsv(hue, saturation, it) },
                    onSaturationAndValueChange = { s, v -> updateHsv(hue, s, v) },
                    currentColor = currentColor,
                    hexInput = hexInput,
                    onHexInputChange = { newHexText ->
                        hexInput = newHexText
                        val clean = newHexText.trim().removePrefix("#")
                        if (clean.length == 6) {
                            parseOptionalHexColor(clean)?.let { parsed ->
                                val hsv = colorToHsv(parsed)
                                hue = hsv[0]
                                saturation = hsv[1]
                                value = hsv[2]
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = currentOnDismiss,
                        shape = PillShape
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { currentOnConfirm(currentColor.toHex()) },
                        shape = PillShape
                    ) {
                        Text(
                            text = stringResource(R.string.action_confirm),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    modifier: Modifier = Modifier,
    onSaturationAndValueChange: ((Float, Float) -> Unit)? = null
) {
    val hueColor = remember(hue) {
        hsvToColor(hue, 1f, 1f)
    }

    val currentOnSaturationChange by rememberUpdatedState(onSaturationChange)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnSaturationAndValueChange by rememberUpdatedState(onSaturationAndValueChange)
    val hueThumbInteractionSource = remember { MutableInteractionSource() }
    val hueSliderState = rememberSyncedSliderState(value = hue, trackRange = 0f..360f)
    val saturationSliderState = rememberSyncedSliderState(value = saturation, trackRange = 0f..1f)
    val valueSliderState = rememberSyncedSliderState(value = value, trackRange = 0f..1f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(ExpressiveShapes.medium)
                .background(currentColor)
        )

        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .clip(ExpressiveShapes.large)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val sat = (down.position.x / size.width).coerceIn(0f, 1f)
                        val v = (1f - (down.position.y / size.height)).coerceIn(0f, 1f)
                        val combined = currentOnSaturationAndValueChange
                        if (combined != null) {
                            combined(sat, v)
                        } else {
                            currentOnSaturationChange(sat)
                            currentOnValueChange(v)
                        }

                        drag(down.id) { change ->
                            change.consume()
                            val dragSat = (change.position.x / size.width).coerceIn(0f, 1f)
                            val dragV = (1f - (change.position.y / size.height)).coerceIn(0f, 1f)
                            if (combined != null) {
                                combined(dragSat, dragV)
                            } else {
                                currentOnSaturationChange(dragSat)
                                currentOnValueChange(dragV)
                            }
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
                        drawRect(brush = satBrush)
                        drawRect(brush = ValueOverlayBrush)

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
                HsvValueBadge(text = "${hue.roundToInt()}°")
            }
            Slider(
                state = hueSliderState,
                onValueChange = { newHue ->
                    hueSliderState.value = newHue
                    onHueChange(newHue)
                },
                interactionSource = hueThumbInteractionSource,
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
                HsvValueBadge(text = "${(saturation * 100).roundToInt()}%")
            }
            Slider(
                state = saturationSliderState,
                onValueChange = { newSaturation ->
                    saturationSliderState.value = newSaturation
                    onSaturationChange(newSaturation)
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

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
                HsvValueBadge(text = "${(value * 100).roundToInt()}%")
            }
            Slider(
                state = valueSliderState,
                onValueChange = { newValue ->
                    valueSliderState.value = newValue
                    onValueChange(newValue)
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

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
            shape = ExpressiveShapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.25f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberSyncedSliderState(
    value: Float,
    trackRange: ClosedFloatingPointRange<Float>,
): SliderState {
    val state = rememberSliderState(value = value, trackRange = trackRange)
    SideEffect {
        if (state.value != value) {
            state.value = value
        }
    }
    return state
}

@Composable
private fun HsvValueBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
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
        var currentColor by remember { mutableStateOf(hsvToColor(hue, saturation, value)) }

        Surface(
            shape = ExpressiveShapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(16.dp)
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                ColorPickerContent(
                    hue = hue,
                    onHueChange = {
                        hue = it
                        val c = hsvToColor(it, saturation, value)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    saturation = saturation,
                    onSaturationChange = {
                        saturation = it
                        val c = hsvToColor(hue, it, value)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    value = value,
                    onValueChange = {
                        value = it
                        val c = hsvToColor(hue, saturation, it)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    onSaturationAndValueChange = { s, v ->
                        saturation = s
                        value = v
                        val c = hsvToColor(hue, s, v)
                        currentColor = c
                        hexInput = c.toHex()
                    },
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
        var currentColor by remember { mutableStateOf(hsvToColor(hue, saturation, value)) }

        Surface(
            shape = ExpressiveShapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(16.dp)
        ) {
            Box(modifier = Modifier.padding(16.dp)) {
                ColorPickerContent(
                    hue = hue,
                    onHueChange = {
                        hue = it
                        val c = hsvToColor(it, saturation, value)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    saturation = saturation,
                    onSaturationChange = {
                        saturation = it
                        val c = hsvToColor(hue, it, value)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    value = value,
                    onValueChange = {
                        value = it
                        val c = hsvToColor(hue, saturation, it)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    onSaturationAndValueChange = { s, v ->
                        saturation = s
                        value = v
                        val c = hsvToColor(hue, s, v)
                        currentColor = c
                        hexInput = c.toHex()
                    },
                    currentColor = currentColor,
                    hexInput = hexInput,
                    onHexInputChange = { hexInput = it }
                )
            }
        }
    }
}

// region 4. 色彩模型转换与渐变画笔
private val ValueOverlayBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black))

private val RainbowBrush = Brush.horizontalGradient(
    listOf(
        Color(0xFFFF0000),
        Color(0xFFFFFF00),
        Color(0xFF00FF00),
        Color(0xFF00FFFF),
        Color(0xFF0000FF),
        Color(0xFFFF00FF),
        Color(0xFFFF0000)
    )
)

private val CursorShadowColor = Color.Black.copy(alpha = 0.5f)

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
// endregion
