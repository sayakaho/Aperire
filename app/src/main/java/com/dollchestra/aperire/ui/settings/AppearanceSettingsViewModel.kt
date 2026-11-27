package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = AppDataRegistry.appearanceSettingsStore(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsState

    private val _currentLanguage = MutableStateFlow(cachedAppLanguage ?: AppLanguage.System)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    init {
        if (cachedAppLanguage == null) {
            viewModelScope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    getCurrentAppLanguage(application)
                }
                cachedAppLanguage = resolved
                _currentLanguage.value = resolved
            }
        }
    }

    fun setDarkMode(mode: DarkModePreference) {
        viewModelScope.launch {
            try {
                appearanceStore.updateDarkMode(mode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setAmoledDark(enabled: Boolean) {
        viewModelScope.launch {
            try {
                appearanceStore.updateAmoledDark(enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setSeedColor(hex: String) {
        viewModelScope.launch {
            try {
                appearanceStore.updateSeedColor(hex)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setTertiarySeedColor(hex: String?) {
        viewModelScope.launch {
            try {
                appearanceStore.updateTertiarySeedColor(hex)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setPaletteStyle(style: PaletteStylePreference) {
        viewModelScope.launch {
            try {
                appearanceStore.updatePaletteStyle(style)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setSpecVersion(version: ColorSpecVersion) {
        viewModelScope.launch {
            try {
                appearanceStore.updateSpecVersion(version)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setContrastLevel(level: ContrastLevelPreference) {
        viewModelScope.launch {
            try {
                appearanceStore.updateContrastLevel(level)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun setLanguage(language: AppLanguage) {
        cachedAppLanguage = language
        _currentLanguage.value = language
        applyAppLanguage(getApplication(), language)
    }
}

private const val LANGUAGE_PREFS_NAME = "app_language_settings"
private const val KEY_APP_LANGUAGE = "app_language_tag"

@Volatile
private var cachedAppLanguage: AppLanguage? = null

internal fun warmupCurrentAppLanguage(context: Context) {
    if (cachedAppLanguage == null) {
        cachedAppLanguage = getCurrentAppLanguage(context.applicationContext)
    }
}

internal fun getCurrentAppLanguage(context: Context): AppLanguage {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        val tags = localeManager?.applicationLocales?.toLanguageTags()
        val lang = AppLanguage.fromTag(tags)
        if (lang != AppLanguage.System) return lang
    }
    val prefs = context.getSharedPreferences(LANGUAGE_PREFS_NAME, Context.MODE_PRIVATE)
    val savedTag = prefs.getString(KEY_APP_LANGUAGE, null)
    return AppLanguage.fromTag(savedTag)
}

internal fun applyAppLanguage(context: Context, language: AppLanguage) {
    context.getSharedPreferences(LANGUAGE_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            putString(KEY_APP_LANGUAGE, language.tag)
        }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        localeManager?.applicationLocales = if (language.tag.isEmpty()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(language.tag)
        }
    } else {
        try {
            val appCompatDelegateClass = Class.forName("androidx.appcompat.app.AppCompatDelegate")
            val localeListCompatClass = Class.forName("androidx.core.os.LocaleListCompat")
            val forLanguageTags = localeListCompatClass.getMethod("forLanguageTags", String::class.java)
            val emptyLocaleList = localeListCompatClass.getMethod("getEmptyLocaleList")
            val setApplicationLocales = appCompatDelegateClass.getMethod("setApplicationLocales", localeListCompatClass)

            val locales = if (language.tag.isEmpty()) {
                emptyLocaleList.invoke(null)
            } else {
                forLanguageTags.invoke(null, language.tag)
            }
            setApplicationLocales.invoke(null, locales)
        } catch (_: Throwable) {
            val locale = if (language.tag.isEmpty()) Locale.getDefault() else Locale.forLanguageTag(language.tag)
            val res = context.resources
            val config = res.configuration
            config.setLocale(locale)
            @Suppress("DEPRECATION")
            res.updateConfiguration(config, res.displayMetrics)
        }
    }
}
