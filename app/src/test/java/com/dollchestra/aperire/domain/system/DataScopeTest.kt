package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataScopeTest {

    @Test
    fun testDataScopeOptionsSelectionStates() {
        val all = DataScopeOptions.ALL
        assertTrue(all.isAllSelected)
        assertTrue(all.hasAnySelected)
        assertEquals(5, all.selectedCount)

        val none = DataScopeOptions.NONE
        assertFalse(none.isAllSelected)
        assertFalse(none.hasAnySelected)
        assertEquals(0, none.selectedCount)

        val partial = DataScopeOptions(
            readingProgress = true,
            annotations = false,
            categories = true,
            readingHistory = false,
            settings = false
        )
        assertFalse(partial.isAllSelected)
        assertTrue(partial.hasAnySelected)
        assertEquals(2, partial.selectedCount)
    }

    @Test
    fun testSyncSettingsConversion() {
        val syncSettings = SyncSettings(
            syncReadingProgress = true,
            syncAnnotations = false,
            syncCategories = true,
            syncHistory = false,
            syncSettings = true,
            syncBookFiles = true,
            syncBookFilesWifiOnly = false
        )

        val scope = syncSettings.toDataScopeOptions()
        assertTrue(scope.readingProgress)
        assertFalse(scope.annotations)
        assertTrue(scope.categories)
        assertFalse(scope.readingHistory)
        assertTrue(scope.settings)

        val modifiedScope = scope.copy(annotations = true, settings = false)
        val updatedSync = syncSettings.copyFromDataScope(modifiedScope)

        assertTrue(updatedSync.syncReadingProgress)
        assertTrue(updatedSync.syncAnnotations)
        assertTrue(updatedSync.syncCategories)
        assertFalse(updatedSync.syncHistory)
        assertFalse(updatedSync.syncSettings)
        assertTrue(updatedSync.syncBookFiles)
        assertFalse(updatedSync.syncBookFilesWifiOnly)
    }

    @Test
    fun testStorageBreakdownTotal() {
        val breakdown = StorageBreakdown(
            bookBytes = 100L,
            coverBytes = 50L,
            databaseBytes = 25L,
            cacheBytes = 10L
        )
        assertEquals(185L, breakdown.totalBytes)
    }
}
