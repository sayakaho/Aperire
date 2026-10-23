package com.dollchestra.aperire.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit

/**
 * DataStore Preferences 泛型更新辅助工具，消除重复的 edit 样板代码。
 */
suspend fun <T> DataStore<Preferences>.set(key: Preferences.Key<T>, value: T) {
    edit { preferences ->
        preferences[key] = value
    }
}

suspend fun DataStore<Preferences>.batch(action: MutablePreferences.() -> Unit) {
    edit(action)
}
