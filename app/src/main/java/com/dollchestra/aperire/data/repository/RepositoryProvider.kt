package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.sync.SyncCoordinator

/**
 * 应用级仓储、存储与协调器单例的统一服务定位器。
 *
 * 职责与业务边界：
 * - 集中管理应用全局各领域仓储、DataStore 偏好存储与同步协调器的延迟双检锁初始化；
 * - 确保进程生命周期内所有调用方共享同一套单例实例，杜绝因重复实例化引发的一级热缓存分裂与状态脱节；
 * - 不承载具体图书领域业务逻辑（由各领域仓储实现）。
 *
 * 生命周期与托管约束：
 * - 进程级全局单例对象（`object`），首次访问时以 [Context.getApplicationContext] 线程安全惰性构建。
 *
 * 并发与线程安全模型：
 * - 双检锁（Double-Checked Locking）模式配合 `@Volatile` 变量，多线程并发访问安全。
 */
object RepositoryProvider {

    @Volatile
    private var instance: Holder? = null

    /** 集中承载进程级所有单例实例的惰性持有容器 */
    private class Holder(context: Context) {
        val bookRepository = BookRepository(context)
        val categoryRepository = CategoryRepository(context)
        val annotationRepository = AnnotationRepository(context)
        val bookContentAccessor = BookContentAccessor(context, bookRepository)
        val bookIntegrityHealer = BookIntegrityHealer(
            context = context,
            bookRepository = bookRepository
        )
        val bookIngestionPipeline = BookIngestionPipeline(
            context = context,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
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
            bookContentAccessor = bookContentAccessor,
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
     *
     * @param context Android 上下文环境
     * @return [BookRepository] 进程单例
     */
    fun bookRepository(context: Context): BookRepository = holder(context).bookRepository

    /**
     * 获取书架分类与书籍关联多对多映射仓储单例。
     *
     * @param context Android 上下文环境
     * @return [CategoryRepository] 进程单例
     */
    fun categoryRepository(context: Context): CategoryRepository = holder(context).categoryRepository

    /**
     * 获取书签与划线笔记仓储单例。
     *
     * @param context Android 上下文环境
     * @return [AnnotationRepository] 进程单例
     */
    fun annotationRepository(context: Context): AnnotationRepository = holder(context).annotationRepository

    /**
     * 获取正文富文本块、内容摘要与封面解码读取器单例。
     *
     * @param context Android 上下文环境
     * @return [BookContentAccessor] 进程单例
     */
    fun bookContentAccessor(context: Context): BookContentAccessor = holder(context).bookContentAccessor

    /**
     * 获取存量图书物理探针巡检与原位修改自愈服务单例。
     *
     * @param context Android 上下文环境
     * @return [BookIntegrityHealer] 进程单例
     */
    fun bookIntegrityHealer(context: Context): BookIntegrityHealer = holder(context).bookIntegrityHealer

    /**
     * 获取图书导入、目录扫描与防重入库管线单例。
     *
     * @param context Android 上下文环境
     * @return [BookIngestionPipeline] 进程单例
     */
    fun bookIngestionPipeline(context: Context): BookIngestionPipeline = holder(context).bookIngestionPipeline

    /**
     * 获取阅读器设置持久化存储单例。
     *
     * @param context Android 上下文环境
     * @return [ReadingSettingsStore] 进程单例
     */
    fun readingSettingsStore(context: Context): ReadingSettingsStore = holder(context).readingSettingsStore

    /**
     * 获取书架视图与自定义分类排序设置存储单例。
     *
     * @param context Android 上下文环境
     * @return [BookshelfSettingsStore] 进程单例
     */
    fun bookshelfSettingsStore(context: Context): BookshelfSettingsStore = holder(context).bookshelfSettingsStore

    /**
     * 获取外观与主题样式设置存储单例。
     *
     * @param context Android 上下文环境
     * @return [AppearanceSettingsStore] 进程单例
     */
    fun appearanceSettingsStore(context: Context): AppearanceSettingsStore = holder(context).appearanceSettingsStore

    /**
     * 获取图书扫描规则与文件管理设置存储单例。
     *
     * @param context Android 上下文环境
     * @return [BookManagementSettingsStore] 进程单例
     */
    fun bookManagementSettingsStore(context: Context): BookManagementSettingsStore = holder(context).bookManagementSettingsStore

    /**
     * 获取 WebDAV 连接凭据与配置存储单例。
     *
     * @param context Android 上下文环境
     * @return [WebDavConfigStore] 进程单例
     */
    fun webDavConfigStore(context: Context): WebDavConfigStore = holder(context).webDavConfigStore

    /**
     * 获取 Google 账号授权信息与凭据存储单例。
     *
     * @param context Android 上下文环境
     * @return [GoogleAccountStore] 进程单例
     */
    fun googleAccountStore(context: Context): GoogleAccountStore = holder(context).googleAccountStore

    /**
     * 获取云同步维度勾选配置存储单例。
     *
     * @param context Android 上下文环境
     * @return [SyncSettingsStore] 进程单例
     */
    fun syncSettingsStore(context: Context): SyncSettingsStore = holder(context).syncSettingsStore

    /**
     * 获取云端快照组装与多维度同步编排协调器单例。
     *
     * @param context Android 上下文环境
     * @return [SyncCoordinator] 进程单例
     */
    fun syncCoordinator(context: Context): SyncCoordinator = holder(context).syncCoordinator

    /**
     * 获取 WebDAV 协议服务仓储单例。
     *
     * @param context Android 上下文环境
     * @return [WebDavRepository] 进程单例
     */
    fun webDavRepository(context: Context): WebDavRepository = holder(context).webDavRepository

    /**
     * 获取多源云同步门面仓储单例。
     *
     * @param context Android 上下文环境
     * @return [CloudSyncRepository] 进程单例
     */
    fun cloudSyncRepository(context: Context): CloudSyncRepository = holder(context).cloudSyncRepository
}
