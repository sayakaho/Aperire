package com.dollchestra.aperire.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dollchestra.aperire.data.db.entity.BookManifestEntity

@Dao
interface BookManifestDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertManifest(manifest: BookManifestEntity): Long

    @Query("SELECT * FROM book_manifests WHERE bookId = :bookId LIMIT 1")
    suspend fun getManifest(bookId: Long): BookManifestEntity?

    @Query("DELETE FROM book_manifests WHERE bookId = :bookId")
    suspend fun deleteManifest(bookId: Long): Int
}
