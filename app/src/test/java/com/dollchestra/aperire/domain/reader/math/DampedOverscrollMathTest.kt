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

        // 非正数、非有限与极端乘法溢出防护
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.MAX_VALUE, 72f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.NaN), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(-2.5f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(2.5f, -72f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(-100f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.MAX_VALUE), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.NaN), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.POSITIVE_INFINITY), 0.001f)
    }

    @Test
    fun testClosedFormDampedOffset() {
        val thresholdPx = 100f
        val maxPull = 120f

        // 1. 原点跟手：零拉动对应零位移，微小拉动（1px）几乎无损 1:1
        assertEquals(0f, DampedOverscrollMath.dampedOffset(0f, thresholdPx), 0.001f)
        val tinyPull = DampedOverscrollMath.dampedOffset(1f, thresholdPx)
        assertEquals(1f, tinyPull, 0.01f)

        // 2. 触发点校准：在 rawPull ≈ 1.44 * threshold (144px) 处视觉位移达到 100px (100% 进度)
        val triggerOffset = DampedOverscrollMath.dampedOffset(144f, thresholdPx)
        assertEquals(100f, triggerOffset, 0.5f)

        // 3. 严格单调性与平滑渐进：随原始拉伸持续增加，位移单调增大且平滑逼近 maxPull，绝无硬撞墙
        val offset200 = DampedOverscrollMath.dampedOffset(200f, thresholdPx)
        val offset400 = DampedOverscrollMath.dampedOffset(400f, thresholdPx)
        val offset800 = DampedOverscrollMath.dampedOffset(800f, thresholdPx)
        org.junit.Assert.assertTrue(offset200 > triggerOffset)
        org.junit.Assert.assertTrue(offset400 > offset200)
        org.junit.Assert.assertTrue(offset800 > offset400)
        org.junit.Assert.assertTrue(offset800 <= maxPull)
        assertEquals(maxPull, offset800, 1.0f)

        // 4. 边界与负数防御
        assertEquals(0f, DampedOverscrollMath.dampedOffset(-10f, thresholdPx), 0.001f)
        assertEquals(0f, DampedOverscrollMath.dampedOffset(100f, 0f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.dampedOffset(Float.NaN, thresholdPx), 0.001f)
    }

    @Test
    fun testZeroJitterRatcheting() {
        val thresholdPx = 100f
        val centerRaw = 144f // 处于 100% 触发临界点

        val centerOffset = DampedOverscrollMath.dampedOffset(centerRaw, thresholdPx)

        // 模拟手指生理微颤或触控屏硬件采样白噪声 (+2px / -2px)
        val plusJitter = DampedOverscrollMath.dampedOffset(centerRaw + 2f, thresholdPx)
        val minusJitter = DampedOverscrollMath.dampedOffset(centerRaw - 2f, thresholdPx)

        // 增量近似对称验证：微颤围绕中心点无偏震荡（相比欧拉积分单次损失 1.36px，闭式函数无整流漂移）
        val deltaPlus = plusJitter - centerOffset
        val deltaMinus = centerOffset - minusJitter
        assertEquals(deltaPlus, deltaMinus, 0.05f)

        // 回到中心点时位移完全一致，无状态闭式映射彻底消除了棘轮回缩效应
        assertEquals(centerOffset, DampedOverscrollMath.dampedOffset(centerRaw, thresholdPx), 0.0001f)
    }

    @Test
    fun testProgressScaling() {
        val thresholdPx = 100f

        // 零位移与负数边界
        assertEquals(0f, DampedOverscrollMath.progress(0f, thresholdPx), 0.001f)
        assertEquals(0f, DampedOverscrollMath.progress(-20f, thresholdPx), 0.001f)
        assertEquals(0f, DampedOverscrollMath.progress(50f, 0f), 0.001f)

        // 临界拉动达到 1.0 换章阈值
        assertEquals(1.0f, DampedOverscrollMath.progress(144f, thresholdPx), 0.005f)

        // 大位移拉动平滑渐进上限 (1.20)
        val progLarge = DampedOverscrollMath.progress(800f, thresholdPx)
        org.junit.Assert.assertTrue(progLarge <= 1.20f)
        assertEquals(1.20f, progLarge, 0.01f)
    }
}
