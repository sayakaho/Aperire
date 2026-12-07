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

private data class LocalAccountsState(
    val selectedService: CloudServiceType = CloudServiceType.WebDAV,
    val draftConfig: WebDavConfig = WebDavConfig(),
    val draftProtocol: WebDavProtocol = WebDavProtocol.HTTPS,
    val draftS3Config: S3Config = S3Config(),
    val draftS3Protocol: WebDavProtocol = WebDavProtocol.HTTPS,
    val manualStates: Map<CloudServiceType, SyncServiceState> = emptyMap(),
    val taskState: AccountTaskState = AccountTaskState.Idle,
    val isUpdatingAvatar: Boolean = false,
    val pendingAuthIntent: PendingIntent? = null
)

private data class PersistedCloudConfigs(
    val webDav: WebDavConfig,
    val s3: S3Config,
    val google: GoogleAccountProfile,
    val oneDrive: OneDriveAccountProfile,
    val syncSettings: SyncSettings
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

    private val _localState = MutableStateFlow(LocalAccountsState())
    private val _events = Channel<AccountsUiEvent>(Channel.BUFFERED)
    val events: Flow<AccountsUiEvent> = _events.receiveAsFlow()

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
                _localState.update { it.copy(draftConfig = saved, draftProtocol = saved.protocol) }
            }
        }
        viewModelScope.launch {
            val savedS3 = s3ConfigStore.configFlow.first()
            if (!hasUserEditedS3Draft) {
                _localState.update { it.copy(draftS3Config = savedS3, draftS3Protocol = savedS3.protocol) }
            }
        }
        viewModelScope.launch {
            userAvatarRepository.syncGoogleAvatarIfNeeded()
            userAvatarRepository.syncOneDriveAvatarIfNeeded()
        }
    }

    private val persistedConfigsFlow: Flow<PersistedCloudConfigs> = combine(
        webDavConfigStore.configFlow,
        s3ConfigStore.configFlow,
        googleAccountStore.profileFlow,
        oneDriveAccountStore.profileFlow,
        syncSettingsStore.settingsFlow
    ) { webDav, s3, google, oneDrive, syncSettings ->
        PersistedCloudConfigs(webDav, s3, google, oneDrive, syncSettings)
    }

    private val serviceTimesFlow: Flow<Map<CloudServiceType, Pair<Long, Long>>> = combine(
        combine(webDavConfigStore.lastUploadTimeFlow, webDavConfigStore.lastSyncTimeFlow, ::Pair),
        combine(s3ConfigStore.lastUploadTimeFlow, s3ConfigStore.lastSyncTimeFlow, ::Pair),
        combine(googleAccountStore.lastUploadTimeFlow, googleAccountStore.lastSyncTimeFlow, ::Pair),
        combine(oneDriveAccountStore.lastUploadTimeFlow, oneDriveAccountStore.lastSyncTimeFlow, ::Pair)
    ) { webDav, s3, google, oneDrive ->
        mapOf(
            CloudServiceType.WebDAV to webDav,
            CloudServiceType.S3 to s3,
            CloudServiceType.GoogleDrive to google,
            CloudServiceType.OneDrive to oneDrive
        )
    }

    val uiState: StateFlow<AccountsUiState> = combine(
        _localState,
        persistedConfigsFlow,
        serviceTimesFlow,
        userAvatarRepository.avatarFlow
    ) { local, persisted, timesByService, avatar ->
        val (lastUp, lastSync) = timesByService[local.selectedService] ?: (0L to 0L)
        AccountsUiState(
            userProfile = resolveUserProfile(
                googleProfile = persisted.google,
                webDavConfig = persisted.webDav,
                avatar = avatar,
                oneDriveProfile = persisted.oneDrive,
                s3Config = persisted.s3
            ),
            selectedService = local.selectedService,
            draftConfig = local.draftConfig,
            draftWebDavProtocol = local.draftProtocol,
            savedConfig = persisted.webDav,
            draftS3Config = local.draftS3Config,
            draftS3Protocol = local.draftS3Protocol,
            savedS3Config = persisted.s3,
            googleProfile = persisted.google,
            oneDriveProfile = persisted.oneDrive,
            syncSettings = persisted.syncSettings,
            webDavState = resolveServiceState(persisted.webDav.isValid, local.manualStates[CloudServiceType.WebDAV]),
            s3State = resolveServiceState(persisted.s3.isValid, local.manualStates[CloudServiceType.S3]),
            googleDriveState = resolveServiceState(
                persisted.google.isConfigured,
                local.manualStates[CloudServiceType.GoogleDrive]
            ),
            oneDriveState = resolveServiceState(
                persisted.oneDrive.isConfigured,
                local.manualStates[CloudServiceType.OneDrive]
            ),
            lastUploadTime = lastUp,
            lastSyncTime = lastSync,
            taskState = local.taskState,
            isUpdatingAvatar = local.isUpdatingAvatar,
            pendingAuthIntent = local.pendingAuthIntent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
        initialValue = AccountsUiState()
    )

    // endregion

    // region 3. Avatar, Draft & Sync Preference Actions

    fun updateCustomAvatar(sourceUri: Uri) {
        if (!tryStartAvatarUpdate()) return
        viewModelScope.launch {
            try {
                userAvatarRepository.setCustomAvatar(sourceUri)
                    .onSuccess { emitMessage(R.string.accounts_msg_avatar_updated) }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        emitMessage(R.string.accounts_msg_avatar_update_failed)
                    }
            } finally {
                _localState.update { it.copy(isUpdatingAvatar = false) }
            }
        }
    }

    fun clearCustomAvatar() {
        if (!tryStartAvatarUpdate()) return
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
                _localState.update { it.copy(isUpdatingAvatar = false) }
            }
        }
    }

    fun onSelectCloudService(service: CloudServiceType) {
        _localState.update { it.copy(selectedService = service) }
    }

    fun onWebDavProtocolChange(protocol: WebDavProtocol) {
        hasUserEditedDraft = true
        _localState.update { it.copy(draftProtocol = protocol, draftConfig = it.draftConfig.withProtocol(protocol)) }
    }

    fun onServerUrlChange(url: String) {
        hasUserEditedDraft = true
        _localState.update { current ->
            val (resolvedProtocol, fullUrl) = WebDavConfig.parseServerInput(url, current.draftProtocol)
            current.copy(draftProtocol = resolvedProtocol, draftConfig = current.draftConfig.copy(serverUrl = fullUrl))
        }
    }

    fun onUsernameChange(username: String) = updateDraft { copy(username = username) }

    fun onPasswordChange(password: String) = updateDraft { copy(password = password) }

    fun onRootDirChange(dir: String) = updateDraft { copy(rootDirectory = dir) }

    fun onS3ProtocolChange(protocol: WebDavProtocol) {
        hasUserEditedS3Draft = true
        _localState.update {
            it.copy(draftS3Protocol = protocol, draftS3Config = it.draftS3Config.withProtocol(protocol))
        }
    }

    fun onS3EndpointChange(endpoint: String) {
        hasUserEditedS3Draft = true
        _localState.update { current ->
            val (resolvedProtocol, fullUrl) = WebDavConfig.parseServerInput(endpoint, current.draftS3Protocol)
            current.copy(
                draftS3Protocol = resolvedProtocol,
                draftS3Config = current.draftS3Config.copy(endpointUrl = fullUrl)
            )
        }
    }

    fun onS3RegionChange(region: String) = updateS3Draft { copy(region = region) }

    fun onS3BucketChange(bucket: String) = updateS3Draft { copy(bucket = bucket) }

    fun onS3AccessKeyChange(accessKeyId: String) = updateS3Draft { copy(accessKeyId = accessKeyId) }

    fun onS3SecretKeyChange(secretAccessKey: String) = updateS3Draft { copy(secretAccessKey = secretAccessKey) }

    fun onS3RootDirChange(dir: String) = updateS3Draft { copy(rootDirectory = dir) }

    fun onS3PathStyleChange(pathStyle: Boolean) = updateS3Draft { copy(pathStyle = pathStyle) }

    fun updateSyncScope(scope: DataScopeOptions) = launchSyncPref { syncSettingsStore.updateManualSyncScope(scope) }

    fun updateAutoSyncScope(scope: DataScopeOptions) = launchSyncPref { syncSettingsStore.updateAutoSyncScope(scope) }

    fun setAutoSyncEnabled(enabled: Boolean) = launchSyncPref(reschedule = true) {
        syncSettingsStore.updateAutoSyncEnabled(enabled)
    }

    fun setAutoSyncOnAppStart(enabled: Boolean) = launchSyncPref {
        syncSettingsStore.updateAutoSyncOnAppStart(enabled)
    }

    fun setAutoSyncOnExitReader(enabled: Boolean) = launchSyncPref {
        syncSettingsStore.updateAutoSyncOnExitReader(enabled)
    }

    fun setAutoSyncWifiOnly(enabled: Boolean) = launchSyncPref(reschedule = true) {
        syncSettingsStore.updateAutoSyncWifiOnly(enabled)
    }

    fun setAutoSyncInterval(interval: AutoSyncInterval) = launchSyncPref(reschedule = true) {
        syncSettingsStore.updateAutoSyncInterval(interval)
    }

    // endregion

    // region 4. Account Auth & Cloud Transfer Operations

    fun saveConfig() = mutateIdleConfig {
        webDavConfigStore.updateConfig(_localState.value.draftConfig)
        setManualState(CloudServiceType.WebDAV, null)
        emitMessage(R.string.accounts_msg_config_saved)
        syncAutoSyncSchedule()
    }

    fun clearConfig() = mutateIdleConfig {
        webDavConfigStore.clearConfig()
        hasUserEditedDraft = false
        _localState.update {
            it.copy(
                draftConfig = WebDavConfig(),
                draftProtocol = WebDavProtocol.HTTPS,
                manualStates = it.manualStates - CloudServiceType.WebDAV
            )
        }
        emitMessage(R.string.accounts_msg_config_cleared)
        syncAutoSyncSchedule()
    }

    fun testConnection() {
        val draft = _localState.value.draftConfig
        runConnectionTest(
            service = CloudServiceType.WebDAV,
            isValid = draft.isValid,
            probe = { repository.testWebDavConnection(draft) },
            persistOnSuccess = { webDavConfigStore.updateConfig(draft) }
        )
    }

    fun saveS3Config() = mutateIdleConfig {
        s3ConfigStore.updateConfig(_localState.value.draftS3Config)
        setManualState(CloudServiceType.S3, null)
        emitMessage(R.string.accounts_msg_config_saved)
        syncAutoSyncSchedule()
    }

    fun clearS3Config() = mutateIdleConfig {
        s3ConfigStore.clearConfig()
        hasUserEditedS3Draft = false
        _localState.update {
            it.copy(
                draftS3Config = S3Config(),
                draftS3Protocol = WebDavProtocol.HTTPS,
                manualStates = it.manualStates - CloudServiceType.S3
            )
        }
        emitMessage(R.string.accounts_msg_config_cleared)
        syncAutoSyncSchedule()
    }

    fun testS3Connection() {
        val draft = _localState.value.draftS3Config
        runConnectionTest(
            service = CloudServiceType.S3,
            isValid = draft.isValid,
            probe = { repository.testS3Connection(draft) },
            persistOnSuccess = { s3ConfigStore.updateConfig(draft) }
        )
    }

    fun signInGoogle(activity: Activity) {
        if (!tryStartTask(AccountTaskState.GoogleSigningIn)) return
        setManualState(CloudServiceType.GoogleDrive, SyncServiceState.Connecting)
        viewModelScope.launch {
            try {
                handleGoogleSignInResult(googleAuthManager.signIn(activity))
            } catch (e: CancellationException) {
                setManualState(CloudServiceType.GoogleDrive, null)
                throw e
            } finally {
                resetTaskIdle()
            }
        }
    }

    fun reportGoogleSignInUnavailable() {
        val errorMsg = getStringRes(R.string.accounts_error_unknown)
        setManualState(CloudServiceType.GoogleDrive, SyncServiceState.Error(errorMsg))
        emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
    }

    fun onDriveAuthorizationResult(isSuccess: Boolean) {
        val profile = pendingGoogleProfile
        pendingGoogleProfile = null
        _localState.update { it.copy(pendingAuthIntent = null) }

        viewModelScope.launch {
            if (isSuccess) {
                if (profile != null) {
                    googleAccountStore.saveProfile(profile)
                }
                setManualState(CloudServiceType.GoogleDrive, null)
                emitMessage(R.string.accounts_msg_google_signed_in)
                syncAutoSyncSchedule()
            } else {
                val errorMsg = getStringRes(R.string.accounts_error_google_auth_incomplete)
                setManualState(CloudServiceType.GoogleDrive, SyncServiceState.Error(errorMsg))
                emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
            }
        }
    }

    fun onPendingAuthIntentConsumed() {
        _localState.update { it.copy(pendingAuthIntent = null) }
    }

    fun signOutGoogle() {
        if (_localState.value.taskState != AccountTaskState.Idle) return
        viewModelScope.launch {
            configMutationMutex.withLock {
                if (_localState.value.taskState != AccountTaskState.Idle) return@withLock
                pendingGoogleProfile = null
                googleAccountStore.clearProfile()
                setManualState(CloudServiceType.GoogleDrive, null)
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
        if (!tryStartTask(AccountTaskState.OneDriveSigningIn)) return
        setManualState(CloudServiceType.OneDrive, SyncServiceState.Connecting)
        viewModelScope.launch {
            try {
                oneDriveAuthManager.signIn(activity)
                    .onSuccess {
                        setManualState(CloudServiceType.OneDrive, null)
                        emitMessage(R.string.accounts_msg_onedrive_signed_in)
                        syncAutoSyncSchedule()
                    }
                    .onFailure { err ->
                        if (err is CancellationException) throw err
                        when (err) {
                            is OneDriveAuthCancelledException -> setManualState(CloudServiceType.OneDrive, null)
                            is OneDriveNotConfiguredException -> {
                                val errorMsg = getStringRes(R.string.accounts_onedrive_not_configured)
                                setManualState(CloudServiceType.OneDrive, SyncServiceState.Error(errorMsg))
                                emitMessage(R.string.accounts_msg_onedrive_sign_in_failed, errorMsg)
                            }
                            else -> {
                                val errorMsg = resolveErrorMessage(err)
                                setManualState(CloudServiceType.OneDrive, SyncServiceState.Error(errorMsg))
                                emitMessage(R.string.accounts_msg_onedrive_sign_in_failed, errorMsg)
                            }
                        }
                    }
            } catch (e: CancellationException) {
                setManualState(CloudServiceType.OneDrive, null)
                throw e
            } finally {
                resetTaskIdle()
            }
        }
    }

    fun reportOneDriveSignInUnavailable() {
        val errorMsg = getStringRes(R.string.accounts_error_unknown)
        setManualState(CloudServiceType.OneDrive, SyncServiceState.Error(errorMsg))
        emitMessage(R.string.accounts_msg_onedrive_sign_in_failed, errorMsg)
    }

    fun onHostResumed() {
        oneDriveAuthManager.cancelAwaitingBrowserOnResume()
    }

    fun signOutOneDrive() = mutateIdleConfig {
        oneDriveAuthManager.signOut()
        setManualState(CloudServiceType.OneDrive, null)
        emitMessage(R.string.accounts_msg_onedrive_signed_out)
        syncAutoSyncSchedule()
    }

    fun uploadSnapshot() = runCloudTransferTask(AccountTaskState.Uploading) { service ->
        repository.upload(service)
            .onSuccess { emitMessage(uploadSuccessMessage(service)) }
            .onFailure { err ->
                if (handleTransferAuthResolution(err)) return@onFailure
                emitMessage(R.string.accounts_msg_upload_failed, err.describeRemote())
            }
    }

    fun syncSnapshot() = runCloudTransferTask(AccountTaskState.Syncing) { service ->
        repository.pull(service)
            .onSuccess { content -> emitMessage(pullSuccessMessage(service, isEmpty = content.isNullOrBlank())) }
            .onFailure { err ->
                if (handleTransferAuthResolution(err)) return@onFailure
                emitMessage(pullFailureMessage(service), err.describeRemote())
            }
    }

    // endregion

    // region 5. Private Helpers

    private fun tryStartTask(target: AccountTaskState): Boolean {
        while (true) {
            val current = _localState.value
            if (current.taskState != AccountTaskState.Idle) return false
            if (_localState.compareAndSet(current, current.copy(taskState = target))) return true
        }
    }

    private fun resetTaskIdle() {
        _localState.update { it.copy(taskState = AccountTaskState.Idle) }
    }

    private fun tryStartAvatarUpdate(): Boolean {
        while (true) {
            val current = _localState.value
            if (current.isUpdatingAvatar) return false
            if (_localState.compareAndSet(current, current.copy(isUpdatingAvatar = true))) return true
        }
    }

    private fun setManualState(service: CloudServiceType, state: SyncServiceState?) {
        _localState.update { current ->
            val updated = if (state == null) {
                current.manualStates - service
            } else {
                current.manualStates + (service to state)
            }
            current.copy(manualStates = updated)
        }
    }

    private fun launchSyncPref(reschedule: Boolean = false, block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            if (reschedule) syncAutoSyncSchedule()
        }
    }

    private fun mutateIdleConfig(block: suspend () -> Unit) {
        if (_localState.value.taskState != AccountTaskState.Idle) return
        viewModelScope.launch {
            configMutationMutex.withLock {
                if (_localState.value.taskState != AccountTaskState.Idle) return@withLock
                block()
            }
        }
    }

    private fun runConnectionTest(
        service: CloudServiceType,
        isValid: Boolean,
        probe: suspend () -> Result<Unit>,
        persistOnSuccess: suspend () -> Unit
    ) {
        if (!isValid) {
            if (_localState.value.taskState == AccountTaskState.Idle) {
                emitMessage(R.string.accounts_msg_config_incomplete)
            }
            return
        }
        if (!tryStartTask(AccountTaskState.TestingConnection)) return
        viewModelScope.launch {
            setManualState(service, SyncServiceState.Connecting)
            try {
                probe().onSuccess {
                    setManualState(service, SyncServiceState.Connected)
                    emitMessage(R.string.accounts_msg_connection_ok)
                    persistOnSuccess()
                    syncAutoSyncSchedule()
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    val errorMsg = resolveErrorMessage(err)
                    setManualState(service, SyncServiceState.Error(errorMsg))
                    emitMessage(R.string.accounts_msg_connection_failed, errorMsg)
                }
            } catch (e: CancellationException) {
                setManualState(service, null)
                throw e
            } finally {
                resetTaskIdle()
            }
        }
    }

    private fun updateDraft(transform: WebDavConfig.() -> WebDavConfig) {
        hasUserEditedDraft = true
        _localState.update { it.copy(draftConfig = it.draftConfig.transform()) }
    }

    private fun updateS3Draft(transform: S3Config.() -> S3Config) {
        hasUserEditedS3Draft = true
        _localState.update { it.copy(draftS3Config = it.draftS3Config.transform()) }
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
                    setManualState(CloudServiceType.GoogleDrive, null)
                    emitMessage(R.string.accounts_msg_google_signed_in)
                    syncAutoSyncSchedule()
                }
                is GoogleSignInResult.NeedsResolution -> {
                    pendingGoogleProfile = signInResult.profile
                    _localState.update { it.copy(pendingAuthIntent = signInResult.pendingIntent) }
                }
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            if (err !is GetCredentialCancellationException) {
                val errorMsg = resolveErrorMessage(err)
                setManualState(CloudServiceType.GoogleDrive, SyncServiceState.Error(errorMsg))
                emitMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
            } else {
                setManualState(CloudServiceType.GoogleDrive, null)
            }
        }
    }

    private fun runCloudTransferTask(
        targetState: AccountTaskState,
        block: suspend (CloudServiceType) -> Unit
    ) {
        if (!tryStartTask(targetState)) return
        viewModelScope.launch {
            try {
                val service = _localState.value.selectedService
                if (!hasValidCredentialsFor(service)) return@launch
                block(service)
            } finally {
                resetTaskIdle()
            }
        }
    }

    private suspend fun hasValidCredentialsFor(service: CloudServiceType): Boolean {
        val (valid, missingRes) = when (service) {
            CloudServiceType.GoogleDrive ->
                googleAccountStore.profileFlow.first().isConfigured to R.string.accounts_msg_google_required
            CloudServiceType.OneDrive ->
                oneDriveAccountStore.profileFlow.first().isConfigured to R.string.accounts_msg_onedrive_required
            CloudServiceType.WebDAV ->
                webDavConfigStore.configFlow.first().isValid to R.string.accounts_msg_config_incomplete
            CloudServiceType.S3 ->
                s3ConfigStore.configFlow.first().isValid to R.string.accounts_msg_config_incomplete
        }
        if (!valid) emitMessage(missingRes)
        return valid
    }

    private fun handleTransferAuthResolution(err: Throwable): Boolean {
        if (err is CancellationException) throw err
        if (err is GoogleAuthResolutionRequiredException) {
            _localState.update { it.copy(pendingAuthIntent = err.pendingIntent) }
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
            manualState: SyncServiceState?
        ): SyncServiceState = when {
            manualState is SyncServiceState.Connecting -> manualState
            isConfigured && manualState is SyncServiceState.Error -> SyncServiceState.Connected
            manualState != null -> manualState
            isConfigured -> SyncServiceState.Connected
            else -> SyncServiceState.Disconnected
        }

        @StringRes
        fun uploadSuccessMessage(service: CloudServiceType): Int = when (service) {
            CloudServiceType.GoogleDrive -> R.string.accounts_msg_upload_google_ok
            CloudServiceType.OneDrive -> R.string.accounts_msg_upload_onedrive_ok
            CloudServiceType.WebDAV -> R.string.accounts_msg_upload_ok
            CloudServiceType.S3 -> R.string.accounts_msg_upload_s3_ok
        }

        @StringRes
        fun pullSuccessMessage(service: CloudServiceType, isEmpty: Boolean): Int = when (service) {
            CloudServiceType.GoogleDrive ->
                if (isEmpty) R.string.accounts_msg_sync_google_empty else R.string.accounts_msg_sync_google_ok
            CloudServiceType.OneDrive ->
                if (isEmpty) R.string.accounts_msg_sync_onedrive_empty else R.string.accounts_msg_sync_onedrive_ok
            CloudServiceType.S3 ->
                if (isEmpty) R.string.accounts_msg_sync_s3_empty else R.string.accounts_msg_sync_s3_ok
            CloudServiceType.WebDAV -> R.string.accounts_msg_sync_ok
        }

        @StringRes
        fun pullFailureMessage(service: CloudServiceType): Int = when (service) {
            CloudServiceType.GoogleDrive -> R.string.accounts_msg_sync_google_failed
            CloudServiceType.OneDrive -> R.string.accounts_msg_sync_onedrive_failed
            CloudServiceType.S3 -> R.string.accounts_msg_sync_s3_failed
            CloudServiceType.WebDAV -> R.string.accounts_msg_sync_failed
        }
    }
}

private fun Throwable.describeRemote(): String = when (this) {
    is RemoteHttpException -> "HTTP $statusCode ${statusMessage.ifBlank { message.orEmpty() }}".trim()
    is RemoteSyncException -> message ?: javaClass.simpleName
    else -> localizedMessage?.takeIf { it.isNotBlank() } ?: describe()
}

// endregion
