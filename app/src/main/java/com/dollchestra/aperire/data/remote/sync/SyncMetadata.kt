package com.dollchestra.aperire.data.remote.sync

import com.dollchestra.aperire.domain.model.settings.AppearanceSettings
import com.dollchestra.aperire.domain.model.settings.BookManagementSettings
import com.dollchestra.aperire.domain.model.settings.BookshelfSettings
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import kotlinx.serialization.Serializable

/**
 * 云端同步全局元数据快照结构（映射 sync_metadata.json）。
 *
 * 职责与业务边界：
 * - 以文件内容哈希 [fileHash] 为核心统一锚点，彻底解耦物理存储路径与本地 SQLite 自增 ID；
 * - 集中承载阅读进度、书签高亮批注、书架分类结构、阅读历史会话、通用偏好设置与原始书籍资源清单。
 *
 * @property updatedAt 快照生成的物理毫秒时间戳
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
 * 单本图书阅读双游标进度同步传输模型。
 *
 * @property fileHash 目标图书内容 SHA-256 唯一指纹
 * @property lastReadTime 最后一次阅读更新的物理毫秒时间戳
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
 *
 * @property fileHash 目标图书内容 SHA-256
 * @property createdAt 创建物理毫秒时间戳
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
 *
 * @property fileHash 目标图书内容 SHA-256
 * @property startCharOffset 章节内起始闭区间偏移
 * @property endCharOffset 章节内结束开区间偏移
 * @property createdAt 创建物理毫秒时间戳
 */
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
 * 书架分类列表与图书归属绑定同步传输模型。
 */
@Serializable
data class SyncCategoriesRecord(
    val categories: List<String> = emptyList(),
    val bookBindings: List<SyncCategoryBinding> = emptyList()
)

/**
 * 单条图书与自定义分类归属绑定同步记录。
 *
 * @property fileHash 关联图书内容 SHA-256
 */
@Serializable
data class SyncCategoryBinding(
    val categoryName: String,
    val fileHash: String
)

/**
 * 单次阅读历史会话同步传输记录。
 *
 * @property fileHash 关联图书内容 SHA-256
 * @property startedAt 会话开始物理毫秒时间戳
 * @property endedAt 会话结束物理毫秒时间戳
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
 * 应用偏好设置同步传输快照（仅同步便携通用配置，严格剔除账号密码与本地 SAF 目录）。
 *
 * @property updatedAt 快照生成的物理毫秒时间戳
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
 * 远端存储的书籍本体与封面图片资产同步清单记录。
 *
 * @property fileHash 图书内容 SHA-256 唯一指纹
 * @property bookUuid 跨端业务 UUID
 * @property remoteFileName 远端云存储中对应的实际文件名称
 * @property remoteCoverName 远端云存储中对应的封面图像名称，可空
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
