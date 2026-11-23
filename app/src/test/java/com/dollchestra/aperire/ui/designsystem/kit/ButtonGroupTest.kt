package com.dollchestra.aperire.ui.designsystem.kit

import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonGroupTest {

    private enum class SampleMode { First, Second, Third }

    @Test
    fun testButtonGroupVariantEntries() {
        val variants = ButtonGroupVariant.entries
        assertEquals(3, variants.size)
        assertTrue(variants.contains(ButtonGroupVariant.Connected))
        assertTrue(variants.contains(ButtonGroupVariant.Standard))
        assertTrue(variants.contains(ButtonGroupVariant.Scrollable))
    }

    @Test
    fun testResolveSlideDirectionFollowsOrderedItems() {
        val ordered = listOf("C", "A", "B")
        assertEquals(1, MotionTokens.resolveSlideDirection(ordered, initial = "C", target = "A"))
        assertEquals(1, MotionTokens.resolveSlideDirection(ordered, initial = "A", target = "B"))
        assertEquals(-1, MotionTokens.resolveSlideDirection(ordered, initial = "B", target = "C"))
        assertEquals(1, MotionTokens.resolveSlideDirection(ordered, initial = "A", target = "A"))
    }

    @Test
    fun testResolveSlideDirectionFallsBackToEnumOrdinalWhenUnordered() {
        assertEquals(
            1,
            MotionTokens.resolveSlideDirection(emptyList(), initial = SampleMode.First, target = SampleMode.Third),
        )
        assertEquals(
            -1,
            MotionTokens.resolveSlideDirection(emptyList(), initial = SampleMode.Third, target = SampleMode.Second),
        )
    }

    @Test
    fun testModeSegmentedGroupScopeSeparatesCommonAndModeItems() {
        val rootScope = SegmentedGroupScope()
        val modeScope = ModeSegmentedGroupScope(
            selectedMode = SampleMode.First,
            modes = SampleMode.entries,
            delegate = rootScope,
        )

        modeScope.item(key = "common") {}
        modeScope.modeItems { mode ->
            when (mode) {
                SampleMode.First -> {
                    item(key = "first_a") {}
                    item(key = "first_b") {}
                }
                SampleMode.Second -> {
                    item(key = "second_a") {}
                }
                SampleMode.Third -> Unit
            }
        }

        assertEquals(2, rootScope.elements.size)
        val common = rootScope.elements[0] as SingleSegmentedGroupItem
        val animated = rootScope.elements[1] as AnimatedSegmentedGroupItems<*>
        assertTrue(common.hasVisibleItems())
        assertTrue(animated.hasVisibleItems())
        assertEquals(2, animated.getTargetItems().size)

        @Suppress("UNCHECKED_CAST")
        val typedAnimated = animated as AnimatedSegmentedGroupItems<SampleMode>
        assertEquals(1, typedAnimated.build(SampleMode.Second).visibleItems().size)
        assertFalse(typedAnimated.build(SampleMode.Third).visibleItems().isNotEmpty())
    }

    @Test
    fun testFlexibleHorizontalPaddingAbsorbsCompressionBeforeText() {
        // 静止态（无界宽度）：上报文本宽 + 理想双侧留白
        val unboundedMax = resolveFlexibleContentMaxWidth(
            availableMaxWidth = Int.MAX_VALUE,
            hasBoundedWidth = false,
            minPaddingPx = 6,
        )
        val (restWidth, restStart) = resolveFlexibleHorizontalLayout(
            availableMinWidth = 0,
            availableMaxWidth = Int.MAX_VALUE,
            hasBoundedWidth = false,
            contentWidth = 60,
            idealStartPx = 16,
            idealEndPx = 20,
        )
        assertEquals(Int.MAX_VALUE, unboundedMax)
        assertEquals(96, restWidth)
        assertEquals(16, restStart)

        // 挤压态：总宽从 96 压窄到 80（压缩 16px），内容可用上限 80 - 12 = 68 >= 60，文本零截断
        val squeezedContentMax = resolveFlexibleContentMaxWidth(
            availableMaxWidth = 80,
            hasBoundedWidth = true,
            minPaddingPx = 6,
        )
        assertTrue(squeezedContentMax >= 60)
        val (squeezedWidth, squeezedStart) = resolveFlexibleHorizontalLayout(
            availableMinWidth = 0,
            availableMaxWidth = 80,
            hasBoundedWidth = true,
            contentWidth = 60,
            idealStartPx = 16,
            idealEndPx = 20,
        )
        assertEquals(80, squeezedWidth)
        assertEquals(9, squeezedStart)

        // 极端窄宽态：总宽仅 50，保留双侧 6px 安全留白，将 38px 交给文本触发省略号
        val tightContentMax = resolveFlexibleContentMaxWidth(
            availableMaxWidth = 50,
            hasBoundedWidth = true,
            minPaddingPx = 6,
        )
        assertEquals(38, tightContentMax)
    }

    @Test
    fun testKeepAliveLayerStateTwoStageFadeAndSlide() {
        val exitStart = resolveKeepAliveLayerState(
            progress = 0f,
            isEntering = false,
            slideRatio = 0.1f,
            direction = 1,
            containerWidthPx = 1000,
        )
        assertEquals(1f, exitStart.alpha, 1e-4f)
        assertEquals(0f, exitStart.translationX, 1e-4f)

        val exitDone = resolveKeepAliveLayerState(
            progress = 0.5f,
            isEntering = false,
            slideRatio = 0.1f,
            direction = 1,
            containerWidthPx = 1000,
        )
        assertEquals(0f, exitDone.alpha, 1e-4f)
        assertEquals(-100f, exitDone.translationX, 1e-4f)

        val enterDelay = resolveKeepAliveLayerState(
            progress = 0.1f,
            isEntering = true,
            slideRatio = 0.1f,
            direction = -1,
            containerWidthPx = 1000,
        )
        assertEquals(0f, enterDelay.alpha, 1e-4f)
        assertEquals(-100f, enterDelay.translationX, 1e-4f)

        val enterEnd = resolveKeepAliveLayerState(
            progress = 1f,
            isEntering = true,
            slideRatio = 0.1f,
            direction = -1,
            containerWidthPx = 1000,
        )
        assertEquals(1f, enterEnd.alpha, 1e-4f)
        assertEquals(0f, enterEnd.translationX, 1e-4f)
    }

    @Test
    fun testKeepAliveCrossfadeHasZeroTranslation() {
        val midEnter = resolveKeepAliveLayerState(
            progress = 0.6f,
            isEntering = true,
            slideRatio = 0f,
            direction = 1,
            containerWidthPx = 800,
        )
        assertTrue(midEnter.alpha in 0f..1f)
        assertEquals(0f, midEnter.translationX, 1e-4f)
    }

    @Test
    fun testSwitchTransitionDefaults() {
        val sharedAxis = SwitchTransition.SharedAxis()
        assertEquals(SwitchSizeMode.Smooth, sharedAxis.sizeMode)
        assertTrue(sharedAxis.clip)

        val crossfade = SwitchTransition.Crossfade()
        assertEquals(SwitchSizeMode.Snappy, crossfade.sizeMode)
        assertTrue(crossfade.clip)

        assertEquals(SwitchSizeMode.Instant, SwitchTransition.None.sizeMode)
        assertFalse(SwitchTransition.None.clip)
    }
}
