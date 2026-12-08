package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.repo.InstalledExtensionRecord
import com.dollchestra.aperire.data.extension.repo.OfficialExtensionUpdateResult
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.EmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.discover.CompactMetaPill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ExtensionManagementItem(
    val record: InstalledExtensionRecord,
    val supportsAuth: Boolean = false,
    val authStatus: ExtensionAuthStatus? = null,
)

@Immutable
data class ExtensionManagementUiState(
    val items: List<ExtensionManagementItem> = emptyList(),
    val isCheckingUpdates: Boolean = false,
)

class ExtensionManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)

    private val _uiState = MutableStateFlow(ExtensionManagementUiState())
    val uiState: StateFlow<ExtensionManagementUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.installedExtensions.collect { records ->
                val prevById = _uiState.value.items.associateBy { it.record.manifest.id }
                _uiState.update { current ->
                    current.copy(
                        items = records.map { rec ->
                            val existing = prevById[rec.manifest.id]
                            ExtensionManagementItem(
                                record = rec,
                                supportsAuth = existing?.supportsAuth ?: false,
                                authStatus = existing?.authStatus,
                            )
                        }
                    )
                }
                refreshAuthStatuses(records)
            }
        }
    }

    fun refreshStatuses() {
        val records = extensionRepository.listInstalledExtensions()
        refreshAuthStatuses(records)
    }

    private fun refreshAuthStatuses(records: List<InstalledExtensionRecord>) {
        records.forEach { rec ->
            val extId = rec.manifest.id
            viewModelScope.launch {
                val caps = runCatching { extensionRepository.getCapabilities(extId) }.getOrNull()
                val supportsAuth = caps?.auth != null
                val authStatus = if (supportsAuth) {
                    runCatching { extensionRepository.checkAuthStatus(extId) }
                        .getOrElse { ExtensionAuthStatus(isLoggedIn = false) }
                } else {
                    null
                }
                _uiState.update { current ->
                    current.copy(
                        items = current.items.map { item ->
                            if (item.record.manifest.id == extId) {
                                item.copy(supportsAuth = supportsAuth, authStatus = authStatus)
                            } else {
                                item
                            }
                        }
                    )
                }
            }
        }
    }

    suspend fun checkForOfficialUpdates(): Result<OfficialExtensionUpdateResult> {
        if (_uiState.value.isCheckingUpdates) {
            return Result.failure(IllegalStateException("Already checking updates"))
        }
        _uiState.update { it.copy(isCheckingUpdates = true) }
        return try {
            runCatching {
                extensionRepository.checkAndInstallOfficialUpdates()
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        } finally {
            _uiState.update { it.copy(isCheckingUpdates = false) }
        }
    }
}

@Composable
fun ExtensionManagementScreen(
    viewModel: ExtensionManagementViewModel,
    onBack: () -> Unit,
    onOpenExtensionLogin: (extensionId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshStatuses()
        onPauseOrDispose {}
    }

    ExtensionManagementContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenExtensionLogin = onOpenExtensionLogin,
        onCheckUpdates = {
            coroutineScope.launch {
                val result = viewModel.checkForOfficialUpdates()
                result.onSuccess { updateResult ->
                    val count = updateResult.updatedExtensionIds.size
                    val message = if (count > 0) {
                        context.resources.getQuantityString(
                            R.plurals.extensions_management_updated_count,
                            count,
                            count,
                        )
                    } else {
                        context.getString(R.string.extensions_management_up_to_date)
                    }
                    snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                }.onFailure { err ->
                    val reason = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.discover_error_network)
                    snackbarHostState.showSnackbar(
                        context.getString(R.string.extensions_management_check_failed, reason),
                        duration = SnackbarDuration.Short,
                    )
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
fun ExtensionManagementContent(
    state: ExtensionManagementUiState,
    onBack: () -> Unit,
    onOpenExtensionLogin: (extensionId: String) -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = MaterialTheme.colorScheme
    AperireScaffold(
        title = stringResource(R.string.extensions_management_title),
        collapsingTitle = true,
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            settingsSections {
                section(
                    keyPrefix = "extensions_installed",
                    titleRes = R.string.extensions_management_section_installed,
                ) {
                    if (state.items.isEmpty()) {
                        block(key = "extensions_empty") {
                            ExpressiveEmptyState(
                                title = stringResource(R.string.discover_empty_extensions_title),
                                description = stringResource(R.string.discover_empty_extensions_desc),
                                icon = AperireIcons.Explore,
                                decoration = EmptyStateDecoration.Radar,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        segmentedGroup {
                            state.items.forEach { item ->
                                val manifest = item.record.manifest
                                item(key = manifest.id) {
                                    ExpressiveSegmentedListItem(
                                        selected = false,
                                        onClick = if (item.supportsAuth) {
                                            { onOpenExtensionLogin(manifest.id) }
                                        } else {
                                            null
                                        },
                                        leadingContent = {
                                            Icon(
                                                imageVector = AperireIcons.Public,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                        },
                                        content = {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(vertical = 2.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = manifest.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colors.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    CompactMetaPill(
                                                        text = "v${manifest.version}",
                                                        containerColor = colors.surfaceContainerHigh,
                                                        contentColor = colors.onSurfaceVariant,
                                                    )
                                                    CompactMetaPill(
                                                        text = stringResource(
                                                            if (item.record.isHotUpdated) {
                                                                R.string.extensions_management_badge_hot_updated
                                                            } else {
                                                                R.string.extensions_management_badge_bundled
                                                            }
                                                        ),
                                                        containerColor = if (item.record.isHotUpdated) {
                                                            colors.tertiaryContainer
                                                        } else {
                                                            colors.secondaryContainer
                                                        },
                                                        contentColor = if (item.record.isHotUpdated) {
                                                            colors.onTertiaryContainer
                                                        } else {
                                                            colors.onSecondaryContainer
                                                        },
                                                    )
                                                }

                                                if (manifest.domains.isNotEmpty()) {
                                                    Text(
                                                        text = manifest.domains.joinToString(", "),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = colors.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }

                                                if (item.supportsAuth) {
                                                    val auth = item.authStatus
                                                    val accountLabel = when {
                                                        auth?.isLoggedIn == true && !auth.displayName.isNullOrBlank() ->
                                                            stringResource(R.string.discover_account_signed_in_as, auth.displayName)
                                                        auth?.isLoggedIn == true ->
                                                            stringResource(R.string.discover_account_signed_in)
                                                        else ->
                                                            stringResource(R.string.discover_account_not_signed_in)
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = if (auth?.isLoggedIn == true) {
                                                                AperireIcons.CheckCircle
                                                            } else {
                                                                AperireIcons.AccountCircle
                                                            },
                                                            contentDescription = null,
                                                            tint = if (auth?.isLoggedIn == true) {
                                                                colors.primary
                                                            } else {
                                                                colors.onSurfaceVariant
                                                            },
                                                            modifier = Modifier.size(14.dp),
                                                        )
                                                        Text(
                                                            text = accountLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (auth?.isLoggedIn == true) {
                                                                colors.primary
                                                            } else {
                                                                colors.onSurfaceVariant
                                                            },
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        trailingContent = if (item.supportsAuth) {
                                            {
                                                Icon(
                                                    imageVector = AperireIcons.KeyboardArrowRight,
                                                    contentDescription = stringResource(R.string.discover_account_manage),
                                                    tint = colors.outline,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                section(
                    keyPrefix = "extensions_updates",
                    titleRes = R.string.extensions_management_section_updates,
                ) {
                    block(key = "check_updates_button") {
                        FilledTonalButton(
                            onClick = onCheckUpdates,
                            enabled = !state.isCheckingUpdates,
                            shape = PillShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            if (state.isCheckingUpdates) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = AperireIcons.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (state.isCheckingUpdates) {
                                        R.string.extensions_management_checking_updates
                                    } else {
                                        R.string.extensions_management_check_updates
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
