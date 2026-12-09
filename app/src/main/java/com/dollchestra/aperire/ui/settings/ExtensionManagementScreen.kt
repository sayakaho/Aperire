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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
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
import com.dollchestra.aperire.data.extension.repo.computeAddedDomains
import com.dollchestra.aperire.data.extension.repo.isRemoteUpdateAvailable
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.ExtensionRepositoryConfig
import com.dollchestra.aperire.domain.extension.ExtensionRepositorySnapshot
import com.dollchestra.aperire.domain.extension.SUPPORTED_EXTENSION_API_VERSION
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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// region 1. Contracts & ViewModel

@Immutable
data class ExtensionManagementItem(
    val record: InstalledExtensionRecord,
    val supportsAuth: Boolean = false,
    val authStatus: ExtensionAuthStatus? = null,
    val pendingUpdate: ExtensionManifest? = null,
    val pendingUpdateAddedDomains: List<String> = emptyList(),
)

@Immutable
data class AvailableCatalogExtensionItem(
    val repoUrl: String,
    val repoLabel: String,
    val manifest: ExtensionManifest,
)

@Immutable
data class PendingInstallApproval(
    val repoUrl: String,
    val repoLabel: String,
    val manifest: ExtensionManifest,
    val isUpdate: Boolean,
    val newlyAddedDomains: List<String> = emptyList(),
)

@Immutable
data class ExtensionManagementUiState(
    val installedItems: List<ExtensionManagementItem> = emptyList(),
    val repositories: List<ExtensionRepositoryConfig> = emptyList(),
    val repoSnapshots: Map<String, ExtensionRepositorySnapshot> = emptyMap(),
    val availableItems: List<AvailableCatalogExtensionItem> = emptyList(),
    val isRefreshingCatalogs: Boolean = false,
    val isAddingRepo: Boolean = false,
    val busyExtensionIds: Set<String> = emptySet(),
)

class ExtensionManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)

    private val _uiState = MutableStateFlow(ExtensionManagementUiState())
    val uiState: StateFlow<ExtensionManagementUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.repositories.collect { repos ->
                _uiState.update { current ->
                    val keptSnapshots = current.repoSnapshots.filterKeys { url ->
                        repos.any { it.url.equals(url, ignoreCase = true) }
                    }
                    recomputeCatalogState(
                        current.copy(
                            repositories = repos,
                            repoSnapshots = keptSnapshots,
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            extensionRepository.installedExtensions.collect { records ->
                val prevById = _uiState.value.installedItems.associateBy { it.record.manifest.id }
                _uiState.update { current ->
                    val items = records.map { rec ->
                        val existing = prevById[rec.manifest.id]
                        ExtensionManagementItem(
                            record = rec,
                            supportsAuth = existing?.supportsAuth ?: false,
                            authStatus = existing?.authStatus,
                        )
                    }
                    recomputeCatalogState(current.copy(installedItems = items))
                }
                refreshAuthStatuses(records)
            }
        }
        if (extensionRepository.listRepositories().isNotEmpty()) {
            viewModelScope.launch { refreshCatalogs() }
        }
    }

    fun refreshStatuses() {
        refreshAuthStatuses(extensionRepository.listInstalledExtensions())
    }

    suspend fun refreshCatalogs(): Result<Int> {
        if (_uiState.value.isRefreshingCatalogs) return Result.success(0)
        _uiState.update { it.copy(isRefreshingCatalogs = true) }
        return try {
            runCatchingCancellable {
                val snapshots = extensionRepository.fetchAllRepositoryCatalogs()
                val byUrl = snapshots.associateBy { it.repo.url }
                _uiState.update { current ->
                    recomputeCatalogState(current.copy(repoSnapshots = byUrl))
                }
                _uiState.value.installedItems.count { it.pendingUpdate != null }
            }
        } finally {
            _uiState.update { it.copy(isRefreshingCatalogs = false) }
        }
    }

    suspend fun addRepository(rawUrl: String): Result<ExtensionRepositorySnapshot> {
        if (_uiState.value.isAddingRepo) {
            return Result.failure(IllegalStateException("Already adding repository"))
        }
        _uiState.update { it.copy(isAddingRepo = true) }
        return try {
            runCatchingCancellable {
                val snapshot = extensionRepository.addRepository(rawUrl)
                _uiState.update { current ->
                    val updatedSnapshots = current.repoSnapshots + (snapshot.repo.url to snapshot)
                    recomputeCatalogState(current.copy(repoSnapshots = updatedSnapshots))
                }
                snapshot
            }
        } finally {
            _uiState.update { it.copy(isAddingRepo = false) }
        }
    }

    suspend fun removeRepository(repoUrl: String): Result<Unit> =
        runCatchingCancellable { extensionRepository.removeRepository(repoUrl) }

    suspend fun installOrUpdate(repoUrl: String, manifest: ExtensionManifest): Result<Unit> {
        _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds + manifest.id) }
        return try {
            runCatchingCancellable {
                extensionRepository.installOrUpdateExtension(repoUrl, manifest)
                Unit
            }
        } finally {
            _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds - manifest.id) }
        }
    }

    suspend fun uninstall(extensionId: String): Result<Unit> {
        _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds + extensionId) }
        return try {
            runCatchingCancellable { extensionRepository.uninstallExtension(extensionId) }
        } finally {
            _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds - extensionId) }
        }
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
                        installedItems = current.installedItems.map { item ->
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

    private fun recomputeCatalogState(state: ExtensionManagementUiState): ExtensionManagementUiState {
        val installedById = state.installedItems.associateBy { it.record.manifest.id }
        val pendingById = mutableMapOf<String, Pair<ExtensionManifest, List<String>>>()
        val available = mutableListOf<AvailableCatalogExtensionItem>()
        val seenAvailableIds = mutableSetOf<String>()

        state.repositories.forEach { repo ->
            val catalog = state.repoSnapshots[repo.url]?.manifest ?: return@forEach
            val repoLabel = repo.name.ifBlank { repoDisplayHost(repo.url) }
            catalog.extensions
                .filter { it.apiVersion == SUPPORTED_EXTENSION_API_VERSION }
                .forEach { remote ->
                    val installed = installedById[remote.id]
                    if (installed != null) {
                        val isOwnedUpdate = installed.record.sourceRepoUrl.equals(repo.url, ignoreCase = true) &&
                            isRemoteUpdateAvailable(remote, installed.record.manifest)
                        if (isOwnedUpdate) {
                            val added = computeAddedDomains(installed.record.manifest.domains, remote.domains)
                            pendingById[remote.id] = remote to added
                        }
                    } else if (seenAvailableIds.add(remote.id)) {
                        available.add(
                            AvailableCatalogExtensionItem(
                                repoUrl = repo.url,
                                repoLabel = repoLabel,
                                manifest = remote,
                            )
                        )
                    }
                }
        }

        val updatedInstalled = state.installedItems.map { item ->
            val update = pendingById[item.record.manifest.id]
            item.copy(
                pendingUpdate = update?.first,
                pendingUpdateAddedDomains = update?.second.orEmpty(),
            )
        }
        return state.copy(
            installedItems = updatedInstalled,
            availableItems = available,
        )
    }
}

// endregion

// region 2. Screen & Dialog Wiring

@Composable
fun ExtensionManagementScreen(
    viewModel: ExtensionManagementViewModel,
    onBack: () -> Unit,
    onOpenExtensionLogin: (extensionId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showAddRepoDialog by remember { mutableStateOf(false) }
    var addRepoUrlInput by remember { mutableStateOf("") }
    var addRepoError by remember { mutableStateOf<String?>(null) }
    var pendingRepoRemoval by remember { mutableStateOf<ExtensionRepositoryConfig?>(null) }
    var pendingInstallApproval by remember { mutableStateOf<PendingInstallApproval?>(null) }
    var pendingUninstall by remember { mutableStateOf<ExtensionManifest?>(null) }

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshStatuses()
        onPauseOrDispose {}
    }

    fun showErrorSnackbar(error: Throwable, formatRes: Int) {
        val reason = error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: currentResources.getString(R.string.discover_error_network)
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                currentResources.getString(formatRes, reason),
                duration = SnackbarDuration.Short,
            )
        }
    }

    fun executeInstallOrUpdate(approval: PendingInstallApproval) {
        coroutineScope.launch {
            viewModel.installOrUpdate(approval.repoUrl, approval.manifest)
                .onSuccess {
                    val toastRes = if (approval.isUpdate) {
                        R.string.extensions_management_updated_toast
                    } else {
                        R.string.extensions_management_installed_toast
                    }
                    snackbarHostState.showSnackbar(
                        currentResources.getString(toastRes, approval.manifest.name),
                        duration = SnackbarDuration.Short,
                    )
                }
                .onFailure { showErrorSnackbar(it, R.string.extensions_management_action_failed) }
        }
    }

    ExtensionManagementContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenExtensionLogin = onOpenExtensionLogin,
        onRequestAddRepo = {
            addRepoError = null
            showAddRepoDialog = true
        },
        onRequestRemoveRepo = { pendingRepoRemoval = it },
        onRefreshCatalogs = {
            coroutineScope.launch {
                viewModel.refreshCatalogs()
                    .onSuccess { updatesCount ->
                        val msg = if (updatesCount > 0) {
                            currentResources.getQuantityString(
                                R.plurals.extensions_management_updates_found,
                                updatesCount,
                                updatesCount,
                            )
                        } else {
                            currentResources.getString(R.string.extensions_management_up_to_date)
                        }
                        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                    }
                    .onFailure { showErrorSnackbar(it, R.string.extensions_management_check_failed) }
            }
        },
        onRequestInstall = { item ->
            pendingInstallApproval = PendingInstallApproval(
                repoUrl = item.repoUrl,
                repoLabel = item.repoLabel,
                manifest = item.manifest,
                isUpdate = false,
            )
        },
        onRequestUpdate = { item ->
            val remote = item.pendingUpdate ?: return@ExtensionManagementContent
            val approval = PendingInstallApproval(
                repoUrl = item.record.sourceRepoUrl,
                repoLabel = repoDisplayHost(item.record.sourceRepoUrl),
                manifest = remote,
                isUpdate = true,
                newlyAddedDomains = item.pendingUpdateAddedDomains,
            )
            if (approval.newlyAddedDomains.isNotEmpty()) {
                pendingInstallApproval = approval
            } else {
                executeInstallOrUpdate(approval)
            }
        },
        onRequestUninstall = { pendingUninstall = it },
        modifier = modifier,
    )

    if (showAddRepoDialog) {
        AddRepositoryDialog(
            urlInput = addRepoUrlInput,
            error = addRepoError,
            isAdding = state.isAddingRepo,
            onUrlChange = {
                addRepoUrlInput = it
                addRepoError = null
            },
            onDismiss = { if (!state.isAddingRepo) showAddRepoDialog = false },
            onConfirm = {
                coroutineScope.launch {
                    viewModel.addRepository(addRepoUrlInput)
                        .onSuccess {
                            addRepoUrlInput = ""
                            addRepoError = null
                            showAddRepoDialog = false
                            snackbarHostState.showSnackbar(
                                currentResources.getString(R.string.extensions_management_repo_added),
                                duration = SnackbarDuration.Short,
                            )
                        }
                        .onFailure { err ->
                            addRepoError = err.localizedMessage?.takeIf { it.isNotBlank() }
                                ?: currentResources.getString(R.string.discover_error_network)
                        }
                }
            },
        )
    }

    pendingRepoRemoval?.let { repo ->
        RemoveRepositoryDialog(
            repo = repo,
            onDismiss = { pendingRepoRemoval = null },
            onConfirm = {
                val targetUrl = repo.url
                pendingRepoRemoval = null
                coroutineScope.launch {
                    viewModel.removeRepository(targetUrl).onSuccess {
                        snackbarHostState.showSnackbar(
                            currentResources.getString(R.string.extensions_management_repo_removed),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            },
        )
    }

    pendingInstallApproval?.let { approval ->
        InstallApprovalDialog(
            approval = approval,
            onDismiss = { pendingInstallApproval = null },
            onConfirm = {
                pendingInstallApproval = null
                executeInstallOrUpdate(approval)
            },
        )
    }

    pendingUninstall?.let { manifest ->
        UninstallExtensionDialog(
            manifest = manifest,
            onDismiss = { pendingUninstall = null },
            onConfirm = {
                pendingUninstall = null
                coroutineScope.launch {
                    viewModel.uninstall(manifest.id)
                        .onSuccess {
                            snackbarHostState.showSnackbar(
                                currentResources.getString(R.string.extensions_management_uninstalled_toast, manifest.name),
                                duration = SnackbarDuration.Short,
                            )
                        }
                        .onFailure { showErrorSnackbar(it, R.string.extensions_management_action_failed) }
                }
            },
        )
    }
}

// endregion

// region 3. Presentation Sections & Rows

@Composable
fun ExtensionManagementContent(
    state: ExtensionManagementUiState,
    onBack: () -> Unit,
    onOpenExtensionLogin: (extensionId: String) -> Unit,
    onRequestAddRepo: () -> Unit,
    onRequestRemoveRepo: (ExtensionRepositoryConfig) -> Unit,
    onRefreshCatalogs: () -> Unit,
    onRequestInstall: (AvailableCatalogExtensionItem) -> Unit,
    onRequestUpdate: (ExtensionManagementItem) -> Unit,
    onRequestUninstall: (ExtensionManifest) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    AperireScaffold(
        title = stringResource(R.string.extensions_management_title),
        collapsingTitle = true,
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            IconButton(onClick = onRequestAddRepo) {
                Icon(
                    imageVector = AperireIcons.Add,
                    contentDescription = stringResource(R.string.extensions_management_add_repo),
                )
            }
        },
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
                    if (state.installedItems.isEmpty()) {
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
                            state.installedItems.forEach { item ->
                                item(key = item.record.manifest.id) {
                                    InstalledExtensionRow(
                                        item = item,
                                        isBusy = item.record.manifest.id in state.busyExtensionIds,
                                        onOpenLogin = { onOpenExtensionLogin(item.record.manifest.id) },
                                        onRequestUpdate = { onRequestUpdate(item) },
                                        onRequestUninstall = { onRequestUninstall(item.record.manifest) },
                                    )
                                }
                            }
                        }
                    }
                }

                section(
                    keyPrefix = "extensions_repositories",
                    titleRes = R.string.extensions_management_section_repositories,
                ) {
                    if (state.repositories.isEmpty()) {
                        block(key = "repos_empty") {
                            ExpressiveEmptyState(
                                title = stringResource(R.string.extensions_management_repos_empty_title),
                                description = stringResource(R.string.extensions_management_repos_empty_desc),
                                icon = AperireIcons.Link,
                                decoration = EmptyStateDecoration.Sparkles,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        segmentedGroup {
                            state.repositories.forEach { repo ->
                                item(key = repo.url) {
                                    RepositoryRow(
                                        repo = repo,
                                        snapshot = state.repoSnapshots[repo.url],
                                        onRequestRemove = { onRequestRemoveRepo(repo) },
                                    )
                                }
                            }
                        }
                    }

                    block(key = "repo_actions") {
                        RepositoryActionBar(
                            hasRepositories = state.repositories.isNotEmpty(),
                            isRefreshing = state.isRefreshingCatalogs,
                            onRequestAddRepo = onRequestAddRepo,
                            onRefreshCatalogs = onRefreshCatalogs,
                        )
                    }
                }

                if (state.availableItems.isNotEmpty()) {
                    section(
                        keyPrefix = "extensions_available",
                        titleRes = R.string.extensions_management_section_available,
                    ) {
                        segmentedGroup {
                            state.availableItems.forEach { item ->
                                item(key = "${item.repoUrl}::${item.manifest.id}") {
                                    AvailableExtensionRow(
                                        item = item,
                                        isBusy = item.manifest.id in state.busyExtensionIds,
                                        onRequestInstall = { onRequestInstall(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledExtensionRow(
    item: ExtensionManagementItem,
    isBusy: Boolean,
    onOpenLogin: () -> Unit,
    onRequestUpdate: () -> Unit,
    onRequestUninstall: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val manifest = item.record.manifest
    ExpressiveSegmentedListItem(
        selected = false,
        onClick = if (item.supportsAuth) onOpenLogin else null,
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
                    item.pendingUpdate?.let { pending ->
                        CompactMetaPill(
                            text = "→ v${pending.version}",
                            containerColor = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                        )
                    }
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
                    ExtensionAuthStatusRow(auth = item.authStatus)
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isBusy) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                    )
                } else if (item.pendingUpdate != null) {
                    IconButton(onClick = onRequestUpdate) {
                        Icon(
                            imageVector = AperireIcons.SystemUpdate,
                            contentDescription = stringResource(R.string.extensions_management_update),
                            tint = colors.primary,
                        )
                    }
                }
                IconButton(enabled = !isBusy, onClick = onRequestUninstall) {
                    Icon(
                        imageVector = AperireIcons.Delete,
                        contentDescription = stringResource(R.string.extensions_management_uninstall),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
private fun ExtensionAuthStatusRow(auth: ExtensionAuthStatus?) {
    val colors = MaterialTheme.colorScheme
    val loggedIn = auth?.isLoggedIn == true
    val displayName = auth?.displayName?.takeIf { it.isNotBlank() }
    val accountLabel = when {
        loggedIn && displayName != null ->
            stringResource(R.string.discover_account_signed_in_as, displayName)
        loggedIn ->
            stringResource(R.string.discover_account_signed_in)
        else ->
            stringResource(R.string.discover_account_not_signed_in)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (loggedIn) AperireIcons.CheckCircle else AperireIcons.AccountCircle,
            contentDescription = null,
            tint = if (loggedIn) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = accountLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (loggedIn) colors.primary else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RepositoryRow(
    repo: ExtensionRepositoryConfig,
    snapshot: ExtensionRepositorySnapshot?,
    onRequestRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val repoLabel = repo.name.ifBlank { repoDisplayHost(repo.url) }
    val extCount = snapshot?.manifest?.extensions?.size
    ExpressiveSegmentedListItem(
        selected = false,
        onClick = null,
        leadingContent = {
            Icon(
                imageVector = AperireIcons.Link,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(22.dp),
            )
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = repoLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (extCount != null) {
                        CompactMetaPill(
                            text = pluralStringResource(
                                R.plurals.extensions_management_repo_count,
                                extCount,
                                extCount,
                            ),
                            containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = repo.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!snapshot?.errorMessage.isNullOrBlank()) {
                    Text(
                        text = stringResource(
                            R.string.extensions_management_repo_error,
                            snapshot.errorMessage,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onRequestRemove) {
                Icon(
                    imageVector = AperireIcons.Delete,
                    contentDescription = stringResource(R.string.extensions_management_repo_remove_confirm),
                    tint = colors.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun RepositoryActionBar(
    hasRepositories: Boolean,
    isRefreshing: Boolean,
    onRequestAddRepo: () -> Unit,
    onRefreshCatalogs: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        FilledTonalButton(
            onClick = onRequestAddRepo,
            shape = PillShape,
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.extensions_management_add_repo),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hasRepositories) {
            OutlinedButton(
                onClick = onRefreshCatalogs,
                enabled = !isRefreshing,
                shape = PillShape,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(
                        imageVector = AperireIcons.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isRefreshing) {
                            R.string.extensions_management_checking_updates
                        } else {
                            R.string.extensions_management_check_updates
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AvailableExtensionRow(
    item: AvailableCatalogExtensionItem,
    isBusy: Boolean,
    onRequestInstall: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val manifest = item.manifest
    ExpressiveSegmentedListItem(
        selected = false,
        onClick = null,
        leadingContent = {
            Icon(
                imageVector = AperireIcons.Explore,
                contentDescription = null,
                tint = colors.secondary,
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
                    if (manifest.lang.isNotBlank()) {
                        CompactMetaPill(
                            text = manifest.lang.uppercase(),
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        )
                    }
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
                if (manifest.description.isNotBlank()) {
                    Text(
                        text = manifest.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            if (isBusy) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(18.dp),
                )
            } else {
                IconButton(onClick = onRequestInstall) {
                    Icon(
                        imageVector = AperireIcons.Download,
                        contentDescription = stringResource(R.string.extensions_management_install),
                        tint = colors.primary,
                    )
                }
            }
        },
    )
}

// endregion

// region 4. Confirmation Dialogs & Helpers

@Composable
private fun AddRepositoryDialog(
    urlInput: String,
    error: String?,
    isAdding: Boolean,
    onUrlChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.extensions_management_add_repo_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.extensions_management_add_repo_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = onUrlChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.extensions_management_add_repo_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    enabled = !isAdding,
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(enabled = !isAdding && urlInput.isNotBlank(), onClick = onConfirm) {
                if (isAdding) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.extensions_management_adding_repo))
                } else {
                    Text(stringResource(R.string.extensions_management_add_repo_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isAdding, onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun RemoveRepositoryDialog(
    repo: ExtensionRepositoryConfig,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val label = repo.name.ifBlank { repoDisplayHost(repo.url) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.extensions_management_repo_remove_title)) },
        text = { Text(stringResource(R.string.extensions_management_repo_remove_desc, label)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.extensions_management_repo_remove_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun InstallApprovalDialog(
    approval: PendingInstallApproval,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val hasNewDomains = approval.newlyAddedDomains.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (approval.isUpdate) {
                        R.string.extensions_management_update_dialog_title
                    } else {
                        R.string.extensions_management_install_dialog_title
                    },
                    approval.manifest.name,
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (hasNewDomains) {
                        stringResource(R.string.extensions_management_update_domains_warning)
                    } else {
                        stringResource(R.string.extensions_management_install_dialog_desc)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasNewDomains) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (hasNewDomains) {
                    Text(
                        text = approval.newlyAddedDomains.joinToString("\n") { "• $it" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = stringResource(R.string.extensions_management_install_dialog_domains),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = approval.manifest.domains.joinToString("\n") { "• $it" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.extensions_management_install_dialog_source,
                        approval.repoLabel,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(
                    stringResource(
                        if (approval.isUpdate) {
                            R.string.extensions_management_update_dialog_confirm
                        } else {
                            R.string.extensions_management_install_dialog_confirm
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun UninstallExtensionDialog(
    manifest: ExtensionManifest,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.extensions_management_uninstall_dialog_title, manifest.name)) },
        text = { Text(stringResource(R.string.extensions_management_uninstall_dialog_desc)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.extensions_management_uninstall_dialog_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    runCatching(block).onFailure { error ->
        if (error is CancellationException) throw error
    }

private fun repoDisplayHost(url: String): String =
    url.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() } ?: url

// endregion
