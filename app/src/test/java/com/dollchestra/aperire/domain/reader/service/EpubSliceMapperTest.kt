package com.dollchestra.aperire.domain.reader.service

import com.dollchestra.aperire.domain.reader.protocol.ReaderHyphens
import com.dollchestra.aperire.domain.reader.protocol.ReaderPageMode
import com.dollchestra.aperire.domain.reader.protocol.ReaderPageTurnAnimation
import com.dollchestra.aperire.domain.reader.protocol.ReaderTextAlign
import com.dollchestra.aperire.domain.model.settings.PageMode
import com.dollchestra.aperire.domain.model.settings.PageTurnAnimation
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubSliceMapperTest {

    @Test
    fun testFontFamilyMapping() {
        assertEquals("sans-serif", EpubSliceMapper.mapFontFamily("noto_sans"))
        assertEquals("serif", EpubSliceMapper.mapFontFamily("noto_serif"))
        assertEquals("STKaiti, 'KaiTi', '楷体', cursive, serif", EpubSliceMapper.mapFontFamily("kaiti"))
        assertEquals("system-ui, -apple-system, sans-serif", EpubSliceMapper.mapFontFamily("system"))
        assertEquals("other", EpubSliceMapper.mapFontFamily("other"))
    }

    @Test
    fun testTextAlignMapping() {
        assertEquals(ReaderTextAlign.LEFT, EpubSliceMapper.mapTextAlign("left"))
        assertEquals(ReaderTextAlign.JUSTIFY, EpubSliceMapper.mapTextAlign("justify"))
        assertEquals(ReaderTextAlign.JUSTIFY, EpubSliceMapper.mapTextAlign("center"))
    }

    @Test
    fun testHyphensMapping() {
        assertEquals(ReaderHyphens.AUTO, EpubSliceMapper.mapHyphens(true))
        assertEquals(ReaderHyphens.NONE, EpubSliceMapper.mapHyphens(false))
    }

    @Test
    fun testStyleClassesMapping() {
        val classes = EpubSliceMapper.mapStyleClasses(
            overrideFont = true,
            overrideLayout = true,
            disabledCssFilters = setOf("Colors", "Margins", "Alignment")
        )
        assertEquals(listOf("override-font", "override-layout", "filter-colors", "filter-margins", "filter-align"), classes)

        val emptyClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = false,
            overrideLayout = false,
            disabledCssFilters = emptySet()
        )
        assertTrue(emptyClasses.isEmpty())
    }

    @Test
    fun testPageModeMapping() {
        assertEquals(ReaderPageMode.PAGED, EpubSliceMapper.mapPageMode(PageMode.Horizontal))
        assertEquals(ReaderPageMode.VERTICAL, EpubSliceMapper.mapPageMode(PageMode.Vertical))
    }

    @Test
    fun testPageTurnAnimationMapping() {
        assertEquals(ReaderPageTurnAnimation.SLIDE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Slide))
        assertEquals(ReaderPageTurnAnimation.COVER, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Cover))
        assertEquals(ReaderPageTurnAnimation.FADE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Fade))
        assertEquals(ReaderPageTurnAnimation.COVER, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.Curl))
        assertEquals(ReaderPageTurnAnimation.NONE, EpubSliceMapper.mapPageTurnAnimation(PageTurnAnimation.None))
    }

    @Test
    fun testImageBrightnessMapping() {
        assertEquals(0.82f, EpubSliceMapper.mapImageBrightness(isDark = true), 0.001f)
        assertEquals(1.0f, EpubSliceMapper.mapImageBrightness(isDark = false), 0.001f)
    }

    @Test
    fun testSliceCommandCreation() {
        val settings = ReadingSettings(
            fontSizeSp = 20f,
            lineHeightMultiplier = 1.6f,
            fontPreset = "noto_serif",
            pageMode = PageMode.Horizontal,
            tapSidesToTurn = true
        )

        val paletteCmd = EpubSliceMapper.createPaletteCommand("#111111", "#EEEEEE", isDark = true)
        assertEquals("#111111", paletteCmd.bgHex)
        assertEquals("#EEEEEE", paletteCmd.fgHex)
        assertEquals(0.82f, paletteCmd.imgBrightness, 0.001f)

        val typographyCmd = EpubSliceMapper.createTypographyCommand(settings)
        assertEquals(20f, typographyCmd.fontSizePx, 0.001f)
        assertEquals(1.6f, typographyCmd.lineHeight, 0.001f)
        assertEquals("serif", typographyCmd.fontFamily)

        val pageModeCmd = EpubSliceMapper.createPageModeCommand(settings, scrollOverlapPx = 48f)
        assertEquals(ReaderPageMode.PAGED, pageModeCmd.mode)
        assertEquals(48f, pageModeCmd.scrollOverlapPx, 0.001f)

        val gesturesCmd = EpubSliceMapper.createGesturesCommand(settings)
        assertTrue(gesturesCmd.tapConfig.tapSidesToTurn)
    }

    @Test
    fun testChineseVariantMapping() {
        assertEquals("simplified", EpubSliceMapper.mapChineseVariant(1))
        assertEquals("traditional", EpubSliceMapper.mapChineseVariant(2))
        assertEquals(null, EpubSliceMapper.mapChineseVariant(0))
        assertEquals(null, EpubSliceMapper.mapChineseVariant(3))

        val simplifiedClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = false,
            overrideLayout = false,
            disabledCssFilters = emptySet(),
            chineseVariant = 1
        )
        assertEquals(listOf("chinese-simplified"), simplifiedClasses)

        val traditionalClasses = EpubSliceMapper.mapStyleClasses(
            overrideFont = true,
            overrideLayout = false,
            disabledCssFilters = setOf("Colors"),
            chineseVariant = 2
        )
        assertEquals(listOf("override-font", "filter-colors", "chinese-traditional"), traditionalClasses)
    }

    @Test
    fun testCreateInitialReaderConfig() {
        val settings = ReadingSettings(
            fontSizeSp = 18f,
            lineHeightMultiplier = 1.5f,
            paragraphSpacingDp = 10f,
            fontPreset = "noto_sans",
            pageMode = PageMode.Horizontal,
            pageTurnAnimation = PageTurnAnimation.Slide,
            chineseVariant = 1,
            tapSidesToTurn = true
        )

        val config = EpubSliceMapper.createInitialReaderConfig(
            chapterIndex = 2,
            initialProgress = 0.35f,
            initialCharOffset = 120,
            settings = settings,
            bgHex = "#FFFFFF",
            fgHex = "#000000",
            isDark = false,
            scrollOverlapPx = 40f,
            totalChapters = 10,
            minChapterIndex = 0,
            chapterUrls = listOf("url1", "url2"),
            requestId = 1002L
        )

        assertEquals(2, config.chapterIndex)
        assertEquals(0.35f, config.initialProgress, 0.001f)
        assertEquals(120, config.initialCharOffset)
        assertEquals("#FFFFFF", config.bgHex)
        assertEquals("#000000", config.fgHex)
        assertEquals(18f, config.fontSizePx, 0.001f)
        assertEquals(1.5f, config.lineHeightMultiplier, 0.001f)
        assertEquals(10f, config.paraSpacingPx, 0.001f)
        assertEquals(ReaderPageMode.PAGED, config.pageMode)
        assertEquals(ReaderPageTurnAnimation.SLIDE, config.pageTurnAnimation)
        assertEquals("sans-serif", config.fontFamily)
        assertEquals(1.0f, config.imgBrightness, 0.001f)
        assertEquals(10, config.totalChapters)
        assertEquals(0, config.minChapterIndex)
        assertEquals(listOf("url1", "url2"), config.chapterUrls)
        assertEquals(1002L, config.requestId)
        assertTrue(config.styleClasses.contains("chinese-simplified"))
        org.junit.Assert.assertNotNull(config.tapConfig)
        assertTrue(config.tapConfig!!.tapSidesToTurn)
    }

    @Test
    fun testComputeLayoutSignatureInvalidation() {
        val base = ReadingSettings()
        val baseSig = EpubSliceMapper.computeLayoutSignature(base)

        assertEquals(baseSig, EpubSliceMapper.computeLayoutSignature(base.copy(tapSidesToTurn = false)))
        org.junit.Assert.assertNotEquals(baseSig, EpubSliceMapper.computeLayoutSignature(base.copy(fontSizeSp = 22f)))
        org.junit.Assert.assertNotEquals(baseSig, EpubSliceMapper.computeLayoutSignature(base.copy(scrollOverlapDp = 64f)))
        org.junit.Assert.assertNotEquals(baseSig, EpubSliceMapper.computeLayoutSignature(base.copy(overrideBookLayout = true)))
        org.junit.Assert.assertNotEquals(baseSig, EpubSliceMapper.computeLayoutSignature(base.copy(pagePaddingTopDp = 32f)))
        org.junit.Assert.assertNotEquals(baseSig, EpubSliceMapper.computeLayoutSignature(base.copy(pageMode = PageMode.Vertical)))
    }
}
