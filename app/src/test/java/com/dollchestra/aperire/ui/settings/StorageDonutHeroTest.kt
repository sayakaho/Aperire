package com.dollchestra.aperire.ui.settings

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class StorageDonutHeroTest {

    @Test
    fun testSampleStorageCategoriesTotalAndPercentages() {
        val categories = SAMPLE_STORAGE_BREAKDOWN.toThemedStorageCategories(lightColorScheme())
        assertEquals(4, categories.size)

        val totalBytes = categories.sumOf { it.bytes }
        val totalMb = (totalBytes / BYTES_PER_MIB).toInt()

        assertEquals(436, totalMb)

        val percentages = categories.map {
            ((it.bytes.toFloat() / totalBytes) * 100f).roundToInt()
        }
        assertEquals(listOf(46, 28, 16, 10), percentages)
        assertEquals(100, percentages.sum())

        val ids = categories.map { it.id }
        assertEquals(listOf("books", "covers", "records", "app_data"), ids)

        categories.forEach {
            assertTrue(it.nameRes != 0)
            assertNotEquals(Color.Unspecified, it.color)
            assertNotEquals(Color.Unspecified, it.onColor)
        }
    }
}
