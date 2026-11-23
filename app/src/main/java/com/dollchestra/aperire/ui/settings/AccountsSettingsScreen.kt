package com.dollchestra.aperire.ui.settings

import android.app.Activity
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.AutoSyncInterval
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.toDataScopeOptions
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveUserAvatar
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SwitchSizeMode
import com.dollchestra.aperire.ui.designsystem.kit.SwitchTransition
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.SheetShape

// region 1. 入口与交互契约

sealed interface AccountsAction {
    data class UpdateCustomAvatar(val uri: Uri) : AccountsAction
    data object ClearCustomAvatar : AccountsAction
    data class SelectCloudService(val service: CloudServiceType) : AccountsAction
    data class UpdateServerUrl(val url: String) : AccountsAction
    data class UpdateUsername(val username: String) : AccountsAction
    data class UpdatePassword(val password: String) : AccountsAction
    data class UpdateRootDir(val dir: String) : AccountsAction
    data object TestConnection : AccountsAction
    data object SaveConfig : AccountsAction
    data object ClearConfig : AccountsAction
    data object SignInGoogle : AccountsAction
    data object SignOutGoogle : AccountsAction
    data class DriveAuthorizationResult(val isSuccess: Boolean) : AccountsAction
    data object PendingAuthIntentConsumed : AccountsAction
    data class UpdateSyncScope(val scope: DataScopeOptions) : AccountsAction
    data class ToggleSyncBookFiles(val enabled: Boolean) : AccountsAction
    data class ToggleSyncBookFilesWifiOnly(val enabled: Boolean) : AccountsAction
    data class ToggleAutoSyncEnabled(val enabled: Boolean) : AccountsAction
    data class UpdateAutoSyncScope(val scope: DataScopeOptions) : AccountsAction
    data class ToggleAutoSyncOnAppStart(val enabled: Boolean) : AccountsAction
    data class ToggleAutoSyncOnExitReader(val enabled: Boolean) : AccountsAction
    data class ToggleAutoSyncWifiOnly(val enabled: Boolean) : AccountsAction
    data class UpdateAutoSyncInterval(val interval: AutoSyncInterval) : AccountsAction
    data object UploadSnapshot : AccountsAction
    data object SyncSnapshot : AccountsAction
    data object NavigateBack : AccountsAction
}

@Composable
fun AccountsSettingsScreen(
    onBack: () -> Unit,
    viewModel: AccountsSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val googleAuthManager = remember(context) { AppDataRegistry.googleAuthManager(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AccountsUiEvent.ShowSnackbar -> {
                    val text = if (event.arg != null) {
                        context.getString(event.messageRes, event.arg)
                    } else {
                        context.getString(event.messageRes)
                    }
                    snackbarHostState.showSnackbar(text)
                }
            }
        }
    }

    AccountsSettingsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onAction = { action ->
            when (action) {
                AccountsAction.NavigateBack -> onBack()
                is AccountsAction.UpdateCustomAvatar -> viewModel.updateCustomAvatar(action.uri)
                AccountsAction.ClearCustomAvatar -> viewModel.clearCustomAvatar()
                is AccountsAction.SelectCloudService -> viewModel.onSelectCloudService(action.service)
                is AccountsAction.UpdateServerUrl -> viewModel.onServerUrlChange(action.url)
                is AccountsAction.UpdateUsername -> viewModel.onUsernameChange(action.username)
                is AccountsAction.UpdatePassword -> viewModel.onPasswordChange(action.password)
                is AccountsAction.UpdateRootDir -> viewModel.onRootDirChange(action.dir)
                AccountsAction.TestConnection -> viewModel.testConnection()
                AccountsAction.SaveConfig -> viewModel.saveConfig()
                AccountsAction.ClearConfig -> viewModel.clearConfig()
                AccountsAction.SignInGoogle -> {
                    val activity = context.findActivity()
                    if (activity == null) {
                        viewModel.onGoogleSignInResult(
                            Result.failure(IllegalStateException("Activity context is not available for Google Sign-In"))
                        )
                    } else {
                        viewModel.onGoogleSignInStarted()
                        coroutineScope.launch {
                            val result = googleAuthManager.signIn(activity)
                            viewModel.onGoogleSignInResult(result)
                        }
                    }
                }
                AccountsAction.SignOutGoogle -> viewModel.signOutGoogle()
                is AccountsAction.DriveAuthorizationResult -> viewModel.onDriveAuthorizationResult(action.isSuccess)
                AccountsAction.PendingAuthIntentConsumed -> viewModel.onPendingAuthIntentConsumed()
                is AccountsAction.UpdateSyncScope -> viewModel.updateSyncScope(action.scope)
                is AccountsAction.ToggleSyncBookFiles -> viewModel.setSyncBookFiles(action.enabled)
                is AccountsAction.ToggleSyncBookFilesWifiOnly -> viewModel.setSyncBookFilesWifiOnly(action.enabled)
                is AccountsAction.ToggleAutoSyncEnabled -> viewModel.setAutoSyncEnabled(action.enabled)
                is AccountsAction.UpdateAutoSyncScope -> viewModel.updateAutoSyncScope(action.scope)
                is AccountsAction.ToggleAutoSyncOnAppStart -> viewModel.setAutoSyncOnAppStart(action.enabled)
                is AccountsAction.ToggleAutoSyncOnExitReader -> viewModel.setAutoSyncOnExitReader(action.enabled)
                is AccountsAction.ToggleAutoSyncWifiOnly -> viewModel.setAutoSyncWifiOnly(action.enabled)
                is AccountsAction.UpdateAutoSyncInterval -> viewModel.setAutoSyncInterval(action.interval)
                AccountsAction.UploadSnapshot -> viewModel.uploadSnapshot()
                AccountsAction.SyncSnapshot -> viewModel.syncSnapshot()
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsSettingsContent(
    uiState: AccountsUiState,
    onAction: (AccountsAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val context = LocalContext.current
    var showAvatarActionsSheet by remember { mutableStateOf(false) }
    var showUploadScopeSheet by remember { mutableStateOf(false) }
    var showRestoreScopeSheet by remember { mutableStateOf(false) }
    var showAutoSyncScopeSheet by remember { mutableStateOf(false) }

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAction(AccountsAction.UpdateCustomAvatar(uri))
        }
    }
    val launchAvatarPicker = {
        avatarPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        onAction(AccountsAction.DriveAuthorizationResult(result.resultCode == Activity.RESULT_OK))
    }

    LaunchedEffect(uiState.pendingAuthIntent) {
        uiState.pendingAuthIntent?.let { pendingIntent ->
            driveAuthLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            onAction(AccountsAction.PendingAuthIntentConsumed)
        }
    }

    AperireScaffold(
        title = stringResource(R.string.accounts_title),
        collapsingTitle = true,
        onBack = { onAction(AccountsAction.NavigateBack) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "account_hero", contentType = "hero") {
                AccountProfileHero(
                    uiState = uiState,
                    onAvatarClick = {
                        if (!uiState.isUpdatingAvatar) {
                            if (uiState.userProfile.avatar.isCustom) {
                                showAvatarActionsSheet = true
                            } else {
                                launchAvatarPicker()
                            }
                        }
                    },
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            item(key = "service_type_selector", contentType = "service_selector") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    SectionHeader(title = stringResource(R.string.accounts_section_services))
                    ButtonGroup(
                        items = CloudServiceType.entries,
                        selectedItem = uiState.selectedService,
                        onItemSelected = { onAction(AccountsAction.SelectCloudService(it)) },
                        variant = ButtonGroupVariant.Standard,
                        customIcon = { service ->
                            when (service) {
                                CloudServiceType.WebDAV -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Cloud,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                CloudServiceType.GoogleDrive -> {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_google_drive),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        itemLabel = { service ->
                            when (service) {
                                CloudServiceType.WebDAV -> stringResource(R.string.accounts_service_webdav)
                                CloudServiceType.GoogleDrive -> stringResource(R.string.accounts_service_google_drive)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "service_config_card", contentType = "config_card") {
                Box(modifier = Modifier.padding(bottom = 16.dp)) {
                    CloudServiceConfigurationCard(
                        uiState = uiState,
                        onServerUrlChange = { onAction(AccountsAction.UpdateServerUrl(it)) },
                        onUsernameChange = { onAction(AccountsAction.UpdateUsername(it)) },
                        onPasswordChange = { onAction(AccountsAction.UpdatePassword(it)) },
                        onRootDirChange = { onAction(AccountsAction.UpdateRootDir(it)) },
                        onTestConnection = { onAction(AccountsAction.TestConnection) },
                        onSaveConfig = { onAction(AccountsAction.SaveConfig) },
                        onClearConfig = { onAction(AccountsAction.ClearConfig) },
                        onSignInGoogle = { onAction(AccountsAction.SignInGoogle) },
                        onSignOutGoogle = { onAction(AccountsAction.SignOutGoogle) }
                    )
                }
            }

            item(key = "cloud_actions_header") {
                SectionHeader(
                    title = stringResource(R.string.accounts_section_actions),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            segmentedGroup(
                keyPrefix = "accounts_cloud_actions",
                bottomSpacing = 16.dp
            ) {
                item(key = "cloud_action_upload") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_action_upload_title),
                        subtitle = stringResource(R.string.accounts_action_upload_desc),
                        icon = Icons.Default.CloudUpload,
                        enabled = uiState.taskState == AccountTaskState.Idle,
                        onClick = { showUploadScopeSheet = true }
                    )
                }
                item(key = "cloud_action_sync") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_action_sync_title),
                        subtitle = stringResource(R.string.accounts_action_sync_desc),
                        icon = Icons.Default.CloudDownload,
                        enabled = uiState.taskState == AccountTaskState.Idle,
                        onClick = { showRestoreScopeSheet = true }
                    )
                }
            }

            item(key = "auto_sync_header") {
                SectionHeader(
                    title = stringResource(R.string.accounts_auto_sync_title),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            segmentedGroup(
                keyPrefix = "accounts_auto_sync",
                bottomSpacing = 16.dp
            ) {
                item(key = "auto_sync_enabled") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_switch),
                        subtitle = stringResource(R.string.accounts_auto_sync_switch_desc),
                        icon = Icons.Default.Sync,
                        checked = uiState.syncSettings.autoSyncEnabled,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncEnabled(it)) }
                    )
                }
                item(key = "auto_sync_scope") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_auto_sync_scope),
                        subtitle = formatDataScopeSummary(uiState.syncSettings.autoSyncScope),
                        icon = Icons.Default.Tune,
                        onClick = { showAutoSyncScopeSheet = true }
                    )
                }
                item(key = "auto_sync_on_start") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_on_start),
                        subtitle = stringResource(R.string.accounts_auto_sync_on_start_desc),
                        icon = Icons.Default.CloudDownload,
                        checked = uiState.syncSettings.autoSyncOnAppStart,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncOnAppStart(it)) }
                    )
                }
                item(key = "auto_sync_on_exit") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_on_exit_reader),
                        subtitle = stringResource(R.string.accounts_auto_sync_on_exit_reader_desc),
                        icon = Icons.Default.CloudUpload,
                        checked = uiState.syncSettings.autoSyncOnExitReader,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncOnExitReader(it)) }
                    )
                }
                item(key = "auto_sync_wifi_only") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_wifi_only),
                        subtitle = stringResource(R.string.accounts_auto_sync_wifi_only_desc),
                        icon = Icons.Default.Wifi,
                        checked = uiState.syncSettings.autoSyncWifiOnly,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncWifiOnly(it)) }
                    )
                }
                item(key = "auto_sync_interval") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.accounts_auto_sync_interval),
                        selectedValue = uiState.syncSettings.autoSyncInterval,
                        options = AutoSyncInterval.entries,
                        onOptionSelected = { onAction(AccountsAction.UpdateAutoSyncInterval(it)) },
                        icon = Icons.Default.Schedule,
                        labelProvider = { it.label() }
                    )
                }
            }

            item(key = "sync_books_header") {
                SectionHeader(
                    title = stringResource(R.string.accounts_sync_books),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            segmentedGroup(
                keyPrefix = "accounts_sync_books"
            ) {
                item(key = "sync_books") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_books),
                        subtitle = stringResource(R.string.accounts_sync_books_desc),
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        checked = uiState.syncSettings.syncBookFiles,
                        onCheckedChange = { onAction(AccountsAction.ToggleSyncBookFiles(it)) }
                    )
                }
                item(
                    key = "sync_books_wifi_only",
                    visible = uiState.syncSettings.syncBookFiles
                ) {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_sync_books_wifi_only),
                        subtitle = stringResource(R.string.accounts_sync_books_wifi_only_desc),
                        icon = Icons.Default.Wifi,
                        checked = uiState.syncSettings.syncBookFilesWifiOnly,
                        onCheckedChange = { onAction(AccountsAction.ToggleSyncBookFilesWifiOnly(it)) }
                    )
                }
            }
        }
    }

    if (showAvatarActionsSheet) {
        AvatarActionsBottomSheet(
            hasGoogleAccount = uiState.googleProfile.isConfigured,
            onChoosePhoto = {
                showAvatarActionsSheet = false
                launchAvatarPicker()
            },
            onResetAvatar = {
                showAvatarActionsSheet = false
                onAction(AccountsAction.ClearCustomAvatar)
            },
            onDismissRequest = { showAvatarActionsSheet = false }
        )
    }

    if (showUploadScopeSheet) {
        DataScopeBottomSheet(
            scope = uiState.syncSettings.toDataScopeOptions(),
            onScopeChange = { onAction(AccountsAction.UpdateSyncScope(it)) },
            onDismissRequest = { showUploadScopeSheet = false },
            title = stringResource(R.string.accounts_action_upload_title),
            confirmText = stringResource(R.string.accounts_action_upload_title),
            onConfirm = {
                showUploadScopeSheet = false
                onAction(AccountsAction.UploadSnapshot)
            }
        )
    }

    if (showRestoreScopeSheet) {
        DataScopeBottomSheet(
            scope = uiState.syncSettings.toDataScopeOptions(),
            onScopeChange = { onAction(AccountsAction.UpdateSyncScope(it)) },
            onDismissRequest = { showRestoreScopeSheet = false },
            title = stringResource(R.string.accounts_action_sync_title),
            confirmText = stringResource(R.string.accounts_action_sync_title),
            onConfirm = {
                showRestoreScopeSheet = false
                onAction(AccountsAction.SyncSnapshot)
            }
        )
    }

    if (showAutoSyncScopeSheet) {
        DataScopeBottomSheet(
            scope = uiState.syncSettings.autoSyncScope,
            onScopeChange = { onAction(AccountsAction.UpdateAutoSyncScope(it)) },
            onDismissRequest = { showAutoSyncScopeSheet = false },
            title = stringResource(R.string.accounts_auto_sync_scope)
        )
    }
}

// endregion

// region 2. 状态卡片与主交互骨架

@Composable
private fun AccountProfileHero(
    uiState: AccountsUiState,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val username = uiState.userProfile.displayName.ifBlank {
        stringResource(R.string.accounts_user_guest)
    }

    val isSystemBusy = uiState.taskState != AccountTaskState.Idle
    val isHeartbeating = when (uiState.taskState) {
        AccountTaskState.Idle -> false
        AccountTaskState.TestingConnection,
        AccountTaskState.Uploading,
        AccountTaskState.Syncing,
        AccountTaskState.GoogleSigningIn -> true
    }

    val currentServiceState = uiState.currentServiceState
    val isCurrentServiceConfigured = when (uiState.selectedService) {
        CloudServiceType.WebDAV -> uiState.savedConfig.isValid
        CloudServiceType.GoogleDrive -> uiState.googleProfile.isConfigured
    }

    val badge = when {
        uiState.taskState == AccountTaskState.Uploading -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            text = stringResource(R.string.accounts_uploading),
            icon = Icons.Default.CloudUpload
        )
        uiState.taskState == AccountTaskState.Syncing -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            text = stringResource(R.string.accounts_syncing),
            icon = Icons.Default.CloudDownload
        )
        uiState.taskState == AccountTaskState.TestingConnection && uiState.selectedService == CloudServiceType.WebDAV -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_status_connecting),
            icon = Icons.Rounded.Cloud
        )
        uiState.taskState == AccountTaskState.GoogleSigningIn && uiState.selectedService == CloudServiceType.GoogleDrive -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_google_signing_in)
        )
        uiState.taskState == AccountTaskState.Idle -> when {
            currentServiceState is SyncServiceState.Error -> AccountStatusBadge(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                text = currentServiceState.message,
                icon = if (uiState.selectedService == CloudServiceType.WebDAV) Icons.Rounded.Cloud else null
            )
            !isCurrentServiceConfigured -> AccountStatusBadge(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = stringResource(R.string.accounts_no_service_connected)
            )
            else -> null
        }
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ExpressiveUserAvatar(
            avatar = uiState.userProfile.avatar,
            size = 92.dp,
            isHeartbeating = isHeartbeating,
            enableCookieShape = true,
            isConfigured = uiState.userProfile.isConfigured,
            showEditBadge = true,
            contentDescription = stringResource(R.string.accounts_avatar_edit),
            onClick = onAvatarClick
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = username,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        val lastSyncTime = uiState.lastSyncTime
        val lastUploadTime = uiState.lastUploadTime
        val syncSubtext = remember(lastSyncTime, lastUploadTime) {
            when {
                lastSyncTime > 0 && lastSyncTime >= lastUploadTime -> {
                    val syncAgo = DateUtils.getRelativeTimeSpanString(lastSyncTime).toString()
                    context.getString(R.string.accounts_last_sync, syncAgo)
                }
                lastUploadTime > 0 -> {
                    val uploadAgo = DateUtils.getRelativeTimeSpanString(lastUploadTime).toString()
                    context.getString(R.string.accounts_last_upload, uploadAgo)
                }
                else -> null
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = MotionTokens.SnappyNoBounceIntSize),
        ) {
            if (badge != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = PillShape,
                    color = badge.containerColor
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (isSystemBusy) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = badge.contentColor,
                                trackColor = Color.Transparent,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.size(14.dp)
                            )
                        } else if (badge.icon != null) {
                            Icon(
                                imageVector = badge.icon,
                                contentDescription = null,
                                tint = badge.contentColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        Text(
                            text = badge.text,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = badge.contentColor
                        )
                    }
                }
            }

            if (syncSubtext != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = syncSubtext,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AvatarActionsBottomSheet(
    hasGoogleAccount: Boolean,
    onChoosePhoto: () -> Unit,
    onResetAvatar: () -> Unit,
    onDismissRequest: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.accounts_avatar_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            SegmentedGroup {
                item {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_avatar_choose_photo),
                        subtitle = stringResource(R.string.accounts_avatar_choose_photo_desc),
                        icon = Icons.Default.PhotoLibrary,
                        onClick = onChoosePhoto
                    )
                }
                item {
                    SegmentedNavigationItem(
                        title = stringResource(
                            if (hasGoogleAccount) {
                                R.string.accounts_avatar_use_google
                            } else {
                                R.string.accounts_avatar_reset_default
                            }
                        ),
                        subtitle = stringResource(
                            if (hasGoogleAccount) {
                                R.string.accounts_avatar_use_google_desc
                            } else {
                                R.string.accounts_avatar_reset_default_desc
                            }
                        ),
                        icon = if (hasGoogleAccount) Icons.Default.RestartAlt else Icons.Default.DeleteOutline,
                        onClick = onResetAvatar
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CloudServiceConfigurationCard(
    uiState: AccountsUiState,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onRootDirChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onSaveConfig: () -> Unit,
    onClearConfig: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit
) {
    val isTaskIdle = uiState.taskState == AccountTaskState.Idle
    val isTestingConnection = uiState.taskState == AccountTaskState.TestingConnection
    val isGoogleSigningIn = uiState.taskState == AccountTaskState.GoogleSigningIn
    val webDavError = (uiState.webDavState as? SyncServiceState.Error)?.message
    val googleDriveError = (uiState.googleDriveState as? SyncServiceState.Error)?.message

    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        DirectionalSwitchContent(
            targetState = uiState.selectedService,
            orderedItems = CloudServiceType.entries,
            transition = SwitchTransition.Crossfade(
                sizeMode = SwitchSizeMode.Snappy,
                clip = false,
            ),
            keepAlive = true,
            label = "cloud_service_card_transition",
            modifier = Modifier.fillMaxWidth()
        ) { targetService ->
            when (targetService) {
                CloudServiceType.WebDAV -> {
                    WebDavConfigurationContent(
                        draftConfig = uiState.draftConfig,
                        savedConfig = uiState.savedConfig,
                        errorMessage = webDavError,
                        isTaskIdle = isTaskIdle,
                        isTestingConnection = isTestingConnection,
                        onServerUrlChange = onServerUrlChange,
                        onUsernameChange = onUsernameChange,
                        onPasswordChange = onPasswordChange,
                        onRootDirChange = onRootDirChange,
                        onTestConnection = onTestConnection,
                        onSaveConfig = onSaveConfig,
                        onClearConfig = onClearConfig
                    )
                }
                CloudServiceType.GoogleDrive -> {
                    GoogleDriveConfigurationContent(
                        googleProfile = uiState.googleProfile,
                        errorMessage = googleDriveError,
                        isTaskIdle = isTaskIdle,
                        isSigningIn = isGoogleSigningIn,
                        onSignIn = onSignInGoogle,
                        onSignOut = onSignOutGoogle
                    )
                }
            }
        }
    }
}



// endregion

// region 3. 核心表单与服务内容

@Composable
private fun WebDavConfigurationContent(
    draftConfig: WebDavConfig,
    savedConfig: WebDavConfig,
    errorMessage: String?,
    isTaskIdle: Boolean,
    isTestingConnection: Boolean,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onRootDirChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onSaveConfig: () -> Unit,
    onClearConfig: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.accounts_clear_config),
            message = stringResource(R.string.accounts_clear_config_confirm),
            isDestructive = true,
            confirmText = stringResource(R.string.action_confirm),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                showClearConfirmDialog = false
                onClearConfig()
            },
            onDismiss = {
                showClearConfirmDialog = false
            }
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = draftConfig.serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text(stringResource(R.string.accounts_server_url)) },
            placeholder = { Text(stringResource(R.string.accounts_server_url_hint)) },
            leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.username,
            onValueChange = onUsernameChange,
            label = { Text(stringResource(R.string.accounts_username)) },
            placeholder = { Text(stringResource(R.string.accounts_username_hint)) },
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.password,
            onValueChange = onPasswordChange,
            label = { Text(stringResource(R.string.accounts_password)) },
            placeholder = { Text(stringResource(R.string.accounts_password_hint)) },
            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = null
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.rootDirectory,
            onValueChange = onRootDirChange,
            label = { Text(stringResource(R.string.accounts_root_dir)) },
            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onTestConnection,
                    enabled = isTaskIdle && draftConfig.isValid,
                    shape = PillShape
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                            trackColor = Color.Transparent,
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.accounts_test_connection))
                }

                if (savedConfig.isValid) {
                    OutlinedButton(
                        onClick = { showClearConfirmDialog = true },
                        shape = PillShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(stringResource(R.string.accounts_clear_config))
                    }
                }
            }

            Button(
                onClick = onSaveConfig,
                enabled = draftConfig.isValid && draftConfig != savedConfig,
                shape = PillShape
            ) {
                Text(stringResource(R.string.accounts_save_config))
            }
        }
    }
}

@Composable
private fun GoogleDriveConfigurationContent(
    googleProfile: GoogleAccountProfile,
    errorMessage: String?,
    isTaskIdle: Boolean,
    isSigningIn: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val isConnected = googleProfile.isConfigured

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        if (isConnected) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_google_account_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = googleProfile.email.ifBlank { googleProfile.displayName },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_google_scope_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.accounts_google_scope_value),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = PillShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(text = stringResource(R.string.accounts_google_sign_out))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.accounts_google_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onSignIn,
                    enabled = isTaskIdle,
                    shape = PillShape
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            trackColor = Color.Transparent,
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.accounts_google_signing_in))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_google),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.accounts_google_sign_in))
                    }
                }
            }
        }
    }
}

// endregion

// region 4. 辅助模型与扩展工具

private data class AccountStatusBadge(
    val containerColor: Color,
    val contentColor: Color,
    val text: String,
    val icon: ImageVector? = null
)

@Composable
private fun AutoSyncInterval.label(): String = when (this) {
    AutoSyncInterval.EVERY_6_HOURS -> stringResource(R.string.accounts_auto_sync_interval_6h)
    AutoSyncInterval.EVERY_12_HOURS -> stringResource(R.string.accounts_auto_sync_interval_12h)
    AutoSyncInterval.DAILY -> stringResource(R.string.accounts_auto_sync_interval_daily)
    AutoSyncInterval.WEEKLY -> stringResource(R.string.accounts_auto_sync_interval_weekly)
}

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Preview(name = "Accounts Settings Preview", showBackground = true)
@Composable
private fun AccountsSettingsContentPreview() {
    AperireTheme {
        AccountsSettingsContent(
            uiState = AccountsUiState(),
            onAction = {}
        )
    }
}

// endregion
