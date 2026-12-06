package com.dollchestra.aperire.ui.components.book.procedural

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProceduralCoverSpecTest {

    @Test
    fun `resolveProceduralCoverSpec is deterministic across repeated calls and spreads across motifs`() {
        val first = resolveProceduralCoverSpec("浮生六记", isDarkSurface = false)
        val second = resolveProceduralCoverSpec("浮生六记", isDarkSurface = false)
        assertEquals(first, second)

        val titles = (1..80).map { "Unthemed Volume #$it" }
        val motifs = titles.map { resolveProceduralCoverSpec(it, isDarkSurface = false).motif }.toSet()
        val compositions = titles.map { resolveProceduralCoverSpec(it, isDarkSurface = false).composition }.toSet()
        assertTrue("Expected diverse motifs, got ${motifs.size}", motifs.size >= 10)
        assertEquals(CoverComposition.entries.size, compositions.size)
        assertNotEquals(fnv1a64("Book A"), fnv1a64("Book B"))
    }

    @Test
    fun `detectSemanticMotifGroup maps literary keywords to expected motif families`() {
        assertEquals(CoverMotifGroup.SPACE, detectSemanticMotifGroup("羅生門"))
        assertEquals(CoverMotifGroup.NATURE, detectSemanticMotifGroup("山海经·选"))
        assertEquals(CoverMotifGroup.MIND, detectSemanticMotifGroup("Thinking, Fast and Slow"))
        assertEquals(CoverMotifGroup.STUDY, detectSemanticMotifGroup("时间简史"))
        assertNull(detectSemanticMotifGroup("1984"))
    }

    @Test
    fun `buildProceduralMotifScene builds non-empty valid vector commands for every motif and composition`() {
        val basePalette = resolveProceduralCoverSpec("浮生六记", isDarkSurface = false).palette
        for (motif in CoverMotifKind.entries) {
            for (composition in CoverComposition.entries) {
                for (isVertical in booleanArrayOf(true, false)) {
                    val spec = ProceduralCoverSpec(
                        seed = fnv1a64("${motif.name}_${composition.name}_$isVertical"),
                        palette = basePalette,
                        composition = composition,
                        motif = motif,
                    )
                    val scene = buildProceduralMotifScene(spec, isVerticalLayout = isVertical)
                    assertTrue(
                        "Empty scene for $motif / $composition / vertical=$isVertical",
                        scene.commands.isNotEmpty(),
                    )
                    if (composition == CoverComposition.FRAMED_APERTURE) {
                        assertTrue(scene.clipAperture != null)
                        assertTrue(scene.apertureOutline != null)
                    } else {
                        assertNull(scene.clipAperture)
                    }
                }
            }
        }
    }
}
