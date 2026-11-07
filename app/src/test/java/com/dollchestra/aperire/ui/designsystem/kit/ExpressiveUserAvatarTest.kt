package com.dollchestra.aperire.ui.designsystem.kit

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressiveUserAvatarTest {

    @Test
    fun normalizeAvatarUrl_whenGoogleDefaultSize_upgradesToHighRes() {
        val original = "https://lh3.googleusercontent.com/a/ACg8ocL12345=s96-c"
        val normalized = normalizeAvatarUrl(original, targetSizePx = 384)
        assertEquals("https://lh3.googleusercontent.com/a/ACg8ocL12345=s384-c", normalized)
    }

    @Test
    fun normalizeAvatarUrl_whenGoogleWithExtendedFlags_upgradesToHighRes() {
        val original = "https://lh3.googleusercontent.com/a/ACg8ocL12345=s120-c-rp-mo"
        val normalized = normalizeAvatarUrl(original, targetSizePx = 384)
        assertEquals("https://lh3.googleusercontent.com/a/ACg8ocL12345=s384-c", normalized)
    }

    @Test
    fun normalizeAvatarUrl_whenGoogleWithoutEqualsParam_appendsSizeParam() {
        val original = "https://lh3.googleusercontent.com/a/ACg8ocL12345"
        val normalized = normalizeAvatarUrl(original, targetSizePx = 384)
        assertEquals("https://lh3.googleusercontent.com/a/ACg8ocL12345=s384-c", normalized)
    }

    @Test
    fun normalizeAvatarUrl_whenNonGoogleUrl_keepsOriginal() {
        val original = "https://example.com/custom/avatar.png"
        val normalized = normalizeAvatarUrl(original, targetSizePx = 384)
        assertEquals(original, normalized)
    }
}
