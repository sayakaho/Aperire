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
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveEmptyState
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.CreateCategoryDialog
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.kit.segmentedListItemShapes
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape

import androidx.compose.ui.tooling.preview.Preview
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

sealed interface CategoryManagementAction {
    data class AddCategory(val name: String) : CategoryManagementAction
    data class RenameCategory(val oldName: String, val newName: String) : CategoryManagementAction
    data class DeleteCategory(val name: String) : CategoryManagementAction
    data class MoveCategory(val fromIndex: Int, val toIndex: Int) : CategoryManagementAction
    data object NavigateBack : CategoryManagementAction
}

private sealed interface CategoryManagementDialog {
    data object Add : CategoryManagementDialog
    data class Rename(val category: String, val input: String) : CategoryManagementDialog
    data class Delete(val category: String) : CategoryManagementDialog
}

sealed interface CategoryDragState {
    data object Idle : CategoryDragState

    data class Dragging(
        val category: String,
        val initialIndex: Int,
        val currentIndex: Int,
        val initialTopY: Float,
        val dragOffsetY: Float = 0f
    ) : CategoryDragState {
        val currentFloatingY: Float
            get() = initialTopY + dragOffsetY
    }

    data class Settling(
        val category: String,
        val initialIndex: Int,
        val targetIndex: Int,
        val initialTopY: Float,
        val targetTopY: Float
    ) : CategoryDragState

    val activeCategory: String?
        get() = when (this) {
            is Dragging -> category
            is Settling -> category
            Idle -> null
        }

    val isActive: Boolean
        get() = this !is Idle

    val isSettling: Boolean
        get() = this is Settling
}

@Stable
class CategoryReorderState(
    initialCategories: List<String>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
) {
    var localCategories by mutableStateOf(initialCategories)
        internal set

    var dragState by mutableStateOf<CategoryDragState>(CategoryDragState.Idle)
        internal set

    var animationJob: Job? = null
        internal set

    val isDragging: Boolean
        get() = dragState is CategoryDragState.Dragging

    val isSettling: Boolean
        get() = dragState is CategoryDragState.Settling

    val isActive: Boolean
        get() = dragState !is CategoryDragState.Idle

    val activeCategory: String?
        get() = dragState.activeCategory

    fun syncExternalCategories(categories: List<String>) {
        if (!isActive) {
            localCategories = categories
        }
    }

    fun startDrag(
        category: String,
        startY: Float,
        onAnimateLift: (suspend CoroutineScope.() -> Unit)? = null
    ): Boolean {
        if (isActive) return false
        val index = localCategories.indexOf(category)
        if (index == -1) return false

        animationJob?.cancel()
        dragState = CategoryDragState.Dragging(
            category = category,
            initialIndex = index,
            currentIndex = index,
            initialTopY = startY,
            dragOffsetY = 0f
        )

        if (onAnimateLift != null) {
            val liftJob = scope.launch {
                try {
                    onAnimateLift(this)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    cancelDrag()
                } finally {
                    if (animationJob === coroutineContext[Job]) {
                        animationJob = null
                    }
                }
            }
            if (liftJob.isActive) {
                animationJob = liftJob
            }
        }
        return true
    }

    fun onDragDelta(dragAmountY: Float, totalSlotHeightPx: Float): Boolean {
        val current = dragState as? CategoryDragState.Dragging ?: return false
        val newOffsetY = current.dragOffsetY + dragAmountY

        val slotDelta = if (totalSlotHeightPx > 0f) {
            (newOffsetY / totalSlotHeightPx).roundToInt()
        } else {
            0
        }
        val newTarget = (current.initialIndex + slotDelta).coerceIn(0, localCategories.size - 1)
        val slotChanged = newTarget != current.currentIndex

        if (slotChanged) {
            val updated = localCategories.toMutableList()
            val itemIdx = updated.indexOf(current.category)
            if (itemIdx != -1 && itemIdx != newTarget) {
                val item = updated.removeAt(itemIdx)
                updated.add(newTarget, item)
                localCategories = updated
            }
        }

        dragState = current.copy(
            dragOffsetY = newOffsetY,
            currentIndex = newTarget
        )
        return slotChanged
    }

    fun onDragEnd(
        targetTopY: Float,
        onMove: (fromIndex: Int, toIndex: Int) -> Unit,
        onAnimateSettle: (suspend CoroutineScope.() -> Unit)? = null
    ) {
        val current = dragState as? CategoryDragState.Dragging ?: run {
            cancelDrag()
            return
        }

        animationJob?.cancel()
        val settling = CategoryDragState.Settling(
            category = current.category,
            initialIndex = current.initialIndex,
            targetIndex = current.currentIndex,
            initialTopY = current.initialTopY,
            targetTopY = targetTopY
        )
        dragState = settling

        val fromIndex = current.initialIndex
        val toIndex = current.currentIndex

        val job = scope.launch {
            try {
                onAnimateSettle?.invoke(this)
                if (fromIndex != toIndex) {
                    onMove(fromIndex, toIndex)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (dragState === settling) {
                    dragState = CategoryDragState.Idle
                }
                if (animationJob === coroutineContext[Job]) {
                    animationJob = null
                }
            }
        }
        if (job.isActive) {
            animationJob = job
        }
    }

    fun cancelDrag(onResetVisuals: (() -> Unit)? = null) {
        val current = dragState
        val job = animationJob
        animationJob = null
        job?.cancel()

        when (current) {
            is CategoryDragState.Dragging -> {
                if (current.currentIndex != current.initialIndex) {
                    revertCategoryPosition(current.category, current.initialIndex)
                }
            }
            is CategoryDragState.Settling -> {
                if (current.targetIndex != current.initialIndex) {
                    revertCategoryPosition(current.category, current.initialIndex)
                }
            }
            CategoryDragState.Idle -> Unit
        }

        dragState = CategoryDragState.Idle
        onResetVisuals?.invoke()
    }

    fun cancelAndReset() {
        cancelDrag()
    }

    private fun revertCategoryPosition(category: String, originalIndex: Int) {
        val updated = localCategories.toMutableList()
        val currentIdx = updated.indexOf(category)
        if (currentIdx != -1 && currentIdx != originalIndex) {
            val item = updated.removeAt(currentIdx)
            val safeOriginal = originalIndex.coerceIn(0, updated.size)
            updated.add(safeOriginal, item)
            localCategories = updated
        }
    }

    fun addLocalCategory(name: String) {
        if (name !in localCategories) {
            localCategories = localCategories + name
        }
    }

    fun renameLocalCategory(oldName: String, newName: String) {
        localCategories = if (newName in localCategories) {
            localCategories.filter { it != oldName }
        } else {
            localCategories.map { if (it == oldName) newName else it }
        }
    }

    fun deleteLocalCategory(name: String) {
        localCategories = localCategories.filter { it != name }
    }
}

@Composable
fun rememberCategoryReorderState(
    categories: List<String>,
    scope: CoroutineScope = rememberCoroutineScope()
): CategoryReorderState {
    val state = remember(scope) {
        CategoryReorderState(
            initialCategories = categories,
            scope = scope
        )
    }
    LaunchedEffect(categories) {
        state.syncExternalCategories(categories)
    }
    return state
}

/**
 * 自定义图书分类管理全屏界面。
 */
@Composable
fun CategoryManagementScreen(
    viewModel: BookshelfSettingsViewModel,
    onBack: () -> Unit
) {
    val categories by viewModel.categories.collectAsState()

    CategoryManagementContent(
        categories = categories,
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
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 互斥对话框状态
    var activeDialog by remember { mutableStateOf<CategoryManagementDialog?>(null) }

    val reorderState = rememberCategoryReorderState(categories = categories, scope = coroutineScope)

    LaunchedEffect(activeDialog) {
        if (activeDialog != null) {
            reorderState.cancelAndReset()
        }
    }

    DisposableEffect(reorderState) {
        onDispose {
            reorderState.cancelAndReset()
        }
    }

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
        title = stringResource(R.string.bookshelf_settings_manage_categories),
        onBack = { onAction(CategoryManagementAction.NavigateBack) },
        modifier = modifier,
        contentBottomSpacing = 88.dp,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { activeDialog = CategoryManagementDialog.Add },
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
    ) { contentPadding ->
        if (reorderState.localCategories.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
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
                    .onGloballyPositioned { containerCoordinates = it }
            ) {
                // 1. 列表主体：包含常规项与在 targetDropIndex 处无边框半透明占位槽
                LazyColumn(
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = reorderState.localCategories,
                        key = { _, category -> category }
                    ) { index, category ->
                        val activeCategory = reorderState.activeCategory
                        val isBeingDragged = category == activeCategory
                        val slotBaseShape = segmentedShape(index = index, count = reorderState.localCategories.size)
                        val slotListItemShapes = segmentedListItemShapes(index = index, count = reorderState.localCategories.size)

                        // 严密相邻粘滞模型计算（仅影响紧邻的上方 item 与下方 item，范围收窄至约半身位）
                        val currentSlotIndex = if (activeCategory != null) reorderState.localCategories.indexOf(activeCategory) else -1
                        val isNeighborAbove = activeCategory != null && !isBeingDragged && currentSlotIndex != -1 && index == currentSlotIndex - 1
                        val isNeighborBelow = activeCategory != null && !isBeingDragged && currentSlotIndex != -1 && index == currentSlotIndex + 1

                        val initialDragIndex = when (val s = reorderState.dragState) {
                            is CategoryDragState.Dragging -> s.initialIndex
                            is CategoryDragState.Settling -> s.initialIndex
                            CategoryDragState.Idle -> -1
                        }
                        val initialItemTopY = when (val s = reorderState.dragState) {
                            is CategoryDragState.Dragging -> s.initialTopY
                            is CategoryDragState.Settling -> s.initialTopY
                            CategoryDragState.Idle -> 0f
                        }
                        val currentFloatingY = when (val s = reorderState.dragState) {
                            is CategoryDragState.Dragging -> s.currentFloatingY
                            is CategoryDragState.Settling -> floatingYAnim.value
                            CategoryDragState.Idle -> 0f
                        }

                        val currentSlotY = if (activeCategory != null) {
                            itemRelativeTopPositions[activeCategory]
                                ?: (initialItemTopY + (currentSlotIndex - initialDragIndex) * totalSlotHeightPx)
                        } else {
                            0f
                        }

                        // relativeFingerY: 悬浮卡片相对于当前占位插槽中心的相对垂直偏差
                        val relativeFingerY = if (reorderState.isActive && initialDragIndex != -1) {
                            currentFloatingY - currentSlotY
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
                                                        if (reorderState.isActive) return@detectDragGesturesAfterLongPress
                                                        val startIdx = reorderState.localCategories.indexOf(category)
                                                        if (startIdx == -1) return@detectDragGesturesAfterLongPress
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        val startY = itemRelativeTopPositions[category]
                                                            ?: (listTopPaddingPx + startIdx * totalSlotHeightPx)

                                                        reorderState.startDrag(
                                                            category = category,
                                                            startY = startY,
                                                            onAnimateLift = {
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
                                                        )
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        if (reorderState.dragState.activeCategory != category) return@detectDragGesturesAfterLongPress
                                                        change.consume()
                                                        val slotChanged = reorderState.onDragDelta(dragAmount.y, totalSlotHeightPx)
                                                        if (slotChanged) {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        if (reorderState.dragState.activeCategory != category) return@detectDragGesturesAfterLongPress
                                                        val dragging = reorderState.dragState as? CategoryDragState.Dragging ?: run {
                                                            reorderState.cancelDrag {
                                                                coroutineScope.launch { liftProgress.snapTo(0f) }
                                                            }
                                                            return@detectDragGesturesAfterLongPress
                                                        }

                                                        val targetY = itemRelativeTopPositions[dragging.category]
                                                            ?: (dragging.initialTopY + (dragging.currentIndex - dragging.initialIndex) * totalSlotHeightPx)

                                                        reorderState.onDragEnd(
                                                            targetTopY = targetY,
                                                            onMove = { fromIndex, toIndex ->
                                                                onAction(CategoryManagementAction.MoveCategory(fromIndex, toIndex))
                                                            },
                                                            onAnimateSettle = {
                                                                floatingYAnim.snapTo(dragging.currentFloatingY)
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
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        )
                                                    },
                                                    onDragCancel = {
                                                        if (reorderState.dragState.activeCategory != category) return@detectDragGesturesAfterLongPress
                                                        reorderState.cancelDrag(
                                                            onResetVisuals = {
                                                                coroutineScope.launch {
                                                                    liftProgress.snapTo(0f)
                                                                }
                                                            }
                                                        )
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
                                                activeDialog = CategoryManagementDialog.Rename(category, category)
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
                                            onClick = { activeDialog = CategoryManagementDialog.Delete(category) },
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
                val activeCategory = reorderState.activeCategory
                if (activeCategory != null) {
                    val p = liftProgress.value.coerceIn(0f, 1f)

                    val targetCount = reorderState.localCategories.size
                    val targetDropIndex = when (val s = reorderState.dragState) {
                        is CategoryDragState.Dragging -> s.currentIndex
                        is CategoryDragState.Settling -> s.targetIndex
                        CategoryDragState.Idle -> -1
                    }
                    val initialDragIndex = when (val s = reorderState.dragState) {
                        is CategoryDragState.Dragging -> s.initialIndex
                        is CategoryDragState.Settling -> s.initialIndex
                        CategoryDragState.Idle -> -1
                    }
                    val currentFloatingY = when (val s = reorderState.dragState) {
                        is CategoryDragState.Dragging -> s.currentFloatingY
                        is CategoryDragState.Settling -> floatingYAnim.value
                        CategoryDragState.Idle -> 0f
                    }

                    // 落位目标插槽与起始插槽的形状规范（在起飞与落位飞行时动态 Morph）
                    val targetIdx = targetDropIndex.coerceIn(0, (targetCount - 1).coerceAtLeast(0))
                    val targetTopCorner = if (targetCount <= 1 || targetIdx == 0) 16.dp else 4.dp
                    val targetBottomCorner = if (targetCount <= 1 || targetIdx == targetCount - 1) 16.dp else 4.dp

                    val initialIdx = initialDragIndex.coerceIn(0, (targetCount - 1).coerceAtLeast(0))
                    val initialTopCorner = if (targetCount <= 1 || initialIdx == 0) 16.dp else 4.dp
                    val initialBottomCorner = if (targetCount <= 1 || initialIdx == targetCount - 1) 16.dp else 4.dp

                    val activeTopCorner = if (reorderState.isSettling) targetTopCorner else initialTopCorner
                    val activeBottomCorner = if (reorderState.isSettling) targetBottomCorner else initialBottomCorner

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
                            .offset { IntOffset(0, currentFloatingY.roundToInt()) }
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

    // 互斥对话框展示
    when (val dialog = activeDialog) {
        CategoryManagementDialog.Add -> {
            CreateCategoryDialog(
                onDismiss = { activeDialog = null },
                onConfirm = { raw ->
                    val trimmed = raw.replace("\n", "").replace("\r", "").trim()
                    if (trimmed.isNotEmpty()) {
                        onAction(CategoryManagementAction.AddCategory(trimmed))
                        reorderState.addLocalCategory(trimmed)
                    }
                    activeDialog = null
                }
            )
        }
        is CategoryManagementDialog.Rename -> {
            var renameText by remember(dialog.category) { mutableStateOf(dialog.input) }
            AlertDialog(
                onDismissRequest = { activeDialog = null },
                title = { Text(stringResource(R.string.bookshelf_settings_category_rename_title)) },
                text = {
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text(stringResource(R.string.bookshelf_add_category_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val trimmed = renameText.replace("\n", "").replace("\r", "").trim()
                            if (trimmed.isNotEmpty() && trimmed != dialog.category) {
                                onAction(CategoryManagementAction.RenameCategory(dialog.category, trimmed))
                                reorderState.renameLocalCategory(dialog.category, trimmed)
                            }
                            activeDialog = null
                        },
                        enabled = renameText.replace("\n", "").replace("\r", "").isNotBlank()
                    ) {
                        Text(stringResource(R.string.action_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeDialog = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
        is CategoryManagementDialog.Delete -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_settings_category_delete_title),
                message = stringResource(R.string.bookshelf_settings_category_delete_confirm, dialog.category),
                icon = Icons.Default.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(CategoryManagementAction.DeleteCategory(dialog.category))
                    reorderState.deleteLocalCategory(dialog.category)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        null -> Unit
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

