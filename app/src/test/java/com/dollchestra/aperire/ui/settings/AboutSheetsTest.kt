package com.dollchestra.aperire.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutSheetsTest {

    @Test
    fun formatReleaseNotesForApp_stripsGitHubFooterAfterMarker() {
        val raw = """
            Initial public release of **Aperire**.

            ### Features

            - **Reader**: Paged and vertical scroll modes.

            <!-- aperire-release-footer -->
            ---

            ### Download & Verification

            | File | Size |
            | :--- | :--- |
            | Aperire-0.1.0.apk | 18.4 MB |
        """.trimIndent()

        val expected = """
            Initial public release of **Aperire**.

            ### Features

            - **Reader**: Paged and vertical scroll modes.
        """.trimIndent()

        assertEquals(expected, formatReleaseNotesForApp(raw))
    }

    @Test
    fun formatReleaseNotesForApp_preservesBodyAndRemovesStandaloneHtmlComments() {
        val raw = """
            <!-- metadata -->
            ### Bug Fixes

            - Fix crash on empty EPUB spine.
        """.trimIndent()

        val expected = """
            ### Bug Fixes

            - Fix crash on empty EPUB spine.
        """.trimIndent()

        assertEquals(expected, formatReleaseNotesForApp(raw))
    }

    @Test
    fun formatReleaseNotesForApp_returnsBlankWhenOnlyFooterExists() {
        val raw = "<!-- aperire-release-footer -->\n---\n### Download & Verification"
        assertEquals("", formatReleaseNotesForApp(raw))
    }
}
