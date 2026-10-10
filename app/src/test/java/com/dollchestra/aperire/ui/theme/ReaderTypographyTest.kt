package com.dollchestra.aperire.ui.theme

import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTypographyTest {

    @Test
    fun testToReaderFontFamily() {
        assertEquals(FontFamily.SansSerif, "noto_sans".toReaderFontFamily())
        assertEquals(FontFamily.Serif, "noto_serif".toReaderFontFamily())
        assertEquals(FontFamily.Cursive, "kaiti".toReaderFontFamily())
        assertEquals(FontFamily.Default, "system".toReaderFontFamily())
        assertEquals(FontFamily.Default, null.toReaderFontFamily())
        assertEquals(FontFamily.Default, "unknown_custom_id".toReaderFontFamily())
    }

    @Test
    fun testDefaultReaderFontOptions() {
        assertEquals(4, DefaultReaderFontOptions.size)
        assertEquals("system", DefaultReaderFontOptions[0].id)
        assertEquals("noto_sans", DefaultReaderFontOptions[1].id)
        assertEquals("noto_serif", DefaultReaderFontOptions[2].id)
        assertEquals("kaiti", DefaultReaderFontOptions[3].id)
    }
}
