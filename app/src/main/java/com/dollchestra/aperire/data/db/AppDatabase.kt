package com.dollchestra.aperire.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.dollchestra.aperire.data.db.dao.BookDao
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
    abstract fun categoryDao(): CategoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun highlightDao(): HighlightDao
    abstract fun readingHistoryDao(): ReadingHistoryDao

    companion object {
        private const val DATABASE_NAME = "aperire.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
