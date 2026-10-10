package com.dollchestra.aperire.ui.settings

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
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
import com.dollchestra.aperire.data.remote.webdav.CloudServiceType
import com.dollchestra.aperire.data.remote.webdav.WebDavConnectionState
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.components.StandardButtonGroupRow
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape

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
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUserMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.accounts_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.accounts_back)
                        )
                    }
                },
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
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

            // 4. 云端数据管理动作区块（上传 vs 同步独立拆分）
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
 * 顶部用户头像与已连接云服务信息 Hero 区域
 */
@Composable
private fun AccountProfileHero(
    uiState: AccountsUiState
) {
    val isGoogle = uiState.selectedService == CloudServiceType.GoogleDrive
    val isConfigured = if (isGoogle) uiState.googleProfile.isConfigured else uiState.config.isValid
    val username = if (isGoogle) {
        if (uiState.googleProfile.isConfigured) {
            uiState.googleProfile.displayName.ifBlank { uiState.googleProfile.email }
        } else {
            stringResource(R.string.accounts_user_guest)
        }
    } else {
        if (uiState.config.isValid) uiState.config.username else stringResource(R.string.accounts_user_guest)
    }

    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 大尺寸用户头像
                Surface(
                    shape = CircleShape,
                    color = if (isConfigured) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isGoogle && uiState.googleProfile.isConfigured) {
                            Icon(
                                painter = painterResource(R.drawable.ic_google),
                                contentDescription = null,
                                tint = Color.Unspecified,
                                modifier = Modifier.size(38.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = if (isConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = username,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // 状态指示胶囊与服务标识
                    val (badgeColor, textColor, statusText) = when {
                        !isGoogle && uiState.isTesting -> Triple(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                            stringResource(R.string.accounts_status_connecting)
                        )
                        isGoogle && uiState.isGoogleSigningIn -> Triple(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                            stringResource(R.string.accounts_google_signing_in)
                        )
                        isGoogle && uiState.googleProfile.isConfigured -> Triple(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                            stringResource(R.string.accounts_user_connected_service, "Google Drive")
                        )
                        !isGoogle && uiState.connectionState is WebDavConnectionState.Connected -> Triple(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                            stringResource(R.string.accounts_user_connected_service, "WebDAV")
                        )
                        !isGoogle && uiState.config.isValid -> Triple(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                            MaterialTheme.colorScheme.onPrimaryContainer,
                            "WebDAV"
                        )
                        else -> Triple(
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            stringResource(R.string.accounts_no_service_connected)
                        )
                    }

                    Surface(
                        shape = PillShape,
                        color = badgeColor
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            if ((!isGoogle && uiState.isTesting) || (isGoogle && uiState.isGoogleSigningIn)) {
                                CircularProgressIndicator(
                                    strokeWidth = 1.5.dp,
                                    modifier = Modifier
                                        .size(12.dp)
                                        .padding(end = 4.dp)
                                )
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = textColor
                            )
                        }
                    }
                }
            }

            // 已连接的节点信息/邮箱与最后同步/上传时间
            if (isConfigured) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val endpointOrEmail = if (isGoogle) {
                        uiState.googleProfile.email
                    } else {
                        stringResource(R.string.accounts_connected_endpoint, uiState.config.serverUrl)
                    }
                    Text(
                        text = endpointOrEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.lastUploadTime > 0) {
                            val uploadAgo = DateUtils.getRelativeTimeSpanString(uiState.lastUploadTime).toString()
                            Text(
                                text = stringResource(R.string.accounts_last_upload, uploadAgo),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        if (uiState.lastSyncTime > 0) {
                            val syncAgo = DateUtils.getRelativeTimeSpanString(uiState.lastSyncTime).toString()
                            Text(
                                text = stringResource(R.string.accounts_last_sync, syncAgo),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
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
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.accounts_test_connection))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (uiState.config.isValid) {
                    TextButton(
                        onClick = onClearConfig,
                        shape = PillShape
                    ) {
                        Text(
                            text = stringResource(R.string.accounts_clear_config),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Button(
                    onClick = onSaveConfig,
                    enabled = uiState.config.isValid,
                    shape = PillShape
                ) {
                    Text(stringResource(R.string.accounts_save_config))
                }
            }
        }
    }
}

/**
 * Google Drive 账号与配置内容
 */
@Composable
private fun GoogleDriveConfigurationContent(
    uiState: AccountsUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val isConnected = uiState.googleProfile.isConfigured

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        if (isConnected) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_google),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(32.dp)
                )

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.googleProfile.displayName.ifBlank { uiState.googleProfile.email },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = uiState.googleProfile.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = stringResource(R.string.accounts_google_connected_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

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
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_google),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(40.dp)
                )

                Text(
                    text = stringResource(R.string.accounts_google_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Button(
                    onClick = onSignIn,
                    enabled = !uiState.isGoogleSigningIn,
                    shape = PillShape,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    if (uiState.isGoogleSigningIn) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary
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
