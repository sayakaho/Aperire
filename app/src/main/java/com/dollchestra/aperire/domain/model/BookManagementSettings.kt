package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable

/**
 * 预设支持的书籍格式
 */
@Serializable
enum class BookFormat(
    val extension: String,
    val displayName: String
) {
    TXT("txt", "TXT"),
    EPUB("epub", "EPUB");

    companion object {
        val DEFAULT_EXTENSIONS: Set<String> = entries.map { it.extension }.toSet()

        fun fromExtension(ext: String): BookFormat? {
            return entries.firstOrNull { it.extension.equals(ext, ignoreCase = true) }
        }
    }
}

/**
 * 最小文件大小过滤预设选项
 */
data class FileSizeOption(
    val sizeKb: Int
) {
    companion object {
        val PRESETS = listOf(
            FileSizeOption(0),     // 不限制
            FileSizeOption(20),    // 20 KB
            FileSizeOption(50),    // 50 KB (默认)
            FileSizeOption(100),   // 100 KB
            FileSizeOption(500),   // 500 KB
            FileSizeOption(1024)   // 1 MB
        )
    }
}

/**
 * 书籍管理全局配置模型
 */
@Serializable
data class BookManagementSettings(
    val scanDirectories: List<String> = emptyList(),
    val excludedDirectories: List<String> = emptyList(),
    val supportedExtensions: Set<String> = BookFormat.DEFAULT_EXTENSIONS,
    val minFileSizeKb: Int = 0,
    val autoScanOnLaunch: Boolean = true,
    val singleFileDirectImport: Boolean = true,
    val lastScanTimestamp: Long = 0L
)
