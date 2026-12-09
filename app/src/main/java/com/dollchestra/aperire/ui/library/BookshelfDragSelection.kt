package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private const val DRAG_SELECT_HEADER_ITEM_COUNT = 1
private val DRAG_SELECT_EDGE_EXTENSION = 48.dp
private const val DRAG_SELECT_MAX_EDGE_ZONE_FRACTION = 0.28f
private val DRAG_SELECT_MIN_AUTO_SCROLL_SPEED = 140.dp
private val DRAG_SELECT_MAX_AUTO_SCROLL_SPEED = 1200.dp
private const val DRAG_SELECT_MAX_FRAME_DT_SEC = 0.05f
private const val DRAG_SELECT_MIN_SCROLL_CONSUMED_PX = 0.5f
private const val DRAG_SELECT_AUTO_SCROLL_SLOP_RATIO = 0.6f
private const val DRAG_SELECT_ROW_TOLERANCE_PX = 1f

internal enum class BookshelfDragSelectionMode {
    Add,
    Remove,
}

internal data class DragSelectItemBounds(
    val dataIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

internal data class DragSelectionSession(
    val anchorIndex: Int,
    val currentIndex: Int,
    val baseSelection: Set<Long>,
    val mode: BookshelfDragSelectionMode,
    val anchorPointerId: PointerId,
    val startPointerPosition: Offset,
    val hasMovedPastSlop: Boolean = false,
)

@Stable
internal class BookshelfDragSelectionController {
    var session by mutableStateOf<DragSelectionSession?>(null)
        private set

    var activePointerId: PointerId? = null
        internal set

    var latestPointerPosition: Offset = Offset.Zero
        internal set

    var containerSize: IntSize = IntSize.Zero
        internal set

    var autoScrollVelocityPxPerSec by mutableFloatStateOf(0f)
        private set

    val isActive: Boolean
        get() = session != null

    val isAutoScrollEligible: Boolean
        get() = session?.hasMovedPastSlop == true

    val autoScrollDirection: Int
        get() = when {
            autoScrollVelocityPxPerSec < 0f -> -1
            autoScrollVelocityPxPerSec > 0f -> 1
            else -> 0
        }

    fun startFromLongPress(
        anchorIndex: Int,
        items: List<BookshelfDisplayItem>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onDragActiveChange: (Boolean) -> Unit,
    ): Boolean {
        val anchorItem = items.getOrNull(anchorIndex) ?: return false
        val anchorBookIds = extractDisplayItemBookIds(anchorItem)
        if (anchorBookIds.isEmpty()) return false

        val mode = resolveDragSelectionMode(anchorItem, currentSelection)
        val initialSelection = computeDragRangeSelection(
            items = items,
            anchorIndex = anchorIndex,
            targetIndex = anchorIndex,
            baseSelection = currentSelection,
            mode = mode,
        )
        onSelectionChange(initialSelection)

        val pointerId = activePointerId ?: return false
        session = DragSelectionSession(
            anchorIndex = anchorIndex,
            currentIndex = anchorIndex,
            baseSelection = currentSelection,
            mode = mode,
            anchorPointerId = pointerId,
            startPointerPosition = latestPointerPosition,
            hasMovedPastSlop = false,
        )
        onDragActiveChange(true)
        return true
    }

    fun updatePointer(
        position: Offset,
        dragActivationSlopPx: Float,
        items: List<BookshelfDisplayItem>,
        visibleBounds: List<DragSelectItemBounds>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onItemCross: () -> Unit,
        computeAutoScrollVelocity: (Float) -> Float = { 0f },
    ) {
        val active = session ?: return
        latestPointerPosition = position

        var hasMoved = active.hasMovedPastSlop
        if (!hasMoved) {
            val delta = position - active.startPointerPosition
            if (delta.getDistanceSquared() >= dragActivationSlopPx * dragActivationSlopPx) {
                hasMoved = true
            }
        }

        val hitIndex = resolveHitDataIndex(
            pointerX = position.x,
            pointerY = position.y,
            visibleItems = visibleBounds,
        )
        val targetIndex = hitIndex?.coerceIn(0, items.lastIndex.coerceAtLeast(0)) ?: active.currentIndex
        if (targetIndex != active.anchorIndex) {
            hasMoved = true
        }

        if (hasMoved != active.hasMovedPastSlop || targetIndex != active.currentIndex) {
            session = active.copy(
                currentIndex = targetIndex,
                hasMovedPastSlop = hasMoved,
            )
        }
        autoScrollVelocityPxPerSec = if (hasMoved) computeAutoScrollVelocity(position.y) else 0f

        if (targetIndex != active.currentIndex && items.isNotEmpty()) {
            val nextSelection = computeDragRangeSelection(
                items = items,
                anchorIndex = active.anchorIndex.coerceIn(0, items.lastIndex),
                targetIndex = targetIndex,
                baseSelection = active.baseSelection,
                mode = active.mode,
            )
            if (nextSelection != currentSelection) {
                onSelectionChange(nextSelection)
                onItemCross()
            }
        }
    }

    fun refreshSelectionAfterScroll(
        items: List<BookshelfDisplayItem>,
        visibleBounds: List<DragSelectItemBounds>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onItemCross: () -> Unit,
    ) {
        val active = session ?: return
        if (items.isEmpty()) return
        val hitIndex = resolveHitDataIndex(
            pointerX = latestPointerPosition.x,
            pointerY = latestPointerPosition.y,
            visibleItems = visibleBounds,
        ) ?: return
        val targetIndex = hitIndex.coerceIn(0, items.lastIndex)
        if (targetIndex == active.currentIndex) return

        session = active.copy(currentIndex = targetIndex)
        val nextSelection = computeDragRangeSelection(
            items = items,
            anchorIndex = active.anchorIndex.coerceIn(0, items.lastIndex),
            targetIndex = targetIndex,
            baseSelection = active.baseSelection,
            mode = active.mode,
        )
        if (nextSelection != currentSelection) {
            onSelectionChange(nextSelection)
            onItemCross()
        }
    }

    fun finish(onDragActiveChange: (Boolean) -> Unit) {
        autoScrollVelocityPxPerSec = 0f
        if (session != null) {
            session = null
            onDragActiveChange(false)
        }
    }
}

@Composable
internal fun rememberBookshelfDragSelectionController(
    onDragActiveChange: (Boolean) -> Unit,
): BookshelfDragSelectionController {
    val controller = remember { BookshelfDragSelectionController() }
    val currentOnDragActiveChange by rememberUpdatedState(onDragActiveChange)
    DisposableEffect(controller) {
        onDispose {
            controller.finish(currentOnDragActiveChange)
        }
    }
    return controller
}

internal class BookshelfDragSelectBinding(
    val controller: BookshelfDragSelectionController,
    val itemsProvider: () -> List<BookshelfDisplayItem>,
    val selectionProvider: () -> Set<Long>,
    val visibleBoundsProvider: () -> List<DragSelectItemBounds>,
    val computeAutoScrollVelocity: (Float) -> Float,
    val onSelectionChange: (Set<Long>) -> Unit,
    val onDragActiveChange: (Boolean) -> Unit,
    val onItemCross: () -> Unit,
)

@Composable
internal fun rememberBookshelfDragSelectBinding(
    controller: BookshelfDragSelectionController,
    items: List<BookshelfDisplayItem>,
    selectedBookIds: Set<Long>,
    usesGridContainer: Boolean,
    gridState: LazyGridState,
    listState: LazyListState,
    containerContentPadding: PaddingValues,
    viewportTopInsetPx: Float,
    viewportBottomInsetPx: Float,
    onSelectionChange: (Set<Long>) -> Unit,
    onDragActiveChange: (Boolean) -> Unit,
    onItemCross: () -> Unit,
): BookshelfDragSelectBinding {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val leftPaddingPx = with(density) {
        containerContentPadding.calculateLeftPadding(layoutDirection).toPx()
    }
    val edgeExtensionPx = with(density) { DRAG_SELECT_EDGE_EXTENSION.toPx() }
    val minSpeedPxPerSec = with(density) { DRAG_SELECT_MIN_AUTO_SCROLL_SPEED.toPx() }
    val maxSpeedPxPerSec = with(density) { DRAG_SELECT_MAX_AUTO_SCROLL_SPEED.toPx() }

    val currentItems by rememberUpdatedState(items)
    val currentSelection by rememberUpdatedState(selectedBookIds)
    val currentUsesGrid by rememberUpdatedState(usesGridContainer)
    val currentLeftPaddingPx by rememberUpdatedState(leftPaddingPx)
    val currentViewportTopInsetPx by rememberUpdatedState(viewportTopInsetPx)
    val currentViewportBottomInsetPx by rememberUpdatedState(viewportBottomInsetPx)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)
    val currentOnDragActiveChange by rememberUpdatedState(onDragActiveChange)
    val currentOnItemCross by rememberUpdatedState(onItemCross)

    val visibleBoundsProvider = remember(controller, gridState, listState) {
        {
            if (currentUsesGrid) {
                extractVisibleGridBounds(
                    gridState = gridState,
                    leftContentPaddingPx = currentLeftPaddingPx,
                    headerItemCount = DRAG_SELECT_HEADER_ITEM_COUNT,
                )
            } else {
                extractVisibleListBounds(
                    listState = listState,
                    containerWidthPx = controller.containerSize.width.toFloat(),
                    headerItemCount = DRAG_SELECT_HEADER_ITEM_COUNT,
                )
            }
        }
    }

    val computeVelocityForPointerY = remember(controller, edgeExtensionPx, minSpeedPxPerSec, maxSpeedPxPerSec) {
        { pointerY: Float ->
            computeEdgeAutoScrollVelocity(
                pointerY = pointerY,
                containerHeightPx = controller.containerSize.height.toFloat(),
                topInsetPx = currentViewportTopInsetPx,
                bottomInsetPx = currentViewportBottomInsetPx,
                edgeExtensionPx = edgeExtensionPx,
                minSpeedPxPerSec = minSpeedPxPerSec,
                maxSpeedPxPerSec = maxSpeedPxPerSec,
            )
        }
    }

    val currentVisibleBoundsProvider by rememberUpdatedState(visibleBoundsProvider)
    val currentComputeVelocity by rememberUpdatedState(computeVelocityForPointerY)

    LaunchedEffect(controller, controller.autoScrollDirection, usesGridContainer, gridState, listState) {
        if (controller.autoScrollDirection == 0) return@LaunchedEffect
        val scrollable: ScrollableState = if (usesGridContainer) gridState else listState
        runDragSelectAutoScrollLoop(
            controller = controller,
            scrollable = scrollable,
            onScrolled = {
                controller.refreshSelectionAfterScroll(
                    items = currentItems,
                    visibleBounds = visibleBoundsProvider(),
                    currentSelection = currentSelection,
                    onSelectionChange = currentOnSelectionChange,
                    onItemCross = currentOnItemCross,
                )
            },
        )
    }

    return remember(controller) {
        BookshelfDragSelectBinding(
            controller = controller,
            itemsProvider = { currentItems },
            selectionProvider = { currentSelection },
            visibleBoundsProvider = { currentVisibleBoundsProvider() },
            computeAutoScrollVelocity = { pointerY -> currentComputeVelocity(pointerY) },
            onSelectionChange = { currentOnSelectionChange(it) },
            onDragActiveChange = { currentOnDragActiveChange(it) },
            onItemCross = { currentOnItemCross() },
        )
    }
}

internal fun Modifier.bookshelfDragSelect(
    binding: BookshelfDragSelectBinding,
): Modifier = this
    .onSizeChanged { binding.controller.containerSize = it }
    .pointerInput(binding.controller) {
        val dragActivationSlopPx = viewConfiguration.touchSlop * DRAG_SELECT_AUTO_SCROLL_SLOP_RATIO
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                handleDragSelectPointerEvent(
                    event = event,
                    controller = binding.controller,
                    dragActivationSlopPx = dragActivationSlopPx,
                    items = binding.itemsProvider(),
                    visibleBoundsProvider = binding.visibleBoundsProvider,
                    currentSelection = binding.selectionProvider(),
                    onSelectionChange = binding.onSelectionChange,
                    onDragActiveChange = binding.onDragActiveChange,
                    onItemCross = binding.onItemCross,
                    computeAutoScrollVelocity = binding.computeAutoScrollVelocity,
                )
            }
        }
    }

private suspend fun runDragSelectAutoScrollLoop(
    controller: BookshelfDragSelectionController,
    scrollable: ScrollableState,
    onScrolled: () -> Unit,
) {
    var lastFrameNanos = 0L
    var shouldContinue = true
    while (shouldContinue && controller.autoScrollDirection != 0) {
        val frameNanos = withFrameNanos { it }
        val dtSec = if (lastFrameNanos == 0L) {
            0f
        } else {
            ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                .coerceIn(0f, DRAG_SELECT_MAX_FRAME_DT_SEC)
        }
        lastFrameNanos = frameNanos
        val velocityPxPerSec = controller.autoScrollVelocityPxPerSec
        val canScroll = (velocityPxPerSec < 0f && scrollable.canScrollBackward) ||
            (velocityPxPerSec > 0f && scrollable.canScrollForward)
        if (!canScroll) {
            shouldContinue = false
        } else if (dtSec > 0f) {
            val consumed = scrollable.scrollBy(velocityPxPerSec * dtSec)
            if (abs(consumed) >= DRAG_SELECT_MIN_SCROLL_CONSUMED_PX) {
                onScrolled()
            }
        }
    }
}

private fun handleDragSelectPointerEvent(
    event: PointerEvent,
    controller: BookshelfDragSelectionController,
    dragActivationSlopPx: Float,
    items: List<BookshelfDisplayItem>,
    visibleBoundsProvider: () -> List<DragSelectItemBounds>,
    currentSelection: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    onDragActiveChange: (Boolean) -> Unit,
    onItemCross: () -> Unit,
    computeAutoScrollVelocity: (Float) -> Float,
) {
    val activeSession = controller.session
    if (activeSession == null) {
        trackIdlePointer(event, controller)
        return
    }

    // 激活态下在 Initial 阶段消费全部指针，避免列表滚动、分类横滑与下拉刷新抢占连选手势。
    val anchorChange = event.changes.firstOrNull { it.id == activeSession.anchorPointerId }
    for (change in event.changes) {
        change.consume()
    }
    if (anchorChange == null || !anchorChange.pressed) {
        controller.activePointerId = null
        controller.finish(onDragActiveChange)
    } else {
        controller.updatePointer(
            position = anchorChange.position,
            dragActivationSlopPx = dragActivationSlopPx,
            items = items,
            visibleBounds = visibleBoundsProvider(),
            currentSelection = currentSelection,
            onSelectionChange = onSelectionChange,
            onItemCross = onItemCross,
            computeAutoScrollVelocity = computeAutoScrollVelocity,
        )
    }
}

private fun trackIdlePointer(
    event: PointerEvent,
    controller: BookshelfDragSelectionController,
) {
    val tracked = controller.activePointerId?.let { id ->
        event.changes.firstOrNull { it.id == id }
    }
    if (tracked != null) {
        controller.latestPointerPosition = tracked.position
        if (!tracked.pressed) {
            controller.activePointerId = null
        }
    } else {
        val firstPressed = event.changes.firstOrNull { it.pressed }
        controller.activePointerId = firstPressed?.id
        if (firstPressed != null) {
            controller.latestPointerPosition = firstPressed.position
        }
    }
}

internal fun extractDisplayItemBookIds(item: BookshelfDisplayItem): Set<Long> = when (item) {
    is BookshelfDisplayItem.SingleBook -> setOf(item.book.id)
    is BookshelfDisplayItem.Group -> item.group.books.mapTo(HashSet()) { it.id }
    is BookshelfDisplayItem.SectionHeader -> emptySet()
}

internal fun resolveDragSelectionMode(
    anchorItem: BookshelfDisplayItem,
    currentSelection: Set<Long>,
): BookshelfDragSelectionMode {
    val anchorBookIds = extractDisplayItemBookIds(anchorItem)
    if (anchorBookIds.isEmpty()) return BookshelfDragSelectionMode.Add
    val allSelected = anchorBookIds.all { it in currentSelection }
    return if (allSelected) BookshelfDragSelectionMode.Remove else BookshelfDragSelectionMode.Add
}

internal fun computeDragRangeSelection(
    items: List<BookshelfDisplayItem>,
    anchorIndex: Int,
    targetIndex: Int,
    baseSelection: Set<Long>,
    mode: BookshelfDragSelectionMode,
): Set<Long> {
    if (items.isEmpty()) return baseSelection
    val start = min(anchorIndex, targetIndex).coerceIn(0, items.lastIndex)
    val end = max(anchorIndex, targetIndex).coerceIn(0, items.lastIndex)
    val rangeIds = HashSet<Long>()
    for (index in start..end) {
        when (val item = items[index]) {
            is BookshelfDisplayItem.SingleBook -> rangeIds.add(item.book.id)
            is BookshelfDisplayItem.Group -> item.group.books.forEach { rangeIds.add(it.id) }
            is BookshelfDisplayItem.SectionHeader -> Unit
        }
    }
    if (rangeIds.isEmpty()) return baseSelection
    return when (mode) {
        BookshelfDragSelectionMode.Add -> baseSelection + rangeIds
        BookshelfDragSelectionMode.Remove -> baseSelection - rangeIds
    }
}

internal fun resolveHitDataIndex(
    pointerX: Float,
    pointerY: Float,
    visibleItems: List<DragSelectItemBounds>,
): Int? {
    if (visibleItems.isEmpty()) return null

    var minDistY = Float.POSITIVE_INFINITY
    for (item in visibleItems) {
        val distY = axisDistance(pointerY, item.top, item.bottom)
        if (distY == 0f && pointerX in item.left..item.right) {
            return item.dataIndex
        }
        if (distY < minDistY) {
            minDistY = distY
        }
    }

    var bestItem: DragSelectItemBounds? = null
    var bestDistX = Float.POSITIVE_INFINITY
    var bestCenterDistX = Float.POSITIVE_INFINITY
    for (item in visibleItems) {
        val distY = axisDistance(pointerY, item.top, item.bottom)
        if (distY > minDistY + DRAG_SELECT_ROW_TOLERANCE_PX) continue
        val distX = axisDistance(pointerX, item.left, item.right)
        val centerDistX = abs(pointerX - (item.left + item.right) * 0.5f)
        if (distX < bestDistX || (distX == bestDistX && centerDistX < bestCenterDistX)) {
            bestItem = item
            bestDistX = distX
            bestCenterDistX = centerDistX
        }
    }
    return bestItem?.dataIndex
}

internal fun computeEdgeAutoScrollVelocity(
    pointerY: Float,
    containerHeightPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    edgeExtensionPx: Float,
    minSpeedPxPerSec: Float,
    maxSpeedPxPerSec: Float,
): Float {
    if (containerHeightPx <= 0f) return 0f

    val maxEdgeZonePx = containerHeightPx * DRAG_SELECT_MAX_EDGE_ZONE_FRACTION
    val topThreshold = (topInsetPx + edgeExtensionPx).coerceIn(1f, maxEdgeZonePx)
    val bottomZoneHeight = (bottomInsetPx + edgeExtensionPx).coerceIn(1f, maxEdgeZonePx)
    val bottomThreshold = containerHeightPx - bottomZoneHeight

    if (pointerY < topThreshold) {
        val fraction = ((topThreshold - pointerY) / topThreshold).coerceIn(0f, 1f)
        return -lerp(minSpeedPxPerSec, maxSpeedPxPerSec, fraction.pow(1.5f))
    }
    if (pointerY > bottomThreshold) {
        val fraction = ((pointerY - bottomThreshold) / bottomZoneHeight).coerceIn(0f, 1f)
        return lerp(minSpeedPxPerSec, maxSpeedPxPerSec, fraction.pow(1.5f))
    }
    return 0f
}

private fun extractVisibleGridBounds(
    gridState: LazyGridState,
    leftContentPaddingPx: Float,
    headerItemCount: Int,
): List<DragSelectItemBounds> {
    val layoutInfo = gridState.layoutInfo
    val beforePadding = layoutInfo.beforeContentPadding.toFloat()
    val visible = layoutInfo.visibleItemsInfo
    val result = ArrayList<DragSelectItemBounds>(visible.size)
    for (info in visible) {
        val dataIndex = info.index - headerItemCount
        if (dataIndex < 0) continue
        val left = leftContentPaddingPx + info.offset.x.toFloat()
        val top = beforePadding + info.offset.y.toFloat()
        result.add(
            DragSelectItemBounds(
                dataIndex = dataIndex,
                left = left,
                top = top,
                right = left + info.size.width.toFloat(),
                bottom = top + info.size.height.toFloat(),
            )
        )
    }
    return result
}

private fun extractVisibleListBounds(
    listState: LazyListState,
    containerWidthPx: Float,
    headerItemCount: Int,
): List<DragSelectItemBounds> {
    val layoutInfo = listState.layoutInfo
    val beforePadding = layoutInfo.beforeContentPadding.toFloat()
    val visible = layoutInfo.visibleItemsInfo
    val result = ArrayList<DragSelectItemBounds>(visible.size)
    for (info in visible) {
        val dataIndex = info.index - headerItemCount
        if (dataIndex < 0) continue
        val top = beforePadding + info.offset.toFloat()
        result.add(
            DragSelectItemBounds(
                dataIndex = dataIndex,
                left = 0f,
                top = top,
                right = containerWidthPx,
                bottom = top + info.size.toFloat(),
            )
        )
    }
    return result
}

private fun axisDistance(value: Float, minBound: Float, maxBound: Float): Float = when {
    value < minBound -> minBound - value
    value > maxBound -> value - maxBound
    else -> 0f
}
