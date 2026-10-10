package com.dollchestra.aperire.data.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookScannerTest {

    @Test
    fun testExtractDocumentIdFromTreeUri() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3ABooks%2FExcluded"
        val docId = BookScanner.extractDocumentId(uri)
        assertEquals("primary:Books/Excluded", docId)
    }

    @Test
    fun testExtractDocumentIdFromDocumentInTreeUri() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FExcluded%2Fbook.epub"
        val docId = BookScanner.extractDocumentId(uri)
        assertEquals("primary:Books/Excluded/book.epub", docId)
    }

    @Test
    fun testExtractDocumentIdFromPlainDocumentUri() {
        val uri = "content://com.android.externalstorage.documents/document/primary%3ADownload%2Ffolder"
        val docId = BookScanner.extractDocumentId(uri)
        assertEquals("primary:Download/folder", docId)
    }

    @Test
    fun testExtractDocumentIdPreservesPlusSign() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3AC%2B%2B%20Books"
        val docId = BookScanner.extractDocumentId(uri)
        assertEquals("primary:C++ Books", docId)
    }

    @Test
    fun testExtractDocumentIdFallbackPlainString() {
        val raw = "primary:Books/Folder/"
        val docId = BookScanner.extractDocumentId(raw)
        assertEquals("primary:Books/Folder", docId)
    }

    @Test
    fun testIsExcludedExactMatch() {
        val excludedSet = setOf("primary:Books/Excluded")
        assertTrue(BookScanner.isExcluded("primary:Books/Excluded", excludedSet))
    }

    @Test
    fun testIsExcludedSubfolderAndDescendantFiles() {
        val excludedSet = setOf("primary:Books/Excluded")
        assertTrue(BookScanner.isExcluded("primary:Books/Excluded/Subfolder", excludedSet))
        assertTrue(BookScanner.isExcluded("primary:Books/Excluded/Subfolder/Deep/book.txt", excludedSet))
        assertTrue(BookScanner.isExcluded("primary:Books/Excluded/single_book.epub", excludedSet))
    }

    @Test
    fun testIsExcludedDoesNotMatchSimilarPrefix() {
        val excludedSet = setOf("primary:Books/Excluded")
        // "ExcludedOther" is NOT inside "Excluded" folder
        assertFalse(BookScanner.isExcluded("primary:Books/ExcludedOther", excludedSet))
        assertFalse(BookScanner.isExcluded("primary:Books/ExcludedOther/book.txt", excludedSet))
        assertFalse(BookScanner.isExcluded("primary:Books/OtherFolder", excludedSet))
    }

    @Test
    fun testIsExcludedCaseInsensitive() {
        val excludedSet = setOf("primary:Books/Excluded")
        assertTrue(BookScanner.isExcluded("primary:books/excluded/subfolder", excludedSet))
        assertTrue(BookScanner.isExcluded("PRIMARY:BOOKS/EXCLUDED", excludedSet))
    }

    @Test
    fun testIsExcludedHandlesPercentEncodingInDocId() {
        val excludedSet = setOf("primary:Books/My Novels")
        assertTrue(BookScanner.isExcluded("primary:Books/My%20Novels/sub", excludedSet))
        assertTrue(BookScanner.isExcluded("primary:Books/My Novels/sub", excludedSet))
    }

    @Test
    fun testIsExcludedEmptySet() {
        assertFalse(BookScanner.isExcluded("primary:Books/Any", emptySet()))
    }
}
