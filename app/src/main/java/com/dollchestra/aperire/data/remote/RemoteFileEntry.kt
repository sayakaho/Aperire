package com.dollchestra.aperire.data.remote

/**
 * 远端目录浏览与递归扫描的通用文件/目录元数据条目。
 */
data class RemoteFileEntry(
    val idOrPath: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val lastModifiedMillis: Long = 0L,
    val displayPath: String = name,
)
