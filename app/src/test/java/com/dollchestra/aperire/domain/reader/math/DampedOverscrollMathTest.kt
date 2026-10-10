package com.dollchestra.aperire.domain.reader.math

import org.junit.Assert.assertEquals
import org.junit.Test

class DampedOverscrollMathTest {

    @Test
    fun testThresholdCalculation() {
        val density = 2.5f
        val threshold = DampedOverscrollMath.thresholdPx(density)
        assertEquals(72f * 2.5f, threshold, 0.001f)

        val maxPull = DampedOverscrollMath.maxPullPx(threshold)
        assertEquals(threshold * 1.20f, maxPull, 0.001f)
    }

    @Test
    fun testProgressScaling() {
        val thresholdPx = 100f

        // 零位移
        assertEquals(0f, DampedOverscrollMath.progress(0f, thresholdPx), 0.001f)

        // 半程 (50%)
        assertEquals(0.5f, DampedOverscrollMath.progress(50f, thresholdPx), 0.001f)

        // 刚好满阈值 (100%)
        assertEquals(1.0f, DampedOverscrollMath.progress(100f, thresholdPx), 0.001f)

        // 粘滞过冲达到最大拉动区 (115%)
        assertEquals(1.15f, DampedOverscrollMath.progress(115f, thresholdPx), 0.001f)

        // 超额形变上限裁剪 (120%)
        assertEquals(1.20f, DampedOverscrollMath.progress(150f, thresholdPx), 0.001f)

        // 反向边界保护 (负数归零)
        assertEquals(0f, DampedOverscrollMath.progress(-20f, thresholdPx), 0.001f)

        // 异常阈值保护 (thresholdPx <= 0)
        assertEquals(0f, DampedOverscrollMath.progress(50f, 0f), 0.001f)
    }
}
