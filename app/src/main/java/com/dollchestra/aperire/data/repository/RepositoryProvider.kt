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
 * 应用级仓储与存储的唯一构造入口。
 *
 * 所有 [BookRepository] 及其协作者共享同一实例，避免各 ViewModel 重复构造
 * 导致缓存分裂与协调器状态不一致。进程内首次访问时以 `applicationContext` 初始化。
 */
object RepositoryProvider {

    @Volatile
    private var instance: Holder? = null

    private class Holder(context: Context) {
        val bookRepository = BookRepository(context)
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

    fun bookRepository(context: Context): BookRepository = holder(context).bookRepository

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
