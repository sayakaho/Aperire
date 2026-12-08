package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.serialization.Serializable

/**
 * 导入书籍排序依据。
 */
enum class ImportSortBy {
    Name,
    Date,
    Size
}

/**
 * 导入书籍排序顺序。
 */
enum class ImportSortOrder {
    Ascending,
    Descending
}

/**
 * 导入工作台候选书籍来源筛选视图。
 */
@Serializable
enum class ImportSourceFilter {
    All,
    Local,
    WebDAV,
    S3,
    GoogleDrive,
    OneDrive
}

/**
 * 绑定至导入扫描管线的远端用户自管目录。
 */
@Serializable
data class CloudScanDirectory(
    val id: String,
    val serviceType: CloudServiceType,
    val remotePathOrId: String,
    val displayName: String,
    val displayPath: String
)

/**
 * 最小文件大小过滤预设选项。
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

enum class DiscoverTabVisibility {
    Auto,
    AlwaysShow,
    AlwaysHide,
}

/**
 * 书籍管理全局配置模型。
 */
@Serializable
data class BookManagementSettings(
    val scanDirectories: List<String> = emptyList(),
    val cloudScanDirectories: List<CloudScanDirectory> = emptyList(),
    val excludedDirectories: List<String> = emptyList(),
    val supportedExtensions: Set<String> = BookFormat.DEFAULT_EXTENSIONS,
    val minFileSizeKb: Int = 0,
    val autoSyncOnLaunch: Boolean = true,
    val syncCloudOnRefresh: Boolean = false,
    val singleFileDirectImport: Boolean = true,
    val importGroupByDirectory: Boolean = true,
    val importSortBy: ImportSortBy = ImportSortBy.Name,
    val importSortOrder: ImportSortOrder = ImportSortOrder.Ascending,
    val hideImportedBooks: Boolean = false,
    val discoverTabVisibility: DiscoverTabVisibility = DiscoverTabVisibility.Auto,
) {
    companion object {
        val DEFAULT = BookManagementSettings()
    }
}
