package com.dollchestra.aperire.data.repository

import android.content.Context
import android.os.Build
import android.util.Log
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.UpdateSettingsStore
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.domain.system.VersionMath
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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

fun UpdateCheckState.releaseOrNull(): RemoteRelease? = when (this) {
    is UpdateCheckState.Available -> release
    is UpdateCheckState.Downloading -> release
    is UpdateCheckState.ReadyToInstall -> release
    else -> null
}

enum class UpdateSheetTrigger {
    AutoPrompt,
    Manual,
}

data class AppUpdateState(
    val isNightlyBuild: Boolean = AppDataRegistry.config.isNightly,
    val updateChannel: UpdateChannel = if (AppDataRegistry.config.isNightly) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
    val autoCheckEnabled: Boolean = true,
    val checkState: UpdateCheckState = UpdateCheckState.Idle,
    val activeSheetTrigger: UpdateSheetTrigger? = null,
    val pendingAutoPromptReleaseKey: String? = null,
)

enum class AppUpdateMessage {
    UpToDate,
    CheckFailed,
    DownloadFailed,
}

sealed interface AppUpdateEvent {
    data class OpenUrl(val url: String) : AppUpdateEvent
    data class InstallApk(val apkPath: String) : AppUpdateEvent
    data class ShowToast(val message: AppUpdateMessage) : AppUpdateEvent
}

class AppUpdateManager(
    context: Context,
    private val updateRepository: AppUpdateRepository,
    private val updateSettingsStore: UpdateSettingsStore,
    private val isNightlyBuild: Boolean = AppDataRegistry.config.isNightly,
    private val installedVersionName: String = AppDataRegistry.config.versionName,
    private val installedVersionCode: Long = AppDataRegistry.config.versionCode,
    private val supportedAbisProvider: () -> List<String> = { Build.SUPPORTED_ABIS.toList() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val updatesDirProvider: () -> File = { File(context.applicationContext.cacheDir, APP_UPDATES_DIR_NAME) },
    private val apkVerifier: (File) -> Result<Unit> = { apkFile ->
        AppUpdateRepository.verifyDownloadedApk(context.applicationContext, apkFile)
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(
        AppUpdateState(
            isNightlyBuild = isNightlyBuild,
            updateChannel = if (isNightlyBuild) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _events = Channel<AppUpdateEvent>(Channel.BUFFERED)
    val events: Flow<AppUpdateEvent> = _events.receiveAsFlow()

    private var checkUpdateJob: Job? = null
    private var isManualCheckInFlight: Boolean = false
    private var downloadJob: Job? = null
    private var sessionDismissedReleaseKey: String? = null
    private var lastFailedAutoCheckAtMs: Long = 0L
    private var channelEpoch: Long = 0L

    init {
        scope.launch {
            updateSettingsStore.settingsFlow.collect { settings ->
                _state.update { current ->
                    val resolvedChannel = settings.effectiveChannel(isNightlyBuild)
                    val nextPending = if (settings.autoCheckEnabled) {
                        current.pendingAutoPromptReleaseKey?.takeUnless(settings::isReleaseSkipped)
                    } else {
                        null
                    }
                    if (
                        current.updateChannel == resolvedChannel &&
                        current.autoCheckEnabled == settings.autoCheckEnabled &&
                        current.pendingAutoPromptReleaseKey == nextPending
                    ) {
                        current
                    } else {
                        current.copy(
                            updateChannel = resolvedChannel,
                            autoCheckEnabled = settings.autoCheckEnabled,
                            pendingAutoPromptReleaseKey = nextPending,
                        )
                    }
                }
            }
        }
    }

    fun selectUpdateChannel(channel: UpdateChannel) {
        if (isNightlyBuild || channel == UpdateChannel.NIGHTLY) return
        if (_state.value.updateChannel == channel) return
        channelEpoch += 1L
        checkUpdateJob?.cancel()
        checkUpdateJob = null
        isManualCheckInFlight = false
        sessionDismissedReleaseKey = null
        lastFailedAutoCheckAtMs = 0L
        _state.update { current ->
            val isDownloading = current.checkState is UpdateCheckState.Downloading
            current.copy(
                updateChannel = channel,
                checkState = if (isDownloading) current.checkState else UpdateCheckState.Idle,
                activeSheetTrigger = if (isDownloading) current.activeSheetTrigger else null,
                pendingAutoPromptReleaseKey = null,
            )
        }
        scope.launch {
            updateSettingsStore.updateChannel(channel)
        }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        if (_state.value.autoCheckEnabled == enabled) return
        _state.update { current ->
            current.copy(
                autoCheckEnabled = enabled,
                pendingAutoPromptReleaseKey = if (enabled) current.pendingAutoPromptReleaseKey else null,
            )
        }
        scope.launch {
            updateSettingsStore.setAutoCheckEnabled(enabled)
        }
    }

    fun checkForUpdatesIfDue(): Job? {
        val currentCheckState = _state.value.checkState
        if (
            currentCheckState is UpdateCheckState.Available ||
            currentCheckState is UpdateCheckState.Downloading ||
            currentCheckState is UpdateCheckState.ReadyToInstall
        ) {
            return null
        }
        if (checkUpdateJob?.isActive == true) return checkUpdateJob
        val nowMs = clockMs()
        if (lastFailedAutoCheckAtMs > 0L && nowMs >= lastFailedAutoCheckAtMs &&
            nowMs - lastFailedAutoCheckAtMs < FAILED_AUTO_CHECK_BACKOFF_MS
        ) {
            return null
        }

        val startEpoch = channelEpoch
        isManualCheckInFlight = false
        val job = scope.launch {
            try {
                val settings = updateSettingsStore.settingsFlow.first()
                if (channelEpoch != startEpoch) return@launch
                val checkStartMs = clockMs()
                if (!settings.isAutoCheckDue(checkStartMs, isNightlyBuild)) return@launch
                val channel = settings.effectiveChannel(isNightlyBuild)
                val result = updateRepository.fetchLatestRelease(
                    channel = channel,
                    supportedAbis = supportedAbisProvider(),
                )
                if (channelEpoch != startEpoch) return@launch
                result.onSuccess { release ->
                    lastFailedAutoCheckAtMs = 0L
                    updateSettingsStore.recordAutoCheckTimestamp(clockMs())
                    if (release != null && isReleaseNewer(release)) {
                        val releaseKey = release.updateIdentityKey
                        val shouldQueuePrompt = !settings.isReleaseSkipped(releaseKey) &&
                            sessionDismissedReleaseKey != releaseKey &&
                            _state.value.activeSheetTrigger == null
                        _state.update { current ->
                            current.copy(
                                checkState = UpdateCheckState.Available(release),
                                pendingAutoPromptReleaseKey = if (shouldQueuePrompt) releaseKey else current.pendingAutoPromptReleaseKey,
                            )
                        }
                    } else {
                        _state.update { it.copy(checkState = UpdateCheckState.UpToDate) }
                    }
                }.onFailure {
                    lastFailedAutoCheckAtMs = clockMs()
                }
            } finally {
                checkUpdateJob = null
            }
        }
        checkUpdateJob = job
        return job
    }

    fun checkForUpdatesManually(): Job? {
        when (_state.value.checkState) {
            is UpdateCheckState.Available,
            is UpdateCheckState.Downloading,
            is UpdateCheckState.ReadyToInstall -> {
                _state.update {
                    it.copy(
                        activeSheetTrigger = UpdateSheetTrigger.Manual,
                        pendingAutoPromptReleaseKey = null,
                    )
                }
                return null
            }
            is UpdateCheckState.Checking -> return checkUpdateJob
            UpdateCheckState.Idle,
            UpdateCheckState.UpToDate,
            UpdateCheckState.Failed -> Unit
        }
        if (checkUpdateJob?.isActive == true) {
            if (isManualCheckInFlight) return checkUpdateJob
            checkUpdateJob?.cancel()
            checkUpdateJob = null
        }

        val startEpoch = channelEpoch
        isManualCheckInFlight = true
        _state.update {
            it.copy(
                checkState = UpdateCheckState.Checking,
                pendingAutoPromptReleaseKey = null,
            )
        }

        val job = scope.launch {
            try {
                val channel = updateSettingsStore.settingsFlow.first().effectiveChannel(isNightlyBuild)
                if (channelEpoch != startEpoch) return@launch
                val result = updateRepository.fetchLatestRelease(
                    channel = channel,
                    supportedAbis = supportedAbisProvider(),
                )
                if (channelEpoch != startEpoch) return@launch
                result.onSuccess { release ->
                    lastFailedAutoCheckAtMs = 0L
                    updateSettingsStore.recordAutoCheckTimestamp(clockMs())
                    if (release != null && isReleaseNewer(release)) {
                        _state.update {
                            it.copy(
                                checkState = UpdateCheckState.Available(release),
                                activeSheetTrigger = UpdateSheetTrigger.Manual,
                                pendingAutoPromptReleaseKey = null,
                            )
                        }
                    } else {
                        _state.update { it.copy(checkState = UpdateCheckState.UpToDate) }
                        _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.UpToDate))
                    }
                }.onFailure {
                    _state.update { it.copy(checkState = UpdateCheckState.Failed) }
                    _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.CheckFailed))
                }
            } finally {
                isManualCheckInFlight = false
                checkUpdateJob = null
            }
        }
        checkUpdateJob = job
        return job
    }

    fun presentPendingAutoPromptIfEligible() {
        _state.update { current ->
            val pendingKey = current.pendingAutoPromptReleaseKey ?: return@update current
            if (current.activeSheetTrigger != null) return@update current
            val release = current.checkState.releaseOrNull()
            if (release == null || release.updateIdentityKey != pendingKey) {
                return@update current.copy(pendingAutoPromptReleaseKey = null)
            }
            current.copy(
                activeSheetTrigger = UpdateSheetTrigger.AutoPrompt,
                pendingAutoPromptReleaseKey = null,
            )
        }
    }

    fun dismissUpdateSheet() {
        val current = _state.value
        if (current.checkState is UpdateCheckState.Downloading) return
        if (current.activeSheetTrigger == UpdateSheetTrigger.AutoPrompt) {
            sessionDismissedReleaseKey = current.checkState.releaseOrNull()?.updateIdentityKey
        }
        _state.update {
            it.copy(
                activeSheetTrigger = null,
                pendingAutoPromptReleaseKey = null,
            )
        }
    }

    fun skipCurrentRelease(): Job? {
        val current = _state.value
        if (current.checkState is UpdateCheckState.Downloading) return null
        val releaseKey = current.checkState.releaseOrNull()?.updateIdentityKey ?: return null
        sessionDismissedReleaseKey = releaseKey
        _state.update {
            it.copy(
                activeSheetTrigger = null,
                pendingAutoPromptReleaseKey = null,
            )
        }
        return scope.launch {
            updateSettingsStore.setSkippedReleaseKey(releaseKey)
        }
    }

    fun startOrResumeInstall() {
        when (val current = _state.value.checkState) {
            is UpdateCheckState.ReadyToInstall -> {
                scope.launch {
                    val exists = withContext(Dispatchers.IO) { File(current.apkPath).isFile }
                    if (exists) {
                        _events.send(AppUpdateEvent.InstallApk(current.apkPath))
                    } else {
                        beginApkDownload(current.release)
                    }
                }
            }
            is UpdateCheckState.Available -> beginApkDownload(current.release)
            else -> Unit
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update { current ->
            val state = current.checkState
            if (state is UpdateCheckState.Downloading) {
                current.copy(checkState = UpdateCheckState.Available(state.release))
            } else {
                current
            }
        }
    }

    private fun isReleaseNewer(release: RemoteRelease): Boolean = VersionMath.isUpdateAvailable(
        remoteTag = release.tagName,
        currentVersion = installedVersionName,
        remoteVersionCode = release.versionCode,
        currentVersionCode = installedVersionCode,
    )

    private fun beginApkDownload(release: RemoteRelease) {
        val asset = release.apkAsset
        if (asset == null) {
            scope.launch { _events.send(AppUpdateEvent.OpenUrl(release.htmlUrl)) }
            return
        }
        if (downloadJob?.isActive == true) return

        val updatesDir = updatesDirProvider()
        _state.update { current ->
            current.copy(
                checkState = UpdateCheckState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = asset.sizeBytes,
                ),
                activeSheetTrigger = current.activeSheetTrigger ?: UpdateSheetTrigger.Manual,
            )
        }

        downloadJob = scope.launch {
            try {
                val result = updateRepository.downloadApk(
                    asset = asset,
                    updatesDir = updatesDir,
                    onProgress = { downloaded, total ->
                        _state.update { current ->
                            if (current.checkState is UpdateCheckState.Downloading) {
                                current.copy(
                                    checkState = UpdateCheckState.Downloading(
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
                        apkVerifier(apkFile).also { res ->
                            if (res.isFailure) apkFile.delete()
                        }
                    }
                    if (verifyResult.isFailure) {
                        Log.w(TAG, "APK signature or version verification failed", verifyResult.exceptionOrNull())
                        _state.update { it.copy(checkState = UpdateCheckState.Available(release)) }
                        _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.DownloadFailed))
                        return@onSuccess
                    }
                    _state.update {
                        it.copy(checkState = UpdateCheckState.ReadyToInstall(release, apkFile.absolutePath))
                    }
                    _events.send(AppUpdateEvent.InstallApk(apkFile.absolutePath))
                }.onFailure { e ->
                    Log.w(TAG, "APK download failed", e)
                    _state.update { it.copy(checkState = UpdateCheckState.Available(release)) }
                    _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.DownloadFailed))
                }
            } finally {
                downloadJob = null
            }
        }
    }

    private companion object {
        const val TAG = "AppUpdateManager"
        const val APP_UPDATES_DIR_NAME = "app_updates"
        const val FAILED_AUTO_CHECK_BACKOFF_MS = 15L * 60L * 1_000L
    }
}
