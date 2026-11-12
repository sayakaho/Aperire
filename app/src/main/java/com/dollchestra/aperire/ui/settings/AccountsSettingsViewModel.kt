package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleSignInResult
import com.dollchestra.aperire.data.remote.sync.CloudAutoSyncManager
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.domain.system.AutoSyncInterval
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.UserProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.copyFromDataScope
import com.dollchestra.aperire.domain.system.resolveUserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

sealed interface SyncServiceState {
    data object Disconnected : SyncServiceState
    data object Connecting : SyncServiceState
    data class Connected(val lastVerifiedTime: Long = System.currentTimeMillis()) : SyncServiceState
    data class Error(val message: String, val timestamp: Long = System.currentTimeMillis()) : SyncServiceState
}

data class UiMessage(
    @param:StringRes val resId: Int,
    val arg: String? = null
)

sealed interface AccountTaskState {
    data object Idle : AccountTaskState
    data object TestingConnection : AccountTaskState
    data object Uploading : AccountTaskState
    data object Syncing : AccountTaskState
    data object GoogleSigningIn : AccountTaskState
}

data class AccountsUiState(
    val userProfile: UserProfile = UserProfile(),
    val selectedService: CloudServiceType = CloudServiceType.WebDAV,
    val draftConfig: WebDavConfig = WebDavConfig(),
    val savedConfig: WebDavConfig = WebDavConfig(),
    val googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    val syncSettings: SyncSettings = SyncSettings(),
    val webDavState: SyncServiceState = SyncServiceState.Disconnected,
    val googleDriveState: SyncServiceState = SyncServiceState.Disconnected,
    val lastUploadTime: Long = 0L,
    val lastSyncTime: Long = 0L,
    val taskState: AccountTaskState = AccountTaskState.Idle,
    val userMessage: UiMessage? = null,
    val pendingAuthIntent: PendingIntent? = null
) {
    val config: WebDavConfig get() = draftConfig
    val connectionState: SyncServiceState get() = webDavState

    val currentServiceState: SyncServiceState
        get() = when (selectedService) {
            CloudServiceType.WebDAV -> webDavState
            CloudServiceType.GoogleDrive -> googleDriveState
        }
}

class AccountsSettingsViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    private val repository: CloudSyncRepository,
    private val webDavConfigStore: WebDavConfigStore = AppDataRegistry.webDavConfigStore(application),
    private val googleAccountStore: GoogleAccountStore = AppDataRegistry.googleAccountStore(application),
    private val syncSettingsStore: SyncSettingsStore = AppDataRegistry.syncSettingsStore(application),
    private val googleAuthManager: GoogleAuthManager = AppDataRegistry.googleAuthManager(application),
    private val cloudAutoSyncManager: CloudAutoSyncManager = AppDataRegistry.cloudAutoSyncManager(application)
) : AndroidViewModel(application) {

    constructor(
        application: Application,
        savedStateHandle: SavedStateHandle
    ) : this(
        application = application,
        savedStateHandle = savedStateHandle,
        repository = AppDataRegistry.cloudSyncRepository(application)
    )

    internal val webDavMutex = Mutex()
    internal val googleMutex = Mutex()

    private val stateJson = Json { ignoreUnknownKeys = true }

    private val _selectedService = MutableStateFlow(CloudServiceType.WebDAV)
    private val _draftConfig = MutableStateFlow(WebDavConfig())
    private val _taskState = MutableStateFlow<AccountTaskState>(AccountTaskState.Idle)
    private val _userMessage = MutableStateFlow<UiMessage?>(null)
    private val _webDavState = MutableStateFlow<SyncServiceState>(SyncServiceState.Disconnected)
    private val _googleDriveState = MutableStateFlow<SyncServiceState>(SyncServiceState.Disconnected)
    private val _pendingAuthIntent = MutableStateFlow<PendingIntent?>(null)
    private var isDraftInitialized = false

    private var pendingGoogleProfile: GoogleAccountProfile?
        get() = savedStateHandle.get<String>(KEY_PENDING_GOOGLE_PROFILE)?.let { raw ->
            runCatching { stateJson.decodeFromString(GoogleAccountProfile.serializer(), raw) }.getOrNull()
        }
        set(value) {
            if (value == null) {
                savedStateHandle.remove<String>(KEY_PENDING_GOOGLE_PROFILE)
            } else {
                savedStateHandle[KEY_PENDING_GOOGLE_PROFILE] =
                    stateJson.encodeToString(GoogleAccountProfile.serializer(), value)
            }
        }

    init {
        viewModelScope.launch {
            webDavConfigStore.configFlow.collect { saved ->
                if (!isDraftInitialized) {
                    _draftConfig.value = saved
                    isDraftInitialized = true
                }
                if (_webDavState.value !is SyncServiceState.Error && _webDavState.value !is SyncServiceState.Connecting) {
                    _webDavState.value = if (saved.isValid) SyncServiceState.Connected() else SyncServiceState.Disconnected
                }
            }
        }
        viewModelScope.launch {
            googleAccountStore.profileFlow.collect { profile ->
                if (_googleDriveState.value !is SyncServiceState.Error && _googleDriveState.value !is SyncServiceState.Connecting) {
                    _googleDriveState.value = if (profile.isConfigured) SyncServiceState.Connected() else SyncServiceState.Disconnected
                }
            }
        }
    }

    val uiState: StateFlow<AccountsUiState> = combine(
        combine(
            _selectedService,
            _draftConfig,
            _webDavState,
        ) { service, draft, davState ->
            Triple(service, draft, davState)
        },
        combine(
            _googleDriveState,
            googleAccountStore.profileFlow,
            webDavConfigStore.configFlow
        ) { gState, google, savedConfig ->
            Triple(gState, google, savedConfig)
        },
        combine(
            webDavConfigStore.lastUploadTimeFlow,
            webDavConfigStore.lastSyncTimeFlow,
            googleAccountStore.lastUploadTimeFlow,
            googleAccountStore.lastSyncTimeFlow
        ) { webDavUp, webDavSync, googleUp, googleSync ->
            Tuple4(webDavUp, webDavSync, googleUp, googleSync)
        },
        combine(
            _taskState,
            _userMessage,
            _pendingAuthIntent,
            syncSettingsStore.settingsFlow
        ) { taskState, msg, authIntent, syncSettings ->
            Tuple4(taskState, msg, authIntent, syncSettings)
        }
    ) { (service, draft, davState), (gState, google, savedConfig), times, (taskState, msg, authIntent, syncSettings) ->
        val profile = resolveUserProfile(google, savedConfig)
        val isGoogleSelected = service == CloudServiceType.GoogleDrive
        AccountsUiState(
            userProfile = profile,
            selectedService = service,
            draftConfig = draft,
            savedConfig = savedConfig,
            googleProfile = google,
            syncSettings = syncSettings,
            webDavState = davState,
            googleDriveState = gState,
            lastUploadTime = if (isGoogleSelected) times.c else times.a,
            lastSyncTime = if (isGoogleSelected) times.d else times.b,
            taskState = taskState,
            userMessage = msg,
            pendingAuthIntent = authIntent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AccountsUiState()
    )

    fun onSelectCloudService(service: CloudServiceType) {
        _selectedService.value = service
    }

    fun onServerUrlChange(url: String) {
        isDraftInitialized = true
        _draftConfig.value = _draftConfig.value.copy(serverUrl = url)
    }

    fun onUsernameChange(username: String) {
        isDraftInitialized = true
        _draftConfig.value = _draftConfig.value.copy(username = username)
    }

    fun onPasswordChange(password: String) {
        isDraftInitialized = true
        _draftConfig.value = _draftConfig.value.copy(password = password)
    }

    fun onRootDirChange(dir: String) {
        isDraftInitialized = true
        _draftConfig.value = _draftConfig.value.copy(rootDirectory = dir)
    }

    fun updateSyncScope(scope: DataScopeOptions) {
        viewModelScope.launch {
            val current = uiState.value.syncSettings
            syncSettingsStore.updateSettings(current.copyFromDataScope(scope))
        }
    }

    fun updateAutoSyncScope(scope: DataScopeOptions) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncScope(scope)
        }
    }

    fun setSyncBookFiles(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncBookFiles(enabled)
        }
    }

    fun setSyncBookFilesWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncBookFilesWifiOnly(enabled)
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncEnabled(enabled)
            cloudAutoSyncManager.syncWorkSchedule()
        }
    }

    fun setAutoSyncOnAppStart(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncOnAppStart(enabled)
        }
    }

    fun setAutoSyncOnExitReader(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncOnExitReader(enabled)
        }
    }

    fun setAutoSyncWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncWifiOnly(enabled)
            cloudAutoSyncManager.syncWorkSchedule()
        }
    }

    fun setAutoSyncInterval(interval: AutoSyncInterval) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncInterval(interval)
            cloudAutoSyncManager.syncWorkSchedule()
        }
    }

    fun saveConfig() {
        viewModelScope.launch {
            webDavMutex.withLock {
                val draft = _draftConfig.value
                webDavConfigStore.updateConfig(draft)
                _webDavState.value = SyncServiceState.Connected()
                _userMessage.value = UiMessage(R.string.accounts_msg_config_saved)
                cloudAutoSyncManager.syncWorkSchedule()
            }
        }
    }

    fun clearConfig() {
        viewModelScope.launch {
            webDavMutex.withLock {
                webDavConfigStore.clearConfig()
                _draftConfig.value = WebDavConfig()
                _webDavState.value = SyncServiceState.Disconnected
                _userMessage.value = UiMessage(R.string.accounts_msg_config_cleared)
                cloudAutoSyncManager.syncWorkSchedule()
            }
        }
    }

    fun testConnection() {
        if (_taskState.value != AccountTaskState.Idle) return
        val draft = _draftConfig.value
        if (!draft.isValid) {
            _userMessage.value = UiMessage(R.string.accounts_msg_config_incomplete)
            return
        }
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.TestingConnection)) return

        viewModelScope.launch {
            webDavMutex.withLock {
                val currentDraft = _draftConfig.value
                if (!currentDraft.isValid) {
                    _taskState.value = AccountTaskState.Idle
                    _userMessage.value = UiMessage(R.string.accounts_msg_config_incomplete)
                    return@withLock
                }
                _webDavState.value = SyncServiceState.Connecting
                try {
                    val result = repository.testWebDavConnection(currentDraft)
                    result.onSuccess {
                        _webDavState.value = SyncServiceState.Connected()
                        _userMessage.value = UiMessage(R.string.accounts_msg_connection_ok)
                        webDavConfigStore.updateConfig(currentDraft)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        val errorMsg = err.localizedMessage ?: err.message ?: "未知错误"
                        _webDavState.value = SyncServiceState.Error(errorMsg)
                        _userMessage.value = UiMessage(R.string.accounts_msg_connection_failed, errorMsg)
                    }
                } catch (e: CancellationException) {
                    _webDavState.value = SyncServiceState.Disconnected
                    throw e
                } finally {
                    _taskState.value = AccountTaskState.Idle
                }
            }
        }
    }

    fun signInGoogle(activityContext: Context) {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.GoogleSigningIn)) return
        viewModelScope.launch {
            googleMutex.withLock {
                _googleDriveState.value = SyncServiceState.Connecting
                try {
                    val result = googleAuthManager.signIn(activityContext)
                    result.onSuccess { signInResult ->
                        when (signInResult) {
                            is GoogleSignInResult.Success -> {
                                pendingGoogleProfile = null
                                googleAccountStore.saveProfile(signInResult.profile)
                                _googleDriveState.value = SyncServiceState.Connected()
                                _userMessage.value = UiMessage(R.string.accounts_msg_google_signed_in)
                                cloudAutoSyncManager.syncWorkSchedule()
                            }
                            is GoogleSignInResult.NeedsResolution -> {
                                pendingGoogleProfile = signInResult.profile
                                _pendingAuthIntent.value = signInResult.pendingIntent
                            }
                        }
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        if (err !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                            val errorMsg = err.localizedMessage ?: err.message ?: "未知错误"
                            _googleDriveState.value = SyncServiceState.Error(errorMsg)
                            _userMessage.value = UiMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
                        } else {
                            _googleDriveState.value = SyncServiceState.Disconnected
                        }
                    }
                } catch (e: CancellationException) {
                    _googleDriveState.value = SyncServiceState.Disconnected
                    throw e
                } finally {
                    _taskState.value = AccountTaskState.Idle
                }
            }
        }
    }

    fun onDriveAuthorizationResult(isSuccess: Boolean) {
        val profile = pendingGoogleProfile
        pendingGoogleProfile = null
        _pendingAuthIntent.value = null
        if (isSuccess && profile == null) return

        viewModelScope.launch {
            googleMutex.withLock {
                if (isSuccess && profile != null) {
                    googleAccountStore.saveProfile(profile)
                    _googleDriveState.value = SyncServiceState.Connected()
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_signed_in)
                    cloudAutoSyncManager.syncWorkSchedule()
                } else {
                    val errorMsg = "Google Drive 授权未完成"
                    _googleDriveState.value = SyncServiceState.Error(errorMsg)
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
                }
            }
        }
    }

    fun onPendingAuthIntentConsumed() {
        _pendingAuthIntent.value = null
    }

    fun signOutGoogle() {
        pendingGoogleProfile = null
        viewModelScope.launch {
            googleMutex.withLock {
                googleAuthManager.signOut()
                googleAccountStore.clearProfile()
                _googleDriveState.value = SyncServiceState.Disconnected
                _userMessage.value = UiMessage(R.string.accounts_msg_google_signed_out)
                cloudAutoSyncManager.syncWorkSchedule()
            }
        }
    }

    fun uploadSnapshot() {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.Uploading)) return
        viewModelScope.launch {
            try {
                val service = _selectedService.value
                if (service == CloudServiceType.GoogleDrive && !googleAccountStore.profileFlow.first().isConfigured) {
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_required)
                    return@launch
                }
                val result = repository.upload(service)
                result.onSuccess {
                    val messageRes = if (service == CloudServiceType.GoogleDrive) {
                        R.string.accounts_msg_upload_google_ok
                    } else {
                        R.string.accounts_msg_upload_ok
                    }
                    _userMessage.value = UiMessage(messageRes)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    _userMessage.value = UiMessage(R.string.accounts_msg_upload_failed, err.describe())
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun syncSnapshot() {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.Syncing)) return
        viewModelScope.launch {
            try {
                val service = _selectedService.value
                if (service == CloudServiceType.GoogleDrive && !googleAccountStore.profileFlow.first().isConfigured) {
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_required)
                    return@launch
                }
                val result = repository.pull(service)
                result.onSuccess { content ->
                    val messageRes = if (service == CloudServiceType.GoogleDrive) {
                        if (content.isNullOrBlank()) {
                            R.string.accounts_msg_sync_google_empty
                        } else {
                            R.string.accounts_msg_sync_google_ok
                        }
                    } else {
                        R.string.accounts_msg_sync_ok
                    }
                    _userMessage.value = UiMessage(messageRes)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val messageRes = if (service == CloudServiceType.GoogleDrive) {
                        R.string.accounts_msg_sync_google_failed
                    } else {
                        R.string.accounts_msg_sync_failed
                    }
                    _userMessage.value = UiMessage(messageRes, err.describe())
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    private companion object {
        const val KEY_PENDING_GOOGLE_PROFILE = "pending_google_profile"
    }
}

private fun Throwable.describe(): String = when (this) {
    is RemoteHttpException -> "HTTP $statusCode ${statusMessage.ifBlank { message ?: "" }}".trim()
    is RemoteSyncException -> message ?: javaClass.simpleName
    else -> message ?: javaClass.simpleName
}

private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
