package com.dollchestra.aperire.ui.components

import androidx.annotation.StringRes
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference

/* =========================================================================
 * 1. 外观与主题偏好 (Appearance & Theme)
 * ========================================================================= */

@get:StringRes
val AppLanguage.labelRes: Int
    get() = when (this) {
        AppLanguage.System -> R.string.appearance_language_system
        AppLanguage.English -> R.string.appearance_language_en
        AppLanguage.SimplifiedChinese -> R.string.appearance_language_zh_hans
        AppLanguage.Japanese -> R.string.appearance_language_ja
    }

@get:StringRes
val DarkModePreference.labelRes: Int
    get() = when (this) {
        DarkModePreference.System -> R.string.appearance_theme_mode_system
        DarkModePreference.Light -> R.string.appearance_theme_mode_light
        DarkModePreference.Dark -> R.string.appearance_theme_mode_dark
    }

@get:StringRes
val PaletteStylePreference.labelRes: Int
    get() = when (this) {
        PaletteStylePreference.TonalSpot -> R.string.appearance_palette_tonal_spot
        PaletteStylePreference.Neutral -> R.string.appearance_palette_neutral
        PaletteStylePreference.Vibrant -> R.string.appearance_palette_vibrant
        PaletteStylePreference.Expressive -> R.string.appearance_palette_expressive
        PaletteStylePreference.Rainbow -> R.string.appearance_palette_rainbow
        PaletteStylePreference.FruitSalad -> R.string.appearance_palette_fruit_salad
        PaletteStylePreference.Monochrome -> R.string.appearance_palette_monochrome
        PaletteStylePreference.Fidelity -> R.string.appearance_palette_fidelity
        PaletteStylePreference.Content -> R.string.appearance_palette_content
    }

/* =========================================================================
 * 2. 书架偏好与陈列维度 (Bookshelf & Library)
 * ========================================================================= */

@get:StringRes
val BookshelfViewMode.labelRes: Int
    get() = when (this) {
        BookshelfViewMode.Grid -> R.string.bookshelf_settings_view_grid
        BookshelfViewMode.List -> R.string.bookshelf_settings_view_list
    }

@get:StringRes
val BookshelfGroupBy.labelRes: Int
    get() = when (this) {
        BookshelfGroupBy.None -> R.string.bookshelf_group_by_none
        BookshelfGroupBy.Author -> R.string.bookshelf_group_by_author
        BookshelfGroupBy.Series -> R.string.bookshelf_group_by_series
    }

@get:StringRes
val BookshelfSortBy.labelRes: Int
    get() = when (this) {
        BookshelfSortBy.Title -> R.string.bookshelf_settings_sort_book_title
        BookshelfSortBy.Author -> R.string.bookshelf_settings_sort_author
        BookshelfSortBy.Series -> R.string.bookshelf_settings_sort_series
        BookshelfSortBy.DateAdded -> R.string.bookshelf_settings_sort_date_added
        BookshelfSortBy.PublishDate -> R.string.bookshelf_settings_sort_publish_date
    }

@get:StringRes
val BookshelfSortOrder.labelRes: Int
    get() = when (this) {
        BookshelfSortOrder.Descending -> R.string.bookshelf_settings_sort_descending
        BookshelfSortOrder.Ascending -> R.string.bookshelf_settings_sort_ascending
    }

/* =========================================================================
 * 3. 阅读器排版与样式过滤 (Reader & Typography)
 * ========================================================================= */

@get:StringRes
val BookCssStyleFilter.titleRes: Int
    get() = when (this) {
        BookCssStyleFilter.Colors -> R.string.reader_settings_disable_css_opt_color
        BookCssStyleFilter.Fonts -> R.string.reader_settings_disable_css_opt_font
        BookCssStyleFilter.Sizes -> R.string.reader_settings_disable_css_opt_size_height
        BookCssStyleFilter.Margins -> R.string.reader_settings_disable_css_opt_margins
        BookCssStyleFilter.Alignment -> R.string.reader_settings_disable_css_opt_align
        BookCssStyleFilter.Decorations -> R.string.reader_settings_disable_css_opt_decorations
    }

@get:StringRes
val BookCssStyleFilter.descRes: Int
    get() = when (this) {
        BookCssStyleFilter.Colors -> R.string.reader_settings_disable_css_opt_color_desc
        BookCssStyleFilter.Fonts -> R.string.reader_settings_disable_css_opt_font_desc
        BookCssStyleFilter.Sizes -> R.string.reader_settings_disable_css_opt_size_height_desc
        BookCssStyleFilter.Margins -> R.string.reader_settings_disable_css_opt_margins_desc
        BookCssStyleFilter.Alignment -> R.string.reader_settings_disable_css_opt_align_desc
        BookCssStyleFilter.Decorations -> R.string.reader_settings_disable_css_opt_decorations_desc
    }
