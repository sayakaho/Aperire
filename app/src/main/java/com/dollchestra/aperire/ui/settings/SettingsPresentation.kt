/**
 * 设置中心各偏好枚举项的本地化展示文案映射。
 */

package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference

/* =========================================================================
 * 外观与主题偏好展示映射 (Appearance & Theme Presentation)
 * ========================================================================= */

/** 界面语言偏好对应的本地化文本资源 ID。 */
@get:StringRes
val AppLanguage.labelRes: Int
    get() = when (this) {
        AppLanguage.System -> R.string.appearance_language_system
        AppLanguage.English -> R.string.appearance_language_en
        AppLanguage.SimplifiedChinese -> R.string.appearance_language_zh_hans
        AppLanguage.Japanese -> R.string.appearance_language_ja
    }

/** 暗色模式偏好对应的本地化文本资源 ID。 */
@get:StringRes
val DarkModePreference.labelRes: Int
    get() = when (this) {
        DarkModePreference.System -> R.string.appearance_theme_mode_system
        DarkModePreference.Light -> R.string.appearance_theme_mode_light
        DarkModePreference.Dark -> R.string.appearance_theme_mode_dark
    }

/** 动态调色板风格对应的本地化文本资源 ID。 */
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

/** 书架视图模式（网格/列表）对应的本地化文本资源 ID。 */
@get:StringRes
val BookshelfViewMode.labelRes: Int
    get() = when (this) {
        BookshelfViewMode.Grid -> R.string.bookshelf_settings_view_grid
        BookshelfViewMode.List -> R.string.bookshelf_settings_view_list
    }

/** 书架排序依据维度对应的本地化文本资源 ID。 */
@get:StringRes
val BookshelfSortBy.labelRes: Int
    get() = when (this) {
        BookshelfSortBy.Title -> R.string.bookshelf_settings_sort_book_title
        BookshelfSortBy.Author -> R.string.bookshelf_settings_sort_author
        BookshelfSortBy.Series -> R.string.bookshelf_settings_sort_series
        BookshelfSortBy.DateAdded -> R.string.bookshelf_settings_sort_date_added
        BookshelfSortBy.PublishDate -> R.string.bookshelf_settings_sort_publish_date
    }

/** 书架排序顺序（降序/升序）对应的本地化文本资源 ID。 */
@get:StringRes
val BookshelfSortOrder.labelRes: Int
    get() = when (this) {
        BookshelfSortOrder.Descending -> R.string.bookshelf_settings_sort_descending
        BookshelfSortOrder.Ascending -> R.string.bookshelf_settings_sort_ascending
    }

/* =========================================================================
 * 排版与 CSS 样式过滤展示映射 (Typography & CSS Filter Presentation)
 * ========================================================================= */

/** 书籍 CSS 样式过滤器选项标题对应的本地化文本资源 ID。 */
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

/** 书籍 CSS 样式过滤器选项详细说明对应的本地化文本资源 ID。 */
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
