package com.dollchestra.aperire.data.remote.sync

import kotlinx.serialization.Serializable

/**
 * 云端同步全局元数据快照结构（sync_metadata.json）
 * 以内容指纹 fileHash 作为核心锚点，解耦物理路径与书名
 */
@Serializable
data class SyncMetadata(
    val version: Int = 1,
    val deviceId: String = "",
    val deviceName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val books: List<SyncBookRecord> = emptyList()
)

/**
 * 快照中的单本图书阅读状态记录
 */
@Serializable
data class SyncBookRecord(
    val fileHash: String,
    val title: String,
    val author: String? = null,
    val format: String,
    val remoteFileName: String = "",
    val chapterIndex: Int = 0,
    val chapterProgress: Float = 0f,
    val progressPercent: Float = 0f,
    val lastReadTime: Long = System.currentTimeMillis()
)
