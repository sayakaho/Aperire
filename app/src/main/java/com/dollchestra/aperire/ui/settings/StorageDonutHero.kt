package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.StorageBreakdown
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireArcGauge
import com.dollchestra.aperire.ui.designsystem.kit.AperireArcGaugeDefaults
import com.dollchestra.aperire.ui.designsystem.kit.ArcGaugeSlice
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.util.Locale
import kotlin.math.roundToInt

private object StorageDonutDefaults {
    const val SELECTED_ICON_BG_ALPHA = 0.28f
    const val DEFAULT_ICON_BG_ALPHA = 0.18f
    const val DIMMED_CONTENT_ALPHA = 0.45f

    val ChartDiameter = 196.dp
    val StrokeWidth = 22.dp
    val GapWidth = 5.dp
    val LegendIconBoxSize = 38.dp
    val LegendIconSize = 20.dp
}

@Immutable
data class StorageCategoryItem(
    val id: String,
    @get:StringRes val nameRes: Int,
    val bytes: Long,
    val color: Color,
    val icon: ImageVector,
)

internal val SAMPLE_STORAGE_BREAKDOWN = StorageBreakdown(
    bookBytes = 200L * BYTES_PER_MIB,
    coverBytes = 122L * BYTES_PER_MIB,
    databaseBytes = 70L * BYTES_PER_MIB,
    cacheBytes = 44L * BYTES_PER_MIB,
)

internal fun StorageBreakdown.toThemedStorageCategories(
    colorScheme: ColorScheme,
): List<StorageCategoryItem> = listOf(
    StorageCategoryItem(
        id = "books",
        nameRes = R.string.storage_category_books,
        bytes = bookBytes,
        color = colorScheme.primary,
        icon = AperireIcons.MenuBook,
    ),
    StorageCategoryItem(
        id = "covers",
        nameRes = R.string.storage_category_covers,
        bytes = coverBytes,
        color = colorScheme.tertiary,
        icon = AperireIcons.Image,
    ),
    StorageCategoryItem(
        id = "records",
        nameRes = R.string.storage_category_records,
        bytes = databaseBytes,
        color = colorScheme.secondary,
        icon = AperireIcons.Bookmark,
    ),
    StorageCategoryItem(
        id = "app_data",
        nameRes = R.string.storage_category_app_data,
        bytes = cacheBytes,
        color = colorScheme.outline,
        icon = AperireIcons.Settings,
    ),
)

@Composable
fun StorageDonutHero(
    items: List<StorageCategoryItem>,
    modifier: Modifier = Modifier,
) {
    var focusedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(items) {
        if (focusedId != null && items.none { it.id == focusedId }) {
            focusedId = null
        }
    }

    val totalBytes = remember(items) { items.sumOf { it.bytes } }
    val focusedItem = remember(items, focusedId) {
        focusedId?.let { id -> items.firstOrNull { it.id == id } }
    }
    val gaugeSlices = remember(items, totalBytes, focusedId) {
        items.map { item ->
            val fraction = if (totalBytes > 0L) item.bytes.toFloat() / totalBytes else 0f
            ArcGaugeSlice(
                key = item.id,
                fraction = fraction,
                color = item.color,
                alpha = if (focusedId == null || focusedId == item.id) {
                    1f
                } else {
                    AperireArcGaugeDefaults.DimmedSliceAlpha
                },
            )
        }
    }

    val toggleFocus: (String) -> Unit = { id ->
        focusedId = if (focusedId == id) null else id
    }

    val centerMbText = remember(focusedItem, totalBytes) {
        formatDonutCenterMb(focusedItem?.bytes ?: totalBytes)
    }
    val centerSubtitle = if (focusedItem != null) {
        stringResource(focusedItem.nameRes)
    } else {
        stringResource(R.string.data_backup_storage_total)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AperireArcGauge(
            slices = gaugeSlices,
            diameter = StorageDonutDefaults.ChartDiameter,
            strokeWidth = StorageDonutDefaults.StrokeWidth,
            gapWidth = StorageDonutDefaults.GapWidth,
            onSliceClick = toggleFocus,
            onCenterClick = { focusedId = null },
            centerClickEnabled = focusedId != null,
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp),
        ) {
            AnimatedContent(
                targetState = centerMbText to centerSubtitle,
                transitionSpec = {
                    fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) togetherWith
                        fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                },
                label = "storage_arc_center",
            ) { (mbText, subtitle) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = mbText,
                            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.data_backup_unit_mb),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        SectionHeader(
            title = stringResource(R.string.data_backup_storage_breakdown),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
        )

        StorageSegmentedLegendList(
            items = items,
            totalBytes = totalBytes,
            focusedId = focusedId,
            onToggleFocus = toggleFocus,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StorageSegmentedLegendList(
    items: List<StorageCategoryItem>,
    totalBytes: Long,
    focusedId: String?,
    onToggleFocus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unitMb = stringResource(R.string.data_backup_unit_mb)

    SegmentedGroup(modifier = modifier.fillMaxWidth()) {
        items(
            items = items,
            key = { it.id },
        ) { item ->
            val isFocused = focusedId == item.id
            val isDimmed = focusedId != null && !isFocused
            val contentAlpha by animateFloatAsState(
                targetValue = if (isDimmed) StorageDonutDefaults.DIMMED_CONTENT_ALPHA else 1f,
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "storage_legend_alpha_${item.id}",
            )
            val percentage = if (totalBytes > 0L) {
                ((item.bytes.toFloat() / totalBytes) * 100f).roundToInt()
            } else {
                0
            }
            val mbFormatted = remember(item.bytes) {
                String.format(Locale.US, "%.1f", item.bytes / BYTES_PER_MIB_FLOAT)
            }

            ExpressiveSegmentedListItem(
                selected = isFocused,
                onClick = { onToggleFocus(item.id) },
                colors = ListItemDefaults.expressiveSegmentedColors(
                    selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                leadingContent = {
                    val iconBgAlpha = if (isFocused) {
                        StorageDonutDefaults.SELECTED_ICON_BG_ALPHA
                    } else {
                        StorageDonutDefaults.DEFAULT_ICON_BG_ALPHA * contentAlpha
                    }
                    Surface(
                        shape = CircleShape,
                        color = item.color.copy(alpha = iconBgAlpha),
                        modifier = Modifier.size(StorageDonutDefaults.LegendIconBoxSize),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = item.color.copy(alpha = contentAlpha),
                                modifier = Modifier.size(StorageDonutDefaults.LegendIconSize),
                            )
                        }
                    }
                },
                content = {
                    Text(
                        text = stringResource(item.nameRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                    )
                },
                supportingContent = {
                    Text(
                        text = "$mbFormatted $unitMb",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    )
                },
                trailingContent = {
                    Surface(
                        shape = CircleShape,
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = contentAlpha)
                        },
                    ) {
                        Text(
                            text = "$percentage%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isFocused) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = contentAlpha)
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                },
            )
        }
    }
}

private fun formatDonutCenterMb(totalBytes: Long): String {
    if (totalBytes <= 0L) return "0"
    val mb = totalBytes / BYTES_PER_MIB_FLOAT
    return if (mb < 1f) {
        String.format(Locale.US, "%.1f", mb)
    } else {
        mb.roundToInt().toString()
    }
}

@Preview(name = "Storage Donut Hero Preview", showBackground = true)
@Composable
private fun StorageDonutHeroPreview() {
    AperireTheme {
        val colorScheme = MaterialTheme.colorScheme
        StorageDonutHero(
            items = SAMPLE_STORAGE_BREAKDOWN.toThemedStorageCategories(colorScheme),
        )
    }
}
