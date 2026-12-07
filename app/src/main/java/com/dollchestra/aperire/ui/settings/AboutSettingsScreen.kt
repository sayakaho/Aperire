package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.repository.RemoteRelease
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import java.io.File
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedItemSubtitle
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedItemTitle
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.isDark

// region 1. 常量与契约

private object AboutSettingsDefaults {
    const val TAG = "AboutSettingsScreen"
    const val GITHUB_REPO_HANDLE = "sayakaho/Aperire"
    const val LICENSE_BADGE_LABEL = "Apache-2.0"
    val SUPPORTED_FORMATS = listOf("EPUB", "MOBI", "AZW3", "TXT")

    const val HERO_WATERMARK_INITIAL_DEG = -14f
    const val HERO_WATERMARK_SCROLL_ROTATION_FACTOR = 0.03f
    const val HERO_WATERMARK_SCROLL_PARALLAX_FACTOR = 0.10f
    const val EMBLEM_TAP_ROTATION_STEP_DEG = 72f
    const val GITHUB_WATERMARK_ROTATION_DEG = -14f

    const val HERO_PRESS_SCALE = 0.96f
    const val STRIP_PRESS_SCALE = 0.975f

    val HeroTopPadding = 8.dp
    val HeroBottomSpacing = 18.dp
    val HeroPadding = 20.dp
    val HeroBorderWidth = 0.75.dp
    val HeroWatermarkSize = 188.dp
    val HeroWatermarkOffsetX = 46.dp
    val HeroWatermarkOffsetY = (-36).dp

    val EmblemBoxSize = 72.dp
    val EmblemCornerRadius = 22.dp
    val EmblemFlowerSize = 50.dp

    val UpdateStripCornerRadius = 18.dp
    val UpdateStripHorizontalPadding = 14.dp
    val UpdateStripVerticalPadding = 12.dp
    val UpdateSpinnerSize = 18.dp
    val UpdateSpinnerStrokeWidth = 2.dp

    val GitHubIconSize = 21.dp
    val GitHubWatermarkSize = 78.dp
    val GitHubWatermarkOffsetX = 10.dp
    val GitHubWatermarkOffsetY = 10.dp

    val LeadingBadgeSize = 38.dp
    val LeadingIconSize = 20.dp
    val TrailingSmallIconSize = 16.dp

    val FooterTopPadding = 24.dp
    val FooterBottomPadding = 12.dp
    val FooterEmblemSize = 18.dp
}

sealed interface AboutAction {
    data object CheckForUpdates : AboutAction
    data class SelectUpdateChannel(val channel: UpdateChannel) : AboutAction
    data object StartOrResumeInstall : AboutAction
    data object CancelUpdateDownload : AboutAction
    data object OpenChangelog : AboutAction
    data object RetryChangelog : AboutAction
    data class OpenLegalDocument(val document: LegalDocumentType) : AboutAction
    data object ReportIssue : AboutAction
    data object DismissSheet : AboutAction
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
    var pendingInstallApkPath by remember { mutableStateOf<String?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val queuedPath = pendingInstallApkPath
        pendingInstallApkPath = null
        if (queuedPath != null && context.packageManager.canRequestPackageInstalls()) {
            val apkFile = File(queuedPath)
            if (apkFile.isFile) {
                launchApkInstaller(context, apkFile)
            }
        }
    }

    fun requestInstallApk(apkPath: String) {
        val apkFile = File(apkPath)
        if (!apkFile.isFile) {
            Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
            return
        }
        if (context.packageManager.canRequestPackageInstalls()) {
            launchApkInstaller(context, apkFile)
            return
        }
        pendingInstallApkPath = apkPath
        Toast.makeText(context, R.string.about_update_install_permission_hint, Toast.LENGTH_LONG).show()
        val permissionIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri(),
        )
        if (runCatching { unknownSourcesLauncher.launch(permissionIntent) }.isFailure) {
            pendingInstallApkPath = null
            Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.uiEvents.collect { event ->
                when (event) {
                    is AboutUiEvent.OpenUrl -> openExternalBrowser(context, event.url)
                    is AboutUiEvent.InstallApk -> requestInstallApk(event.apkPath)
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
            dispatchAboutAction(
                action = action,
                context = context,
                viewModel = viewModel,
                versionLabel = versionLabel,
                fullVersionText = fullVersionText,
                onBack = onBack,
                onNavigateToLicenses = onNavigateToLicenses,
                onNavigateToDeveloperOptions = onNavigateToDeveloperOptions,
            )
        }
    )
}

private fun dispatchAboutAction(
    action: AboutAction,
    context: Context,
    viewModel: AboutSettingsViewModel,
    versionLabel: String,
    fullVersionText: String,
    onBack: () -> Unit,
    onNavigateToLicenses: () -> Unit,
    onNavigateToDeveloperOptions: () -> Unit,
) {
    when (action) {
        AboutAction.NavigateBack -> onBack()
        AboutAction.OpenLicenses -> onNavigateToLicenses()
        AboutAction.OpenDeveloperOptions -> onNavigateToDeveloperOptions()
        AboutAction.CheckForUpdates -> viewModel.checkForUpdates()
        is AboutAction.SelectUpdateChannel -> viewModel.selectUpdateChannel(action.channel)
        AboutAction.StartOrResumeInstall -> viewModel.startOrResumeUpdateInstall()
        AboutAction.CancelUpdateDownload -> viewModel.cancelUpdateDownload()
        AboutAction.OpenChangelog -> viewModel.openChangelog(forceRefresh = false)
        AboutAction.RetryChangelog -> viewModel.openChangelog(forceRefresh = true)
        is AboutAction.OpenLegalDocument -> viewModel.openLegalDocument(action.document)
        AboutAction.ReportIssue -> openExternalBrowser(context, viewModel.buildReportIssueUrl())
        AboutAction.DismissSheet -> viewModel.dismissSheet()
        is AboutAction.OpenUrl -> openExternalBrowser(context, action.url)
        AboutAction.CopyVersion -> copyVersionToClipboard(context, versionLabel, fullVersionText)
    }
}

private fun openExternalBrowser(context: Context, url: String) {
    val uri = url.toUri()
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return

    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(intent) }.isFailure) {
        Toast.makeText(context, R.string.about_error_open_browser, Toast.LENGTH_SHORT).show()
    }
}

private fun launchApkInstaller(context: Context, apkFile: File) {
    val apkUri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    }.getOrNull()
    if (apkUri == null) {
        Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(installIntent) }.isFailure) {
        Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
    }
}

private fun copyVersionToClipboard(context: Context, label: String, fullVersionText: String) {
    runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, fullVersionText))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, R.string.about_version_copied, Toast.LENGTH_SHORT).show()
        }
    }.onFailure { e ->
        Log.w(AboutSettingsDefaults.TAG, "Failed to copy version info", e)
    }
}

@Composable
fun AboutSettingsContent(
    uiState: AboutUiState,
    fullVersionText: String,
    onAction: (AboutAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.accentColors
    val listState = rememberLazyListState()

    AperireScaffold(
        title = stringResource(R.string.about_title),
        collapsingTitle = true,
        onBack = { onAction(AboutAction.NavigateBack) },
        modifier = modifier
    ) { contentPadding ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "about_hero", contentType = "about_hero") {
                AboutBrandHeroCard(
                    fullVersionText = fullVersionText,
                    isNightlyBuild = uiState.isNightlyBuild,
                    updateState = uiState.updateState,
                    scrollOffsetPxProvider = {
                        if (listState.firstVisibleItemIndex == 0) {
                            listState.firstVisibleItemScrollOffset.toFloat()
                        } else {
                            0f
                        }
                    },
                    onCopyVersion = { onAction(AboutAction.CopyVersion) },
                    onCheckUpdates = { onAction(AboutAction.CheckForUpdates) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AboutSettingsDefaults.HeroTopPadding,
                            bottom = AboutSettingsDefaults.HeroBottomSpacing
                        )
                )
            }

            item(key = "header_updates", contentType = "section_header") {
                SectionHeader(title = stringResource(R.string.about_section_version))
            }
            segmentedGroup(
                keyPrefix = "about_updates",
                bottomSpacing = AperireListSpacing.SectionGap,
            ) {
                item(key = "update_channel") {
                    AboutUpdateChannelListItem(
                        channel = uiState.updateChannel,
                        isNightlyBuild = uiState.isNightlyBuild,
                        enabled = uiState.updateState !is UpdateCheckState.Downloading,
                        onSelectChannel = { onAction(AboutAction.SelectUpdateChannel(it)) },
                    )
                }
                if (!uiState.isNightlyBuild) {
                    item(key = "nightly_builds") {
                        AboutAccentedListItem(
                            title = stringResource(R.string.about_nightly_builds),
                            subtitle = stringResource(R.string.about_nightly_builds_desc),
                            icon = AperireIcons.SystemUpdate,
                            accent = accents[ExpressiveAccent.Teal],
                            trailingIcon = AperireIcons.OpenInNew,
                            onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_NIGHTLY_RELEASE)) }
                        )
                    }
                }
            }

            item(key = "header_project", contentType = "section_header") {
                SectionHeader(title = stringResource(R.string.about_section_project))
            }
            segmentedGroup(
                keyPrefix = "about_project",
                bottomSpacing = AperireListSpacing.SectionGap,
            ) {
                item(key = "source_code") {
                    AboutGitHubListItem(
                        onClick = { onAction(AboutAction.OpenUrl(AboutSettingsViewModel.GITHUB_REPO)) }
                    )
                }
                item(key = "changelog") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_changelog),
                        subtitle = stringResource(R.string.about_changelog_desc),
                        icon = AperireIcons.NewReleases,
                        accent = accents[ExpressiveAccent.Amber],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenChangelog) }
                    )
                }
                item(key = "report_issue") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_report_issue),
                        subtitle = stringResource(R.string.about_report_issue_desc),
                        icon = AperireIcons.BugReport,
                        accent = accents[ExpressiveAccent.Coral],
                        trailingIcon = AperireIcons.OpenInNew,
                        onClick = { onAction(AboutAction.ReportIssue) }
                    )
                }
            }

            item(key = "header_legal", contentType = "section_header") {
                SectionHeader(title = stringResource(R.string.about_section_legal))
            }
            segmentedGroup(
                keyPrefix = "about_legal",
                bottomSpacing = AperireListSpacing.SectionGap,
            ) {
                item(key = "project_license") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_project_license),
                        subtitle = stringResource(R.string.about_project_license_desc),
                        icon = AperireIcons.Copyright,
                        accent = accents[ExpressiveAccent.Teal],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLegalDocument(LegalDocumentType.ProjectLicense)) }
                    )
                }
                item(key = "privacy_policy") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_privacy_policy),
                        subtitle = stringResource(R.string.about_privacy_policy_desc),
                        icon = AperireIcons.Policy,
                        accent = accents[ExpressiveAccent.Green],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLegalDocument(LegalDocumentType.PrivacyPolicy)) }
                    )
                }
                item(key = "open_source_licenses") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_licenses),
                        subtitle = stringResource(R.string.about_licenses_desc),
                        icon = AperireIcons.Description,
                        accent = accents[ExpressiveAccent.Purple],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenLicenses) }
                    )
                }
            }

            item(key = "header_developer", contentType = "section_header") {
                SectionHeader(title = stringResource(R.string.about_section_developer))
            }
            segmentedGroup(
                keyPrefix = "about_developer",
            ) {
                item(key = "developer_options") {
                    AboutAccentedListItem(
                        title = stringResource(R.string.about_developer_options),
                        subtitle = stringResource(R.string.about_developer_options_desc),
                        icon = AperireIcons.DeveloperMode,
                        accent = accents[ExpressiveAccent.Slate],
                        trailingIcon = AperireIcons.KeyboardArrowRight,
                        onClick = { onAction(AboutAction.OpenDeveloperOptions) }
                    )
                }
            }

            item(key = "about_footer", contentType = "about_footer") {
                AboutFooterSignature(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            top = AboutSettingsDefaults.FooterTopPadding,
                            bottom = AboutSettingsDefaults.FooterBottomPadding
                        )
                )
            }
        }
    }

    when (val sheet = uiState.activeSheet) {
        AboutSheetState.None -> Unit
        AboutSheetState.Update -> {
            AboutUpdateSheet(
                updateState = uiState.updateState,
                onDownloadOrInstall = { onAction(AboutAction.StartOrResumeInstall) },
                onCancelDownload = { onAction(AboutAction.CancelUpdateDownload) },
                onOpenUrl = { onAction(AboutAction.OpenUrl(it)) },
                onDismiss = { onAction(AboutAction.DismissSheet) },
            )
        }
        is AboutSheetState.Changelog -> {
            AboutChangelogSheet(
                state = sheet.state,
                onRetry = { onAction(AboutAction.RetryChangelog) },
                onOpenUrl = { onAction(AboutAction.OpenUrl(it)) },
                onDismiss = { onAction(AboutAction.DismissSheet) },
            )
        }
        is AboutSheetState.LegalDocument -> {
            AboutLegalDocumentSheet(
                document = sheet.document,
                state = sheet.state,
                onOpenUrl = { onAction(AboutAction.OpenUrl(it)) },
                onDismiss = { onAction(AboutAction.DismissSheet) },
            )
        }
    }
}

// endregion

// region 2. 顶部品牌 Hero 与更新状态条

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutBrandHeroCard(
    fullVersionText: String,
    isNightlyBuild: Boolean,
    updateState: UpdateCheckState,
    scrollOffsetPxProvider: () -> Float,
    onCopyVersion: () -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightlyBuild) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]
    val isDark = colorScheme.isDark

    var emblemTapSteps by remember { mutableIntStateOf(0) }
    val emblemSpinState = animateFloatAsState(
        targetValue = emblemTapSteps * AboutSettingsDefaults.EMBLEM_TAP_ROTATION_STEP_DEG,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "about_emblem_tap_spin"
    )

    val topRightMist = lerp(brandPair.container, colorScheme.primaryContainer, 0.45f)
        .copy(alpha = if (isDark) 0.28f else 0.48f)
    val bottomLeftMist = amberPair.container
        .copy(alpha = if (isDark) 0.14f else 0.24f)

    Surface(
        shape = ExpressiveShapes.extraLarge,
        color = colorScheme.surfaceBright,
        border = BorderStroke(
            width = AboutSettingsDefaults.HeroBorderWidth,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f)
        ),
        modifier = modifier
            .aperireDropShadow(
                shape = ExpressiveShapes.extraLarge,
                level = AperireShadowLevel.Subtle
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val topRightOrigin = Offset(size.width * 0.88f, size.height * 0.14f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(topRightMist, Color.Transparent),
                            center = topRightOrigin,
                            radius = size.maxDimension * 0.68f
                        ),
                        radius = size.maxDimension * 0.68f,
                        center = topRightOrigin
                    )
                    val bottomLeftOrigin = Offset(size.width * 0.12f, size.height * 0.90f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(bottomLeftMist, Color.Transparent),
                            center = bottomLeftOrigin,
                            radius = size.maxDimension * 0.50f
                        ),
                        radius = size.maxDimension * 0.50f,
                        center = bottomLeftOrigin
                    )
                }
        ) {
            Box(modifier = Modifier.matchParentSize()) {
                Image(
                    painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(
                        colorScheme.primary.copy(alpha = if (isDark) 0.065f else 0.05f)
                    ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(
                            x = AboutSettingsDefaults.HeroWatermarkOffsetX,
                            y = AboutSettingsDefaults.HeroWatermarkOffsetY
                        )
                        .requiredSize(AboutSettingsDefaults.HeroWatermarkSize)
                        .graphicsLayer {
                            val scrollPx = scrollOffsetPxProvider().coerceAtLeast(0f)
                            rotationZ = AboutSettingsDefaults.HERO_WATERMARK_INITIAL_DEG +
                                scrollPx * AboutSettingsDefaults.HERO_WATERMARK_SCROLL_ROTATION_FACTOR
                            translationY = -scrollPx * AboutSettingsDefaults.HERO_WATERMARK_SCROLL_PARALLAX_FACTOR
                        }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AboutSettingsDefaults.HeroPadding)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val emblemShape = RoundedCornerShape(AboutSettingsDefaults.EmblemCornerRadius)
                    val emblemContainer = lerp(colorScheme.surfaceContainerLow, brandPair.container, if (isDark) 0.24f else 0.34f)
                    Surface(
                        shape = emblemShape,
                        color = emblemContainer,
                        border = BorderStroke(
                            width = AboutSettingsDefaults.HeroBorderWidth,
                            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.32f else 0.24f)
                        ),
                        modifier = Modifier
                            .size(AboutSettingsDefaults.EmblemBoxSize)
                            .clip(emblemShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                onClick = {
                                    haptics.click()
                                    emblemTapSteps++
                                }
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AperireBrandFlowerEmblem(
                                isDark = isDark,
                                isNightly = isNightlyBuild,
                                modifier = Modifier
                                    .size(AboutSettingsDefaults.EmblemFlowerSize)
                                    .graphicsLayer { rotationZ = emblemSpinState.value }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.about_app_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        AboutVersionCopyPill(
                            fullVersionText = fullVersionText,
                            onCopyVersion = onCopyVersion
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AboutSettingsDefaults.SUPPORTED_FORMATS.forEach { format ->
                        AboutMetaChip(label = format)
                    }
                    AboutMetaChip(
                        label = AboutSettingsDefaults.LICENSE_BADGE_LABEL,
                        emphasized = true
                    )
                    if (isNightlyBuild) {
                        AboutMetaChip(
                            label = stringResource(R.string.about_update_channel_nightly),
                            emphasized = true
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                AboutUpdateActionStrip(
                    updateState = updateState,
                    onClick = onCheckUpdates,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun AboutVersionCopyPill(
    fullVersionText: String,
    onCopyVersion: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) AboutSettingsDefaults.HERO_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "about_version_pill_scale"
    )

    Surface(
        shape = PillShape,
        color = colorScheme.secondaryContainer.copy(alpha = if (colorScheme.isDark) 0.65f else 0.78f),
        contentColor = colorScheme.onSecondaryContainer,
        modifier = modifier
            .graphicsLayer {
                scaleX = scaleState.value
                scaleY = scaleState.value
            }
            .clip(PillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = stringResource(R.string.about_version_label),
                onClick = {
                    haptics.confirm()
                    onCopyVersion()
                }
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = fullVersionText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = AperireIcons.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun AboutUpdateActionStrip(
    updateState: UpdateCheckState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val greenAccent = MaterialTheme.accentColors[ExpressiveAccent.Green]
    val isChecking = updateState is UpdateCheckState.Checking
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed && !isChecking) AboutSettingsDefaults.STRIP_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "about_update_strip_scale"
    )

    val (targetContainer, targetContent) = resolveUpdateStripColors(
        updateState = updateState,
        colorScheme = colorScheme,
        greenAccent = greenAccent
    )
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "about_update_container"
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "about_update_content"
    )

    val context = LocalContext.current
    val subtitle = when (updateState) {
        is UpdateCheckState.Checking -> stringResource(R.string.about_checking_update)
        is UpdateCheckState.Available -> stringResource(
            R.string.about_update_available,
            updateState.release.displayVersion,
        )
        is UpdateCheckState.Downloading -> {
            if (updateState.totalBytes > 0L) {
                stringResource(
                    R.string.about_update_downloading_progress,
                    Formatter.formatShortFileSize(context, updateState.downloadedBytes),
                    Formatter.formatShortFileSize(context, updateState.totalBytes),
                )
            } else {
                stringResource(R.string.about_update_downloading)
            }
        }
        is UpdateCheckState.ReadyToInstall -> stringResource(
            R.string.about_update_ready_install,
            updateState.release.displayVersion,
        )
        is UpdateCheckState.UpToDate -> stringResource(R.string.about_check_update_latest)
        UpdateCheckState.Idle,
        UpdateCheckState.Failed -> stringResource(R.string.about_check_update_desc)
    }

    val shape = RoundedCornerShape(AboutSettingsDefaults.UpdateStripCornerRadius)
    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScaleState.value
                scaleY = pressScaleState.value
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                enabled = !isChecking,
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onClick()
                }
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = AboutSettingsDefaults.UpdateStripHorizontalPadding,
                    vertical = AboutSettingsDefaults.UpdateStripVerticalPadding
                )
        ) {
            AboutUpdateLeadingIcon(updateState = updateState)

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.about_check_update),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isChecking) {
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.72f),
                    modifier = Modifier.size(AboutSettingsDefaults.TrailingSmallIconSize)
                )
            }
        }
    }
}

private fun resolveUpdateStripColors(
    updateState: UpdateCheckState,
    colorScheme: ColorScheme,
    greenAccent: ExpressiveAccentPair,
): Pair<Color, Color> = when (updateState) {
    is UpdateCheckState.Available,
    is UpdateCheckState.Downloading,
    is UpdateCheckState.ReadyToInstall -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
    is UpdateCheckState.UpToDate -> {
        val alpha = if (colorScheme.isDark) 0.55f else 0.72f
        greenAccent.container.copy(alpha = alpha) to greenAccent.onContainer
    }
    else -> {
        val alpha = if (colorScheme.isDark) 0.78f else 0.85f
        colorScheme.surfaceContainerHigh.copy(alpha = alpha) to colorScheme.onSurface
    }
}

@Composable
private fun AboutUpdateLeadingIcon(updateState: UpdateCheckState) {
    val colorScheme = MaterialTheme.colorScheme
    AnimatedContent(
        targetState = updateState,
        transitionSpec = {
            (fadeIn() + scaleIn(initialScale = 0.82f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.82f))
        },
        contentKey = { it::class },
        label = "about_update_leading_icon"
    ) { state ->
        when (state) {
            is UpdateCheckState.Checking,
            is UpdateCheckState.Downloading -> {
                CircularProgressIndicator(
                    strokeWidth = AboutSettingsDefaults.UpdateSpinnerStrokeWidth,
                    strokeCap = StrokeCap.Round,
                    color = colorScheme.primary,
                    modifier = Modifier.size(AboutSettingsDefaults.UpdateSpinnerSize)
                )
            }
            is UpdateCheckState.Available -> {
                Icon(
                    imageVector = AperireIcons.NewReleases,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize)
                )
            }
            is UpdateCheckState.ReadyToInstall -> {
                Icon(
                    imageVector = AperireIcons.InstallMobile,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize)
                )
            }
            is UpdateCheckState.UpToDate -> {
                Icon(
                    imageVector = AperireIcons.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize)
                )
            }
            UpdateCheckState.Idle,
            UpdateCheckState.Failed -> {
                Icon(
                    imageVector = AperireIcons.SystemUpdate,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize)
                )
            }
        }
    }
}

// endregion

// region 3. 社区分段列表与语义条目

@Composable
private fun AboutUpdateChannelListItem(
    channel: UpdateChannel,
    isNightlyBuild: Boolean,
    enabled: Boolean,
    onSelectChannel: (UpdateChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = MaterialTheme.accentColors
    val accent = accents[if (isNightlyBuild) ExpressiveAccent.Teal else ExpressiveAccent.Blue]
    val subtitleRes = when (channel) {
        UpdateChannel.STABLE -> R.string.about_update_channel_stable_desc
        UpdateChannel.PREVIEW -> R.string.about_update_channel_preview_desc
        UpdateChannel.NIGHTLY -> R.string.about_update_channel_nightly_desc
    }

    ExpressiveSegmentedListItem(
        modifier = modifier,
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = accent.container,
                contentColor = accent.onContainer,
                modifier = Modifier.size(AboutSettingsDefaults.LeadingBadgeSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AperireIcons.NewReleases,
                        contentDescription = null,
                        modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize)
                    )
                }
            }
        },
        content = {
            SegmentedItemTitle(
                text = stringResource(R.string.about_update_channel),
                enabled = true
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SegmentedItemSubtitle(
                    text = stringResource(subtitleRes),
                    enabled = true
                )
                if (isNightlyBuild) {
                    AboutMetaChip(
                        label = stringResource(R.string.about_update_channel_nightly),
                        emphasized = true,
                    )
                } else {
                    ButtonGroup(
                        items = UpdateChannel.selectableChannels,
                        selectedItem = channel,
                        onItemSelected = onSelectChannel,
                        variant = ButtonGroupVariant.Connected,
                        enabled = enabled,
                        itemLabel = { item ->
                            stringResource(
                                when (item) {
                                    UpdateChannel.STABLE -> R.string.about_update_channel_stable
                                    UpdateChannel.PREVIEW -> R.string.about_update_channel_preview
                                    UpdateChannel.NIGHTLY -> R.string.about_update_channel_nightly
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    )
}

@Composable
private fun AboutGitHubListItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark

    ExpressiveSegmentedListItem(
        onClick = onClick,
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = colorScheme.inverseSurface,
                contentColor = colorScheme.inverseOnSurface,
                modifier = Modifier.size(AboutSettingsDefaults.LeadingBadgeSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_github),
                        contentDescription = null,
                        modifier = Modifier.size(AboutSettingsDefaults.GitHubIconSize)
                    )
                }
            }
        },
        content = {
            SegmentedItemTitle(
                text = stringResource(R.string.about_source_code),
                enabled = true
            )
        },
        supportingContent = {
            SegmentedItemSubtitle(
                text = AboutSettingsDefaults.GITHUB_REPO_HANDLE,
                enabled = true
            )
        },
        trailingContent = {
            Box(contentAlignment = Alignment.Center) {
                // 零布局占位绘制：由外层 SegmentedListItem 的实时按压圆角自动裁剪，不撑高条目高度
                Box(
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(0, 0) {
                                placeable.placeRelative(
                                    x = -placeable.width / 2,
                                    y = -placeable.height / 2
                                )
                            }
                        }
                        .wrapContentSize(unbounded = true)
                        .offset(
                            x = AboutSettingsDefaults.GitHubWatermarkOffsetX,
                            y = AboutSettingsDefaults.GitHubWatermarkOffsetY
                        )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_github),
                        contentDescription = null,
                        tint = colorScheme.onSurface.copy(alpha = if (isDark) 0.06f else 0.045f),
                        modifier = Modifier
                            .requiredSize(AboutSettingsDefaults.GitHubWatermarkSize)
                            .graphicsLayer { rotationZ = AboutSettingsDefaults.GITHUB_WATERMARK_ROTATION_DEG }
                    )
                }
                Icon(
                    imageVector = AperireIcons.OpenInNew,
                    contentDescription = null,
                    tint = colorScheme.outline
                )
            }
        },
        modifier = modifier
    )
}

@Composable
private fun AboutAccentedListItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: ExpressiveAccentPair,
    trailingIcon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpressiveSegmentedListItem(
        onClick = onClick,
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = accent.container,
                contentColor = accent.onContainer,
                modifier = Modifier.size(AboutSettingsDefaults.LeadingBadgeSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(AboutSettingsDefaults.LeadingIconSize)
                    )
                }
            }
        },
        content = { SegmentedItemTitle(text = title, enabled = true) },
        supportingContent = { SegmentedItemSubtitle(text = subtitle, enabled = true) },
        trailingContent = {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline
            )
        },
        modifier = modifier
    )
}

@Composable
private fun AboutFooterSignature(modifier: Modifier = Modifier) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colorScheme.primary.copy(alpha = 0.55f)),
            modifier = Modifier.size(AboutSettingsDefaults.FooterEmblemSize)
        )
        Text(
            text = stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

// endregion

// region 4. 品牌花朵徽章、元数据标签与预览

@Composable
private fun AboutMetaChip(
    label: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (emphasized) {
        colorScheme.tertiaryContainer.copy(alpha = if (colorScheme.isDark) 0.55f else 0.72f)
    } else {
        colorScheme.surfaceContainerHigh.copy(alpha = if (colorScheme.isDark) 0.72f else 0.8f)
    }
    val contentColor = if (emphasized) {
        colorScheme.onTertiaryContainer
    } else {
        colorScheme.onSurfaceVariant
    }

    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun AperireBrandFlowerEmblem(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    isNightly: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightly) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]

    val petalTint = if (isDark) {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.42f).copy(alpha = 0.94f)
    } else {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.65f).copy(alpha = 0.96f)
    }
    val stamenTint = if (isDark) {
        lerp(amberPair.onContainer, amberPair.container, 0.25f)
    } else {
        lerp(amberPair.onContainer, brandPair.container, 0.28f)
    }
    val inkTint = if (isDark) {
        lerp(brandPair.onContainer, colorScheme.primary, 0.35f).copy(alpha = 0.88f)
    } else {
        lerp(brandPair.onContainer, colorScheme.primary, 0.35f).copy(alpha = 0.90f)
    }

    Box(modifier = modifier) {
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_petals),
            contentDescription = null,
            colorFilter = ColorFilter.tint(petalTint),
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_stamen),
            contentDescription = null,
            colorFilter = ColorFilter.tint(stamenTint),
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_ink),
            contentDescription = null,
            colorFilter = ColorFilter.tint(inkTint),
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Preview(name = "About Settings - Light", showBackground = true)
@Composable
private fun AboutSettingsContentPreview() {
    AperireTheme {
        AboutSettingsContent(
            uiState = AboutUiState(),
            fullVersionText = "Version 0.1.0 (1)",
            onAction = {}
        )
    }
}

@Preview(name = "About Settings - Update Available", showBackground = true)
@Composable
private fun AboutSettingsUpdateAvailablePreview() {
    AperireTheme {
        AboutSettingsContent(
            uiState = AboutUiState(
                updateState = UpdateCheckState.Available(
                    release = RemoteRelease(
                        tagName = "v0.2.0",
                        name = "Aperire 0.2.0",
                        body = "## Highlights\n- In-app update installer\n- Native changelog sheet",
                        publishedAt = "2026-12-05T00:00:00Z",
                        htmlUrl = AboutSettingsViewModel.GITHUB_RELEASES,
                    )
                )
            ),
            fullVersionText = "Version 0.1.0 (1)",
            onAction = {}
        )
    }
}

@Preview(
    name = "About Settings - Dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun AboutSettingsDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AboutSettingsContent(
            uiState = AboutUiState(updateState = UpdateCheckState.UpToDate),
            fullVersionText = "Version 0.1.0 (1)",
            onAction = {}
        )
    }
}

// endregion
