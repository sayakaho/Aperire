package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.data.repository.WebDavRepository
import com.dollchestra.aperire.data.repository.resolveUserProfile
import com.dollchestra.aperire.domain.library.UserProfile
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * WebDAV 连接探活与同步状态密封接口。
 */
sealed interface WebDavConnectionState {
    data object Disconnected : WebDavConnectionState
    data object Connecting : WebDavConnectionState
    data class Connected(val lastVerifiedTime: Long = System.currentTimeMillis()) : WebDavConnectionState
    data class Error(val message: String, val timestamp: Long = System.currentTimeMillis()) : WebDavConnectionState
}

/**
 * 面向用户展示的一次性 UI 提示消息模型。
 */
data class UiMessage(
    @param:StringRes val resId: Int,
    val arg: String? = null
)

/**
 * 云端同步与账号设置界面的 UI 状态契约。
 */
data class AccountsUiState(
    val userProfile: UserProfile = UserProfile(),
    val selectedService: CloudServiceType = CloudServiceType.WebDAV,
    val config: WebDavConfig = WebDavConfig(),
    val savedConfig: WebDavConfig = WebDavConfig(),
    val googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    val syncSettings: SyncSettings = SyncSettings(),
    val connectionState: WebDavConnectionState = WebDavConnectionState.Disconnected,
    val lastUploadTime: Long = 0L,
    val lastSyncTime: Long = 0L,
    val isTesting: Boolean = false,
    val isUploading: Boolean = false,
    val isSyncing: Boolean = false,
    val isGoogleSigningIn: Boolean = false,
    val userMessage: UiMessage? = null
)

/**
 * 云端账号认证与多端数据同步设置的 ViewModel。
 */
class AccountsSettingsViewModel(
    application: Application,
    private val repository: WebDavRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = RepositoryProvider.webDavRepository(application)
    )

    private val googleAccountStore = RepositoryProvider.googleAccountStore(application)
    private val syncSettingsStore = RepositoryProvider.syncSettingsStore(application)
    private val cloudSyncRepository = RepositoryProvider.cloudSyncRepository(application)
    private val googleAuthManager = GoogleAuthManager(application)

    private val _selectedService = MutableStateFlow(CloudServiceType.WebDAV)
    private val _uiConfig = MutableStateFlow(WebDavConfig())
    private val _isTesting = MutableStateFlow(false)
    private val _isUploading = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _isGoogleSigningIn = MutableStateFlow(false)
    private val _userMessage = MutableStateFlow<UiMessage?>(null)
    private val _connectionState = MutableStateFlow<WebDavConnectionState>(WebDavConnectionState.Disconnected)

    init {
        viewModelScope.launch {
            repository.configFlow.collect { saved ->
                _uiConfig.value = saved
            }
        }
    }

    val uiState: StateFlow<AccountsUiState> = combine(
        combine(
            _selectedService,
            _uiConfig,
            _connectionState,
            googleAccountStore.profileFlow,
            repository.configFlow
        ) { service, config, conn, google, savedConfig ->
            Tuple5(service, config, conn, google, savedConfig)
        },
        combine(
            repository.lastUploadTimeFlow,
            repository.lastSyncTimeFlow,
            googleAccountStore.lastUploadTimeFlow,
            googleAccountStore.lastSyncTimeFlow
        ) { webDavUp, webDavSync, googleUp, googleSync ->
            Tuple4(webDavUp, webDavSync, googleUp, googleSync)
        },
        combine(_isTesting, _isUploading, _isSyncing, _isGoogleSigningIn, _userMessage) { testing, uploading, syncing, signingIn, msg ->
            Tuple5(testing, uploading, syncing, signingIn, msg)
        },
        syncSettingsStore.settingsFlow
    ) { baseState, times, tuple, syncSettings ->
        val profile = resolveUserProfile(baseState.d, baseState.e)
        val isGoogleSelected = baseState.a == CloudServiceType.GoogleDrive
        AccountsUiState(
            userProfile = profile,
            selectedService = baseState.a,
            config = baseState.b,
            savedConfig = baseState.e,
            googleProfile = baseState.d,
            syncSettings = syncSettings,
            connectionState = baseState.c,
            lastUploadTime = if (isGoogleSelected) times.c else times.a,
            lastSyncTime = if (isGoogleSelected) times.d else times.b,
            isTesting = tuple.a,
            isUploading = tuple.b,
            isSyncing = tuple.c,
            isGoogleSigningIn = tuple.d,
            userMessage = tuple.e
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
        _uiConfig.value = _uiConfig.value.copy(serverUrl = url)
    }

    fun onUsernameChange(username: String) {
        _uiConfig.value = _uiConfig.value.copy(username = username)
    }

    fun onPasswordChange(password: String) {
        _uiConfig.value = _uiConfig.value.copy(password = password)
    }

    fun onRootDirChange(dir: String) {
        _uiConfig.value = _uiConfig.value.copy(rootDirectory = dir)
    }

    fun setSyncReadingProgress(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncReadingProgress(enabled)
        }
    }

    fun setSyncAnnotations(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncAnnotations(enabled)
        }
    }

    fun setSyncCategories(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncCategories(enabled)
        }
    }

    fun setSyncHistory(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncHistory(enabled)
        }
    }

    fun setSyncSettings(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncSettings(enabled)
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

    fun saveConfig() {
        viewModelScope.launch {
            repository.saveConfig(_uiConfig.value)
            _userMessage.value = UiMessage(R.string.accounts_msg_config_saved)
        }
    }

    fun clearConfig() {
        viewModelScope.launch {
            repository.clearConfig()
            _uiConfig.value = WebDavConfig()
            _connectionState.value = WebDavConnectionState.Disconnected
            _userMessage.value = UiMessage(R.string.accounts_msg_config_cleared)
        }
    }

    /**
     * 执行 WebDAV 连通性测试握手，测试成功时自动保存配置。
     */
    fun testConnection() {
        if (_isTesting.value) return
        val config = _uiConfig.value
        if (!config.isValid) {
            _userMessage.value = UiMessage(R.string.accounts_msg_config_incomplete)
            return
        }

        viewModelScope.launch {
            _isTesting.value = true
            _connectionState.value = WebDavConnectionState.Connecting
            val result = repository.testConnection(config)
            _isTesting.value = false

            result.onSuccess {
                _connectionState.value = WebDavConnectionState.Connected()
                _userMessage.value = UiMessage(R.string.accounts_msg_connection_ok)
                repository.saveConfig(config)
            }.onFailure { err ->
                val errorMsg = err.localizedMessage ?: err.message ?: "未知错误"
                _connectionState.value = WebDavConnectionState.Error(errorMsg)
                _userMessage.value = UiMessage(R.string.accounts_msg_connection_failed, errorMsg)
            }
        }
    }

    fun signInGoogle(activityContext: Context) {
        if (_isGoogleSigningIn.value) return
        viewModelScope.launch {
            _isGoogleSigningIn.value = true
            val result = googleAuthManager.signIn(activityContext)
            _isGoogleSigningIn.value = false

            result.onSuccess { profile ->
                googleAccountStore.saveProfile(profile)
                _userMessage.value = UiMessage(R.string.accounts_msg_google_signed_in)
            }.onFailure { err ->
                if (err !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                    val errorMsg = err.localizedMessage ?: err.message ?: "未知错误"
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_sign_in_failed, errorMsg)
                }
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            googleAuthManager.signOut()
            googleAccountStore.clearProfile()
            _userMessage.value = UiMessage(R.string.accounts_msg_google_signed_out)
        }
    }

    fun uploadSnapshot() {
        if (_isUploading.value) return
        viewModelScope.launch {
            _isUploading.value = true
            if (_selectedService.value == CloudServiceType.GoogleDrive) {
                val profile = uiState.value.googleProfile
                if (!profile.isConfigured) {
                    _isUploading.value = false
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_required)
                    return@launch
                }
                val result = cloudSyncRepository.uploadSnapshotToGoogle(profile.idToken)
                _isUploading.value = false
                result.onSuccess {
                    _userMessage.value = UiMessage(R.string.accounts_msg_upload_google_ok)
                }.onFailure { err ->
                    _userMessage.value = UiMessage(R.string.accounts_msg_upload_failed, err.describe())
                }
            } else {
                val result = cloudSyncRepository.uploadSnapshotToWebDav()
                _isUploading.value = false
                result.onSuccess {
                    _userMessage.value = UiMessage(R.string.accounts_msg_upload_ok)
                }.onFailure { err ->
                    _userMessage.value = UiMessage(R.string.accounts_msg_upload_failed, err.describe())
                }
            }
        }
    }

    fun syncSnapshot() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            if (_selectedService.value == CloudServiceType.GoogleDrive) {
                val profile = uiState.value.googleProfile
                if (!profile.isConfigured) {
                    _isSyncing.value = false
                    _userMessage.value = UiMessage(R.string.accounts_msg_google_required)
                    return@launch
                }
                val result = cloudSyncRepository.pullSnapshotFromGoogle(profile.idToken)
                result.onSuccess { content ->
                    if (!content.isNullOrBlank()) {
                        _isSyncing.value = false
                        _userMessage.value = UiMessage(R.string.accounts_msg_sync_google_ok)
                    } else {
                        _isSyncing.value = false
                        _userMessage.value = UiMessage(R.string.accounts_msg_sync_google_empty)
                    }
                }.onFailure { err ->
                    _isSyncing.value = false
                    _userMessage.value = UiMessage(R.string.accounts_msg_sync_google_failed, err.describe())
                }
            } else {
                val result = cloudSyncRepository.pullSnapshotFromWebDav()
                _isSyncing.value = false
                result.onSuccess {
                    _userMessage.value = UiMessage(R.string.accounts_msg_sync_ok)
                }.onFailure { err ->
                    _userMessage.value = UiMessage(R.string.accounts_msg_sync_failed, err.describe())
                }
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }
}

/**
 * 将结构化远端异常转换为展示所需的简短技术描述（非本地化文案）。
 *
 * HTTP 类故障显式携带状态码，便于用户区分认证失败与服务端错误。
 */
private fun Throwable.describe(): String = when (this) {
    is RemoteHttpException -> "HTTP $statusCode ${statusMessage.ifBlank { message ?: "" }}".trim()
    is RemoteSyncException -> message ?: javaClass.simpleName
    else -> message ?: javaClass.simpleName
}

private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
