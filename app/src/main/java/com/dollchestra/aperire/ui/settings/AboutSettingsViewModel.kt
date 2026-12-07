package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

sealed interface SheetLoadState<out T> {
    data object Loading : SheetLoadState<Nothing>
    data class Loaded<T>(val data: T) : SheetLoadState<T>
    data object Error : SheetLoadState<Nothing>
}

sealed interface AboutSheetState {
    data object None : AboutSheetState
    data object Update : AboutSheetState
    data class Changelog(val state: SheetLoadState<List<RemoteRelease>>) : AboutSheetState
    data class LegalDocument(
        val document: LegalDocumentType,
        val state: SheetLoadState<String>,
    ) : AboutSheetState
}

sealed interface AboutUiEvent {
    data class OpenUrl(val url: String) : AboutUiEvent
    data class InstallApk(val apkPath: String) : AboutUiEvent
    data class ShowToast(@param:StringRes val messageRes: Int) : AboutUiEvent
}

data class AboutUiState(
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Long = BuildConfig.VERSION_CODE.toLong(),
    val isNightlyBuild: Boolean = BuildConfig.IS_NIGHTLY,
    val updateChannel: UpdateChannel = if (BuildConfig.IS_NIGHTLY) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val activeSheet: AboutSheetState = AboutSheetState.None,
)

class AboutSettingsViewModel @JvmOverloads constructor(
    application: Application,
    private val updateRepository: AppUpdateRepository = AppDataRegistry.appUpdateRepository(application),
    private val updateSettingsStore: UpdateSettingsStore = AppDataRegistry.updateSettingsStore(application),
    private val isNightlyBuild: Boolean = BuildConfig.IS_NIGHTLY,
    private val installedVersionName: String = BuildConfig.VERSION_NAME,
    private val installedVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        AboutUiState(
            versionName = installedVersionName,
            versionCode = installedVersionCode,
            isNightlyBuild = isNightlyBuild,
            updateChannel = if (isNightlyBuild) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
        )
    )
    val uiState: StateFlow<AboutUiState> = _uiState.asStateFlow()

    private val _uiEvents = Channel<AboutUiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<AboutUiEvent> = _uiEvents.receiveAsFlow()

    private var checkUpdateJob: Job? = null
    private var downloadJob: Job? = null
    private var changelogJob: Job? = null
    private var legalDocJob: Job? = null
    private var cachedReleases: List<RemoteRelease>? = null
    private val cachedLegalDocuments = mutableMapOf<LegalDocumentType, String>()

    init {
        if (!isNightlyBuild) {
            viewModelScope.launch {
                updateSettingsStore.channelFlow.collect { channel ->
                    _uiState.update { current ->
                        if (current.updateChannel == channel) current else current.copy(updateChannel = channel)
                    }
                }
            }
        }
    }

    fun selectUpdateChannel(channel: UpdateChannel) {
        if (isNightlyBuild || channel == UpdateChannel.NIGHTLY) return
        if (_uiState.value.updateChannel == channel) return
        checkUpdateJob?.cancel()
        checkUpdateJob = null
        _uiState.update { current ->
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
        if (checkUpdateJob?.isActive == true) return

        val channel = _uiState.value.updateChannel
        _uiState.update { it.copy(updateState = UpdateCheckState.Checking) }

        checkUpdateJob = viewModelScope.launch {
            try {
                val result = updateRepository.fetchLatestRelease(
                    channel = channel,
                    supportedAbis = Build.SUPPORTED_ABIS.toList(),
                )
                if (_uiState.value.updateChannel != channel) return@launch
                result.onSuccess { release ->
                    if (
                        release != null &&
                        VersionMath.isUpdateAvailable(
                            remoteTag = release.tagName,
                            currentVersion = installedVersionName,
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
            } finally {
                checkUpdateJob = null
            }
        }
    }

    fun startOrResumeUpdateInstall() {
        when (val state = _uiState.value.updateState) {
            is UpdateCheckState.ReadyToInstall -> {
                viewModelScope.launch {
                    val exists = withContext(Dispatchers.IO) { File(state.apkPath).isFile }
                    if (exists) {
                        _uiEvents.send(AboutUiEvent.InstallApk(state.apkPath))
                    } else {
                        beginApkDownload(state.release)
                    }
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
            _uiState.update { it.copy(activeSheet = AboutSheetState.Changelog(SheetLoadState.Loaded(cached))) }
            return
        }

        changelogJob?.cancel()
        _uiState.update { it.copy(activeSheet = AboutSheetState.Changelog(SheetLoadState.Loading)) }
        changelogJob = viewModelScope.launch {
            val result = updateRepository.fetchReleases(supportedAbis = Build.SUPPORTED_ABIS.toList())
            val nextState = result.fold(
                onSuccess = { releases ->
                    cachedReleases = releases
                    SheetLoadState.Loaded(releases)
                },
                onFailure = { SheetLoadState.Error },
            )
            _uiState.update { current ->
                if (current.activeSheet is AboutSheetState.Changelog) {
                    current.copy(activeSheet = AboutSheetState.Changelog(nextState))
                } else {
                    current
                }
            }
        }
    }

    fun openLegalDocument(document: LegalDocumentType) {
        cachedLegalDocuments[document]?.let { content ->
            _uiState.update {
                it.copy(activeSheet = AboutSheetState.LegalDocument(document, SheetLoadState.Loaded(content)))
            }
            return
        }

        legalDocJob?.cancel()
        _uiState.update {
            it.copy(activeSheet = AboutSheetState.LegalDocument(document, SheetLoadState.Loading))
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
                SheetLoadState.Loaded(text)
            } else {
                SheetLoadState.Error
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
        val state = _uiState.value
        if (state.activeSheet is AboutSheetState.Update && state.updateState is UpdateCheckState.Downloading) {
            return
        }
        _uiState.update { it.copy(activeSheet = AboutSheetState.None) }
    }

    fun buildReportIssueUrl(): String {
        val device = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
        return AppUpdateRepository.buildPrefilledIssueUrl(
            versionName = installedVersionName,
            versionCode = installedVersionCode,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            deviceModel = device,
        )
    }

    private fun beginApkDownload(release: RemoteRelease) {
        val asset = release.apkAsset
        if (asset == null) {
            viewModelScope.launch { _uiEvents.send(AboutUiEvent.OpenUrl(release.htmlUrl)) }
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
                    val verifyResult = withContext(Dispatchers.IO) {
                        AppUpdateRepository.verifyDownloadedApk(getApplication(), apkFile).also { res ->
                            if (res.isFailure) apkFile.delete()
                        }
                    }
                    if (verifyResult.isFailure) {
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

    private companion object {
        const val TAG = "AboutSettingsViewModel"
        const val APP_UPDATES_DIR_NAME = "app_updates"
    }
}
