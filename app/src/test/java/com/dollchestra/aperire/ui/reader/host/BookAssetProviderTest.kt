package com.dollchestra.aperire.ui.reader.host

import android.content.Context
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReadingSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BookAssetProviderTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @After
    fun tearDown() {
        tempFiles.forEach { it.delete() }
        tempFiles.clear()
    }

    @Test
    fun close_beforeAnyAccess_neverOpensHandlesAndReturns404ForVirtualDomain() = runBlocking {
        val epubFile = createTempEpubFile(chapterCount = 2)
        val epubChapters = createEpubChapters(bookId = 1L, count = 2)
        val epubOpenCount = AtomicInteger(0)
        val epubProvider = createProvider(
            book = createBook(id = 1L, uuid = "closed-epub-uuid", file = epubFile, format = BookFormat.EPUB, totalChapters = 2),
            chapters = epubChapters,
            archiveFactory = {
                epubOpenCount.incrementAndGet()
                EpubArchive.open(epubFile)
            }
        )

        epubProvider.close()
        assertTrue(epubProvider.closed)
        assertFalse(epubProvider.hasOpenArchive())

        val chapterResp = epubProvider.provideAsset("${epubProvider.virtualDomain}Text/ch0.xhtml")
        assertNotNull(chapterResp)
        assertEquals(404, chapterResp?.statusCode)

        val themeResp = epubProvider.provideAsset("${epubProvider.virtualDomain}__aperire_theme.css")
        assertNotNull(themeResp)
        assertEquals(404, themeResp?.statusCode)

        assertNull(epubProvider.provideAsset("https://example.com/outside.html"))
        assertNull(epubProvider.provideAsset(null))

        val epubHarvestCalled = AtomicBoolean(false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val job = epubProvider.preloadChaptersAsync(scope) { _, _ ->
                epubHarvestCalled.set(true)
            }
            job.join()
        } finally {
            scope.cancel()
        }

        assertEquals(0, epubOpenCount.get())
        assertFalse(epubHarvestCalled.get())
        assertFalse(epubProvider.hasOpenArchive())

        val txtContent = "第一段测试正文。\n第二段测试正文。\n"
        val txtFile = createTempTxtFile(txtContent)
        val txtChapters = listOf(
            Chapter(bookId = 2L, index = 0, title = "Chapter 1", startByteOffset = 0L, byteLength = txtFile.length())
        )
        val txtOpenCount = AtomicInteger(0)
        val txtProvider = createProvider(
            book = createBook(id = 2L, uuid = "closed-txt-uuid", file = txtFile, format = BookFormat.TXT, totalChapters = 1),
            chapters = txtChapters,
            txtChannelFactory = {
                txtOpenCount.incrementAndGet()
                FileInputStream(txtFile).channel
            }
        )

        txtProvider.close()
        assertTrue(txtProvider.closed)
        assertFalse(txtProvider.hasOpenTxtChannel())

        val txtResp = txtProvider.provideAsset("${txtProvider.virtualDomain}chapter_0.html")
        assertNotNull(txtResp)
        assertEquals(404, txtResp?.statusCode)

        val txtHarvestCalled = AtomicBoolean(false)
        val txtScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val job = txtProvider.preloadChaptersAsync(txtScope) { _, _ ->
                txtHarvestCalled.set(true)
            }
            job.join()
        } finally {
            txtScope.cancel()
        }

        assertEquals(0, txtOpenCount.get())
        assertFalse(txtHarvestCalled.get())
        assertFalse(txtProvider.hasOpenTxtChannel())
    }

    @Test
    fun close_afterOpen_closesEpubArchiveIsIdempotentAndPreventsReopening() {
        val epubFile = createTempEpubFile(chapterCount = 1)
        val chapters = createEpubChapters(bookId = 10L, count = 1)
        val openCount = AtomicInteger(0)
        val openedArchiveRef = AtomicReference<EpubArchive?>()

        val provider = createProvider(
            book = createBook(id = 10L, uuid = "open-close-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 1),
            chapters = chapters,
            archiveFactory = {
                openCount.incrementAndGet()
                EpubArchive.open(epubFile).also { openedArchiveRef.set(it) }
            }
        )

        val initialResp = provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml")
        assertNotNull(initialResp)
        assertEquals(200, initialResp?.statusCode)
        initialResp?.data?.close()
        assertEquals(1, openCount.get())
        assertTrue(provider.hasOpenArchive())

        provider.close()
        provider.close()

        assertTrue(provider.closed)
        assertFalse(provider.hasOpenArchive())
        val openedArchive = requireNotNull(openedArchiveRef.get())
        assertArchiveClosed(openedArchive)

        val postCloseHtmlResp = provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml")
        assertNotNull(postCloseHtmlResp)
        assertEquals(404, postCloseHtmlResp?.statusCode)

        val postCloseBinaryResp = provider.provideAsset("${provider.virtualDomain}Images/uncached.bin")
        assertNotNull(postCloseBinaryResp)
        assertEquals(404, postCloseBinaryResp?.statusCode)

        assertEquals(1, openCount.get())
        assertFalse(provider.hasOpenArchive())
    }

    @Test
    fun close_afterOpen_closesTxtChannelEvictsCacheAndPreventsReopening() {
        val txtContent = "第一章\n这是本地 TXT 阅读器关闭态测试内容。\n"
        val txtFile = createTempTxtFile(txtContent)
        val chapters = listOf(
            Chapter(bookId = 20L, index = 0, title = "第一章", startByteOffset = 0L, byteLength = txtFile.length())
        )
        val openCount = AtomicInteger(0)
        val openedChannelRef = AtomicReference<FileChannel?>()

        val provider = createProvider(
            book = createBook(id = 20L, uuid = "open-close-txt", file = txtFile, format = BookFormat.TXT, totalChapters = 1),
            chapters = chapters,
            txtChannelFactory = {
                openCount.incrementAndGet()
                FileInputStream(txtFile).channel.also { openedChannelRef.set(it) }
            }
        )

        val initialResp = provider.provideAsset("${provider.virtualDomain}chapter_0.html")
        assertNotNull(initialResp)
        assertEquals(200, initialResp?.statusCode)
        val htmlBody = initialResp?.data?.bufferedReader()?.use { it.readText() }.orEmpty()
        assertTrue(htmlBody.contains("这是本地 TXT 阅读器关闭态测试内容"))
        assertEquals(1, openCount.get())
        assertTrue(provider.hasOpenTxtChannel())
        assertTrue(requireNotNull(openedChannelRef.get()).isOpen)

        provider.close()
        provider.close()

        assertTrue(provider.closed)
        assertFalse(provider.hasOpenTxtChannel())
        assertFalse(requireNotNull(openedChannelRef.get()).isOpen)

        val postCloseResp = provider.provideAsset("${provider.virtualDomain}chapter_0.html")
        assertNotNull(postCloseResp)
        assertEquals(404, postCloseResp?.statusCode)
        assertEquals(1, openCount.get())
        assertFalse(provider.hasOpenTxtChannel())
    }

    @Test
    fun concurrentClose_duringInFlightArchiveOpen_destroysOpenedArchiveWithoutLeaking() {
        val epubFile = createTempEpubFile(chapterCount = 1)
        val chapters = createEpubChapters(bookId = 30L, count = 1)
        val enteredFactory = CountDownLatch(1)
        val allowFactoryFinish = CountDownLatch(1)
        val openedArchiveRef = AtomicReference<EpubArchive?>()

        val provider = createProvider(
            book = createBook(id = 30L, uuid = "race-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 1),
            chapters = chapters,
            archiveFactory = {
                enteredFactory.countDown()
                assertTrue(allowFactoryFinish.await(5, TimeUnit.SECONDS))
                EpubArchive.open(epubFile).also { openedArchiveRef.set(it) }
            }
        )

        val responseRef = AtomicReference<android.webkit.WebResourceResponse?>()
        val workerError = AtomicReference<Throwable?>()
        val closeError = AtomicReference<Throwable?>()

        val workerThread = Thread {
            try {
                responseRef.set(provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml"))
            } catch (t: Throwable) {
                workerError.set(t)
            }
        }
        workerThread.start()

        assertTrue(enteredFactory.await(5, TimeUnit.SECONDS))

        val closeThread = Thread {
            try {
                provider.close()
            } catch (t: Throwable) {
                closeError.set(t)
            }
        }
        closeThread.start()

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!provider.closed && System.nanoTime() < deadlineNanos) {
            Thread.sleep(5)
        }
        assertTrue(provider.closed)

        allowFactoryFinish.countDown()
        workerThread.join(5000)
        closeThread.join(5000)

        assertFalse(workerThread.isAlive)
        assertFalse(closeThread.isAlive)
        assertNull(workerError.get())
        assertNull(closeError.get())
        assertEquals(404, responseRef.get()?.statusCode)
        assertFalse(provider.hasOpenArchive())
        assertArchiveClosed(requireNotNull(openedArchiveRef.get()))
    }

    @Test
    fun concurrentClose_duringInFlightTxtChannelOpen_destroysOpenedChannelWithoutLeaking() {
        val txtFile = createTempTxtFile("并发打开窗口期间关闭 TXT 通道测试。\n")
        val chapters = listOf(
            Chapter(bookId = 31L, index = 0, title = "Chapter 1", startByteOffset = 0L, byteLength = txtFile.length())
        )
        val enteredFactory = CountDownLatch(1)
        val allowFactoryFinish = CountDownLatch(1)
        val openedChannelRef = AtomicReference<FileChannel?>()

        val provider = createProvider(
            book = createBook(id = 31L, uuid = "race-txt", file = txtFile, format = BookFormat.TXT, totalChapters = 1),
            chapters = chapters,
            txtChannelFactory = {
                enteredFactory.countDown()
                assertTrue(allowFactoryFinish.await(5, TimeUnit.SECONDS))
                FileInputStream(txtFile).channel.also { openedChannelRef.set(it) }
            }
        )

        val responseRef = AtomicReference<android.webkit.WebResourceResponse?>()
        val workerError = AtomicReference<Throwable?>()
        val closeError = AtomicReference<Throwable?>()

        val workerThread = Thread {
            try {
                responseRef.set(provider.provideAsset("${provider.virtualDomain}chapter_0.html"))
            } catch (t: Throwable) {
                workerError.set(t)
            }
        }
        workerThread.start()

        assertTrue(enteredFactory.await(5, TimeUnit.SECONDS))

        val closeThread = Thread {
            try {
                provider.close()
            } catch (t: Throwable) {
                closeError.set(t)
            }
        }
        closeThread.start()

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!provider.closed && System.nanoTime() < deadlineNanos) {
            Thread.sleep(5)
        }
        assertTrue(provider.closed)

        allowFactoryFinish.countDown()
        workerThread.join(5000)
        closeThread.join(5000)

        assertFalse(workerThread.isAlive)
        assertFalse(closeThread.isAlive)
        assertNull(workerError.get())
        assertNull(closeError.get())
        assertEquals(404, responseRef.get()?.statusCode)
        assertFalse(provider.hasOpenTxtChannel())
        assertFalse(requireNotNull(openedChannelRef.get()).isOpen)
    }

    @Test
    fun concurrentPreloadAndProvideAssetWithClose_neverLeaksHandlesOrThrowsUnhandled() = runBlocking {
        val chapterCount = 12
        val epubFile = createTempEpubFile(chapterCount = chapterCount)
        val chapters = createEpubChapters(bookId = 40L, count = chapterCount)
        val openedArchives = CopyOnWriteArrayList<EpubArchive>()
        val openCount = AtomicInteger(0)

        val provider = createProvider(
            book = createBook(id = 40L, uuid = "stress-race-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = chapterCount),
            chapters = chapters,
            archiveFactory = {
                openCount.incrementAndGet()
                EpubArchive.open(epubFile).also { openedArchives.add(it) }
            }
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preloadJob = provider.preloadChaptersAsync(scope, centerChapterIndex = 0)
        val executor = Executors.newFixedThreadPool(4)
        val startGate = CountDownLatch(1)
        val errors = CopyOnWriteArrayList<Throwable>()

        val readers = (0 until 3).map { workerIdx ->
            executor.submit {
                try {
                    startGate.await(5, TimeUnit.SECONDS)
                    for (i in 0 until 20) {
                        val targetChapter = (workerIdx + i) % chapterCount
                        val resp = provider.provideAsset("${provider.virtualDomain}Text/ch$targetChapter.xhtml")
                        assertNotNull(resp)
                        resp?.data?.close()
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                }
            }
        }
        val closers = (0 until 2).map {
            executor.submit {
                try {
                    startGate.await(5, TimeUnit.SECONDS)
                    Thread.sleep(5)
                    provider.close()
                } catch (t: Throwable) {
                    errors.add(t)
                }
            }
        }

        try {
            startGate.countDown()
            readers.forEach { it.get(10, TimeUnit.SECONDS) }
            closers.forEach { it.get(10, TimeUnit.SECONDS) }
            preloadJob.join()
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }

        assertTrue("Unexpected worker errors: $errors", errors.isEmpty())
        assertTrue(provider.closed)
        assertFalse(provider.hasOpenArchive())
        openedArchives.forEach { assertArchiveClosed(it) }

        val opensBeforePostClose = openCount.get()
        val postCloseResp = provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml")
        assertNotNull(postCloseResp)
        assertEquals(404, postCloseResp?.statusCode)
        assertEquals(opensBeforePostClose, openCount.get())
        assertFalse(provider.hasOpenArchive())
    }

    @Test
    fun preloadChaptersAsync_whenJobCancelled_stopsWithoutInvokingHarvestCallback() = runBlocking {
        val epubFile = createTempEpubFile(chapterCount = 4)
        val chapters = createEpubChapters(bookId = 50L, count = 4)
        val enteredOpen = CountDownLatch(1)
        val releaseOpen = CountDownLatch(1)
        val harvestInvoked = AtomicBoolean(false)
        val openedArchives = CopyOnWriteArrayList<EpubArchive>()

        val provider = createProvider(
            book = createBook(id = 50L, uuid = "cancel-preload-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 4),
            chapters = chapters,
            archiveFactory = {
                enteredOpen.countDown()
                assertTrue(releaseOpen.await(5, TimeUnit.SECONDS))
                EpubArchive.open(epubFile).also { openedArchives.add(it) }
            }
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val job = provider.preloadChaptersAsync(scope, centerChapterIndex = 0) { _: List<BookIllustration>, _: Long ->
                harvestInvoked.set(true)
            }
            assertTrue(enteredOpen.await(5, TimeUnit.SECONDS))
            job.cancel()
            releaseOpen.countDown()
            job.join()

            assertTrue(job.isCancelled)
            assertFalse(harvestInvoked.get())
        } finally {
            provider.close()
            scope.cancel()
        }

        openedArchives.forEach { assertArchiveClosed(it) }
    }

    private fun createProvider(
        book: Book,
        chapters: List<Chapter>,
        archiveFactory: (() -> EpubArchive)? = null,
        txtChannelFactory: (() -> FileChannel)? = null
    ): BookAssetProvider {
        return BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { chapters },
            paramsProvider = {
                BookRenderParams(
                    settings = ReadingSettings.DEFAULT,
                    chapter = chapters.first(),
                    bgHex = "#FFFFFF",
                    fgHex = "#000000"
                )
            },
            archiveFactory = archiveFactory,
            txtChannelFactory = txtChannelFactory
        )
    }

    private fun createBook(
        id: Long,
        uuid: String,
        file: File,
        format: BookFormat,
        totalChapters: Int
    ): Book {
        return Book(
            id = id,
            bookUuid = uuid,
            title = "Test Book $id",
            fileUri = file.absolutePath,
            fileSize = file.length(),
            format = format.extension,
            charset = "UTF-8",
            totalChapters = totalChapters
        )
    }

    private fun createEpubChapters(bookId: Long, count: Int): List<Chapter> {
        return (0 until count).map { idx ->
            Chapter(
                bookId = bookId,
                index = idx,
                title = "Chapter ${idx + 1}",
                resourcePath = "Text/ch$idx.xhtml"
            )
        }
    }

    private fun createTempEpubFile(chapterCount: Int): File {
        val tempZip = File.createTempFile("book_asset_provider_test_", ".epub").apply {
            deleteOnExit()
            tempFiles.add(this)
        }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            for (i in 0 until chapterCount) {
                zip.putNextEntry(ZipEntry("Text/ch$i.xhtml"))
                val xhtml = "<html><head><title>Ch $i</title></head><body><p>Chapter $i body content.</p></body></html>"
                zip.write(xhtml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("Images/uncached.bin"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        return tempZip
    }

    private fun createTempTxtFile(content: String): File {
        val tempTxt = File.createTempFile("book_asset_provider_test_", ".txt").apply {
            deleteOnExit()
            tempFiles.add(this)
        }
        tempTxt.writeText(content, Charsets.UTF_8)
        return tempTxt
    }

    private fun assertArchiveClosed(archive: EpubArchive) {
        val result = runCatching { archive.readBytes("Images/uncached.bin") }
        assertTrue("Expected closed EpubArchive to fail reading uncached entry", result.isFailure)
    }
}
