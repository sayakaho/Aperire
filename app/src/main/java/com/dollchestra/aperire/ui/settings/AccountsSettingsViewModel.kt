package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.app.PendingIntent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleSignInResult
import com.dollchestra.aperire.data.remote.sync.CloudAutoSyncManager
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.repository.UserAvatarRepository
import com.dollchestra.aperire.domain.system.AutoSyncInterval
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.UserProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.copyFromDataScope
import com.dollchestra.aperire.domain.system.resolveUserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

sealed interface SyncServiceState {
    data object Disconnected : SyncServiceState
    data object Connecting : SyncServiceState
    data class Connected(val lastVerifiedTime: Long = 0L) : SyncServiceState
    data class Error(val message: String, val timestamp: Long = 0L) : SyncServiceState
}

sealed interface AccountsUiEvent {
    data class ShowSnackbar(@param:StringRes val messageRes: Int, val arg: String? = null) : AccountsUiEvent
}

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
    val isUpdatingAvatar: Boolean = false,
    val pendingAuthIntent: PendingIntent? = null
) {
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
    private val userAvatarRepository: UserAvatarRepository = AppDataRegistry.userAvatarRepository(application),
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

    private val stateJson = Json { ignoreUnknownKeys = true }

    private val _selectedService = MutableStateFlow(CloudServiceType.WebDAV)
    private val _draftConfig = MutableStateFlow(WebDavConfig())
    private val _taskState = MutableStateFlow<AccountTaskState>(AccountTaskState.Idle)
    private val _events = Channel<AccountsUiEvent>(Channel.BUFFERED)
    val events: Flow<AccountsUiEvent> = _events.receiveAsFlow()

    private fun emitMessage(@StringRes resId: Int, arg: String? = null) {
        _events.trySend(AccountsUiEvent.ShowSnackbar(resId, arg))
    }

    private val _webDavManualState = MutableStateFlow<SyncServiceState?>(null)
    private val _googleDriveState = MutableStateFlow<SyncServiceState>(SyncServiceState.Disconnected)
    private val _pendingAuthIntent = MutableStateFlow<PendingIntent?>(null)
    private val _isUpdatingAvatar = MutableStateFlow(false)

    private val webDavStateFlow: Flow<SyncServiceState> = combine(
        webDavConfigStore.configFlow,
        _webDavManualState
    ) { config, manual ->
        when {
            manual != null -> manual
            config.isValid -> SyncServiceState.Connected()
            else -> SyncServiceState.Disconnected
        }
    }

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
            _draftConfig.value = webDavConfigStore.configFlow.first()
        }
        viewModelScope.launch {
            userAvatarRepository.syncGoogleAvatarIfNeeded()
        }
        viewModelScope.launch {
            googleAccountStore.profileFlow.collect { profile ->
                if (!profile.isConfigured && _googleDriveState.value is SyncServiceState.Connected) {
                    _googleDriveState.value = SyncServiceState.Disconnected
                } else if (profile.isConfigured && _googleDriveState.value is SyncServiceState.Disconnected) {
                    _googleDriveState.value = SyncServiceState.Connected()
                }
            }
        }
    }

    private data class CloudConfigs(
        val service: CloudServiceType,
        val draft: WebDavConfig,
        val savedConfig: WebDavConfig,
        val googleProfile: GoogleAccountProfile,
        val syncSettings: SyncSettings
    )

    private data class CloudStatus(
        val webDavState: SyncServiceState,
        val googleDriveState: SyncServiceState,
        val taskState: AccountTaskState,
        val isUpdatingAvatar: Boolean,
        val pendingAuthIntent: PendingIntent?
    )

    private data class CloudTimes(
        val webDavUp: Long,
        val webDavSync: Long,
        val googleUp: Long,
        val googleSync: Long
    )

    private val cloudConfigsFlow: Flow<CloudConfigs> = combine(
        _selectedService,
        _draftConfig,
        webDavConfigStore.configFlow,
        googleAccountStore.profileFlow,
        syncSettingsStore.settingsFlow
    ) { service, draft, savedWebDav, googleProfile, syncSettings ->
        CloudConfigs(service, draft, savedWebDav, googleProfile, syncSettings)
    }

    private val cloudStatusFlow: Flow<CloudStatus> = combine(
        webDavStateFlow,
        _googleDriveState,
        _taskState,
        _isUpdatingAvatar,
        _pendingAuthIntent
    ) { webDav, google, task, updatingAvatar, authIntent ->
        CloudStatus(webDav, google, task, updatingAvatar, authIntent)
    }

    private val cloudTimesFlow: Flow<CloudTimes> = combine(
        webDavConfigStore.lastUploadTimeFlow,
        webDavConfigStore.lastSyncTimeFlow,
        googleAccountStore.lastUploadTimeFlow,
        googleAccountStore.lastSyncTimeFlow
    ) { webDavUp, webDavSync, googleUp, googleSync ->
        CloudTimes(webDavUp, webDavSync, googleUp, googleSync)
    }

    val uiState: StateFlow<AccountsUiState> = combine(
        cloudConfigsFlow,
        cloudStatusFlow,
        cloudTimesFlow,
        userAvatarRepository.avatarFlow
    ) { configs, status, times, avatar ->
        val isGoogleSelected = configs.service == CloudServiceType.GoogleDrive
        AccountsUiState(
            userProfile = resolveUserProfile(
                googleProfile = configs.googleProfile,
                webDavConfig = configs.savedConfig,
                avatar = avatar
            ),
            selectedService = configs.service,
            draftConfig = configs.draft,
            savedConfig = configs.savedConfig,
            googleProfile = configs.googleProfile,
            syncSettings = configs.syncSettings,
            webDavState = status.webDavState,
            googleDriveState = status.googleDriveState,
            lastUploadTime = if (isGoogleSelected) times.googleUp else times.webDavUp,
            lastSyncTime = if (isGoogleSelected) times.googleSync else times.webDavSync,
            taskState = status.taskState,
            isUpdatingAvatar = status.isUpdatingAvatar,
            pendingAuthIntent = status.pendingAuthIntent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountsUiState()
    )

    fun updateCustomAvatar(sourceUri: Uri) {
        if (!_isUpdatingAvatar.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                userAvatarRepository.setCustomAvatar(sourceUri)
                    .onSuccess { emitMessage(R.string.accounts_msg_avatar_updated) }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        emitMessage(R.string.accounts_msg_avatar_update_failed)
                    }
            } finally {
                _isUpdatingAvatar.value = false
            }
        }
    }

    fun clearCustomAvatar() {
        if (!_isUpdatingAvatar.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val hasGoogleAccount = googleAccountStore.profileFlow.first().isConfigured
                userAvatarRepository.clearCustomAvatar()
                    .onSuccess {
                        emitMessage(
                            if (hasGoogleAccount) {
                                R.string.accounts_msg_avatar_reverted_google
                            } else {
                                R.string.accounts_msg_avatar_cleared
                            }
                        )
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        emitMessage(R.string.accounts_msg_avatar_update_failed)
                    }
            } finally {
                _isUpdatingAvatar.value = false
            }
        }
    }

    fun onSelectCloudService(service: CloudServiceType) {
        _selectedService.value = service
    }

    fun onServerUrlChange(url: String) {
        _draftConfig.value = _draftConfig.value.copy(serverUrl = url)
    }

    fun onUsernameChange(username: String) {
        _draftConfig.value = _draftConfig.value.copy(username = username)
    }

    fun onPasswordChange(password: String) {
        _draftConfig.value = _draftConfig.value.copy(password = password)
    }

    fun onRootDirChange(dir: String) {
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
            val draft = _draftConfig.value
            webDavConfigStore.updateConfig(draft)
            _webDavManualState.value = null
            emitMessage(R.string.accounts_msg_config_saved)
            cloudAutoSyncManager.syncWorkSchedule()
        }
    }

    fun clearConfig() {
        viewModelScope.launch {
            webDavConfigStore.clearConfig()
            _draftConfig.value = WebDavConfig()
            _webDavManualState.value = null
            emitMessage(R.string.accounts_msg_config_cleared)
            cloudAutoSyncManager.syncWorkSchedule()
        }
    }

    fun testConnection() {
        if (_taskState.value != AccountTaskState.Idle) return
        val draft = _draftConfig.value
        if (!draft.isValid) {
            emitMessage(R.string.accounts_msg_config_incomplete)
            return
        }
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.TestingConnection)) return

        viewModelScope.launch {
            val currentDraft = _draftConfig.value
            if (!currentDraft.isValid) {
                _taskState.value = AccountTaskState.Idle
                emitMessage(R.string.accounts_msg_config_incomplete)
                return@launch
            }
            _webDavManualState.value = SyncServiceState.Connecting
            try {
                val result = repository.testWebDavConnection(currentDraft)
                result.onSuccess {
                    _webDavManualState.value = SyncServiceState.Connected(System.currentTimeMillis())
                    emitMessage(R.string.accounts_msg_connection_ok)
                    webDavConfigStore.updateConfig(currentDraft)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val errorMsg = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: err.message?.takeIf { it.isNotBlank() }
                        ?: runCatching { getApplication<Application>().getString(R.string.accounts_error_unknown) }.getOrDefault("Unknown error")
                    _webDavManualState.value = SyncServiceState.Error(errorMsg)
                    emitMessage(R.string.accounts_msg_connection_failed, errorMsg)
                }
            } catch (e: CancellationException) {
                _webDavManualState.value = null
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun onGoogleSignInStarted() {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.GoogleSigningIn)) return
        _googleDriveState.value = SyncServiceState.Connecting
    }

    fun onGoogleSignInResult(result: Result<GoogleSignInResult>) {
        viewModelScope.launch {
            try {
                result.onSuccess { signInResult ->
                    when (signInResult) {
                        is GoogleSignInResult.Success -> {
                            pendingGoogleProfile = null
                            googleAccountStore.saveProfile(signInResult.profile)
                            _googleDriveState.value = SyncServiceState.Connected()
                            emitMessage(R.string.accounts_msg_google_signed_in)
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
                        val errorMsg = err.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: err.message?.takeIf { it.isNotBlank() }
                            ?: runCatching { getApplication<Application>().getString(R.string.accounts_error_unknown) }.getOrDefault("Unknown error")
                        _googleDriveState.value = SyncServiceState.Error(errorMsg)
                        emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
                    } else {
                        _googleDriveState.value = SyncServiceState.Disconnected
                    }
                }
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun onDriveAuthorizationResult(isSuccess: Boolean) {
        val profile = pendingGoogleProfile
        pendingGoogleProfile = null
        _pendingAuthIntent.value = null

        viewModelScope.launch {
            if (isSuccess) {
                if (profile != null) {
                    googleAccountStore.saveProfile(profile)
                }
                _googleDriveState.value = SyncServiceState.Connected()
                emitMessage(R.string.accounts_msg_google_signed_in)
                cloudAutoSyncManager.syncWorkSchedule()
            } else {
                val errorMsg = runCatching {
                    getApplication<Application>().getString(R.string.accounts_error_google_auth_incomplete)
                }.getOrDefault("Google Drive authorization was not completed")
                _googleDriveState.value = SyncServiceState.Error(errorMsg)
                emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
            }
        }
    }

    fun onPendingAuthIntentConsumed() {
        _pendingAuthIntent.value = null
    }

    fun signOutGoogle() {
        pendingGoogleProfile = null
        viewModelScope.launch {
            googleAuthManager.signOut()
            googleAccountStore.clearProfile()
            _googleDriveState.value = SyncServiceState.Disconnected
            emitMessage(R.string.accounts_msg_google_signed_out)
            cloudAutoSyncManager.syncWorkSchedule()
        }
    }

    fun uploadSnapshot() {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.Uploading)) return
        viewModelScope.launch {
            try {
                val service = _selectedService.value
                if (service == CloudServiceType.GoogleDrive && !googleAccountStore.profileFlow.first().isConfigured) {
                    emitMessage(R.string.accounts_msg_google_required)
                    return@launch
                }
                if (service == CloudServiceType.WebDAV && !webDavConfigStore.configFlow.first().isValid) {
                    emitMessage(R.string.accounts_msg_config_incomplete)
                    return@launch
                }
                val result = repository.upload(service)
                result.onSuccess {
                    val messageRes = if (service == CloudServiceType.GoogleDrive) {
                        R.string.accounts_msg_upload_google_ok
                    } else {
                        R.string.accounts_msg_upload_ok
                    }
                    emitMessage(messageRes)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    if (err is GoogleAuthResolutionRequiredException) {
                        _pendingAuthIntent.value = err.pendingIntent
                        return@launch
                    }
                    emitMessage(R.string.accounts_msg_upload_failed, err.describe())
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
                    emitMessage(R.string.accounts_msg_google_required)
                    return@launch
                }
                if (service == CloudServiceType.WebDAV && !webDavConfigStore.configFlow.first().isValid) {
                    emitMessage(R.string.accounts_msg_config_incomplete)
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
                    emitMessage(messageRes)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    if (err is GoogleAuthResolutionRequiredException) {
                        _pendingAuthIntent.value = err.pendingIntent
                        return@launch
                    }
                    val messageRes = if (service == CloudServiceType.GoogleDrive) {
                        R.string.accounts_msg_sync_google_failed
                    } else {
                        R.string.accounts_msg_sync_failed
                    }
                    emitMessage(messageRes, err.describe())
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    private companion object {
        const val KEY_PENDING_GOOGLE_PROFILE = "pending_google_profile"
    }
}

private fun Throwable.describe(): String = when (this) {
    is RemoteHttpException -> "HTTP $statusCode ${statusMessage.ifBlank { message.orEmpty() }}".trim()
    is RemoteSyncException -> message ?: javaClass.simpleName
    else -> localizedMessage?.takeIf { it.isNotBlank() } ?: message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}
