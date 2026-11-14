package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireLargeTitle
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val GITHUB_REPO = "https://github.com/sayakaho/Aperire"
private const val GITHUB_RELEASES = "$GITHUB_REPO/releases"
private const val GITHUB_ISSUES = "$GITHUB_REPO/issues"
private const val GITHUB_LICENSE = "$GITHUB_REPO/blob/main/LICENSE"
private const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/sayakaho/Aperire/releases/latest"

private sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val version: String, val releaseUrl: String) : UpdateCheckState
    data object UpToDate : UpdateCheckState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutSettingsScreen(
    onBack: () -> Unit,
    onNavigateToLicenses: () -> Unit = {},
    onPrewarmLicenses: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val packageInfo = remember(context) {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (_: Exception) {
            null
        }
    }
    val versionName = packageInfo?.versionName ?: "1.0.0"
    val versionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 1L

    var updateState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }

    fun openBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun checkForUpdates() {
        if (updateState is UpdateCheckState.Available) {
            val available = updateState as UpdateCheckState.Available
            openBrowser(available.releaseUrl)
            return
        }

        updateState = UpdateCheckState.Checking
        scope.launch {
            val result = queryLatestRelease()
            if (result != null) {
                val (remoteTag, releaseUrl) = result
                if (isNewerVersion(remoteTag, versionName)) {
                    updateState = UpdateCheckState.Available(remoteTag, releaseUrl)
                } else {
                    updateState = UpdateCheckState.UpToDate
                    Toast.makeText(context, R.string.about_check_update_desc, Toast.LENGTH_SHORT).show()
                }
            } else {
                updateState = UpdateCheckState.Idle
                openBrowser(GITHUB_RELEASES)
            }
        }
    }

    AperireScaffold(
        title = stringResource(R.string.about_title),
        collapsingTitle = true,
        onBack = onBack,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "about_large_title") {
                AperireLargeTitle(title = stringResource(R.string.about_title))
            }

            item(key = "about_hero") {
                AboutAppHero(
                    versionName = versionName,
                    versionCode = versionCode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 24.dp)
                )
            }

            // 1. 版本与更新 (Release & Updates)
            item(key = "header_version") {
                SectionHeader(title = stringResource(R.string.about_section_version))
            }
            segmentedGroup(
                keyPrefix = "about_version",
                bottomSpacing = 16.dp,
            ) {
                item(key = "check_update") {
                    val title: String
                    val subtitle: String
                    val trailingIcon = when (updateState) {
                        is UpdateCheckState.Available -> Icons.AutoMirrored.Filled.OpenInNew
                        is UpdateCheckState.Checking -> Icons.Default.Sync
                        else -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                    }

                    when (val state = updateState) {
                        is UpdateCheckState.Checking -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_checking_update)
                        }
                        is UpdateCheckState.Available -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_update_available, state.version)
                        }
                        is UpdateCheckState.UpToDate -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_check_update_desc)
                        }
                        UpdateCheckState.Idle -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_check_update_desc)
                        }
                    }

                    SegmentedNavigationItem(
                        title = title,
                        subtitle = subtitle,
                        icon = Icons.Default.SystemUpdate,
                        trailingIcon = trailingIcon,
                        enabled = updateState !is UpdateCheckState.Checking,
                        onClick = ::checkForUpdates
                    )
                }
                item(key = "changelog") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_changelog),
                        subtitle = stringResource(R.string.about_changelog_desc),
                        icon = Icons.Default.NewReleases,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openBrowser(GITHUB_RELEASES) }
                    )
                }
            }

            // 2. 开源与社区 (Community & Source)
            item(key = "header_project") {
                SectionHeader(title = stringResource(R.string.about_section_project))
            }
            segmentedGroup(
                keyPrefix = "about_project",
                bottomSpacing = 16.dp,
            ) {
                item(key = "source_code") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_source_code),
                        subtitle = stringResource(R.string.about_source_code_desc),
                        icon = Icons.Default.Code,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openBrowser(GITHUB_REPO) }
                    )
                }
                item(key = "report_issue") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_report_issue),
                        subtitle = stringResource(R.string.about_report_issue_desc),
                        icon = Icons.Default.BugReport,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openBrowser(GITHUB_ISSUES) }
                    )
                }
            }

            // 3. 许可与法律 (Licenses & Legal)
            item(key = "header_legal") {
                SectionHeader(title = stringResource(R.string.about_section_legal))
            }
            segmentedGroup(
                keyPrefix = "about_legal",
                bottomSpacing = 24.dp,
            ) {
                item(key = "project_license") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_project_license),
                        subtitle = stringResource(R.string.about_project_license_desc),
                        icon = Icons.Default.Copyright,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { openBrowser(GITHUB_LICENSE) }
                    )
                }
                item(key = "open_source_licenses") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_licenses),
                        subtitle = stringResource(R.string.about_licenses_desc),
                        icon = Icons.Default.Description,
                        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onPressDown = onPrewarmLicenses,
                        onClick = onNavigateToLicenses
                    )
                }
            }

            item(key = "about_tagline") {
                Text(
                    text = stringResource(R.string.about_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun AboutAppHero(
    versionName: String,
    versionCode: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = Color.Transparent,
            modifier = Modifier.size(240.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier
                        .size(240.dp)
                        .clip(CircleShape)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(4.dp))

        val fullVersionText = stringResource(R.string.about_version_format, versionName, versionCode)
        Text(
            text = fullVersionText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Aperire Version", fullVersionText))
                    Toast.makeText(context, R.string.about_version_copied, Toast.LENGTH_SHORT).show()
                }
        )
    }
}

private suspend fun queryLatestRelease(): Pair<String, String>? = withContext(Dispatchers.IO) {
    try {
        val request = Request.Builder()
            .url(GITHUB_LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github.v3+json")
            .header("User-Agent", "Aperire-Android-App")
            .build()

        val client = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext null
            val body = response.body?.string() ?: return@withContext null
            val json = JSONObject(body)
            val tagName = json.optString("tag_name")
            val htmlUrl = json.optString("html_url").takeIf { it.isNotEmpty() } ?: GITHUB_RELEASES
            if (tagName.isNotEmpty()) tagName to htmlUrl else null
        }
    } catch (_: Exception) {
        null
    }
}

private fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
    val cleanRemote = remoteTag.removePrefix("v").trim()
    val cleanCurrent = currentVersion.removePrefix("v").trim()
    if (cleanRemote == cleanCurrent) return false

    val remoteParts = cleanRemote.split(".").mapNotNull { it.toIntOrNull() }
    val currentParts = cleanCurrent.split(".").mapNotNull { it.toIntOrNull() }
    val length = maxOf(remoteParts.size, currentParts.size)
    for (i in 0 until length) {
        val r = remoteParts.getOrElse(i) { 0 }
        val c = currentParts.getOrElse(i) { 0 }
        if (r > c) return true
        if (r < c) return false
    }
    return false
}

@Preview(name = "About Settings Preview", showBackground = true)
@Composable
private fun AboutSettingsContentPreview() {
    AperireTheme {
        AboutSettingsScreen(onBack = {})
    }
}
