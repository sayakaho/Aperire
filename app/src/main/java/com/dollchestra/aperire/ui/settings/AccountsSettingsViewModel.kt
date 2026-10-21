package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.data.remote.google.GoogleAccountProfile
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.data.remote.webdav.WebDavConnectionState
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.data.repository.WebDavRepository
import com.dollchestra.aperire.data.repository.resolveUserProfile
import com.dollchestra.aperire.domain.model.CloudServiceType
import com.dollchestra.aperire.domain.model.SyncSettings
import com.dollchestra.aperire.domain.model.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch


/**
 * 面向用户展示的一次性 UI 提示消息模型。
 *
 * @property resId 字符串资源 ID
 * @property arg 可选的格式化填充参数
 */
data class UiMessage(
    @param:StringRes val resId: Int,
    val arg: String? = null
)

/**
 * 云端同步与账号设置界面的 UI 状态契约。
 *
 * @property userProfile 聚合后的统一用户画像实体 [UserProfile]
 * @property selectedService 当前视图选中的云服务类型（WebDAV 或 Google Drive）
 * @property config 正在编辑的 WebDAV 配置实体
 * @property savedConfig 已持久化保存生效的 WebDAV 配置实体
 * @property googleProfile 已连接绑定的 Google 账号信息
 * @property syncSettings 云端数据同步细项开关配置 [SyncSettings]
 * @property connectionState WebDAV 连通性测试状态 [WebDavConnectionState]
 * @property lastUploadTime 上次本地快照成功上传至云端的物理时间戳（毫秒）
 * @property lastSyncTime 上次从云端成功拉取并同步快照的物理时间戳（毫秒）
 * @property isTesting 是否正在执行连通性握手测试
 * @property isUploading 是否正在向云端上传数据快照
 * @property isSyncing 是否正在从云端拉取并同步合并数据快照
 * @property isGoogleSigningIn 是否正在拉起 Google 系统授权登录弹窗
 * @property userMessage 当前等待在界面弹出的单次提示消息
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
 *
 * 职责与业务边界：
 * - 响应式管理 Google Drive（CredMan 授权凭据）与 WebDAV（URL、鉴权、远端根目录）双轨云服务体系；
 * - 负责配置细粒度同步项（进度、批注、分类、历史、设置、原书文件）；
 * - 协调云端测试连接、快照物理打包上传（Backup）与远端拉取合并（Sync）；
 * - 不负责阅读器排版或本地书架分类管理。
 *
 * 生命周期与托管约束：
 * - 依附于 [AccountsSettingsRoute] 页面条目导航栈托管。
 *
 * 并发与线程安全模型：
 * - 网络请求调度在 `viewModelScope` 中，底层网络调用下沉至 `Dispatchers.IO`；
 * - 状态通过不可变 [AccountsUiState] 的只读 [StateFlow] 向上暴露。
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

    /**
     * 切换当前编辑与操作的云服务类型。
     *
     * @param service 目标云服务类型枚举 [CloudServiceType]
     */
    fun onSelectCloudService(service: CloudServiceType) {
        _selectedService.value = service
    }

    /**
     * 更新 WebDAV 服务器主机 URL 缓存。
     *
     * @param url 服务器地址
     */
    fun onServerUrlChange(url: String) {
        _uiConfig.value = _uiConfig.value.copy(serverUrl = url)
    }

    /**
     * 更新 WebDAV 认证用户名缓存。
     *
     * @param username 用户名
     */
    fun onUsernameChange(username: String) {
        _uiConfig.value = _uiConfig.value.copy(username = username)
    }

    /**
     * 更新 WebDAV 认证密码缓存。
     *
     * @param password 访问密码或应用密码
     */
    fun onPasswordChange(password: String) {
        _uiConfig.value = _uiConfig.value.copy(password = password)
    }

    /**
     * 更新 WebDAV 远端备份目标根目录路径。
     *
     * @param dir 根目录路径（以 / 开头）
     */
    fun onRootDirChange(dir: String) {
        _uiConfig.value = _uiConfig.value.copy(rootDirectory = dir)
    }

    /**
     * 更新是否同步阅读进度。
     *
     * @param enabled 是否开启
     */
    fun setSyncReadingProgress(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncReadingProgress(enabled)
        }
    }

    /**
     * 更新是否同步书签与划线批注。
     *
     * @param enabled 是否开启
     */
    fun setSyncAnnotations(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncAnnotations(enabled)
        }
    }

    /**
     * 更新是否同步书架自定义分类与关联。
     *
     * @param enabled 是否开启
     */
    fun setSyncCategories(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncCategories(enabled)
        }
    }

    /**
     * 更新是否同步阅读历史记录。
     *
     * @param enabled 是否开启
     */
    fun setSyncHistory(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncHistory(enabled)
        }
    }

    /**
     * 更新是否同步全局外观与阅读偏好设置。
     *
     * @param enabled 是否开启
     */
    fun setSyncSettings(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncSettings(enabled)
        }
    }

    /**
     * 更新是否同步书籍原始物理文件。
     *
     * @param enabled 是否开启
     */
    fun setSyncBookFiles(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncBookFiles(enabled)
        }
    }

    /**
     * 更新同步书籍物理文件时是否仅在 Wi-Fi 网络下执行。
     *
     * @param enabled 是否仅限 Wi-Fi
     */
    fun setSyncBookFilesWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            syncSettingsStore.updateSyncBookFilesWifiOnly(enabled)
        }
    }

    /**
     * 持久化保存当前编辑的 WebDAV 配置。
     */
    fun saveConfig() {
        viewModelScope.launch {
            repository.saveConfig(_uiConfig.value)
            _userMessage.value = UiMessage(R.string.accounts_msg_config_saved)
        }
    }

    /**
     * 清空已保存的 WebDAV 配置并重置连接状态。
     */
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

    /**
     * 拉起系统 Credential Manager 执行 Google 账号授权登录。
     *
     * @param activityContext 宿主 Activity 关联的 Context 上下文
     */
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

    /**
     * 退出当前绑定的 Google 账号并清除本地授权凭据。
     */
    fun signOutGoogle() {
        viewModelScope.launch {
            googleAuthManager.signOut()
            googleAccountStore.clearProfile()
            _userMessage.value = UiMessage(R.string.accounts_msg_google_signed_out)
        }
    }

    /**
     * 将本地最新数据快照物理打包并上传至当前选中的云端服务。
     */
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

    /**
     * 从当前选中的云端服务拉取最新数据快照并执行本地合并。
     */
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

    /**
     * 清理当前已消费的 UI 提示消息。
     */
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
