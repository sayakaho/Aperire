package com.dollchestra.aperire.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LicensesParserTest {

    @Test
    fun parseOpenSourceNotices_extractsSectionsDualLicensesAndReferences() {
        val sample = """
            # Third-Party Open-Source Notices

            Intro paragraph.

            ## UI & Design

            - **AndroidX** (`Compose`, `Room`) — `Apache-2.0` · [developer.android.com/jetpack](https://developer.android.com/jetpack)
            - **MaterialKolor** (includes Colormath) — `MIT` / `Apache-2.0` · [github.com/jordond/materialkolor](https://github.com/jordond/materialkolor)
            - **Sora Editor** — `LGPL-2.1` · [github.com/Rosemoe/sora-editor](https://github.com/Rosemoe/sora-editor)

            ---

            ## License Texts & References

            - **Apache License 2.0**: Full text at [apache.org/licenses/LICENSE-2.0](https://www.apache.org/licenses/LICENSE-2.0).
            - **MIT License**: Full text at [opensource.org/license/mit](https://opensource.org/license/mit).
            - **GNU Lesser General Public License v2.1 (LGPL-2.1)**: Full text at [gnu.org/licenses/old-licenses/lgpl-2.1.html](https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html).
        """.trimIndent()

        val parsed = parseOpenSourceNotices(sample)

        assertEquals(1, parsed.sections.size)
        assertEquals(3, parsed.totalLibraryCount)
        assertEquals(listOf("Apache-2.0", "MIT", "LGPL-2.1"), parsed.distinctLicenses)

        val androidx = parsed.sections[0].libraries[0]
        assertEquals("AndroidX", androidx.name)
        assertEquals("Compose, Room", androidx.detail)
        assertEquals(listOf("Apache-2.0"), androidx.licenses)
        assertEquals("https://developer.android.com/jetpack", androidx.websiteUrl)

        val materialKolor = parsed.sections[0].libraries[1]
        assertEquals(listOf("MIT", "Apache-2.0"), materialKolor.licenses)

        val sora = parsed.sections[0].libraries[2]
        assertNull(sora.detail)

        assertEquals(3, parsed.licenseReferences.size)
        val apacheRef = resolveLicenseReference("Apache-2.0", parsed.licenseReferences)
        assertNotNull(apacheRef)
        assertEquals("https://www.apache.org/licenses/LICENSE-2.0", apacheRef?.url)

        val lgplRef = resolveLicenseReference("LGPL-2.1", parsed.licenseReferences)
        assertNotNull(lgplRef)
        assertEquals("https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html", lgplRef?.url)
    }
}
