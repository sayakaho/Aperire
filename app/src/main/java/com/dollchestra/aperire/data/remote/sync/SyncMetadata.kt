package com.dollchestra.aperire.data.remote.sync

import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.reader.ReadingSettings
import kotlinx.serialization.Serializable

const val CURRENT_SYNC_VERSION = 2
const val DEFAULT_HIGHLIGHT_COLOR_HEX = "#FFEB3B"

/**
 * 云端同步全局元数据快照结构（映射 sync_metadata.json）。
 * 以图书内容指纹 [fileHash] 为全局统一锚点解耦本地 SQLite 自增 ID；
 * 时间戳字段均遵循物理毫秒时间戳契约。
 */
@Serializable
data class SyncMetadata(
    val version: Int = CURRENT_SYNC_VERSION,
    val deviceId: String = "",
    val deviceName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val progress: List<SyncProgressRecord>? = null,
    val annotations: SyncAnnotationsRecord? = null,
    val categories: SyncCategoriesRecord? = null,
    val history: List<SyncHistoryRecord>? = null,
    val settings: SyncAppSettingsRecord? = null
)

/**
 * 单本图书阅读双游标进度同步传输模型。
 */
@Serializable
data class SyncProgressRecord(
    val fileHash: String,
    val resumeChapterIndex: Int = 0,
    val resumeCharOffset: Int = 0,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float = 0f,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val lastReadTime: Long = 0L
)

/**
 * 书签与划线批注聚合同步传输模型。
 */
@Serializable
data class SyncAnnotationsRecord(
    val bookmarks: List<SyncBookmarkItem> = emptyList(),
    val highlights: List<SyncHighlightItem> = emptyList()
)

/**
 * 单条书签同步条目。
 */
@Serializable
data class SyncBookmarkItem(
    val fileHash: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = 0L
)

/**
 * 单条划线高亮与笔记批注同步条目。
 */
@Serializable
data class SyncHighlightItem(
    val fileHash: String,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val selectedText: String,
    val note: String? = null,
    val colorHex: String = DEFAULT_HIGHLIGHT_COLOR_HEX,
    val createdAt: Long = 0L
)

/**
 * 书架分类列表与图书归属绑定同步传输模型。
 */
@Serializable
data class SyncCategoriesRecord(
    val categories: List<String> = emptyList(),
    val bookBindings: List<SyncCategoryBinding> = emptyList()
)

/**
 * 单条图书与自定义分类归属绑定同步记录。
 */
@Serializable
data class SyncCategoryBinding(
    val categoryName: String,
    val fileHash: String
)

/**
 * 单次阅读历史会话同步传输记录。
 */
@Serializable
data class SyncHistoryRecord(
    val fileHash: String,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int
)

/**
 * 应用偏好设置同步传输快照（仅包含便携通用配置，严格剔除账号密码与本地路径）。
 */
@Serializable
data class SyncAppSettingsRecord(
    val updatedAt: Long = System.currentTimeMillis(),
    val appearanceSettings: AppearanceSettings? = null,
    val readingSettings: ReadingSettings? = null,
    val bookshelfSettings: BookshelfSettings? = null,
    val bookManagementSettings: BookManagementSettings? = null
)
