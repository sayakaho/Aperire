package com.dollchestra.aperire.data.storage

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class StorageInspectorTest {

    private lateinit var context: Context
    private lateinit var storageInspector: StorageInspector

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        storageInspector = StorageInspector(context)
    }

    @Test
    fun queryStorageBreakdown_calculatesDirectorySizesAccurately() = runBlocking {
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val testBook = File(booksDir, "test.txt").apply { writeText("Hello world book") }

        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val testCover = File(coversDir, "cover.jpg").apply { writeText("Test cover content") }

        val breakdown = storageInspector.queryStorageBreakdown()
        assertTrue(breakdown.bookBytes >= testBook.length())
        assertTrue(breakdown.coverBytes >= testCover.length())
        assertTrue(breakdown.totalBytes > 0)
    }

    @Test
    fun cleanOrphanCovers_deletesOnlyOrphanFiles() = runBlocking {
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val activeCover = File(coversDir, "activehash001122.webp").apply { writeText("active") }
        val orphanCover = File(coversDir, "orphanhash334455.webp").apply { writeText("orphan") }

        val deletedCount = storageInspector.cleanOrphanCovers(setOf("activehash001122"))
        assertEquals(1, deletedCount)
        assertTrue(activeCover.exists())
        assertTrue(!orphanCover.exists())
    }

    @Test
    fun cleanOrphanCovers_protectsActiveCoverFileNamesTempFilesAndHiddenFiles() = runBlocking {
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val hashMatched = File(coversDir, "hashlocal00112233.webp").apply { writeText("local") }
        val pathMatched = File(coversDir, "explicit-cover.webp").apply { writeText("explicit") }
        val tempStaging = File(coversDir, "in-flight.webp.tmp").apply { writeText("staging") }
        val hiddenFile = File(coversDir, ".nomedia").apply { writeText("") }
        val orphanCover = File(coversDir, "stale-orphan.webp").apply { writeText("orphan") }

        val deletedCount = storageInspector.cleanOrphanCovers(
            activeCoverKeys = setOf("hashlocal00112233"),
            activeCoverFileNames = setOf("covers/explicit-cover.webp")
        )

        assertEquals(1, deletedCount)
        assertTrue(hashMatched.exists())
        assertTrue(pathMatched.exists())
        assertTrue(tempStaging.exists())
        assertTrue(hiddenFile.exists())
        assertTrue(!orphanCover.exists())
    }

    @Test
    fun clearTemporaryCache_cleansCacheDirectory() = runBlocking {
        val cacheFile = File(context.cacheDir, "temp.cache").apply { writeText("Temporary data") }
        assertTrue(cacheFile.exists())

        val freed = storageInspector.clearTemporaryCache()
        assertTrue(freed > 0)
        assertTrue(!cacheFile.exists())
    }
}
