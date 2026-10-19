package com.dollchestra.aperire.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dollchestra.aperire.data.db.dao.BookDao
import com.dollchestra.aperire.data.db.dao.BookmarkDao
import com.dollchestra.aperire.data.db.dao.CategoryDao
import com.dollchestra.aperire.data.db.dao.HighlightDao
import com.dollchestra.aperire.data.db.dao.ReadingSessionDao
import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.data.db.entity.ChapterEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.data.db.entity.ReadingProgressEntity
import com.dollchestra.aperire.data.db.entity.ReadingSessionEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        ReadingSessionEntity::class,
        CategoryEntity::class,
        BookCategoryCrossRef::class,
        BookmarkEntity::class,
        HighlightEntity::class
    ],
    version = 14,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao
    abstract fun categoryDao(): CategoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun highlightDao(): HighlightDao
    abstract fun readingSessionDao(): ReadingSessionDao

    companion object {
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

                // 存量进度回填为零时长会话，保证升级前的阅读痕迹仍可出现在历史中
                db.execSQL(
                    """
                    INSERT INTO reading_sessions (bookId, startedAt, endedAt, startChapterIndex, endChapterIndex)
                    SELECT bookId, updatedAt, updatedAt, chapterIndex, chapterIndex
                    FROM reading_progress
                    WHERE chapterIndex > 0 OR charOffset > 0 OR progressPercent > 0
                    """.trimIndent()
                )

                // 从未产生有效阅读进度的书籍不应被判定为已读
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

                // 升级前的唯一进度即用户实际到达的位置，直接作为已读位置基线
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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "aperire.db"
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
                        MIGRATION_13_14
                    )
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
