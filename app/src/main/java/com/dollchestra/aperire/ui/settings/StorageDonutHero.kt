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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.expressiveSegmentedColors
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 存储细分项数据结构。
 *
 * @property id 分类唯一标识（如 "books" / "covers" 等）
 * @property nameRes 分类名称字符串资源 ID
 * @property bytes 当前分类占用的物理存储字节数
 * @property color 图表与图例中代表该分类的主题色
 * @property icon 前置矢量图标 [ImageVector]
 */
data class StorageCategoryItem(
    val id: String,
    @get:StringRes val nameRes: Int,
    val bytes: Long,
    val color: Color,
    val icon: ImageVector
)

/**
 * 获取 Aperire 核心本地阅读器存储分类预设（书籍源文件、封面缓存、阅读记录、应用数据与设置）。
 *
 * @return 包含 4 大维度的存储统计项列表 [StorageCategoryItem]
 */
fun defaultStorageCategories(): List<StorageCategoryItem> = listOf(
    StorageCategoryItem(
        id = "books",
        nameRes = R.string.storage_category_books,
        bytes = 200L * 1024L * 1024L,
        color = Color(0xFF6B9B62), // 雅致生机绿 (46%)
        icon = Icons.AutoMirrored.Filled.MenuBook
    ),
    StorageCategoryItem(
        id = "covers",
        nameRes = R.string.storage_category_covers,
        bytes = 122L * 1024L * 1024L,
        color = Color(0xFF5A8E94), // 湖水青瓷蓝 (28%)
        icon = Icons.Default.Image
    ),
    StorageCategoryItem(
        id = "records",
        nameRes = R.string.storage_category_records,
        bytes = 70L * 1024L * 1024L,
        color = Color(0xFF546F52), // 沉稳苔藓绿 (16%)
        icon = Icons.Default.Bookmark
    ),
    StorageCategoryItem(
        id = "app_data",
        nameRes = R.string.storage_category_app_data,
        bytes = 44L * 1024L * 1024L,
        color = Color(0xFF7A8673), // 灰卡其色 (10%)
        icon = Icons.Default.Settings
    )
)

/**
 * 存储与数据统计 Hero 总成组件。
 *
 * 规范约束：
 * - 直接平铺于 Scaffold 根 surface 画布之上，无外层卡片包裹；
 * - 聚焦核心业务分类维度；
 * - 默认全部勾选；
 * - 根据当前勾选的项，使用 PixelMotion 物理弹簧重新动态计算并绘制整个圆环；
 * - 支持图例 RadioButton 与圆环手势触控双向交互联动。
 *
 * @param items 参与统计的存储分类列表
 * @param modifier 外部布局修饰符
 */
@Composable
fun StorageDonutHero(
    items: List<StorageCategoryItem> = remember { defaultStorageCategories() },
    modifier: Modifier = Modifier
) {
    // 默认这 4 项全部处于勾选状态
    var selectedIds by remember { mutableStateOf(items.map { it.id }.toSet()) }

    val onToggleItem: (String) -> Unit = { id ->
        selectedIds = if (id in selectedIds) {
            // 保证至少保留 1 项选中，避免除以零或无图可画
            if (selectedIds.size > 1) selectedIds - id else selectedIds
        } else {
            selectedIds + id
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. 动态重绘环形统计图（基于 PixelMotion BouncyInteractive 弹簧物理按选中项重绘整个圆环）
        StorageDonutChart(
            items = items,
            selectedIds = selectedIds,
            onToggleSector = onToggleItem,
            onResetAll = { selectedIds = items.map { it.id }.toSet() },
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)
        )

        // 2. 存储明细标题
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

        // 3. 底部轻量图例组（无第 0 项，4 项标准序列，每项最右侧为 Radio 勾选框）
        StorageSegmentedLegendList(
            items = items,
            selectedIds = selectedIds,
            onToggle = onToggleItem
        )
    }
}

/**
 * 环形存储统计图（Donut Chart）。
 *
 * 核心动效特性（遵循 PixelMotion 物理规范）：
 * 1. 动态重构整个圆环：根据当前勾选项的真实容量重新按比例分配 360°，而非仅简单高亮局部；
 * 2. BouncyInteractive 弹簧物理：当勾选增删项目时，各扇区的扫掠比例基于真实弹簧平滑舒展与回弹收缩；
 * 3. 真实矩形切口：在多扇区交界处，使用 BlendMode.Clear 冲切出等宽透明矩形切口；
 * 4. 双向手势：点击扇区可快速反选该项，点击内圈圆盘随时恢复为全部勾选。
 *
 * @param items 全量存储分类项
 * @param selectedIds 当前勾选参与绘制的分类 ID 集合
 * @param onToggleSector 点击某个扇区时的反选/切换回调
 * @param onResetAll 点击内圈空白处恢复全部选中的回调
 * @param modifier 外部布局修饰符
 * @param chartDiameter 圆环外径尺寸（默认 236.dp）
 * @param strokeThickness 环形圆弧的物理宽度（默认 50.dp）
 * @param gapWidth 扇区交界透明切口的缝隙宽度（默认 3.5.dp）
 */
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

    // 计算当前勾选项的实际有效总容量
    val activeItems = remember(items, selectedIds) {
        items.filter { it.id in selectedIds }
    }
    val activeTotalBytes = remember(activeItems) {
        activeItems.sumOf { it.bytes }
    }
    val activeTotalMb = remember(activeTotalBytes) {
        if (activeTotalBytes > 0) (activeTotalBytes / (1024 * 1024)).toInt() else 0
    }

    // 为每个分类计算并绑定基于 BouncyInteractive 弹簧的连续动态占比
    val animatedFractions = items.map { item ->
        val targetFraction = if (item.id in selectedIds && activeTotalBytes > 0) {
            item.bytes.toFloat() / activeTotalBytes
        } else {
            0f
        }
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "fraction_${item.id}"
        ).value
    }

    val sumFractions = animatedFractions.sum().coerceAtLeast(0.0001f)
    val isAllSelected = selectedIds.size == items.size
    val innerHoleDiameter = chartDiameter - (strokeThickness * 2)

    Box(
        modifier = modifier.size(chartDiameter),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .pointerInput(items, selectedIds) {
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
                            for (i in items.indices) {
                                val currentSweep = (animatedFractions[i] / sumFractions) * 360f
                                if (currentSweep > 1f && normalizedAngle in accAngle..(accAngle + currentSweep)) {
                                    onToggleSector(items[i].id)
                                    break
                                }
                                accAngle += currentSweep
                            }
                        } else if (distance < innerR) {
                            // 点击内圈随时恢复全部勾选
                            onResetAll()
                        }
                    }
                }
        ) {
            val sizePx = size.minDimension
            val strokePx = strokeThickness.toPx()
            val gapWidthPx = gapWidth.toPx()

            val rMid = (sizePx - strokePx) / 2f
            val rInner = rMid - (strokePx / 2f)
            val rOuter = rMid + (strokePx / 2f)
            val cx = sizePx / 2f
            val cy = sizePx / 2f

            var currentAngle = -90f
            val startAngles = mutableListOf<Float>()
            val sweeps = mutableListOf<Float>()

            // 1. 动态绘制当前选择构成的整个圆环（各扇区首尾相接，总计 360 度）
            items.forEachIndexed { i, item ->
                val fraction = animatedFractions[i] / sumFractions
                val sweep = fraction * 360f
                startAngles.add(currentAngle)
                sweeps.add(sweep)

                if (sweep > 0.5f) {
                    drawArc(
                        color = item.color,
                        startAngle = currentAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(sizePx - strokePx, sizePx - strokePx),
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                }
                currentAngle += sweep
            }

            // 2. 在多扇区交界线上，使用 BlendMode.Clear 冲切出等宽透明矩形切口
            val visibleSectorCount = sweeps.count { it > 1.5f }
            if (visibleSectorCount > 1) {
                startAngles.forEachIndexed { index, boundaryAngle ->
                    if (sweeps[index] > 1.5f) {
                        val rad = Math.toRadians(boundaryAngle.toDouble())
                        val cosVal = cos(rad).toFloat()
                        val sinVal = sin(rad).toFloat()

                        val start = Offset(cx + (rInner - 4f) * cosVal, cy + (rInner - 4f) * sinVal)
                        val end = Offset(cx + (rOuter + 4f) * cosVal, cy + (rOuter + 4f) * sinVal)

                        drawLine(
                            color = Color.Transparent,
                            start = start,
                            end = end,
                            strokeWidth = gapWidthPx,
                            cap = StrokeCap.Butt,
                            blendMode = BlendMode.Clear
                        )
                    }
                }
            }

            // 3. 在各扇区几何中心绘制加粗白色百分比标签（基于当前圆环重新计算占比）
            items.forEachIndexed { i, _ ->
                val fraction = animatedFractions[i] / sumFractions
                val sweep = sweeps[i]
                val boundaryAngle = startAngles[i]

                if (fraction >= 0.06f && sweep >= 20f) {
                    val midAngleDeg = boundaryAngle + sweep / 2f
                    val midAngleRad = Math.toRadians(midAngleDeg.toDouble())
                    val textCenterX = cx + (rMid * cos(midAngleRad)).toFloat()
                    val textCenterY = cy + (rMid * sin(midAngleRad)).toFloat()

                    val percentage = (fraction * 100f).roundToInt()
                    val textResult = textMeasurer.measure(
                        text = "$percentage%",
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    drawText(
                        textLayoutResult = textResult,
                        topLeft = Offset(
                            textCenterX - textResult.size.width / 2f,
                            textCenterY - textResult.size.height / 2f
                        )
                    )
                }
            }
        }

        // 中心圆形容器：依据当前动态选择的总容量与选择数实时弹性响应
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
                stringResource(R.string.data_backup_storage_selected_count, selectedIds.size)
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

/**
 * 底部轻量图例列表（4 大分类无缝构成标准闭合序列，最右侧 RadioButton 呈现勾选状态）。
 *
 * @param items 存储分类列表
 * @param selectedIds 已勾选分类 ID 集合
 * @param onToggle 切换分类勾选状态回调
 * @param modifier 外部布局修饰符
 */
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
            val mbFormatted = String.format(Locale.getDefault(), "%.1f", item.bytes / (1024f * 1024f))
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
                    Text(
                        text = "$mbFormatted MB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 百分比胶囊徽标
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

                        // 最右侧 RadioButton 呈现当前勾选状态
                        RadioButton(
                            selected = isSelected,
                            onClick = { onToggle(item.id) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = item.color,
                                unselectedColor = MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                }
            )
        }
    }
}
