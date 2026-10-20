package com.dollchestra.aperire.ui.settings

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.remote.webdav.WebDavConnectionState
import com.dollchestra.aperire.domain.model.CloudServiceType
import com.dollchestra.aperire.domain.model.SyncSettings
import com.dollchestra.aperire.ui.components.AperireConfirmDialog
import com.dollchestra.aperire.ui.components.ExpressiveUserAvatar
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.components.SegmentedSwitchItem
import com.dollchestra.aperire.ui.components.StandardButtonGroupRow
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 账号与云端同步设置界面
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsSettingsScreen(
    onBack: () -> Unit,
    viewModel: AccountsSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }

    // 提示信息消费
    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { msg ->
            val text = if (msg.arg != null) {
                context.getString(msg.resId, msg.arg)
            } else {
                context.getString(msg.resId)
            }
            snackbarHostState.showSnackbar(text)
            viewModel.clearUserMessage()
        }
    }

    AperireScaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.accounts_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                onBack = onBack,
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. 顶部用户头像与已连接云服务 Hero 区域
            item {
                AccountProfileHero(
                    uiState = uiState
                )
            }

            // 2. 云服务选择行（方案一：独立平铺于画板上，未选中按钮底色 surfaceBright 与画布 surface 天然对比）
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = stringResource(R.string.accounts_section_services))
                    StandardButtonGroupRow(
                        items = CloudServiceType.entries,
                        selectedItem = uiState.selectedService,
                        onItemSelected = viewModel::onSelectCloudService,
                        customIcon = { service ->
                            when (service) {
                                CloudServiceType.WebDAV -> {
                                    Icon(
                                        imageVector = Icons.Default.Dns,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                CloudServiceType.GoogleDrive -> {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_google),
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

            // 3. 选中的云服务配置详情表单卡片（支持方向感知推拉与高度自适应弹簧转场动效）
            item {
                CloudServiceConfigurationCard(
                    uiState = uiState,
                    onServerUrlChange = viewModel::onServerUrlChange,
                    onUsernameChange = viewModel::onUsernameChange,
                    onPasswordChange = viewModel::onPasswordChange,
                    onRootDirChange = viewModel::onRootDirChange,
                    onTestConnection = viewModel::testConnection,
                    onSaveConfig = viewModel::saveConfig,
                    onClearConfig = viewModel::clearConfig,
                    onSignInGoogle = { viewModel.signInGoogle(context) },
                    onSignOutGoogle = viewModel::signOutGoogle
                )
            }

            // 4. 同步内容维度选择区块
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = stringResource(R.string.accounts_section_sync_content))
                    SyncContentGroup(
                        syncSettings = uiState.syncSettings,
                        onSyncReadingProgressChange = viewModel::setSyncReadingProgress,
                        onSyncAnnotationsChange = viewModel::setSyncAnnotations,
                        onSyncCategoriesChange = viewModel::setSyncCategories,
                        onSyncHistoryChange = viewModel::setSyncHistory,
                        onSyncSettingsChange = viewModel::setSyncSettings,
                        onSyncBookFilesChange = viewModel::setSyncBookFiles,
                        onSyncBookFilesWifiOnlyChange = viewModel::setSyncBookFilesWifiOnly
                    )
                }
            }

            // 5. 云端数据管理动作区块（上传 vs 同步独立拆分）
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = stringResource(R.string.accounts_section_actions))
                    CloudActionsGroup(
                        isUploading = uiState.isUploading,
                        isSyncing = uiState.isSyncing,
                        onUploadSnapshot = viewModel::uploadSnapshot,
                        onSyncSnapshot = viewModel::syncSnapshot
                    )
                }
            }
        }
    }
}

/**
 * 状态指示微胶囊数据载体
 */
private data class AccountStatusBadge(
    val containerColor: Color,
    val contentColor: Color,
    val text: String,
    val icon: ImageVector? = null,
    val isGoogle: Boolean = false
)

/**
 * 顶部用户头像与已连接云服务信息 Hero 区域
 *
 * 彻底去卡片化设计，直接平铺在画板背景 Surface 上；
 * 恒定代表当前用户的全局账号身份与头像，不随下方具体服务的切换而发生跳变；
 * 居中单容器搭载 Material 3 Expressive Cookie Shape Morphing 动态心跳；
 * 状态与服务标识内敛于微胶囊，技术性端点 URL 下沉至配置卡片。
 */
@Composable
private fun AccountProfileHero(
    uiState: AccountsUiState,
    onAvatarClick: () -> Unit = {}
) {
    val username = uiState.userProfile.displayName.ifBlank {
        stringResource(R.string.accounts_user_guest)
    }

    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var isManualHeartbeat by remember { mutableStateOf(false) }

    val isSystemBusy = uiState.isTesting || uiState.isGoogleSigningIn || uiState.isUploading || uiState.isSyncing
    val isHeartbeating = isSystemBusy || isManualHeartbeat

    val badge = when {
        uiState.isTesting -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_status_connecting),
            icon = Icons.Default.Dns
        )
        uiState.isGoogleSigningIn -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_google_signing_in)
        )
        uiState.isUploading -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            text = stringResource(R.string.accounts_uploading),
            icon = Icons.Default.CloudUpload
        )
        uiState.isSyncing -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            text = stringResource(R.string.accounts_syncing),
            icon = Icons.Default.CloudDownload
        )
        uiState.connectionState is WebDavConnectionState.Error -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            text = (uiState.connectionState as WebDavConnectionState.Error).message,
            icon = Icons.Default.Dns
        )
        !uiState.userProfile.isConfigured -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            text = stringResource(R.string.accounts_no_service_connected)
        )
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. 居中单容器动态心跳头像 (使用通用的 ExpressiveUserAvatar)
        ExpressiveUserAvatar(
            avatarUri = uiState.userProfile.avatarUri,
            size = 92.dp,
            isHeartbeating = isHeartbeating,
            enableCookieShape = true,
            isConfigured = uiState.userProfile.isConfigured,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onAvatarClick()
                if (!isManualHeartbeat && !isSystemBusy) {
                    coroutineScope.launch {
                        isManualHeartbeat = true
                        delay(2200)
                        isManualHeartbeat = false
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 2. 居中主昵称 / 状态标题
        Text(
            text = username,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        // 3. 仅在未连接或进行中时展示轻量提示胶囊 (已连接时彻底去胶囊化保持纯净)
        if (badge != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = PillShape,
                color = badge.containerColor
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    if (isSystemBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = badge.contentColor,
                            trackColor = Color.Transparent,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(13.dp)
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

        // 4. 辅助安全感副文本 (最后同步/上传时间，技术性 URL 下沉到下方配置卡片)
        val syncSubtext = when {
            uiState.lastSyncTime > 0 && uiState.lastSyncTime >= uiState.lastUploadTime -> {
                val syncAgo = DateUtils.getRelativeTimeSpanString(uiState.lastSyncTime).toString()
                stringResource(R.string.accounts_last_sync, syncAgo)
            }
            uiState.lastUploadTime > 0 -> {
                val uploadAgo = DateUtils.getRelativeTimeSpanString(uiState.lastUploadTime).toString()
                stringResource(R.string.accounts_last_upload, uploadAgo)
            }
            else -> null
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

/**
 * 选中的云服务配置详情表单卡片
 * 搭载 Material 3 Expressive 方向感知水平推拉与高度平滑自适应弹簧动效
 */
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
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        AnimatedContent(
            targetState = uiState.selectedService,
            transitionSpec = {
                val isForward = targetState.ordinal > initialState.ordinal
                val slideDirection = if (isForward) 1 else -1

                (fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                    slideInHorizontally(
                        animationSpec = MotionTokens.smoothPlacement(),
                        initialOffsetX = { (it * 0.15f * slideDirection).toInt() }
                    )).togetherWith(
                        fadeOut(animationSpec = MotionTokens.smoothPlacement()) +
                            slideOutHorizontally(
                                animationSpec = MotionTokens.smoothPlacement(),
                                targetOffsetX = { (-it * 0.15f * slideDirection).toInt() }
                            )
                ) using SizeTransform(
                    clip = false,
                    sizeAnimationSpec = { _, _ -> MotionTokens.smoothPlacement() }
                )
            },
            label = "cloud_service_card_transition",
            modifier = Modifier.fillMaxWidth()
        ) { targetService ->
            when (targetService) {
                CloudServiceType.WebDAV -> {
                    WebDavConfigurationContent(
                        uiState = uiState,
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
                        uiState = uiState,
                        onSignIn = onSignInGoogle,
                        onSignOut = onSignOutGoogle
                    )
                }
            }
        }
    }
}

/**
 * WebDAV 配置表单内容
 */
@Composable
private fun WebDavConfigurationContent(
    uiState: AccountsUiState,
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
            message = uiState.config.serverUrl.ifBlank { stringResource(R.string.accounts_service_webdav) },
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
        // 服务器地址
        OutlinedTextField(
            value = uiState.config.serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text(stringResource(R.string.accounts_server_url)) },
            placeholder = { Text(stringResource(R.string.accounts_server_url_hint)) },
            leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )

        // 账号/用户名
        OutlinedTextField(
            value = uiState.config.username,
            onValueChange = onUsernameChange,
            label = { Text(stringResource(R.string.accounts_username)) },
            placeholder = { Text(stringResource(R.string.accounts_username_hint)) },
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // 密码
        OutlinedTextField(
            value = uiState.config.password,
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

        // 远端工作目录
        OutlinedTextField(
            value = uiState.config.rootDirectory,
            onValueChange = onRootDirChange,
            label = { Text(stringResource(R.string.accounts_root_dir)) },
            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 底部操作按钮行
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = onTestConnection,
                enabled = !uiState.isTesting && uiState.config.isValid,
                shape = PillShape
            ) {
                if (uiState.isTesting) {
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

            val isSavedAndMatching = uiState.savedConfig.isValid && uiState.config == uiState.savedConfig

            Button(
                onClick = {
                    if (isSavedAndMatching) {
                        showClearConfirmDialog = true
                    } else {
                        onSaveConfig()
                    }
                },
                enabled = if (isSavedAndMatching) true else uiState.config.isValid,
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSavedAndMatching) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    contentColor = if (isSavedAndMatching) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                )
            ) {
                AnimatedContent(
                    targetState = isSavedAndMatching,
                    label = "webdav_save_clear_button_text"
                ) { isMatching ->
                    Text(
                        text = stringResource(
                            if (isMatching) R.string.accounts_clear_config else R.string.accounts_save_config
                        )
                    )
                }
            }
        }
    }
}

/**
 * Google Drive 账号与配置内容
 *
 * 彻底消除多余 Google 图标与冗余信息复读：
 * - 已连接状态：去除重复头像与大 Logo，聚焦呈现“登录账号”、“存储作用域 (AppData 沙盒)”与退出操作；
 * - 未连接状态：采用极简单动作卡 (Minimalist CTA)，去除悬浮大 Logo，仅保留说明与唯一标准登录按钮。
 */
@Composable
private fun GoogleDriveConfigurationContent(
    uiState: AccountsUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val isConnected = uiState.googleProfile.isConfigured

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        if (isConnected) {
            // 1. 登录账号条目
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_google_account_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = uiState.googleProfile.email.ifBlank { uiState.googleProfile.displayName },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 2. 存储路径说明条目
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

            // 3. 账号管理退出操作
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = PillShape
                ) {
                    Text(
                        text = stringResource(R.string.accounts_google_sign_out),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        } else {
            // 未连接状态：极简单动作卡 (去除大 Logo 装饰，排版靠左通透)
            Text(
                text = stringResource(R.string.accounts_google_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onSignIn,
                    enabled = !uiState.isGoogleSigningIn,
                    shape = PillShape
                ) {
                    if (uiState.isGoogleSigningIn) {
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

/**
 * 同步内容维度选择分段组
 */
@Composable
private fun SyncContentGroup(
    syncSettings: SyncSettings,
    onSyncReadingProgressChange: (Boolean) -> Unit,
    onSyncAnnotationsChange: (Boolean) -> Unit,
    onSyncCategoriesChange: (Boolean) -> Unit,
    onSyncHistoryChange: (Boolean) -> Unit,
    onSyncSettingsChange: (Boolean) -> Unit,
    onSyncBookFilesChange: (Boolean) -> Unit,
    onSyncBookFilesWifiOnlyChange: (Boolean) -> Unit
) {
    SegmentedGroup(
        outerCorner = 22.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "sync_progress") {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_progress),
                subtitle = stringResource(R.string.accounts_sync_progress_desc),
                icon = Icons.Default.QueryStats,
                checked = syncSettings.syncReadingProgress,
                onCheckedChange = onSyncReadingProgressChange
            )
        }

        item(key = "sync_annotations") {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_annotations),
                subtitle = stringResource(R.string.accounts_sync_annotations_desc),
                icon = Icons.Default.Bookmark,
                checked = syncSettings.syncAnnotations,
                onCheckedChange = onSyncAnnotationsChange
            )
        }

        item(key = "sync_categories") {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_categories),
                subtitle = stringResource(R.string.accounts_sync_categories_desc),
                icon = Icons.Default.Category,
                checked = syncSettings.syncCategories,
                onCheckedChange = onSyncCategoriesChange
            )
        }

        item(key = "sync_history") {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_history),
                subtitle = stringResource(R.string.accounts_sync_history_desc),
                icon = Icons.Default.History,
                checked = syncSettings.syncHistory,
                onCheckedChange = onSyncHistoryChange
            )
        }

        item(key = "sync_settings") {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_settings),
                subtitle = stringResource(R.string.accounts_sync_settings_desc),
                icon = Icons.Default.Tune,
                checked = syncSettings.syncSettings,
                onCheckedChange = onSyncSettingsChange
            )
        }

        item(key = "sync_books") {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_books),
                subtitle = stringResource(R.string.accounts_sync_books_desc),
                icon = Icons.AutoMirrored.Filled.MenuBook,
                checked = syncSettings.syncBookFiles,
                onCheckedChange = onSyncBookFilesChange
            )
        }

        item(
            key = "sync_books_wifi_only",
            visible = syncSettings.syncBookFiles
        ) {
            SegmentedSwitchItem(
                title = stringResource(R.string.accounts_sync_books_wifi_only),
                subtitle = stringResource(R.string.accounts_sync_books_wifi_only_desc),
                icon = Icons.Default.Wifi,
                checked = syncSettings.syncBookFilesWifiOnly,
                onCheckedChange = onSyncBookFilesWifiOnlyChange
            )
        }
    }
}

/**
 * 云端数据管理动作组（上传 vs 同步独立拆分）
 */
@Composable
private fun CloudActionsGroup(
    isUploading: Boolean,
    isSyncing: Boolean,
    onUploadSnapshot: () -> Unit,
    onSyncSnapshot: () -> Unit
) {
    SegmentedGroup(
        outerCorner = 22.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        // 动作 1：上传快照到云端
        item {
            SegmentedNavigationItem(
                title = stringResource(R.string.accounts_action_upload_title),
                subtitle = stringResource(R.string.accounts_action_upload_desc),
                icon = Icons.Default.CloudUpload,
                enabled = !isUploading && !isSyncing,
                onClick = onUploadSnapshot
            )
        }

        // 动作 2：从云端同步/拉取数据
        item {
            SegmentedNavigationItem(
                title = stringResource(R.string.accounts_action_sync_title),
                subtitle = stringResource(R.string.accounts_action_sync_desc),
                icon = Icons.Default.CloudDownload,
                enabled = !isUploading && !isSyncing,
                onClick = onSyncSnapshot
            )
        }
    }
}
