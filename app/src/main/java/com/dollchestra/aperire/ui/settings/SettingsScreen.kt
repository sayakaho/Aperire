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
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.dollchestra.aperire.data.datastore.WebDavConfigStore
import com.dollchestra.aperire.data.remote.webdav.WebDavConfig
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.SegmentedNavigationItem
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.PillShape

/**
 * 设置主界面分段列表分类项
 */
enum class SettingsCategory(
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int,
    val icon: ImageVector
) {
    BookManagement(
        titleRes = R.string.settings_category_book_management,
        descRes = R.string.settings_category_book_management_desc,
        icon = Icons.AutoMirrored.Filled.LibraryBooks
    ),
    Appearance(
        titleRes = R.string.settings_category_appearance,
        descRes = R.string.settings_category_appearance_desc,
        icon = Icons.Default.Palette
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
        icon = Icons.Default.CloudSync
    ),
    About(
        titleRes = R.string.settings_category_about,
        descRes = R.string.settings_category_about_desc,
        icon = Icons.Default.Info
    )
}


/**
 * 设置页主界面
 * 结构：
 * 1. 紧凑 TopAppBar（标题“设置”）
 * 2. 账号卡片（用于云端同步展示与入口）
 * 3. 分段列表项（Segmented List Items）：外观、书架、阅读器、数据与备份、关于
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateToCategory: (SettingsCategory) -> Unit = {},
    onAccountClick: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    contentPaddingBottom: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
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
            SettingsAccountCard(onClick = onAccountClick)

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
                        onClick = { onNavigateToCategory(category) }
                    )
                }
            }
        }
    }
}

/**
 * 顶部云端同步账号卡片
 */
@Composable
private fun SettingsAccountCard(
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val configStore = remember(context) { WebDavConfigStore(context) }
    val webDavConfig by configStore.configFlow.collectAsState(initial = WebDavConfig())
    val isConfigured = webDavConfig.isValid

    Surface(
        onClick = onClick,
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (isConfigured) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = if (isConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.settings_account_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = PillShape,
                        color = if (isConfigured) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
                    ) {
                        Text(
                            text = if (isConfigured) "WebDAV" else stringResource(R.string.settings_account_status_guest),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isConfigured) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (isConfigured) webDavConfig.username else stringResource(R.string.settings_account_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        }
    }
}
