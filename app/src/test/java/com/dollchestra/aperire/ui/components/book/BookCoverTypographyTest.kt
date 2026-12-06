package com.dollchestra.aperire.ui.components.book

import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.ui.components.book.procedural.hslToColor
import com.dollchestra.aperire.ui.components.book.procedural.resolveProceduralCoverSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookCoverTypographyTest {

    @Test
    fun `isCjkBookTitle detects Chinese Japanese Korean and Latin titles`() {
        assertTrue(isCjkBookTitle("人间失格"))
        assertTrue(isCjkBookTitle("銀河鉄道の夜"))
        assertTrue(isCjkBookTitle("こころ"))
        assertTrue(isCjkBookTitle("채식주의자"))
        assertTrue(isCjkBookTitle("1Q84（上）"))
        assertTrue(isCjkBookTitle("Re：从零开始的异世界生活"))
        assertFalse(isCjkBookTitle("1Q84"))
        assertFalse(isCjkBookTitle("The Great Gatsby"))
        assertFalse(isCjkBookTitle("1984"))
    }

    @Test
    fun `toVerticalPresentationGlyph maps punctuation using bundled serif rotation and canvas colon without U+FE10 tofu risk`() {
        assertEquals(VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon), toVerticalPresentationGlyph("："))
        assertEquals(VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon), toVerticalPresentationGlyph(":"))
        assertEquals(VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon), toVerticalPresentationGlyph(";"))
        assertEquals(VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("「"))
        assertEquals(VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("」"))
        assertEquals(VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("“"))
        assertEquals(VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("("))
        assertEquals(VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph(")"))
        assertEquals(VerticalPresentationGlyph("…", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("…"))
        assertEquals(VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("—"))
        assertEquals(VerticalPresentationGlyph("ー", VerticalGlyphMode.Rotate90), toVerticalPresentationGlyph("ー"))
        assertEquals(VerticalPresentationGlyph("、", VerticalGlyphMode.UpperRightOffset), toVerticalPresentationGlyph("、"))
        assertEquals(VerticalPresentationGlyph("。", VerticalGlyphMode.UpperRightOffset), toVerticalPresentationGlyph("。"))
        assertEquals(VerticalPresentationGlyph("人", VerticalGlyphMode.Upright), toVerticalPresentationGlyph("人"))
    }

    @Test
    fun `planVerticalDaisanLayout wraps long titles across columns without truncation within bounds`() {
        val shortLayout = planVerticalDaisanLayout("人间失格")
        assertEquals(1, shortLayout.columns.size)
        assertEquals(listOf("人", "间", "失", "格"), shortLayout.columns[0].map { it.text })

        val mediumLayout = planVerticalDaisanLayout("置身事内：中国政府与经济发展")
        assertEquals(2, mediumLayout.columns.size)
        assertEquals(14, mediumLayout.columns.sumOf { it.size })
        assertEquals(VerticalGlyphMode.VerticalColon, mediumLayout.columns[0][4].mode)

        val longTitle = "关于我在无意间被隔壁的天使变成废柴这件事（第一卷）"
        val longLayout = planVerticalDaisanLayout(longTitle)
        val flattened = longLayout.columns.flatten().joinToString("") { it.text }
        assertTrue(longLayout.columns.size >= 3)
        assertEquals(longTitle, flattened)

        val ultraLongTitle = "一二三四五六七八九十".repeat(6)
        val ultraLayout = planVerticalDaisanLayout(ultraLongTitle, maxDaisanWidthDp = 100f, maxDaisanHeightDp = 160f)
        assertEquals(60, ultraLayout.columns.sumOf { it.size })
        val maxRows = ultraLayout.columns.maxOf { it.size }
        val totalHeight = ultraLayout.padVerticalDp * 2f +
            maxRows * ultraLayout.cellSizeDp +
            (maxRows - 1) * ultraLayout.glyphGapDp
        val totalWidth = ultraLayout.padHorizontalDp * 2f +
            ultraLayout.columns.size * ultraLayout.cellSizeDp +
            (ultraLayout.columns.size - 1) * ultraLayout.colGapDp
        assertTrue("Height $totalHeight exceeded 160", totalHeight <= 160f)
        assertTrue("Width $totalWidth exceeded 100", totalWidth <= 100f)
    }

    @Test
    fun `resolveProceduralCoverSpec handles Int MIN_VALUE hash titles and computes accurate HSL colors`() {
        val minHashString = "polygenelubricants"
        assertEquals(Int.MIN_VALUE, minHashString.hashCode())
        val lightSpec = resolveProceduralCoverSpec(minHashString, isDarkSurface = false)
        val darkSpec = resolveProceduralCoverSpec(minHashString, isDarkSurface = true)
        assertEquals(lightSpec.seed, darkSpec.seed)
        assertEquals(lightSpec.motif, darkSpec.motif)
        assertEquals(lightSpec.composition, darkSpec.composition)
        assertTrue(lightSpec.palette.background.alpha == 1f)
        assertTrue(darkSpec.palette.background.alpha == 1f)

        val redAccent = hslToColor(hueDegrees = 0f, saturationPercent = 18f, lightnessPercent = 56f)
        assertEquals(0xA3, (redAccent.red * 255f + 0.5f).toInt())
        assertEquals(0x7B, (redAccent.green * 255f + 0.5f).toInt())
        assertEquals(0x7B, (redAccent.blue * 255f + 0.5f).toInt())
    }

    @Test
    fun `resolveCoverDecodeSize preserves exact target pixels clamps ceiling and falls back on invalid size`() {
        assertEquals(IntSize(342, 484), resolveCoverDecodeSize(IntSize(342, 484)))
        assertEquals(IntSize(1080, 1528), resolveCoverDecodeSize(IntSize(2000, 3000)))
        assertEquals(IntSize(384, 544), resolveCoverDecodeSize(null))
        assertEquals(IntSize(384, 544), resolveCoverDecodeSize(IntSize(0, 400)))
    }
}
