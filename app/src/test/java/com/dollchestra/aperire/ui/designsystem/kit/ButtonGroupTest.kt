package com.dollchestra.aperire.ui.designsystem.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonGroupTest {

    @Test
    fun testButtonGroupScopeSingleItem() {
        val scope = ButtonGroupScope()
        var clicked = false

        scope.item(
            label = "Test Option",
            selected = true,
            onClick = { clicked = true },
            icon = null,
            enabled = true
        )

        assertEquals(1, scope.items.size)
        val item = scope.items.first()
        assertEquals("Test Option", item.label)
        assertTrue(item.selected)
        assertTrue(item.enabled)
        assertNull(item.icon)

        item.onClick()
        assertTrue(clicked)
    }

    @Test
    fun testButtonGroupScopeBatchItems() {
        val scope = ButtonGroupScope()
        val options = listOf("A", "B", "C")
        var selectedOption = "B"

        scope.items(
            items = options,
            isSelected = { it == selectedOption },
            onSelect = { selectedOption = it },
            label = { "Option $it" }
        )

        assertEquals(3, scope.items.size)
        assertEquals("Option A", scope.items[0].label)
        assertFalse(scope.items[0].selected)

        assertEquals("Option B", scope.items[1].label)
        assertTrue(scope.items[1].selected)

        assertEquals("Option C", scope.items[2].label)
        assertFalse(scope.items[2].selected)

        // 模拟点击第三项
        scope.items[2].onClick()
        assertEquals("C", selectedOption)
    }

    @Test
    fun testButtonGroupVariantEntries() {
        val variants = ButtonGroupVariant.entries
        assertEquals(3, variants.size)
        assertTrue(variants.contains(ButtonGroupVariant.Connected))
        assertTrue(variants.contains(ButtonGroupVariant.Standard))
        assertTrue(variants.contains(ButtonGroupVariant.Scrollable))
    }

    @Test
    fun testButtonGroupItemDefaults() {
        val item = ButtonGroupItem(label = "Default Item")
        assertEquals("Default Item", item.label)
        assertNull(item.icon)
        assertTrue(item.enabled)
    }

    @Test
    fun testButtonGroupScopeCustomIcon() {
        val scope = ButtonGroupScope()
        scope.item(
            label = "Custom",
            selected = false,
            onClick = {},
            customIcon = {}
        )
        assertEquals(1, scope.items.size)
        assertTrue(scope.items.first().customIcon != null)
    }
}
