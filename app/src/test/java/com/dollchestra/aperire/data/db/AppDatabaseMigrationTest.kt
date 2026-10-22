package com.dollchestra.aperire.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * 真实执行 [AppDatabase.MIGRATION_13_14] 的 DDL 与数据回填逻辑。
 *
 * 迁移前结构由版本 13 的 schema 手工还原，迁移后断言新列已被正确创建，
 * 且原有进度值被完整继承为已读位置基线。
 */
@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {

    private fun createVersion13Database(): SupportSQLiteDatabase {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE `reading_progress` (
                            `bookId` INTEGER NOT NULL,
                            `chapterIndex` INTEGER NOT NULL,
                            `charOffset` INTEGER NOT NULL,
                            `chapterProgress` REAL NOT NULL,
                            `progressPercent` REAL NOT NULL,
                            `updatedAt` INTEGER NOT NULL,
                            PRIMARY KEY(`bookId`)
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    @Test
    fun migration13To14_renamesColumnsAndBackfillsReadBaseline() {
        val db = createVersion13Database()
        db.execSQL(
            "INSERT INTO reading_progress (bookId, chapterIndex, charOffset, chapterProgress, progressPercent, updatedAt) " +
                "VALUES (7, 12, 345, 0.75, 0.42, 1000)"
        )

        AppDatabase.MIGRATION_13_14.migrate(db)

        db.query("SELECT * FROM reading_progress WHERE bookId = 7").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()

            fun read(column: String): Double = cursor.getDouble(cursor.getColumnIndexOrThrow(column))

            assertEquals(12.0, read("resumeChapterIndex"), 0.0)
            assertEquals(345.0, read("resumeCharOffset"), 0.0)
            assertEquals(0.75, read("resumeChapterProgress"), 0.0)
            assertEquals(0.42, read("resumeProgressPercent"), 0.0)

            assertEquals(12.0, read("readChapterIndex"), 0.0)
            assertEquals(345.0, read("readCharOffset"), 0.0)
            assertEquals(0.75, read("readChapterProgress"), 0.0)
            assertEquals(0.42, read("readProgressPercent"), 0.0)
        }
        db.close()
    }

    @Test
    fun migration13To14_appliesZeroDefaultsToNewRowsInsertedAfterwards() {
        val db = createVersion13Database()
        AppDatabase.MIGRATION_13_14.migrate(db)

        db.execSQL(
            "INSERT INTO reading_progress (bookId, resumeChapterIndex, resumeCharOffset, resumeChapterProgress, resumeProgressPercent, updatedAt) " +
                "VALUES (9, 0, 0, 0.0, 0.0, 2000)"
        )

        db.query("SELECT readChapterIndex, readProgressPercent FROM reading_progress WHERE bookId = 9").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
            assertEquals(0.0, cursor.getDouble(1), 0.0)
        }
        db.close()
    }

    private fun createVersion14Database(): SupportSQLiteDatabase {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(RuntimeEnvironment.getApplication())
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(14) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE `books` (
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
                            `description` TEXT,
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
                            `fileLastModified` INTEGER NOT NULL DEFAULT 0,
                            `tocJson` TEXT,
                            `illustrationsJson` TEXT
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `chapters` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `bookId` INTEGER NOT NULL,
                            `index` INTEGER NOT NULL,
                            `title` TEXT NOT NULL,
                            `startByteOffset` INTEGER NOT NULL DEFAULT 0,
                            `byteLength` INTEGER NOT NULL,
                            `resourcePath` TEXT
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `bookmarks` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `bookId` INTEGER NOT NULL,
                            `chapterIndex` INTEGER NOT NULL,
                            `charOffset` INTEGER NOT NULL,
                            `title` TEXT NOT NULL,
                            `snippet` TEXT NOT NULL DEFAULT '',
                            `createdAt` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `highlights` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `bookId` INTEGER NOT NULL,
                            `chapterIndex` INTEGER NOT NULL,
                            `startCharOffset` INTEGER NOT NULL,
                            `endCharOffset` INTEGER NOT NULL,
                            `selectedText` TEXT NOT NULL,
                            `note` TEXT,
                            `colorHex` TEXT NOT NULL DEFAULT '#FFEB3B',
                            `createdAt` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `reading_sessions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `bookId` INTEGER NOT NULL,
                            `startedAt` INTEGER NOT NULL,
                            `endedAt` INTEGER NOT NULL,
                            `startChapterIndex` INTEGER NOT NULL,
                            `endChapterIndex` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    @Test
    fun migration14To15_createsManifestTableAndMigratesData() {
        val db = createVersion14Database()
        db.execSQL(
            """
            INSERT INTO books (id, bookUuid, title, fileUri, fileSize, format, charset, totalChapters, description, tocJson, illustrationsJson, createdAt, lastReadAt)
            VALUES (101, 'uuid_101', '三体', '/path/3body.epub', 1048576, 'epub', 'UTF-8', 35, '地球往事三部曲', '["引子", "物理学不存在了"]', '[{"path": "cover.jpg"}]', 1000, 2000)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO chapters (id, bookId, `index`, title, byteLength)
            VALUES (1, 101, 0, '引子', 1234)
            """.trimIndent()
        )

        AppDatabase.MIGRATION_14_15.migrate(db)

        // 验证 book_manifests 成功存入大文本
        db.query("SELECT * FROM book_manifests WHERE bookId = 101").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("地球往事三部曲", cursor.getString(cursor.getColumnIndexOrThrow("description")))
            assertEquals("[\"引子\", \"物理学不存在了\"]", cursor.getString(cursor.getColumnIndexOrThrow("tocJson")))
            assertEquals("[{\"path\": \"cover.jpg\"}]", cursor.getString(cursor.getColumnIndexOrThrow("illustrationsJson")))
        }

        // 验证 books 主表成功剥离大文本字段并保持核心数据
        db.query("SELECT id, title, bookUuid FROM books WHERE id = 101").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("三体", cursor.getString(cursor.getColumnIndexOrThrow("title")))
            assertEquals("uuid_101", cursor.getString(cursor.getColumnIndexOrThrow("bookUuid")))
        }

        // 验证 chapters 表拥有 charCount 列且默认值为 0
        db.query("SELECT charCount, anchorId FROM chapters WHERE id = 1").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(0L, cursor.getLong(cursor.getColumnIndexOrThrow("charCount")))
        }

        // 验证 reading_sessions 扩展了防挂机列
        db.query("SELECT activeDurationMs, readCharCount FROM reading_sessions").use { cursor ->
            assertEquals(0, cursor.count)
        }

        // 验证 15 -> 16 成功将 reading_sessions 重命名为 reading_history
        AppDatabase.MIGRATION_15_16.migrate(db)
        db.query("SELECT activeDurationMs, readCharCount FROM reading_history").use { cursor ->
            assertEquals(0, cursor.count)
        }

        // 模拟 v16 中插入相同 (bookId, index) 的历史重复章节脏数据
        db.execSQL(
            """
            INSERT INTO chapters (id, bookId, `index`, title, byteLength)
            VALUES (2, 101, 0, '引子重复切片', 500)
            """.trimIndent()
        )

        // 验证 16 -> 17 成功建立 books.lastReadAt 索引并对 chapters (bookId, index) 去重升级为唯一索引
        AppDatabase.MIGRATION_16_17.migrate(db)

        // 验证 books.lastReadAt 索引已在 sqlite_master 中创建
        db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_books_lastReadAt'").use { cursor ->
            assertEquals(1, cursor.count)
        }

        // 验证 chapters 表重复行已被成功剔除，仅保留最大 id 记录
        db.query("SELECT id, title FROM chapters WHERE bookId = 101 AND `index` = 0").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(2L, cursor.getLong(cursor.getColumnIndexOrThrow("id")))
        }

        // 验证 chapters.index 唯一索引生效，再次插入重复项时抛出 SQLite 唯一约束异常
        val insertDuplicateResult = runCatching {
            db.execSQL(
                """
                INSERT INTO chapters (id, bookId, `index`, title, byteLength)
                VALUES (3, 101, 0, '再次插入冲突项', 100)
                """.trimIndent()
            )
        }
        assertTrue("唯一索引应拦截相同 (bookId, index) 的重复插入", insertDuplicateResult.isFailure)

        db.close()
    }
}
