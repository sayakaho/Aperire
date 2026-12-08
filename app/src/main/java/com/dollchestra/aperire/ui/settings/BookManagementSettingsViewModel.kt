package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BookManagementSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val webDavConfigStore = AppDataRegistry.webDavConfigStore(application)
    private val s3ConfigStore = AppDataRegistry.s3ConfigStore(application)
    private val googleAccountStore = AppDataRegistry.googleAccountStore(application)
    private val oneDriveAccountStore = AppDataRegistry.oneDriveAccountStore(application)

    val settings: StateFlow<BookManagementSettings> = settingsStore.settingsState

    val isWebDavConfigured: StateFlow<Boolean> = webDavConfigStore.configFlow
        .map { it.isValid }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS), false)

    val isS3Configured: StateFlow<Boolean> = s3ConfigStore.configFlow
        .map { it.isValid }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS), false)

    val isGoogleConfigured: StateFlow<Boolean> = googleAccountStore.profileFlow
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS), false)

    val isOneDriveConfigured: StateFlow<Boolean> = oneDriveAccountStore.profileFlow
        .map { it.isConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS), false)

    private val _persistedUris = MutableStateFlow<Set<String>>(emptySet())
    val persistedUris: StateFlow<Set<String>> = _persistedUris.asStateFlow()

    init {
        refreshPersistedUris()
    }

    fun refreshPersistedUris() {
        viewModelScope.launch {
            _persistedUris.value = loadPersistedUris()
        }
    }

    fun addScanDirectory(uri: Uri, onPermissionRevoked: () -> Unit = {}) {
        viewModelScope.launch {
            val granted = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    true
                } catch (e: SecurityException) {
                    Log.w(TAG, "Failed to persist read permission for scan directory", e)
                    false
                }
            }
            if (!granted) {
                onPermissionRevoked()
                return@launch
            }
            try {
                settingsStore.addScanDirectory(uri.toString())
            } catch (e: IOException) {
                Log.w(TAG, "Failed to save scan directory", e)
            }
            _persistedUris.value = loadPersistedUris()
        }
    }

    fun removeScanDirectory(path: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().contentResolver.releasePersistableUriPermission(
                        path.toUri(),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: SecurityException) {
                    Log.w(TAG, "Failed to release persisted URI permission", e)
                }
            }
            try {
                settingsStore.removeScanDirectory(path)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to remove scan directory", e)
            }
            _persistedUris.value = loadPersistedUris()
        }
    }

    fun addCloudScanDirectory(directory: CloudScanDirectory) =
        launchStoreWrite("addCloudScanDirectory") { settingsStore.addCloudScanDirectory(directory) }

    fun removeCloudScanDirectory(directoryId: String) =
        launchStoreWrite("removeCloudScanDirectory") { settingsStore.removeCloudScanDirectory(directoryId) }

    fun addExcludedDirectory(path: String) =
        launchStoreWrite("addExcludedDirectory") { settingsStore.addExcludedDirectory(path) }

    fun removeExcludedDirectory(path: String) =
        launchStoreWrite("removeExcludedDirectory") { settingsStore.removeExcludedDirectory(path) }

    fun toggleExtension(ext: String) =
        launchStoreWrite("toggleExtension") { settingsStore.toggleSupportedExtension(ext) }

    fun setMinFileSizeKb(sizeKb: Int) =
        launchStoreWrite("setMinFileSizeKb") { settingsStore.updateMinFileSizeKb(sizeKb) }

    fun setAutoSyncOnLaunch(enabled: Boolean) =
        launchStoreWrite("setAutoSyncOnLaunch") { settingsStore.updateAutoSyncOnLaunch(enabled) }

    fun setSyncCloudOnRefresh(enabled: Boolean) =
        launchStoreWrite("setSyncCloudOnRefresh") { settingsStore.updateSyncCloudOnRefresh(enabled) }

    fun setSingleFileDirectImport(enabled: Boolean) =
        launchStoreWrite("setSingleFileDirectImport") { settingsStore.updateSingleFileDirectImport(enabled) }

    fun setDiscoverTabVisibility(visibility: DiscoverTabVisibility) =
        launchStoreWrite("setDiscoverTabVisibility") { settingsStore.updateDiscoverTabVisibility(visibility) }

    private suspend fun loadPersistedUris(): Set<String> = withContext(Dispatchers.IO) {
        try {
            getApplication<Application>().contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to query persisted URI permissions", e)
            emptySet()
        }
    }

    private fun launchStoreWrite(action: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update book management setting: $action", e)
            }
        }
    }

    private companion object {
        const val TAG = "BookManagementVM"
    }
}
