package com.dollchestra.aperire.data.remote.sync

import com.dollchestra.aperire.domain.model.AppearanceSettings
import com.dollchestra.aperire.domain.model.BookManagementSettings
import com.dollchestra.aperire.domain.model.BookshelfSettings
import com.dollchestra.aperire.domain.model.ReadingSettings
import kotlinx.serialization.Serializable

/**
 * 云端同步全局元数据快照结构（sync_metadata.json）
 * 以内容指纹 fileHash 作为核心锚点，解耦物理路径与设备本地 ID。
 */
@Serializable
data class SyncMetadata(
    val version: Int = 2,
    val deviceId: String = "",
    val deviceName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val progress: List<SyncProgressRecord>? = null,
    val annotations: SyncAnnotationsRecord? = null,
    val categories: SyncCategoriesRecord? = null,
    val history: List<SyncHistoryRecord>? = null,
    val settings: SyncAppSettingsRecord? = null,
    val booksManifest: List<SyncBookManifestRecord>? = null
)

/**
 * 单本图书阅读进度同步记录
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
 * 书签与划线批注同步记录
 */
@Serializable
data class SyncAnnotationsRecord(
    val bookmarks: List<SyncBookmarkItem> = emptyList(),
    val highlights: List<SyncHighlightItem> = emptyList()
)

@Serializable
data class SyncBookmarkItem(
    val fileHash: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = 0L
)

@Serializable
data class SyncHighlightItem(
    val fileHash: String,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val selectedText: String,
    val note: String? = null,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = 0L
)

/**
 * 书架自定义分类与图书归属关系同步记录
 */
@Serializable
data class SyncCategoriesRecord(
    val categories: List<String> = emptyList(),
    val bookBindings: List<SyncCategoryBinding> = emptyList()
)

@Serializable
data class SyncCategoryBinding(
    val categoryName: String,
    val fileHash: String
)

/**
 * 阅读历史会话同步记录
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
 * 应用内偏好设置同步记录（不包含云同步账号凭据与本地扫描绝对路径）
 */
@Serializable
data class SyncAppSettingsRecord(
    val updatedAt: Long = System.currentTimeMillis(),
    val appearanceSettings: AppearanceSettings? = null,
    val readingSettings: ReadingSettings? = null,
    val bookshelfSettings: BookshelfSettings? = null,
    val bookManagementSettings: BookManagementSettings? = null
)

/**
 * 书籍资源与元数据同步清单记录
 */
@Serializable
data class SyncBookManifestRecord(
    val fileHash: String,
    val bookUuid: String = "",
    val title: String,
    val originalFileName: String = "",
    val format: String,
    val fileSize: Long = 0L,
    val charset: String = "UTF-8",
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val originalTitle: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null,
    val remoteFileName: String,
    val remoteCoverName: String? = null
)
