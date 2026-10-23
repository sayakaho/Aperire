package com.dollchestra.aperire.data.db

import com.dollchestra.aperire.data.db.entity.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.entity.BookmarkEntity
import com.dollchestra.aperire.data.db.entity.CategoryEntity
import com.dollchestra.aperire.data.db.entity.HighlightEntity
import com.dollchestra.aperire.domain.model.book.Bookmark
import com.dollchestra.aperire.domain.model.library.Category
import com.dollchestra.aperire.domain.model.book.Highlight
import com.dollchestra.aperire.data.db.entity.BookEntity
import com.dollchestra.aperire.domain.model.book.Book
import com.dollchestra.aperire.data.repository.ExistingBookFingerprints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDatabaseTest {

    @Test
    fun testMigrationVersions() {
        assertEquals(1, AppDatabase.MIGRATION_1_4.startVersion)
        assertEquals(4, AppDatabase.MIGRATION_1_4.endVersion)

        assertEquals(4, AppDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, AppDatabase.MIGRATION_4_5.endVersion)

        assertEquals(5, AppDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, AppDatabase.MIGRATION_5_6.endVersion)

        assertEquals(6, AppDatabase.MIGRATION_6_7.startVersion)
        assertEquals(7, AppDatabase.MIGRATION_6_7.endVersion)

        assertEquals(11, AppDatabase.MIGRATION_11_12.startVersion)
        assertEquals(12, AppDatabase.MIGRATION_11_12.endVersion)

        assertEquals(12, AppDatabase.MIGRATION_12_13.startVersion)
        assertEquals(13, AppDatabase.MIGRATION_12_13.endVersion)

        assertEquals(13, AppDatabase.MIGRATION_13_14.startVersion)
        assertEquals(14, AppDatabase.MIGRATION_13_14.endVersion)
    }

    @Test
    fun testCategoryEntityMapping() {
        val domain = Category(
            id = 10L,
            name = "科幻",
            displayOrder = 2,
            createdAt = 1000L
        )
        val entity = CategoryEntity.fromDomain(domain)
        assertEquals(10L, entity.id)
        assertEquals("科幻", entity.name)
        assertEquals(2, entity.displayOrder)
        assertEquals(1000L, entity.createdAt)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testBookmarkEntityMapping() {
        val domain = Bookmark(
            id = 5L,
            bookId = 1L,
            chapterIndex = 3,
            charOffset = 120,
            title = "精彩一幕",
            snippet = "这是摘要内容",
            createdAt = 2000L
        )
        val entity = BookmarkEntity.fromDomain(domain)
        assertEquals(5L, entity.id)
        assertEquals(1L, entity.bookId)
        assertEquals(3, entity.chapterIndex)
        assertEquals(120, entity.charOffset)
        assertEquals("精彩一幕", entity.title)
        assertEquals("这是摘要内容", entity.snippet)
        assertEquals(2000L, entity.createdAt)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testHighlightEntityMapping() {
        val domain = Highlight(
            id = 7L,
            bookId = 1L,
            chapterIndex = 0,
            startCharOffset = 10,
            endCharOffset = 25,
            selectedText = "书中名言句子",
            note = "很深刻的句子",
            colorHex = "#4CAF50",
            createdAt = 3000L
        )
        val entity = HighlightEntity.fromDomain(domain)
        assertEquals(7L, entity.id)
        assertEquals(1L, entity.bookId)
        assertEquals(0, entity.chapterIndex)
        assertEquals(10, entity.startCharOffset)
        assertEquals(25, entity.endCharOffset)
        assertEquals("书中名言句子", entity.selectedText)
        assertEquals("很深刻的句子", entity.note)
        assertEquals("#4CAF50", entity.colorHex)
        assertEquals(3000L, entity.createdAt)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testBookCategoryCrossRef() {
        val ref = BookCategoryCrossRef(bookId = 100L, categoryId = 200L)
        assertEquals(100L, ref.bookId)
        assertEquals(200L, ref.categoryId)
    }

    @Test
    fun testBookEntityMapping() {
        val domain = Book(
            id = 1L,
            bookUuid = "test-uuid-1234",
            title = "三体",
            originalFileName = "三体.epub",
            sourceUri = "content://com.android.providers.media.documents/document/1234",
            fileHash = "abc123def456",
            fileUri = "/data/user/0/books/uuid.epub",
            fileSize = 1024000L,
            format = "epub",
            charset = "UTF-8",
            totalChapters = 35,
            author = "刘慈欣",
            description = "硬科幻小说",
            series = "地球往事",
            seriesPosition = 1.0f,
            coverPath = "covers/test-uuid-1234.jpg",
            wordCount = 200000L,
            createdAt = 1000L,
            lastReadAt = 2000L
        )
        val entity = BookEntity.fromDomain(domain)
        assertEquals(domain.id, entity.id)
        assertEquals(domain.title, entity.title)
        assertEquals(domain.originalFileName, entity.originalFileName)
        assertEquals(domain.sourceUri, entity.sourceUri)
        assertEquals(domain.fileHash, entity.fileHash)
        assertEquals(domain.fileUri, entity.fileUri)
        assertEquals(domain.fileSize, entity.fileSize)

        val manifest = BookEntity.extractManifest(domain)
        val convertedBack = entity.toDomain(manifest)
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testExistingBookFingerprintsMatching() {
        val fingerprints = ExistingBookFingerprints(
            sourceUris = setOf("content://tree/doc/1"),
            fileNamesAndSizes = setOf("BookA.epub" to 5000L),
            titlesAndSizes = setOf("bookb" to 3000L),
            hashes = setOf("hash123")
        )

        // FileName + Size match
        assertTrue(fingerprints.matches(null, "BookA.epub", 5000L))
        // Title (cleaned) + Size match
        assertTrue(fingerprints.matches(null, "BookB.epub", 3000L))
        // Non-match
        assertFalse(fingerprints.matches(null, "BookC.epub", 1000L))
        assertFalse(fingerprints.matches(null, "BookA.epub", 9999L))
    }
}
