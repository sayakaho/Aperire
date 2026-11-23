package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookManagementSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BookManagementSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookManagementSettingsStore(application)

    val settings: StateFlow<BookManagementSettings> = settingsStore.settingsState

    private val _persistedUris = MutableStateFlow<Set<String>>(emptySet())
    val persistedUris: StateFlow<Set<String>> = _persistedUris.asStateFlow()

    init {
        refreshPersistedUris()
    }

    fun refreshPersistedUris() {
        viewModelScope.launch {
            val uris = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.persistedUriPermissions
                        .filter { it.isReadPermission }
                        .map { it.uri.toString() }
                        .toSet()
                }.getOrNull() ?: emptySet()
            }
            _persistedUris.value = uris
        }
    }

    fun addScanDirectory(path: String) {
        refreshPersistedUris()
        viewModelScope.launch {
            runCatching {
                settingsStore.addScanDirectory(path)
                refreshPersistedUris()
            }
        }
    }

    fun removeScanDirectory(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(path)
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            runCatching {
                settingsStore.removeScanDirectory(path)
                refreshPersistedUris()
            }
        }
    }

    fun addExcludedDirectory(path: String) {
        viewModelScope.launch {
            runCatching {
                settingsStore.addExcludedDirectory(path)
            }
        }
    }

    fun removeExcludedDirectory(path: String) {
        viewModelScope.launch {
            runCatching {
                settingsStore.removeExcludedDirectory(path)
            }
        }
    }

    fun toggleExtension(ext: String) {
        viewModelScope.launch {
            runCatching {
                settingsStore.toggleSupportedExtension(ext)
            }
        }
    }

    fun setMinFileSizeKb(sizeKb: Int) {
        viewModelScope.launch {
            runCatching {
                settingsStore.updateMinFileSizeKb(sizeKb)
            }
        }
    }

    fun setAutoSyncOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                settingsStore.updateAutoSyncOnLaunch(enabled)
            }
        }
    }

    fun setSyncCloudOnRefresh(enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                settingsStore.updateSyncCloudOnRefresh(enabled)
            }
        }
    }

    fun setSingleFileDirectImport(enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                settingsStore.updateSingleFileDirectImport(enabled)
            }
        }
    }
}
