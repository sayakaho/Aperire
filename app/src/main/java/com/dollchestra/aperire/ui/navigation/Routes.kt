package com.dollchestra.aperire.ui.navigation

import kotlinx.serialization.Serializable

/**
 * 全局导航路由顶层密封契约。
 * 区分独立全屏阅读器舞台路由（[ReaderRoute]）与常规页面栈路由（[RegularRoute]）。
 */
sealed interface AperireRoute

/**
 * 常规页面栈（Regular Stack）路由密封契约。
 */
sealed interface RegularRoute : AperireRoute

@Serializable
data object BookshelfRoute : RegularRoute

@Serializable
data class ReaderRoute(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    val isOpeningAsCover: Boolean = false,
) : AperireRoute

@Serializable
data class BookDetailRoute(val bookId: Long) : RegularRoute

@Serializable
data object AppearanceSettingsRoute : RegularRoute

@Serializable
data object PalettePreviewRoute : RegularRoute

@Serializable
data object BookManagementSettingsRoute : RegularRoute

@Serializable
data object BookshelfSettingsRoute : RegularRoute

@Serializable
data object CategoryManagementRoute : RegularRoute

@Serializable
data object DataBackupSettingsRoute : RegularRoute

@Serializable
data object AccountsSettingsRoute : RegularRoute

@Serializable
data object ReaderSettingsRoute : RegularRoute

@Serializable
data object CustomCssEditorRoute : RegularRoute

@Serializable
data object AboutSettingsRoute : RegularRoute

internal fun AperireRoute.serialize(): String = when (this) {
    BookshelfRoute -> "BookshelfRoute"
    is ReaderRoute -> "ReaderRoute:$bookId:${initialChapterIndex ?: -1}:$isOpeningAsCover"
    is BookDetailRoute -> "BookDetailRoute:$bookId"
    AppearanceSettingsRoute -> "AppearanceSettingsRoute"
    PalettePreviewRoute -> "PalettePreviewRoute"
    BookManagementSettingsRoute -> "BookManagementSettingsRoute"
    BookshelfSettingsRoute -> "BookshelfSettingsRoute"
    CategoryManagementRoute -> "CategoryManagementRoute"
    DataBackupSettingsRoute -> "DataBackupSettingsRoute"
    AccountsSettingsRoute -> "AccountsSettingsRoute"
    ReaderSettingsRoute -> "ReaderSettingsRoute"
    CustomCssEditorRoute -> "CustomCssEditorRoute"
    AboutSettingsRoute -> "AboutSettingsRoute"
}

internal fun deserializeRoute(raw: String): AperireRoute {
    val parts = raw.split(":")
    return when (parts.getOrNull(0)) {
        "ReaderRoute" -> {
            val bookId = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            val chapter = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it >= 0 }
            val isCover = parts.getOrNull(3)?.toBooleanStrictOrNull() ?: false
            ReaderRoute(bookId = bookId, initialChapterIndex = chapter, isOpeningAsCover = isCover)
        }
        else -> deserializeRegularRoute(raw)
    }
}

internal fun deserializeRegularRoute(raw: String): RegularRoute {
    val parts = raw.split(":")
    return when (parts.getOrNull(0)) {
        "BookshelfRoute" -> BookshelfRoute
        "BookDetailRoute" -> BookDetailRoute(parts.getOrNull(1)?.toLongOrNull() ?: 0L)
        "AppearanceSettingsRoute" -> AppearanceSettingsRoute
        "PalettePreviewRoute" -> PalettePreviewRoute
        "BookManagementSettingsRoute" -> BookManagementSettingsRoute
        "BookshelfSettingsRoute" -> BookshelfSettingsRoute
        "CategoryManagementRoute" -> CategoryManagementRoute
        "DataBackupSettingsRoute" -> DataBackupSettingsRoute
        "AccountsSettingsRoute" -> AccountsSettingsRoute
        "ReaderSettingsRoute" -> ReaderSettingsRoute
        "CustomCssEditorRoute" -> CustomCssEditorRoute
        "AboutSettingsRoute" -> AboutSettingsRoute
        else -> BookshelfRoute
    }
}
