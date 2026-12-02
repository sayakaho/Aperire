package com.dollchestra.aperire.ui.components.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.domain.book.decodePercentUtf8

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DirectoryListSection(
    directories: List<String>,
    isExcluded: Boolean,
    emptyHint: String,
    addBtnLabel: String,
    onAddClick: () -> Unit,
    onRemoveClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    persistedUris: Set<String> = emptySet()
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        if (directories.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = defaultSegmentedContainerColor(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = directories,
                    key = { it }
                ) { path ->
                    val isRevoked = !isExcluded && path !in persistedUris
                    ExpressiveSegmentedListItem(
                        onClick = if (isRevoked) onAddClick else null,
                        leadingContent = {
                            Surface(
                                shape = CircleShape,
                                color = if (isExcluded || isRevoked) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isExcluded || isRevoked) Icons.Default.FolderOff else Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = if (isExcluded || isRevoked) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        content = {
                            Text(
                                text = formatDisplayPath(path),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingContent = if (isRevoked) {
                            {
                                Text(
                                    text = stringResource(R.string.book_management_dir_permission_revoked),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        } else null,
                        trailingContent = {
                            IconButton(onClick = { onRemoveClick(path) }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.book_management_remove_dir),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onAddClick,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = addBtnLabel)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudDirectoryListSection(
    directories: List<CloudScanDirectory>,
    isWebDavConfigured: Boolean,
    isGoogleConfigured: Boolean,
    onAddWebDavClick: () -> Unit,
    onAddGoogleDriveClick: () -> Unit,
    onRemoveClick: (String) -> Unit,
    onConfigureCloudAccounts: () -> Unit,
    modifier: Modifier = Modifier,
    isOneDriveConfigured: Boolean = false,
    onAddOneDriveClick: () -> Unit = {},
    isS3Configured: Boolean = false,
    onAddS3Click: () -> Unit = {},
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        if (directories.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = defaultSegmentedContainerColor(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.cloud_import_dirs_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = directories,
                    key = { it.id }
                ) { dir ->
                    CloudDirectoryRow(
                        dir = dir,
                        isConfigured = when (dir.serviceType) {
                            CloudServiceType.WebDAV -> isWebDavConfigured
                            CloudServiceType.S3 -> isS3Configured
                            CloudServiceType.GoogleDrive -> isGoogleConfigured
                            CloudServiceType.OneDrive -> isOneDriveConfigured
                        },
                        onRemoveClick = { onRemoveClick(dir.id) },
                        onConfigureCloudAccounts = onConfigureCloudAccounts
                    )
                }
            }
        }

        CloudDirectoryAddActions(
            isWebDavConfigured = isWebDavConfigured,
            isS3Configured = isS3Configured,
            isGoogleConfigured = isGoogleConfigured,
            isOneDriveConfigured = isOneDriveConfigured,
            onAddWebDavClick = onAddWebDavClick,
            onAddS3Click = onAddS3Click,
            onAddGoogleDriveClick = onAddGoogleDriveClick,
            onAddOneDriveClick = onAddOneDriveClick,
            onConfigureCloudAccounts = onConfigureCloudAccounts
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CloudDirectoryRow(
    dir: CloudScanDirectory,
    isConfigured: Boolean,
    onRemoveClick: () -> Unit,
    onConfigureCloudAccounts: () -> Unit,
) {
    val serviceLabel = when (dir.serviceType) {
        CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_source_webdav)
        CloudServiceType.S3 -> stringResource(R.string.cloud_import_source_s3)
        CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_source_google_drive)
        CloudServiceType.OneDrive -> stringResource(R.string.cloud_import_source_onedrive)
    }
    ExpressiveSegmentedListItem(
        onClick = if (!isConfigured) onConfigureCloudAccounts else null,
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = if (isConfigured) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    when (dir.serviceType) {
                        CloudServiceType.OneDrive -> Icon(
                            painter = painterResource(R.drawable.ic_onedrive),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(20.dp)
                        )
                        CloudServiceType.GoogleDrive -> Icon(
                            painter = painterResource(R.drawable.ic_google_drive),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(20.dp)
                        )
                        CloudServiceType.S3 -> Icon(
                            painter = painterResource(R.drawable.ic_s3),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(20.dp)
                        )
                        CloudServiceType.WebDAV -> Icon(
                            imageVector = Icons.Rounded.Cloud,
                            contentDescription = null,
                            tint = if (isConfigured) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        },
        content = {
            Text(
                text = dir.displayPath,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = if (isConfigured) {
                    serviceLabel
                } else {
                    stringResource(R.string.cloud_import_account_not_connected, serviceLabel)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isConfigured) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                }
            )
        },
        trailingContent = {
            IconButton(onClick = onRemoveClick) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.book_management_remove_dir),
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CloudDirectoryAddActions(
    isWebDavConfigured: Boolean,
    isS3Configured: Boolean,
    isGoogleConfigured: Boolean,
    isOneDriveConfigured: Boolean,
    onAddWebDavClick: () -> Unit,
    onAddS3Click: () -> Unit,
    onAddGoogleDriveClick: () -> Unit,
    onAddOneDriveClick: () -> Unit,
    onConfigureCloudAccounts: () -> Unit,
) {
    val addButtons = buildList<Pair<Int, () -> Unit>> {
        if (isWebDavConfigured) add(R.string.cloud_import_add_webdav_dir to onAddWebDavClick)
        if (isS3Configured) add(R.string.cloud_import_add_s3_dir to onAddS3Click)
        if (isGoogleConfigured) add(R.string.cloud_import_add_drive_dir to onAddGoogleDriveClick)
        if (isOneDriveConfigured) add(R.string.cloud_import_add_onedrive_dir to onAddOneDriveClick)
    }
    if (addButtons.isEmpty()) {
        OutlinedButton(
            onClick = onConfigureCloudAccounts,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.Cloud,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(R.string.cloud_import_configure_accounts))
        }
    } else {
        addButtons.chunked(2).forEach { rowButtons ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowButtons.forEach { (labelRes, onClick) ->
                    OutlinedButton(
                        onClick = onClick,
                        shape = PillShape,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(labelRes),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BookFormatFilterGrid(
    supportedExtensions: Set<String>,
    onToggleExtension: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth < 600.dp -> 2
            maxWidth < 840.dp -> 3
            else -> 4
        }
        val chunkedFormats = remember(columns) {
            BookFormat.entries.chunked(columns)
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            chunkedFormats.forEach { rowItems ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowItems.forEach { format ->
                        val isSelected = supportedExtensions.contains(format.extension)
                        Box(modifier = Modifier.weight(1f)) {
                            AperireFilterChip(
                                label = format.displayName,
                                selected = isSelected,
                                onClick = { onToggleExtension(format.extension) },
                                labelTextAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (rowItems.size < columns) {
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun formatFileSizeLabel(sizeKb: Int): String {
    return when {
        sizeKb <= 0 -> stringResource(R.string.book_management_size_unlimited)
        sizeKb >= 1024 -> stringResource(R.string.book_management_size_mb, sizeKb / 1024)
        else -> stringResource(R.string.book_management_size_kb, sizeKb)
    }
}

fun formatDisplayPath(uriOrPath: String): String {
    val decoded = decodePercentUtf8(uriOrPath)
    return when {
        decoded.contains("primary:") -> decoded.substringAfter("primary:")
        decoded.contains("document/") -> decoded.substringAfter("document/")
        decoded.contains("tree/") -> decoded.substringAfter("tree/")
        else -> decoded
    }
}
