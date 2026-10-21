package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.datastore.AppearanceSettingsStore
import com.dollchestra.aperire.data.datastore.BookManagementSettingsStore
import com.dollchestra.aperire.data.datastore.BookshelfSettingsStore
import com.dollchestra.aperire.data.datastore.GoogleAccountStore
import com.dollchestra.aperire.data.datastore.ReadingSettingsStore
import com.dollchestra.aperire.data.datastore.SyncSettingsStore
import com.dollchestra.aperire.data.datastore.WebDavConfigStore
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator

/**
 * 应用级仓储、存储与协调器单例的统一服务定位器。
 *
 * 保证所有领域仓储及其协作者在进程生命周期内共享同一实例，避免各 ViewModel 重复构造
 * 导致缓存分裂与协调器状态不一致。首次访问时以 [Context.getApplicationContext] 延迟安全初始化。
 */
object RepositoryProvider {

    @Volatile
    private var instance: Holder? = null

    private class Holder(context: Context) {
        val bookRepository = BookRepository(context)
        val categoryRepository = CategoryRepository(context)
        val annotationRepository = AnnotationRepository(context)
        val bookContentLoader = BookContentLoader(context)
        val bookIntegrityHealer = BookIntegrityHealer(
            context = context,
            bookRepository = bookRepository
        )
        val bookIngestionPipeline = BookIngestionPipeline(
            context = context,
            categoryRepository = categoryRepository
        )
        val readingSettingsStore = ReadingSettingsStore(context)
        val bookshelfSettingsStore = BookshelfSettingsStore(context)
        val appearanceSettingsStore = AppearanceSettingsStore(context)
        val bookManagementSettingsStore = BookManagementSettingsStore(context)
        val webDavConfigStore = WebDavConfigStore(context)
        val googleAccountStore = GoogleAccountStore(context)
        val syncSettingsStore = SyncSettingsStore(context)
        val syncCoordinator = SyncCoordinator(
            context = context,
            bookRepository = bookRepository,
            categoryRepository = categoryRepository,
            annotationRepository = annotationRepository,
            bookContentLoader = bookContentLoader,
            bookIngestionPipeline = bookIngestionPipeline,
            syncSettingsStore = syncSettingsStore,
            appearanceSettingsStore = appearanceSettingsStore,
            readingSettingsStore = readingSettingsStore,
            bookshelfSettingsStore = bookshelfSettingsStore,
            bookManagementSettingsStore = bookManagementSettingsStore
        )
        val webDavRepository = WebDavRepository(
            configStore = webDavConfigStore,
            bookRepository = bookRepository,
            syncCoordinator = syncCoordinator
        )
        val cloudSyncRepository = CloudSyncRepository(
            googleAccountStore = googleAccountStore,
            syncCoordinator = syncCoordinator,
            webDavRepository = webDavRepository
        )
    }

    private fun holder(context: Context): Holder {
        return instance ?: synchronized(this) {
            instance ?: Holder(context.applicationContext).also { instance = it }
        }
    }

    /**
     * 获取书籍主表、章节查询、阅读进度与阅读历史仓储单例。
     */
    fun bookRepository(context: Context): BookRepository = holder(context).bookRepository

    /**
     * 获取书架分类与书籍关联多对多映射仓储单例。
     */
    fun categoryRepository(context: Context): CategoryRepository = holder(context).categoryRepository

    /**
     * 获取书签与划线笔记仓储单例。
     */
    fun annotationRepository(context: Context): AnnotationRepository = holder(context).annotationRepository

    /**
     * 获取正文富文本块、内容摘要与封面解码读取器单例。
     */
    fun bookContentLoader(context: Context): BookContentLoader = holder(context).bookContentLoader

    /**
     * 获取存量图书物理探针巡检与原位修改自愈服务单例。
     */
    fun bookIntegrityHealer(context: Context): BookIntegrityHealer = holder(context).bookIntegrityHealer

    /**
     * 获取图书导入、目录扫描与防重入库管线单例。
     */
    fun bookIngestionPipeline(context: Context): BookIngestionPipeline = holder(context).bookIngestionPipeline

    /**
     * 获取阅读器设置持久化存储单例。
     */
    fun readingSettingsStore(context: Context): ReadingSettingsStore = holder(context).readingSettingsStore

    /**
     * 获取书架视图与自定义分类排序设置存储单例。
     */
    fun bookshelfSettingsStore(context: Context): BookshelfSettingsStore = holder(context).bookshelfSettingsStore

    /**
     * 获取外观与主题样式设置存储单例。
     */
    fun appearanceSettingsStore(context: Context): AppearanceSettingsStore = holder(context).appearanceSettingsStore

    /**
     * 获取图书扫描规则与文件管理设置存储单例。
     */
    fun bookManagementSettingsStore(context: Context): BookManagementSettingsStore = holder(context).bookManagementSettingsStore

    /**
     * 获取 WebDAV 连接凭据与配置存储单例。
     */
    fun webDavConfigStore(context: Context): WebDavConfigStore = holder(context).webDavConfigStore

    /**
     * 获取 Google 账号授权信息与凭据存储单例。
     */
    fun googleAccountStore(context: Context): GoogleAccountStore = holder(context).googleAccountStore

    /**
     * 获取云同步维度勾选配置存储单例。
     */
    fun syncSettingsStore(context: Context): SyncSettingsStore = holder(context).syncSettingsStore

    /**
     * 获取云端快照组装与多维度同步编排协调器单例。
     */
    fun syncCoordinator(context: Context): SyncCoordinator = holder(context).syncCoordinator

    /**
     * 获取 WebDAV 协议服务仓储单例。
     */
    fun webDavRepository(context: Context): WebDavRepository = holder(context).webDavRepository

    /**
     * 获取多源云同步门面仓储单例。
     */
    fun cloudSyncRepository(context: Context): CloudSyncRepository = holder(context).cloudSyncRepository
}
