package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticLogSanitizerTest {

    @Test
    fun sanitize_redactsAuthHeadersTokensPasswordsAndEmails() {
        val raw = "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig " +
            "password=mySecret123 user=alice.reader@example.com " +
            "https://alice:topsecret@dav.mycloud.org/books/sync?token=abc123"

        val result = DiagnosticLogSanitizer.sanitize(raw)

        assertFalse(result.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(result.contains("mySecret123"))
        assertFalse(result.contains("alice.reader@example.com"))
        assertFalse(result.contains("topsecret"))
        assertFalse(result.contains("dav.mycloud.org"))
        assertFalse(result.contains("abc123"))
        assertTrue(result.contains("a***@example.com"))
        assertTrue(result.contains("[REDACTED]"))
    }

    @Test
    fun sanitize_preservesInternalVirtualReaderOrigin() {
        val raw = "Failed to load https://reader.aperire.local/book/abc/chapter1.xhtml"

        val result = DiagnosticLogSanitizer.sanitize(raw)

        assertEquals(raw, result)
    }
}
