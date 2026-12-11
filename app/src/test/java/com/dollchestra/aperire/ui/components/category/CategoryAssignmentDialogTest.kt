package com.dollchestra.aperire.ui.components.category

import androidx.compose.ui.state.ToggleableState
import com.dollchestra.aperire.domain.library.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryAssignmentDialogTest {

    @Test
    fun `computeCategoryAssignmentStates resolves On Indeterminate and Off`() {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "推理"),
            Category(id = 3L, name = "文学"),
        )
        val states = computeCategoryAssignmentStates(
            allCategories = categories,
            bookIds = setOf(10L, 20L),
            manualCategoryBookMap = mapOf(
                1L to setOf(10L, 20L, 30L),
                2L to setOf(10L),
                3L to setOf(30L),
            ),
        )

        assertEquals(ToggleableState.On, states[1L])
        assertEquals(ToggleableState.Indeterminate, states[2L])
        assertEquals(ToggleableState.Off, states[3L])
    }

    @Test
    fun `nextCategoryAssignmentState cycles indeterminate through On Off Indeterminate`() {
        val initial = ToggleableState.Indeterminate
        val step1 = nextCategoryAssignmentState(current = ToggleableState.Indeterminate, initial = initial)
        val step2 = nextCategoryAssignmentState(current = step1, initial = initial)
        val step3 = nextCategoryAssignmentState(current = step2, initial = initial)

        assertEquals(ToggleableState.On, step1)
        assertEquals(ToggleableState.Off, step2)
        assertEquals(ToggleableState.Indeterminate, step3)

        assertEquals(ToggleableState.On, nextCategoryAssignmentState(ToggleableState.Off, ToggleableState.Off))
        assertEquals(ToggleableState.Off, nextCategoryAssignmentState(ToggleableState.On, ToggleableState.Off))
    }

    @Test
    fun `computeCategoryAssignmentDelta preserves untouched indeterminate categories`() {
        val initial = mapOf(
            1L to ToggleableState.On,
            2L to ToggleableState.Indeterminate,
            3L to ToggleableState.Off,
            4L to ToggleableState.Indeterminate,
            5L to ToggleableState.Indeterminate,
        )
        val current = mapOf(
            1L to ToggleableState.Off,
            2L to ToggleableState.Indeterminate,
            3L to ToggleableState.On,
            4L to ToggleableState.On,
            5L to ToggleableState.Off,
        )

        val delta = computeCategoryAssignmentDelta(initialStates = initial, currentStates = current)

        assertEquals(setOf(3L, 4L), delta.addCategoryIds)
        assertEquals(setOf(1L, 5L), delta.removeCategoryIds)
    }
}
