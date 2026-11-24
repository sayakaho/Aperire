package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.Looper
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class BookDetailViewModelTest {

    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(application)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        val categoryRepository = CategoryRepository(application)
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
                publisher = "测试出版社",
                originalFileName = "$title.$format",
                fileUri = "/sandbox/$uuid.$format",
                fileSize = 4096L,
                format = format,
                charset = "UTF-8",
                totalChapters = totalChapters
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

    private fun drainUntil(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) {
            throw AssertionError("Condition was not satisfied within ${timeoutMs}ms")
        }
    }

    @Test
    fun initialState_startsInLoadingState_whenNotCached() {
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = 12345L,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
        assertTrue(viewModel.uiState.value.loadState is BookDetailLoadState.Loading)
    }

    @Test
    fun initialState_startsInReadyState_whenInitialBookProvided() {
        val initialBook = Book(
            id = 42L,
            title = "预置书籍",
            author = "预置作者",
            format = "txt",
            totalChapters = 1,
            fileUri = "/sandbox/preloaded.txt",
            fileSize = 1024L,
            charset = "UTF-8"
        )
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = 42L,
            initialBook = initialBook,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        val state = viewModel.uiState.value.loadState
        assertTrue(state is BookDetailLoadState.Ready)
        val ready = state as BookDetailLoadState.Ready
        assertEquals(42L, ready.book.id)
        assertEquals("预置书籍", ready.book.title)
        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
    }

    @Test
    fun loadData_whenBookExists_transitionsToReadyState() {
        val bookId = seedBook(title = "银河铁道之夜", totalChapters = 3)
        runBlocking(Dispatchers.IO) {
            database.bookDao().upsertProgress(
                ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = 1,
                    resumeCharOffset = 50,
                    resumeProgressPercent = 0.33f
                )
            )
            annotationRepository.insertBookmarks(
                listOf(
                    Bookmark(
                        bookId = bookId,
                        chapterIndex = 0,
                        charOffset = 10,
                        title = "书签1"
                    )
                )
            )
        }

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        drainUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(bookId, ready.book.id)
        assertEquals("银河铁道之夜", ready.book.title)
        assertEquals(3, ready.chapters.size)
        assertEquals(3, ready.totalChapters)
        assertEquals(1, ready.bookmarkCount)
        assertNotNull(ready.progress)
        assertEquals(1, ready.progress?.resumeChapterIndex)
        assertTrue(ready.metadataItems.isNotEmpty())
        assertTrue(ready.fileItems.isNotEmpty())
    }

    @Test
    fun loadData_whenBookNotFound_transitionsToErrorState() {
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = 999999L,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        drainUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Error }

        val error = viewModel.uiState.value.loadState as BookDetailLoadState.Error
        assertEquals("Book not found", error.message)
    }

    @Test
    fun loadData_whenServiceThrowsException_transitionsToErrorState() {
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = 1L,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService,
            ensureMetadata = { throw IllegalStateException("IO read failure") }
        )

        drainUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Error }

        val error = viewModel.uiState.value.loadState as BookDetailLoadState.Error
        assertEquals("IO read failure", error.message)
    }

    @Test
    fun toggleDescriptionExpanded_togglesUiState() {
        val viewModel = BookDetailViewModel(
            application = application,
            bookId = 1L,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
        viewModel.toggleDescriptionExpanded()
        assertTrue(viewModel.uiState.value.isDescriptionExpanded)
        viewModel.toggleDescriptionExpanded()
        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
    }

    @Test
    fun resetProgress_resetsReadingProgressInReadyState() {
        val bookId = seedBook(title = "进度测试书")
        runBlocking(Dispatchers.IO) {
            database.bookDao().upsertProgress(
                ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = 2,
                    resumeCharOffset = 100,
                    resumeProgressPercent = 0.66f,
                    readChapterIndex = 2,
                    readProgressPercent = 0.66f
                )
            )
        }

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        drainUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        val readyBefore = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(2, readyBefore.progress?.resumeChapterIndex)

        viewModel.resetProgress()

        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.progress?.readProgressPercent == 0f && state.progress.resumeChapterIndex == 0
        }

        val readyAfter = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(0, readyAfter.progress?.resumeChapterIndex)
        assertEquals(0f, readyAfter.progress?.readProgressPercent ?: 1f, 0.001f)
    }

    @Test
    fun loadData_populatesReadingSessionsCategoriesAndWordCountFallback() {
        val bookId = seedBook(title = "会话与分类测试", totalChapters = 3)
        val categoryRepository = CategoryRepository(application)
        runBlocking(Dispatchers.IO) {
            database.readingHistoryDao().insertHistories(
                listOf(
                    ReadingHistoryEntity(
                        bookId = bookId,
                        startedAt = 1_000L,
                        endedAt = 61_000L,
                        startChapterIndex = 0,
                        endChapterIndex = 1
                    ),
                    ReadingHistoryEntity(
                        bookId = bookId,
                        startedAt = 100_000L,
                        endedAt = 220_000L,
                        startChapterIndex = 1,
                        endChapterIndex = 2
                    )
                )
            )
            val cat = categoryRepository.getOrCreateCategory("科幻")
            categoryRepository.addBookToCategory(bookId, cat.id)
        }

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService,
            categoryRepository = categoryRepository
        )

        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state != null && state.readingSessionCount == 2 && state.bookCategories.isNotEmpty()
        }

        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(180_000L, ready.totalReadingDurationMs)
        assertEquals(2, ready.readingSessionCount)
        assertEquals(listOf("科幻"), ready.bookCategories.map { it.name })
        // 3 chapters * 500 charCount = 1500 words fallback when book.wordCount == 0
        val wordCountItem = ready.fileItems.firstOrNull { it.labelRes == R.string.book_detail_word_count }
        assertNotNull(wordCountItem)
        assertEquals("1500", wordCountItem?.value)
        assertEquals(R.string.book_detail_word_count_unit, wordCountItem?.valueRes)
        assertEquals(listOf(1500L), wordCountItem?.valueArgs)
        assertTrue(ready.fileItems.none { it.labelRes == R.string.book_detail_sandbox_path })
    }

    @Test
    fun categoryAndBookmarkActions_updateUiStateReactively() {
        val bookId = seedBook(title = "交互状态同步书")
        val categoryRepository = CategoryRepository(application)
        runBlocking(Dispatchers.IO) {
            annotationRepository.insertBookmarks(
                listOf(
                    Bookmark(bookId = bookId, chapterIndex = 0, charOffset = 10, title = "书签A"),
                    Bookmark(bookId = bookId, chapterIndex = 1, charOffset = 20, title = "书签B")
                )
            )
        }

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService,
            categoryRepository = categoryRepository
        )

        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state != null && state.bookmarks.size == 2
        }

        viewModel.createAndAssignCategory("经典文学")
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.bookCategories?.any { it.name == "经典文学" } == true
        }

        val firstBookmarkId = (viewModel.uiState.value.loadState as BookDetailLoadState.Ready).bookmarks.first().id
        viewModel.deleteBookmark(firstBookmarkId)
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.bookmarks?.size == 1
        }

        viewModel.toggleBookmarksExpanded()
        assertTrue(viewModel.uiState.value.isBookmarksExpanded)
    }

    @Test
    fun fileItems_displaysImportSourceAndCloudRemotePath() {
        val gdriveBook = Book(
            id = 101L,
            title = "雪国",
            format = "epub",
            totalChapters = 3,
            fileUri = "/sandbox/yukiguni.epub",
            fileSize = 2048L,
            charset = "UTF-8",
            sourceUri = "gdrive://file-12345",
            sourceDisplayPath = "My Drive/轻小说/雪国.epub"
        )
        val gdriveVm = BookDetailViewModel(
            application = application,
            bookId = 101L,
            initialBook = gdriveBook,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )
        val gdriveReady = gdriveVm.uiState.value.loadState as BookDetailLoadState.Ready
        val sourceItem = gdriveReady.fileItems.firstOrNull { it.labelRes == R.string.book_detail_import_source }
        val remotePathItem = gdriveReady.fileItems.firstOrNull { it.labelRes == R.string.book_detail_remote_path }
        assertNotNull(sourceItem)
        assertEquals(R.string.book_detail_import_source_google_drive, sourceItem?.valueRes)
        assertNotNull(remotePathItem)
        assertEquals("My Drive/轻小说", remotePathItem?.value)
        assertTrue(gdriveReady.fileItems.none { it.labelRes == R.string.book_detail_source_folder })
    }

    @Test
    fun readyState_galleryIllustrationsDeduplicatesFirstChapterCover() {
        val coverBook = Book(
            id = 201L,
            title = "带封面插画书",
            format = "epub",
            totalChapters = 2,
            fileUri = "/sandbox/illustrated.epub",
            fileSize = 2048L,
            charset = "UTF-8",
            coverPath = "covers/201.jpg"
        )
        val chapters = listOf(
            Chapter(bookId = 201L, index = 0, title = "封面", startByteOffset = 0L, byteLength = 100L, resourcePath = "text/cover.xhtml"),
            Chapter(bookId = 201L, index = 1, title = "第一章", startByteOffset = 100L, byteLength = 1000L, resourcePath = "text/ch1.xhtml")
        )
        val illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/cover.jpg", chapterIndex = 0, chapterTitle = "封面", blockIndex = 0),
            BookIllustration(path = "OEBPS/Images/scene1.jpg", chapterIndex = 1, chapterTitle = "第一章", width = 1200, height = 800, blockIndex = 0)
        )

        val ready = BookDetailLoadState.Ready(
            book = coverBook,
            chapters = chapters,
            illustrations = illustrations
        )

        assertTrue(ready.isFirstChapterCover)
        assertEquals(1, ready.galleryIllustrations.size)
        assertEquals("OEBPS/Images/scene1.jpg", ready.galleryIllustrations.first().path)
    }
}
