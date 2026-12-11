package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.domain.system.UpdateSettings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val DATA_STORE_NAME = "update_settings"
private val Context.updateSettingsDataStore by preferencesDataStore(name = DATA_STORE_NAME)

class UpdateSettingsStore(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.updateSettingsDataStore)

    private object Keys {
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        val AUTO_CHECK_ENABLED = booleanPreferencesKey("auto_check_enabled")
        val LAST_AUTO_CHECK_AT_MS = longPreferencesKey("last_auto_check_at_ms")
        val SKIPPED_RELEASE_KEY = stringPreferencesKey("skipped_release_key")
    }

    val settingsFlow: Flow<UpdateSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val storedChannel = UpdateChannel.fromNameOrDefault(prefs[Keys.UPDATE_CHANNEL])
            val normalizedChannel = if (storedChannel == UpdateChannel.NIGHTLY) {
                UpdateChannel.STABLE
            } else {
                storedChannel
            }
            UpdateSettings(
                channel = normalizedChannel,
                autoCheckEnabled = prefs[Keys.AUTO_CHECK_ENABLED] ?: true,
                lastAutoCheckAtMs = prefs[Keys.LAST_AUTO_CHECK_AT_MS] ?: 0L,
                skippedReleaseKey = prefs[Keys.SKIPPED_RELEASE_KEY]?.takeIf { it.isNotBlank() },
            )
        }
        .distinctUntilChanged()

    suspend fun updateChannel(channel: UpdateChannel) {
        val normalized = if (channel == UpdateChannel.NIGHTLY) UpdateChannel.STABLE else channel
        dataStore.edit { prefs ->
            if (prefs[Keys.UPDATE_CHANNEL] == normalized.name) return@edit
            prefs[Keys.UPDATE_CHANNEL] = normalized.name
            prefs.remove(Keys.LAST_AUTO_CHECK_AT_MS)
            prefs.remove(Keys.SKIPPED_RELEASE_KEY)
        }
    }

    suspend fun setAutoCheckEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            if (prefs[Keys.AUTO_CHECK_ENABLED] == enabled) return@edit
            prefs[Keys.AUTO_CHECK_ENABLED] = enabled
        }
    }

    suspend fun recordAutoCheckTimestamp(timestampMs: Long) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_AUTO_CHECK_AT_MS] = timestampMs.coerceAtLeast(0L)
        }
    }

    suspend fun setSkippedReleaseKey(releaseKey: String?) {
        val normalized = releaseKey?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (normalized == null) {
                prefs.remove(Keys.SKIPPED_RELEASE_KEY)
            } else {
                prefs[Keys.SKIPPED_RELEASE_KEY] = normalized
            }
        }
    }
}
