package com.dollchestra.aperire.ui.settings

import android.view.SoundEffectConstants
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.StorageBreakdown
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// region 1. Entry & Contracts

private object StorageDonutDefaults {
    const val MIN_FRACTION_SUM = 0.0001f
    const val MIN_VISIBLE_SWEEP_DEG = 1.5f
    const val MIN_DRAW_SWEEP_DEG = 0.5f
    const val MIN_TAP_SWEEP_DEG = 1f
    const val MIN_LABEL_FRACTION = 0.06f
    const val MIN_LABEL_SWEEP_DEG = 20f
    const val SELECTED_ICON_BG_ALPHA = 0.28f
    const val UNSELECTED_ICON_BG_ALPHA = 0.18f
    const val UNSELECTED_BADGE_ALPHA = 0.6f

    val ChartDiameter = 236.dp
    val StrokeThickness = 50.dp
    val GapWidth = 3.5.dp
    val CenterHoleInset = 6.dp
    val LabelFontSize = 14.sp
    val LegendIconBoxSize = 38.dp
    val LegendIconSize = 20.dp

    val SectorFractionSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val CenterFadeSpec = spring<Float>(stiffness = Spring.StiffnessMediumLow)
    val CenterScaleInSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
}

@Immutable
data class StorageCategoryItem(
    val id: String,
    @get:StringRes val nameRes: Int,
    val bytes: Long,
    val color: Color,
    val onColor: Color,
    val icon: ImageVector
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
        onColor = colorScheme.onPrimary,
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    StorageCategoryItem(
        id = "covers",
        nameRes = R.string.storage_category_covers,
        bytes = coverBytes,
        color = colorScheme.tertiary,
        onColor = colorScheme.onTertiary,
        icon = Icons.Default.Image
    ),
    StorageCategoryItem(
        id = "records",
        nameRes = R.string.storage_category_records,
        bytes = databaseBytes,
        color = colorScheme.secondary,
        onColor = colorScheme.onSecondary,
        icon = Icons.Default.Bookmark
    ),
    StorageCategoryItem(
        id = "app_data",
        nameRes = R.string.storage_category_app_data,
        bytes = cacheBytes,
        color = colorScheme.outline,
        onColor = colorScheme.surface,
        icon = Icons.Default.Settings
    )
)

@Composable
fun StorageDonutHero(
    items: List<StorageCategoryItem>,
    modifier: Modifier = Modifier,
) {
    val itemIds = remember(items) { items.map { it.id } }
    var selectedIds by remember { mutableStateOf(itemIds.toSet()) }

    LaunchedEffect(itemIds) {
        val valid = itemIds.toSet()
        val retained = selectedIds.intersect(valid)
        selectedIds = retained.ifEmpty { valid }
    }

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
            onResetAll = { selectedIds = itemIds.toSet() },
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)
        )

        SectionHeader(
            title = stringResource(R.string.data_backup_storage_breakdown),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
        )

        StorageSegmentedLegendList(
            items = items,
            selectedIds = selectedIds,
            onToggle = onToggleItem
        )
    }
}

// endregion

// region 2. Render-Phase Donut Chart

@Composable
private fun StorageDonutChart(
    items: List<StorageCategoryItem>,
    selectedIds: Set<String>,
    onToggleSector: (String) -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier,
    chartDiameter: Dp = StorageDonutDefaults.ChartDiameter,
    strokeThickness: Dp = StorageDonutDefaults.StrokeThickness,
    gapWidth: Dp = StorageDonutDefaults.GapWidth
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelColorsKey = remember(items) { items.map { it.onColor } }
    val percentageLayoutCache = remember(textMeasurer, density, labelColorsKey) {
        mutableMapOf<Pair<Int, Color>, TextLayoutResult>()
    }

    val activeTotalBytes = remember(items, selectedIds) {
        items.sumOf { if (it.id in selectedIds) it.bytes else 0L }
    }
    val activeTotalMbText = remember(activeTotalBytes) {
        formatDonutCenterMb(activeTotalBytes)
    }

    val animatedFractionStates: List<State<Float>> = items.map { item ->
        val targetFraction = if (item.id in selectedIds && activeTotalBytes > 0L) {
            item.bytes.toFloat() / activeTotalBytes
        } else {
            0f
        }
        key(item.id) {
            animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = StorageDonutDefaults.SectorFractionSpec,
                label = "fraction_${item.id}"
            )
        }
    }

    val currentFractionStates by rememberUpdatedState(animatedFractionStates)
    val currentItems by rememberUpdatedState(items)
    val currentOnToggleSector by rememberUpdatedState(onToggleSector)
    val currentView by rememberUpdatedState(LocalView.current)

    val isAllSelected = selectedIds.size == items.size
    val innerHoleDiameter = chartDiameter - (strokeThickness * 2)

    Box(
        modifier = modifier.size(chartDiameter),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(density, strokeThickness) {
                    val strokePx = with(density) { strokeThickness.toPx() }
                    detectTapGestures { offset ->
                        val tappedId = resolveTappedSectorId(
                            offset = offset,
                            canvasSize = size,
                            strokePx = strokePx,
                            items = currentItems,
                            fractionStates = currentFractionStates,
                        )
                        if (tappedId != null) {
                            currentView.playSoundEffect(SoundEffectConstants.CLICK)
                            currentOnToggleSector(tappedId)
                        }
                    }
                }
                .drawWithCache {
                    val sizePx = size.minDimension
                    val strokePx = strokeThickness.toPx()
                    val gapWidthPx = gapWidth.toPx()
                    val rMid = (sizePx - strokePx) / 2f
                    val cx = sizePx / 2f
                    val cy = sizePx / 2f
                    val circumference = 2f * Math.PI.toFloat() * rMid
                    val gapAngle = if (circumference > 0f) (gapWidthPx / circumference) * 360f else 0f
                    val arcTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                    val arcSize = Size(sizePx - strokePx, sizePx - strokePx)
                    val arcStroke = Stroke(width = strokePx, cap = StrokeCap.Butt)

                    onDrawBehind {
                        val fractionStates = currentFractionStates
                        val itms = currentItems
                        val safeSum = computeFractionSum(fractionStates)
                        drawDonutSectors(
                            items = itms,
                            fractionStates = fractionStates,
                            safeSum = safeSum,
                            gapAngle = gapAngle,
                            arcTopLeft = arcTopLeft,
                            arcSize = arcSize,
                            arcStroke = arcStroke,
                        )
                        drawDonutPercentageLabels(
                            items = itms,
                            fractionStates = fractionStates,
                            safeSum = safeSum,
                            cx = cx,
                            cy = cy,
                            rMid = rMid,
                            textMeasurer = textMeasurer,
                            percentageLayoutCache = percentageLayoutCache,
                        )
                    }
                }
        )

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .size(innerHoleDiameter - StorageDonutDefaults.CenterHoleInset)
                .clickable(enabled = !isAllSelected, onClick = onResetAll)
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
                targetState = activeTotalMbText to displaySubtitle,
                transitionSpec = {
                    (fadeIn(animationSpec = StorageDonutDefaults.CenterFadeSpec) +
                        scaleIn(
                            initialScale = 0.90f,
                            animationSpec = StorageDonutDefaults.CenterScaleInSpec
                        ))
                        .togetherWith(
                            fadeOut(animationSpec = StorageDonutDefaults.CenterFadeSpec) +
                                scaleOut(
                                    targetScale = 1.08f,
                                    animationSpec = StorageDonutDefaults.CenterFadeSpec
                                )
                        )
                },
                label = "donut_center_text"
            ) { (mbText, subtitle) ->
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
                            text = mbText,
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

// endregion

// region 3. Segmented Legend List & Helpers

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StorageSegmentedLegendList(
    items: List<StorageCategoryItem>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val totalBytes = remember(items) { items.sumOf { it.bytes } }
    val unitMb = stringResource(R.string.data_backup_unit_mb)

    SegmentedGroup(modifier = modifier.fillMaxWidth()) {
        items(
            items = items,
            key = { it.id }
        ) { item ->
            val isSelected = item.id in selectedIds
            val percentage = if (totalBytes > 0L) {
                ((item.bytes.toFloat() / totalBytes) * 100f).roundToInt()
            } else {
                0
            }
            val mbFormatted = remember(item.bytes) {
                String.format(Locale.US, "%.1f", item.bytes / BYTES_PER_MIB_FLOAT)
            }

            ExpressiveSegmentedListItem(
                selected = isSelected,
                onClick = { onToggle(item.id) },
                colors = ListItemDefaults.expressiveSegmentedColors(
                    selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selectedContentColor = MaterialTheme.colorScheme.onSurface
                ),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = item.color.copy(
                            alpha = if (isSelected) {
                                StorageDonutDefaults.SELECTED_ICON_BG_ALPHA
                            } else {
                                StorageDonutDefaults.UNSELECTED_ICON_BG_ALPHA
                            }
                        ),
                        modifier = Modifier.size(StorageDonutDefaults.LegendIconBoxSize)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = item.color,
                                modifier = Modifier.size(StorageDonutDefaults.LegendIconSize)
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
                                MaterialTheme.colorScheme.secondaryContainer.copy(
                                    alpha = StorageDonutDefaults.UNSELECTED_BADGE_ALPHA
                                )
                            }
                        ) {
                            Text(
                                text = "$percentage%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(
                                        alpha = StorageDonutDefaults.UNSELECTED_BADGE_ALPHA
                                    )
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

private fun computeFractionSum(fractionStates: List<State<Float>>): Float {
    var sum = 0f
    for (i in fractionStates.indices) {
        sum += fractionStates[i].value
    }
    return sum.coerceAtLeast(StorageDonutDefaults.MIN_FRACTION_SUM)
}

private fun resolveTappedSectorId(
    offset: Offset,
    canvasSize: IntSize,
    strokePx: Float,
    items: List<StorageCategoryItem>,
    fractionStates: List<State<Float>>,
): String? {
    val cx = canvasSize.width / 2f
    val cy = canvasSize.height / 2f
    val dx = offset.x - cx
    val dy = offset.y - cy
    val distance = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
    val outerR = minOf(canvasSize.width, canvasSize.height) / 2f
    val innerR = outerR - strokePx
    if (distance !in innerR..outerR) return null

    var angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    if (angleDeg < 0f) angleDeg += 360f
    val normalizedAngle = (angleDeg - 270f + 360f) % 360f
    val safeSum = computeFractionSum(fractionStates)

    var accAngle = 0f
    for (i in items.indices) {
        val currentSweep = (fractionStates[i].value / safeSum) * 360f
        if (currentSweep > StorageDonutDefaults.MIN_TAP_SWEEP_DEG &&
            normalizedAngle in accAngle..(accAngle + currentSweep)
        ) {
            return items[i].id
        }
        accAngle += currentSweep
    }
    return null
}

private fun DrawScope.drawDonutSectors(
    items: List<StorageCategoryItem>,
    fractionStates: List<State<Float>>,
    safeSum: Float,
    gapAngle: Float,
    arcTopLeft: Offset,
    arcSize: Size,
    arcStroke: Stroke,
) {
    var visibleSectorCount = 0
    for (i in items.indices) {
        if ((fractionStates[i].value / safeSum) * 360f > StorageDonutDefaults.MIN_VISIBLE_SWEEP_DEG) {
            visibleSectorCount++
        }
    }

    var currentAngle = -90f
    for (i in items.indices) {
        val item = items[i]
        val sweep = (fractionStates[i].value / safeSum) * 360f
        if (sweep > StorageDonutDefaults.MIN_DRAW_SWEEP_DEG) {
            val applyGap = visibleSectorCount > 1 && sweep > gapAngle
            val drawStart = if (applyGap) currentAngle + gapAngle / 2f else currentAngle
            val drawSweep = if (applyGap) sweep - gapAngle else sweep
            drawArc(
                color = item.color,
                startAngle = drawStart,
                sweepAngle = drawSweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = arcStroke
            )
        }
        currentAngle += sweep
    }
}

private fun DrawScope.drawDonutPercentageLabels(
    items: List<StorageCategoryItem>,
    fractionStates: List<State<Float>>,
    safeSum: Float,
    cx: Float,
    cy: Float,
    rMid: Float,
    textMeasurer: TextMeasurer,
    percentageLayoutCache: MutableMap<Pair<Int, Color>, TextLayoutResult>,
) {
    var textStartAngle = -90f
    for (i in items.indices) {
        val item = items[i]
        val fraction = fractionStates[i].value / safeSum
        val sweep = fraction * 360f
        if (fraction >= StorageDonutDefaults.MIN_LABEL_FRACTION &&
            sweep >= StorageDonutDefaults.MIN_LABEL_SWEEP_DEG
        ) {
            val midAngleRad = Math.toRadians((textStartAngle + sweep / 2f).toDouble())
            val textCenterX = cx + (rMid * cos(midAngleRad)).toFloat()
            val textCenterY = cy + (rMid * sin(midAngleRad)).toFloat()
            val percentage = (fraction * 100f).roundToInt()
            val labelColor = item.onColor
            val textResult = percentageLayoutCache.getOrPut(percentage to labelColor) {
                textMeasurer.measure(
                    text = "$percentage%",
                    style = TextStyle(
                        color = labelColor,
                        fontSize = StorageDonutDefaults.LabelFontSize,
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
            items = SAMPLE_STORAGE_BREAKDOWN.toThemedStorageCategories(colorScheme)
        )
    }
}

// endregion
