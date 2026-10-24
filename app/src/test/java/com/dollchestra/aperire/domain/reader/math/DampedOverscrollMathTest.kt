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

        // 非正数与非有限输入防御
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.NaN), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(-2.5f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.thresholdPx(2.5f, -72f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(-100f), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.NaN), 0.001f)
        assertEquals(0f, DampedOverscrollMath.maxPullPx(Float.POSITIVE_INFINITY), 0.001f)
    }

    @Test
    fun testCalculateFriction() {
        val thresholdPx = 100f
        val maxPull = 120f // 100 * 1.20f

        // 起点：摩擦力为 1.0f（完全跟手）
        assertEquals(1.0f, DampedOverscrollMath.calculateFriction(0f, thresholdPx), 0.001f)

        // 中点：在视觉上限半程线性衰减
        val midOffset = maxPull * 0.5f
        val expectedMidFriction = 1.0f - 0.5f * (1.0f - 0.15f) // 0.575f
        assertEquals(expectedMidFriction, DampedOverscrollMath.calculateFriction(midOffset, thresholdPx), 0.001f)

        // 终点：达到视觉上限时刚好触达 MIN_FRICTION (0.15f)，死区彻底消除
        assertEquals(0.15f, DampedOverscrollMath.calculateFriction(maxPull, thresholdPx), 0.001f)

        // 超额与负数夹紧保护
        assertEquals(0.15f, DampedOverscrollMath.calculateFriction(maxPull + 50f, thresholdPx), 0.001f)
        assertEquals(1.0f, DampedOverscrollMath.calculateFriction(-10f, thresholdPx), 0.001f)
        assertEquals(1.0f, DampedOverscrollMath.calculateFriction(50f, 0f), 0.001f)
    }

    @Test
    fun testStepDampedOffset() {
        val thresholdPx = 100f
        val maxPull = 120f

        // 1. 正向拉伸：从 0 开始拉 10px，起始摩擦力 1.0，位移为 10px
        val step1 = DampedOverscrollMath.stepDampedOffset(0f, 10f, thresholdPx)
        assertEquals(10f, step1, 0.001f)

        // 2. 正向进一步拉伸：摩擦力随当前位移衰减
        val frictionAt10 = DampedOverscrollMath.calculateFriction(10f, thresholdPx)
        val step2 = DampedOverscrollMath.stepDampedOffset(10f, 10f, thresholdPx)
        assertEquals(10f + 10f * frictionAt10, step2, 0.001f)

        // 3. 反向推回：1:1 原速响应，不施加阻尼
        val stepBack = DampedOverscrollMath.stepDampedOffset(step2, -5f, thresholdPx)
        assertEquals(step2 - 5f, stepBack, 0.001f)

        // 4. 反向推过原点：安全夹紧在 0f
        val stepNegative = DampedOverscrollMath.stepDampedOffset(5f, -20f, thresholdPx)
        assertEquals(0f, stepNegative, 0.001f)

        // 5. 正向超额拉伸：安全夹紧在 maxPull (120f)
        val stepOverflow = DampedOverscrollMath.stepDampedOffset(115f, 200f, thresholdPx)
        assertEquals(maxPull, stepOverflow, 0.001f)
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
