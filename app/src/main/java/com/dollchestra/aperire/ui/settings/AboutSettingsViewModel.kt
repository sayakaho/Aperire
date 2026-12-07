package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.BuildConfig
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.UpdateSettingsStore
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.data.repository.RemoteRelease
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.domain.system.VersionMath
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val release: RemoteRelease) : UpdateCheckState
    data class Downloading(
        val release: RemoteRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateCheckState
    data class ReadyToInstall(
        val release: RemoteRelease,
        val apkPath: String,
    ) : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object Failed : UpdateCheckState
}

enum class LegalDocumentType(
    @get:StringRes val titleRes: Int,
    val assetPath: String,
    val fallbackUrl: String,
    val isMarkdown: Boolean,
) {
    ProjectLicense(
        titleRes = R.string.about_project_license,
        assetPath = "legal/LICENSE",
        fallbackUrl = AppUpdateRepository.GITHUB_LICENSE,
        isMarkdown = false,
    ),
    PrivacyPolicy(
        titleRes = R.string.about_privacy_policy,
        assetPath = "legal/PRIVACY.md",
        fallbackUrl = AppUpdateRepository.GITHUB_PRIVACY_POLICY,
        isMarkdown = true,
    ),
}

sealed interface ChangelogUiState {
    data object Loading : ChangelogUiState
    data class Loaded(val releases: List<RemoteRelease>) : ChangelogUiState
    data object Error : ChangelogUiState
}

sealed interface LegalDocumentUiState {
    data object Loading : LegalDocumentUiState
    data class Loaded(val content: String) : LegalDocumentUiState
    data object Error : LegalDocumentUiState
}

sealed interface AboutSheetState {
    data object None : AboutSheetState
    data object Update : AboutSheetState
    data class Changelog(val state: ChangelogUiState) : AboutSheetState
    data class LegalDocument(
        val document: LegalDocumentType,
        val state: LegalDocumentUiState,
    ) : AboutSheetState
}

sealed interface AboutUiEvent {
    data class OpenUrl(val url: String) : AboutUiEvent
    data class InstallApk(val apkPath: String) : AboutUiEvent
    data class ShowToast(@param:StringRes val messageRes: Int) : AboutUiEvent
}

data class AboutUiState(
    val versionName: String = DEFAULT_VERSION_NAME,
    val versionCode: Long = DEFAULT_VERSION_CODE,
    val isNightlyBuild: Boolean = BuildConfig.IS_NIGHTLY,
    val updateChannel: UpdateChannel = if (BuildConfig.IS_NIGHTLY) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val activeSheet: AboutSheetState = AboutSheetState.None,
) {
    companion object {
        const val DEFAULT_VERSION_NAME = BuildConfig.VERSION_NAME
        val DEFAULT_VERSION_CODE: Long = BuildConfig.VERSION_CODE.toLong()
    }
}

class AboutSettingsViewModel(
    application: Application,
    private val updateRepository: AppUpdateRepository = AppDataRegistry.appUpdateRepository(application),
    private val updateSettingsStore: UpdateSettingsStore = AppDataRegistry.updateSettingsStore(application),
    private val isNightlyBuild: Boolean = BuildConfig.IS_NIGHTLY,
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        updateRepository = AppDataRegistry.appUpdateRepository(application),
        updateSettingsStore = AppDataRegistry.updateSettingsStore(application),
        isNightlyBuild = BuildConfig.IS_NIGHTLY,
    )

    private val _uiState = MutableStateFlow(
        cachedVersionInfo?.let { (name, code) ->
            AboutUiState(
                versionName = name,
                versionCode = code,
                isNightlyBuild = isNightlyBuild,
                updateChannel = if (isNightlyBuild) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
            )
        } ?: AboutUiState(
            isNightlyBuild = isNightlyBuild,
            updateChannel = if (isNightlyBuild) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
        )
    )
    val uiState: StateFlow<AboutUiState> = _uiState.asStateFlow()

    init {
        if (!isNightlyBuild) {
            viewModelScope.launch {
                updateSettingsStore.channelFlow.collect { channel ->
                    _uiState.update { current ->
                        if (current.updateChannel == channel) {
                            current
                        } else {
                            current.copy(updateChannel = channel)
                        }
                    }
                }
            }
        }
    }

    private val _uiEvents = Channel<AboutUiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<AboutUiEvent> = _uiEvents.receiveAsFlow()

    private var downloadJob: Job? = null
    private var changelogJob: Job? = null
    private var legalDocJob: Job? = null
    private var cachedReleases: List<RemoteRelease>? = null
    private val cachedLegalDocuments = mutableMapOf<LegalDocumentType, String>()

    private val versionLoadDeferred: Deferred<Pair<String, Long>>? = if (cachedVersionInfo == null) {
        viewModelScope.async(Dispatchers.IO) {
            loadVersionInfo(application).also { info ->
                _uiState.update { it.copy(versionName = info.first, versionCode = info.second) }
            }
        }
    } else {
        null
    }

    fun selectUpdateChannel(channel: UpdateChannel) {
        if (isNightlyBuild || channel == UpdateChannel.NIGHTLY) return
        _uiState.update { current ->
            if (current.updateChannel == channel) return@update current
            val nextUpdateState = if (current.updateState is UpdateCheckState.Downloading) {
                current.updateState
            } else {
                UpdateCheckState.Idle
            }
            current.copy(updateChannel = channel, updateState = nextUpdateState)
        }
        viewModelScope.launch {
            updateSettingsStore.updateChannel(channel)
        }
    }

    fun checkForUpdates() {
        when (_uiState.value.updateState) {
            is UpdateCheckState.Available,
            is UpdateCheckState.Downloading,
            is UpdateCheckState.ReadyToInstall -> {
                _uiState.update { it.copy(activeSheet = AboutSheetState.Update) }
                return
            }
            is UpdateCheckState.Checking -> return
            UpdateCheckState.Idle,
            UpdateCheckState.UpToDate,
            UpdateCheckState.Failed -> Unit
        }
        if (!tryEnterCheckingState()) return

        viewModelScope.launch {
            val (installedVersion, installedVersionCode) = versionLoadDeferred?.await()
                ?: cachedVersionInfo
                ?: withContext(Dispatchers.IO) { loadVersionInfo(getApplication()) }
            val channel = _uiState.value.updateChannel
            val result = updateRepository.fetchLatestRelease(
                channel = channel,
                supportedAbis = Build.SUPPORTED_ABIS.toList(),
            )
            result.onSuccess { release ->
                if (
                    release != null &&
                    VersionMath.isUpdateAvailable(
                        remoteTag = release.tagName,
                        currentVersion = installedVersion,
                        remoteVersionCode = release.versionCode,
                        currentVersionCode = installedVersionCode,
                    )
                ) {
                    _uiState.update {
                        it.copy(
                            updateState = UpdateCheckState.Available(release),
                            activeSheet = AboutSheetState.Update,
                        )
                    }
                } else {
                    _uiState.update { it.copy(updateState = UpdateCheckState.UpToDate) }
                    _uiEvents.send(AboutUiEvent.ShowToast(R.string.about_check_update_latest))
                }
            }.onFailure {
                _uiState.update { it.copy(updateState = UpdateCheckState.Failed) }
                _uiEvents.send(AboutUiEvent.ShowToast(R.string.about_check_update_failed))
            }
        }
    }

    fun startOrResumeUpdateInstall() {
        when (val state = _uiState.value.updateState) {
            is UpdateCheckState.ReadyToInstall -> {
                if (File(state.apkPath).isFile) {
                    viewModelScope.launch {
                        _uiEvents.send(AboutUiEvent.InstallApk(state.apkPath))
                    }
                } else {
                    beginApkDownload(state.release)
                }
            }
            is UpdateCheckState.Available -> beginApkDownload(state.release)
            else -> Unit
        }
    }

    fun cancelUpdateDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update { current ->
            val state = current.updateState
            if (state is UpdateCheckState.Downloading) {
                current.copy(updateState = UpdateCheckState.Available(state.release))
            } else {
                current
            }
        }
    }

    fun openChangelog(forceRefresh: Boolean = false) {
        val cached = cachedReleases
        if (!forceRefresh && cached != null) {
            _uiState.update { it.copy(activeSheet = AboutSheetState.Changelog(ChangelogUiState.Loaded(cached))) }
            return
        }

        changelogJob?.cancel()
        _uiState.update { it.copy(activeSheet = AboutSheetState.Changelog(ChangelogUiState.Loading)) }
        changelogJob = viewModelScope.launch {
            val result = updateRepository.fetchReleases(supportedAbis = Build.SUPPORTED_ABIS.toList())
            result.onSuccess { releases ->
                cachedReleases = releases
                _uiState.update { current ->
                    if (current.activeSheet is AboutSheetState.Changelog) {
                        current.copy(activeSheet = AboutSheetState.Changelog(ChangelogUiState.Loaded(releases)))
                    } else {
                        current
                    }
                }
            }.onFailure {
                _uiState.update { current ->
                    if (current.activeSheet is AboutSheetState.Changelog) {
                        current.copy(activeSheet = AboutSheetState.Changelog(ChangelogUiState.Error))
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun openLegalDocument(document: LegalDocumentType) {
        cachedLegalDocuments[document]?.let { content ->
            _uiState.update {
                it.copy(activeSheet = AboutSheetState.LegalDocument(document, LegalDocumentUiState.Loaded(content)))
            }
            return
        }

        legalDocJob?.cancel()
        _uiState.update {
            it.copy(activeSheet = AboutSheetState.LegalDocument(document, LegalDocumentUiState.Loading))
        }
        legalDocJob = viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().assets.open(document.assetPath)
                        .bufferedReader()
                        .use { it.readText().trim() }
                        .takeIf { it.isNotEmpty() }
                } catch (e: IOException) {
                    Log.w(TAG, "Failed to read legal asset ${document.assetPath}", e)
                    null
                }
            }
            val nextState = if (text != null) {
                cachedLegalDocuments[document] = text
                LegalDocumentUiState.Loaded(text)
            } else {
                LegalDocumentUiState.Error
            }
            _uiState.update { current ->
                val sheet = current.activeSheet
                if (sheet is AboutSheetState.LegalDocument && sheet.document == document) {
                    current.copy(activeSheet = AboutSheetState.LegalDocument(document, nextState))
                } else {
                    current
                }
            }
        }
    }

    fun dismissSheet() {
        if (_uiState.value.activeSheet is AboutSheetState.Update &&
            _uiState.value.updateState is UpdateCheckState.Downloading
        ) {
            return
        }
        _uiState.update { it.copy(activeSheet = AboutSheetState.None) }
    }

    fun buildReportIssueUrl(): String {
        val state = _uiState.value
        val device = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
        return AppUpdateRepository.buildPrefilledIssueUrl(
            versionName = state.versionName,
            versionCode = state.versionCode,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            deviceModel = device,
        )
    }

    private fun beginApkDownload(release: RemoteRelease) {
        val asset = release.apkAsset
        if (asset == null) {
            viewModelScope.launch {
                _uiEvents.send(AboutUiEvent.OpenUrl(release.htmlUrl))
            }
            return
        }
        if (downloadJob?.isActive == true) return

        val updatesDir = File(getApplication<Application>().cacheDir, APP_UPDATES_DIR_NAME)
        _uiState.update {
            it.copy(
                updateState = UpdateCheckState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = asset.sizeBytes,
                ),
                activeSheet = AboutSheetState.Update,
            )
        }

        downloadJob = viewModelScope.launch {
            try {
                val result = updateRepository.downloadApk(
                    asset = asset,
                    updatesDir = updatesDir,
                    onProgress = { downloaded, total ->
                        _uiState.update { current ->
                            if (current.updateState is UpdateCheckState.Downloading) {
                                current.copy(
                                    updateState = UpdateCheckState.Downloading(
                                        release = release,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    },
                )
                result.onSuccess { apkFile ->
                    val verifyResult = AppUpdateRepository.verifyDownloadedApk(getApplication(), apkFile)
                    if (verifyResult.isFailure) {
                        apkFile.delete()
                        Log.w(TAG, "APK signature or version verification failed", verifyResult.exceptionOrNull())
                        _uiState.update { it.copy(updateState = UpdateCheckState.Available(release)) }
                        _uiEvents.send(AboutUiEvent.ShowToast(R.string.about_update_download_failed))
                        return@onSuccess
                    }
                    _uiState.update {
                        it.copy(updateState = UpdateCheckState.ReadyToInstall(release, apkFile.absolutePath))
                    }
                    _uiEvents.send(AboutUiEvent.InstallApk(apkFile.absolutePath))
                }.onFailure { e ->
                    Log.w(TAG, "APK download failed", e)
                    _uiState.update { it.copy(updateState = UpdateCheckState.Available(release)) }
                    _uiEvents.send(AboutUiEvent.ShowToast(R.string.about_update_download_failed))
                }
            } finally {
                downloadJob = null
            }
        }
    }

    private fun tryEnterCheckingState(): Boolean {
        while (true) {
            val current = _uiState.value
            if (current.updateState is UpdateCheckState.Checking) return false
            if (_uiState.compareAndSet(current, current.copy(updateState = UpdateCheckState.Checking))) {
                return true
            }
        }
    }

    companion object {
        const val GITHUB_REPO = AppUpdateRepository.GITHUB_REPO
        const val GITHUB_RELEASES = AppUpdateRepository.GITHUB_RELEASES
        const val GITHUB_NIGHTLY_RELEASE = AppUpdateRepository.GITHUB_NIGHTLY_RELEASE
        const val GITHUB_ISSUES = AppUpdateRepository.GITHUB_ISSUES
        const val GITHUB_LICENSE = AppUpdateRepository.GITHUB_LICENSE
        const val GITHUB_PRIVACY_POLICY = AppUpdateRepository.GITHUB_PRIVACY_POLICY

        private const val TAG = "AboutSettingsViewModel"
        private const val APP_UPDATES_DIR_NAME = "app_updates"

        private val versionLock = Any()

        @Volatile
        private var cachedVersionInfo: Pair<String, Long>? = null

        fun warmupVersionInfo(context: Context) {
            if (cachedVersionInfo == null) {
                loadVersionInfo(context.applicationContext)
            }
        }

        private fun loadVersionInfo(context: Context): Pair<String, Long> {
            cachedVersionInfo?.let { return it }
            return synchronized(versionLock) {
                cachedVersionInfo?.let { return@synchronized it }
                val packageInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        context.packageManager.getPackageInfo(
                            context.packageName,
                            PackageManager.PackageInfoFlags.of(0)
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        context.packageManager.getPackageInfo(context.packageName, 0)
                    }
                }.getOrNull()

                val info = (packageInfo?.versionName ?: AboutUiState.DEFAULT_VERSION_NAME) to
                    (packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: AboutUiState.DEFAULT_VERSION_CODE)
                cachedVersionInfo = info
                info
            }
        }
    }
}
