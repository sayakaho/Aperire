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

    private class Holder(context: Context) {
        val bookRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { BookRepository(context) }
        val categoryRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { CategoryRepository(context) }
        val annotationRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AnnotationRepository(context) }
        val bookContentAccessor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { BookContentAccessor(context, bookRepository) }
        val bookIntegrityHealer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            BookIntegrityHealer(
                context = context,
                bookRepository = bookRepository
            )
        }
        val bookIngestionPipeline by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            BookIngestionPipeline(
                context = context,
                categoryRepository = categoryRepository,
                bookRepository = bookRepository
            )
        }
        val readingSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { ReadingSettingsStore(context) }
        val bookshelfSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { BookshelfSettingsStore(context) }
        val appearanceSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AppearanceSettingsStore(context) }
        val bookManagementSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { BookManagementSettingsStore(context) }
        val webDavConfigStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { WebDavConfigStore(context) }
        val googleAccountStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { GoogleAccountStore(context) }
        val syncSettingsStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { SyncSettingsStore(context) }
        val syncCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            SyncCoordinator(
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
        }
        val webDavRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            WebDavRepository(
                configStore = webDavConfigStore,
                bookRepository = bookRepository,
                syncCoordinator = syncCoordinator
            )
        }
        val cloudSyncRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
            CloudSyncRepository(
                googleAccountStore = googleAccountStore,
                syncCoordinator = syncCoordinator,
                webDavRepository = webDavRepository
            )
        }
    }

    private fun holder(context: Context): Holder {
        return instance ?: synchronized(this) {
            instance ?: Holder(context.applicationContext).also { instance = it }
        }
    }

    fun bookRepository(context: Context): BookRepository = holder(context).bookRepository

    fun categoryRepository(context: Context): CategoryRepository = holder(context).categoryRepository

    fun annotationRepository(context: Context): AnnotationRepository = holder(context).annotationRepository

    fun bookContentAccessor(context: Context): BookContentAccessor = holder(context).bookContentAccessor

    fun bookIntegrityHealer(context: Context): BookIntegrityHealer = holder(context).bookIntegrityHealer

    fun bookIngestionPipeline(context: Context): BookIngestionPipeline = holder(context).bookIngestionPipeline

    fun readingSettingsStore(context: Context): ReadingSettingsStore = holder(context).readingSettingsStore

    fun bookshelfSettingsStore(context: Context): BookshelfSettingsStore = holder(context).bookshelfSettingsStore

    fun appearanceSettingsStore(context: Context): AppearanceSettingsStore = holder(context).appearanceSettingsStore

    fun bookManagementSettingsStore(context: Context): BookManagementSettingsStore = holder(context).bookManagementSettingsStore

    fun webDavConfigStore(context: Context): WebDavConfigStore = holder(context).webDavConfigStore

    fun googleAccountStore(context: Context): GoogleAccountStore = holder(context).googleAccountStore

    fun syncSettingsStore(context: Context): SyncSettingsStore = holder(context).syncSettingsStore

    fun syncCoordinator(context: Context): SyncCoordinator = holder(context).syncCoordinator

    fun webDavRepository(context: Context): WebDavRepository = holder(context).webDavRepository

    fun cloudSyncRepository(context: Context): CloudSyncRepository = holder(context).cloudSyncRepository
}
