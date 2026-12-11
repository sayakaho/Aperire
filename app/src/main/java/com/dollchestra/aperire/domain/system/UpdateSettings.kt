package com.dollchestra.aperire.domain.system

data class UpdateSettings(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoCheckEnabled: Boolean = true,
    val lastAutoCheckAtMs: Long = 0L,
    val skippedReleaseKey: String? = null,
) {
    fun effectiveChannel(isNightlyBuild: Boolean): UpdateChannel =
        if (isNightlyBuild) UpdateChannel.NIGHTLY else channel

    fun isAutoCheckDue(nowMs: Long, isNightlyBuild: Boolean): Boolean {
        if (!autoCheckEnabled) return false
        if (lastAutoCheckAtMs <= 0L || nowMs < lastAutoCheckAtMs) return true
        val cooldownMs = if (effectiveChannel(isNightlyBuild) == UpdateChannel.NIGHTLY) {
            NIGHTLY_CHECK_COOLDOWN_MS
        } else {
            STANDARD_CHECK_COOLDOWN_MS
        }
        return nowMs - lastAutoCheckAtMs >= cooldownMs
    }

    fun isReleaseSkipped(releaseKey: String): Boolean =
        !skippedReleaseKey.isNullOrBlank() && skippedReleaseKey == releaseKey

    companion object {
        const val STANDARD_CHECK_COOLDOWN_MS: Long = 24L * 60L * 60L * 1_000L
        const val NIGHTLY_CHECK_COOLDOWN_MS: Long = 12L * 60L * 60L * 1_000L
    }
}
