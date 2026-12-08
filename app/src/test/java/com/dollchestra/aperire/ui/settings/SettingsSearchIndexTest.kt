package com.dollchestra.aperire.ui.settings

import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchIndexTest {

    private val sampleItems = listOf(
        ResolvedSettingsSearchItem(
            entry = SettingsSearchEntry(
                id = "appearance_theme",
                group = SettingsSearchGroup.Appearance,
                titleRes = R.string.appearance_theme_mode,
                icon = AperireIcons.DarkMode,
                target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
            ),
            title = "Theme",
            groupLabel = "Appearance",
            description = "Dark mode, dynamic color",
            haystack = "Theme Appearance Dark mode dynamic color 深色",
        ),
        ResolvedSettingsSearchItem(
            entry = SettingsSearchEntry(
                id = "reader_css",
                group = SettingsSearchGroup.Reader,
                titleRes = R.string.css_editor_title,
                icon = AperireIcons.Edit,
                target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
            ),
            title = "Custom CSS",
            groupLabel = "Reader",
            description = null,
            haystack = "Custom CSS Reader stylesheet 自定义样式",
        ),
        ResolvedSettingsSearchItem(
            entry = SettingsSearchEntry(
                id = "reader_fonts",
                group = SettingsSearchGroup.Reader,
                titleRes = R.string.reader_settings_font_family,
                icon = AperireIcons.Style,
                target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
            ),
            title = "Body font",
            groupLabel = "Reader",
            description = "Font family",
            haystack = "Body font Reader Font family 字体",
        ),
    )

    @Test
    fun filterSettingsSearchItems_matchesTokensRespectsGroupAndPrioritizesTitle() {
        assertTrue(filterSettingsSearchItems(sampleItems, "", null).isEmpty())

        val readerAll = filterSettingsSearchItems(sampleItems, "", SettingsSearchGroup.Reader)
        assertEquals(listOf("reader_css", "reader_fonts"), readerAll.map { it.entry.id })

        val byChineseAlias = filterSettingsSearchItems(sampleItems, "深色", null)
        assertEquals(listOf("appearance_theme"), byChineseAlias.map { it.entry.id })

        val byMultiToken = filterSettingsSearchItems(sampleItems, "reader css", null)
        assertEquals(listOf("reader_css"), byMultiToken.map { it.entry.id })

        val wrongGroup = filterSettingsSearchItems(sampleItems, "css", SettingsSearchGroup.Appearance)
        assertTrue(wrongGroup.isEmpty())
    }
}
