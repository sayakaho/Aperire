package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.resolveUserProfile
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveUserAvatar
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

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

@Composable
fun SettingsScreen(
    googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    userAvatar: UserAvatar = UserAvatar.DEFAULT,
    onNavigateToCategory: (SettingsCategory) -> Unit = {},
    onAccountClick: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollToTopController: DockScrollToTopController? = null,
) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        AppWarmupCoordinator.warmupSettingsHub(context)
    }

    val handleAction = remember(onNavigateToCategory, onAccountClick) {
        { action: SettingsAction ->
            when (action) {
                is SettingsAction.NavigateToCategory -> onNavigateToCategory(action.category)
                SettingsAction.OpenAccount -> onAccountClick()
            }
        }
    }

    SettingsContent(
        googleProfile = googleProfile,
        webDavConfig = webDavConfig,
        userAvatar = userAvatar,
        onAction = handleAction,
        actions = actions,
        scrollToTopController = scrollToTopController,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    googleProfile: GoogleAccountProfile = GoogleAccountProfile(),
    webDavConfig: WebDavConfig = WebDavConfig(),
    userAvatar: UserAvatar = UserAvatar.DEFAULT,
    actions: @Composable RowScope.() -> Unit = {},
    scrollToTopController: DockScrollToTopController? = null,
) {
    val listState = rememberLazyListState()
    DockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
    )

    AperireScaffold(
        title = stringResource(R.string.settings_global_title),
        tier = AperireTopBarTier.Primary,
        actions = actions,
        featherEnabled = false,
        bottomInset = AperireBottomInset.MainFloatingBar,
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxSize()
                .aperireTopEdgeFade(
                    scrollOffsetPxProvider = { listState.headerFeatherScrollOffsetPx() },
                )
        ) {
            segmentedGroup(
                keyPrefix = "account_section",
                bottomSpacing = 16.dp,
            ) {
                item(key = "account_card", contentType = "account_card") {
                    SettingsAccountCard(
                        googleProfile = googleProfile,
                        webDavConfig = webDavConfig,
                        userAvatar = userAvatar,
                        onClick = { onAction(SettingsAction.OpenAccount) }
                    )
                }
            }

            segmentedGroup(
                keyPrefix = "settings_categories",
            ) {
                items(
                    items = SettingsCategory.entries,
                    key = { it.name },
                    contentType = { "settings_category_item" },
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
    userAvatar: UserAvatar,
    onClick: () -> Unit
) {
    val userProfile = remember(googleProfile, webDavConfig, userAvatar) {
        resolveUserProfile(googleProfile, webDavConfig, userAvatar)
    }

    val hasLoggedInService = googleProfile.isConfigured || webDavConfig.isValid

    val titleText = if (hasLoggedInService && userProfile.displayName.isNotBlank()) {
        userProfile.displayName
    } else {
        stringResource(R.string.settings_account_title)
    }

    ExpressiveSegmentedListItem(
        onClick = onClick,
        leadingContent = {
            ExpressiveUserAvatar(
                avatar = userProfile.avatar,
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_google_drive),
                                    contentDescription = null,
                                    tint = Color.Unspecified,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = stringResource(R.string.accounts_service_google_drive),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    if (webDavConfig.isValid) {
                        val isDual = googleProfile.isConfigured
                        val containerColor = if (isDual) {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                        val contentColor = if (isDual) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                        Surface(
                            shape = PillShape,
                            color = containerColor
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = stringResource(R.string.accounts_service_webdav),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = contentColor
                                )
                            }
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

@Preview(name = "Settings Screen Preview", showBackground = true)
@Composable
private fun SettingsContentPreview() {
    AperireTheme {
        SettingsContent(
            onAction = {}
        )
    }
}
