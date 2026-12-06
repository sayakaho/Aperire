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
    fun `parseEditorialTitle extracts volume tags and splits long light-novel subtitles cleanly`() {
        val angel = parseEditorialTitle("关于我在无意间被隔壁的天使变成废柴这件事（第10卷）", isCjk = true)
        assertEquals("关于我在无意间被隔壁的天使变成废柴这件事", angel.primaryTitle)
        assertNull(angel.subtitle)
        assertEquals("第10卷", angel.volumeTag)

        val mushoku = parseEditorialTitle("无职转生～到了异世界就拿出真本事～ 第18卷", isCjk = true)
        assertEquals("无职转生", mushoku.primaryTitle)
        assertEquals("到了异世界就拿出真本事", mushoku.subtitle)
        assertEquals("第18卷", mushoku.volumeTag)

        val danmachi = parseEditorialTitle("在地下城寻求邂逅是否搞错了什么 外传 剑姬神圣谭 12", isCjk = true)
        assertEquals("在地下城寻求邂逅是否搞错了什么", danmachi.primaryTitle)
        assertEquals("外传 剑姬神圣谭", danmachi.subtitle)
        assertEquals("VOL.12", danmachi.volumeTag)

        val reZero = parseEditorialTitle("Re：从零开始的异世界生活（第36卷）", isCjk = true)
        assertEquals("Re：从零开始的异世界生活", reZero.primaryTitle)
        assertNull(reZero.subtitle)
        assertEquals("第36卷", reZero.volumeTag)

        val colonSubtitle = parseEditorialTitle("人类群星闪耀时：十四个历史瞬间", isCjk = true)
        assertEquals("人类群星闪耀时", colonSubtitle.primaryTitle)
        assertEquals("十四个历史瞬间", colonSubtitle.subtitle)
        assertNull(colonSubtitle.volumeTag)

        val latinVol = parseEditorialTitle("That Time I Got Reincarnated as a Slime: Tempest Vol. 14", isCjk = false)
        assertEquals("That Time I Got Reincarnated as a Slime", latinVol.primaryTitle)
        assertEquals("Tempest", latinVol.subtitle)
        assertEquals("VOL.14", latinVol.volumeTag)

        val numericTitle = parseEditorialTitle("1984", isCjk = false)
        assertEquals("1984", numericTitle.primaryTitle)
        assertNull(numericTitle.subtitle)
        assertNull(numericTitle.volumeTag)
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
