package com.dollchestra.aperire.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.model.SyncSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.syncSettingsDataStore by preferencesDataStore(name = "sync_settings")

class SyncSettingsStore(private val context: Context) {

    private object Keys {
        val SYNC_READING_PROGRESS = booleanPreferencesKey("sync_reading_progress")
        val SYNC_ANNOTATIONS = booleanPreferencesKey("sync_annotations")
        val SYNC_CATEGORIES = booleanPreferencesKey("sync_categories")
        val SYNC_HISTORY = booleanPreferencesKey("sync_history")
        val SYNC_SETTINGS = booleanPreferencesKey("sync_settings")
        val SYNC_BOOK_FILES = booleanPreferencesKey("sync_book_files")
        val SYNC_BOOK_FILES_WIFI_ONLY = booleanPreferencesKey("sync_book_files_wifi_only")
    }

    val settingsFlow: Flow<SyncSettings> = context.syncSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            SyncSettings(
                syncReadingProgress = prefs[Keys.SYNC_READING_PROGRESS] ?: true,
                syncAnnotations = prefs[Keys.SYNC_ANNOTATIONS] ?: true,
                syncCategories = prefs[Keys.SYNC_CATEGORIES] ?: true,
                syncHistory = prefs[Keys.SYNC_HISTORY] ?: true,
                syncSettings = prefs[Keys.SYNC_SETTINGS] ?: false,
                syncBookFiles = prefs[Keys.SYNC_BOOK_FILES] ?: false,
                syncBookFilesWifiOnly = prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] ?: true
            )
        }

    suspend fun updateSyncReadingProgress(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_READING_PROGRESS] = enabled
        }
    }

    suspend fun updateSyncAnnotations(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_ANNOTATIONS] = enabled
        }
    }

    suspend fun updateSyncCategories(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_CATEGORIES] = enabled
        }
    }

    suspend fun updateSyncHistory(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_HISTORY] = enabled
        }
    }

    suspend fun updateSyncSettings(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_SETTINGS] = enabled
        }
    }

    suspend fun updateSyncBookFiles(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_BOOK_FILES] = enabled
        }
    }

    suspend fun updateSyncBookFilesWifiOnly(enabled: Boolean) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SYNC_BOOK_FILES_WIFI_ONLY] = enabled
        }
    }
}
