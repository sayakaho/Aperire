package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.Looper
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.book.BookIllustration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class BookDetailManifestObservationTest {

    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(application)
        val categoryRepository = CategoryRepository(application)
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

    private fun seedBookWithManifest(
        title: String,
        series: String? = null,
        seriesPosition: Float? = null,
        illustrations: List<BookIllustration> = emptyList(),
        tocJson: String? = null
    ): Long = runBlocking(Dispatchers.IO) {
        val uuid = UUID.randomUUID().toString()
        val bookId = database.bookDao().insertBook(
            BookEntity(
                bookUuid = uuid,
                title = title,
                author = "测试作者",
                series = series,
                seriesPosition = seriesPosition,
                originalFileName = "$title.epub",
                fileUri = "/sandbox/$uuid.epub",
                fileSize = 4096L,
                format = "epub",
                charset = "UTF-8",
                totalChapters = 2
            )
        )
        database.bookDao().upsertManifest(
            BookManifestEntity(
                bookId = bookId,
                tocJson = tocJson,
                illustrationsJson = if (illustrations.isNotEmpty()) Json.encodeToString(illustrations) else null
            )
        )
        database.bookDao().insertChapters(
            listOf(
                ChapterEntity(
                    bookId = bookId,
                    index = 0,
                    title = "第 1 章",
                    startByteOffset = 0L,
                    byteLength = 1000L,
                    resourcePath = "text/ch0.xhtml",
                    charCount = 500L
                ),
                ChapterEntity(
                    bookId = bookId,
                    index = 1,
                    title = "第 2 章",
                    startByteOffset = 1000L,
                    byteLength = 1000L,
                    resourcePath = "text/ch1.xhtml",
                    charCount = 500L
                )
            )
        )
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
    fun loadData_preservesManifestIllustrationsAcrossBookAndManifestUpdates() {
        val initialIllustrations = listOf(
            BookIllustration(
                path = "OEBPS/Images/scene1.jpg",
                chapterIndex = 0,
                chapterTitle = "第 1 章",
                width = 1200,
                height = 800,
                blockIndex = 0
            )
        )
        val bookId = seedBookWithManifest(
            title = "带插画轻小说",
            illustrations = initialIllustrations
        )

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state != null && state.illustrations.size == 1
        }

        runBlocking(Dispatchers.IO) {
            database.bookDao().updateWordCount(bookId, 88_000L)
        }
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.wordCount == 88_000L
        }

        val afterBookUpdate = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(initialIllustrations, afterBookUpdate.illustrations)
        assertEquals(1, afterBookUpdate.galleryIllustrations.size)

        val harvestedIllustrations = initialIllustrations + BookIllustration(
            path = "OEBPS/Images/scene2.jpg",
            chapterIndex = 1,
            chapterTitle = "第 2 章",
            width = 1280,
            height = 720,
            blockIndex = 1
        )
        runBlocking(Dispatchers.IO) {
            bookRepository.saveHarvestedMetadata(bookId, harvestedIllustrations, 88_000L)
        }
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.illustrations?.size == 2
        }

        val afterManifestUpdate = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(harvestedIllustrations, afterManifestUpdate.illustrations)
    }

    @Test
    fun selectBook_loadsAndPreservesTargetVolumeIllustrations() {
        val vol1Illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/v1_p1.jpg", chapterIndex = 0, width = 1000, height = 1400)
        )
        val vol2Illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/v2_p1.jpg", chapterIndex = 0, width = 1000, height = 1400),
            BookIllustration(path = "OEBPS/Images/v2_p2.jpg", chapterIndex = 1, width = 1000, height = 1400)
        )
        val vol1Id = seedBookWithManifest(
            title = "插画系列 1",
            series = "插画系列",
            seriesPosition = 1f,
            illustrations = vol1Illustrations
        )
        val vol2Id = seedBookWithManifest(
            title = "插画系列 2",
            series = "插画系列",
            seriesPosition = 2f,
            illustrations = vol2Illustrations
        )

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = vol1Id,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol1Id && state.illustrations == vol1Illustrations
        }

        viewModel.selectBook(vol2Id)
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol2Id && state.illustrations == vol2Illustrations
        }

        viewModel.selectBook(vol1Id)
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol1Id && state.illustrations == vol1Illustrations
        }
        runBlocking(Dispatchers.IO) {
            database.bookDao().updateLastRead(vol1Id, 999_999L)
        }
        drainUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.lastReadAt == 999_999L
        }

        val finalReady = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(vol1Illustrations, finalReady.illustrations)
    }
}
