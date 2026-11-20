package com.dollchestra.aperire.ui.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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

sealed interface AboutAction {
    data object CheckForUpdates : AboutAction
    data class OpenUrl(val url: String) : AboutAction
    data object OpenLicenses : AboutAction
    data object CopyVersion : AboutAction
    data object NavigateBack : AboutAction
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutSettingsScreen(
    onBack: () -> Unit,
    onNavigateToLicenses: () -> Unit = {},
    viewModel: AboutSettingsViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    fun openBrowser(url: String) {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }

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

    AboutSettingsContent(
        uiState = uiState,
        fullVersionText = fullVersionText,
        onAction = { action ->
            when (action) {
                AboutAction.NavigateBack -> onBack()
                AboutAction.OpenLicenses -> onNavigateToLicenses()
                AboutAction.CheckForUpdates -> viewModel.checkForUpdates()
                is AboutAction.OpenUrl -> openBrowser(action.url)
                AboutAction.CopyVersion -> {
                    runCatching {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val label = context.getString(R.string.about_version_label)
                        clipboard?.setPrimaryClip(ClipData.newPlainText(label, fullVersionText))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast.makeText(context, R.string.about_version_copied, Toast.LENGTH_SHORT).show()
                        }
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
            verticalArrangement = Arrangement.Top
        ) {
            item(key = "about_hero") {
                AboutAppHero(
                    versionName = uiState.versionName,
                    versionCode = uiState.versionCode,
                    fullVersionText = fullVersionText,
                    onCopyVersion = { onAction(AboutAction.CopyVersion) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 24.dp)
                )
            }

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
                    val trailingIcon = when (uiState.updateState) {
                        is UpdateCheckState.Available -> Icons.AutoMirrored.Filled.OpenInNew
                        is UpdateCheckState.Checking -> Icons.Default.Sync
                        else -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                    }

                    when (val state = uiState.updateState) {
                        is UpdateCheckState.Checking -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_checking_update)
                        }
                        is UpdateCheckState.Available -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_update_available, state.version)
                        }
                        is UpdateCheckState.UpToDate,
                        UpdateCheckState.Idle,
                        UpdateCheckState.Failed -> {
                            title = stringResource(R.string.about_check_update)
                            subtitle = stringResource(R.string.about_check_update_desc)
                        }
                    }

                    SegmentedNavigationItem(
                        title = title,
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
                bottomSpacing = 16.dp,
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
            }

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
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_LICENSE)) }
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
                .size(240.dp)
                .clip(CircleShape)
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(4.dp))

        Surface(
            shape = MaterialTheme.shapes.small,
            color = Color.Transparent,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.about_version_label),
                    onClick = onCopyVersion
                )
        ) {
            Text(
                text = fullVersionText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Preview(name = "About Settings Preview", showBackground = true)
@Composable
private fun AboutSettingsContentPreview() {
    AperireTheme {
        AboutSettingsContent(
            uiState = AboutUiState(),
            fullVersionText = "1.0.0 (1)",
            onAction = {}
        )
    }
}
