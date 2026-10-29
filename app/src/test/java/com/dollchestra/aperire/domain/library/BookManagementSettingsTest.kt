package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.BookFormat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookManagementSettingsTest {

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val settings = BookManagementSettings()
        assertEquals(emptyList<String>(), settings.scanDirectories)
        assertEquals(emptyList<String>(), settings.excludedDirectories)
        assertEquals(BookFormat.DEFAULT_EXTENSIONS, settings.supportedExtensions)
        assertEquals(0, settings.minFileSizeKb)
        assertTrue(settings.autoScanOnLaunch)
        assertTrue(settings.singleFileDirectImport)
        assertEquals(0L, settings.lastScanTimestamp)
        assertTrue(settings.importGroupByDirectory)
        assertEquals(ImportSortBy.Name, settings.importSortBy)
        assertEquals(ImportSortOrder.Ascending, settings.importSortOrder)
        org.junit.Assert.assertFalse(settings.hideImportedBooks)
    }

    @Test
    fun customSettings_preserveSingleFileDirectImport() {
        val settings = BookManagementSettings(singleFileDirectImport = false)
        org.junit.Assert.assertFalse(settings.singleFileDirectImport)
    }
}
