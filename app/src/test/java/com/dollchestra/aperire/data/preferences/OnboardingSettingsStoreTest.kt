package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnboardingSettingsStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OnboardingSettingsStore(context).reset()
    }

    @Test
    fun freshInstallDefaultsToNotCompleted() {
        val store = OnboardingSettingsStore(context)

        assertFalse(OnboardingSettingsStore.isCompletedSync(context))
        assertFalse(store.isCompleted.value)
    }

    @Test
    fun markCompletedPersistsAcrossStoreInstances() {
        val store = OnboardingSettingsStore(context)

        store.markCompleted()

        assertTrue(store.isCompleted.value)
        assertTrue(OnboardingSettingsStore.isCompletedSync(context))
        assertTrue(OnboardingSettingsStore(context).isCompleted.value)
    }

    @Test
    fun resetClearsCompletedFlag() {
        val store = OnboardingSettingsStore(context)
        store.markCompleted()

        store.reset()

        assertFalse(store.isCompleted.value)
        assertFalse(OnboardingSettingsStore.isCompletedSync(context))
    }
}
