package com.dollchestra.aperire.domain.model.settings

import com.dollchestra.aperire.domain.model.book.BookFormat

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
    }

    @Test
    fun customSettings_preserveSingleFileDirectImport() {
        val settings = BookManagementSettings(singleFileDirectImport = false)
        org.junit.Assert.assertFalse(settings.singleFileDirectImport)
    }
}
