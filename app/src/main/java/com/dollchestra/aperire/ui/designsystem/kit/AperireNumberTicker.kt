package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

private const val TABULAR_FIGURES_FEATURE = "tnum"

@Composable
fun AperireNumberTicker(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    tabularFigures: Boolean = true,
    label: String = "aperire_number_ticker",
) {
    AperireNumberTicker(
        value = value.toLong(),
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
        tabularFigures = tabularFigures,
        label = label,
    )
}

@Composable
fun AperireNumberTicker(
    value: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    tabularFigures: Boolean = true,
    label: String = "aperire_number_ticker",
) {
    val parts = remember(value) { decomposeTickerNumber(value) }
    val resolvedStyle = remember(style, tabularFigures) {
        if (tabularFigures && style.fontFeatureSettings == null) {
            style.copy(fontFeatureSettings = TABULAR_FIGURES_FEATURE)
        } else {
            style
        }
    }

    val initialParts = remember { parts }
    val previousValueRef = remember { LongHolder(value) }
    val lastDirectionRef = remember { IntHolder(1) }
    val peakDigitCountRef = remember { IntHolder(initialParts.digits.length) }

    val direction = resolveTickerDirection(
        previousValue = previousValueRef.value,
        currentValue = value,
        lastDirection = lastDirectionRef.value,
    )
    val currentDigitCount = parts.digits.length
    val peakDigitCount = maxOf(peakDigitCountRef.value, currentDigitCount)

    SideEffect {
        previousValueRef.value = value
        lastDirectionRef.value = direction
        peakDigitCountRef.value = peakDigitCount
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clipToBounds()
            .clearAndSetSemantics {
                text = AnnotatedString(parts.formattedText)
            },
    ) {
        TickerSignSlot(
            visible = parts.isNegative,
            initialVisible = initialParts.isNegative,
            direction = direction,
            style = resolvedStyle,
            color = color,
            fontWeight = fontWeight,
            label = "${label}_sign",
        )

        // 右对齐按数位权重（place = 0 为个位）分配稳定键，确保增减位数时已有数位不错位。
        for (place in (peakDigitCount - 1) downTo 0) {
            key(place) {
                val digit = if (place < currentDigitCount) {
                    parts.digits[currentDigitCount - 1 - place]
                } else {
                    null
                }
                TickerDigitSlot(
                    digit = digit,
                    initialVisible = place < initialParts.digits.length,
                    direction = direction,
                    style = resolvedStyle,
                    color = color,
                    fontWeight = fontWeight,
                    label = "${label}_place_$place",
                )
            }
        }
    }
}

/**
 * 将已格式化的多语言文案按整数字段拆分为字面量与 [AperireNumberTicker] 槽位，
 * 避免直接向 `%d` 资源传入占位字符串触发格式化异常，同时保持整段 Semantics 播报一致。
 */
@Composable
fun AperireTickerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    numberColor: Color = color,
    numberFontWeight: FontWeight? = fontWeight,
    tabularFigures: Boolean = true,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    label: String = "aperire_ticker_text",
) {
    val segments = remember(text) { parseTickerTextSegments(text) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement,
        modifier = modifier.clearAndSetSemantics {
            this.text = AnnotatedString(text)
        },
    ) {
        var literalOrdinal = 0
        var numberOrdinal = 0
        segments.forEach { segment ->
            when (segment) {
                is TickerTextSegment.Literal -> {
                    val slotKey = literalOrdinal++
                    key("l_$slotKey") {
                        Text(
                            text = segment.text,
                            style = style,
                            color = color,
                            fontWeight = fontWeight,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                is TickerTextSegment.Number -> {
                    val slotKey = numberOrdinal++
                    key("n_$slotKey") {
                        AperireNumberTicker(
                            value = segment.value,
                            style = style,
                            color = numberColor,
                            fontWeight = numberFontWeight,
                            tabularFigures = tabularFigures,
                            label = "${label}_num_$slotKey",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TickerSignSlot(
    visible: Boolean,
    initialVisible: Boolean,
    direction: Int,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    label: String,
) {
    val visibleState = remember { MutableTransitionState(initialVisible) }
    visibleState.targetState = visible

    AnimatedVisibility(
        visibleState = visibleState,
        enter = tickerSlotEnter(direction),
        exit = tickerSlotExit(direction),
        label = label,
    ) {
        Text(
            text = "-",
            style = style,
            color = color,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TickerDigitSlot(
    digit: Char?,
    initialVisible: Boolean,
    direction: Int,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    label: String,
) {
    val visibleState = remember { MutableTransitionState(initialVisible) }
    visibleState.targetState = digit != null

    val lastDigitRef = remember { CharHolder(digit ?: '0') }
    val displayDigit = digit ?: lastDigitRef.value
    if (digit != null) {
        SideEffect { lastDigitRef.value = digit }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = tickerSlotEnter(direction),
        exit = tickerSlotExit(direction),
        label = "${label}_visibility",
    ) {
        AnimatedContent(
            targetState = displayDigit,
            transitionSpec = { tickerDigitTransition(direction) },
            contentAlignment = Alignment.Center,
            label = label,
        ) { char ->
            Text(
                text = char.toString(),
                style = style,
                color = color,
                fontWeight = fontWeight,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun tickerSlotEnter(direction: Int) =
    expandHorizontally(
        animationSpec = MotionTokens.SmoothPlacementIntSize,
        expandFrom = Alignment.End,
    ) + slideInVertically(
        animationSpec = MotionTokens.SmoothPlacementIntOffset,
        initialOffsetY = { it * direction },
    ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)

private fun tickerSlotExit(direction: Int) =
    shrinkHorizontally(
        animationSpec = MotionTokens.SmoothPlacementIntSize,
        shrinkTowards = Alignment.End,
    ) + slideOutVertically(
        animationSpec = MotionTokens.SmoothPlacementIntOffset,
        targetOffsetY = { -it * direction },
    ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)

private fun tickerDigitTransition(direction: Int): ContentTransform = ContentTransform(
    targetContentEnter = slideInVertically(
        animationSpec = MotionTokens.SmoothPlacementIntOffset,
        initialOffsetY = { it * direction },
    ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat),
    initialContentExit = slideOutVertically(
        animationSpec = MotionTokens.SmoothPlacementIntOffset,
        targetOffsetY = { -it * direction },
    ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat),
    sizeTransform = SizeTransform(
        clip = true,
        sizeAnimationSpec = { _, _ -> MotionTokens.SmoothPlacementIntSize },
    ),
)

internal sealed interface TickerTextSegment {
    data class Literal(val text: String) : TickerTextSegment
    data class Number(val value: Long) : TickerTextSegment
}

internal fun parseTickerTextSegments(text: String): List<TickerTextSegment> {
    if (text.isEmpty()) return emptyList()
    val segments = mutableListOf<TickerTextSegment>()
    val literalBuffer = StringBuilder()
    var index = 0
    while (index < text.length) {
        val ch = text[index]
        val isLeadingMinus = ch == '-' &&
            index + 1 < text.length &&
            text[index + 1].isAsciiDigit() &&
            (index == 0 || text[index - 1].isWhitespace() || text[index - 1] in "([{")
        if (ch.isAsciiDigit() || isLeadingMinus) {
            val start = index
            if (isLeadingMinus) index++
            while (index < text.length && text[index].isAsciiDigit()) {
                index++
            }
            val token = text.substring(start, index)
            val digitStart = if (isLeadingMinus) start + 1 else start
            val hasLeadingZero = index - digitStart > 1 && text[digitStart] == '0'
            val parsed = if (hasLeadingZero) null else token.toLongOrNull()
            if (parsed != null) {
                if (literalBuffer.isNotEmpty()) {
                    segments += TickerTextSegment.Literal(literalBuffer.toString())
                    literalBuffer.clear()
                }
                segments += TickerTextSegment.Number(parsed)
            } else {
                literalBuffer.append(token)
            }
        } else {
            literalBuffer.append(ch)
            index++
        }
    }
    if (literalBuffer.isNotEmpty()) {
        segments += TickerTextSegment.Literal(literalBuffer.toString())
    }
    return segments
}

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

internal data class TickerNumberParts(
    val isNegative: Boolean,
    val digits: String,
    val formattedText: String,
)

internal fun decomposeTickerNumber(value: Long): TickerNumberParts {
    val formatted = value.toString()
    val isNegative = value < 0L
    val digits = if (isNegative) formatted.substring(1) else formatted
    return TickerNumberParts(
        isNegative = isNegative,
        digits = digits,
        formattedText = formatted,
    )
}

internal fun resolveTickerDirection(
    previousValue: Long,
    currentValue: Long,
    lastDirection: Int,
): Int = when {
    currentValue > previousValue -> 1
    currentValue < previousValue -> -1
    else -> lastDirection
}

private class LongHolder(var value: Long)
private class IntHolder(var value: Int)
private class CharHolder(var value: Char)

@Preview(showBackground = true)
@Composable
private fun AperireNumberTickerPreview() {
    AperireTheme {
        Surface {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                AperireNumberTicker(
                    value = 0,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                AperireNumberTicker(
                    value = 128,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                AperireNumberTicker(
                    value = -42,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
