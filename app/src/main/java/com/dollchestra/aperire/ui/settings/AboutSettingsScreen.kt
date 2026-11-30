package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

private object AboutSettingsDefaults {
    const val TAG = "AboutSettingsScreen"
    val HeroTopPadding = 16.dp
    val HeroBottomPadding = 24.dp
    val HeroIconSize = 240.dp
    val HeroTitleGap = 14.dp
    val HeroVersionGap = 4.dp
    val SectionSpacing = 16.dp
    val LegalBottomSpacing = 24.dp
    val TaglineHorizontalPadding = 16.dp
    val VersionHorizontalPadding = 8.dp
    val VersionVerticalPadding = 4.dp
}

sealed interface AboutAction {
    data object CheckForUpdates : AboutAction
    data class OpenUrl(val url: String) : AboutAction
    data object OpenLicenses : AboutAction
    data object OpenDeveloperOptions : AboutAction
    data object CopyVersion : AboutAction
    data object NavigateBack : AboutAction
}

@Composable
fun AboutSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToLicenses: () -> Unit = {},
    onNavigateToDeveloperOptions: () -> Unit = {},
    viewModel: AboutSettingsViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    fun openBrowser(url: String) {
        val uri = url.toUri()
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching { context.startActivity(intent) }.isSuccess
        if (!launched) {
            Toast.makeText(context, R.string.about_error_open_browser, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.uiEvents.collect { event ->
                when (event) {
                    is AboutUiEvent.OpenUrl -> openBrowser(event.url)
                    is AboutUiEvent.ShowToast -> Toast.makeText(context, event.messageRes, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val fullVersionText = stringResource(R.string.about_version_format, uiState.versionName, uiState.versionCode)
    val versionLabel = stringResource(R.string.about_version_label)

    AboutSettingsContent(
        uiState = uiState,
        fullVersionText = fullVersionText,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                AboutAction.NavigateBack -> onBack()
                AboutAction.OpenLicenses -> onNavigateToLicenses()
                AboutAction.OpenDeveloperOptions -> onNavigateToDeveloperOptions()
                AboutAction.CheckForUpdates -> viewModel.checkForUpdates()
                is AboutAction.OpenUrl -> openBrowser(action.url)
                AboutAction.CopyVersion -> {
                    runCatching {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText(versionLabel, fullVersionText))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast.makeText(context, R.string.about_version_copied, Toast.LENGTH_SHORT).show()
                        }
                    }.onFailure { e ->
                        Log.w(AboutSettingsDefaults.TAG, "Failed to copy version info", e)
                    }
                }
            }
        }
    )
}

@Composable
fun AboutSettingsContent(
    uiState: AboutUiState,
    fullVersionText: String,
    onAction: (AboutAction) -> Unit,
    modifier: Modifier = Modifier
) {
    AperireScaffold(
        title = stringResource(R.string.about_title),
        collapsingTitle = true,
        onBack = { onAction(AboutAction.NavigateBack) },
        modifier = modifier
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "about_hero") {
                AboutAppHero(
                    fullVersionText = fullVersionText,
                    onCopyVersion = { onAction(AboutAction.CopyVersion) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AboutSettingsDefaults.HeroTopPadding,
                            bottom = AboutSettingsDefaults.HeroBottomPadding
                        )
                )
            }

            item(key = "header_version") {
                SectionHeader(title = stringResource(R.string.about_section_version))
            }
            segmentedGroup(
                keyPrefix = "about_version",
                bottomSpacing = AboutSettingsDefaults.SectionSpacing,
            ) {
                item(key = "check_update") {
                    val trailingIcon = when (uiState.updateState) {
                        is UpdateCheckState.Available -> Icons.AutoMirrored.Filled.OpenInNew
                        is UpdateCheckState.Checking -> Icons.Default.Sync
                        else -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                    }
                    val subtitle = when (val state = uiState.updateState) {
                        is UpdateCheckState.Checking -> stringResource(R.string.about_checking_update)
                        is UpdateCheckState.Available -> stringResource(R.string.about_update_available, state.version)
                        is UpdateCheckState.UpToDate,
                        UpdateCheckState.Idle,
                        UpdateCheckState.Failed -> stringResource(R.string.about_check_update_desc)
                    }

                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_check_update),
                        subtitle = subtitle,
                        icon = Icons.Default.SystemUpdate,
                        trailingIcon = trailingIcon,
                        enabled = uiState.updateState !is UpdateCheckState.Checking,
                        onClick = { onAction(AboutAction.CheckForUpdates) }
                    )
                }
                item(key = "changelog") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_changelog),
                        subtitle = stringResource(R.string.about_changelog_desc),
                        icon = Icons.Default.NewReleases,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_RELEASES)) }
                    )
                }
            }

            item(key = "header_project") {
                SectionHeader(title = stringResource(R.string.about_section_project))
            }
            segmentedGroup(
                keyPrefix = "about_project",
                bottomSpacing = AboutSettingsDefaults.SectionSpacing,
            ) {
                item(key = "source_code") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_source_code),
                        subtitle = stringResource(R.string.about_source_code_desc),
                        icon = Icons.Default.Code,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_REPO)) }
                    )
                }
                item(key = "report_issue") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_report_issue),
                        subtitle = stringResource(R.string.about_report_issue_desc),
                        icon = Icons.Default.BugReport,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_ISSUES)) }
                    )
                }
                item(key = "developer_options") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_developer_options),
                        subtitle = stringResource(R.string.about_developer_options_desc),
                        icon = Icons.Default.DeveloperMode,
                        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenDeveloperOptions) }
                    )
                }
            }

            item(key = "header_legal") {
                SectionHeader(title = stringResource(R.string.about_section_legal))
            }
            segmentedGroup(
                keyPrefix = "about_legal",
                bottomSpacing = AboutSettingsDefaults.LegalBottomSpacing,
            ) {
                item(key = "project_license") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_project_license),
                        subtitle = stringResource(R.string.about_project_license_desc),
                        icon = Icons.Default.Copyright,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_LICENSE)) }
                    )
                }
                item(key = "privacy_policy") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_privacy_policy),
                        subtitle = stringResource(R.string.about_privacy_policy_desc),
                        icon = Icons.Default.Policy,
                        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_PRIVACY_POLICY)) }
                    )
                }
                item(key = "open_source_licenses") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.about_licenses),
                        subtitle = stringResource(R.string.about_licenses_desc),
                        icon = Icons.Default.Description,
                        trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLicenses) }
                    )
                }
            }

            item(key = "about_tagline") {
                Text(
                    text = stringResource(R.string.about_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AboutSettingsDefaults.TaglineHorizontalPadding)
                )
            }
        }
    }
}

@Composable
private fun AboutAppHero(
    fullVersionText: String,
    onCopyVersion: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .size(AboutSettingsDefaults.HeroIconSize)
                .clip(CircleShape)
        )

        Spacer(modifier = Modifier.height(AboutSettingsDefaults.HeroTitleGap))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(AboutSettingsDefaults.HeroVersionGap))

        Text(
            text = fullVersionText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.about_version_label),
                    onClick = onCopyVersion
                )
                .padding(
                    horizontal = AboutSettingsDefaults.VersionHorizontalPadding,
                    vertical = AboutSettingsDefaults.VersionVerticalPadding
                )
        )
    }
}

@Preview(name = "About Settings Preview", showBackground = true)
@Composable
private fun AboutSettingsContentPreview() {
    AperireTheme {
        AboutSettingsContent(
            uiState = AboutUiState(),
            fullVersionText = "0.1.0 (1)",
            onAction = {}
        )
    }
}
