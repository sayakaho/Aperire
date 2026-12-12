package com.dollchestra.aperire.data.storage

import android.content.Context
import com.dollchestra.aperire.data.extension.repo.ExtensionRepositoryManager
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.remote.transfer.CloudScanCacheStore
import com.dollchestra.aperire.data.repository.UserAvatarRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class StorageInspectorTest {

    private lateinit var context: Context
    private lateinit var storageInspector: StorageInspector

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        storageInspector = StorageInspector(context)
    }

    @Test
    fun queryStorageBreakdown_partitionsFiveCategoriesWithoutBlackHolesAndExcludesCodeCache() = runBlocking {
        val bookFile = File(context.filesDir, "${BookStorageHelper.SANDBOX_BOOKS_DIR}/sample.epub")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(1_200)) }

        val onlineChapterFile = File(context.filesDir, "${OnlineChapterAssetLoader.CHAPTER_CACHE_ROOT}/book-1/ch1.json")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(800)) }
        val onlineImageFile = File(context.filesDir, "${OnlineChapterAssetLoader.IMAGE_CACHE_ROOT}/book-1/img1.webp")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(400)) }

        val coverFile = File(context.filesDir, "${BookStorageHelper.COVERS_DIR}/cover.webp")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(300)) }
        val fontFile = File(context.filesDir, "${ReaderResourceStorage.FONTS_DIR}/custom.ttf")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(2_000)) }
        val cssFile = File(context.filesDir, ReaderResourceStorage.CUSTOM_CSS_FILE_NAME)
            .apply { writeBytes(ByteArray(100)) }
        val avatarFile = File(context.filesDir, "${UserAvatarRepository.AVATARS_DIR}/user.webp")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(200)) }

        val extInstalledFile = File(context.filesDir, "${ExtensionRepositoryManager.EXTENSIONS_ROOT_DIR}/installed/demo.js")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(500)) }
        val futureUnmappedFile = File(context.filesDir, "future_feature/state.bin")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(600)) }

        val tempCacheFile = File(context.cacheDir, "temp.cache")
            .apply { writeBytes(ByteArray(700)) }
        val scanCacheFile = File(context.filesDir, "${CloudScanCacheStore.BASE_DIR_NAME}/directory_buckets.json")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(350)) }
        val codeCacheFile = File(context.codeCacheDir, "art_compiled.odex")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(9_999)) }

        val breakdown = storageInspector.queryStorageBreakdown()

        assertEquals(bookFile.length(), breakdown.bookBytes)
        assertEquals(onlineChapterFile.length() + onlineImageFile.length(), breakdown.onlineCacheBytes)
        assertEquals(
            coverFile.length() + fontFile.length() + cssFile.length() + avatarFile.length(),
            breakdown.resourceBytes,
        )
        assertTrue(breakdown.appDataBytes >= extInstalledFile.length() + futureUnmappedFile.length())
        assertEquals(tempCacheFile.length() + scanCacheFile.length(), breakdown.temporaryCacheBytes)
        assertTrue(codeCacheFile.exists())
        assertEquals(
            breakdown.bookBytes +
                breakdown.onlineCacheBytes +
                breakdown.resourceBytes +
                breakdown.appDataBytes +
                breakdown.temporaryCacheBytes,
            breakdown.totalBytes,
        )
    }

    @Test
    fun cleanOrphanCovers_deletesOrphansAndStaleTempsWhileProtectingActiveAndFreshTemps() = runBlocking {
        val nowMs = 10_000_000L
        val staleThresholdMs = 3_600_000L
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val hashMatched = File(coversDir, "hashlocal00112233.webp").apply { writeText("local") }
        val pathMatched = File(coversDir, "explicit-cover.webp").apply { writeText("explicit") }
        val freshTemp = File(coversDir, "in-flight.webp.tmp").apply {
            writeText("staging")
            setLastModified(nowMs - 60_000L)
        }
        val staleTemp = File(coversDir, "crashed.webp.tmp").apply {
            writeText("abandoned-temp-payload")
            setLastModified(nowMs - staleThresholdMs - 1_000L)
        }
        val hiddenFile = File(coversDir, ".nomedia").apply { writeText("") }
        val orphanCover = File(coversDir, "stale-orphan.webp").apply { writeText("orphan-cover-data") }
        val emptySubDir = File(coversDir, "empty_sub").apply { mkdirs() }
        val expectedFreed = staleTemp.length() + orphanCover.length()

        val result = storageInspector.cleanOrphanCovers(
            activeCoverKeys = setOf("hashlocal00112233"),
            activeCoverFileNames = setOf("covers/explicit-cover.webp"),
            nowMs = nowMs,
            staleTempThresholdMs = staleThresholdMs,
        )

        assertEquals(2, result.deletedCount)
        assertEquals(expectedFreed, result.freedBytes)
        assertTrue(hashMatched.exists())
        assertTrue(pathMatched.exists())
        assertTrue(freshTemp.exists())
        assertTrue(hiddenFile.exists())
        assertFalse(staleTemp.exists())
        assertFalse(orphanCover.exists())
        assertFalse(emptySubDir.exists())
    }

    @Test
    fun clearTemporaryCache_cleansCacheDirAndCloudScanCacheAndInvokesCallback() = runBlocking {
        var scanCacheInvalidated = false
        val inspector = StorageInspector(
            context = context,
            onClearCloudScanCache = { scanCacheInvalidated = true },
        )
        val cacheFile = File(context.cacheDir, "temp.cache").apply { writeText("Temporary data") }
        val scanCacheFile = File(context.filesDir, "${CloudScanCacheStore.BASE_DIR_NAME}/directory_buckets.json")
            .apply { parentFile?.mkdirs(); writeText("""{"buckets":[]}""") }
        val codeCacheFile = File(context.codeCacheDir, "keep.odex")
            .apply { parentFile?.mkdirs(); writeText("keep-art-cache") }
        val expectedBytes = cacheFile.length() + scanCacheFile.length()

        val freed = inspector.clearTemporaryCache()

        assertTrue(scanCacheInvalidated)
        assertEquals(expectedBytes, freed)
        assertFalse(cacheFile.exists())
        assertFalse(scanCacheFile.exists())
        assertTrue(codeCacheFile.exists())
    }

    @Test
    fun clearOnlineReadingCache_cleansOnlyChaptersAndImagesLeavingInstalledExtensionsIntact() = runBlocking {
        val chapterFile = File(context.filesDir, "${OnlineChapterAssetLoader.CHAPTER_CACHE_ROOT}/book-a/c1.json")
            .apply { parentFile?.mkdirs(); writeText("""{"html":"<p>chapter</p>"}""") }
        val imageFile = File(context.filesDir, "${OnlineChapterAssetLoader.IMAGE_CACHE_ROOT}/book-a/p1.webp")
            .apply { parentFile?.mkdirs(); writeBytes(ByteArray(256)) }
        val installedBundle = File(context.filesDir, "${ExtensionRepositoryManager.EXTENSIONS_ROOT_DIR}/installed/source.js")
            .apply { parentFile?.mkdirs(); writeText("console.log('ext');") }
        val expectedFreed = chapterFile.length() + imageFile.length()

        val freed = storageInspector.clearOnlineReadingCache()

        assertEquals(expectedFreed, freed)
        assertFalse(chapterFile.exists())
        assertFalse(imageFile.exists())
        assertTrue(installedBundle.exists())
    }
}
