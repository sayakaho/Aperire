package com.dollchestra.aperire.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class StorageDonutHeroTest {

    @Test
    fun testDefaultStorageCategoriesTotalAndPercentages() {
        val categories = defaultStorageCategories()
        assertEquals(4, categories.size)

        val totalBytes = categories.sumOf { it.bytes }
        val totalMb = (totalBytes / (1024 * 1024)).toInt()

        // 验证总容量为 436 MB
        assertEquals(436, totalMb)

        // 验证各扇区百分比 (书籍 46%, 封面 28%, 记录 16%, 应用数据 10%)
        val percentages = categories.map {
            ((it.bytes.toFloat() / totalBytes) * 100f).roundToInt()
        }
        assertEquals(listOf(46, 28, 16, 10), percentages)
        assertEquals(100, percentages.sum())

        // 验证 4 大核心 ID
        val ids = categories.map { it.id }
        assertEquals(listOf("books", "covers", "records", "app_data"), ids)

        categories.forEach {
            assertTrue(it.nameRes != 0)
        }
    }
}
