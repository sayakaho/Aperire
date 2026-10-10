package com.dollchestra.aperire.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterDividerPolicyTest {

    private val defaultWaveSvg = "<svg class=\"wave\"></svg>"

    @Test
    fun resolveSvg_whenNone_returnsNoneWithoutCallingSupplier() {
        var supplierCalled = false
        val result = ChapterDividerPolicy.resolveSvg(
            selectedDividerId = ChapterDividerPolicy.NONE,
            customDividers = emptyList(),
            defaultSvgSupplier = {
                supplierCalled = true
                defaultWaveSvg
            }
        )
        assertEquals(ChapterDividerPolicy.NONE, result)
        assertEquals(false, supplierCalled)
    }

    @Test
    fun resolveSvg_whenWave_returnsDefaultSvgFromSupplier() {
        var supplierCalled = false
        val result = ChapterDividerPolicy.resolveSvg(
            selectedDividerId = ChapterDividerPolicy.WAVE,
            customDividers = emptyList(),
            defaultSvgSupplier = {
                supplierCalled = true
                defaultWaveSvg
            }
        )
        assertEquals(defaultWaveSvg, result)
        assertEquals(true, supplierCalled)
    }

    @Test
    fun resolveSvg_whenCustomExists_returnsCustomSvg() {
        val custom = CustomChapterDividerItem(id = "custom-1", svg = "<svg id=\"my\"></svg>")
        val result = ChapterDividerPolicy.resolveSvg(
            selectedDividerId = "custom-1",
            customDividers = listOf(custom),
            defaultSvgSupplier = { defaultWaveSvg }
        )
        assertEquals("<svg id=\"my\"></svg>", result)
    }

    @Test
    fun resolveSvg_whenCustomNotFound_fallbacksToDefaultSvg() {
        val custom = CustomChapterDividerItem(id = "custom-1", svg = "<svg id=\"my\"></svg>")
        val result = ChapterDividerPolicy.resolveSvg(
            selectedDividerId = "custom-unknown",
            customDividers = listOf(custom),
            defaultSvgSupplier = { defaultWaveSvg }
        )
        assertEquals(defaultWaveSvg, result)
    }
}
