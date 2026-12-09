package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.res.Resources
import android.util.Log
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import java.io.IOException
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.ui.compose.LibraryDefaults
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.m3.libraryColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object LicensesDefaults {
    val LoadingIndicatorStroke = 3.dp
    val LoadingIndicatorSize = 36.dp
}

sealed interface LicensesUiState {
    data object Loading : LicensesUiState
    data class Loaded(val libraries: Libs) : LicensesUiState
    data object Error : LicensesUiState
}

class LicensesViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow<LicensesUiState>(LicensesUiState.Loading)
    val uiState: StateFlow<LicensesUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadLicenses()
    }

    fun retry() {
        loadLicenses()
    }

    private fun loadLicenses() {
        loadJob?.cancel()
        _uiState.value = LicensesUiState.Loading
        loadJob = viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                try {
                    val json = getApplication<Application>()
                        .resources
                        .openRawResource(R.raw.aboutlibraries)
                        .bufferedReader()
                        .use { it.readText() }
                    Libs.Builder().withJson(json).build()
                } catch (e: Resources.NotFoundException) {
                    Log.w(TAG, "Failed to load open-source licenses", e)
                    null
                } catch (e: IOException) {
                    Log.w(TAG, "Failed to load open-source licenses", e)
                    null
                } catch (e: IllegalArgumentException) {
                    Log.w(TAG, "Failed to load open-source licenses", e)
                    null
                }
            }
            _uiState.value = if (resolved != null && resolved.libraries.isNotEmpty()) {
                LicensesUiState.Loaded(resolved)
            } else {
                LicensesUiState.Error
            }
        }
    }

    private companion object {
        const val TAG = "LicensesViewModel"
    }
}

@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LicensesViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LicensesContent(
        uiState = uiState,
        onBack = onBack,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

@Composable
fun LicensesContent(
    uiState: LicensesUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AperireScaffold(
        title = stringResource(R.string.about_licenses),
        collapsingTitle = true,
        onBack = onBack,
        modifier = modifier,
    ) { contentPadding ->
        when (uiState) {
            LicensesUiState.Error -> {
                AperireEmptyState(
                    title = stringResource(R.string.about_licenses_error),
                    icon = AperireIcons.Description,
                    decoration = AperireEmptyStateDecoration.Interrupted,
                    tone = AperireEmptyStateTone.Error,
                    action = {
                        Button(onClick = onRetry) {
                            Text(text = stringResource(R.string.about_licenses_retry))
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                )
            }
            LicensesUiState.Loading -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = LicensesDefaults.LoadingIndicatorStroke,
                        modifier = Modifier.size(LicensesDefaults.LoadingIndicatorSize)
                    )
                }
            }
            is LicensesUiState.Loaded -> {
                LibrariesContainer(
                    libraries = uiState.libraries,
                    colors = LibraryDefaults.libraryColors(
                        libraryBackgroundColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding
                )
            }
        }
    }
}
