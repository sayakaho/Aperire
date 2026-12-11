package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSettingsTest {

    @Test
    fun isAutoCheckDue_returnsTrueOnFirstCheckWhenEnabled() {
        val settings = UpdateSettings()
        assertTrue(settings.isAutoCheckDue(nowMs = 1_000L, isNightlyBuild = false))
    }

    @Test
    fun isAutoCheckDue_returnsFalseWhenAutoCheckDisabled() {
        val settings = UpdateSettings(autoCheckEnabled = false, lastAutoCheckAtMs = 0L)
        assertFalse(settings.isAutoCheckDue(nowMs = 10_000L, isNightlyBuild = false))
        assertFalse(settings.isAutoCheckDue(nowMs = 10_000L, isNightlyBuild = true))
    }

    @Test
    fun isAutoCheckDue_respects24HourCooldownForStableAndPreview() {
        val lastCheck = 1_000_000L
        val settings = UpdateSettings(
            channel = UpdateChannel.PREVIEW,
            autoCheckEnabled = true,
            lastAutoCheckAtMs = lastCheck,
        )

        assertFalse(
            settings.isAutoCheckDue(
                nowMs = lastCheck + UpdateSettings.STANDARD_CHECK_COOLDOWN_MS - 1L,
                isNightlyBuild = false,
            )
        )
        assertTrue(
            settings.isAutoCheckDue(
                nowMs = lastCheck + UpdateSettings.STANDARD_CHECK_COOLDOWN_MS,
                isNightlyBuild = false,
            )
        )
    }

    @Test
    fun isAutoCheckDue_respects12HourCooldownForNightlyBuild() {
        val lastCheck = 1_000_000L
        val settings = UpdateSettings(
            channel = UpdateChannel.STABLE,
            autoCheckEnabled = true,
            lastAutoCheckAtMs = lastCheck,
        )

        assertEquals(UpdateChannel.NIGHTLY, settings.effectiveChannel(isNightlyBuild = true))
        assertFalse(
            settings.isAutoCheckDue(
                nowMs = lastCheck + UpdateSettings.NIGHTLY_CHECK_COOLDOWN_MS - 1L,
                isNightlyBuild = true,
            )
        )
        assertTrue(
            settings.isAutoCheckDue(
                nowMs = lastCheck + UpdateSettings.NIGHTLY_CHECK_COOLDOWN_MS,
                isNightlyBuild = true,
            )
        )
    }

    @Test
    fun isAutoCheckDue_recoversWhenSystemClockMovesBackward() {
        val settings = UpdateSettings(
            autoCheckEnabled = true,
            lastAutoCheckAtMs = 5_000_000L,
        )
        assertTrue(settings.isAutoCheckDue(nowMs = 1_000_000L, isNightlyBuild = false))
    }

    @Test
    fun isReleaseSkipped_matchesExactNonBlankKey() {
        val settings = UpdateSettings(skippedReleaseKey = "v0.2.0")
        assertTrue(settings.isReleaseSkipped("v0.2.0"))
        assertFalse(settings.isReleaseSkipped("v0.3.0"))
        assertFalse(UpdateSettings(skippedReleaseKey = null).isReleaseSkipped("v0.2.0"))
    }
}
