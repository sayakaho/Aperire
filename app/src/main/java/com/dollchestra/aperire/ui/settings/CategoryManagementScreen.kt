package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.dollchestra.aperire.ui.components.AperireConfirmDialog
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.AperireTopAppBar
import com.dollchestra.aperire.ui.components.ExpressiveEmptyState
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.expressiveSegmentedColors
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.components.segmentedShape

import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.theme.AperireTheme

sealed interface CategoryManagementAction {
    data class AddCategory(val name: String) : CategoryManagementAction
    data class RenameCategory(val oldName: String, val newName: String) : CategoryManagementAction
    data class DeleteCategory(val name: String) : CategoryManagementAction
    data class MoveCategory(val fromIndex: Int, val toIndex: Int) : CategoryManagementAction
    data object NavigateBack : CategoryManagementAction
}

/**
 * 自定义图书分类管理全屏界面。
 */
@Composable
fun CategoryManagementScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()

    CategoryManagementContent(
        categories = settings.customCategories,
        onAction = { action ->
            when (action) {
                CategoryManagementAction.NavigateBack -> onBack()
                is CategoryManagementAction.AddCategory -> viewModel.addCategory(action.name)
                is CategoryManagementAction.RenameCategory -> viewModel.renameCategory(action.oldName, action.newName)
                is CategoryManagementAction.DeleteCategory -> viewModel.deleteCategory(action.name)
                is CategoryManagementAction.MoveCategory -> viewModel.moveCategory(action.fromIndex, action.toIndex)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoryManagementContent(
    categories: List<String>,
    onAction: (CategoryManagementAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 对话框状态
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var addCategoryInput by remember { mutableStateOf("") }
    var categoryToRename by remember { mutableStateOf<String?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var categoryToDelete by remember { mutableStateOf<String?>(null) }

    // 本地乐观分类列表：与 PixelPlayer 对齐，避免 DataStore 异步写入时的闪现与跳变
    var localCategories by remember { mutableStateOf(categories) }
    var isDraggingOrDropping by remember { mutableStateOf(false) }

    LaunchedEffect(categories) {
        if (!isDraggingOrDropping) {
            localCategories = categories
        }
    }

    // 拖拽与落点核心状态
    var draggedCategory by remember { mutableStateOf<String?>(null) }
    var initialDragIndex by remember { mutableIntStateOf(-1) }
    var targetDropIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var initialItemTopY by remember { mutableFloatStateOf(0f) }
    var isLanding by remember { mutableStateOf(false) }

    // 统一的起落物理进度：0f 贴合列表槽位，1f 完整悬浮（统一驱动形变、高度、阴影、色彩与淡入淡出）
    val liftProgress = remember { Animatable(0f) }
    val floatingYAnim = remember { Animatable(0f) }

    // 真实高度与全局坐标测量
    var measuredItemHeightPx by remember { mutableFloatStateOf(with(density) { 56.dp.toPx() }) }
    val itemGapPx = with(density) { ListItemDefaults.SegmentedGap.toPx() }
    val listTopPaddingPx = with(density) { 8.dp.toPx() }
    val totalSlotHeightPx = measuredItemHeightPx + itemGapPx

    var containerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val itemRelativeTopPositions = remember { mutableStateMapOf<String, Float>() }

    AperireScaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            AperireTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.bookshelf_settings_manage_categories),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                onBack = { onAction(CategoryManagementAction.NavigateBack) },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    addCategoryInput = ""
                    showAddCategoryDialog = true
                },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null
                    )
                },
                text = {
                    Text(text = stringResource(R.string.bookshelf_category_add))
                }
            )
        }
    ) { innerPadding ->
        if (localCategories.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                ExpressiveEmptyState(
                    icon = Icons.Default.Category,
                    title = stringResource(R.string.bookshelf_settings_category_empty)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .onGloballyPositioned { containerCoordinates = it }
            ) {
                // 1. 列表主体：包含常规项与在 targetDropIndex 处无边框半透明占位槽
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = localCategories,
                        key = { _, category -> category }
                    ) { index, category ->
                        val isBeingDragged = category == draggedCategory
                        val slotBaseShape = segmentedShape(index = index, count = localCategories.size)
                        val slotListItemShapes = segmentedListItemShapes(index = index, count = localCategories.size)

                        // 严密相邻粘滞模型计算（仅影响紧邻的上方 item 与下方 item，范围收窄至约半身位）
                        val currentSlotIndex = localCategories.indexOf(draggedCategory)
                        val isNeighborAbove = draggedCategory != null && !isBeingDragged && currentSlotIndex != -1 && index == currentSlotIndex - 1
                        val isNeighborBelow = draggedCategory != null && !isBeingDragged && currentSlotIndex != -1 && index == currentSlotIndex + 1

                        val currentSlotY = itemRelativeTopPositions[draggedCategory]
                            ?: (initialItemTopY + (currentSlotIndex - initialDragIndex) * totalSlotHeightPx)

                        // relativeFingerY: 悬浮卡片相对于当前占位插槽中心的相对垂直偏差
                        val relativeFingerY = if (draggedCategory != null && initialDragIndex != -1) {
                            floatingYAnim.value - currentSlotY
                        } else {
                            0f
                        }

                        // 触发阈值收窄至 0.15 槽以内（约 9dp），绝不波及远方 item
                        val breakThreshold = totalSlotHeightPx * 0.15f

                        var targetScaleY = 1.0f
                        var targetScaleX = 1.0f
                        var pivotY = 0.5f
                        var isDeforming = false

                        // 适应 0.15 阈值（约 9dp）的微弹性形变量（5% 形变）
                        val maxDeformY = 0.05f
                        val maxDeformX = 0.008f

                        if (isNeighborAbove) {
                            // 上方相邻项：
                            // 手指向下拖拽 (relativeFingerY > 0) -> 远离它，将其扯长（拉伸变高）！
                            // 手指向上拖拽 (relativeFingerY < 0) -> 逼近它，将其压扁（挤压变矮）！
                            if (relativeFingerY > 0f && relativeFingerY < breakThreshold) {
                                val linearProgress = (relativeFingerY / breakThreshold).coerceIn(0f, 1f)
                                val progress = linearProgress * (2f - linearProgress)
                                targetScaleY = 1.0f + maxDeformY * progress
                                targetScaleX = 1.0f - maxDeformX * progress
                                pivotY = 0f // 顶部固定，向下扯长
                                isDeforming = true
                            } else if (relativeFingerY < 0f && -relativeFingerY < breakThreshold) {
                                val linearProgress = (-relativeFingerY / breakThreshold).coerceIn(0f, 1f)
                                val progress = linearProgress * (2f - linearProgress)
                                targetScaleY = 1.0f - maxDeformY * progress
                                targetScaleX = 1.0f + maxDeformX * progress
                                pivotY = 0f // 顶部固定，底部被往上压缩
                                isDeforming = true
                            }
                        } else if (isNeighborBelow) {
                            // 下方相邻项：
                            // 手指向下拖拽 (relativeFingerY > 0) -> 逼近它，将其压扁（挤压变矮）！
                            // 手指向上拖拽 (relativeFingerY < 0) -> 远离它，将其扯长（拉伸变高）！
                            if (relativeFingerY > 0f && relativeFingerY < breakThreshold) {
                                val linearProgress = (relativeFingerY / breakThreshold).coerceIn(0f, 1f)
                                val progress = linearProgress * (2f - linearProgress)
                                targetScaleY = 1.0f - maxDeformY * progress
                                targetScaleX = 1.0f + maxDeformX * progress
                                pivotY = 1f // 底部固定，顶部被往下压缩
                                isDeforming = true
                            } else if (relativeFingerY < 0f && -relativeFingerY < breakThreshold) {
                                val linearProgress = (-relativeFingerY / breakThreshold).coerceIn(0f, 1f)
                                val progress = linearProgress * (2f - linearProgress)
                                targetScaleY = 1.0f + maxDeformY * progress
                                targetScaleX = 1.0f - maxDeformX * progress
                                pivotY = 1f // 底部固定，向上扯长
                                isDeforming = true
                            }
                        }

                        // 动画规格：处于形变时紧随手势；超出阈值断开时（isDeforming == false），瞬间（StiffnessHigh）脆弹归位，绝不慢慢收缩！
                        val stickySpringSpec = remember(isDeforming) {
                            if (isDeforming) {
                                spring<Float>(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessHigh
                                )
                            } else {
                                spring<Float>(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessHigh
                                )
                            }
                        }

                        val animatedStickyScaleY by animateFloatAsState(
                            targetValue = targetScaleY,
                            animationSpec = stickySpringSpec,
                            label = "stickyScaleY_$category"
                        )
                        val animatedStickyScaleX by animateFloatAsState(
                            targetValue = targetScaleX,
                            animationSpec = stickySpringSpec,
                            label = "stickyScaleX_$category"
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    placementSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                                .graphicsLayer {
                                    scaleY = animatedStickyScaleY
                                    scaleX = animatedStickyScaleX
                                    transformOrigin = TransformOrigin(0.5f, pivotY)
                                }
                                .onSizeChanged { size ->
                                    if (size.height > 0 && !isBeingDragged) {
                                        measuredItemHeightPx = size.height.toFloat()
                                    }
                                }
                                .onGloballyPositioned { coordinates ->
                                    containerCoordinates?.let { container ->
                                        val pos = container.localPositionOf(coordinates, Offset.Zero)
                                        itemRelativeTopPositions[category] = pos.y
                                    }
                                }
                        ) {
                            // 纯净的半透明占位槽：无边框，采用 surfaceContainer 底色，随起飞平滑淡入
                            if (isBeingDragged) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(with(density) { measuredItemHeightPx.toDp() })
                                        .graphicsLayer {
                                            alpha = lerp(0f, 0.38f, liftProgress.value)
                                        }
                                        .background(
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            shape = slotBaseShape
                                        )
                                )
                            }

                            // 实体 SegmentedListItem：常驻树中保证拖拽手势连续性，随起飞平滑淡出
                            SegmentedListItem(
                                shapes = slotListItemShapes,
                                verticalAlignment = Alignment.CenterVertically,
                                colors = ListItemDefaults.expressiveSegmentedColors(),
                                leadingContent = {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .pointerInput(category) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        val startIdx = localCategories.indexOf(category)
                                                        val startY = itemRelativeTopPositions[category]
                                                            ?: (listTopPaddingPx + startIdx * totalSlotHeightPx)

                                                        isDraggingOrDropping = true
                                                        isLanding = false
                                                        draggedCategory = category
                                                        initialDragIndex = startIdx
                                                        targetDropIndex = startIdx
                                                        initialItemTopY = startY
                                                        dragOffsetY = 0f

                                                        coroutineScope.launch {
                                                            floatingYAnim.snapTo(startY)
                                                            liftProgress.snapTo(0f)
                                                            liftProgress.animateTo(
                                                                targetValue = 1f,
                                                                animationSpec = spring(
                                                                    dampingRatio = 0.68f,
                                                                    stiffness = Spring.StiffnessMediumLow
                                                                )
                                                            )
                                                        }
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragOffsetY += dragAmount.y
                                                        coroutineScope.launch {
                                                            floatingYAnim.snapTo(initialItemTopY + dragOffsetY)
                                                        }

                                                        val slotDelta = (dragOffsetY / totalSlotHeightPx).roundToInt()
                                                        val newTarget = (initialDragIndex + slotDelta).coerceIn(0, localCategories.size - 1)
                                                        if (newTarget != targetDropIndex) {
                                                            val fromSlot = targetDropIndex
                                                            targetDropIndex = newTarget
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            if (draggedCategory != null && fromSlot != -1 && fromSlot != newTarget) {
                                                                val updated = localCategories.toMutableList()
                                                                val itemIdx = updated.indexOf(draggedCategory)
                                                                if (itemIdx != -1 && itemIdx != newTarget) {
                                                                    val item = updated.removeAt(itemIdx)
                                                                    updated.add(newTarget, item)
                                                                    localCategories = updated
                                                                }
                                                            }
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        if (draggedCategory != null && initialDragIndex != -1) {
                                                            val activeCategory = draggedCategory!!
                                                            val originalIndex = initialDragIndex
                                                            val finalTargetIndex = targetDropIndex

                                                            coroutineScope.launch {
                                                                val targetY = itemRelativeTopPositions[activeCategory]
                                                                    ?: (initialItemTopY + (finalTargetIndex - originalIndex) * totalSlotHeightPx)
                                                                isLanding = true

                                                                launch {
                                                                    liftProgress.animateTo(
                                                                        targetValue = 0f,
                                                                        animationSpec = spring(
                                                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                                                            stiffness = Spring.StiffnessMediumLow
                                                                        )
                                                                    )
                                                                }
                                                                floatingYAnim.animateTo(
                                                                    targetValue = targetY,
                                                                    animationSpec = spring(
                                                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                                                        stiffness = Spring.StiffnessMediumLow
                                                                    )
                                                                )

                                                                if (originalIndex != finalTargetIndex) {
                                                                    onAction(CategoryManagementAction.MoveCategory(originalIndex, finalTargetIndex))
                                                                }
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                                                                draggedCategory = null
                                                                initialDragIndex = -1
                                                                targetDropIndex = -1
                                                                dragOffsetY = 0f
                                                                isLanding = false
                                                                isDraggingOrDropping = false
                                                            }
                                                        } else {
                                                            draggedCategory = null
                                                            initialDragIndex = -1
                                                            targetDropIndex = -1
                                                            dragOffsetY = 0f
                                                            isLanding = false
                                                            isDraggingOrDropping = false
                                                        }
                                                    },
                                                    onDragCancel = {
                                                        if (draggedCategory != null && initialDragIndex != -1) {
                                                            val activeCategory = draggedCategory!!
                                                            val originalIndex = initialDragIndex

                                                            coroutineScope.launch {
                                                                val currentIdx = localCategories.indexOf(activeCategory)
                                                                if (currentIdx != -1 && currentIdx != originalIndex) {
                                                                    val updated = localCategories.toMutableList()
                                                                    val item = updated.removeAt(currentIdx)
                                                                    updated.add(originalIndex, item)
                                                                    localCategories = updated
                                                                }

                                                                val targetY = itemRelativeTopPositions[activeCategory] ?: initialItemTopY
                                                                isLanding = false

                                                                launch {
                                                                    liftProgress.animateTo(
                                                                        targetValue = 0f,
                                                                        animationSpec = spring(
                                                                            dampingRatio = 0.75f,
                                                                            stiffness = Spring.StiffnessMediumLow
                                                                        )
                                                                    )
                                                                }
                                                                floatingYAnim.animateTo(
                                                                    targetValue = targetY,
                                                                    animationSpec = spring(
                                                                        dampingRatio = 0.75f,
                                                                        stiffness = Spring.StiffnessMediumLow
                                                                    )
                                                                )

                                                                draggedCategory = null
                                                                initialDragIndex = -1
                                                                targetDropIndex = -1
                                                                dragOffsetY = 0f
                                                                isDraggingOrDropping = false
                                                            }
                                                        } else {
                                                            draggedCategory = null
                                                            initialDragIndex = -1
                                                            targetDropIndex = -1
                                                            dragOffsetY = 0f
                                                            isDraggingOrDropping = false
                                                        }
                                                    }
                                                )
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DragHandle,
                                            contentDescription = stringResource(R.string.bookshelf_settings_category_drag_handle),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                content = {
                                    Text(
                                        text = category,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                categoryToRename = category
                                                renameInput = category
                                            },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = stringResource(R.string.bookshelf_settings_category_rename),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { categoryToDelete = category },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = if (isBeingDragged) {
                                            lerp(1f, 0f, liftProgress.value)
                                        } else {
                                            1f
                                        }
                                    }
                            )
                        }
                    }
                }

                // 2. 顶层独立悬浮卡片（Floating Overlay）：无强调色边框，纯净阴影与表面材质
                if (draggedCategory != null) {
                    val activeCategory = draggedCategory!!
                    val p = liftProgress.value.coerceIn(0f, 1f)

                    // 落位目标插槽与起始插槽的形状规范（在起飞与落位飞行时动态 Morph）
                    val targetCount = localCategories.size
                    val targetIdx = targetDropIndex.coerceIn(0, (targetCount - 1).coerceAtLeast(0))
                    val targetTopCorner = if (targetCount <= 1 || targetIdx == 0) 16.dp else 4.dp
                    val targetBottomCorner = if (targetCount <= 1 || targetIdx == targetCount - 1) 16.dp else 4.dp

                    val initialIdx = initialDragIndex.coerceIn(0, (targetCount - 1).coerceAtLeast(0))
                    val initialTopCorner = if (targetCount <= 1 || initialIdx == 0) 16.dp else 4.dp
                    val initialBottomCorner = if (targetCount <= 1 || initialIdx == targetCount - 1) 16.dp else 4.dp

                    val activeTopCorner = if (isLanding) targetTopCorner else initialTopCorner
                    val activeBottomCorner = if (isLanding) targetBottomCorner else initialBottomCorner

                    // 四角圆角随起落动画同频 Morph：从插槽规格(4dp/16dp)平滑过渡至独立浮空胶囊(16dp)或反向恢复
                    val currentTopStart = lerp(activeTopCorner, 16.dp, p)
                    val currentTopEnd = lerp(activeTopCorner, 16.dp, p)
                    val currentBottomStart = lerp(activeBottomCorner, 16.dp, p)
                    val currentBottomEnd = lerp(activeBottomCorner, 16.dp, p)

                    val currentFloatingShape = RoundedCornerShape(
                        topStart = currentTopStart,
                        topEnd = currentTopEnd,
                        bottomEnd = currentBottomEnd,
                        bottomStart = currentBottomStart
                    )

                    // 容器背景色与手柄色彩随起飞/落位平滑渐变
                    val currentContainerColor = lerp(
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        p
                    )
                    val currentHandleTint = lerp(
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        MaterialTheme.colorScheme.primary,
                        p
                    )

                    // 缩放、高度与操作按钮透明度
                    val currentScale = lerp(1.0f, 1.03f, p)
                    val currentElevation = lerp(0.dp, 8.dp, p)
                    val trailingAlpha = lerp(1f, 0.45f, p)

                    SegmentedListItem(
                        shapes = ListItemDefaults.shapes(shape = currentFloatingShape),
                        verticalAlignment = Alignment.CenterVertically,
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = currentContainerColor
                        ),
                        leadingContent = {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = null,
                                    tint = currentHandleTint
                                )
                            }
                        },
                        content = {
                            Text(
                                text = activeCategory,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (p > 0.5f) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                            alpha = trailingAlpha
                                        ),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error.copy(
                                            alpha = trailingAlpha
                                        ),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .offset { IntOffset(0, floatingYAnim.value.roundToInt()) }
                            .scale(currentScale)
                            .shadow(
                                elevation = currentElevation,
                                shape = currentFloatingShape
                            )
                            .zIndex(100f)
                    )
                }
            }
        }
    }

    // 新增分类对话框
    if (showAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showAddCategoryDialog = false },
            title = { Text(stringResource(R.string.bookshelf_add_category_title)) },
            text = {
                OutlinedTextField(
                    value = addCategoryInput,
                    onValueChange = { addCategoryInput = it },
                    label = { Text(stringResource(R.string.bookshelf_add_category_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = addCategoryInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onAction(CategoryManagementAction.AddCategory(trimmed))
                            if (trimmed !in localCategories) {
                                localCategories = localCategories + trimmed
                            }
                        }
                        addCategoryInput = ""
                        showAddCategoryDialog = false
                    },
                    enabled = addCategoryInput.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        addCategoryInput = ""
                        showAddCategoryDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // 重命名分类对话框
    categoryToRename?.let { target ->
        AlertDialog(
            onDismissRequest = { categoryToRename = null },
            title = { Text(stringResource(R.string.bookshelf_settings_category_rename_title)) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text(stringResource(R.string.bookshelf_add_category_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onAction(CategoryManagementAction.RenameCategory(target, trimmed))
                            localCategories = localCategories.map { if (it == target) trimmed else it }
                        }
                        categoryToRename = null
                    },
                    enabled = renameInput.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { categoryToRename = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // 删除分类确认对话框
    categoryToDelete?.let { target ->
        AperireConfirmDialog(
            title = stringResource(R.string.bookshelf_settings_category_delete_title),
            message = stringResource(R.string.bookshelf_settings_category_delete_confirm, target),
            icon = Icons.Default.Delete,
            isDestructive = true,
            confirmText = stringResource(R.string.action_delete),
            onConfirm = {
                onAction(CategoryManagementAction.DeleteCategory(target))
                localCategories = localCategories.filter { it != target }
                categoryToDelete = null
            },
            onDismiss = { categoryToDelete = null }
        )
    }
}

@Preview(name = "Category Management Preview", showBackground = true)
@Composable
private fun CategoryManagementContentPreview() {
    AperireTheme {
        CategoryManagementContent(
            categories = listOf("科幻", "悬疑", "轻小说"),
            onAction = {}
        )
    }
}

