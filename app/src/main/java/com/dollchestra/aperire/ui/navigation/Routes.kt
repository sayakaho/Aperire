package com.dollchestra.aperire.ui.navigation

import androidx.annotation.StringRes
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.settings.SettingsCategory
import kotlinx.serialization.Serializable

/**
 * 主界面对外触发的统一导航意图动作密封契约。
 */
sealed interface MainNavAction {
    data class OpenBook(
        val bookId: Long,
        val chapterIndex: Int? = null,
        val isOpeningAsCover: Boolean = false,
    ) : MainNavAction

    data class OpenBookDetail(val bookId: Long) : MainNavAction
    data object OpenImport : MainNavAction
    data object OpenReadingStats : MainNavAction
    data object OpenCategoryManagement : MainNavAction
    data object OpenAccounts : MainNavAction
    data class OpenSettingsCategory(val category: SettingsCategory) : MainNavAction
    data class PrewarmRoute(val route: RegularRoute) : MainNavAction
    data class PrewarmBook(
        val bookId: Long,
        val isOpeningAsCover: Boolean = false,
    ) : MainNavAction
}

/**
 * 全局导航路由顶层密封契约。
 *
 * 划分独立全屏阅读器舞台路由（[ReaderRoute]）与常规页面栈路由（[RegularRoute]），
 * 驱动双轨舞台架构在进退场时分别执行原生 AOSP 动画与共享元素转场。
 */
sealed interface AperireRoute

/**
 * 常规页面栈（Regular Stack）路由密封契约。
 *
 * 纳入常规页面栈管理，支持 AOSP Activity 进退场动画与 Pixel 系统级预测式返回手势。
 */
sealed interface RegularRoute : AperireRoute

/**
 * 书架主界面路由。
 */
@Serializable
data object BookshelfRoute : RegularRoute

/**
 * 书架书籍导入与目录同步工作台路由。
 */
@Serializable
data object BookshelfImportRoute : RegularRoute

@Serializable
data object ReadingStatsRoute : RegularRoute

/**
 * 全屏阅读器独立舞台路由。
 */
@Serializable
data class ReaderRoute(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    val isOpeningAsCover: Boolean = false,
) : AperireRoute

/**
 * 书籍详情与元数据编辑页路由。
 */
@Serializable
data class BookDetailRoute(val bookId: Long) : RegularRoute

/**
 * 外观与主题设置页路由。
 */
@Serializable
data object AppearanceSettingsRoute : RegularRoute

/**
 * 调色板与配色预览页路由。
 */
@Serializable
data object PalettePreviewRoute : RegularRoute

/**
 * 书籍管理与存储设置页路由。
 */
@Serializable
data object BookManagementSettingsRoute : RegularRoute

/**
 * 书架视图与行为设置页路由。
 */
@Serializable
data object BookshelfSettingsRoute : RegularRoute

/**
 * 自定义分类管理页路由。
 */
@Serializable
data object CategoryManagementRoute : RegularRoute

/**
 * 本地存储分析与数据备份恢复设置页路由。
 */
@Serializable
data object StorageSettingsRoute : RegularRoute

/**
 * 云端同步与外部账户设置页路由。
 */
@Serializable
data object AccountsSettingsRoute : RegularRoute

/**
 * 阅读器通用行为与排版设置页路由。
 */
@Serializable
data object ReaderSettingsRoute : RegularRoute

/**
 * 自定义 CSS 样式编辑器路由。
 */
@Serializable
data object CustomCssEditorRoute : RegularRoute

/**
 * 阅读器正文字体管理与导入路由。
 */
@Serializable
data object ReaderFontSettingsRoute : RegularRoute

/**
 * 关于应用与致谢信息页路由。
 */
@Serializable
data object AboutSettingsRoute : RegularRoute

@Serializable
data object LicensesRoute : RegularRoute

/**
 * 将设置一级导航分类映射至对应全局常规路由。
 */
fun SettingsCategory.toRoute(): RegularRoute = when (this) {
    SettingsCategory.Appearance -> AppearanceSettingsRoute
    SettingsCategory.BookManagement -> BookManagementSettingsRoute
    SettingsCategory.Bookshelf -> BookshelfSettingsRoute
    SettingsCategory.Reader -> ReaderSettingsRoute
    SettingsCategory.DataAndBackup -> StorageSettingsRoute
    SettingsCategory.About -> AboutSettingsRoute
}

@StringRes
internal fun RegularRoute.shellTitleRes(): Int? = when (this) {
    BookshelfRoute -> null
    is BookDetailRoute -> null
    BookshelfImportRoute -> R.string.bookshelf_import_cd
    ReadingStatsRoute -> R.string.stats_title
    AppearanceSettingsRoute -> R.string.appearance_title
    PalettePreviewRoute -> R.string.palette_preview_title
    BookManagementSettingsRoute -> R.string.book_management_title
    BookshelfSettingsRoute -> R.string.bookshelf_settings_title
    CategoryManagementRoute -> R.string.bookshelf_settings_manage_categories
    StorageSettingsRoute -> R.string.data_backup_title
    AccountsSettingsRoute -> R.string.accounts_title
    ReaderSettingsRoute -> R.string.reader_settings_title
    CustomCssEditorRoute -> R.string.css_editor_title
    ReaderFontSettingsRoute -> R.string.reader_settings_font_family
    AboutSettingsRoute -> R.string.about_title
    LicensesRoute -> R.string.about_licenses
}

internal fun RegularRoute.supportsSpeculativePrewarm(): Boolean = when (this) {
    BookshelfRoute,
    BookshelfImportRoute -> false
    is BookDetailRoute,
    ReadingStatsRoute,
    AppearanceSettingsRoute,
    PalettePreviewRoute,
    BookManagementSettingsRoute,
    BookshelfSettingsRoute,
    CategoryManagementRoute,
    StorageSettingsRoute,
    AccountsSettingsRoute,
    ReaderSettingsRoute,
    CustomCssEditorRoute,
    ReaderFontSettingsRoute,
    AboutSettingsRoute,
    LicensesRoute -> true
}

/**
 * 将路由实体序列化为紧凑字符串，用于导航状态持久化与快照保存。
 */
internal fun AperireRoute.serialize(): String = when (this) {
    BookshelfRoute -> "BookshelfRoute"
    BookshelfImportRoute -> "BookshelfImportRoute"
    ReadingStatsRoute -> "ReadingStatsRoute"
    is ReaderRoute -> "ReaderRoute:$bookId:${initialChapterIndex ?: -1}:$isOpeningAsCover"
    is BookDetailRoute -> "BookDetailRoute:$bookId"
    AppearanceSettingsRoute -> "AppearanceSettingsRoute"
    PalettePreviewRoute -> "PalettePreviewRoute"
    BookManagementSettingsRoute -> "BookManagementSettingsRoute"
    BookshelfSettingsRoute -> "BookshelfSettingsRoute"
    CategoryManagementRoute -> "CategoryManagementRoute"
    StorageSettingsRoute -> "StorageSettingsRoute"
    AccountsSettingsRoute -> "AccountsSettingsRoute"
    ReaderSettingsRoute -> "ReaderSettingsRoute"
    CustomCssEditorRoute -> "CustomCssEditorRoute"
    ReaderFontSettingsRoute -> "ReaderFontSettingsRoute"
    AboutSettingsRoute -> "AboutSettingsRoute"
    LicensesRoute -> "LicensesRoute"
}

/**
 * 将序列化字符串反序列化为顶层路由实体 [AperireRoute]。
 */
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

/**
 * 将序列化字符串反序列化为常规页面栈路由 [RegularRoute]，解析失败时安全回退至 [BookshelfRoute]。
 */
internal fun deserializeRegularRoute(raw: String): RegularRoute {
    val parts = raw.split(":")
    return when (parts.getOrNull(0)) {
        "BookshelfRoute" -> BookshelfRoute
        "BookshelfImportRoute" -> BookshelfImportRoute
        "ReadingStatsRoute" -> ReadingStatsRoute
        "BookDetailRoute" -> BookDetailRoute(parts.getOrNull(1)?.toLongOrNull() ?: 0L)
        "AppearanceSettingsRoute" -> AppearanceSettingsRoute
        "PalettePreviewRoute" -> PalettePreviewRoute
        "BookManagementSettingsRoute" -> BookManagementSettingsRoute
        "BookshelfSettingsRoute" -> BookshelfSettingsRoute
        "CategoryManagementRoute" -> CategoryManagementRoute
        "StorageSettingsRoute" -> StorageSettingsRoute
        "AccountsSettingsRoute" -> AccountsSettingsRoute
        "ReaderSettingsRoute" -> ReaderSettingsRoute
        "CustomCssEditorRoute" -> CustomCssEditorRoute
        "ReaderFontSettingsRoute" -> ReaderFontSettingsRoute
        "AboutSettingsRoute" -> AboutSettingsRoute
        "LicensesRoute" -> LicensesRoute
        else -> BookshelfRoute
    }
}
