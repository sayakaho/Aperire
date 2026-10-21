package com.dollchestra.aperire.ui.navigation

import kotlinx.serialization.Serializable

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
 * 全屏阅读器独立舞台路由。
 *
 * @property bookId 目标书籍主键 ID
 * @property initialChapterIndex 初始跳转的目标章节索引（0-based），为 null 时自动恢复上次阅读进度
 * @property isOpeningAsCover 是否以封面章节模式启动（触发封面共享元素转场）
 */
@Serializable
data class ReaderRoute(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    val isOpeningAsCover: Boolean = false,
) : AperireRoute

/**
 * 书籍详情与元数据编辑页路由。
 *
 * @property bookId 目标书籍主键 ID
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
 * 数据备份与导出恢复设置页路由。
 */
@Serializable
data object DataBackupSettingsRoute : RegularRoute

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
 * 关于应用与致谢信息页路由。
 */
@Serializable
data object AboutSettingsRoute : RegularRoute

/**
 * 将路由实体序列化为紧凑字符串，用于导航状态持久化与快照保存。
 *
 * @return 紧凑格式的路由序列化字符串
 */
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

/**
 * 将序列化字符串反序列化为顶层路由实体 [AperireRoute]。
 *
 * @param raw 路由序列化原始字符串
 * @return 解析得到的 [AperireRoute] 实例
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
 *
 * @param raw 路由序列化原始字符串
 * @return 解析得到的 [RegularRoute] 实例
 */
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
