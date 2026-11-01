package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.theme.AperireTheme

/**
 * 数据与存储空间管理设置页面。
 */
@Composable
fun DataBackupSettingsScreen(
    onBack: () -> Unit
) {
    AperireScaffold(
        title = stringResource(R.string.data_backup_title),
        onBack = onBack,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. 顶部存储与数据统计 Hero（直接平铺于 surface 之上，不包裹卡片）
            item {
                StorageDonutHero()
            }
        }
    }
}

@Preview(name = "Data Backup Settings Preview", showBackground = true)
@Composable
private fun DataBackupSettingsContentPreview() {
    AperireTheme {
        DataBackupSettingsScreen(onBack = {})
    }
}
