package com.dollchestra.aperire.data.preferences

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import com.dollchestra.aperire.domain.system.AppLanguage
import java.util.Locale

private const val LANGUAGE_PREFS_NAME = "app_language_settings"
private const val KEY_APP_LANGUAGE = "app_language_tag"

class AppLanguageStore(context: Context) {
    private val appContext: Context = context.applicationContext

    @Volatile
    private var cachedLanguage: AppLanguage? = null

    fun peekCached(): AppLanguage? = cachedLanguage

    fun warmup() {
        if (cachedLanguage == null) {
            cachedLanguage = readCurrent()
        }
    }

    fun readCurrent(): AppLanguage {
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = appContext.getSystemService(LocaleManager::class.java)
            if (localeManager != null) {
                AppLanguage.fromTag(localeManager.applicationLocales.toLanguageTags())
            } else {
                readLegacyPreference(appContext)
            }
        } else {
            readLegacyPreference(appContext)
        }
        cachedLanguage = resolved
        return resolved
    }

    /**
     * 应用用户选择的界面语言。
     *
     * 返回 `true` 表示调用方需重建当前 Activity 以生效（仅 API 31–32）。
     */
    fun apply(language: AppLanguage): Boolean {
        cachedLanguage = language
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = appContext.getSystemService(LocaleManager::class.java)
            localeManager?.applicationLocales = if (language.tag.isEmpty()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.tag)
            }
            return false
        }

        appContext.getSharedPreferences(LANGUAGE_PREFS_NAME, Context.MODE_PRIVATE)
            .edit {
                putString(KEY_APP_LANGUAGE, language.tag)
            }
        return true
    }

    companion object {
        fun wrapContext(base: Context): Context {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return base
            }
            val language = readLegacyPreference(base)
            if (language.tag.isEmpty()) {
                return base
            }
            val locale = Locale.forLanguageTag(language.tag)
            val config = Configuration(base.resources.configuration).apply {
                setLocale(locale)
                setLayoutDirection(locale)
            }
            return base.createConfigurationContext(config)
        }

        private fun readLegacyPreference(context: Context): AppLanguage {
            val prefs = context.getSharedPreferences(LANGUAGE_PREFS_NAME, Context.MODE_PRIVATE)
            return AppLanguage.fromTag(prefs.getString(KEY_APP_LANGUAGE, null))
        }
    }
}
