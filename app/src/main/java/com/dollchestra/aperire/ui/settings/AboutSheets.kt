package com.dollchestra.aperire.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.repository.RemoteRelease
import com.dollchestra.aperire.domain.system.VersionMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors

// region 1. 常量与应用内更新抽屉

private object AboutSheetDefaults {
    const val UPDATE_SHEET_HEIGHT_FRACTION = 0.84f
    const val DOCUMENT_SHEET_HEIGHT_FRACTION = 0.90f
    const val ISO_DATE_LENGTH = 10

    val HorizontalPadding = 20.dp
    val BottomPadding = 20.dp
    val ReleaseCardShape = RoundedCornerShape(20.dp)
    val NotesCardShape = RoundedCornerShape(18.dp)
    val ButtonIconSize = 18.dp
    val LoadingSpinnerSize = 32.dp
    val LoadingSpinnerStroke = 3.dp
}

@Composable
internal fun AboutUpdateSheet(
    updateState: UpdateCheckState,
    onDownloadOrInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val release = updateState.releaseOrNull() ?: return
    val isDownloading = updateState is UpdateCheckState.Downloading
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        dismissible = !isDownloading,
        maxHeightFraction = AboutSheetDefaults.UPDATE_SHEET_HEIGHT_FRACTION,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AboutSheetDefaults.HorizontalPadding)
                .padding(bottom = AboutSheetDefaults.BottomPadding)
        ) {
            AboutSheetHeader(
                title = stringResource(R.string.about_update_sheet_title),
                externalUrl = release.htmlUrl,
                showClose = !isDownloading,
                onOpenUrl = onOpenUrl,
                onDismiss = onDismiss,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = PillShape,
                    color = colorScheme.primaryContainer,
                    contentColor = colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = release.displayVersion,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                formatReleaseDate(release.publishedAt)?.let { dateText ->
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }

                release.apkAsset?.takeIf { it.sizeBytes > 0L }?.let { asset ->
                    Text(
                        text = Formatter.formatShortFileSize(context, asset.sizeBytes),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Surface(
                shape = AboutSheetDefaults.NotesCardShape,
                color = colorScheme.surfaceBright,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 120.dp, max = 380.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    val displayNotes = remember(release.body) { formatReleaseNotesForApp(release.body) }
                    if (displayNotes.isBlank()) {
                        Text(
                            text = stringResource(R.string.about_update_no_notes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    } else {
                        AboutMarkdownContent(
                            markdown = displayNotes,
                            onOpenUrl = onOpenUrl,
                        )
                    }
                }
            }

            if (updateState is UpdateCheckState.Downloading) {
                Spacer(modifier = Modifier.height(14.dp))
                AboutUpdateDownloadProgress(
                    downloadedBytes = updateState.downloadedBytes,
                    totalBytes = updateState.totalBytes,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            AboutUpdateSheetActions(
                updateState = updateState,
                release = release,
                onDownloadOrInstall = onDownloadOrInstall,
                onCancelDownload = onCancelDownload,
                onOpenUrl = onOpenUrl,
            )
        }
    }
}

@Composable
private fun AboutUpdateDownloadProgress(
    downloadedBytes: Long,
    totalBytes: Long,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val hasTotal = totalBytes > 0L
    val progressLabel = if (hasTotal) {
        stringResource(
            R.string.about_update_downloading_progress,
            Formatter.formatShortFileSize(context, downloadedBytes),
            Formatter.formatShortFileSize(context, totalBytes),
        )
    } else {
        stringResource(R.string.about_update_downloading)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = progressLabel,
            style = MaterialTheme.typography.labelMedium,
            color = colorScheme.onSurfaceVariant,
        )
        if (hasTotal) {
            val fraction = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                strokeCap = StrokeCap.Round,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(
                strokeCap = StrokeCap.Round,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AboutUpdateSheetActions(
    updateState: UpdateCheckState,
    release: RemoteRelease,
    onDownloadOrInstall: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    when (updateState) {
        is UpdateCheckState.Downloading -> {
            OutlinedButton(
                onClick = onCancelDownload,
                shape = PillShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.about_update_cancel))
            }
        }
        is UpdateCheckState.ReadyToInstall -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(
                    onClick = { onOpenUrl(release.htmlUrl) },
                    shape = PillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.about_update_open_release),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onDownloadOrInstall,
                    shape = PillShape,
                    modifier = Modifier.weight(1.25f),
                ) {
                    Icon(
                        imageVector = AperireIcons.InstallMobile,
                        contentDescription = null,
                        modifier = Modifier.size(AboutSheetDefaults.ButtonIconSize),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.about_update_install_now),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        else -> {
            val hasApk = release.apkAsset != null
            if (hasApk) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = { onOpenUrl(release.htmlUrl) },
                        shape = PillShape,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.about_update_open_release),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onDownloadOrInstall,
                        shape = PillShape,
                        modifier = Modifier.weight(1.25f),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Download,
                            contentDescription = null,
                            modifier = Modifier.size(AboutSheetDefaults.ButtonIconSize),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.about_update_download_install),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Button(
                    onClick = { onOpenUrl(release.htmlUrl) },
                    shape = PillShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = AperireIcons.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(AboutSheetDefaults.ButtonIconSize),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.about_update_open_release))
                }
            }
        }
    }
}

// endregion

// region 2. 更新日志与离线文档抽屉

@Composable
internal fun AboutChangelogSheet(
    state: ChangelogUiState,
    onRetry: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = AboutSheetDefaults.DOCUMENT_SHEET_HEIGHT_FRACTION,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AboutSheetHeader(
                title = stringResource(R.string.about_changelog),
                externalUrl = AboutSettingsViewModel.GITHUB_RELEASES,
                showClose = true,
                onOpenUrl = onOpenUrl,
                onDismiss = onDismiss,
                modifier = Modifier.padding(horizontal = AboutSheetDefaults.HorizontalPadding),
            )

            Spacer(modifier = Modifier.height(8.dp))

            when (state) {
                ChangelogUiState.Loading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = AboutSheetDefaults.LoadingSpinnerStroke,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(AboutSheetDefaults.LoadingSpinnerSize),
                        )
                        Text(
                            text = stringResource(R.string.about_changelog_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ChangelogUiState.Error -> {
                    ExpressiveEmptyState(
                        icon = AperireIcons.NewReleases,
                        title = stringResource(R.string.about_changelog_error),
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { onOpenUrl(AboutSettingsViewModel.GITHUB_RELEASES) },
                                    shape = PillShape,
                                ) {
                                    Text(text = stringResource(R.string.about_update_open_release))
                                }
                                Button(
                                    onClick = onRetry,
                                    shape = PillShape,
                                ) {
                                    Text(text = stringResource(R.string.about_action_retry))
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AboutSheetDefaults.HorizontalPadding, vertical = 24.dp),
                    )
                }
                is ChangelogUiState.Loaded -> {
                    if (state.releases.isEmpty()) {
                        ExpressiveEmptyState(
                            icon = AperireIcons.NewReleases,
                            title = stringResource(R.string.about_changelog_empty),
                            action = {
                                OutlinedButton(
                                    onClick = { onOpenUrl(AboutSettingsViewModel.GITHUB_RELEASES) },
                                    shape = PillShape,
                                ) {
                                    Text(text = stringResource(R.string.about_update_open_release))
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AboutSheetDefaults.HorizontalPadding, vertical = 24.dp),
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = AboutSheetDefaults.HorizontalPadding,
                                end = AboutSheetDefaults.HorizontalPadding,
                                top = 4.dp,
                                bottom = AboutSheetDefaults.BottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(
                                items = state.releases,
                                key = { it.tagName },
                            ) { release ->
                                AboutChangelogReleaseCard(
                                    release = release,
                                    onOpenUrl = onOpenUrl,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutChangelogReleaseCard(
    release: RemoteRelease,
    onOpenUrl: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val amberAccent = MaterialTheme.accentColors[ExpressiveAccent.Amber]

    Surface(
        shape = AboutSheetDefaults.ReleaseCardShape,
        color = colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    val isNightly = VersionMath.isNightlyTag(release.tagName)
                    Surface(
                        shape = PillShape,
                        color = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = release.displayVersion,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    if (isNightly || release.isPrerelease) {
                        val badgeAccent = if (isNightly) {
                            MaterialTheme.accentColors[ExpressiveAccent.Teal]
                        } else {
                            amberAccent
                        }
                        Surface(
                            shape = PillShape,
                            color = badgeAccent.container,
                            contentColor = badgeAccent.onContainer,
                        ) {
                            Text(
                                text = stringResource(
                                    if (isNightly) R.string.about_changelog_nightly else R.string.about_changelog_prerelease
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    formatReleaseDate(release.publishedAt)?.let { dateText ->
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                IconButton(
                    onClick = { onOpenUrl(release.htmlUrl) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.OpenInNew,
                        contentDescription = stringResource(R.string.about_update_open_release),
                        tint = colorScheme.outline,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (release.name.isNotBlank() && !release.name.equals(release.tagName, ignoreCase = true)) {
                Text(
                    text = release.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                )
            }

            val displayNotes = remember(release.body) { formatReleaseNotesForApp(release.body) }
            if (displayNotes.isBlank()) {
                Text(
                    text = stringResource(R.string.about_update_no_notes),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            } else {
                AboutMarkdownContent(
                    markdown = displayNotes,
                    onOpenUrl = onOpenUrl,
                )
            }
        }
    }
}

@Composable
internal fun AboutLegalDocumentSheet(
    document: LegalDocumentType,
    state: LegalDocumentUiState,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = AboutSheetDefaults.DOCUMENT_SHEET_HEIGHT_FRACTION,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AboutSheetHeader(
                title = stringResource(document.titleRes),
                externalUrl = document.fallbackUrl,
                showClose = true,
                onOpenUrl = onOpenUrl,
                onDismiss = onDismiss,
                modifier = Modifier.padding(horizontal = AboutSheetDefaults.HorizontalPadding),
            )

            Spacer(modifier = Modifier.height(8.dp))

            when (state) {
                LegalDocumentUiState.Loading -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = AboutSheetDefaults.LoadingSpinnerStroke,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(AboutSheetDefaults.LoadingSpinnerSize),
                        )
                    }
                }
                LegalDocumentUiState.Error -> {
                    ExpressiveEmptyState(
                        icon = AperireIcons.Description,
                        title = stringResource(R.string.about_document_error),
                        action = {
                            Button(
                                onClick = { onOpenUrl(document.fallbackUrl) },
                                shape = PillShape,
                            ) {
                                Text(text = stringResource(R.string.about_update_open_release))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AboutSheetDefaults.HorizontalPadding, vertical = 24.dp),
                    )
                }
                is LegalDocumentUiState.Loaded -> {
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    start = AboutSheetDefaults.HorizontalPadding,
                                    end = AboutSheetDefaults.HorizontalPadding,
                                    top = 4.dp,
                                    bottom = AboutSheetDefaults.BottomPadding,
                                ),
                        ) {
                            if (document.isMarkdown) {
                                AboutMarkdownContent(
                                    markdown = state.content,
                                    onOpenUrl = onOpenUrl,
                                )
                            } else {
                                Text(
                                    text = state.content,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 19.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSheetHeader(
    title: String,
    externalUrl: String,
    showClose: Boolean,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onOpenUrl(externalUrl) }) {
            Icon(
                imageVector = AperireIcons.OpenInNew,
                contentDescription = stringResource(R.string.about_update_open_release),
                tint = colorScheme.onSurfaceVariant,
            )
        }
        if (showClose) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = AperireIcons.Close,
                    contentDescription = stringResource(R.string.about_action_close),
                    tint = colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// endregion

// region 3. 轻量 Markdown 渲染与工具函数

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Bullet(val indentLevel: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

@Composable
private fun AboutMarkdownContent(
    markdown: String,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseSimpleMarkdownBlocks(markdown) }
    val colorScheme = MaterialTheme.colorScheme
    val codeBg = colorScheme.surfaceContainerHighest
    val linkColor = colorScheme.primary

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium
                        2 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.labelLarge
                    }
                    Text(
                        text = buildMarkdownInlineText(block.text, codeBg, linkColor, onOpenUrl),
                        style = style,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.padding(top = if (block.level <= 2) 6.dp else 2.dp),
                    )
                }
                is MarkdownBlock.Bullet -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = colorScheme.primary.copy(alpha = 0.72f),
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .size(5.dp),
                        ) {}
                        Text(
                            text = buildMarkdownInlineText(block.text, codeBg, linkColor, onOpenUrl),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildMarkdownInlineText(block.text, codeBg, linkColor, onOpenUrl),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}

// Must stay in sync with FOOTER_MARKER in .github/workflows/release.yml
private const val RELEASE_FOOTER_MARKER = "<!-- aperire-release-footer -->"
private val HTML_COMMENT_LINE_REGEX = Regex("^<!--.*-->$")
private val HEADING_REGEX = Regex("^(#{1,3})\\s+(.+)$")
private val BULLET_REGEX = Regex("^(\\s*)[-*+]\\s+(.+)$")
private val INLINE_TOKEN_REGEX = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)|\*\*([^*]+)\*\*|`([^`]+)`|\*([^*]+)\*""")

internal fun formatReleaseNotesForApp(markdown: String): String {
    val footerIndex = markdown.indexOf(RELEASE_FOOTER_MARKER)
    val trimmed = if (footerIndex >= 0) markdown.substring(0, footerIndex) else markdown
    return trimmed
        .lineSequence()
        .filterNot { HTML_COMMENT_LINE_REGEX.matches(it.trim()) }
        .joinToString("\n")
        .trim()
}

private fun parseSimpleMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraphBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraphBuffer.joinToString(" ")))
            paragraphBuffer.clear()
        }
    }

    markdown.lineSequence().forEach { rawLine ->
        val trimmed = rawLine.trim()
        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        val bulletMatch = BULLET_REGEX.matchEntire(rawLine)
        when {
            trimmed.isEmpty() -> flushParagraph()
            HTML_COMMENT_LINE_REGEX.matches(trimmed) -> flushParagraph()
            trimmed == "---" || trimmed == "***" -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Divider)
            }
            headingMatch != null -> {
                flushParagraph()
                blocks.add(
                    MarkdownBlock.Heading(
                        level = headingMatch.groupValues[1].length,
                        text = headingMatch.groupValues[2].trim(),
                    )
                )
            }
            bulletMatch != null -> {
                flushParagraph()
                val indentSpaces = bulletMatch.groupValues[1].length
                blocks.add(
                    MarkdownBlock.Bullet(
                        indentLevel = (indentSpaces / 2).coerceAtMost(2),
                        text = bulletMatch.groupValues[2].trim(),
                    )
                )
            }
            else -> paragraphBuffer.add(trimmed)
        }
    }
    flushParagraph()
    return blocks
}

private fun buildMarkdownInlineText(
    text: String,
    codeBackground: androidx.compose.ui.graphics.Color,
    linkColor: androidx.compose.ui.graphics.Color,
    onOpenUrl: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    INLINE_TOKEN_REGEX.findAll(text).forEach { match ->
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val linkLabel = match.groupValues[1]
        val linkUrl = match.groupValues[2]
        val boldText = match.groupValues[3]
        val codeText = match.groupValues[4]
        val italicText = match.groupValues[5]

        when {
            linkLabel.isNotEmpty() && linkUrl.isNotEmpty() -> {
                val start = length
                append(linkLabel)
                addLink(
                    clickable = LinkAnnotation.Clickable(
                        tag = "url",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                            )
                        ),
                        linkInteractionListener = { onOpenUrl(linkUrl) },
                    ),
                    start = start,
                    end = length,
                )
            }
            boldText.isNotEmpty() -> {
                val start = length
                append(boldText)
                addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
            }
            codeText.isNotEmpty() -> {
                val start = length
                append(codeText)
                addStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                        fontSize = 12.sp,
                    ),
                    start,
                    length,
                )
            }
            italicText.isNotEmpty() -> {
                val start = length
                append(italicText)
                addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

private fun formatReleaseDate(isoTimestamp: String): String? =
    isoTimestamp.trim().takeIf { it.length >= AboutSheetDefaults.ISO_DATE_LENGTH }
        ?.substring(0, AboutSheetDefaults.ISO_DATE_LENGTH)

internal fun UpdateCheckState.releaseOrNull(): RemoteRelease? = when (this) {
    is UpdateCheckState.Available -> release
    is UpdateCheckState.Downloading -> release
    is UpdateCheckState.ReadyToInstall -> release
    UpdateCheckState.Idle,
    UpdateCheckState.Checking,
    UpdateCheckState.UpToDate,
    UpdateCheckState.Failed -> null
}

// endregion
