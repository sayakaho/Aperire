package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.BookCssStyleFilter
import com.dollchestra.aperire.domain.model.BookshelfGridColumns
import com.dollchestra.aperire.domain.model.BookshelfSortBy
import com.dollchestra.aperire.domain.model.BookshelfSortOrder
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import com.dollchestra.aperire.domain.model.DarkModePreference
import com.dollchestra.aperire.domain.model.PaletteStylePreference

/* =========================================================================
 * 外观与主题偏好展示映射 (Appearance & Theme Presentation)
 * ========================================================================= */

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
 * 书架布局与排序偏好展示映射 (Bookshelf Settings Presentation)
 * ========================================================================= */

@get:StringRes
val BookshelfViewMode.labelRes: Int
    get() = when (this) {
        BookshelfViewMode.Grid -> R.string.bookshelf_settings_view_grid
        BookshelfViewMode.List -> R.string.bookshelf_settings_view_list
    }

@get:StringRes
val BookshelfGridColumns.labelRes: Int
    get() = when (this) {
        BookshelfGridColumns.Adaptive -> R.string.bookshelf_settings_columns_adaptive
        BookshelfGridColumns.Two -> R.string.bookshelf_settings_columns_two
        BookshelfGridColumns.Three -> R.string.bookshelf_settings_columns_three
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
 * 排版与 CSS 样式过滤展示映射 (Typography & CSS Filter Presentation)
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
