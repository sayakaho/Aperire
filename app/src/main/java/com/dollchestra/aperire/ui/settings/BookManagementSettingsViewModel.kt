package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.library.BookManagementSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

sealed interface DirectoryScanEvent {
    data class Completed(val count: Int, val timestamp: Long = System.currentTimeMillis()) : DirectoryScanEvent
    data object PermissionRevoked : DirectoryScanEvent
    data class Failed(val reason: String) : DirectoryScanEvent
}

class BookManagementSettingsViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val SCAN_TIMEOUT_MILLIS = 300_000L
        private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _activeScanning = MutableStateFlow(false)
        private val _lastScanEvent = MutableStateFlow<DirectoryScanEvent?>(null)
        private val _scanEvent = MutableSharedFlow<DirectoryScanEvent>()
    }

    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)
    private val settingsStore = AppDataRegistry.bookManagementSettingsStore(application)

    val settings: StateFlow<BookManagementSettings> = settingsStore.settingsState

    val isScanning: StateFlow<Boolean> = _activeScanning.asStateFlow()
    val lastScanResult: StateFlow<DirectoryScanEvent?> = _lastScanEvent.asStateFlow()

    val scanEvent: SharedFlow<DirectoryScanEvent> = _scanEvent.asSharedFlow()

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

    fun setAutoScanOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                settingsStore.updateAutoScanOnLaunch(enabled)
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

    fun triggerScanNow() {
        if (_activeScanning.value) return
        backgroundScope.launch {
            _activeScanning.value = true
            try {
                withTimeout(SCAN_TIMEOUT_MILLIS) {
                    val currentSettings = settingsStore.settingsFlow.first()
                    val count = bookLibraryService.scanAndImport(currentSettings)
                    val now = System.currentTimeMillis()
                    settingsStore.updateLastScanTimestamp(now)
                    val event = DirectoryScanEvent.Completed(count, now)
                    _lastScanEvent.value = event
                    _scanEvent.emit(event)
                }
            } catch (e: TimeoutCancellationException) {
                val event = DirectoryScanEvent.Failed("Timeout")
                _lastScanEvent.value = event
                _scanEvent.emit(event)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                val event = DirectoryScanEvent.PermissionRevoked
                _lastScanEvent.value = event
                _scanEvent.emit(event)
            } catch (_: StoragePermissionRevokedException) {
                val event = DirectoryScanEvent.PermissionRevoked
                _lastScanEvent.value = event
                _scanEvent.emit(event)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                val event = DirectoryScanEvent.Failed(e.message ?: "Unknown error")
                _lastScanEvent.value = event
                _scanEvent.emit(event)
            } finally {
                _activeScanning.value = false
            }
        }
    }
}
