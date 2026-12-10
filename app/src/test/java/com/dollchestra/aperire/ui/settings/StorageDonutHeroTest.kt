package com.dollchestra.aperire.ui.settings

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class StorageDonutHeroTest {

    @Test
    fun testSampleStorageCategoriesTotalAndPercentages() {
        val categories = SAMPLE_STORAGE_BREAKDOWN.toThemedStorageCategories(
            ExpressiveAccentColors.from(isDark = false),
        )
        assertEquals(5, categories.size)

        val totalBytes = categories.sumOf { it.bytes }
        val totalMb = (totalBytes / BYTES_PER_MIB).toInt()

        assertEquals(436, totalMb)

        val percentages = categories.map {
            ((it.bytes.toFloat() / totalBytes) * 100f).roundToInt()
        }
        assertEquals(listOf(46, 22, 15, 9, 8), percentages)
        assertEquals(100, percentages.sum())

        val ids = categories.map { it.id }
        assertEquals(listOf("books", "online_cache", "resources", "app_data", "temp_cache"), ids)

        assertEquals(5, categories.map { it.color }.toSet().size)
        assertEquals(5, categories.map { it.containerColor }.toSet().size)
        categories.forEach {
            assertTrue(it.nameRes != 0)
            assertNotEquals(Color.Unspecified, it.color)
            assertNotEquals(Color.Unspecified, it.containerColor)
        }
    }

    @Test
    fun formatDonutCenterMetric_adaptsUnitsAcrossByteRanges() {
        assertEquals(StorageMetricDisplay("0", "B"), formatDonutCenterMetric(0L))
        assertEquals(StorageMetricDisplay("512", "B"), formatDonutCenterMetric(512L))
        assertEquals(StorageMetricDisplay("12.5", "KB"), formatDonutCenterMetric(12_800L))
        assertEquals(StorageMetricDisplay("48.5", "MB"), formatDonutCenterMetric((48.5 * BYTES_PER_MIB).toLong()))
        assertEquals(StorageMetricDisplay("436", "MB"), formatDonutCenterMetric(436L * BYTES_PER_MIB))
        assertEquals(StorageMetricDisplay("1.5", "GB"), formatDonutCenterMetric((1.5 * 1024L * BYTES_PER_MIB).toLong()))
    }
}
