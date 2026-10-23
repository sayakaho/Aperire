package com.dollchestra.aperire.domain.model.reader

import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.settings.descRes
import com.dollchestra.aperire.ui.settings.titleRes
import org.junit.Assert.assertEquals
import org.junit.Test

class BookCssStyleFilterTest {

    @Test
    fun testBookCssStyleFilterEntriesAndResourceMapping() {
        val entries = BookCssStyleFilter.entries
        assertEquals(6, entries.size)

        assertEquals(R.string.reader_settings_disable_css_opt_color, BookCssStyleFilter.Colors.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_color_desc, BookCssStyleFilter.Colors.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_font, BookCssStyleFilter.Fonts.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_font_desc, BookCssStyleFilter.Fonts.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_size_height, BookCssStyleFilter.Sizes.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_size_height_desc, BookCssStyleFilter.Sizes.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_margins, BookCssStyleFilter.Margins.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_margins_desc, BookCssStyleFilter.Margins.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_align, BookCssStyleFilter.Alignment.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_align_desc, BookCssStyleFilter.Alignment.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_decorations, BookCssStyleFilter.Decorations.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_decorations_desc, BookCssStyleFilter.Decorations.descRes)
    }
}
