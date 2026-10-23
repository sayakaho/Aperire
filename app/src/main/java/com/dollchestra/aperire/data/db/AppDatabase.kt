package com.dollchestra.aperire.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.dollchestra.aperire.data.db.dao.BookDao
import com.dollchestra.aperire.data.db.dao.BookManifestDao
import com.dollchestra.aperire.data.db.dao.BookmarkDao
import com.dollchestra.aperire.data.db.dao.CategoryDao
import com.dollchestra.aperire.data.db.dao.HighlightDao
import com.dollchestra.aperire.data.db.dao.ReadingHistoryDao
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookManifestEntity
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.data.db.entity.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity

/**
 * 应用本地 Room 关系型数据库主入口。
 *
 * 职责与业务边界：
 * - 托管核心实体（图书主表、伴生清单、章节索引、双游标进度、历史会话、分类与交叉引用、书签、高亮）的表结构与外键级联关系；
 * - 采用全新基线 Schema（Version 1），开发阶段通过破坏性迁移自愈重构；
 * - 不负责具体的领域模型映射与上层业务组装（由各 DAO 与 Repository 负责）。
 *
 * 生命周期与托管约束：
 * - 进程级全局双检锁单例持有（[INSTANCE]），生命周期贯穿应用进程始终。
 *
 * 并发与线程安全模型：
 * - 底层由 Room 托管 SQLite 线程池与事务串行互斥锁，所有 DAO 挂起函数与 Flow 观察均具备线程安全性。
 */
@Database(
    entities = [
        BookEntity::class,
        BookManifestEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        ReadingHistoryEntity::class,
        CategoryEntity::class,
        BookCategoryCrossRef::class,
        BookmarkEntity::class,
        HighlightEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao
    abstract fun bookManifestDao(): BookManifestDao
    abstract fun categoryDao(): CategoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun highlightDao(): HighlightDao
    abstract fun readingHistoryDao(): ReadingHistoryDao

    companion object {
        private const val DATABASE_NAME = "aperire.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * 获取进程全局唯一的数据库单例实例。
         *
         * @param context Android 上下文环境（自动提取 Application 上下文以避免内存泄漏）
         * @return 初始化就绪的 [AppDatabase] 单例
         */
        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
