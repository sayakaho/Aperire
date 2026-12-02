package com.dollchestra.aperire.ui.settings

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.OneDriveAuthCancelledException
import com.dollchestra.aperire.data.remote.OneDriveNotConfiguredException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleSignInResult
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.sync.CloudAutoSyncManager
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.repository.UserAvatarRepository
import com.dollchestra.aperire.domain.system.AutoSyncInterval
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.UserProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.WebDavProtocol
import com.dollchestra.aperire.domain.system.resolveUserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

// region 1. Contracts & UI State

sealed interface SyncServiceState {
    data object Disconnected : SyncServiceState
    data object Connecting : SyncServiceState
    data object Connected : SyncServiceState
    data class Error(val message: String) : SyncServiceState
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
    data object OneDriveSigningIn : AccountTaskState
}

data class AccountsUiState(
    val userProfile: UserProfile = UserProfile(),
    val selectedService: CloudServiceType = CloudServiceType.WebDAV,
    val draftConfig: WebDavConfig = WebDavConfig(),
    val draftWebDavProtocol: WebDavProtocol = WebDavProtocol.HTTPS,
    val savedConfig: WebDavConfig = WebDavConfig(),
    val draftS3Config: S3Config = S3Config(),
    val draftS3Protocol: WebDavProtocol = WebDavProtocol.HTTPS,
    val savedS3Config: S3Config = S3Config(),
    val googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    val oneDriveProfile: OneDriveAccountProfile = OneDriveAccountProfile(),
    val syncSettings: SyncSettings = SyncSettings(),
    val webDavState: SyncServiceState = SyncServiceState.Disconnected,
    val s3State: SyncServiceState = SyncServiceState.Disconnected,
    val googleDriveState: SyncServiceState = SyncServiceState.Disconnected,
    val oneDriveState: SyncServiceState = SyncServiceState.Disconnected,
    val lastUploadTime: Long = 0L,
    val lastSyncTime: Long = 0L,
    val taskState: AccountTaskState = AccountTaskState.Idle,
    val isUpdatingAvatar: Boolean = false,
    val pendingAuthIntent: PendingIntent? = null
) {
    val currentServiceState: SyncServiceState
        get() = when (selectedService) {
            CloudServiceType.WebDAV -> webDavState
            CloudServiceType.S3 -> s3State
            CloudServiceType.GoogleDrive -> googleDriveState
            CloudServiceType.OneDrive -> oneDriveState
        }

    val isCurrentServiceConfigured: Boolean
        get() = when (selectedService) {
            CloudServiceType.WebDAV -> savedConfig.isValid
            CloudServiceType.S3 -> savedS3Config.isValid
            CloudServiceType.GoogleDrive -> googleProfile.isConfigured
            CloudServiceType.OneDrive -> oneDriveProfile.isConfigured
        }
}

// endregion

// region 2. ViewModel & State Pipeline

private data class S3ConfigBundle(
    val draft: S3Config,
    val draftProtocol: WebDavProtocol,
    val saved: S3Config
)

private data class CloudConfigs(
    val service: CloudServiceType,
    val draft: WebDavConfig,
    val draftProtocol: WebDavProtocol,
    val savedConfig: WebDavConfig,
    val s3: S3ConfigBundle,
    val googleProfile: GoogleAccountProfile,
    val oneDriveProfile: OneDriveAccountProfile,
    val syncSettings: SyncSettings
)

private data class ManualServiceStates(
    val webDav: SyncServiceState?,
    val s3: SyncServiceState?,
    val google: SyncServiceState?,
    val oneDrive: SyncServiceState?
)

private data class CloudManualStatus(
    val webDavManualState: SyncServiceState?,
    val s3ManualState: SyncServiceState?,
    val googleDriveManualState: SyncServiceState?,
    val oneDriveManualState: SyncServiceState?,
    val taskState: AccountTaskState,
    val isUpdatingAvatar: Boolean,
    val pendingAuthIntent: PendingIntent?
)

private data class CloudTimes(
    val webDavUp: Long,
    val webDavSync: Long,
    val s3Up: Long,
    val s3Sync: Long,
    val googleUp: Long,
    val googleSync: Long,
    val oneDriveUp: Long,
    val oneDriveSync: Long
)

class AccountsSettingsViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    private val repository: CloudSyncRepository,
    private val webDavConfigStore: WebDavConfigStore = AppDataRegistry.webDavConfigStore(application),
    private val googleAccountStore: GoogleAccountStore = AppDataRegistry.googleAccountStore(application),
    private val userAvatarRepository: UserAvatarRepository = AppDataRegistry.userAvatarRepository(application),
    private val syncSettingsStore: SyncSettingsStore = AppDataRegistry.syncSettingsStore(application),
    private val googleAuthManager: GoogleAuthManager = AppDataRegistry.googleAuthManager(application),
    private val cloudAutoSyncManager: CloudAutoSyncManager = AppDataRegistry.cloudAutoSyncManager(application),
    private val oneDriveAccountStore: OneDriveAccountStore = AppDataRegistry.oneDriveAccountStore(application),
    private val oneDriveAuthManager: OneDriveAuthManager = AppDataRegistry.oneDriveAuthManager(application),
    private val s3ConfigStore: S3ConfigStore = AppDataRegistry.s3ConfigStore(application)
) : AndroidViewModel(application) {

    constructor(
        application: Application,
        savedStateHandle: SavedStateHandle
    ) : this(
        application = application,
        savedStateHandle = savedStateHandle,
        repository = AppDataRegistry.cloudSyncRepository(application)
    )

    private val _selectedService = MutableStateFlow(CloudServiceType.WebDAV)
    private val _draftConfig = MutableStateFlow(WebDavConfig())
    private val _draftProtocol = MutableStateFlow(WebDavProtocol.HTTPS)
    private val _draftS3Config = MutableStateFlow(S3Config())
    private val _draftS3Protocol = MutableStateFlow(WebDavProtocol.HTTPS)
    private val _taskState = MutableStateFlow<AccountTaskState>(AccountTaskState.Idle)
    private val _events = Channel<AccountsUiEvent>(Channel.BUFFERED)
    val events: Flow<AccountsUiEvent> = _events.receiveAsFlow()

    private val _webDavManualState = MutableStateFlow<SyncServiceState?>(null)
    private val _s3ManualState = MutableStateFlow<SyncServiceState?>(null)
    private val _googleDriveManualState = MutableStateFlow<SyncServiceState?>(null)
    private val _oneDriveManualState = MutableStateFlow<SyncServiceState?>(null)
    private val _pendingAuthIntent = MutableStateFlow<PendingIntent?>(null)
    private val _isUpdatingAvatar = MutableStateFlow(false)

    private val configMutationMutex = Mutex()

    @Volatile
    private var hasUserEditedDraft = false

    @Volatile
    private var hasUserEditedS3Draft = false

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
            val saved = webDavConfigStore.configFlow.first()
            if (!hasUserEditedDraft) {
                _draftConfig.value = saved
                _draftProtocol.value = saved.protocol
            }
        }
        viewModelScope.launch {
            val savedS3 = s3ConfigStore.configFlow.first()
            if (!hasUserEditedS3Draft) {
                _draftS3Config.value = savedS3
                _draftS3Protocol.value = savedS3.protocol
            }
        }
        viewModelScope.launch {
            userAvatarRepository.syncGoogleAvatarIfNeeded()
            userAvatarRepository.syncOneDriveAvatarIfNeeded()
        }
    }

    private val webDavBundleFlow: Flow<Triple<WebDavConfig, WebDavProtocol, WebDavConfig>> = combine(
        _draftConfig,
        _draftProtocol,
        webDavConfigStore.configFlow,
    ) { draft, protocol, saved -> Triple(draft, protocol, saved) }

    private val s3BundleFlow: Flow<S3ConfigBundle> = combine(
        _draftS3Config,
        _draftS3Protocol,
        s3ConfigStore.configFlow,
    ) { draft, protocol, saved -> S3ConfigBundle(draft, protocol, saved) }

    private val cloudAccountProfilesFlow: Flow<Pair<GoogleAccountProfile, OneDriveAccountProfile>> = combine(
        googleAccountStore.profileFlow,
        oneDriveAccountStore.profileFlow
    ) { google, oneDrive -> google to oneDrive }

    private val cloudConfigsFlow: Flow<CloudConfigs> = combine(
        _selectedService,
        webDavBundleFlow,
        s3BundleFlow,
        cloudAccountProfilesFlow,
        syncSettingsStore.settingsFlow
    ) { service, (draft, draftProtocol, savedWebDav), s3Bundle, (googleProfile, oneDriveProfile), syncSettings ->
        CloudConfigs(service, draft, draftProtocol, savedWebDav, s3Bundle, googleProfile, oneDriveProfile, syncSettings)
    }

    private val manualServiceStatesFlow: Flow<ManualServiceStates> = combine(
        _webDavManualState,
        _s3ManualState,
        _googleDriveManualState,
        _oneDriveManualState
    ) { webDav, s3, google, oneDrive -> ManualServiceStates(webDav, s3, google, oneDrive) }

    private val cloudManualStatusFlow: Flow<CloudManualStatus> = combine(
        manualServiceStatesFlow,
        _taskState,
        _isUpdatingAvatar,
        _pendingAuthIntent
    ) { states, task, updatingAvatar, authIntent ->
        CloudManualStatus(states.webDav, states.s3, states.google, states.oneDrive, task, updatingAvatar, authIntent)
    }

    private val webDavTimesFlow: Flow<Pair<Long, Long>> = combine(
        webDavConfigStore.lastUploadTimeFlow,
        webDavConfigStore.lastSyncTimeFlow
    ) { up, sync -> up to sync }

    private val s3TimesFlow: Flow<Pair<Long, Long>> = combine(
        s3ConfigStore.lastUploadTimeFlow,
        s3ConfigStore.lastSyncTimeFlow
    ) { up, sync -> up to sync }

    private val googleTimesFlow: Flow<Pair<Long, Long>> = combine(
        googleAccountStore.lastUploadTimeFlow,
        googleAccountStore.lastSyncTimeFlow
    ) { up, sync -> up to sync }

    private val oneDriveTimesFlow: Flow<Pair<Long, Long>> = combine(
        oneDriveAccountStore.lastUploadTimeFlow,
        oneDriveAccountStore.lastSyncTimeFlow
    ) { up, sync -> up to sync }

    private val cloudTimesFlow: Flow<CloudTimes> = combine(
        webDavTimesFlow,
        s3TimesFlow,
        googleTimesFlow,
        oneDriveTimesFlow
    ) { (webDavUp, webDavSync), (s3Up, s3Sync), (googleUp, googleSync), (oneDriveUp, oneDriveSync) ->
        CloudTimes(webDavUp, webDavSync, s3Up, s3Sync, googleUp, googleSync, oneDriveUp, oneDriveSync)
    }

    val uiState: StateFlow<AccountsUiState> = combine(
        cloudConfigsFlow,
        cloudManualStatusFlow,
        cloudTimesFlow,
        userAvatarRepository.avatarFlow
    ) { configs, status, times, avatar ->
        val webDavState = resolveServiceState(
            isConfigured = configs.savedConfig.isValid,
            manualState = status.webDavManualState,
        )
        val s3State = resolveServiceState(
            isConfigured = configs.s3.saved.isValid,
            manualState = status.s3ManualState,
        )
        val googleDriveState = resolveServiceState(
            isConfigured = configs.googleProfile.isConfigured,
            manualState = status.googleDriveManualState,
        )
        val oneDriveState = resolveServiceState(
            isConfigured = configs.oneDriveProfile.isConfigured,
            manualState = status.oneDriveManualState,
        )
        val (lastUp, lastSync) = when (configs.service) {
            CloudServiceType.GoogleDrive -> times.googleUp to times.googleSync
            CloudServiceType.OneDrive -> times.oneDriveUp to times.oneDriveSync
            CloudServiceType.WebDAV -> times.webDavUp to times.webDavSync
            CloudServiceType.S3 -> times.s3Up to times.s3Sync
        }
        AccountsUiState(
            userProfile = resolveUserProfile(
                googleProfile = configs.googleProfile,
                webDavConfig = configs.savedConfig,
                avatar = avatar,
                oneDriveProfile = configs.oneDriveProfile,
                s3Config = configs.s3.saved
            ),
            selectedService = configs.service,
            draftConfig = configs.draft,
            draftWebDavProtocol = configs.draftProtocol,
            savedConfig = configs.savedConfig,
            draftS3Config = configs.s3.draft,
            draftS3Protocol = configs.s3.draftProtocol,
            savedS3Config = configs.s3.saved,
            googleProfile = configs.googleProfile,
            oneDriveProfile = configs.oneDriveProfile,
            syncSettings = configs.syncSettings,
            webDavState = webDavState,
            s3State = s3State,
            googleDriveState = googleDriveState,
            oneDriveState = oneDriveState,
            lastUploadTime = lastUp,
            lastSyncTime = lastSync,
            taskState = status.taskState,
            isUpdatingAvatar = status.isUpdatingAvatar,
            pendingAuthIntent = status.pendingAuthIntent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
        initialValue = AccountsUiState()
    )

    // endregion

    // region 3. Avatar, Draft & Sync Preference Actions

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
                val hasOneDriveAccount = oneDriveAccountStore.profileFlow.first().isConfigured
                userAvatarRepository.clearCustomAvatar()
                    .onSuccess {
                        emitMessage(
                            when {
                                hasGoogleAccount -> R.string.accounts_msg_avatar_reverted_google
                                hasOneDriveAccount -> R.string.accounts_msg_avatar_reverted_onedrive
                                else -> R.string.accounts_msg_avatar_cleared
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

    fun onWebDavProtocolChange(protocol: WebDavProtocol) {
        hasUserEditedDraft = true
        _draftProtocol.value = protocol
        _draftConfig.update { it.withProtocol(protocol) }
    }

    fun onServerUrlChange(url: String) {
        hasUserEditedDraft = true
        val (resolvedProtocol, fullUrl) = WebDavConfig.parseServerInput(url, _draftProtocol.value)
        _draftProtocol.value = resolvedProtocol
        _draftConfig.update { it.copy(serverUrl = fullUrl) }
    }

    fun onUsernameChange(username: String) = updateDraft { copy(username = username) }

    fun onPasswordChange(password: String) = updateDraft { copy(password = password) }

    fun onRootDirChange(dir: String) = updateDraft { copy(rootDirectory = dir) }

    fun onS3ProtocolChange(protocol: WebDavProtocol) {
        hasUserEditedS3Draft = true
        _draftS3Protocol.value = protocol
        _draftS3Config.update { it.withProtocol(protocol) }
    }

    fun onS3EndpointChange(endpoint: String) {
        hasUserEditedS3Draft = true
        val (resolvedProtocol, fullUrl) = WebDavConfig.parseServerInput(endpoint, _draftS3Protocol.value)
        _draftS3Protocol.value = resolvedProtocol
        _draftS3Config.update { it.copy(endpointUrl = fullUrl) }
    }

    fun onS3RegionChange(region: String) = updateS3Draft { copy(region = region) }

    fun onS3BucketChange(bucket: String) = updateS3Draft { copy(bucket = bucket) }

    fun onS3AccessKeyChange(accessKeyId: String) = updateS3Draft { copy(accessKeyId = accessKeyId) }

    fun onS3SecretKeyChange(secretAccessKey: String) = updateS3Draft { copy(secretAccessKey = secretAccessKey) }

    fun onS3RootDirChange(dir: String) = updateS3Draft { copy(rootDirectory = dir) }

    fun onS3PathStyleChange(pathStyle: Boolean) = updateS3Draft { copy(pathStyle = pathStyle) }

    fun updateSyncScope(scope: DataScopeOptions) {
        viewModelScope.launch {
            syncSettingsStore.updateManualSyncScope(scope)
        }
    }

    fun updateAutoSyncScope(scope: DataScopeOptions) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncScope(scope)
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncEnabled(enabled)
            syncAutoSyncSchedule()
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
            syncAutoSyncSchedule()
        }
    }

    fun setAutoSyncInterval(interval: AutoSyncInterval) {
        viewModelScope.launch {
            syncSettingsStore.updateAutoSyncInterval(interval)
            syncAutoSyncSchedule()
        }
    }

    // endregion

    // region 4. Account Auth & Cloud Transfer Operations

    fun saveConfig() = mutateIdleConfig {
        webDavConfigStore.updateConfig(_draftConfig.value)
        _webDavManualState.value = null
        emitMessage(R.string.accounts_msg_config_saved)
        syncAutoSyncSchedule()
    }

    fun clearConfig() = mutateIdleConfig {
        webDavConfigStore.clearConfig()
        hasUserEditedDraft = false
        _draftConfig.value = WebDavConfig()
        _draftProtocol.value = WebDavProtocol.HTTPS
        _webDavManualState.value = null
        emitMessage(R.string.accounts_msg_config_cleared)
        syncAutoSyncSchedule()
    }

    fun testConnection() = runConnectionTest(
        isValid = _draftConfig.value.isValid,
        manualState = _webDavManualState,
        probe = { repository.testWebDavConnection(_draftConfig.value) },
        persistOnSuccess = { webDavConfigStore.updateConfig(_draftConfig.value) }
    )

    fun saveS3Config() = mutateIdleConfig {
        s3ConfigStore.updateConfig(_draftS3Config.value)
        _s3ManualState.value = null
        emitMessage(R.string.accounts_msg_config_saved)
        syncAutoSyncSchedule()
    }

    fun clearS3Config() = mutateIdleConfig {
        s3ConfigStore.clearConfig()
        hasUserEditedS3Draft = false
        _draftS3Config.value = S3Config()
        _draftS3Protocol.value = WebDavProtocol.HTTPS
        _s3ManualState.value = null
        emitMessage(R.string.accounts_msg_config_cleared)
        syncAutoSyncSchedule()
    }

    fun testS3Connection() = runConnectionTest(
        isValid = _draftS3Config.value.isValid,
        manualState = _s3ManualState,
        probe = { repository.testS3Connection(_draftS3Config.value) },
        persistOnSuccess = { s3ConfigStore.updateConfig(_draftS3Config.value) }
    )

    private fun mutateIdleConfig(block: suspend () -> Unit) {
        if (_taskState.value != AccountTaskState.Idle) return
        viewModelScope.launch {
            configMutationMutex.withLock {
                if (_taskState.value != AccountTaskState.Idle) return@withLock
                block()
            }
        }
    }

    private fun runConnectionTest(
        isValid: Boolean,
        manualState: MutableStateFlow<SyncServiceState?>,
        probe: suspend () -> Result<Unit>,
        persistOnSuccess: suspend () -> Unit
    ) {
        if (!isValid) {
            if (_taskState.value == AccountTaskState.Idle) {
                emitMessage(R.string.accounts_msg_config_incomplete)
            }
            return
        }
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.TestingConnection)) return
        viewModelScope.launch {
            manualState.value = SyncServiceState.Connecting
            try {
                probe().onSuccess {
                    manualState.value = SyncServiceState.Connected
                    emitMessage(R.string.accounts_msg_connection_ok)
                    persistOnSuccess()
                    syncAutoSyncSchedule()
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val errorMsg = resolveErrorMessage(err)
                    manualState.value = SyncServiceState.Error(errorMsg)
                    emitMessage(R.string.accounts_msg_connection_failed, errorMsg)
                }
            } catch (e: CancellationException) {
                manualState.value = null
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun signInGoogle(activity: Activity) {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.GoogleSigningIn)) return
        _googleDriveManualState.value = SyncServiceState.Connecting
        viewModelScope.launch {
            try {
                val result = googleAuthManager.signIn(activity)
                handleGoogleSignInResult(result)
            } catch (e: CancellationException) {
                _googleDriveManualState.value = null
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun reportGoogleSignInUnavailable() {
        val errorMsg = getStringRes(R.string.accounts_error_unknown)
        _googleDriveManualState.value = SyncServiceState.Error(errorMsg)
        emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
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
                _googleDriveManualState.value = null
                emitMessage(R.string.accounts_msg_google_signed_in)
                syncAutoSyncSchedule()
            } else {
                val errorMsg = getStringRes(R.string.accounts_error_google_auth_incomplete)
                _googleDriveManualState.value = SyncServiceState.Error(errorMsg)
                emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
            }
        }
    }

    fun onPendingAuthIntentConsumed() {
        _pendingAuthIntent.value = null
    }

    fun signOutGoogle() {
        if (_taskState.value != AccountTaskState.Idle) return
        viewModelScope.launch {
            configMutationMutex.withLock {
                if (_taskState.value != AccountTaskState.Idle) return@withLock
                pendingGoogleProfile = null
                googleAccountStore.clearProfile()
                _googleDriveManualState.value = null
                emitMessage(R.string.accounts_msg_google_signed_out)
                syncAutoSyncSchedule()
            }
            // Release local state and lock before external CredentialManager IPC; run timeout on IO so it is independent of Main Looper.
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(CREDENTIAL_SIGN_OUT_TIMEOUT_MS) {
                    googleAuthManager.signOut()
                }
            }
        }
    }

    fun signInOneDrive(activity: Activity) {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, AccountTaskState.OneDriveSigningIn)) return
        _oneDriveManualState.value = SyncServiceState.Connecting
        viewModelScope.launch {
            try {
                val result = oneDriveAuthManager.signIn(activity)
                result.onSuccess {
                    _oneDriveManualState.value = null
                    emitMessage(R.string.accounts_msg_onedrive_signed_in)
                    syncAutoSyncSchedule()
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    when (err) {
                        is OneDriveAuthCancelledException -> {
                            _oneDriveManualState.value = null
                        }
                        is OneDriveNotConfiguredException -> {
                            val errorMsg = getStringRes(R.string.accounts_onedrive_not_configured)
                            _oneDriveManualState.value = SyncServiceState.Error(errorMsg)
                            emitMessage(R.string.accounts_msg_onedrive_sign_in_failed, errorMsg)
                        }
                        else -> {
                            val errorMsg = resolveErrorMessage(err)
                            _oneDriveManualState.value = SyncServiceState.Error(errorMsg)
                            emitMessage(R.string.accounts_msg_onedrive_sign_in_failed, errorMsg)
                        }
                    }
                }
            } catch (e: CancellationException) {
                _oneDriveManualState.value = null
                throw e
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    fun reportOneDriveSignInUnavailable() {
        val errorMsg = getStringRes(R.string.accounts_error_unknown)
        _oneDriveManualState.value = SyncServiceState.Error(errorMsg)
        emitMessage(R.string.accounts_msg_onedrive_sign_in_failed, errorMsg)
    }

    fun onHostResumed() {
        oneDriveAuthManager.cancelAwaitingBrowserOnResume()
    }

    fun signOutOneDrive() {
        if (_taskState.value != AccountTaskState.Idle) return
        viewModelScope.launch {
            configMutationMutex.withLock {
                if (_taskState.value != AccountTaskState.Idle) return@withLock
                oneDriveAuthManager.signOut()
                _oneDriveManualState.value = null
                emitMessage(R.string.accounts_msg_onedrive_signed_out)
                syncAutoSyncSchedule()
            }
        }
    }

    fun uploadSnapshot() = runCloudTransferTask(AccountTaskState.Uploading) { service ->
        repository.upload(service)
            .onSuccess {
                val messageRes = when (service) {
                    CloudServiceType.GoogleDrive -> R.string.accounts_msg_upload_google_ok
                    CloudServiceType.OneDrive -> R.string.accounts_msg_upload_onedrive_ok
                    CloudServiceType.WebDAV -> R.string.accounts_msg_upload_ok
                    CloudServiceType.S3 -> R.string.accounts_msg_upload_s3_ok
                }
                emitMessage(messageRes)
            }
            .onFailure { err ->
                if (handleTransferAuthResolution(err)) return@onFailure
                emitMessage(R.string.accounts_msg_upload_failed, err.describeRemote())
            }
    }

    fun syncSnapshot() = runCloudTransferTask(AccountTaskState.Syncing) { service ->
        repository.pull(service)
            .onSuccess { content ->
                val messageRes = when (service) {
                    CloudServiceType.GoogleDrive -> {
                        if (content.isNullOrBlank()) {
                            R.string.accounts_msg_sync_google_empty
                        } else {
                            R.string.accounts_msg_sync_google_ok
                        }
                    }
                    CloudServiceType.OneDrive -> {
                        if (content.isNullOrBlank()) {
                            R.string.accounts_msg_sync_onedrive_empty
                        } else {
                            R.string.accounts_msg_sync_onedrive_ok
                        }
                    }
                    CloudServiceType.S3 -> {
                        if (content.isNullOrBlank()) {
                            R.string.accounts_msg_sync_s3_empty
                        } else {
                            R.string.accounts_msg_sync_s3_ok
                        }
                    }
                    CloudServiceType.WebDAV -> R.string.accounts_msg_sync_ok
                }
                emitMessage(messageRes)
            }
            .onFailure { err ->
                if (handleTransferAuthResolution(err)) return@onFailure
                val messageRes = when (service) {
                    CloudServiceType.GoogleDrive -> R.string.accounts_msg_sync_google_failed
                    CloudServiceType.OneDrive -> R.string.accounts_msg_sync_onedrive_failed
                    CloudServiceType.S3 -> R.string.accounts_msg_sync_s3_failed
                    CloudServiceType.WebDAV -> R.string.accounts_msg_sync_failed
                }
                emitMessage(messageRes, err.describeRemote())
            }
    }

    // endregion

    // region 5. Private Helpers

    private fun updateDraft(transform: WebDavConfig.() -> WebDavConfig) {
        hasUserEditedDraft = true
        _draftConfig.update(transform)
    }

    private fun updateS3Draft(transform: S3Config.() -> S3Config) {
        hasUserEditedS3Draft = true
        _draftS3Config.update(transform)
    }

    private fun emitMessage(@StringRes resId: Int, arg: String? = null) {
        _events.trySend(AccountsUiEvent.ShowSnackbar(resId, arg))
    }

    private suspend fun handleGoogleSignInResult(result: Result<GoogleSignInResult>) {
        result.onSuccess { signInResult ->
            when (signInResult) {
                is GoogleSignInResult.Success -> {
                    pendingGoogleProfile = null
                    googleAccountStore.saveProfile(signInResult.profile)
                    _googleDriveManualState.value = null
                    emitMessage(R.string.accounts_msg_google_signed_in)
                    syncAutoSyncSchedule()
                }
                is GoogleSignInResult.NeedsResolution -> {
                    pendingGoogleProfile = signInResult.profile
                    _pendingAuthIntent.value = signInResult.pendingIntent
                }
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            if (err !is GetCredentialCancellationException) {
                val errorMsg = resolveErrorMessage(err)
                _googleDriveManualState.value = SyncServiceState.Error(errorMsg)
                emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
            } else {
                _googleDriveManualState.value = null
            }
        }
    }

    private fun runCloudTransferTask(
        targetState: AccountTaskState,
        block: suspend (CloudServiceType) -> Unit,
    ) {
        if (!_taskState.compareAndSet(AccountTaskState.Idle, targetState)) return
        viewModelScope.launch {
            try {
                val service = _selectedService.value
                if (!hasValidCredentialsFor(service)) return@launch
                block(service)
            } finally {
                _taskState.value = AccountTaskState.Idle
            }
        }
    }

    private suspend fun hasValidCredentialsFor(service: CloudServiceType): Boolean {
        return when (service) {
            CloudServiceType.GoogleDrive -> {
                val configured = googleAccountStore.profileFlow.first().isConfigured
                if (!configured) emitMessage(R.string.accounts_msg_google_required)
                configured
            }
            CloudServiceType.OneDrive -> {
                val configured = oneDriveAccountStore.profileFlow.first().isConfigured
                if (!configured) emitMessage(R.string.accounts_msg_onedrive_required)
                configured
            }
            CloudServiceType.WebDAV -> {
                val valid = webDavConfigStore.configFlow.first().isValid
                if (!valid) emitMessage(R.string.accounts_msg_config_incomplete)
                valid
            }
            CloudServiceType.S3 -> {
                val valid = s3ConfigStore.configFlow.first().isValid
                if (!valid) emitMessage(R.string.accounts_msg_config_incomplete)
                valid
            }
        }
    }

    private fun handleTransferAuthResolution(err: Throwable): Boolean {
        if (err is CancellationException) throw err
        if (err is GoogleAuthResolutionRequiredException) {
            _pendingAuthIntent.value = err.pendingIntent
            return true
        }
        return false
    }

    private fun resolveErrorMessage(err: Throwable): String =
        err.localizedMessage?.takeIf { it.isNotBlank() }
            ?: err.message?.takeIf { it.isNotBlank() }
            ?: getStringRes(R.string.accounts_error_unknown)

    private suspend fun syncAutoSyncSchedule() {
        try {
            cloudAutoSyncManager.syncWorkSchedule()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Skipped auto-sync schedule update: WorkManager unavailable", e)
        }
    }

    private fun getStringRes(@StringRes resId: Int): String =
        getApplication<Application>().getString(resId)

    private companion object {
        const val TAG = "AccountsSettingsVM"
        const val KEY_PENDING_GOOGLE_PROFILE = "pending_google_profile"
        const val CREDENTIAL_SIGN_OUT_TIMEOUT_MS = 2_000L
        val stateJson = Json { ignoreUnknownKeys = true }

        fun resolveServiceState(
            isConfigured: Boolean,
            manualState: SyncServiceState?,
        ): SyncServiceState = when {
            manualState is SyncServiceState.Connecting -> manualState
            isConfigured && manualState is SyncServiceState.Error -> SyncServiceState.Connected
            manualState != null -> manualState
            isConfigured -> SyncServiceState.Connected
            else -> SyncServiceState.Disconnected
        }
    }
}

private fun Throwable.describeRemote(): String = when (this) {
    is RemoteHttpException -> "HTTP $statusCode ${statusMessage.ifBlank { message.orEmpty() }}".trim()
    is RemoteSyncException -> message ?: javaClass.simpleName
    else -> localizedMessage?.takeIf { it.isNotBlank() } ?: describe()
}

// endregion
