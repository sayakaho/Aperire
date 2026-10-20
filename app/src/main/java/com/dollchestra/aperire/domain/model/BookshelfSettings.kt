package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable

/**
 * 书架视图展示模式
 */
@Serializable
enum class BookshelfViewMode {
    Grid,
    List
}

/**
 * 默认排序依据
 */
@Serializable
enum class BookshelfSortBy {
    Title,
    Author,
    Series,
    DateAdded,
    PublishDate
}

/**
 * 排序升降序
 */
@Serializable
enum class BookshelfSortOrder {
    Descending,
    Ascending
}

/**
 * 书架全局配置模型
 */
@Serializable
data class BookshelfSettings(
    val viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    val coverOnly: Boolean = false,
    val directReading: Boolean = true,
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
    val showCardShadow: Boolean = false,
    val gridColumns: Int = 0,
    val twoLineTitle: Boolean = false,
    val sortBy: BookshelfSortBy = BookshelfSortBy.DateAdded,
    val sortOrder: BookshelfSortOrder = BookshelfSortOrder.Descending,
    val showCategoryCount: Boolean = false,
    val customCategories: List<String> = emptyList(),
    val refreshAutoScan: Boolean = false,
    val refreshCloudSync: Boolean = false
) {
    companion object {
        /** 全工程唯一的设置默认值基准 */
        val DEFAULT = BookshelfSettings()
    }
}

/**
 * 存量书籍物理探针巡检与原位自愈结果
 */
data class BookshelfInspectionResult(
    val totalChecked: Int = 0,
    val healedCount: Int = 0,
    val missingCount: Int = 0,
    val missingBookIds: List<Long> = emptyList()
)

/**
 * 云端同步操作结果状态
 */
sealed interface CloudSyncOutcome {
    data object Skipped : CloudSyncOutcome
    data object Success : CloudSyncOutcome
    data class Failed(val message: String?) : CloudSyncOutcome
}

/**
 * 下拉刷新三级任务聚合概要
 */
data class BookshelfRefreshSummary(
    val inspection: BookshelfInspectionResult = BookshelfInspectionResult(),
    val importedCount: Int = 0,
    val cloudSyncOutcome: CloudSyncOutcome = CloudSyncOutcome.Skipped
)

