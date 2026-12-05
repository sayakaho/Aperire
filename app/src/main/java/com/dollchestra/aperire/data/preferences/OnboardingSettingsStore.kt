package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val ONBOARDING_PREFS_NAME = "onboarding_settings"
private const val KEY_COMPLETED = "completed"

class OnboardingSettingsStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)

    private val _isCompleted = MutableStateFlow(prefs.getBoolean(KEY_COMPLETED, false))
    val isCompleted: StateFlow<Boolean> = _isCompleted.asStateFlow()

    fun markCompleted() {
        if (_isCompleted.value) return
        prefs.edit { putBoolean(KEY_COMPLETED, true) }
        _isCompleted.value = true
    }

    fun reset() {
        prefs.edit { putBoolean(KEY_COMPLETED, false) }
        _isCompleted.value = false
    }

    companion object {
        fun isCompletedSync(context: Context): Boolean {
            return context.applicationContext
                .getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_COMPLETED, false)
        }
    }
}
