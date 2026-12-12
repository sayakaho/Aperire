package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryAutoRuleTest {

    private fun sampleBook(
        id: Long = 1L,
        title: String = "三体",
        author: String? = "刘慈欣",
        series: String? = "地球往事",
        publisher: String? = "重庆出版社",
        subjects: String? = "科幻, 硬科幻，雨果奖",
        format: String = BookFormat.EPUB.extension,
        originalFileName: String = "ThreeBody_Vol1.epub",
        sourceUri: String? = "content://com.android.externalstorage.documents/document/primary%3ABooks%2FSciFi%2FThreeBody_Vol1.epub",
        localFileUri: String? = "books/uuid-$id.$format"
    ): Book = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        totalChapters = 10,
        author = author,
        series = series,
        publisher = publisher,
        subjects = subjects,
        source = BookSource(
            bookId = id,
            originType = BookSourceOrigin.inferFromUri(sourceUri),
            originUri = sourceUri,
            localFileUri = localFileUri,
            originalFileName = originalFileName,
            fileSize = 1024L,
            format = format,
            charset = "UTF-8"
        )
    )

    @Test
    fun `matches author contains equals and excludes case-insensitively`() {
        val book = sampleBook(author = "Haruki Murakami")

        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.CONTAINS, "murakami")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.EQUALS, "haruki murakami")
                .matches(book)
        )
        assertFalse(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.NOT_CONTAINS, "Haruki")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.NOT_CONTAINS, "Asimov")
                .matches(book)
        )
    }

    @Test
    fun `matches multi-delimiter subject tags accurately`() {
        val book = sampleBook(subjects = "科幻, 硬科幻，雨果奖;Classic/Space Opera")

        assertEquals(
            listOf("科幻", "硬科幻", "雨果奖", "Classic", "Space Opera"),
            parseBookSubjects(book.subjects)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.EQUALS, "硬科幻")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.CONTAINS, "space")
                .matches(book)
        )
        assertFalse(
            CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.EQUALS, "科幻, 硬科幻")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.NOT_CONTAINS, "推理")
                .matches(book)
        )
    }

    @Test
    fun `matches title series publisher format and source path`() {
        val book = sampleBook()

        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Title, CategoryRuleOperator.CONTAINS, "三体")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Series, CategoryRuleOperator.EQUALS, "地球往事")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Publisher, CategoryRuleOperator.CONTAINS, "重庆")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Format, CategoryRuleOperator.EQUALS, "EPUB")
                .matches(book)
        )
        assertFalse(
            CategoryRuleCondition(CategoryRuleField.Format, CategoryRuleOperator.EQUALS, "TXT")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.SourcePath, CategoryRuleOperator.EQUALS, "SciFi")
                .matches(book)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.SourcePath, CategoryRuleOperator.CONTAINS, "Vol1")
                .matches(book)
        )
    }

    @Test
    fun `matches regex and guards invalid patterns`() {
        val book = sampleBook(title = "Re:Zero Vol.12")
        val validRegex = CategoryRuleCondition(CategoryRuleField.Title, CategoryRuleOperator.REGEX, "vol\\.\\d+")
        val invalidRegex = CategoryRuleCondition(CategoryRuleField.Title, CategoryRuleOperator.REGEX, "[unclosed")

        assertFalse(validRegex.isRegexInvalid())
        assertTrue(validRegex.matches(book))
        assertTrue(invalidRegex.isRegexInvalid())
        assertFalse(invalidRegex.matches(book))
    }

    @Test
    fun `evaluates ALL and ANY match modes and disabled state`() {
        val book = sampleBook(author = "刘慈欣", subjects = "科幻", format = "epub")
        val condAuthor = CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.CONTAINS, "刘慈欣")
        val condTxt = CategoryRuleCondition(CategoryRuleField.Format, CategoryRuleOperator.EQUALS, "txt")

        assertFalse(
            CategoryAutoRule(
                enabled = true,
                matchMode = CategoryRuleMatchMode.ALL,
                conditions = listOf(condAuthor, condTxt)
            ).matches(book)
        )
        assertTrue(
            CategoryAutoRule(
                enabled = true,
                matchMode = CategoryRuleMatchMode.ANY,
                conditions = listOf(condAuthor, condTxt)
            ).matches(book)
        )
        assertFalse(
            CategoryAutoRule(
                enabled = false,
                matchMode = CategoryRuleMatchMode.ANY,
                conditions = listOf(condAuthor)
            ).matches(book)
        )
    }

    @Test
    fun `normalizes blank conditions to null and clamps format operator`() {
        val emptyRule = CategoryAutoRule(
            enabled = true,
            conditions = listOf(CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.CONTAINS, "   "))
        )
        assertNull(emptyRule.normalized())

        val formatRule = CategoryAutoRule(
            enabled = true,
            conditions = listOf(CategoryRuleCondition(CategoryRuleField.Format, CategoryRuleOperator.CONTAINS, " EPUB "))
        ).normalized()

        assertEquals(CategoryRuleOperator.EQUALS, formatRule?.conditions?.single()?.operator)
        assertEquals("epub", formatRule?.conditions?.single()?.value)
    }

    @Test
    fun `extracts frequency-ranked suggestions from bookshelf books`() {
        val books = listOf(
            sampleBook(id = 1, author = "东野圭吾", subjects = "推理, 悬疑"),
            sampleBook(id = 2, author = "东野圭吾", subjects = "推理"),
            sampleBook(id = 3, author = "刘慈欣", subjects = "科幻")
        )

        val suggestions = CategoryRuleSuggestions.fromBooks(books)
        assertEquals(listOf("东野圭吾", "刘慈欣"), suggestions.authors)
        assertEquals("推理", suggestions.subjects.first())
        assertTrue(suggestions.subjects.containsAll(listOf("推理", "悬疑", "科幻")))
    }

    @Test
    fun `matches dynamic reading status with equals not-equals and compound rules`() {
        val unreadBook = sampleBook(id = 1L, subjects = "轻小说")
        val readingBook = sampleBook(id = 2L, subjects = "轻小说")
        val finishedBook = sampleBook(id = 3L, subjects = "轻小说")
        val readingProgress = ReadingProgress(
            bookId = 2L,
            resumeChapterIndex = 2,
            resumeCharOffset = 120,
            resumeProgressPercent = 0.35f,
            readProgressPercent = 0.35f
        )
        val finishedProgress = ReadingProgress(
            bookId = 3L,
            resumeChapterIndex = 9,
            resumeCharOffset = 500,
            resumeProgressPercent = 1.0f,
            readProgressPercent = 1.0f
        )

        val readingRule = CategoryAutoRule(
            conditions = listOf(
                CategoryRuleCondition(CategoryRuleField.ReadingStatus, CategoryRuleOperator.EQUALS, "reading")
            )
        )
        assertFalse(readingRule.matches(unreadBook, progress = null))
        assertTrue(readingRule.matches(readingBook, progress = readingProgress))
        assertFalse(readingRule.matches(finishedBook, progress = finishedProgress))

        val backlogRule = CategoryAutoRule(
            matchMode = CategoryRuleMatchMode.ALL,
            conditions = listOf(
                CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.CONTAINS, "轻小说"),
                CategoryRuleCondition(CategoryRuleField.ReadingStatus, CategoryRuleOperator.NOT_EQUALS, "finished")
            )
        )
        assertTrue(backlogRule.matches(unreadBook, progress = null))
        assertTrue(backlogRule.matches(readingBook, progress = readingProgress))
        assertFalse(backlogRule.matches(finishedBook, progress = finishedProgress))
    }

    @Test
    fun `matches ImportOrigin field with equals and not-equals`() {
        val localBook = sampleBook(id = 1L, title = "Local", sourceUri = "content://books/local.epub")
        val webDavBook = sampleBook(id = 2L, title = "WebDAV", sourceUri = "webdav://books/a.epub")
        val driveBook = sampleBook(id = 3L, title = "Drive", sourceUri = "gdrive://file-99")

        val driveOnlyRule = CategoryAutoRule(
            conditions = listOf(
                CategoryRuleCondition(CategoryRuleField.ImportOrigin, CategoryRuleOperator.EQUALS, "google_drive")
            )
        )
        assertFalse(driveOnlyRule.matches(localBook, progress = null))
        assertFalse(driveOnlyRule.matches(webDavBook, progress = null))
        assertTrue(driveOnlyRule.matches(driveBook, progress = null))

        val cloudRule = CategoryAutoRule(
            conditions = listOf(
                CategoryRuleCondition(CategoryRuleField.ImportOrigin, CategoryRuleOperator.NOT_EQUALS, "local")
            )
        )
        assertFalse(cloudRule.matches(localBook, progress = null))
        assertTrue(cloudRule.matches(webDavBook, progress = null))
        assertTrue(cloudRule.matches(driveBook, progress = null))
    }

    @Test
    fun `resolveEffectiveCategoryBookMap unions manual bindings with live rules and drops non-matching dynamic books`() {
        val book1 = sampleBook(id = 1L, title = "Book 1")
        val book2 = sampleBook(id = 2L, title = "Book 2")
        val book3 = sampleBook(id = 3L, title = "Book 3")
        val books = listOf(book1, book2, book3)
        val readingCategory = Category(
            id = 10L,
            name = "在读",
            autoRule = CategoryAutoRule(
                conditions = listOf(
                    CategoryRuleCondition(CategoryRuleField.ReadingStatus, CategoryRuleOperator.EQUALS, "reading")
                )
            )
        )
        val manualMap = mapOf(10L to setOf(1L))

        val beforeFinish = resolveEffectiveCategoryBookMap(
            books = books,
            categories = listOf(readingCategory),
            manualCategoryBookMap = manualMap,
            readingStatusByBookId = mapOf(
                1L to BookshelfReadingStatusFilter.Unread,
                2L to BookshelfReadingStatusFilter.Reading,
                3L to BookshelfReadingStatusFilter.Finished
            )
        )
        assertEquals(setOf(1L, 2L), beforeFinish[10L])

        // book2 读完后自动移出「在读」，手动归类的 book1 保持保留
        val afterFinish = resolveEffectiveCategoryBookMap(
            books = books,
            categories = listOf(readingCategory),
            manualCategoryBookMap = manualMap,
            readingStatusByBookId = mapOf(
                1L to BookshelfReadingStatusFilter.Unread,
                2L to BookshelfReadingStatusFilter.Finished,
                3L to BookshelfReadingStatusFilter.Finished
            )
        )
        assertEquals(setOf(1L), afterFinish[10L])
    }

    @Test
    fun `matches CJK simplified traditional variants across text fields`() {
        val traditionalBook = sampleBook(
            title = "龍族",
            author = "川原礫",
            series = "刀劍神域",
            subjects = "輕小說, 冒險",
            publisher = "台灣角川"
        )

        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Title, CategoryRuleOperator.CONTAINS, "龙族")
                .matches(traditionalBook)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.EQUALS, "川原砾")
                .matches(traditionalBook)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Series, CategoryRuleOperator.EQUALS, "刀剑神域")
                .matches(traditionalBook)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.CONTAINS, "轻小说")
                .matches(traditionalBook)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Publisher, CategoryRuleOperator.CONTAINS, "台湾")
                .matches(traditionalBook)
        )
    }

    @Test
    fun `matches author and series bidirectionally with group alias rules`() {
        val aliasIndex = GroupAliasIndex.build(
            rules = listOf(
                GroupAliasRule(
                    id = "author-kawahara",
                    scope = GroupAliasScope.Author,
                    canonicalName = "川原砾",
                    aliases = listOf("Kawahara Reki", "川原礫")
                ),
                GroupAliasRule(
                    id = "series-sao",
                    scope = GroupAliasScope.Series,
                    canonicalName = "刀剑神域",
                    aliases = listOf("Sword Art Online", "SAO")
                )
            )
        )
        val englishMetaBook = sampleBook(
            id = 1L,
            author = "Kawahara Reki",
            series = "Sword Art Online"
        )
        val roleSuffixedAuthorBook = sampleBook(
            id = 2L,
            author = "川原礫（著）",
            series = "SAO"
        )

        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.EQUALS, "川原砾")
                .matches(englishMetaBook, aliasIndex = aliasIndex)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.CONTAINS, "川原")
                .matches(englishMetaBook, aliasIndex = aliasIndex)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.EQUALS, "Kawahara Reki")
                .matches(roleSuffixedAuthorBook, aliasIndex = aliasIndex)
        )
        assertFalse(
            CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.NOT_CONTAINS, "川原砾")
                .matches(englishMetaBook, aliasIndex = aliasIndex)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Series, CategoryRuleOperator.EQUALS, "刀剑神域")
                .matches(englishMetaBook, aliasIndex = aliasIndex)
        )
        assertTrue(
            CategoryRuleCondition(CategoryRuleField.Series, CategoryRuleOperator.EQUALS, "刀剑神域")
                .matches(roleSuffixedAuthorBook, aliasIndex = aliasIndex)
        )

        val suggestions = CategoryRuleSuggestions.fromBooks(
            books = listOf(englishMetaBook, roleSuffixedAuthorBook),
            aliasIndex = aliasIndex
        )
        assertEquals(listOf("川原砾"), suggestions.authors)
        assertEquals(listOf("刀剑神域"), suggestions.series)
    }

    @Test
    fun `evaluates uncategorized auto-rule in second pass without cyclic feedback`() {
        val manualBook = sampleBook(id = 1L, title = "手动书", subjects = "文学", format = "epub")
        val ruleMatchedBook = sampleBook(id = 2L, title = "科幻书", subjects = "科幻", format = "epub")
        val uncategorizedEpub = sampleBook(id = 3L, title = "未整理EPUB", subjects = "随笔", format = "epub")
        val uncategorizedTxt = sampleBook(id = 4L, title = "未整理TXT", subjects = "随笔", format = "txt")
        val books = listOf(manualBook, ruleMatchedBook, uncategorizedEpub, uncategorizedTxt)

        val manualCat = Category(id = 10L, name = "收藏")
        val sciFiCat = Category(
            id = 11L,
            name = "科幻",
            autoRule = CategoryAutoRule(
                conditions = listOf(
                    CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.CONTAINS, "科幻")
                )
            )
        )
        val uncategorizedCat = Category(
            id = 12L,
            name = "未分类",
            autoRule = CategoryAutoRule(
                conditions = listOf(
                    CategoryRuleCondition(
                        CategoryRuleField.CategoryStatus,
                        CategoryRuleOperator.EQUALS,
                        CategoryMembershipFilter.Uncategorized.ruleValue
                    )
                )
            )
        )
        val uncategorizedEpubCat = Category(
            id = 13L,
            name = "未分类EPUB",
            autoRule = CategoryAutoRule(
                matchMode = CategoryRuleMatchMode.ALL,
                conditions = listOf(
                    CategoryRuleCondition(
                        CategoryRuleField.CategoryStatus,
                        CategoryRuleOperator.EQUALS,
                        CategoryMembershipFilter.Uncategorized.ruleValue
                    ),
                    CategoryRuleCondition(CategoryRuleField.Format, CategoryRuleOperator.EQUALS, "epub")
                )
            )
        )

        val effective = resolveEffectiveCategoryBookMap(
            books = books,
            categories = listOf(manualCat, sciFiCat, uncategorizedCat, uncategorizedEpubCat),
            manualCategoryBookMap = mapOf(10L to setOf(1L))
        )

        assertEquals(setOf(1L), effective[10L])
        assertEquals(setOf(2L), effective[11L])
        assertEquals(setOf(3L, 4L), effective[12L])
        assertEquals(setOf(3L), effective[13L])
    }

    @Test
    fun `matches multi-select enum values for format origin and reading status`() {
        val epubLocal = sampleBook(id = 1L, format = "epub", sourceUri = "content://books/a.epub")
        val azw3Drive = sampleBook(id = 2L, format = "azw3", sourceUri = "gdrive://file-1")
        val txtWebDav = sampleBook(id = 3L, format = "txt", sourceUri = "webdav://books/c.txt")

        val formatEquals = CategoryRuleCondition(
            CategoryRuleField.Format,
            CategoryRuleOperator.EQUALS,
            "EPUB, azw3, epub"
        ).normalized()!!
        assertEquals("epub,azw3", formatEquals.value)
        assertTrue(formatEquals.matches(epubLocal))
        assertTrue(formatEquals.matches(azw3Drive))
        assertFalse(formatEquals.matches(txtWebDav))

        val formatNotEquals = CategoryRuleCondition(
            CategoryRuleField.Format,
            CategoryRuleOperator.NOT_EQUALS,
            "txt,mobi"
        ).normalized()!!
        assertEquals(CategoryRuleOperator.NOT_EQUALS, formatNotEquals.operator)
        assertTrue(formatNotEquals.matches(epubLocal))
        assertTrue(formatNotEquals.matches(azw3Drive))
        assertFalse(formatNotEquals.matches(txtWebDav))

        val cloudOrigins = CategoryRuleCondition(
            CategoryRuleField.ImportOrigin,
            CategoryRuleOperator.EQUALS,
            "google_drive,webdav"
        ).normalized()!!
        assertFalse(cloudOrigins.matches(epubLocal))
        assertTrue(cloudOrigins.matches(azw3Drive))
        assertTrue(cloudOrigins.matches(txtWebDav))

        val activeReading = CategoryRuleCondition(
            CategoryRuleField.ReadingStatus,
            CategoryRuleOperator.EQUALS,
            "unread,reading"
        ).normalized()!!
        assertTrue(activeReading.matches(epubLocal, readingStatus = BookshelfReadingStatusFilter.Unread))
        assertTrue(activeReading.matches(epubLocal, readingStatus = BookshelfReadingStatusFilter.Reading))
        assertFalse(activeReading.matches(epubLocal, readingStatus = BookshelfReadingStatusFilter.Finished))
    }

    @Test
    fun `matches IS_EMPTY and IS_NOT_EMPTY without requiring value`() {
        val completeBook = sampleBook(
            author = "刘慈欣",
            subjects = "科幻",
            series = "地球往事",
            publisher = "重庆出版社"
        )
        val bareBook = sampleBook(
            author = "   ",
            subjects = " , ; ",
            series = null,
            publisher = "",
            originalFileName = "",
            sourceUri = null,
            localFileUri = null
        )

        val emptyAuthor = CategoryRuleCondition(CategoryRuleField.Author, CategoryRuleOperator.IS_EMPTY, "ignored")
        assertTrue(emptyAuthor.isEffective)
        assertEquals("", emptyAuthor.normalized()?.value)
        assertFalse(emptyAuthor.matches(completeBook))
        assertTrue(emptyAuthor.matches(bareBook))

        val hasSubjects = CategoryRuleCondition(CategoryRuleField.Subject, CategoryRuleOperator.IS_NOT_EMPTY)
        assertTrue(hasSubjects.isEffective)
        assertTrue(hasSubjects.matches(completeBook))
        assertFalse(hasSubjects.matches(bareBook))

        val emptySeries = CategoryRuleCondition(CategoryRuleField.Series, CategoryRuleOperator.IS_EMPTY)
        assertFalse(emptySeries.matches(completeBook))
        assertTrue(emptySeries.matches(bareBook))

        val emptySourcePath = CategoryRuleCondition(CategoryRuleField.SourcePath, CategoryRuleOperator.IS_EMPTY)
        assertFalse(emptySourcePath.matches(completeBook))
        assertTrue(emptySourcePath.matches(bareBook))
    }

    @Test
    fun `compiled rule preserves paused enabled=false state without matching books`() {
        val pausedRule = CategoryAutoRule(
            enabled = false,
            matchMode = CategoryRuleMatchMode.ALL,
            conditions = listOf(
                CategoryRuleCondition(CategoryRuleField.Title, CategoryRuleOperator.REGEX, "vol\\.\\d+")
            )
        )
        val normalized = pausedRule.normalized()!!
        assertFalse(normalized.enabled)
        assertEquals(1, normalized.conditions.size)
        assertFalse(normalized.isActive)

        val compiledPaused = normalized.compile()
        assertFalse(compiledPaused.isActive)
        assertFalse(compiledPaused.matches(sampleBook(title = "Re:Zero Vol.12")))

        val compiledActive = normalized.copy(enabled = true).compile()
        assertTrue(compiledActive.isActive)
        assertTrue(compiledActive.matches(sampleBook(title = "Re:Zero Vol.12")))
        assertFalse(compiledActive.matches(sampleBook(title = "三体")))
    }
}
