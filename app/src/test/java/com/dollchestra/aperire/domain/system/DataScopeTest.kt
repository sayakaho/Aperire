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
        assertEquals(6, all.selectedCount)

        val none = DataScopeOptions.NONE
        assertFalse(none.isAllSelected)
        assertFalse(none.hasAnySelected)
        assertEquals(0, none.selectedCount)

        val partial = DataScopeOptions(
            readingProgress = true,
            annotations = false,
            categories = true,
            readingHistory = false,
            includeCovers = false,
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
            syncCovers = true,
            syncSettings = true
        )

        val scope = syncSettings.toDataScopeOptions()
        assertTrue(scope.readingProgress)
        assertFalse(scope.annotations)
        assertTrue(scope.categories)
        assertFalse(scope.readingHistory)
        assertTrue(scope.includeCovers)
        assertTrue(scope.settings)

        val modifiedScope = scope.copy(annotations = true, includeCovers = false, settings = false)
        val updatedSync = syncSettings.copyFromDataScope(modifiedScope)

        assertTrue(updatedSync.syncReadingProgress)
        assertTrue(updatedSync.syncAnnotations)
        assertTrue(updatedSync.syncCategories)
        assertFalse(updatedSync.syncHistory)
        assertFalse(updatedSync.syncCovers)
        assertFalse(updatedSync.syncSettings)
    }

    @Test
    fun testStorageBreakdownTotal() {
        val breakdown = StorageBreakdown(
            bookBytes = 100L,
            onlineCacheBytes = 60L,
            resourceBytes = 50L,
            appDataBytes = 25L,
            temporaryCacheBytes = 10L
        )
        assertEquals(245L, breakdown.totalBytes)
    }
}
