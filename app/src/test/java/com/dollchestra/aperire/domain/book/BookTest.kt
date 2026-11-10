package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun isOpeningAsCover_respectsFormatCoverPathAndProbeState() {
        fun sampleBook(
            format: String,
            coverPath: String?,
            coverProbeState: CoverProbeState
        ) = Book(
            id = 1L,
            bookUuid = "uuid-1",
            title = "Sample",
            fileUri = "/sandbox/uuid-1.$format",
            fileSize = 1024L,
            format = format,
            charset = "UTF-8",
            totalChapters = 3,
            coverPath = coverPath,
            coverProbeState = coverProbeState
        )

        assertTrue(sampleBook("epub", null, CoverProbeState.UNPROBED).isOpeningAsCover(0))
        assertTrue(sampleBook("EPUB", null, CoverProbeState.UNPROBED).isOpeningAsCover(0))
        assertTrue(sampleBook("epub", "covers/uuid-1.jpg", CoverProbeState.READY).isOpeningAsCover(0))
        assertFalse(sampleBook("epub", null, CoverProbeState.MISSING).isOpeningAsCover(0))
        assertFalse(sampleBook("epub", "covers/uuid-1.jpg", CoverProbeState.READY).isOpeningAsCover(1))

        assertFalse(sampleBook("txt", null, CoverProbeState.UNPROBED).isOpeningAsCover(0))
        assertFalse(sampleBook("txt", null, CoverProbeState.MISSING).isOpeningAsCover(0))
        assertTrue(sampleBook("txt", "covers/uuid-1.jpg", CoverProbeState.READY).isOpeningAsCover(0))
    }
}
