package com.dollchestra.aperire.ui.components.import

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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.net.URLDecoder

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DirectoryListSection(
    directories: List<String>,
    isExcluded: Boolean,
    emptyHint: String,
    addBtnLabel: String,
    persistedUris: Set<String> = emptySet(),
    onAddClick: () -> Unit,
    onRemoveClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        if (directories.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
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
                        onClick = {
                            if (isRevoked) {
                                onAddClick()
                            }
                        },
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
                            FilterChip(
                                selected = isSelected,
                                onClick = { onToggleExtension(format.extension) },
                                label = {
                                    Text(
                                        text = format.displayName,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center
                                    )
                                },
                                shapes = FilterChipDefaults.shapes(),
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                                        )
                                    }
                                } else null,
                                modifier = Modifier.fillMaxWidth()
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
    return runCatching {
        val decoded = URLDecoder.decode(uriOrPath, "UTF-8")
        when {
            decoded.contains("primary:") -> decoded.substringAfter("primary:")
            decoded.contains("document/") -> decoded.substringAfter("document/")
            decoded.contains("tree/") -> decoded.substringAfter("tree/")
            else -> decoded
        }
    }.getOrDefault(uriOrPath)
}
