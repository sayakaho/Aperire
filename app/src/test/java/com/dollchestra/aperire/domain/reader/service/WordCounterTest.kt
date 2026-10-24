package com.dollchestra.aperire.domain.reader.service

import org.junit.Assert.assertEquals
import org.junit.Test

class WordCounterTest {

    @Test
    fun countWords_emptyAndNull() {
        assertEquals(0L, WordCounter.countWords(null))
        assertEquals(0L, WordCounter.countWords(""))
        assertEquals(0L, WordCounter.countWords("   \n\t  "))
    }

    @Test
    fun countWords_pureChinese() {
        assertEquals(4L, WordCounter.countWords("你好，世界！"))
        assertEquals(12L, WordCounter.countWords("给岁月以文明，给时光以生命。"))
        assertEquals(5L, WordCounter.countWords("第二〇一章"))
        assertEquals(2L, WordCounter.countWords("한국"))
    }

    @Test
    fun countWords_pureEnglish() {
        assertEquals(2L, WordCounter.countWords("Aperire 2.0"))
        assertEquals(5L, WordCounter.countWords("The quick brown fox jumps"))
        assertEquals(3L, WordCounter.countWords("Don't look back"))
    }

    @Test
    fun countWords_mixedChineseAndEnglish() {
        // "三体" (2) + "The" (1) + "Three-Body" (1) + "Problem" (1) + "刘慈欣" (3) = 8
        val text = "三体 (The Three-Body Problem) - 刘慈欣"
        assertEquals(8L, WordCounter.countWords(text))
    }
}
