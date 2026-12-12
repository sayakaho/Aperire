package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.Looper
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.testutil.pumpUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class BookDetailActionsViewModelTest {

    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var bookRepository: BookRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(application)
        categoryRepository = CategoryRepository(application)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        bookRepository = BookRepository(application)
        annotationRepository = AnnotationRepository(application)
        bookLibraryService = BookLibraryService(
            context = application,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
        )
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun seedBook(
        title: String = "测试书名",
        format: String = "epub",
        totalChapters: Int = 3
    ): Long = runBlocking(Dispatchers.IO) {
        val uuid = UUID.randomUUID().toString()
        val bookId = database.bookDao().insertBook(
            BookEntity(
                bookUuid = uuid,
                title = title,
                author = "测试作者",
                totalChapters = totalChapters
            )
        )
        database.bookDao().upsertSource(
            BookSourceEntity(
                bookId = bookId,
                localFileUri = "/sandbox/$uuid.$format",
                originalFileName = "$title.$format",
                fileSize = 4096L,
                format = format,
                charset = "UTF-8"
            )
        )
        val chapters = (0 until totalChapters).map { index ->
            ChapterEntity(
                bookId = bookId,
                index = index,
                title = "第 ${index + 1} 章",
                startByteOffset = index * 1000L,
                byteLength = 1000L,
                resourcePath = "text/ch$index.xhtml",
                charCount = 500L
            )
        }
        database.bookDao().insertChapters(chapters)
        bookId
    }

    @Test
    fun markAsFinished_updatesProgressToCompletedLastChapter() {
        val bookId = seedBook(title = "完读测试书", totalChapters = 4)
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        viewModel.markAsFinished()

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.progress?.readProgressPercent == 1f
        }

        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(3, ready.progress?.resumeChapterIndex)
        assertEquals(1f, ready.progress?.resumeProgressPercent ?: 0f, 0.001f)
        assertEquals(3, ready.progress?.readChapterIndex)
        assertEquals(1f, ready.progress?.readProgressPercent ?: 0f, 0.001f)
        assertEquals(BookshelfReadingStatusFilter.Finished, ready.book.resolveReadingStatus(ready.progress))
    }

    @Test
    fun removeFromShelf_softRemovesBookAndInvokesCallback() {
        val bookId = seedBook(title = "移出书架测试书", totalChapters = 2)
        var removedCallbackInvoked = false
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        viewModel.removeFromShelf { removedCallbackInvoked = true }
        pumpUntil { removedCallbackInvoked }

        val storedBook = runBlocking(Dispatchers.IO) { database.bookDao().getBookById(bookId) }
        assertNotNull(storedBook)
        assertEquals(ShelfState.ARCHIVED, storedBook?.book?.shelfState)
        assertTrue((storedBook?.book?.shelfStateUpdatedAt ?: 0L) > 0L)
        assertNull(storedBook?.source)
        val storedChapters = runBlocking(Dispatchers.IO) { database.bookDao().getChapters(bookId) }
        assertTrue(storedChapters.isEmpty())
    }

    @Test
    fun reparseBook_refreshesStateAndResetsReparsingFlag() {
        val bookId = seedBook(title = "旧标题", totalChapters = 2)
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService,
            reparseBookAction = { id ->
                val current = database.bookDao().getBookById(id)!!
                val updated = current.book.copy(title = "重解析新标题")
                database.bookDao().updateBook(updated)
                bookRepository.evictBookCacheForTest(id)
                updated.toDomain(source = current.source)
            }
        )

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        var result: Result<Unit>? = null
        val job = CoroutineScope(Dispatchers.Default).launch {
            result = viewModel.reparseBook()
        }
        try {
            pumpUntil { result != null }
        } finally {
            job.cancel()
        }
        assertTrue(result?.isSuccess == true)
        assertFalse(viewModel.uiState.value.isReparsing)

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.title == "重解析新标题"
        }
    }

    @Test
    fun prepareShareBook_stagesReadableCopyFromSandboxFile() {
        val sandboxDir = File(application.filesDir, "books").apply { mkdirs() }
        val sandboxFile = File(sandboxDir, "share_test.txt")
        val content = "第一章 开始\n你好，Aperire。"
        sandboxFile.writeText(content)

        val bookId = runBlocking(Dispatchers.IO) {
            val id = database.bookDao().insertBook(
                BookEntity(
                    bookUuid = UUID.randomUUID().toString(),
                    title = "分享测试书",
                    totalChapters = 1
                )
            )
            database.bookDao().upsertSource(
                BookSourceEntity(
                    bookId = id,
                    localFileUri = "books/share_test.txt",
                    originalFileName = "分享:测试/书.txt",
                    fileSize = sandboxFile.length(),
                    format = "txt",
                    charset = "UTF-8"
                )
            )
            id
        }
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }
        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready

        val spec = viewModel.resolveExportSpec(ready.book)
        assertEquals("分享_测试_书.txt", spec.fileName)
        assertEquals("text/plain", spec.mimeType)

        val shareResult = runBlocking { viewModel.prepareShareBook(bookId) }
        assertTrue(shareResult.isSuccess)
        val prepared = shareResult.getOrThrow()
        assertEquals("分享_测试_书.txt", prepared.fileName)
        assertEquals("text/plain", prepared.mimeType)
        assertTrue(prepared.file.isFile)
        assertEquals(content, prepared.file.readText())
    }
}
