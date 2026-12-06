package com.dollchestra.aperire.ui.components.book.procedural

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.components.book.VerticalGlyphMode
import com.dollchestra.aperire.ui.components.book.VerticalPresentationGlyph
import com.dollchestra.aperire.ui.components.book.isCjkBookTitle
import com.dollchestra.aperire.ui.components.book.planVerticalDaisanLayout
import com.dollchestra.aperire.ui.components.book.splitUnicodeGlyphs
import com.dollchestra.aperire.ui.components.book.toVerticalPresentationGlyph
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import kotlin.math.roundToInt

private const val REFERENCE_WIDTH_DP = 140f
private const val COMPACT_WIDTH_THRESHOLD_DP = 64f
private const val GRAIN_WIDTH_THRESHOLD_DP = 90f
private const val VERTICAL_CJK_MAX_GLYPHS = 10
private const val SPLIT_BAND_RATIO = 0.43f
private const val LATIN_LONG_THRESHOLD = 20
private const val LATIN_EXTRA_LONG_THRESHOLD = 34
private const val PAPER_GRAIN_ALPHA = 0.05f

private class MeasuredVerticalGlyph(
    val centerX: Float,
    val centerY: Float,
    val drawX: Float,
    val drawY: Float,
    val glyph: VerticalPresentationGlyph,
    val textResult: TextLayoutResult? = null,
)

internal fun CacheDrawScope.drawEditorialProceduralCover(
    cleanTitle: String,
    author: String?,
    isCjk: Boolean,
    spec: ProceduralCoverSpec,
    textMeasurer: TextMeasurer,
): DrawResult {
    val widthDp = size.width / density
    val scale = (widthDp / REFERENCE_WIDTH_DP).coerceAtLeast(0.25f)

    if (widthDp < COMPACT_WIDTH_THRESHOLD_DP) {
        return drawCompactEditorialCover(
            cleanTitle = cleanTitle,
            isCjk = isCjk,
            scale = scale,
            palette = spec.palette,
            textMeasurer = textMeasurer,
        )
    }

    val cleanAuthor = author?.trim()?.takeIf { it.isNotEmpty() }
    val useVertical = isCjk &&
        spec.composition != CoverComposition.SPLIT_BAND &&
        splitUnicodeGlyphs(cleanTitle).count { it.isNotBlank() } <= VERTICAL_CJK_MAX_GLYPHS

    val scene = buildProceduralMotifScene(spec = spec, isVerticalLayout = useVertical)
    val sceneScaleX = size.width / COVER_CANVAS_W
    val sceneScaleY = size.height / COVER_CANVAS_H
    val showGrain = widthDp >= GRAIN_WIDTH_THRESHOLD_DP

    return if (useVertical) {
        drawVerticalEditorialCover(
            cleanTitle = cleanTitle,
            cleanAuthor = cleanAuthor,
            scale = scale,
            palette = spec.palette,
            scene = scene,
            sceneScaleX = sceneScaleX,
            sceneScaleY = sceneScaleY,
            showGrain = showGrain,
            textMeasurer = textMeasurer,
        )
    } else {
        drawHorizontalEditorialCover(
            cleanTitle = cleanTitle,
            cleanAuthor = cleanAuthor,
            isCjk = isCjk,
            scale = scale,
            spec = spec,
            scene = scene,
            sceneScaleX = sceneScaleX,
            sceneScaleY = sceneScaleY,
            showGrain = showGrain,
            textMeasurer = textMeasurer,
        )
    }
}

private fun CacheDrawScope.drawCompactEditorialCover(
    cleanTitle: String,
    isCjk: Boolean,
    scale: Float,
    palette: HumanistCoverPalette,
    textMeasurer: TextMeasurer,
): DrawResult {
    val padH = 5.dp.toPx()
    val padV = 6.dp.toPx()
    val accentW = (12.dp * scale.coerceAtLeast(0.45f)).toPx()
    val accentH = 2.dp.toPx()
    val accentColor = if (palette.isDark) palette.wash else palette.ink.copy(alpha = 0.72f)
    val fontSize = scaledSp(if (isCjk) 21f else 19f, scale)
    val maxWidth = (size.width - padH * 2f).roundToInt().coerceAtLeast(1)

    val titleResult = textMeasurer.measure(
        text = cleanTitle,
        style = TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            fontSize = fontSize,
            lineHeight = fontSize * 1.18f,
            color = palette.ink,
        ),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = maxWidth),
    )
    val titleTop = Offset(padH, (size.height - padV - titleResult.size.height).coerceAtLeast(padV + accentH + 4.dp.toPx()))
    val accentCorner = CornerRadius(accentH * 0.5f)

    return onDrawBehind {
        drawRect(color = palette.background)
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(padH, padV),
            size = Size(accentW, accentH),
            cornerRadius = accentCorner,
        )
        drawText(titleResult, topLeft = titleTop)
    }
}

private fun CacheDrawScope.drawVerticalEditorialCover(
    cleanTitle: String,
    cleanAuthor: String?,
    scale: Float,
    palette: HumanistCoverPalette,
    scene: HandInkScene,
    sceneScaleX: Float,
    sceneScaleY: Float,
    showGrain: Boolean,
    textMeasurer: TextMeasurer,
): DrawResult {
    val topMarginPx = 14.dp.toPx() * scale
    val endMarginPx = 13.dp.toPx() * scale
    val maxTitleHeightDp = ((size.height / density) / scale) * 0.64f
    val layout = planVerticalDaisanLayout(
        title = cleanTitle,
        maxDaisanWidthDp = 58f,
        maxDaisanHeightDp = maxTitleHeightDp.coerceAtLeast(56f),
    )

    val glyphSize = scaledSp(layout.glyphSizeDp * 1.06f, scale)
    val cellSizePx = layout.cellSizeDp.dp.toPx() * scale * 1.04f
    val glyphGapPx = layout.glyphGapDp.dp.toPx() * scale
    val colGapPx = layout.colGapDp.dp.toPx() * scale
    val numCols = layout.columns.size.coerceAtLeast(1)
    val titleBlockWidthPx = numCols * cellSizePx + (numCols - 1) * colGapPx
    val titleLeftPx = size.width - endMarginPx - titleBlockWidthPx

    val glyphStyle = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = glyphSize,
        color = palette.ink,
        textAlign = TextAlign.Center,
    )
    val measuredTitle = measureVerticalColumns(
        columns = layout.columns,
        startX = titleLeftPx,
        startY = topMarginPx,
        cellSizePx = cellSizePx,
        glyphGapPx = glyphGapPx,
        colGapPx = colGapPx,
        glyphStyle = glyphStyle,
        textMeasurer = textMeasurer,
    )

    val authorGlyphSize = scaledSp(7.4f, scale)
    val authorCellPx = 9.0.dp.toPx() * scale
    val authorGapPx = 1.4.dp.toPx() * scale
    val authorGapFromTitlePx = 5.dp.toPx() * scale
    val measuredAuthor = if (cleanAuthor != null) {
        val authorGlyphs = splitUnicodeGlyphs(cleanAuthor)
            .filterNot { it.isBlank() }
            .take(10)
            .map(::toVerticalPresentationGlyph)
        val authorX = titleLeftPx - authorGapFromTitlePx - authorCellPx
        measureVerticalColumns(
            columns = listOf(authorGlyphs),
            startX = authorX,
            startY = topMarginPx + 2.dp.toPx() * scale,
            cellSizePx = authorCellPx,
            glyphGapPx = authorGapPx,
            colGapPx = 0f,
            glyphStyle = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Normal,
                fontSize = authorGlyphSize,
                color = palette.ink.copy(alpha = 0.68f),
                textAlign = TextAlign.Center,
            ),
            textMeasurer = textMeasurer,
        )
    } else {
        emptyList()
    }

    val ruleGapPx = if (measuredAuthor.isNotEmpty()) {
        authorGapFromTitlePx + authorCellPx + 4.5.dp.toPx() * scale
    } else {
        5.5.dp.toPx() * scale
    }
    val ruleX = titleLeftPx - ruleGapPx
    val ruleTop = topMarginPx + 2.dp.toPx() * scale
    val ruleHeight = 44.dp.toPx() * scale
    val ruleWidth = (0.75.dp * scale).toPx().coerceAtLeast(1f)

    return onDrawBehind {
        drawRect(color = palette.background)
        scene.draw(this, sceneScaleX, sceneScaleY)
        drawLine(
            color = palette.rule,
            start = Offset(ruleX, ruleTop),
            end = Offset(ruleX, ruleTop + ruleHeight),
            strokeWidth = ruleWidth,
        )
        drawMeasuredVerticalGlyphs(measuredTitle, cellSizePx, palette.ink)
        if (measuredAuthor.isNotEmpty()) {
            drawMeasuredVerticalGlyphs(measuredAuthor, authorCellPx, palette.ink.copy(alpha = 0.68f))
        }
        if (showGrain) {
            drawRect(brush = PaperGrainTexture.brush, alpha = PAPER_GRAIN_ALPHA)
        }
    }
}

private fun CacheDrawScope.drawHorizontalEditorialCover(
    cleanTitle: String,
    cleanAuthor: String?,
    isCjk: Boolean,
    scale: Float,
    spec: ProceduralCoverSpec,
    scene: HandInkScene,
    sceneScaleX: Float,
    sceneScaleY: Float,
    showGrain: Boolean,
    textMeasurer: TextMeasurer,
): DrawResult {
    val palette = spec.palette
    val isSplit = spec.composition == CoverComposition.SPLIT_BAND
    val topBg = if (isSplit) palette.splitTopBackground else palette.background
    val titleInk = if (isSplit) palette.splitTopInk else palette.ink
    val ruleColor = if (isSplit) palette.splitTopRule else palette.rule
    val splitY = size.height * SPLIT_BAND_RATIO

    val padStart = 14.dp.toPx() * scale
    val padEnd = 12.dp.toPx() * scale
    val padTop = 13.dp.toPx() * scale
    val ruleStrokePx = (0.75.dp * scale).toPx().coerceAtLeast(1f)
    val textMaxWidth = (size.width - padStart - padEnd).roundToInt().coerceAtLeast(1)

    val authorResult = cleanAuthor?.let { authorText ->
        textMeasurer.measure(
            text = if (isCjk) authorText else authorText.uppercase(),
            style = TextStyle(
                fontFamily = if (isCjk) FontFamily.Serif else FontFamily.Monospace,
                fontWeight = FontWeight.Normal,
                fontSize = scaledSp(if (isCjk) 7.4f else 6.2f, scale),
                letterSpacing = scaledSp(if (isCjk) 0.5f else 0.7f, scale),
                color = titleInk.copy(alpha = 0.64f),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = textMaxWidth),
        )
    }

    val ruleY = if (authorResult != null) {
        padTop + authorResult.size.height + 5.dp.toPx() * scale
    } else {
        padTop
    }

    val titleSize = scaledSp(resolveHorizontalTitleRefSp(cleanTitle, isCjk), scale)
    val titleResult = textMeasurer.measure(
        text = cleanTitle,
        style = TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = if (isCjk) FontWeight.Medium else FontWeight.Normal,
            fontSize = titleSize,
            lineHeight = titleSize * if (isCjk) 1.28f else 1.15f,
            color = titleInk,
        ),
        maxLines = if (isSplit) 3 else 4,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = textMaxWidth),
    )
    val titleY = ruleY + 7.dp.toPx() * scale

    return onDrawBehind {
        drawRect(color = palette.background)
        if (isSplit) {
            drawRect(color = topBg, topLeft = Offset.Zero, size = Size(size.width, splitY))
            drawLine(
                color = palette.rule,
                start = Offset(0f, splitY),
                end = Offset(size.width, splitY),
                strokeWidth = ruleStrokePx,
            )
        }
        scene.draw(this, sceneScaleX, sceneScaleY)

        if (authorResult != null) {
            drawText(authorResult, topLeft = Offset(padStart, padTop))
        }
        drawLine(
            color = ruleColor,
            start = Offset(padStart, ruleY),
            end = Offset(size.width - padEnd, ruleY),
            strokeWidth = ruleStrokePx,
        )
        drawText(titleResult, topLeft = Offset(padStart, titleY))
        if (showGrain) {
            drawRect(brush = PaperGrainTexture.brush, alpha = PAPER_GRAIN_ALPHA)
        }
    }
}

private fun measureVerticalColumns(
    columns: List<List<VerticalPresentationGlyph>>,
    startX: Float,
    startY: Float,
    cellSizePx: Float,
    glyphGapPx: Float,
    colGapPx: Float,
    glyphStyle: TextStyle,
    textMeasurer: TextMeasurer,
): List<MeasuredVerticalGlyph> {
    val cache = HashMap<String, TextLayoutResult>(16)
    val result = ArrayList<MeasuredVerticalGlyph>(16)
    var visualCol = 0
    for (colIndex in columns.lastIndex downTo 0) {
        val colLeft = startX + visualCol * (cellSizePx + colGapPx)
        val colGlyphs = columns[colIndex]
        for (rowIndex in colGlyphs.indices) {
            val glyph = colGlyphs[rowIndex]
            val cellTop = startY + rowIndex * (cellSizePx + glyphGapPx)
            val centerX = colLeft + cellSizePx * 0.5f
            val centerY = cellTop + cellSizePx * 0.5f
            val layoutResult = if (
                glyph.mode != VerticalGlyphMode.VerticalColon &&
                glyph.mode != VerticalGlyphMode.VerticalSemicolon
            ) {
                cache.getOrPut(glyph.text) {
                    textMeasurer.measure(
                        text = glyph.text,
                        style = glyphStyle,
                        softWrap = false,
                        maxLines = 1,
                    )
                }
            } else {
                null
            }
            val drawX: Float
            val drawY: Float
            when (glyph.mode) {
                VerticalGlyphMode.UpperRightOffset -> {
                    drawX = centerX - (layoutResult?.size?.width ?: 0) * 0.5f + cellSizePx * 0.20f
                    drawY = centerY - (layoutResult?.size?.height ?: 0) * 0.5f - cellSizePx * 0.22f
                }
                VerticalGlyphMode.Rotate90, VerticalGlyphMode.Upright -> {
                    drawX = centerX - (layoutResult?.size?.width ?: 0) * 0.5f
                    drawY = centerY - (layoutResult?.size?.height ?: 0) * 0.5f
                }
                else -> {
                    drawX = centerX
                    drawY = centerY
                }
            }
            result.add(MeasuredVerticalGlyph(centerX, centerY, drawX, drawY, glyph, layoutResult))
        }
        visualCol++
    }
    return result
}

private fun DrawScope.drawMeasuredVerticalGlyphs(
    glyphs: List<MeasuredVerticalGlyph>,
    cellSizePx: Float,
    inkColor: Color,
) {
    val punctRadius = cellSizePx * 0.085f
    val punctDy = cellSizePx * 0.16f
    for (item in glyphs) {
        when (item.glyph.mode) {
            VerticalGlyphMode.VerticalColon -> {
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, item.centerY - punctDy))
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, item.centerY + punctDy))
            }
            VerticalGlyphMode.VerticalSemicolon -> {
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, item.centerY - punctDy))
                val lowerY = item.centerY + punctDy * 0.85f
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, lowerY))
                drawLine(
                    color = inkColor,
                    start = Offset(item.centerX + punctRadius * 0.35f, lowerY),
                    end = Offset(item.centerX - punctRadius * 0.9f, lowerY + punctRadius * 1.9f),
                    strokeWidth = punctRadius * 1.15f,
                    cap = StrokeCap.Round,
                )
            }
            VerticalGlyphMode.Rotate90 -> {
                item.textResult?.let { res ->
                    withTransform({ rotate(90f, pivot = Offset(item.centerX, item.centerY)) }) {
                        drawText(res, topLeft = Offset(item.drawX, item.drawY))
                    }
                }
            }
            VerticalGlyphMode.UpperRightOffset, VerticalGlyphMode.Upright -> {
                item.textResult?.let { res ->
                    drawText(res, topLeft = Offset(item.drawX, item.drawY))
                }
            }
        }
    }
}

private fun resolveHorizontalTitleRefSp(cleanTitle: String, isCjk: Boolean): Float = when {
    isCjk && cleanTitle.length > 18 -> 10.8f
    isCjk -> 12.4f
    cleanTitle.length > LATIN_EXTRA_LONG_THRESHOLD -> 11.2f
    cleanTitle.length > LATIN_LONG_THRESHOLD -> 13.0f
    else -> 15.0f
}

private fun CacheDrawScope.scaledSp(refDp: Float, scale: Float) = (refDp * scale).dp.toSp()

@Preview(
    name = "ProceduralCoverGallery",
    showBackground = true,
    backgroundColor = 0xFFF5F2EB,
    widthDp = 420,
    heightDp = 760,
)
@Composable
private fun ProceduralCoverGalleryPreview() {
    val samples = listOf(
        "浮生六记" to "沈复",
        "The Design of Everyday Things" to "Don Norman",
        "枕草子" to "清少納言",
        "陶庵梦忆" to "张岱",
        "Thinking, Fast and Slow" to "Daniel Kahneman",
        "羅生門" to "芥川龍之介",
        "山海经·选" to null,
        "Meditations" to "Marcus Aurelius",
        "人类群星闪耀时：十四个历史瞬间" to "茨威格",
    )
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)
    val coverShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 9.dp, bottomEnd = 9.dp)

    Column(
        modifier = Modifier
            .background(Color(0xFFF5F2EB))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        samples.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { (title, author) ->
                    val spec = resolveProceduralCoverSpec(title, isDarkSurface = false)
                    val isCjk = isCjkBookTitle(title)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(BUNKOBON_ASPECT_RATIO)
                            .clip(coverShape),
                    ) {
                        Spacer(
                            modifier = Modifier
                                .matchParentSize()
                                .drawWithCache {
                                    drawEditorialProceduralCover(
                                        cleanTitle = title,
                                        author = author,
                                        isCjk = isCjk,
                                        spec = spec,
                                        textMeasurer = textMeasurer,
                                    )
                                },
                        )
                    }
                }
            }
        }
    }
}
