package com.dollchestra.aperire.domain.model.settings

import kotlinx.serialization.Serializable

/**
 * 云端同步维度与传输策略配置
 */
@Serializable
data class SyncSettings(
    val syncReadingProgress: Boolean = true,
    val syncAnnotations: Boolean = true,
    val syncCategories: Boolean = true,
    val syncHistory: Boolean = true,
    val syncSettings: Boolean = false,
    val syncBookFiles: Boolean = false,
    val syncBookFilesWifiOnly: Boolean = true
)
