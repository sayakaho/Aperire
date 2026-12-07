package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionMathTest {

    @Test
    fun isNewerVersion_detectsNewerMajorMinorPatch() {
        assertTrue(VersionMath.isNewerVersion("v1.1.0", "1.0.0"))
        assertTrue(VersionMath.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(VersionMath.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(VersionMath.isNewerVersion("1.0.0.1", "1.0.0"))
    }

    @Test
    fun isNewerVersion_handlesEqualAndOlderVersions() {
        assertFalse(VersionMath.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(VersionMath.isNewerVersion("1.0.0", "v1.0.0"))
        assertFalse(VersionMath.isNewerVersion("0.9.9", "1.0.0"))
        assertFalse(VersionMath.isNewerVersion("v1.0.0", "1.0.1"))
    }

    @Test
    fun isNewerVersion_handlesSuffixAndPrefixRobustly() {
        assertTrue(VersionMath.isNewerVersion("v1.2.0-beta", "1.1.0"))
        assertTrue(VersionMath.isNewerVersion("1.0.0", "1.0.0-beta"))
        assertTrue(VersionMath.isNewerVersion("1.0.0", "v1.0.0-rc1"))
        assertTrue(VersionMath.isNewerVersion("1.0.0-rc2", "1.0.0-rc1"))
        assertFalse(VersionMath.isNewerVersion("1.0.0-beta", "1.0.0"))
        assertFalse(VersionMath.isNewerVersion("v1.0.0-rc1", "1.0.0"))
        assertFalse(VersionMath.isNewerVersion("1.0.0-beta", "1.0.0-beta"))
        assertTrue(VersionMath.isNewerVersion("v0.1.0", "0.1.0-beta.1"))
        assertTrue(VersionMath.isNewerVersion("v0.2.0", "0.1.0"))
        assertTrue(VersionMath.isNewerVersion("v0.1.0-rc.10", "0.1.0-rc.2"))
        assertTrue(VersionMath.isNewerVersion("V1.0.0-rc10", "1.0.0-rc2"))
        assertFalse(VersionMath.isNewerVersion("v0.1.0-rc.2", "0.1.0-rc.10"))
        assertFalse(VersionMath.isNewerVersion("v0.1.0+build.1", "0.1.0"))
    }

    @Test
    fun isUpdateAvailable_usesVersionCodeForRollingNightlyTag() {
        assertTrue(VersionMath.isNightlyTag("nightly"))
        assertTrue(VersionMath.isNightlyTag(" NIGHTLY "))
        assertFalse(VersionMath.isNightlyTag("v0.1.1-nightly.20261207"))

        assertTrue(
            VersionMath.isUpdateAvailable(
                remoteTag = "nightly",
                currentVersion = "0.1.1-nightly.20261206.abcdef0",
                remoteVersionCode = 26120718L,
                currentVersionCode = 26120618L,
            )
        )
        assertFalse(
            VersionMath.isUpdateAvailable(
                remoteTag = "nightly",
                currentVersion = "0.1.1-nightly.20261207.abcdef0",
                remoteVersionCode = 26120718L,
                currentVersionCode = 26120718L,
            )
        )
        assertFalse(
            VersionMath.isUpdateAvailable(
                remoteTag = "nightly",
                currentVersion = "0.1.1-nightly.20261207.abcdef0",
                remoteVersionCode = null,
                currentVersionCode = 26120718L,
            )
        )
    }
}
