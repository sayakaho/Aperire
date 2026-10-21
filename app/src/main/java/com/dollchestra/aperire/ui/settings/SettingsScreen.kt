package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import androidx.compose.runtime.remember
import com.dollchestra.aperire.data.remote.google.GoogleAccountProfile
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.data.repository.resolveUserProfile
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.ExpressiveUserAvatar
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.theme.PillShape
import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme

/**
 * 设置主界面顶级导航分类枚举。
 */
enum class SettingsCategory(
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int,
    val icon: ImageVector
) {
    Appearance(
        titleRes = R.string.settings_category_appearance,
        descRes = R.string.settings_category_appearance_desc,
        icon = Icons.Default.Palette
    ),
    BookManagement(
        titleRes = R.string.settings_category_book_management,
        descRes = R.string.settings_category_book_management_desc,
        icon = Icons.AutoMirrored.Filled.LibraryBooks
    ),
    Bookshelf(
        titleRes = R.string.settings_category_bookshelf,
        descRes = R.string.settings_category_bookshelf_desc,
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    Reader(
        titleRes = R.string.settings_category_reader,
        descRes = R.string.settings_category_reader_desc,
        icon = Icons.Default.AutoStories
    ),
    DataAndBackup(
        titleRes = R.string.settings_category_data,
        descRes = R.string.settings_category_data_desc,
        icon = Icons.Default.Storage
    ),
    About(
        titleRes = R.string.settings_category_about,
        descRes = R.string.settings_category_about_desc,
        icon = Icons.Default.Info
    )
}

sealed interface SettingsAction {
    data class NavigateToCategory(val category: SettingsCategory) : SettingsAction
    data object OpenAccount : SettingsAction
}

/**
 * 设置一级枢纽主页面。
 */
@Composable
fun SettingsScreen(
    googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    onNavigateToCategory: (SettingsCategory) -> Unit = {},
    onAccountClick: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    contentPaddingBottom: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    SettingsContent(
        googleProfile = googleProfile,
        webDavConfig = webDavConfig,
        onAction = { action ->
            when (action) {
                is SettingsAction.NavigateToCategory -> onNavigateToCategory(action.category)
                SettingsAction.OpenAccount -> onAccountClick()
            }
        },
        actions = actions,
        contentPaddingBottom = contentPaddingBottom
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    onAction: (SettingsAction) -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    contentPaddingBottom: PaddingValues = PaddingValues(bottom = 96.dp),
    modifier: Modifier = Modifier
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_global_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = actions,
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPaddingBottom.calculateBottomPadding() + 96.dp
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 顶部账号项（云端同步）
            SettingsAccountCard(
                googleProfile = googleProfile,
                webDavConfig = webDavConfig,
                onClick = { onAction(SettingsAction.OpenAccount) }
            )

            // 2. 分段列表项组（Segmented List Items）
            SegmentedGroup(
                outerCorner = 22.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = SettingsCategory.entries,
                    key = { it.name }
                ) { category ->
                    SegmentedNavigationItem(
                        title = stringResource(category.titleRes),
                        subtitle = stringResource(category.descRes),
                        icon = category.icon,
                        onClick = { onAction(SettingsAction.NavigateToCategory(category)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsAccountCard(
    googleProfile: GoogleAccountProfile,
    webDavConfig: WebDavConfig,
    onClick: () -> Unit
) {
    val userProfile = remember(googleProfile, webDavConfig) {
        resolveUserProfile(googleProfile, webDavConfig)
    }

    val hasLoggedInService = googleProfile.isConfigured || webDavConfig.isValid

    val titleText = if (hasLoggedInService && userProfile.displayName.isNotBlank()) {
        userProfile.displayName
    } else {
        stringResource(R.string.settings_account_title)
    }

    SegmentedGroup(
        outerCorner = 22.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "account_card") {
            ExpressiveSegmentedListItem(
                onClick = onClick,
                leadingContent = {
                    ExpressiveUserAvatar(
                        avatarUri = userProfile.avatarUri,
                        size = 44.dp,
                        enableCookieShape = false,
                        isConfigured = userProfile.isConfigured
                    )
                },
                content = {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                supportingContent = {
                    if (hasLoggedInService) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            if (googleProfile.isConfigured) {
                                Surface(
                                    shape = PillShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Google Drive",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (webDavConfig.isValid) {
                                Surface(
                                    shape = PillShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "WebDAV",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.settings_account_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline
                    )
                }
            )
        }
    }
}

@Preview(name = "Settings Screen Preview", showBackground = true)
@Composable
private fun SettingsContentPreview() {
    AperireTheme {
        SettingsContent(
            onAction = {}
        )
    }
}
