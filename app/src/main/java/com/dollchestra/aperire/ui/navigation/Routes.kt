package com.dollchestra.aperire.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
object BookshelfRoute

@Serializable
data class ReaderRoute(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    val isOpeningAsCover: Boolean = false
)

@Serializable
data class BookDetailRoute(val bookId: Long)

@Serializable
object AppearanceSettingsRoute

@Serializable
object PalettePreviewRoute

@Serializable
object BookManagementSettingsRoute

@Serializable
object BookshelfSettingsRoute

@Serializable
object CategoryManagementRoute

@Serializable
object DataBackupSettingsRoute

@Serializable
object AccountsSettingsRoute

@Serializable
object ReaderSettingsRoute

@Serializable
object CustomCssEditorRoute

@Serializable
object AboutSettingsRoute
