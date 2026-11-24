package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class StorageCategoryItem(
    val id: String,
    @get:StringRes val nameRes: Int,
    val bytes: Long,
    val color: Color,
    val icon: ImageVector
)

@Composable
fun defaultThemedStorageCategories(): List<StorageCategoryItem> {
    val colorScheme = MaterialTheme.colorScheme
    return listOf(
        StorageCategoryItem(
            id = "books",
            nameRes = R.string.storage_category_books,
            bytes = 200L * 1024L * 1024L,
            color = colorScheme.primary,
            icon = Icons.AutoMirrored.Filled.MenuBook
        ),
        StorageCategoryItem(
            id = "covers",
            nameRes = R.string.storage_category_covers,
            bytes = 122L * 1024L * 1024L,
            color = colorScheme.tertiary,
            icon = Icons.Default.Image
        ),
        StorageCategoryItem(
            id = "records",
            nameRes = R.string.storage_category_records,
            bytes = 70L * 1024L * 1024L,
            color = colorScheme.secondary,
            icon = Icons.Default.Bookmark
        ),
        StorageCategoryItem(
            id = "app_data",
            nameRes = R.string.storage_category_app_data,
            bytes = 44L * 1024L * 1024L,
            color = colorScheme.outline,
            icon = Icons.Default.Settings
        )
    )
}

fun defaultStorageCategories(): List<StorageCategoryItem> = listOf(
    StorageCategoryItem(
        id = "books",
        nameRes = R.string.storage_category_books,
        bytes = 200L * 1024L * 1024L,
        color = Color.Unspecified,
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    StorageCategoryItem(
        id = "covers",
        nameRes = R.string.storage_category_covers,
        bytes = 122L * 1024L * 1024L,
        color = Color.Unspecified,
        icon = Icons.Default.Image
    ),
    StorageCategoryItem(
        id = "records",
        nameRes = R.string.storage_category_records,
        bytes = 70L * 1024L * 1024L,
        color = Color.Unspecified,
        icon = Icons.Default.Bookmark
    ),
    StorageCategoryItem(
        id = "app_data",
        nameRes = R.string.storage_category_app_data,
        bytes = 44L * 1024L * 1024L,
        color = Color.Unspecified,
        icon = Icons.Default.Settings
    )
)

@Composable
fun StorageDonutHero(
    items: List<StorageCategoryItem> = defaultThemedStorageCategories(),
    modifier: Modifier = Modifier
) {
    var selectedIds by remember(items) { mutableStateOf(items.map { it.id }.toSet()) }

    val onToggleItem: (String) -> Unit = { id ->
        selectedIds = if (id in selectedIds) {
            if (selectedIds.size > 1) selectedIds - id else selectedIds
        } else {
            selectedIds + id
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StorageDonutChart(
            items = items,
            selectedIds = selectedIds,
            onToggleSector = onToggleItem,
            onResetAll = { selectedIds = items.map { it.id }.toSet() },
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.data_backup_storage_breakdown),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        StorageSegmentedLegendList(
            items = items,
            selectedIds = selectedIds,
            onToggle = onToggleItem
        )
    }
}

@Composable
fun StorageDonutChart(
    items: List<StorageCategoryItem>,
    selectedIds: Set<String>,
    onToggleSector: (String) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
    chartDiameter: Dp = 236.dp,
    strokeThickness: Dp = 50.dp,
    gapWidth: Dp = 3.5.dp
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val percentageLayoutCache = remember(textMeasurer, density) { mutableMapOf<Int, TextLayoutResult>() }

    val activeItems = remember(items, selectedIds) {
        items.filter { it.id in selectedIds }
    }
    val activeTotalBytes = remember(activeItems) {
        activeItems.sumOf { it.bytes }
    }
    val activeTotalMb = remember(activeTotalBytes) {
        if (activeTotalBytes > 0) (activeTotalBytes / (1024 * 1024)).toInt() else 0
    }

    val animatedFractions = items.map { item ->
        val targetFraction = if (item.id in selectedIds && activeTotalBytes > 0) {
            item.bytes.toFloat() / activeTotalBytes
        } else {
            0f
        }
        androidx.compose.runtime.key(item.id) {
            animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "fraction_${item.id}"
            ).value
        }
    }

    val sumFractions = animatedFractions.sum().coerceAtLeast(0.0001f)
    val currentFractions by rememberUpdatedState(animatedFractions)
    val currentSumFractions by rememberUpdatedState(sumFractions)
    val currentItems by rememberUpdatedState(items)
    val currentOnToggleSector by rememberUpdatedState(onToggleSector)
    val currentOnResetAll by rememberUpdatedState(onResetAll)

    val isAllSelected = selectedIds.size == items.size
    val innerHoleDiameter = chartDiameter - (strokeThickness * 2)

    Box(
        modifier = modifier.size(chartDiameter),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val distance = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()

                        val strokePx = with(density) { strokeThickness.toPx() }
                        val outerR = minOf(size.width, size.height) / 2f
                        val innerR = outerR - strokePx

                        if (distance in innerR..outerR) {
                            var angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                            if (angleDeg < 0) angleDeg += 360f

                            val normalizedAngle = (angleDeg - 270f + 360f) % 360f
                            var accAngle = 0f
                            val fractions = currentFractions
                            val sum = currentSumFractions
                            val itms = currentItems
                            for (i in itms.indices) {
                                val currentSweep = (fractions[i] / sum) * 360f
                                if (currentSweep > 1f && normalizedAngle in accAngle..(accAngle + currentSweep)) {
                                    currentOnToggleSector(itms[i].id)
                                    break
                                }
                                accAngle += currentSweep
                            }
                        } else if (distance < innerR) {
                            currentOnResetAll()
                        }
                    }
                }
        ) {
            val sizePx = size.minDimension
            val strokePx = strokeThickness.toPx()
            val gapWidthPx = gapWidth.toPx()

            val rMid = (sizePx - strokePx) / 2f
            val cx = sizePx / 2f
            val cy = sizePx / 2f

            val circumference = 2f * Math.PI.toFloat() * rMid
            val gapAngle = if (circumference > 0f) (gapWidthPx / circumference) * 360f else 0f

            val visibleSectorCount = items.indices.count { (animatedFractions[it] / sumFractions) * 360f > 1.5f }

            var currentAngle = -90f
            items.forEachIndexed { i, item ->
                val fraction = animatedFractions[i] / sumFractions
                val sweep = fraction * 360f

                if (sweep > 0.5f) {
                    val (drawStart, drawSweep) = if (visibleSectorCount > 1 && sweep > gapAngle) {
                        (currentAngle + gapAngle / 2f) to (sweep - gapAngle)
                    } else {
                        currentAngle to sweep
                    }

                    drawArc(
                        color = item.color,
                        startAngle = drawStart,
                        sweepAngle = drawSweep,
                        useCenter = false,
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(sizePx - strokePx, sizePx - strokePx),
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                }
                currentAngle += sweep
            }

            var textStartAngle = -90f
            items.forEachIndexed { i, item ->
                val fraction = animatedFractions[i] / sumFractions
                val sweep = fraction * 360f

                if (fraction >= 0.06f && sweep >= 20f) {
                    val midAngleDeg = textStartAngle + sweep / 2f
                    val midAngleRad = Math.toRadians(midAngleDeg.toDouble())
                    val textCenterX = cx + (rMid * cos(midAngleRad)).toFloat()
                    val textCenterY = cy + (rMid * sin(midAngleRad)).toFloat()

                    val percentage = (fraction * 100f).roundToInt()
                    val isLight = item.color.luminance() > 0.45f
                    val cacheKey = (percentage shl 1) or (if (isLight) 1 else 0)
                    val labelColor = if (isLight) onSurfaceColor else Color.White

                    val textResult = percentageLayoutCache.getOrPut(cacheKey) {
                        textMeasurer.measure(
                            text = "$percentage%",
                            style = TextStyle(
                                color = labelColor,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    drawText(
                        textLayoutResult = textResult,
                        topLeft = Offset(
                            textCenterX - textResult.size.width / 2f,
                            textCenterY - textResult.size.height / 2f
                        )
                    )
                }
                textStartAngle += sweep
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .size(innerHoleDiameter - 6.dp)
                .clickable(enabled = !isAllSelected) { onResetAll() }
        ) {
            val displaySubtitle = if (isAllSelected) {
                stringResource(R.string.data_backup_storage_all_selected)
            } else {
                pluralStringResource(
                    R.plurals.data_backup_storage_selected_count,
                    selectedIds.size,
                    selectedIds.size
                )
            }

            AnimatedContent(
                targetState = activeTotalMb to displaySubtitle,
                transitionSpec = {
                    (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                        scaleIn(
                            initialScale = 0.90f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                        ))
                        .togetherWith(
                            fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                scaleOut(
                                    targetScale = 1.08f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                )
                        )
                },
                label = "donut_center_text"
            ) { (mb, subtitle) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "$mb",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = stringResource(R.string.data_backup_unit_mb),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 5.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StorageSegmentedLegendList(
    items: List<StorageCategoryItem>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val totalBytes = remember(items) { items.sumOf { it.bytes } }

    SegmentedGroup(modifier = modifier.fillMaxWidth()) {
        items(
            items = items,
            key = { it.id }
        ) { item ->
            val isSelected = item.id in selectedIds
            val percentage = if (totalBytes > 0) {
                ((item.bytes.toFloat() / totalBytes) * 100f).roundToInt()
            } else 0
            val mbFormatted = String.format(Locale.US, "%.1f", item.bytes / (1024f * 1024f))
            val interactionSource = remember { MutableInteractionSource() }

            ExpressiveSegmentedListItem(
                selected = isSelected,
                onClick = { onToggle(item.id) },
                interactionSource = interactionSource,
                colors = ListItemDefaults.expressiveSegmentedColors(
                    selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selectedContentColor = MaterialTheme.colorScheme.onSurface
                ),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = item.color.copy(alpha = if (isSelected) 0.28f else 0.18f),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = item.color,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                content = {
                    Text(
                        text = stringResource(item.nameRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                supportingContent = {
                    val unitMb = stringResource(R.string.data_backup_unit_mb)
                    Text(
                        text = "$mbFormatted $unitMb",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            }
                        ) {
                            Text(
                                text = "$percentage%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f)
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }

                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(
                                checkedColor = item.color,
                                uncheckedColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                }
            )
        }
    }
}

@Preview(name = "Storage Donut Hero Preview", showBackground = true)
@Composable
private fun StorageDonutHeroPreview() {
    AperireTheme {
        StorageDonutHero()
    }
}
