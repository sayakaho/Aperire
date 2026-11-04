package com.dollchestra.aperire.data.preferences

import android.content.Context
import org.robolectric.RuntimeEnvironment
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferenceStoresTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun appearanceStore_roundTripAndColdBootMirror() = runBlocking {
        val store = AppearanceSettingsStore(context)
        val target = AppearanceSettings(
            darkMode = DarkModePreference.Dark,
            amoledDark = true,
            seedColorHex = "#6200EE",
            paletteStyle = PaletteStylePreference.Vibrant,
            specVersion = ColorSpecVersion.Spec2021
        )

        store.updateSettings(target)

        val flowValue = store.settingsFlow.first()
        assertEquals(target, flowValue)

        val syncValue = AppearanceSettingsStore.getInitialSettingsSync(context)
        assertEquals(target, syncValue)
    }

    @Test
    fun bookManagementStore_directoryManipulation() = runBlocking {
        val store = BookManagementSettingsStore(context)
        val testDir = "content://com.android.externalstorage.documents/tree/primary%3ANovels"

        store.addScanDirectory(testDir)
        var settings = store.settingsFlow.first()
        assertTrue(settings.scanDirectories.contains(testDir))

        store.addScanDirectory(testDir)
        settings = store.settingsFlow.first()
        assertEquals(1, settings.scanDirectories.count { it == testDir })

        store.removeScanDirectory(testDir)
        settings = store.settingsFlow.first()
        assertFalse(settings.scanDirectories.contains(testDir))
    }

    @Test
    fun bookshelfStore_categoryLifecycle() = runBlocking {
        val store = BookshelfSettingsStore(context)

        store.addCategory("科幻")
        var categories = store.customCategoriesFlow.first().map { it.name }
        assertTrue(categories.contains("科幻"))
        assertEquals(BookshelfCategory.Custom("科幻"), store.selectedCategoryFlow.first())

        store.renameCategory("科幻", "硬核科幻")
        categories = store.customCategoriesFlow.first().map { it.name }
        assertTrue(categories.contains("硬核科幻"))
        assertFalse(categories.contains("科幻"))
        assertEquals(BookshelfCategory.Custom("硬核科幻"), store.selectedCategoryFlow.first())

        store.deleteCategory("硬核科幻")
        categories = store.customCategoriesFlow.first().map { it.name }
        assertFalse(categories.contains("硬核科幻"))
        assertEquals(BookshelfCategory.All, store.selectedCategoryFlow.first())
    }

    @Test
    fun syncSettingsStore_fullUpdate() = runBlocking {
        val store = SyncSettingsStore(context)
        val initial = store.settingsFlow.first()
        assertTrue(initial.syncReadingProgress)

        val updated = SyncSettings(
            syncReadingProgress = false,
            syncAnnotations = false,
            syncCategories = true,
            syncHistory = false,
            syncSettings = true,
            syncBookFiles = true,
            syncBookFilesWifiOnly = false
        )
        store.updateSettings(updated)

        val result = store.settingsFlow.first()
        assertEquals(updated, result)
    }

    @Test
    fun webDavConfigStore_roundTripAndClear() = runBlocking {
        val store = WebDavConfigStore(context)
        val config = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "sayaka",
            password = "",
            rootDirectory = "/CustomAperire"
        )

        store.updateConfig(config)
        store.recordUpload(99999L)
        val result = store.configFlow.first()
        assertEquals(config.serverUrl, result.serverUrl)
        assertEquals(config.username, result.username)
        assertEquals(config.rootDirectory, result.rootDirectory)
        assertEquals(99999L, store.lastUploadTimeFlow.first())

        store.clearConfig()
        val cleared = store.configFlow.first()
        assertEquals("", cleared.serverUrl)
        assertEquals("", cleared.username)
        assertEquals(WebDavConfig().rootDirectory, cleared.rootDirectory)
        assertEquals(0L, store.lastUploadTimeFlow.first())
    }

    @Test
    fun readingSettingsStore_isolatedMarginAndTapGrid() = runBlocking {
        val store = ReadingSettingsStore(context)
        val initial = store.settingsFlow.first()
        val default = com.dollchestra.aperire.domain.reader.ReadingSettings.DEFAULT

        assertEquals(default.pagePaddingTopDp, initial.pagePaddingTopDp, 0.01f)
        assertEquals(default.pagePaddingBottomDp, initial.pagePaddingBottomDp, 0.01f)

        store.updatePageMargins(36f, default.pagePaddingBottomDp, default.pagePaddingLeftDp, default.pagePaddingRightDp)
        val afterTop = store.settingsFlow.first()
        assertEquals(36f, afterTop.pagePaddingTopDp, 0.01f)
        assertEquals(default.pagePaddingBottomDp, afterTop.pagePaddingBottomDp, 0.01f)

        val updatedActions = default.customTapGridActions.toMutableList().also {
            it[4] = com.dollchestra.aperire.domain.reader.ReaderTapAction.NextPage
        }
        store.updateCustomTapGrid(default.customTapGridX1, default.customTapGridX2, default.customTapGridY1, default.customTapGridY2, updatedActions)
        val afterCell = store.settingsFlow.first()
        assertEquals(com.dollchestra.aperire.domain.reader.ReaderTapAction.NextPage, afterCell.customTapGridActions[4])

        store.resetStatusBarSettings()
        val afterReset = store.settingsFlow.first()
        assertEquals(default.statusBarFontSizeSp, afterReset.statusBarFontSizeSp, 0.01f)
        assertEquals(default.headerLeftComponent, afterReset.headerLeftComponent)
    }
}
