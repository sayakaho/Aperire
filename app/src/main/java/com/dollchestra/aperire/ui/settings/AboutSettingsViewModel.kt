package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.domain.system.VersionMath
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val version: String, val releaseUrl: String) : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object Failed : UpdateCheckState
}

sealed interface AboutUiEvent {
    data class OpenUrl(val url: String) : AboutUiEvent
    data class ShowToast(@param:StringRes val messageRes: Int) : AboutUiEvent
}

data class AboutUiState(
    val versionName: String = "1.0.0",
    val versionCode: Long = 1L,
    val updateState: UpdateCheckState = UpdateCheckState.Idle
)

class AboutSettingsViewModel(
    application: Application,
    private val updateRepository: AppUpdateRepository = AppDataRegistry.appUpdateRepository(application)
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        updateRepository = AppDataRegistry.appUpdateRepository(application)
    )

    private val _uiState = MutableStateFlow(resolveInitialState(application))
    val uiState: StateFlow<AboutUiState> = _uiState.asStateFlow()

    private val _uiEvents = Channel<AboutUiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<AboutUiEvent> = _uiEvents.receiveAsFlow()

    private val isChecking = AtomicBoolean(false)

    fun checkForUpdates() {
        val currentUpdateState = _uiState.value.updateState
        if (currentUpdateState is UpdateCheckState.Available) {
            viewModelScope.launch {
                _uiEvents.send(AboutUiEvent.OpenUrl(currentUpdateState.releaseUrl))
            }
            return
        }
        if (!isChecking.compareAndSet(false, true)) return

        _uiState.update { it.copy(updateState = UpdateCheckState.Checking) }
        viewModelScope.launch {
            try {
                val result = updateRepository.fetchLatestRelease()
                result.onSuccess { release ->
                    if (release != null && VersionMath.isNewerVersion(release.tagName, _uiState.value.versionName)) {
                        _uiState.update {
                            it.copy(updateState = UpdateCheckState.Available(release.tagName, release.htmlUrl))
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
                isChecking.set(false)
            }
        }
    }

    companion object {
        const val GITHUB_REPO = AppUpdateRepository.GITHUB_REPO
        const val GITHUB_RELEASES = AppUpdateRepository.GITHUB_RELEASES
        const val GITHUB_ISSUES = AppUpdateRepository.GITHUB_ISSUES
        const val GITHUB_LICENSE = AppUpdateRepository.GITHUB_LICENSE

        private fun resolveInitialState(application: Application): AboutUiState {
            val packageInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    application.packageManager.getPackageInfo(
                        application.packageName,
                        android.content.pm.PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    application.packageManager.getPackageInfo(application.packageName, 0)
                }
            }.getOrNull()

            return AboutUiState(
                versionName = packageInfo?.versionName ?: "1.0.0",
                versionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 1L
            )
        }
    }
}
