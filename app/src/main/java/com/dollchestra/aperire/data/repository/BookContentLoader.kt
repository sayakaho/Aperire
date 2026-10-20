package com.dollchestra.aperire.data.repository

import android.content.Context
import android.graphics.Bitmap
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.parser.BookParserRegistry
import com.dollchestra.aperire.data.parser.EpubParser
import com.dollchestra.aperire.data.parser.epub.CoverBitmapDecoder
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.domain.model.ReaderBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.File

/**
 * 章节正文、摘要与封面等多媒体的读取入口。
 */
class BookContentLoader(private val context: Context) {

    private val bookDao = AppDatabase.getInstance(context).bookDao()

    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(Dispatchers.IO) {
        val book = bookDao.getBookById(bookId) ?: return@withContext null
        if (book.coverPath == "") return@withContext null

        val targetRelative = if (!book.coverPath.isNullOrEmpty()) {
            book.coverPath
        } else {
            "covers/${book.bookUuid}.jpg"
        }
        val coverFile = File(context.filesDir, targetRelative)
        if (coverFile.exists() && coverFile.length() > 0) return@withContext coverFile

        if (book.format.equals("epub", ignoreCase = true)) {
            coverFile.parentFile?.mkdirs()
            EpubArchive.open(context, book.fileUri).use { archive ->
                val success = EpubParser.extractCover(archive, coverFile)
                if (success && coverFile.exists() && coverFile.length() > 0) {
                    if (book.coverPath != targetRelative) {
                        bookDao.updateCoverPath(book.id, targetRelative)
                    }
                    return@withContext coverFile
                } else {
                    if (book.coverPath == null) {
                        bookDao.updateCoverPath(book.id, "")
                    }
                }
            }
        }
        null
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = getOrExtractCoverFile(bookId) ?: return@withContext null
            CoverBitmapDecoder.decodeSampled(file, reqWidth, reqHeight)
        }

    suspend fun loadChapterBlocks(bookId: Long, chapterIndex: Int): List<ReaderBlock> =
        withContext(Dispatchers.IO) {
            val book = bookDao.getBookById(bookId) ?: error("Book $bookId not found")
            val chapter = bookDao.getChapter(bookId, chapterIndex)
                ?: error("Chapter $chapterIndex for book $bookId not found")

            val parser = BookParserRegistry.getParser(book.format)
            parser.loadChapterBlocks(context, book.toDomain(), chapter.toDomain())
        }

    suspend fun getChapterSnippet(bookId: Long, chapterIndex: Int, maxLength: Int = 50): String =
        withContext(Dispatchers.IO) {
            val book = bookDao.getBookById(bookId) ?: return@withContext ""
            val chapter = bookDao.getChapter(bookId, chapterIndex)?.toDomain() ?: return@withContext ""

            if (book.format.equals("epub", ignoreCase = true)) {
                val paths = chapter.resourcePaths.ifEmpty {
                    listOfNotNull(chapter.primaryResourcePath ?: chapter.resourcePath)
                }
                if (paths.isEmpty()) return@withContext ""
                EpubArchive.open(context, book.fileUri).use { archive ->
                    for (path in paths) {
                        val entryName = path.substringBefore('#')
                        if (!archive.hasEntry(entryName)) continue
                        val html = archive.readText(entryName)
                        val text = Jsoup.parse(html).body()?.text() ?: ""
                        val cleanText = text.trim()
                        if (cleanText.isNotEmpty()) {
                            return@withContext cleanText.take(maxLength)
                        }
                    }
                }
                ""
            } else {
                val blocks = loadChapterBlocks(bookId, chapterIndex)
                blocks.filterIsInstance<ReaderBlock.Text>().firstOrNull()?.content?.take(maxLength)?.toString() ?: ""
            }
        }
}
