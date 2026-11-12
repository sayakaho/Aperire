package com.dollchestra.aperire.ui.components.book

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.navigation.bookCoverSharedBounds
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import java.io.File

/**
 * 封面模糊底板遮罩风格，支持阅读器全局暗化与详情页垂直表面渐变。
 */
sealed interface CoverBlurScrim {
    data class ReaderDark(
        val dimColor: Color = Color.Black,
        val dimAlpha: Float = 0.65f
    ) : CoverBlurScrim

    data class HeroGradient(
        val surfaceColor: Color
    ) : CoverBlurScrim
}

/**
 * 封面高斯模糊背景底板。
 * 针对 Android 12+ (minSdk=31) 采用系统级 GPU 硬件加速的 Modifier.blur()，
 * 并支持直接消费 Coil 3 本地封面文件句柄或现有 ImageBitmap。
 */
@Composable
fun CoverBlurBackdrop(
    modifier: Modifier = Modifier,
    coverFile: File? = null,
    coverBitmap: ImageBitmap? = null,
    scrim: CoverBlurScrim = CoverBlurScrim.ReaderDark(),
    alignment: Alignment = Alignment.Center,
    blurRadius: Dp = 24.dp,
    scale: Float = 1.25f,
    imageAlpha: Float = 0.85f,
    isPreblurred: Boolean = false
) {
    val context = LocalContext.current
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surface)) {
        val hasCover = coverFile != null || coverBitmap != null
        if (hasCover) {
            val blurModifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .then(if (!isPreblurred && blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                .graphicsLayer { alpha = imageAlpha }

            if (coverFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(coverFile)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            } else if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            }

            when (scrim) {
                is CoverBlurScrim.ReaderDark -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(scrim.dimColor.copy(alpha = scrim.dimAlpha))
                    )
                }
                is CoverBlurScrim.HeroGradient -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        scrim.surfaceColor.copy(alpha = 0.50f),
                                        scrim.surfaceColor.copy(alpha = 0.15f),
                                        scrim.surfaceColor.copy(alpha = 0.65f),
                                        scrim.surfaceColor
                                    )
                                )
                            )
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.2f),
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
            )
        }
    }
}

val PageBlockDepth: Dp = 3.dp

/** 书芯外轮廓：左/上被封面遮盖，右/下与封面保持同心倒角。 */
val PageBlockShape = RoundedCornerShape(
    topStart = 1.dp,
    topEnd = 3.dp,
    bottomEnd = 3.dp,
    bottomStart = 2.dp
)

private data class PagePalette(
    val paper: Color,
    val paperShade: Color,
    val pageLine: Color
)

@Composable
private fun rememberPagePalette(): PagePalette {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(isDark) {
        if (isDark) {
            PagePalette(
                paper = Color(0xFF2A2721),
                paperShade = Color(0xFF1B1915),
                pageLine = Color(0xFF4A453A)
            )
        } else {
            PagePalette(
                paper = Color(0xFFF7F2E7),
                paperShade = Color(0xFFDDD3B8),
                pageLine = Color(0xFFC9BE9E)
            )
        }
    }
}

/**
 * 绘制纸叠书芯截面底色、纸页纹理线与封面在书芯上的接触暗角（AO）。
 * [alpha] 支持在转场临近落地时平滑过渡书芯的不透明度。
 */
private fun Modifier.pageBlock(palette: PagePalette, alpha: Float = 1f): Modifier = this
    .clip(PageBlockShape)
    .background(
        brush = Brush.linearGradient(
            colors = listOf(
                palette.paper.copy(alpha = palette.paper.alpha * alpha),
                palette.paperShade.copy(alpha = palette.paperShade.alpha * alpha)
            ),
            start = Offset.Zero,
            end = Offset.Infinite
        ),
        shape = PageBlockShape
    )
    .drawWithCache {
        val depth = PageBlockDepth.toPx()
        val hair = 0.5.dp.toPx()
        val layers = 3
        val pageLineColor = palette.pageLine.copy(alpha = 0.55f * alpha)
        val aoWidth = 1.5.dp.toPx()

        val horizontalAoBrush = Brush.horizontalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f * alpha), Color.Transparent),
            startX = size.width - depth,
            endX = size.width - depth + aoWidth
        )
        val verticalAoBrush = Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f * alpha), Color.Transparent),
            startY = size.height - depth,
            endY = size.height - depth + aoWidth
        )

        val verticalLines = Array(layers) { i ->
            val x = size.width - depth + depth * (i + 1) / (layers + 1)
            Offset(x, 0f) to Offset(x, size.height - depth)
        }
        val horizontalLines = Array(layers) { i ->
            val y = size.height - depth + depth * (i + 1) / (layers + 1)
            Offset(0f, y) to Offset(size.width - depth, y)
        }

        onDrawBehind {
            for (line in verticalLines) {
                drawLine(
                    color = pageLineColor,
                    start = line.first,
                    end = line.second,
                    strokeWidth = hair
                )
            }
            for (line in horizontalLines) {
                drawLine(
                    color = pageLineColor,
                    start = line.first,
                    end = line.second,
                    strokeWidth = hair
                )
            }

            drawRect(
                brush = horizontalAoBrush,
                topLeft = Offset(size.width - depth, 0f),
                size = Size(aoWidth, size.height - depth + aoWidth)
            )
            drawRect(
                brush = verticalAoBrush,
                topLeft = Offset(0f, size.height - depth),
                size = Size(size.width - depth + aoWidth, aoWidth)
            )
        }
    }

/**
 * 封面物理光影层：在封面内容之上单层绘制微覆膜高光、书脊折痕与防融边微切口线，消除多层 Box 布局开销。
 */
internal fun Modifier.coverLighting(
    coverShape: Shape,
    cutEdgeColor: Color,
    showSpineLine: Boolean = true
): Modifier = this.drawWithCache {
    val highlightBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color.White.copy(alpha = 0.12f),
            0.35f to Color.Transparent,
            1.00f to Color.Black.copy(alpha = 0.08f)
        ),
        start = Offset.Zero,
        end = Offset(size.width, size.height)
    )

    val hingeWidth = size.width * 0.10f
    val spineBrush = if (showSpineLine) {
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.00f to Color.Black.copy(alpha = 0.12f),
                0.28f to Color.Black.copy(alpha = 0.26f),
                0.52f to Color.White.copy(alpha = 0.18f),
                1.00f to Color.Transparent
            ),
            startX = 0f,
            endX = hingeWidth
        )
    } else null

    val outline = coverShape.createOutline(size, layoutDirection, this)
    val strokeStyle = Stroke(width = 0.5.dp.toPx())

    onDrawWithContent {
        drawContent()

        drawRect(brush = highlightBrush)

        if (showSpineLine && spineBrush != null) {
            drawRect(
                brush = spineBrush,
                size = Size(hingeWidth, size.height)
            )
        }

        drawOutline(
            outline = outline,
            color = cutEdgeColor,
            style = strokeStyle
        )
    }
}

private val REFERENCE_COVER_WIDTH = 140.dp
private val COMPACT_WIDTH_THRESHOLD = 64.dp
private const val DAISAN_MARGIN_TOP_DP = 18f
private const val DAISAN_MARGIN_BOTTOM_DP = 20f
private const val DAISAN_MARGIN_START_DP = 22f
private const val DAISAN_MARGIN_END_DP = 18f
private const val DAISAN_GLYPH_CELL_RATIO = 1.12f
private const val DAISAN_FROST_ALPHA = 0.85f
private const val CJK_SCRIPT_THRESHOLD_RATIO = 0.25f
private const val LATIN_LONG_TITLE_THRESHOLD = 22
private const val LATIN_EXTRA_LONG_TITLE_THRESHOLD = 42
private const val ACADEMIC_LIGHT_BASE_SATURATION = 16f
private const val ACADEMIC_DARK_BASE_SATURATION = 20f
private const val ACADEMIC_ACCENT_SATURATION_MULTIPLIER = 1.15f
private const val ACADEMIC_MIN_SATURATION = 6
private const val ACADEMIC_MAX_SATURATION = 42
private const val ACADEMIC_ACCENT_LIGHTNESS = 56f
private const val ACADEMIC_INK_LIGHTNESS = 16f
private const val WATERMARK_LIGHT_BG_THRESHOLD = 0.30f

internal data class CoverArtworkPalette(
    val background: Color,
    val labelInk: Color,
    val swissInk: Color,
    val watermarkColor: Color,
    val ruleColor: Color
)

internal enum class VerticalGlyphMode {
    Upright,
    Rotate90,
    UpperRightOffset,
    VerticalColon,
    VerticalSemicolon
}

internal data class VerticalPresentationGlyph(
    val text: String,
    val mode: VerticalGlyphMode = VerticalGlyphMode.Upright
)

// Normalize ASCII/halfwidth punctuation into bundled source_han_serif_bold glyphs so vertical rotation never hits missing U+FE10..U+FE4F codepoints.
private val VERTICAL_GLYPH_RULES: Map<String, VerticalPresentationGlyph> = mapOf(
    "：" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    ":" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    "‥" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    "；" to VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon),
    ";" to VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon),
    "，" to VerticalPresentationGlyph("，", VerticalGlyphMode.UpperRightOffset),
    "," to VerticalPresentationGlyph("，", VerticalGlyphMode.UpperRightOffset),
    "、" to VerticalPresentationGlyph("、", VerticalGlyphMode.UpperRightOffset),
    "。" to VerticalPresentationGlyph("。", VerticalGlyphMode.UpperRightOffset),
    "!" to VerticalPresentationGlyph("！", VerticalGlyphMode.Upright),
    "?" to VerticalPresentationGlyph("？", VerticalGlyphMode.Upright),
    "（" to VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90),
    "(" to VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90),
    "）" to VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90),
    ")" to VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90),
    "［" to VerticalPresentationGlyph("［", VerticalGlyphMode.Rotate90),
    "[" to VerticalPresentationGlyph("［", VerticalGlyphMode.Rotate90),
    "］" to VerticalPresentationGlyph("］", VerticalGlyphMode.Rotate90),
    "]" to VerticalPresentationGlyph("］", VerticalGlyphMode.Rotate90),
    "｛" to VerticalPresentationGlyph("｛", VerticalGlyphMode.Rotate90),
    "{" to VerticalPresentationGlyph("｛", VerticalGlyphMode.Rotate90),
    "｝" to VerticalPresentationGlyph("｝", VerticalGlyphMode.Rotate90),
    "}" to VerticalPresentationGlyph("｝", VerticalGlyphMode.Rotate90),
    "“" to VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90),
    "”" to VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90),
    "‘" to VerticalPresentationGlyph("『", VerticalGlyphMode.Rotate90),
    "’" to VerticalPresentationGlyph("』", VerticalGlyphMode.Rotate90),
    "「" to VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90),
    "」" to VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90),
    "『" to VerticalPresentationGlyph("『", VerticalGlyphMode.Rotate90),
    "』" to VerticalPresentationGlyph("』", VerticalGlyphMode.Rotate90),
    "《" to VerticalPresentationGlyph("《", VerticalGlyphMode.Rotate90),
    "》" to VerticalPresentationGlyph("》", VerticalGlyphMode.Rotate90),
    "〈" to VerticalPresentationGlyph("〈", VerticalGlyphMode.Rotate90),
    "〉" to VerticalPresentationGlyph("〉", VerticalGlyphMode.Rotate90),
    "【" to VerticalPresentationGlyph("【", VerticalGlyphMode.Rotate90),
    "】" to VerticalPresentationGlyph("】", VerticalGlyphMode.Rotate90),
    "〔" to VerticalPresentationGlyph("〔", VerticalGlyphMode.Rotate90),
    "〕" to VerticalPresentationGlyph("〕", VerticalGlyphMode.Rotate90),
    "—" to VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90),
    "─" to VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90),
    "–" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "－" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "-" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "…" to VerticalPresentationGlyph("…", VerticalGlyphMode.Rotate90),
    "〜" to VerticalPresentationGlyph("〜", VerticalGlyphMode.Rotate90),
    "～" to VerticalPresentationGlyph("～", VerticalGlyphMode.Rotate90),
    "~" to VerticalPresentationGlyph("～", VerticalGlyphMode.Rotate90),
    "ー" to VerticalPresentationGlyph("ー", VerticalGlyphMode.Rotate90),
    "／" to VerticalPresentationGlyph("／", VerticalGlyphMode.Rotate90),
    "/" to VerticalPresentationGlyph("／", VerticalGlyphMode.Rotate90)
)

internal fun hslToColor(hueDegrees: Float, saturationPercent: Float, lightnessPercent: Float): Color {
    val h = ((hueDegrees % 360f) + 360f) % 360f
    val s = (saturationPercent / 100f).coerceIn(0f, 1f)
    val l = (lightnessPercent / 100f).coerceIn(0f, 1f)
    val a = s * minOf(l, 1f - l)
    fun channel(n: Int): Float {
        val k = (n + h / 30f) % 12f
        return (l - a * maxOf(minOf(k - 3f, 9f - k, 1f), -1f)).coerceIn(0f, 1f)
    }
    return Color(red = channel(0), green = channel(8), blue = channel(4))
}

internal fun generateAcademicCoverPalette(title: String, isDark: Boolean): CoverArtworkPalette {
    val hue = ((title.hashCode() and Int.MAX_VALUE) % 360).toFloat()
    val baseS = if (isDark) ACADEMIC_DARK_BASE_SATURATION else ACADEMIC_LIGHT_BASE_SATURATION
    val s = kotlin.math.round(baseS * ACADEMIC_ACCENT_SATURATION_MULTIPLIER)
        .toInt()
        .coerceIn(ACADEMIC_MIN_SATURATION, ACADEMIC_MAX_SATURATION)
        .toFloat()
    val background = hslToColor(hue, s, ACADEMIC_ACCENT_LIGHTNESS)
    val labelInk = hslToColor(hue, minOf(s + 4f, 24f), ACADEMIC_INK_LIGHTNESS)
    val watermarkColor = if (background.luminance() > WATERMARK_LIGHT_BG_THRESHOLD) {
        Color.Black.copy(alpha = 0.075f)
    } else {
        Color.White.copy(alpha = 0.085f)
    }
    return CoverArtworkPalette(
        background = background,
        labelInk = labelInk,
        swissInk = Color.White,
        watermarkColor = watermarkColor,
        ruleColor = Color.White.copy(alpha = 0.38f)
    )
}

internal fun splitUnicodeGlyphs(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val result = ArrayList<String>(text.length)
    var index = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        result.add(String(Character.toChars(cp)))
        index += Character.charCount(cp)
    }
    return result
}

internal fun isCjkBookTitle(title: String): Boolean {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return true
    var totalCount = 0
    var cjkCount = 0
    var index = 0
    while (index < trimmed.length) {
        val cp = trimmed.codePointAt(index)
        index += Character.charCount(cp)
        if (Character.isWhitespace(cp)) continue
        totalCount++
        if (isCjkCodePoint(cp)) cjkCount++
    }
    if (totalCount == 0) return true
    return cjkCount >= kotlin.math.max(1f, totalCount * CJK_SCRIPT_THRESHOLD_RATIO)
}

private fun isCjkCodePoint(cp: Int): Boolean =
    cp in 0x4E00..0x9FFF ||
        cp in 0x3400..0x4DBF ||
        cp in 0xF900..0xFAFF ||
        cp in 0x20000..0x2EBFF ||
        cp in 0x3000..0x303F ||
        cp in 0x3040..0x309F ||
        cp in 0x30A0..0x30FF ||
        cp in 0x31F0..0x31FF ||
        cp in 0xAC00..0xD7AF ||
        cp in 0x1100..0x11FF ||
        cp in 0x3130..0x318F ||
        cp in 0xFF01..0xFF60

internal fun toVerticalPresentationGlyph(glyph: String): VerticalPresentationGlyph =
    VERTICAL_GLYPH_RULES[glyph] ?: VerticalPresentationGlyph(text = glyph, mode = VerticalGlyphMode.Upright)

internal data class VerticalDaisanLayout(
    val columns: List<List<VerticalPresentationGlyph>>,
    val glyphSizeDp: Float,
    val cellSizeDp: Float,
    val glyphGapDp: Float,
    val colGapDp: Float,
    val padHorizontalDp: Float,
    val padVerticalDp: Float
)

private data class VerticalDaisanTier(
    val glyphSizeDp: Float,
    val glyphGapDp: Float,
    val colGapDp: Float,
    val preferredMaxRows: Int,
    val padHorizontalDp: Float,
    val padVerticalDp: Float
)

internal fun planVerticalDaisanLayout(
    title: String,
    maxDaisanWidthDp: Float = 100f,
    maxDaisanHeightDp: Float = 160f
): VerticalDaisanLayout {
    val glyphs = splitUnicodeGlyphs(title.trim())
        .filterNot { it.isBlank() }
        .map(::toVerticalPresentationGlyph)
        .ifEmpty { listOf(VerticalPresentationGlyph("书")) }

    val tiers = listOf(
        VerticalDaisanTier(
            glyphSizeDp = if (glyphs.size <= 4) 15f else 13.8f,
            glyphGapDp = 3.5f,
            colGapDp = 5.0f,
            preferredMaxRows = 6,
            padHorizontalDp = 9f,
            padVerticalDp = 12f
        ),
        VerticalDaisanTier(12.6f, 2.5f, 4.5f, 8, 8f, 11f),
        VerticalDaisanTier(11.2f, 2.0f, 3.5f, 10, 7f, 10f),
        VerticalDaisanTier(9.8f, 1.6f, 2.8f, 12, 6.5f, 9f),
        VerticalDaisanTier(8.4f, 1.2f, 2.2f, 14, 6f, 8f),
        VerticalDaisanTier(7.2f, 1.0f, 1.8f, 16, 5.5f, 7f)
    )

    val startTier = if (glyphs.size <= 6) 0 else 1
    for (i in startTier until tiers.size) {
        val tier = tiers[i]
        val cellSize = tier.glyphSizeDp * DAISAN_GLYPH_CELL_RATIO
        val availH = (maxDaisanHeightDp - tier.padVerticalDp * 2f).coerceAtLeast(cellSize)
        val availW = (maxDaisanWidthDp - tier.padHorizontalDp * 2f).coerceAtLeast(cellSize)
        val maxRowsByHeight = kotlin.math.floor((availH + tier.glyphGapDp) / (cellSize + tier.glyphGapDp))
            .toInt()
            .coerceAtLeast(1)

        val preferredRows = minOf(tier.preferredMaxRows, maxRowsByHeight)
        val preferredCols = kotlin.math.ceil(glyphs.size / preferredRows.toFloat()).toInt()
        val preferredWidth = preferredCols * cellSize + (preferredCols - 1) * tier.colGapDp
        if (preferredWidth <= availW) {
            return VerticalDaisanLayout(
                columns = glyphs.chunked(preferredRows),
                glyphSizeDp = tier.glyphSizeDp,
                cellSizeDp = cellSize,
                glyphGapDp = tier.glyphGapDp,
                colGapDp = tier.colGapDp,
                padHorizontalDp = tier.padHorizontalDp,
                padVerticalDp = tier.padVerticalDp
            )
        }

        if (i == tiers.lastIndex) {
            val fullCols = kotlin.math.ceil(glyphs.size / maxRowsByHeight.toFloat()).toInt()
            val fullWidth = fullCols * cellSize + (fullCols - 1) * tier.colGapDp
            if (fullWidth <= availW) {
                return VerticalDaisanLayout(
                    columns = glyphs.chunked(maxRowsByHeight),
                    glyphSizeDp = tier.glyphSizeDp,
                    cellSizeDp = cellSize,
                    glyphGapDp = tier.glyphGapDp,
                    colGapDp = tier.colGapDp,
                    padHorizontalDp = tier.padHorizontalDp,
                    padVerticalDp = tier.padVerticalDp
                )
            }
            val aspectRatio = availW / availH
            val colsEstimate = kotlin.math.ceil(kotlin.math.sqrt(glyphs.size.toDouble() * aspectRatio))
                .toInt()
                .coerceAtLeast(1)
            val rowsEstimate = kotlin.math.ceil(glyphs.size / colsEstimate.toFloat())
                .toInt()
                .coerceAtLeast(1)
            val fitCellW = (availW - (colsEstimate - 1) * 1.2f) / colsEstimate
            val fitCellH = (availH - (rowsEstimate - 1) * 1.0f) / rowsEstimate
            val fittedCell = minOf(fitCellW, fitCellH).coerceAtLeast(4f)
            return VerticalDaisanLayout(
                columns = glyphs.chunked(rowsEstimate),
                glyphSizeDp = fittedCell / DAISAN_GLYPH_CELL_RATIO,
                cellSizeDp = fittedCell,
                glyphGapDp = 1.0f,
                colGapDp = 1.2f,
                padHorizontalDp = tier.padHorizontalDp,
                padVerticalDp = tier.padVerticalDp
            )
        }
    }
    return VerticalDaisanLayout(listOf(glyphs), 15f, 15f * DAISAN_GLYPH_CELL_RATIO, 3.5f, 5f, 9f, 12f)
}

@Composable
private fun rememberCoverArtworkPalette(title: String, isDark: Boolean): CoverArtworkPalette =
    remember(title, isDark) { generateAcademicCoverPalette(title, isDark) }

/**
 * 校验并解析本地私有沙箱中存在的书籍封面文件句柄。
 */
fun resolveCoverFile(
    context: Context,
    @Suppress("UNUSED_PARAMETER") bookId: Long?,
    coverPath: String?,
    bookUuid: String? = null
): java.io.File? {
    val candidateKeys = listOfNotNull(
        coverPath?.takeIf { it.isNotBlank() },
        bookUuid?.takeIf { it.isNotBlank() }?.let { BookStorageHelper.resolveCoverRelativePath(it) }
    ).distinct()
    return candidateKeys.firstNotNullOfOrNull { relativePath ->
        val file = java.io.File(context.filesDir, relativePath)
        if (file.isFile && file.length() > 0L) file else null
    }
}

/**
 * 预热封面位图至 Coil 内存缓存。
 */
fun preloadBookCovers(context: Context, files: List<File>) {
    if (files.isEmpty()) return
    val appContext = context.applicationContext
    val imageLoader = appContext.imageLoader
    for (file in files) {
        val request = ImageRequest.Builder(appContext)
            .data(file)
            .build()
        imageLoader.enqueue(request)
    }
}

/**
 * 书皮表面渲染层，承载封面位图或东方题签/瑞士字体排印占位封面，并叠加防融边微切口线与装订折痕。
 */
@Composable
fun BookCoverArtwork(
    title: String,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    shape: Shape = bookCoverShape(true),
    showSpineLine: Boolean = true
) {
    val context = LocalContext.current
    val coverFile = remember(bookId, coverPath) {
        resolveCoverFile(context, bookId, coverPath)
    }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cutEdgeColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    if (coverFile != null) {
        Box(
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .clip(shape)
                .coverLighting(shape, cutEdgeColor, showSpineLine)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(coverFile)
                    .crossfade(true)
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val palette = rememberCoverArtworkPalette(title, isDark)
    val titleFontFamily = MaterialTheme.typography.headlineLarge.fontFamily ?: FontFamily.Serif
    val cleanTitle = remember(title) { title.trim().ifEmpty { "Untitled" } }
    val isCjk = remember(cleanTitle) { isCjkBookTitle(cleanTitle) }
    val firstGlyph = remember(cleanTitle) { splitUnicodeGlyphs(cleanTitle).firstOrNull() ?: "书" }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .clip(shape)
            .background(palette.background)
            .coverLighting(shape, cutEdgeColor, showSpineLine)
    ) {
        val scale = (maxWidth / REFERENCE_COVER_WIDTH).coerceAtLeast(0.25f)
        val refHeightDp = (maxHeight / scale).value
        val density = LocalDensity.current
        // Bind cover typography to physical cover width rather than system fontScale to preserve fixed-ratio framing.
        fun scaledSp(refDp: Float): TextUnit = with(density) { (refDp * scale).dp.toSp() }

        if (maxWidth < COMPACT_WIDTH_THRESHOLD) {
            CompactPlaceholderCover(
                cleanTitle = cleanTitle,
                isCjk = isCjk,
                palette = palette,
                titleFontFamily = titleFontFamily,
                fontSize = scaledSp(if (isCjk) 22f else 20f),
                cornerRadius = 2.dp * scale.coerceAtLeast(0.5f)
            )
        } else {
            val watermarkSize = scaledSp(if (isCjk) 108f else 132f)
            Box(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = firstGlyph,
                    fontFamily = titleFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = watermarkSize,
                    color = palette.watermarkColor,
                    softWrap = false,
                    maxLines = 1,
                    modifier = Modifier
                        .align(if (isCjk) Alignment.BottomStart else Alignment.BottomEnd)
                        .padding(
                            start = if (isCjk) 8.dp * scale else 0.dp,
                            end = if (isCjk) 0.dp else 4.dp * scale
                        )
                )

                if (isCjk) {
                    val maxDaisanWidthDp = REFERENCE_COVER_WIDTH.value - DAISAN_MARGIN_START_DP - DAISAN_MARGIN_END_DP
                    val maxDaisanHeightDp = (refHeightDp - DAISAN_MARGIN_TOP_DP - DAISAN_MARGIN_BOTTOM_DP).coerceAtLeast(40f)
                    val layout = remember(cleanTitle, maxDaisanWidthDp, maxDaisanHeightDp) {
                        planVerticalDaisanLayout(
                            title = cleanTitle,
                            maxDaisanWidthDp = maxDaisanWidthDp,
                            maxDaisanHeightDp = maxDaisanHeightDp
                        )
                    }
                    val glyphSize = scaledSp(layout.glyphSizeDp)
                    val cellSize = layout.cellSizeDp.dp * scale
                    val glyphGap = layout.glyphGapDp.dp * scale
                    val colGap = layout.colGapDp.dp * scale
                    val daisanShape = RoundedCornerShape(2.dp * scale)

                    Box(
                        contentAlignment = Alignment.TopEnd,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = DAISAN_MARGIN_TOP_DP.dp * scale,
                                bottom = DAISAN_MARGIN_BOTTOM_DP.dp * scale,
                                start = DAISAN_MARGIN_START_DP.dp * scale,
                                end = DAISAN_MARGIN_END_DP.dp * scale
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .shadow(
                                    elevation = 3.dp * scale,
                                    shape = daisanShape,
                                    clip = false,
                                    ambientColor = Color.Black.copy(alpha = 0.16f),
                                    spotColor = Color.Black.copy(alpha = 0.22f)
                                )
                                .background(Color.White.copy(alpha = DAISAN_FROST_ALPHA), daisanShape)
                                .padding(
                                    horizontal = layout.padHorizontalDp.dp * scale,
                                    vertical = layout.padVerticalDp.dp * scale
                                )
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(colGap),
                                verticalAlignment = Alignment.Top
                            ) {
                                // Vertical CJK reads right-to-left: render trailing columns on the left.
                                for (colIndex in layout.columns.lastIndex downTo 0) {
                                    VerticalDaisanColumn(
                                        glyphs = layout.columns[colIndex],
                                        fontFamily = titleFontFamily,
                                        fontSize = glyphSize,
                                        cellSize = cellSize,
                                        glyphGap = glyphGap,
                                        inkColor = palette.labelInk
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val titleSize = scaledSp(
                        when {
                            cleanTitle.length > LATIN_EXTRA_LONG_TITLE_THRESHOLD -> 12.5f
                            cleanTitle.length > LATIN_LONG_TITLE_THRESHOLD -> 14.5f
                            else -> 17f
                        }
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(
                                start = 18.dp * scale,
                                end = 18.dp * scale,
                                top = 26.dp * scale,
                                bottom = 20.dp * scale
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(28.dp * scale)
                                .height(1.6.dp * scale)
                                .background(palette.ruleColor)
                        )
                        Spacer(modifier = Modifier.height(10.dp * scale))
                        Text(
                            text = cleanTitle,
                            fontFamily = titleFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = titleSize,
                            lineHeight = titleSize * 1.25f,
                            color = palette.swissInk,
                            maxLines = 7,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactPlaceholderCover(
    cleanTitle: String,
    isCjk: Boolean,
    palette: CoverArtworkPalette,
    titleFontFamily: FontFamily,
    fontSize: TextUnit,
    cornerRadius: Dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        if (isCjk) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .background(
                        color = Color.White.copy(alpha = DAISAN_FROST_ALPHA),
                        shape = RoundedCornerShape(cornerRadius)
                    )
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text(
                    text = cleanTitle,
                    fontFamily = titleFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSize,
                    lineHeight = fontSize * 1.2f,
                    color = palette.labelInk,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = cleanTitle,
                fontFamily = titleFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                lineHeight = fontSize * 1.2f,
                color = palette.swissInk,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 5.dp)
            )
        }
    }
}

@Composable
private fun VerticalDaisanColumn(
    glyphs: List<VerticalPresentationGlyph>,
    fontFamily: FontFamily,
    fontSize: TextUnit,
    cellSize: Dp,
    glyphGap: Dp,
    inkColor: Color
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(glyphGap)
    ) {
        for (glyph in glyphs) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(cellSize)
            ) {
                when (glyph.mode) {
                    VerticalGlyphMode.VerticalColon -> {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension * 0.085f
                            val dy = size.height * 0.16f
                            drawCircle(color = inkColor, radius = r, center = Offset(center.x, center.y - dy))
                            drawCircle(color = inkColor, radius = r, center = Offset(center.x, center.y + dy))
                        }
                    }
                    VerticalGlyphMode.VerticalSemicolon -> {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension * 0.085f
                            val dy = size.height * 0.16f
                            drawCircle(color = inkColor, radius = r, center = Offset(center.x, center.y - dy))
                            val lowerCenter = Offset(center.x, center.y + dy * 0.85f)
                            drawCircle(color = inkColor, radius = r, center = lowerCenter)
                            drawLine(
                                color = inkColor,
                                start = Offset(lowerCenter.x + r * 0.35f, lowerCenter.y),
                                end = Offset(lowerCenter.x - r * 0.9f, lowerCenter.y + r * 1.9f),
                                strokeWidth = r * 1.15f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    VerticalGlyphMode.Upright,
                    VerticalGlyphMode.Rotate90,
                    VerticalGlyphMode.UpperRightOffset -> {
                        val glyphModifier = when (glyph.mode) {
                            VerticalGlyphMode.Rotate90 -> Modifier
                                .wrapContentSize(unbounded = true)
                                .graphicsLayer { rotationZ = 90f }
                            VerticalGlyphMode.UpperRightOffset -> Modifier
                                .offset(x = cellSize * 0.20f, y = -cellSize * 0.22f)
                                .wrapContentSize(unbounded = true)
                            else -> Modifier.wrapContentSize(unbounded = true)
                        }
                        Text(
                            text = glyph.text,
                            fontFamily = fontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = fontSize,
                            color = inkColor,
                            textAlign = TextAlign.Center,
                            softWrap = false,
                            modifier = glyphModifier
                        )
                    }
                }
            }
        }
    }
}

/**
 * 书籍封面展台组件，根据 [skeuomorphic] 在实体拟物书芯与扁平悬浮卡片形态间自适应切换。
 */
@Composable
fun BookCover(
    book: Book,
    modifier: Modifier = Modifier,
    skeuomorphic: Boolean = true,
    isOpeningAsCover: Boolean = false,
    shape: Shape = bookCoverShape(skeuomorphic),
    elevation: Dp = if (skeuomorphic) 0.dp else 2.dp,
    border: androidx.compose.foundation.BorderStroke? = null
) {
    BookCover(
        title = book.title,
        modifier = modifier,
        bookId = book.id,
        coverPath = book.coverPath,
        skeuomorphic = skeuomorphic,
        isOpeningAsCover = isOpeningAsCover,
        shape = shape,
        elevation = elevation,
        border = border
    )
}

/**
 * 通用物理封面展台容器：
 * 根据 [skeuomorphic] 自动渲染 3.dp 纸叠书芯（[PageBlockDepth]）与双层环境光/聚光阴影，
 * 或退化为扁平带阴影的悬浮 [Surface]。单书封面与分组多封面拼贴共享此物理底座。
 * [baseAlpha] 控制原位阴影与书芯底座的渐变凝聚不透明度，在转场飞行接近落位时实现平滑吸附。
 */
@Composable
fun BookCoverStage(
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = bookCoverShape(skeuomorphic),
    elevation: Dp = if (skeuomorphic) 0.dp else 2.dp,
    border: androidx.compose.foundation.BorderStroke? = null,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceBright,
    surfaceModifier: Modifier = Modifier,
    baseAlpha: Float = 1f,
    content: @Composable () -> Unit
) {
    if (skeuomorphic) {
        val palette = rememberPagePalette()
        val stageModifier = if (baseAlpha > 0.001f) {
            modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .shadow(
                    elevation = 6.dp * baseAlpha,
                    shape = PageBlockShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.22f * baseAlpha),
                    spotColor = Color.Black.copy(alpha = 0.30f * baseAlpha)
                )
                .pageBlock(palette, alpha = baseAlpha)
        } else {
            modifier.aspectRatio(BUNKOBON_ASPECT_RATIO)
        }
        Box(
            modifier = stageModifier
        ) {
            Surface(
                shape = shape,
                tonalElevation = 1.dp,
                border = border,
                color = surfaceColor,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = PageBlockDepth, bottom = PageBlockDepth)
                    .then(surfaceModifier),
                content = content
            )
        }
    } else {
        Surface(
            shape = shape,
            shadowElevation = elevation * baseAlpha,
            tonalElevation = 2.dp,
            border = border,
            color = surfaceColor,
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .then(surfaceModifier),
            content = content
        )
    }
}

/**
 * 基础元数据重载版本，用于详情页 Hero 展示或独立预览。
 */
@Composable
fun BookCover(
    title: String,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    skeuomorphic: Boolean = true,
    isOpeningAsCover: Boolean = false,
    shape: Shape = bookCoverShape(skeuomorphic),
    elevation: Dp = if (skeuomorphic) 0.dp else 2.dp,
    border: androidx.compose.foundation.BorderStroke? = null
) {
    val activeTransition = LocalActiveCoverTransition.current
    val baseAlpha = if (isOpeningAsCover && bookId != null && activeTransition != null && activeTransition.bookId == bookId) {
        activeTransition.baseAlpha
    } else {
        1f
    }

    val coverSharedModifier = if (bookId != null) {
        Modifier.bookCoverSharedBounds(
            bookId = bookId,
            coverShape = shape,
            isOpeningAsCover = isOpeningAsCover
        )
    } else {
        Modifier
    }

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = shape,
        elevation = elevation,
        border = border,
        surfaceModifier = coverSharedModifier,
        baseAlpha = baseAlpha
    ) {
        BookCoverArtwork(
            title = title,
            bookId = bookId,
            coverPath = coverPath,
            shape = shape,
            showSpineLine = skeuomorphic,
            modifier = Modifier.fillMaxSize()
        )
    }
}

