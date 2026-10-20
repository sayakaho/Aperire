package com.dollchestra.aperire.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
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
}
