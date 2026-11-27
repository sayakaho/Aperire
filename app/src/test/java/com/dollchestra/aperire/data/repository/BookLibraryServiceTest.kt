package com.dollchestra.aperire.data.repository

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.FileProbe
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class BookLibraryServiceTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var service: BookLibraryService
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir = Files.createTempDirectory("book-library-service-test").toFile()

        TestDocumentProvider.reset()
        Robolectric.buildContentProvider(TestDocumentProvider::class.java)
            .create(TestDocumentProvider.AUTHORITY)

        bookRepository = BookRepository(context)
        categoryRepository = CategoryRepository(context)
        service = BookLibraryService(
            context = context,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
        )
    }

    @After
    fun tearDown() {
        TestDocumentProvider.reset()
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir.deleteRecursively()
    }

    @Test
    fun ensureFreshBook_transientIoAndCancellationDoNotPoisonFailedProbeSignatures() = runBlocking {
        val initialText = "第一章 初遇\n旧文本内容。"
        val updatedText = "第一章 初遇\n更新后的正文章节内容，比之前更长一些。\n第二章 重逢\n新章节正文。"
        val updatedBytes = updatedText.toByteArray(Charsets.UTF_8)

        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/transient_${UUID.randomUUID()}.txt")
        val txtFile = File(tempDir, "source.txt").apply { writeBytes(updatedBytes) }
        val probe = FileProbe(size = updatedBytes.size.toLong(), lastModified = 5000L)

        val bookId = seedBook(
            title = "瞬态失败测试",
            format = "txt",
            fileUri = uri.toString(),
            fileSize = initialText.toByteArray(Charsets.UTF_8).size.toLong(),
            fileLastModified = 1000L,
            chapters = listOf("第一章 初遇")
        )

        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri) ParcelFileDescriptor.open(txtFile, ParcelFileDescriptor.MODE_READ_ONLY) else null
        }

        // 1. CancellationException inside parseUriContent must propagate and NOT poison failedProbeSignatures
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            uri,
            ThrowingInputStream { CancellationException("Cancelled during stream parse") }
        )
        var cancellationThrown: CancellationException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = probe)
        } catch (ce: CancellationException) {
            cancellationThrown = ce
        }
        assertNotNull(cancellationThrown)

        // 2. IOException inside parseUriContent must propagate and NOT poison failedProbeSignatures
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            uri,
            ThrowingInputStream { IOException("Transient SAF read error") }
        )
        var ioThrown: IOException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = probe)
        } catch (io: IOException) {
            ioThrown = io
        }
        assertNotNull(ioThrown)

        // 3. Retry with exact same bookId + probeSignature succeeds cleanly
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            uri,
            RepeatableByteArrayInputStream(updatedBytes)
        )
        val healed = service.ensureFreshBook(bookId, knownProbe = probe)
        assertNotNull(healed)
        assertEquals(updatedBytes.size.toLong(), healed!!.fileSize)
        assertEquals(2, healed.totalChapters)
    }

    @Test
    fun ensureFreshBook_transientDescriptorOpenFailureDoesNotBlacklistProbeSignature() = runBlocking {
        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/descriptor_${UUID.randomUUID()}.epub")
        val validEpub = File(tempDir, "valid_retry.epub")
        createValidEpubWithCover(
            targetFile = validEpub,
            bookUuid = UUID.randomUUID().toString(),
            title = "重试成功EPUB",
            coverBytes = byteArrayOf(1, 2, 3, 4),
            chapters = listOf("第一章" to "正文一", "第二章" to "正文二")
        )
        val probe = FileProbe(size = validEpub.length(), lastModified = 6000L)

        val bookId = seedBook(
            title = "旧EPUB",
            format = "epub",
            fileUri = uri.toString(),
            fileSize = 16L,
            fileLastModified = 1000L,
            chapters = listOf("旧章")
        )

        val shouldFailOpen = AtomicBoolean(true)
        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri && !shouldFailOpen.get()) {
                ParcelFileDescriptor.open(validEpub, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                null
            }
        }

        var openFailure: FileDescriptorOpenFailedException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = probe)
        } catch (e: FileDescriptorOpenFailedException) {
            openFailure = e
        }
        assertNotNull(openFailure)

        shouldFailOpen.set(false)
        val healed = service.ensureFreshBook(bookId, knownProbe = probe)
        assertNotNull(healed)
        assertEquals("重试成功EPUB", healed!!.title)
        assertEquals(2, healed.totalChapters)
    }

    @Test
    fun ensureFreshBook_corruptArchivePoisonsSameProbeSignatureUntilProbeChanges() = runBlocking {
        val sandboxBooksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val bookFile = File(sandboxBooksDir, "corrupt_${UUID.randomUUID()}.epub")
        bookFile.writeText("definitely-not-a-zip-archive")
        val corruptProbe = FileProbe(size = bookFile.length(), lastModified = 7000L)

        val bookId = seedBook(
            title = "损坏书籍",
            format = "epub",
            fileUri = bookFile.absolutePath,
            fileSize = 4L,
            fileLastModified = 1000L,
            chapters = listOf("旧章节")
        )

        var firstError: ZipException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = corruptProbe)
        } catch (e: ZipException) {
            firstError = e
        }
        assertNotNull(firstError)

        // Replace underlying file with valid EPUB, but pass identical failed probe signature to prove cache short-circuit
        createValidEpubWithCover(
            targetFile = bookFile,
            bookUuid = UUID.randomUUID().toString(),
            title = "修复后EPUB",
            coverBytes = byteArrayOf(9, 8, 7, 6),
            chapters = listOf("第一章" to "恢复内容")
        )

        var blacklistedError: IllegalStateException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = corruptProbe)
        } catch (e: IllegalStateException) {
            blacklistedError = e
        }
        assertNotNull(blacklistedError)
        assertTrue(blacklistedError!!.message!!.contains("previously failed"))

        // Once the probe signature changes, re-parse proceeds and clears the blacklist entry
        val updatedProbe = FileProbe(size = bookFile.length(), lastModified = 8000L)
        val healed = service.ensureFreshBook(bookId, knownProbe = updatedProbe)
        assertNotNull(healed)
        assertEquals("修复后EPUB", healed!!.title)
        assertEquals(1, healed.totalChapters)
    }

    @Test
    fun ensureBookMetadata_propagatesCancellationExceptionWithoutSwallowing() = runBlocking {
        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/meta_cancel_${UUID.randomUUID()}.epub")
        val bookId = seedBook(
            title = "元数据取消测试",
            format = "epub",
            fileUri = uri.toString(),
            fileSize = 1024L,
            fileLastModified = 1000L,
            chapters = listOf("第一章")
        )

        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri) {
                throw CancellationException("Cancelled metadata open")
            }
            null
        }

        var caught: CancellationException? = null
        try {
            service.ensureBookMetadata(bookId)
        } catch (ce: CancellationException) {
            caught = ce
        }
        assertNotNull(caught)
        assertNull(bookRepository.peekBook(bookId))
    }

    @Test
    fun inspectAndHealAllBooks_propagatesCancellationExceptionFromEnsureFreshBookAndMetadata() = runBlocking {
        val changedUri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/inspect_cancel_${UUID.randomUUID()}.txt")
        val changedFile = File(tempDir, "inspect_cancel.txt").apply { writeText("第一章\n变化内容") }

        seedBook(
            title = "巡检取消测试",
            format = "txt",
            fileUri = changedUri.toString(),
            fileSize = 2L,
            fileLastModified = 1000L,
            chapters = listOf("第一章")
        )

        TestDocumentProvider.onQuery = { requestedUri, _ ->
            if (requestedUri == changedUri) probeCursor(changedFile.length(), 2000L) else null
        }
        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == changedUri) ParcelFileDescriptor.open(changedFile, ParcelFileDescriptor.MODE_READ_ONLY) else null
        }
        Shadows.shadowOf(context.contentResolver).registerInputStream(
            changedUri,
            ThrowingInputStream { CancellationException("Cancelled during inspection heal") }
        )

        var caughtFromHeal: CancellationException? = null
        try {
            service.inspectAndHealAllBooks()
        } catch (ce: CancellationException) {
            caughtFromHeal = ce
        }
        assertNotNull(caughtFromHeal)

        // Also verify CancellationException from ensureBookMetadata inside inspectAndHealAllBooks propagates
        runBlocking(Dispatchers.IO) { database.clearAllTables() }
        val metaUri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/inspect_meta_cancel_${UUID.randomUUID()}.epub")
        val epubFile = File(tempDir, "inspect_meta.epub")
        createValidEpubWithCover(
            targetFile = epubFile,
            bookUuid = UUID.randomUUID().toString(),
            title = "巡检元数据取消",
            coverBytes = byteArrayOf(5, 5, 5),
            chapters = listOf("第一章" to "正文")
        )
        seedBook(
            title = "巡检元数据取消",
            format = "epub",
            fileUri = metaUri.toString(),
            fileSize = epubFile.length(),
            fileLastModified = 3000L,
            chapters = listOf("第一章")
        )
        TestDocumentProvider.onQuery = { requestedUri, _ ->
            if (requestedUri == metaUri) probeCursor(epubFile.length(), 3000L) else null
        }
        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == metaUri) throw CancellationException("Cancelled metadata in inspection") else null
        }

        var caughtFromMeta: CancellationException? = null
        try {
            service.inspectAndHealAllBooks()
        } catch (ce: CancellationException) {
            caughtFromMeta = ce
        }
        assertNotNull(caughtFromMeta)
    }

    @Test
    fun ensureFreshBook_doesNotDeadlockWhenDelegatingToEnsureBookMetadataUnlocked() = runBlocking {
        val sandboxBooksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val epubFile = File(sandboxBooksDir, "reentrant_${UUID.randomUUID()}.epub")
        val bookUuid = UUID.randomUUID().toString()
        createValidEpubWithCover(
            targetFile = epubFile,
            bookUuid = bookUuid,
            title = "非重入死锁验证",
            coverBytes = byteArrayOf(11, 22, 33),
            chapters = listOf("第一章" to "内容A", "第二章" to "内容B")
        )

        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "非重入死锁验证",
            format = "epub",
            fileUri = epubFile.absolutePath,
            fileSize = epubFile.length(),
            fileLastModified = epubFile.lastModified(),
            chapters = listOf("第一章", "第二章")
        )

        val result = withTimeout(10_000L) {
            service.ensureFreshBook(bookId)
        }
        assertNotNull(result)
        assertNotNull(result!!.tocJson)
        assertNotNull(database.bookDao().getManifest(bookId))
    }

    @Test
    fun ensureFreshBookAndEnsureBookMetadata_concurrentCallsOnSameBookSerializeCleanly() = runBlocking {
        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/concurrent_${UUID.randomUUID()}.epub")
        val epubFile = File(tempDir, "concurrent.epub")
        val bookUuid = UUID.randomUUID().toString()
        createValidEpubWithCover(
            targetFile = epubFile,
            bookUuid = bookUuid,
            title = "并发串行化测试",
            coverBytes = byteArrayOf(4, 5, 6, 7),
            chapters = listOf("第一章" to "最新一", "第二章" to "最新二")
        )

        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "旧标题",
            format = "epub",
            fileUri = uri.toString(),
            fileSize = 8L,
            fileLastModified = 1000L,
            chapters = listOf("旧第一章")
        )

        val activeOpenCalls = AtomicInteger(0)
        val maxConcurrentOpenCalls = AtomicInteger(0)
        val totalOpenCalls = AtomicInteger(0)
        val firstEnteredLatch = CountDownLatch(1)
        val releaseFirstLatch = CountDownLatch(1)

        TestDocumentProvider.onQuery = { requestedUri, _ ->
            if (requestedUri == uri) probeCursor(epubFile.length(), 4000L) else null
        }
        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri != uri) {
                null
            } else {
                val callNumber = totalOpenCalls.incrementAndGet()
                val active = activeOpenCalls.incrementAndGet()
                maxConcurrentOpenCalls.accumulateAndGet(active, ::maxOf)
                try {
                    if (callNumber == 1) {
                        firstEnteredLatch.countDown()
                        assertTrue(releaseFirstLatch.await(5, TimeUnit.SECONDS))
                    }
                    ParcelFileDescriptor.open(epubFile, ParcelFileDescriptor.MODE_READ_ONLY)
                } finally {
                    activeOpenCalls.decrementAndGet()
                }
            }
        }

        withTimeout(10_000L) {
            val firstJob = async(Dispatchers.IO) { service.ensureFreshBook(bookId) }
            try {
                assertTrue(firstEnteredLatch.await(5, TimeUnit.SECONDS))

                val secondFreshJob = async(Dispatchers.IO) { service.ensureFreshBook(bookId) }
                val metadataJob = async(Dispatchers.IO) { service.ensureBookMetadata(bookId) }

                Thread.sleep(60)
                assertEquals(1, totalOpenCalls.get())

                releaseFirstLatch.countDown()

                val firstResult = firstJob.await()
                val secondResult = secondFreshJob.await()
                val metadataResult = metadataJob.await()

                assertEquals(1, maxConcurrentOpenCalls.get())
                assertEquals(2, totalOpenCalls.get())
                assertEquals("并发串行化测试", firstResult?.title)
                assertEquals(2, firstResult?.totalChapters)
                assertEquals(firstResult, secondResult)
                assertEquals(firstResult, metadataResult)
                assertEquals(
                    listOf("第一章", "第二章"),
                    database.bookDao().getChapters(bookId).map { it.title }
                )
            } finally {
                releaseFirstLatch.countDown()
            }
        }
    }

    @Test
    fun importReferenceBook_emptyFileFailsWithoutLeakingFileDescriptor() = runBlocking {
        val emptyFile = File(tempDir, "empty.txt").apply { writeBytes(ByteArray(0)) }
        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/empty_${UUID.randomUUID()}.txt")
        val openedPfds = CopyOnWriteArrayList<ParcelFileDescriptor>()

        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri) {
                ParcelFileDescriptor.open(emptyFile, ParcelFileDescriptor.MODE_READ_ONLY).also {
                    openedPfds.add(it)
                }
            } else {
                null
            }
        }

        var error: IllegalArgumentException? = null
        try {
            service.importBook(uri = uri, displayName = "empty.txt", isReference = true)
        } catch (e: IllegalArgumentException) {
            error = e
        }

        assertNotNull(error)
        assertEquals(1, openedPfds.size)
        assertFalse(openedPfds.single().fileDescriptor.valid())
        assertTrue(database.bookDao().getInitialBooks().isEmpty())
    }

    @Test
    fun ensureFreshBook_corruptContentUriClosesFileDescriptorOnArchiveOpenFailure() = runBlocking {
        val corruptFile = File(tempDir, "corrupt_ref.epub").apply { writeText("not-a-zip") }
        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/corrupt_ref_${UUID.randomUUID()}.epub")
        val openedPfds = CopyOnWriteArrayList<ParcelFileDescriptor>()

        val bookId = seedBook(
            title = "坏引用文件",
            format = "epub",
            fileUri = uri.toString(),
            fileSize = 4L,
            fileLastModified = 1000L,
            chapters = listOf("第一章")
        )

        TestDocumentProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri) {
                ParcelFileDescriptor.open(corruptFile, ParcelFileDescriptor.MODE_READ_ONLY).also {
                    openedPfds.add(it)
                }
            } else {
                null
            }
        }

        val probe = FileProbe(corruptFile.length(), 2000L)
        var ioError: IOException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = probe)
        } catch (e: IOException) {
            ioError = e
        }

        assertNotNull(ioError)
        val hasZipCause = generateSequence<Throwable>(ioError) { it.cause }
            .take(16)
            .any { it is ZipException }
        assertTrue(hasZipCause)
        assertTrue(openedPfds.isNotEmpty())
        assertTrue(openedPfds.all { !it.fileDescriptor.valid() })

        var blacklistedError: IllegalStateException? = null
        try {
            service.ensureFreshBook(bookId, knownProbe = probe)
        } catch (e: IllegalStateException) {
            blacklistedError = e
        }
        assertNotNull(blacklistedError)
        assertTrue(blacklistedError!!.message!!.contains("previously failed"))
    }

    @Test
    fun importAndHeal_coverFileCommittedPhysicallyBeforeDbAndCacheExposeReady() = runBlocking {
        val bookUuid = UUID.randomUUID().toString()
        val coverBytesV1 = createSamplePngBytes(width = 160, height = 240, color = android.graphics.Color.rgb(30, 90, 180))
        val epubFile = File(tempDir, "cover_order.epub")
        createValidEpubWithCover(
            targetFile = epubFile,
            bookUuid = bookUuid,
            title = "封面提交序测试",
            coverBytes = coverBytesV1,
            chapters = listOf("第一章" to "正文")
        )

        val expectedCoverFile = BookStorageHelper.resolveCoverFile(context, bookUuid)
        val v1ObservedLatch = CountDownLatch(1)
        val v2ObservedLatch = CountDownLatch(1)
        val coverReadyOnEveryDbEmission = AtomicBoolean(true)

        val observerJob = launch(Dispatchers.IO) {
            database.bookDao().getAllBooks().collect { books ->
                for (entity in books) {
                    if (entity.coverProbeState == CoverProbeState.READY) {
                        val path = entity.coverPath
                        val coverOnDisk = path != null && File(context.filesDir, path).let { it.isFile && it.length() > 0L }
                        if (!coverOnDisk) {
                            coverReadyOnEveryDbEmission.set(false)
                        }
                        if (entity.bookUuid == bookUuid && entity.title == "封面提交序测试" && expectedCoverFile.length() > 0L) {
                            v1ObservedLatch.countDown()
                        }
                        if (entity.bookUuid == bookUuid && entity.title == "封面提交序测试V2" && expectedCoverFile.length() > 0L) {
                            v2ObservedLatch.countDown()
                        }
                    }
                }
            }
        }

        try {
            val importedId = service.importBook(
                uri = Uri.fromFile(epubFile),
                displayName = "cover_order.epub",
                isReference = false
            )

            assertTrue(v1ObservedLatch.await(5, TimeUnit.SECONDS))
            assertTrue(coverReadyOnEveryDbEmission.get())

            val importedBook = bookRepository.peekBook(importedId)
            assertNotNull(importedBook)
            assertEquals(CoverProbeState.READY, importedBook!!.coverProbeState)
            assertEquals(BookStorageHelper.resolveCoverRelativePath(bookUuid), importedBook.coverPath)
            val persistedV1 = expectedCoverFile.readBytes()
            assertTrue(persistedV1.isNotEmpty())
            val decodedV1 = BookStorageHelper.decodeSampledBitmap(
                bytes = persistedV1,
                reqWidth = 512,
                reqHeight = 512,
                allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            )
            assertNotNull(decodedV1)
            assertEquals(160, decodedV1!!.width)
            assertEquals(240, decodedV1.height)

            // Verify ensureFreshBook also commits updated cover before DB commit and cache exposure
            val sandboxBookFile = File(importedBook.fileUri)
            val coverBytesV2 = createSamplePngBytes(width = 240, height = 360, color = android.graphics.Color.rgb(210, 70, 40))
            createValidEpubWithCover(
                targetFile = sandboxBookFile,
                bookUuid = bookUuid,
                title = "封面提交序测试V2",
                coverBytes = coverBytesV2,
                chapters = listOf("第一章" to "新正文", "第二章" to "新增章")
            )

            val healedBook = service.ensureFreshBook(
                importedId,
                knownProbe = FileProbe(sandboxBookFile.length(), sandboxBookFile.lastModified() + 1000L)
            )

            assertTrue(v2ObservedLatch.await(5, TimeUnit.SECONDS))
            assertTrue(coverReadyOnEveryDbEmission.get())
            assertNotNull(healedBook)
            assertEquals(CoverProbeState.READY, healedBook!!.coverProbeState)
            val persistedV2 = expectedCoverFile.readBytes()
            assertTrue(persistedV2.isNotEmpty())
            val decodedV2 = BookStorageHelper.decodeSampledBitmap(
                bytes = persistedV2,
                reqWidth = 512,
                reqHeight = 512,
                allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            )
            assertNotNull(decodedV2)
            assertEquals(240, decodedV2!!.width)
            assertEquals(360, decodedV2.height)
            assertFalse(persistedV1.contentEquals(persistedV2))

            val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR)
            val leftoverTemps = coversDir.listFiles().orEmpty().filter {
                it.name.endsWith(BookStorageHelper.TEMP_FILE_SUFFIX, ignoreCase = true)
            }
            assertTrue(leftoverTemps.isEmpty())
        } finally {
            observerJob.cancel()
            observerJob.join()
        }
    }

    @Test
    fun importBooksWithCategories_transactionRollbackCleansCommittedCoverAndSkipsCache() = runBlocking {
        val epubFile = File(tempDir, "rollback_cover.epub")
        createValidEpubWithCover(
            targetFile = epubFile,
            bookUuid = UUID.randomUUID().toString(),
            title = "回滚清理封面",
            coverBytes = createSamplePngBytes(width = 120, height = 180, color = android.graphics.Color.rgb(66, 66, 66)),
            chapters = listOf("第一章" to "正文")
        )

        var constraintError: SQLiteConstraintException? = null
        try {
            service.importBooksWithCategories(
                items = listOf(Uri.fromFile(epubFile) to "rollback_cover.epub"),
                categoryIds = listOf(999_999L),
                isReference = false
            )
        } catch (e: SQLiteConstraintException) {
            constraintError = e
        }

        assertNotNull(constraintError)
        assertTrue(database.bookDao().getInitialBooks().isEmpty())
        assertTrue((1L..100L).all { bookRepository.peekBook(it) == null })
        assertTrue(File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).listFiles().orEmpty().isEmpty())
        assertTrue(File(context.filesDir, BookStorageHelper.COVERS_DIR).listFiles().orEmpty().isEmpty())
    }

    private suspend fun seedBook(
        bookUuid: String = UUID.randomUUID().toString(),
        title: String,
        format: String,
        fileUri: String,
        fileSize: Long,
        fileLastModified: Long,
        chapters: List<String>
    ): Long {
        val dao = database.bookDao()
        val bookId = dao.insertBook(
            BookEntity(
                bookUuid = bookUuid,
                title = title,
                originalFileName = "$title.$format",
                fileUri = fileUri,
                fileSize = fileSize,
                format = format,
                charset = "UTF-8",
                totalChapters = chapters.size,
                fileLastModified = fileLastModified
            )
        )
        dao.insertChapters(
            chapters.mapIndexed { index, chapterTitle ->
                ChapterEntity(
                    bookId = bookId,
                    index = index,
                    title = chapterTitle,
                    startByteOffset = index * 100L,
                    byteLength = 100L,
                    resourcePath = if (format == "epub") "Text/ch$index.xhtml" else "chapter_$index.html",
                    charCount = 50L
                )
            }
        )
        return bookId
    }

    private fun probeCursor(size: Long, lastModified: Long): Cursor {
        return MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
        ).apply {
            addRow(arrayOf<Any>(size, lastModified))
        }
    }

    private fun createSamplePngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return java.io.ByteArrayOutputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun createValidEpubWithCover(
        targetFile: File,
        bookUuid: String,
        title: String,
        coverBytes: ByteArray,
        chapters: List<Pair<String, String>>
    ) {
        ZipOutputStream(FileOutputStream(targetFile)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(
                """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            val manifestItems = buildString {
                append("""<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""")
                append("""<item id="cover-img" href="Images/cover.jpg" media-type="image/jpeg" properties="cover-image"/>""")
                chapters.forEachIndexed { idx, _ ->
                    append("""<item id="ch$idx" href="Text/ch$idx.xhtml" media-type="application/xhtml+xml"/>""")
                }
            }
            val spineItems = buildString {
                chapters.forEachIndexed { idx, _ ->
                    append("""<itemref idref="ch$idx"/>""")
                }
            }

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>$title</dc:title>
                        <dc:identifier id="pub-id">urn:uuid:$bookUuid</dc:identifier>
                        <meta name="cover" content="cover-img"/>
                    </metadata>
                    <manifest>$manifestItems</manifest>
                    <spine toc="ncx">$spineItems</spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            val navPoints = buildString {
                chapters.forEachIndexed { idx, (chTitle, _) ->
                    append(
                        """
                        <navPoint id="p$idx" playOrder="${idx + 1}">
                            <navLabel><text>$chTitle</text></navLabel>
                            <content src="Text/ch$idx.xhtml"/>
                        </navPoint>
                        """.trimIndent()
                    )
                }
            }
            zip.putNextEntry(ZipEntry("toc.ncx"))
            zip.write(
                """
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                    <navMap>$navPoints</navMap>
                </ncx>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Images/cover.jpg"))
            zip.write(coverBytes)
            zip.closeEntry()

            chapters.forEachIndexed { idx, (chTitle, body) ->
                zip.putNextEntry(ZipEntry("Text/ch$idx.xhtml"))
                zip.write(
                    """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head><title>$chTitle</title></head>
                    <body><h1>$chTitle</h1><p>$body</p></body>
                    </html>
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()
            }
        }
    }

    private class ThrowingInputStream(
        private val exceptionFactory: () -> Throwable
    ) : InputStream() {
        override fun read(): Int = throw exceptionFactory()
        override fun read(b: ByteArray, off: Int, len: Int): Int = throw exceptionFactory()
    }

    private class RepeatableByteArrayInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        override fun close() {
            reset()
        }
    }

    class TestDocumentProvider : ContentProvider() {
        companion object {
            const val AUTHORITY = "com.dollchestra.aperire.test.documents"

            @Volatile
            var onOpenFile: ((Uri, String) -> ParcelFileDescriptor?)? = null

            @Volatile
            var onQuery: ((Uri, Array<out String>?) -> Cursor?)? = null

            fun reset() {
                onOpenFile = null
                onQuery = null
            }
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = onQuery?.invoke(uri, projection)

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? =
            onOpenFile?.invoke(uri, mode)

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }
}
