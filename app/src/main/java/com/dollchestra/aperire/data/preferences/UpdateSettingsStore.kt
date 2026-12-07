package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.UpdateChannel
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val DATA_STORE_NAME = "update_settings"
private val Context.updateSettingsDataStore by preferencesDataStore(name = DATA_STORE_NAME)

class UpdateSettingsStore(context: Context) {
    private val appContext: Context = context.applicationContext

    private object Keys {
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
    }

    val channelFlow: Flow<UpdateChannel> = appContext.updateSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val stored = UpdateChannel.fromNameOrDefault(prefs[Keys.UPDATE_CHANNEL])
            if (stored == UpdateChannel.NIGHTLY) UpdateChannel.STABLE else stored
        }
        .distinctUntilChanged()

    suspend fun updateChannel(channel: UpdateChannel) {
        val normalized = if (channel == UpdateChannel.NIGHTLY) UpdateChannel.STABLE else channel
        appContext.updateSettingsDataStore.edit { prefs ->
            if (prefs[Keys.UPDATE_CHANNEL] == normalized.name) return@edit
            prefs[Keys.UPDATE_CHANNEL] = normalized.name
        }
    }
}
