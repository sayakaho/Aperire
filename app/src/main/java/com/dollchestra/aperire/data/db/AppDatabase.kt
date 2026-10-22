package com.dollchestra.aperire.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
 * - 集中管理版本演进迁移脚本（Migration 1 至 17），保障开发期数据模型变更的确定性写盘；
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
    version = 17,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    /** 获取书籍主表与基础进度 DAO */
    abstract fun bookDao(): BookDao

    /** 获取分离存储的图书清单（长文本与目录 JSON）DAO */
    abstract fun bookManifestDao(): BookManifestDao

    /** 获取书架分类与书籍分类关系 DAO */
    abstract fun categoryDao(): CategoryDao

    /** 获取书签记录 DAO */
    abstract fun bookmarkDao(): BookmarkDao

    /** 获取划线高亮与批注 DAO */
    abstract fun highlightDao(): HighlightDao

    /** 获取阅读历史会话记录 DAO */
    abstract fun readingHistoryDao(): ReadingHistoryDao

    companion object {
        private const val DATABASE_NAME = "aperire.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_4 = object : Migration(1, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN format TEXT NOT NULL DEFAULT 'txt'")
                db.execSQL("ALTER TABLE books ADD COLUMN author TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN description TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN series TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN seriesPosition TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE chapters ADD COLUMN resourcePath TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `displayOrder` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name` ON `categories` (`name`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_category_cross_ref` (
                        `bookId` INTEGER NOT NULL,
                        `categoryId` INTEGER NOT NULL,
                        PRIMARY KEY(`bookId`, `categoryId`),
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_book_category_cross_ref_bookId` ON `book_category_cross_ref` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_book_category_cross_ref_categoryId` ON `book_category_cross_ref` (`categoryId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookmarks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` INTEGER NOT NULL,
                        `chapterIndex` INTEGER NOT NULL,
                        `charOffset` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `snippet` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId` ON `bookmarks` (`bookId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `highlights` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` INTEGER NOT NULL,
                        `chapterIndex` INTEGER NOT NULL,
                        `startCharOffset` INTEGER NOT NULL,
                        `endCharOffset` INTEGER NOT NULL,
                        `selectedText` TEXT NOT NULL,
                        `note` TEXT DEFAULT NULL,
                        `colorHex` TEXT NOT NULL DEFAULT '#FFEB3B',
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_highlights_bookId` ON `highlights` (`bookId`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN originalFileName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE books ADD COLUMN sourceUri TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN fileHash TEXT DEFAULT NULL")
                db.execSQL("UPDATE books SET originalFileName = title WHERE originalFileName = ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_originalFileName_fileSize` ON `books` (`originalFileName`, `fileSize`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_sourceUri` ON `books` (`sourceUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_fileHash` ON `books` (`fileHash`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `books_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookUuid` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `originalFileName` TEXT NOT NULL,
                        `sourceUri` TEXT,
                        `fileHash` TEXT,
                        `fileUri` TEXT NOT NULL,
                        `fileSize` INTEGER NOT NULL,
                        `format` TEXT NOT NULL,
                        `charset` TEXT NOT NULL,
                        `totalChapters` INTEGER NOT NULL,
                        `author` TEXT,
                        `description` TEXT,
                        `series` TEXT,
                        `seriesPosition` REAL,
                        `coverPath` TEXT,
                        `wordCount` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL,
                        `lastReadAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    INSERT INTO `books_new` (
                        `id`, `bookUuid`, `title`, `originalFileName`, `sourceUri`, `fileHash`,
                        `fileUri`, `fileSize`, `format`, `charset`, `totalChapters`, `author`,
                        `description`, `series`, `seriesPosition`, `coverPath`, `wordCount`,
                        `createdAt`, `lastReadAt`
                    )
                    SELECT
                        `id`,
                        COALESCE(`fileHash`, 'legacy_' || `id`),
                        `title`,
                        `originalFileName`,
                        `sourceUri`,
                        `fileHash`,
                        `fileUri`,
                        `fileSize`,
                        `format`,
                        `charset`,
                        `totalChapters`,
                        `author`,
                        `description`,
                        `series`,
                        CAST(`seriesPosition` AS REAL),
                        NULL,
                        0,
                        `createdAt`,
                        `lastReadAt`
                    FROM `books`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE `books`")
                db.execSQL("ALTER TABLE `books_new` RENAME TO `books`")

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_originalFileName_fileSize` ON `books` (`originalFileName`, `fileSize`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_sourceUri` ON `books` (`sourceUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_fileHash` ON `books` (`fileHash`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_books_bookUuid` ON `books` (`bookUuid`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reading_progress ADD COLUMN chapterProgress REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN originalTitle TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN subtitle TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN illustrator TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN translator TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN publisher TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN publishDate TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN extent TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN publicationType TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN sourceUrl TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN isbn TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN language TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN subjects TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE books ADD COLUMN rights TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN fileLastModified INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN tocJson TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN illustrationsJson TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` INTEGER NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `endedAt` INTEGER NOT NULL,
                        `startChapterIndex` INTEGER NOT NULL,
                        `endChapterIndex` INTEGER NOT NULL,
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_bookId` ON `reading_sessions` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_endedAt` ON `reading_sessions` (`endedAt`)")

                db.execSQL(
                    """
                    INSERT INTO reading_sessions (bookId, startedAt, endedAt, startChapterIndex, endChapterIndex)
                    SELECT bookId, updatedAt, updatedAt, chapterIndex, chapterIndex
                    FROM reading_progress
                    WHERE chapterIndex > 0 OR charOffset > 0 OR progressPercent > 0
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    UPDATE books SET lastReadAt = 0
                    WHERE id NOT IN (
                        SELECT bookId FROM reading_progress
                        WHERE chapterIndex > 0 OR charOffset > 0 OR progressPercent > 0
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reading_progress RENAME COLUMN chapterIndex TO resumeChapterIndex")
                db.execSQL("ALTER TABLE reading_progress RENAME COLUMN charOffset TO resumeCharOffset")
                db.execSQL("ALTER TABLE reading_progress RENAME COLUMN chapterProgress TO resumeChapterProgress")
                db.execSQL("ALTER TABLE reading_progress RENAME COLUMN progressPercent TO resumeProgressPercent")
                db.execSQL("ALTER TABLE reading_progress ADD COLUMN readChapterIndex INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reading_progress ADD COLUMN readCharOffset INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reading_progress ADD COLUMN readChapterProgress REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reading_progress ADD COLUMN readProgressPercent REAL NOT NULL DEFAULT 0")

                db.execSQL(
                    """
                    UPDATE reading_progress
                    SET readChapterIndex = resumeChapterIndex,
                        readCharOffset = resumeCharOffset,
                        readChapterProgress = resumeChapterProgress,
                        readProgressPercent = resumeProgressPercent
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_manifests` (
                        `bookId` INTEGER PRIMARY KEY NOT NULL,
                        `description` TEXT,
                        `tocJson` TEXT,
                        `illustrationsJson` TEXT,
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `book_manifests` (`bookId`, `description`, `tocJson`, `illustrationsJson`)
                    SELECT `id`, `description`, `tocJson`, `illustrationsJson`
                    FROM `books`
                    WHERE `description` IS NOT NULL OR `tocJson` IS NOT NULL OR `illustrationsJson` IS NOT NULL
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `books_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookUuid` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `originalFileName` TEXT NOT NULL DEFAULT '',
                        `sourceUri` TEXT,
                        `fileHash` TEXT,
                        `fileUri` TEXT NOT NULL,
                        `fileSize` INTEGER NOT NULL,
                        `format` TEXT NOT NULL,
                        `charset` TEXT NOT NULL,
                        `totalChapters` INTEGER NOT NULL,
                        `author` TEXT,
                        `series` TEXT,
                        `seriesPosition` REAL,
                        `coverPath` TEXT,
                        `wordCount` INTEGER NOT NULL DEFAULT 0,
                        `originalTitle` TEXT,
                        `subtitle` TEXT,
                        `illustrator` TEXT,
                        `translator` TEXT,
                        `publisher` TEXT,
                        `publishDate` TEXT,
                        `extent` TEXT,
                        `publicationType` TEXT,
                        `sourceUrl` TEXT,
                        `isbn` TEXT,
                        `language` TEXT,
                        `subjects` TEXT,
                        `rights` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `lastReadAt` INTEGER NOT NULL,
                        `fileLastModified` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    INSERT INTO `books_new` (
                        `id`, `bookUuid`, `title`, `originalFileName`, `sourceUri`, `fileHash`,
                        `fileUri`, `fileSize`, `format`, `charset`, `totalChapters`, `author`,
                        `series`, `seriesPosition`, `coverPath`, `wordCount`, `originalTitle`,
                        `subtitle`, `illustrator`, `translator`, `publisher`, `publishDate`,
                        `extent`, `publicationType`, `sourceUrl`, `isbn`, `language`, `subjects`,
                        `rights`, `createdAt`, `lastReadAt`, `fileLastModified`
                    )
                    SELECT
                        `id`, `bookUuid`, `title`, `originalFileName`, `sourceUri`, `fileHash`,
                        `fileUri`, `fileSize`, `format`, `charset`, `totalChapters`, `author`,
                        `series`, `seriesPosition`, `coverPath`, `wordCount`, `originalTitle`,
                        `subtitle`, `illustrator`, `translator`, `publisher`, `publishDate`,
                        `extent`, `publicationType`, `sourceUrl`, `isbn`, `language`, `subjects`,
                        `rights`, `createdAt`, `lastReadAt`, `fileLastModified`
                    FROM `books`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE `books`")
                db.execSQL("ALTER TABLE `books_new` RENAME TO `books`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_originalFileName_fileSize` ON `books` (`originalFileName`, `fileSize`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_sourceUri` ON `books` (`sourceUri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_fileHash` ON `books` (`fileHash`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_books_bookUuid` ON `books` (`bookUuid`)")

                db.execSQL("ALTER TABLE `chapters` ADD COLUMN `charCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `chapters` ADD COLUMN `anchorId` TEXT DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_bookId_index` ON `chapters` (`bookId`, `index`)")

                db.execSQL("ALTER TABLE `bookmarks` ADD COLUMN `bookmarkUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `bookmarks` ADD COLUMN `globalCharOffset` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `bookmarks` ADD COLUMN `resourcePath` TEXT DEFAULT NULL")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId_chapterIndex` ON `bookmarks` (`bookId`, `chapterIndex`)")

                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `highlightUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `globalStartCharOffset` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `globalEndCharOffset` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `prefixText` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `suffixText` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `styleType` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `colorToken` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `highlights` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_highlights_bookId_chapterIndex` ON `highlights` (`bookId`, `chapterIndex`)")

                db.execSQL("ALTER TABLE `reading_sessions` ADD COLUMN `activeDurationMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `reading_sessions` ADD COLUMN `readCharCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_bookId_startedAt` ON `reading_sessions` (`bookId`, `startedAt`)")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cursor = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='reading_sessions'")
                val hasReadingSessions = cursor.use { it.count > 0 }
                if (hasReadingSessions) {
                    db.execSQL("ALTER TABLE `reading_sessions` RENAME TO `reading_history`")
                }
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_history_bookId` ON `reading_history` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_history_endedAt` ON `reading_history` (`endedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_history_bookId_startedAt` ON `reading_history` (`bookId`, `startedAt`)")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_lastReadAt` ON `books` (`lastReadAt`)")
                db.execSQL(
                    """
                    DELETE FROM `chapters`
                    WHERE `id` NOT IN (
                        SELECT MAX(`id`) FROM `chapters` GROUP BY `bookId`, `index`
                    )
                    """.trimIndent()
                )
                db.execSQL("DROP INDEX IF EXISTS `index_chapters_bookId_index`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_chapters_bookId_index` ON `chapters` (`bookId`, `index`)")
            }
        }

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
                    .addMigrations(
                        MIGRATION_1_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17
                    )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
