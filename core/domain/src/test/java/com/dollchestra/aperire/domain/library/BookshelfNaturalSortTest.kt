package com.dollchestra.aperire.domain.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfNaturalSortTest {

    private val pinyinComparator = bookshelfTextComparator(BookshelfIndexLocale.Pinyin)

    @Test
    fun arabicNumbersAndDecimals_sortNaturally() {
        val raw = listOf(
            "Vol.10",
            "Vol.2",
            "Vol.1",
            "Vol.1.5",
            "Vol.11",
            "Vol.0.5",
            "Vol.2.5",
        )
        assertEquals(
            listOf("Vol.0.5", "Vol.1", "Vol.1.5", "Vol.2", "Vol.2.5", "Vol.10", "Vol.11"),
            raw.sortedWith(pinyinComparator)
        )
    }

    @Test
    fun multiSegmentVersionNumbers_doNotCollapseAsDecimal() {
        val raw = listOf("App 1.10.0", "App 1.2.0", "App 1.2.10", "App 1.2.2")
        assertEquals(
            listOf("App 1.2.0", "App 1.2.2", "App 1.2.10", "App 1.10.0"),
            raw.sortedWith(pinyinComparator)
        )
    }

    @Test
    fun chineseOrdinalVolumes_sortByNumericValueInsteadOfPinyin() {
        val raw = listOf(
            "轻小说 第八卷",
            "轻小说 第一卷",
            "轻小说 第十卷",
            "轻小说 第二卷",
            "轻小说 第十二卷",
            "轻小说 第九卷",
            "轻小说 第三卷",
            "轻小说 第一百零五卷",
            "轻小说 第二十卷",
        )
        assertEquals(
            listOf(
                "轻小说 第一卷",
                "轻小说 第二卷",
                "轻小说 第三卷",
                "轻小说 第八卷",
                "轻小说 第九卷",
                "轻小说 第十卷",
                "轻小说 第十二卷",
                "轻小说 第二十卷",
                "轻小说 第一百零五卷",
            ),
            raw.sortedWith(pinyinComparator)
        )
    }

    @Test
    fun mixedChineseAndArabicVolumes_alignOnSameNumericScale() {
        val raw = listOf("物语 第十卷", "物语 第2卷", "物语 第一卷", "物语 第11卷", "物语 第三卷")
        assertEquals(
            listOf("物语 第一卷", "物语 第2卷", "物语 第三卷", "物语 第十卷", "物语 第11卷"),
            raw.sortedWith(pinyinComparator)
        )
    }

    @Test
    fun prefixAndBracketChineseNumbers_sortNaturally() {
        val prefixVolumes = listOf("物语 卷十", "物语 卷二", "物语 卷一", "物语 卷十二")
        assertEquals(
            listOf("物语 卷一", "物语 卷二", "物语 卷十", "物语 卷十二"),
            prefixVolumes.sortedWith(pinyinComparator)
        )

        val bracketed = listOf("三体（十）", "三体（二）", "三体（一）", "三体（三）")
        assertEquals(
            listOf("三体（一）", "三体（二）", "三体（三）", "三体（十）"),
            bracketed.sortedWith(pinyinComparator)
        )
    }

    @Test
    fun chineseOrderPositionWords_sortTopMiddleBottomInContextOnly() {
        val bracketed = listOf("银河英雄传说（下）", "银河英雄传说（上）", "银河英雄传说（中）")
        assertEquals(
            listOf("银河英雄传说（上）", "银河英雄传说（中）", "银河英雄传说（下）"),
            bracketed.sortedWith(pinyinComparator)
        )

        val quantified = listOf("史记 下册", "史记 中册", "史记 上册")
        assertEquals(
            listOf("史记 上册", "史记 中册", "史记 下册"),
            quantified.sortedWith(pinyinComparator)
        )

        val frontBack = listOf("物语 后篇", "物语 前篇", "物语 中篇")
        assertEquals(
            listOf("物语 前篇", "物语 中篇", "物语 后篇"),
            frontBack.sortedWith(pinyinComparator)
        )

        // 普通词语中的「上/中/下」不应被转换为数字 token
        assertEquals(listOf(NaturalSortToken.Text("上海故事")), tokenizeNaturalSortKey("上海故事"))
        assertEquals(listOf(NaturalSortToken.Text("中国通史")), tokenizeNaturalSortKey("中国通史"))
    }

    @Test
    fun romanNumerals_sortNumericallyWithoutCorruptingEnglishProse() {
        val titles = listOf(
            "三体 X",
            "三体 IX",
            "三体 IV",
            "三体 V",
            "三体 I",
            "三体 III",
            "三体 II",
        )
        assertEquals(
            listOf("三体 I", "三体 II", "三体 III", "三体 IV", "三体 V", "三体 IX", "三体 X"),
            titles.sortedWith(pinyinComparator)
        )

        val unicodeRoman = listOf("三体 Ⅳ：番外", "三体 Ⅱ：黑暗森林", "三体 Ⅰ：地球往事", "三体 Ⅲ：死神永生")
        assertEquals(
            listOf("三体 Ⅰ：地球往事", "三体 Ⅱ：黑暗森林", "三体 Ⅲ：死神永生", "三体 Ⅳ：番外"),
            unicodeRoman.sortedWith(pinyinComparator)
        )

        // 英文正常句子中的第一人称代词 `I` 或句首 `I` 不应转为数字
        assertEquals(
            listOf(NaturalSortToken.Text("What I Talk About")),
            tokenizeNaturalSortKey("What I Talk About")
        )
        assertEquals(
            listOf(NaturalSortToken.Text("I, Robot")),
            tokenizeNaturalSortKey("I, Robot")
        )
    }

    @Test
    fun plainChineseWordsWithNumerals_areNotTokenizedAsNumbers() {
        assertEquals(listOf(NaturalSortToken.Text("三体")), tokenizeNaturalSortKey("三体"))
        assertEquals(listOf(NaturalSortToken.Text("一人之下")), tokenizeNaturalSortKey("一人之下"))
        assertEquals(listOf(NaturalSortToken.Text("百年孤独")), tokenizeNaturalSortKey("百年孤独"))
        assertEquals(listOf(NaturalSortToken.Text("七龙珠")), tokenizeNaturalSortKey("七龙珠"))
    }

    @Test
    fun parseChineseNumber_handlesStandardAndEdgeCases() {
        assertEquals(0L, parseChineseNumber("零"))
        assertEquals(1L, parseChineseNumber("一"))
        assertEquals(10L, parseChineseNumber("十"))
        assertEquals(11L, parseChineseNumber("十一"))
        assertEquals(20L, parseChineseNumber("二十"))
        assertEquals(23L, parseChineseNumber("二十三"))
        assertEquals(105L, parseChineseNumber("一百零五"))
        assertEquals(200L, parseChineseNumber("两百"))
        assertEquals(1010L, parseChineseNumber("一千零一十"))
        assertEquals(2026L, parseChineseNumber("二〇二六"))
        assertNull(parseChineseNumber(""))
        assertNull(parseChineseNumber("一百零"))
        assertNull(parseChineseNumber("十十"))
    }

    @Test
    fun stripFileNameExtension_stripsRealExtensionsOnly() {
        assertEquals("三体 2", stripFileNameExtension("三体 2.epub"))
        assertEquals("Re:Zero 1.5", stripFileNameExtension("Re:Zero 1.5.azw3"))
        assertEquals("Vol.2", stripFileNameExtension("Vol.2"))
        assertEquals("v1.5", stripFileNameExtension("v1.5"))
        assertEquals(".hidden", stripFileNameExtension(".hidden"))
    }

    @Test
    fun comparator_satisfiesAntisymmetryAndTransitivityOnMixedSamples() {
        val samples = listOf(
            "Book 1",
            "Book 1.5",
            "Book 2",
            "Book 10",
            "Book I",
            "Book II",
            "Book IV",
            "Book IX",
            "Book X",
            "Book 第一卷",
            "Book 第2卷",
            "Book 第十卷",
            "Book（上）",
            "Book（中）",
            "Book（下）",
            "Book",
            "book 01",
            "book 02",
        )
        for (a in samples) {
            assertEquals(0, pinyinComparator.compare(a, a))
            for (b in samples) {
                val ab = Integer.signum(pinyinComparator.compare(a, b))
                val ba = Integer.signum(pinyinComparator.compare(b, a))
                assertEquals("Antisymmetry violated for '$a' vs '$b'", -ab, ba)
                for (c in samples) {
                    val bc = Integer.signum(pinyinComparator.compare(b, c))
                    val ac = Integer.signum(pinyinComparator.compare(a, c))
                    if (ab > 0 && bc > 0) {
                        assertTrue("Transitivity violated for '$a' > '$b' > '$c'", ac > 0)
                    }
                    if (ab == 0 && bc == 0) {
                        assertEquals("Equivalence transitivity violated for '$a', '$b', '$c'", 0, ac)
                    }
                }
            }
        }
    }
}
