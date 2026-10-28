package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Test

class BookTest {

    @Test
    fun formatFileSize_zeroAndNegative() {
        assertEquals("0 B", 0L.formatFileSize())
        assertEquals("0 B", (-100L).formatFileSize())
    }

    @Test
    fun formatFileSize_bytes() {
        assertEquals("512 B", 512L.formatFileSize())
        assertEquals("1023 B", 1023L.formatFileSize())
    }

    @Test
    fun formatFileSize_kilobytes() {
        assertEquals("1.0 KB", 1024L.formatFileSize())
        assertEquals("50.0 KB", (50L * 1024L).formatFileSize())
    }

    @Test
    fun formatFileSize_megabytes() {
        assertEquals("1.0 MB", (1024L * 1024L).formatFileSize())
        assertEquals("1.5 MB", (1572864L).formatFileSize())
    }

    @Test
    fun formatFileSize_gigabytes() {
        assertEquals("2.0 GB", (2L * 1024L * 1024L * 1024L).formatFileSize())
    }

    @Test
    fun formatFileSize_customDecimals() {
        val size = 1572864L
        assertEquals("1.50 MB", size.formatFileSize(decimals = 2))
    }
}
