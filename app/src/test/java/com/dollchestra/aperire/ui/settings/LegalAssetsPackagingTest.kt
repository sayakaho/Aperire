package com.dollchestra.aperire.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LegalAssetsPackagingTest {

    @Test
    fun packagedLegalAssets_existAndAreReadableOffline() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val license = context.assets.open("legal/LICENSE").bufferedReader().use { it.readText() }
        val privacy = context.assets.open("legal/PRIVACY.md").bufferedReader().use { it.readText() }

        assertTrue(license.contains("GNU GENERAL PUBLIC LICENSE"))
        assertTrue(privacy.contains("Privacy Policy for Aperire"))
    }
}
