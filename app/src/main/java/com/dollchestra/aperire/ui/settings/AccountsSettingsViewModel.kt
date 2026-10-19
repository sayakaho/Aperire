package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.GoogleAccountStore
import com.dollchestra.aperire.data.datastore.WebDavConfigStore
import com.dollchestra.aperire.data.remote.google.GoogleAccountProfile
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.sync.SyncBookRecord
import com.dollchestra.aperire.data.remote.sync.SyncMetadata
import com.dollchestra.aperire.data.remote.webdav.CloudServiceType
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.data.remote.webdav.WebDavConnectionState
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.WebDavRepository
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.UserProfile
import com.dollchestra.aperire.domain.model.resolveUserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class AccountsUiState(
    val userProfile: UserProfile = UserProfile(),
    val selectedService: CloudServiceType = CloudServiceType.WebDAV,
    val config: WebDavConfig = WebDavConfig(),
    val savedConfig: WebDavConfig = WebDavConfig(),
    val googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    val connectionState: WebDavConnectionState = WebDavConnectionState.Disconnected,
    val lastUploadTime: Long = 0L,
    val lastSyncTime: Long = 0L,
    val isTesting: Boolean = false,
    val isUploading: Boolean = false,
    val isSyncing: Boolean = false,
    val isGoogleSigningIn: Boolean = false,
    val userMessage: String? = null
)

class AccountsSettingsViewModel(
    application: Application,
    private val repository: WebDavRepository
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = WebDavRepository(
            configStore = WebDavConfigStore(application),
            bookRepository = BookRepository(application)
        )
    )

    private val bookRepository = BookRepository(application)
    private val googleAccountStore = GoogleAccountStore(application)
    private val googleAuthManager = GoogleAuthManager(application)
    private val googleDriveClient = GoogleDriveClient()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private val _selectedService = MutableStateFlow(CloudServiceType.WebDAV)
    private val _uiConfig = MutableStateFlow(WebDavConfig())
    private val _isTesting = MutableStateFlow(false)
    private val _isUploading = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _isGoogleSigningIn = MutableStateFlow(false)
    private val _userMessage = MutableStateFlow<String?>(null)
    private val _connectionState = MutableStateFlow<WebDavConnectionState>(WebDavConnectionState.Disconnected)

    init {
        // 从存储加载持久化配置初始化草稿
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
        }
    ) { baseState, times, tuple ->
        val profile = resolveUserProfile(baseState.d, baseState.e)
        val isGoogleSelected = baseState.a == CloudServiceType.GoogleDrive
        AccountsUiState(
            userProfile = profile,
            selectedService = baseState.a,
            config = baseState.b,
            savedConfig = baseState.e,
            connectionState = baseState.c,
            googleProfile = baseState.d,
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

    fun saveConfig() {
        viewModelScope.launch {
            repository.saveConfig(_uiConfig.value)
            _userMessage.value = "配置已保存"
        }
    }

    fun clearConfig() {
        viewModelScope.launch {
            repository.clearConfig()
            _uiConfig.value = WebDavConfig()
            _connectionState.value = WebDavConnectionState.Disconnected
            _userMessage.value = "已断开并清除配置"
        }
    }

    fun testConnection() {
        if (_isTesting.value) return
        val config = _uiConfig.value
        if (!config.isValid) {
            _userMessage.value = "请先填写完整的服务器地址、账号和密码"
            return
        }

        viewModelScope.launch {
            _isTesting.value = true
            _connectionState.value = WebDavConnectionState.Connecting
            val result = repository.testConnection(config)
            _isTesting.value = false

            result.onSuccess {
                _connectionState.value = WebDavConnectionState.Connected()
                _userMessage.value = "连接成功！"
                repository.saveConfig(config)
            }.onFailure { err ->
                val errorMsg = err.localizedMessage ?: err.message ?: "未知错误"
                _connectionState.value = WebDavConnectionState.Error(errorMsg)
                _userMessage.value = "连接失败：$errorMsg"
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
                _userMessage.value = "Google 账号已成功登录"
            }.onFailure { err ->
                if (err !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                    val errorMsg = err.localizedMessage ?: err.message ?: "未知错误"
                    _userMessage.value = "Google 登录失败：$errorMsg"
                }
            }
        }
    }

    fun signOutGoogle() {
        viewModelScope.launch {
            googleAuthManager.signOut()
            googleAccountStore.clearProfile()
            _userMessage.value = "已退出 Google 账号"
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
                    _userMessage.value = "请先登录 Google 账号"
                    return@launch
                }
                val payload = buildSnapshotPayload()
                val result = googleDriveClient.uploadText(profile.idToken, "sync_metadata.json", payload)
                _isUploading.value = false
                result.onSuccess {
                    googleAccountStore.recordUpload()
                    _userMessage.value = "上传快照到 Google Drive 成功"
                }.onFailure { err ->
                    _userMessage.value = "上传快照失败：${err.localizedMessage ?: err.message}"
                }
            } else {
                val result = repository.uploadSnapshot()
                _isUploading.value = false
                result.onSuccess {
                    _userMessage.value = "上传快照成功"
                }.onFailure { err ->
                    _userMessage.value = "上传快照失败：${err.localizedMessage ?: err.message}"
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
                    _userMessage.value = "请先登录 Google 账号"
                    return@launch
                }
                val result = googleDriveClient.downloadText(profile.idToken, "sync_metadata.json")
                _isSyncing.value = false
                result.onSuccess { content ->
                    if (!content.isNullOrBlank()) {
                        mergeRemoteSnapshotToLocal(content)
                        googleAccountStore.recordSync()
                        _userMessage.value = "从 Google Drive 同步数据成功"
                    } else {
                        _userMessage.value = "Google Drive 暂无同步快照"
                    }
                }.onFailure { err ->
                    _userMessage.value = "从 Google Drive 同步失败：${err.localizedMessage ?: err.message}"
                }
            } else {
                val result = repository.syncOrPullSnapshot()
                _isSyncing.value = false
                result.onSuccess {
                    _userMessage.value = "从云端同步数据成功"
                }.onFailure { err ->
                    _userMessage.value = "同步失败：${err.localizedMessage ?: err.message}"
                }
            }
        }
    }

    private suspend fun buildSnapshotPayload(): String {
        val books = bookRepository.getAllBooks().first()
        val progressMap = bookRepository.getAllProgress().first()

        val records = books.mapNotNull { book ->
            val hash = book.fileHash ?: return@mapNotNull null
            val progress = progressMap[book.id]
            SyncBookRecord(
                fileHash = hash,
                title = book.title,
                author = book.author,
                format = book.format,
                remoteFileName = "${book.title.replace('/', '_')}-${hash.take(8)}.${book.format}",
                chapterIndex = progress?.resumeChapterIndex ?: 0,
                chapterProgress = progress?.resumeChapterProgress ?: 0f,
                progressPercent = progress?.resumeProgressPercent ?: 0f,
                lastReadTime = book.lastReadAt
            )
        }

        val metadata = SyncMetadata(
            version = 1,
            deviceId = android.os.Build.MODEL ?: "Android",
            deviceName = android.os.Build.PRODUCT ?: "Android Device",
            updatedAt = System.currentTimeMillis(),
            books = records
        )
        return json.encodeToString(SyncMetadata.serializer(), metadata)
    }

    private suspend fun mergeRemoteSnapshotToLocal(content: String) {
        runCatching {
            val metadata = json.decodeFromString(SyncMetadata.serializer(), content)
            val localBooks = bookRepository.getAllBooks().first()
            val progressMap = bookRepository.getAllProgress().first()

            for (record in metadata.books) {
                val localBook = localBooks.firstOrNull { it.fileHash == record.fileHash } ?: continue
                val localLastRead = localBook.lastReadAt
                val localProgress = progressMap[localBook.id]

                if (record.lastReadTime > localLastRead) {
                    bookRepository.saveProgress(
                        ReadingProgress(
                            bookId = localBook.id,
                            resumeChapterIndex = record.chapterIndex,
                            resumeCharOffset = 0,
                            resumeProgressPercent = record.progressPercent,
                            resumeChapterProgress = record.chapterProgress,
                            readChapterIndex = maxOf(localProgress?.readChapterIndex ?: 0, record.chapterIndex),
                            readCharOffset = localProgress?.readCharOffset ?: 0,
                            readChapterProgress = localProgress?.readChapterProgress ?: 0f,
                            readProgressPercent = maxOf(localProgress?.readProgressPercent ?: 0f, record.progressPercent),
                            updatedAt = record.lastReadTime
                        ),
                        readAt = record.lastReadTime
                    )
                }
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
