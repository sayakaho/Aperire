package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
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
        sourceUri: String? = "content://com.android.externalstorage.documents/document/primary%3ABooks%2FSciFi%2FThreeBody_Vol1.epub"
    ): Book = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        originalFileName = originalFileName,
        sourceUri = sourceUri,
        fileUri = "books/uuid-$id.$format",
        fileSize = 1024L,
        format = format,
        charset = "UTF-8",
        totalChapters = 10,
        author = author,
        series = series,
        publisher = publisher,
        subjects = subjects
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
}
