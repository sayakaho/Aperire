package com.dollchestra.aperire.ui.library

import android.os.SystemClock
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.ui.components.cloud.CloudUploadDestinationSheet
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.ui.components.category.CategoryAssignmentDialog
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.category.MergeGroupsSheet
import com.dollchestra.aperire.ui.components.resolveDisplayName
import com.dollchestra.aperire.ui.components.resolveDisplayTitle
import com.dollchestra.aperire.ui.components.ungroupedSectionLabelRes
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.buildGroupBookDisplayItems
import com.dollchestra.aperire.domain.library.buildSubGroupDisplayItems
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.library.toAliasScope
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollerOverlay
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.DockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.FastScrollItemKind
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyGridFastScrollState
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyListFastScrollState
import com.dollchestra.aperire.ui.designsystem.kit.scrollToTopSmoothly
import com.dollchestra.aperire.ui.components.book.BookCard
import com.dollchestra.aperire.ui.components.book.BookCardDefaults
import com.dollchestra.aperire.ui.components.book.BookCardStyle
import com.dollchestra.aperire.ui.components.book.BookGroupCard
import com.dollchestra.aperire.ui.components.book.BookGroupSelection
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import java.io.File
import kotlin.math.roundToInt
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.components.currentJavaLocale
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.ACTIVITY_OFFSET_DP
import com.dollchestra.aperire.ui.navigation.ACTIVITY_TRANSITION_MILLIS
import com.dollchestra.aperire.ui.navigation.NavigationBackGestureHandler
import com.dollchestra.aperire.ui.navigation.computeAospVerticalShift
import com.dollchestra.aperire.ui.navigation.createAospGestureInterpolator
import com.dollchestra.aperire.ui.navigation.rememberAospEmphasizedEasing
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val BOOKSHELF_CONTENT_TOP_SPACING = 6.dp
private val BOOKSHELF_GRID_ITEM_SPACING = 12.dp
private val BOOKSHELF_LIST_ITEM_SPACING = 10.dp
private val BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT = AperireScaffoldDefaults.FeatherThreshold
private const val BOOKSHELF_TOP_ANCHOR_KEY = "_bookshelf_top_anchor"
internal const val BOOKSHELF_CATEGORY_PAGER_TEST_TAG = "bookshelf_category_pager"
private const val BOOKSHELF_CATEGORY_PAGER_SNAP_THRESHOLD = 0.35f
private const val BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON = 0.005f
private const val BOOKSHELF_REVEAL_DURATION_MS = 680
private const val BOOKSHELF_REVEAL_SCROLL_DISMISS_MS = 180
private val BOOKSHELF_REVEAL_EASING = CubicBezierEasing(0.30f, 0.05f, 0.65f, 1.0f)
private const val BOOKSHELF_REVEAL_COS = 0.5f
private const val BOOKSHELF_REVEAL_SIN = 0.8660254f
private const val BOOKSHELF_REVEAL_FEATHER_RATIO = 0.22f
private const val BOOKSHELF_REVEAL_BEAM_TRAIL_RATIO = 0.06f
private const val BOOKSHELF_REVEAL_BEAM_LEAD_RATIO = 0.05f
private const val BOOKSHELF_SHIMMER_DURATION_MS = 1100
private const val BOOKSHELF_SHIMMER_BAND_RATIO = 0.42f
private val SELECTION_DOCK_ITEM_GAP = 10.dp
private val SELECTION_DOCK_ACTION_WIDTH = 48.dp
private val SELECTION_DOCK_ACTION_HEIGHT = 44.dp
private val SELECTION_DOCK_BACK_SLIDE = 18.dp

sealed interface BookshelfAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : BookshelfAction
    data class OpenBookDetail(val bookId: Long) : BookshelfAction
    data object Refresh : BookshelfAction
    data class SelectCategory(val category: BookshelfCategory) : BookshelfAction
    data class AddCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null,
        val selectAfterCreate: Boolean = true
    ) : BookshelfAction
    data class SetBooksCategories(val bookIds: Set<Long>, val categoryIds: List<Long>) : BookshelfAction
    data class MergeGroups(
        val scope: GroupAliasScope,
        val canonicalName: String,
        val sourceNames: List<String>
    ) : BookshelfAction
    data class SetPinnedItems(
        val bookUuids: Set<String> = emptySet(),
        val groups: Set<BookshelfPinnedGroup> = emptySet(),
        val pinned: Boolean
    ) : BookshelfAction
    data class DeleteBooks(val bookIds: Set<Long>) : BookshelfAction
    data class SetViewMode(val viewMode: BookshelfViewMode) : BookshelfAction
    data class SetGroupBy(val groupBy: BookshelfGroupBy) : BookshelfAction
    data class SetSubGroupBy(val subGroupBy: BookshelfGroupBy) : BookshelfAction
    data class SetSubGroupStyle(val style: BookshelfSubGroupStyle) : BookshelfAction
    data class SetSortBy(val sortBy: BookshelfSortBy) : BookshelfAction
    data class SetSortOrder(val order: BookshelfSortOrder) : BookshelfAction
    data class SetRememberCategoryView(val enabled: Boolean) : BookshelfAction
    data class OpenPrimaryGroup(val group: BookGroup) : BookshelfAction
    data class OpenSecondaryGroup(val group: BookGroup) : BookshelfAction
    data object PopActiveGroup : BookshelfAction
    data object ClearSearchFilters : BookshelfAction
}

internal sealed interface BookshelfModal {
    data object None : BookshelfModal
    data object ViewOptionsBottomSheet : BookshelfModal

    data class AddCategoryDialog(val returnToSelectionIds: Set<Long>? = null) : BookshelfModal {
        init {
            require(returnToSelectionIds == null || returnToSelectionIds.isNotEmpty()) {
                "returnToSelectionIds must be null or non-empty"
            }
        }
    }

    data class CategoryAssignment(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "CategoryAssignment requires non-empty bookIds"
            }
        }
    }

    data class DeleteConfirm(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "DeleteConfirm requires non-empty bookIds"
            }
        }
    }

    data class UploadToCloud(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "UploadToCloud requires non-empty bookIds"
            }
        }
    }

    data class MergeGroups(
        val scope: GroupAliasScope,
        val groups: List<BookGroup>
    ) : BookshelfModal {
        init {
            require(groups.size >= 2) {
                "MergeGroups requires at least two groups"
            }
        }
    }
}

internal data class BookshelfInteractionState(
    val selectedBookIds: Set<Long> = emptySet(),
    val activeModal: BookshelfModal = BookshelfModal.None
) {
    val isInSelectionMode: Boolean get() = selectedBookIds.isNotEmpty()
}

internal fun BookshelfInteractionState.reconcile(
    validBookIds: Set<Long>
): BookshelfInteractionState {
    val prunedSelection = selectedBookIds.intersect(validBookIds)
    val reconciledModal = when (val modal = activeModal) {
        BookshelfModal.None -> BookshelfModal.None
        BookshelfModal.ViewOptionsBottomSheet -> {
            if (prunedSelection.isNotEmpty()) BookshelfModal.None else BookshelfModal.ViewOptionsBottomSheet
        }
        is BookshelfModal.AddCategoryDialog -> {
            val returnIds = modal.returnToSelectionIds
            if (returnIds == null) {
                modal
            } else if (prunedSelection.isEmpty()) {
                BookshelfModal.None
            } else {
                val validReturnIds = returnIds.intersect(validBookIds).intersect(prunedSelection)
                if (validReturnIds.isEmpty()) BookshelfModal.None
                else BookshelfModal.AddCategoryDialog(validReturnIds)
            }
        }
        is BookshelfModal.CategoryAssignment -> {
            val validModalIds = modal.bookIds.intersect(prunedSelection)
            if (validModalIds.isEmpty()) BookshelfModal.None else BookshelfModal.CategoryAssignment(validModalIds)
        }
        is BookshelfModal.DeleteConfirm -> {
            val validModalIds = modal.bookIds.intersect(prunedSelection)
            if (validModalIds.isEmpty()) BookshelfModal.None else BookshelfModal.DeleteConfirm(validModalIds)
        }
        is BookshelfModal.UploadToCloud -> {
            val validModalIds = modal.bookIds.intersect(prunedSelection)
            if (validModalIds.isEmpty()) BookshelfModal.None else BookshelfModal.UploadToCloud(validModalIds)
        }
        is BookshelfModal.MergeGroups -> {
            if (prunedSelection.isEmpty()) {
                BookshelfModal.None
            } else {
                val stillValid = modal.groups.all { group ->
                    group.books.isNotEmpty() && group.books.all { it.id in prunedSelection }
                }
                if (stillValid) modal else BookshelfModal.None
            }
        }
    }
    return BookshelfInteractionState(
        selectedBookIds = prunedSelection,
        activeModal = reconciledModal
    )
}

private fun BookshelfInteractionState.withUpdatedSelection(
    nextSelected: Set<Long>
): BookshelfInteractionState {
    val nextModal = when (val modal = activeModal) {
        BookshelfModal.None -> BookshelfModal.None
        BookshelfModal.ViewOptionsBottomSheet -> BookshelfModal.None
        is BookshelfModal.AddCategoryDialog -> {
            if (modal.returnToSelectionIds == null) modal else BookshelfModal.None
        }
        is BookshelfModal.CategoryAssignment,
        is BookshelfModal.DeleteConfirm,
        is BookshelfModal.UploadToCloud,
        is BookshelfModal.MergeGroups -> BookshelfModal.None
    }
    return BookshelfInteractionState(
        selectedBookIds = nextSelected,
        activeModal = nextModal
    )
}

internal fun BookshelfInteractionState.setSelectedBookIds(bookIds: Set<Long>): BookshelfInteractionState =
    withUpdatedSelection(bookIds)

internal fun BookshelfInteractionState.toggleBookSelection(bookId: Long): BookshelfInteractionState {
    val nextSelected = if (bookId in selectedBookIds) {
        selectedBookIds - bookId
    } else {
        selectedBookIds + bookId
    }
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.toggleGroupSelection(group: BookGroup): BookshelfInteractionState {
    val groupBookIds = group.books.map { it.id }.toSet()
    if (groupBookIds.isEmpty()) return this
    val allInGroupSelected = groupBookIds.all { it in selectedBookIds }
    val nextSelected = if (allInGroupSelected) {
        selectedBookIds - groupBookIds
    } else {
        selectedBookIds + groupBookIds
    }
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.toggleSelectAll(targetBooks: List<Book>): BookshelfInteractionState {
    val targetIds = targetBooks.map { it.id }.toSet()
    if (targetIds.isEmpty()) return clearSelection()
    val allSelected = targetIds.all { it in selectedBookIds }
    val nextSelected = if (allSelected) emptySet() else targetIds
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.clearSelection(): BookshelfInteractionState =
    withUpdatedSelection(emptySet())

internal fun BookshelfInteractionState.openViewOptionsBottomSheet(): BookshelfInteractionState {
    if (isInSelectionMode) return this
    return copy(activeModal = BookshelfModal.ViewOptionsBottomSheet)
}

internal fun BookshelfInteractionState.openAddCategoryDialog(): BookshelfInteractionState {
    return copy(activeModal = BookshelfModal.AddCategoryDialog(returnToSelectionIds = null))
}

internal fun BookshelfInteractionState.openCategoryAssignment(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.CategoryAssignment(snapshot)
    )
}

internal fun BookshelfInteractionState.openDeleteConfirm(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.DeleteConfirm(snapshot)
    )
}

internal fun BookshelfInteractionState.openUploadToCloud(
    localBookIds: Set<Long>
): BookshelfInteractionState {
    val snapshot = selectedBookIds.intersect(localBookIds)
    if (snapshot.isEmpty()) return this
    return copy(activeModal = BookshelfModal.UploadToCloud(snapshot))
}

internal fun BookshelfInteractionState.openMergeGroups(
    scope: GroupAliasScope,
    groups: List<BookGroup>
): BookshelfInteractionState {
    if (groups.size < 2 || selectedBookIds.isEmpty()) return this
    return copy(activeModal = BookshelfModal.MergeGroups(scope = scope, groups = groups))
}

internal fun BookshelfInteractionState.openAddCategoryFromAssignment(): BookshelfInteractionState {
    val assignment = activeModal as? BookshelfModal.CategoryAssignment ?: return this
    val returnIds = assignment.bookIds.intersect(selectedBookIds)
    if (returnIds.isEmpty()) return clearSelection()
    return copy(activeModal = BookshelfModal.AddCategoryDialog(returnToSelectionIds = returnIds))
}

internal fun BookshelfInteractionState.dismissModal(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val modal = activeModal
    if (modal is BookshelfModal.AddCategoryDialog && modal.returnToSelectionIds != null) {
        val candidateIds = modal.returnToSelectionIds.intersect(selectedBookIds)
        val validReturnIds = if (validBookIds != null) {
            candidateIds.intersect(validBookIds)
        } else {
            candidateIds
        }
        return if (validReturnIds.isNotEmpty()) {
            copy(
                selectedBookIds = if (validBookIds != null) selectedBookIds.intersect(validBookIds) else selectedBookIds,
                activeModal = BookshelfModal.CategoryAssignment(validReturnIds)
            )
        } else {
            copy(activeModal = BookshelfModal.None)
        }
    }
    return copy(activeModal = BookshelfModal.None)
}

internal fun BookshelfInteractionState.completeModalAction(): BookshelfInteractionState =
    BookshelfInteractionState()

internal data class BookshelfPinSelectionTarget(
    val bookUuids: Set<String> = emptySet(),
    val groups: Set<BookshelfPinnedGroup> = emptySet(),
    val allPinned: Boolean = false
)

internal fun resolveBookshelfPinSelectionTarget(
    visibleItems: List<BookshelfDisplayItem>,
    selectedBookIds: Set<Long>,
    settings: BookshelfSettings,
    activeGroup: BookGroup? = null,
): BookshelfPinSelectionTarget? {
    if (selectedBookIds.isEmpty() || visibleItems.isEmpty()) return null

    val targetGroups = LinkedHashSet<BookshelfPinnedGroup>()
    val targetBookUuids = LinkedHashSet<String>()
    val coveredBookIds = HashSet<Long>()
    val blockedSeriesSectionBookIds = HashSet<Long>()

    for (item in visibleItems) {
        val group = when (item) {
            is BookshelfDisplayItem.Group -> item.group
            is BookshelfDisplayItem.SectionHeader -> item.group
            is BookshelfDisplayItem.SingleBook -> null
        } ?: continue
        if (group.books.isNotEmpty() && group.books.all { it.id in selectedBookIds }) {
            targetGroups.add(BookshelfPinnedGroup(group.type, group.key))
            group.books.forEach { coveredBookIds.add(it.id) }
        } else if (item is BookshelfDisplayItem.SectionHeader && group.type == BookshelfGroupBy.Series) {
            group.books.forEach { blockedSeriesSectionBookIds.add(it.id) }
        }
    }

    if (activeGroup?.type != BookshelfGroupBy.Series) {
        collectSelectedBookPinUuids(
            visibleItems = visibleItems,
            selectedBookIds = selectedBookIds,
            coveredBookIds = coveredBookIds,
            blockedBookIds = blockedSeriesSectionBookIds,
            outBookUuids = targetBookUuids
        )
    }

    if (targetGroups.isEmpty() && targetBookUuids.isEmpty()) return null
    val allPinned = targetGroups.all { settings.isGroupPinned(it.type, it.key) } &&
        targetBookUuids.all { settings.isBookPinned(it) }
    return BookshelfPinSelectionTarget(
        bookUuids = targetBookUuids,
        groups = targetGroups,
        allPinned = allPinned
    )
}

private fun collectSelectedBookPinUuids(
    visibleItems: List<BookshelfDisplayItem>,
    selectedBookIds: Set<Long>,
    coveredBookIds: MutableSet<Long>,
    blockedBookIds: Set<Long>,
    outBookUuids: MutableSet<String>
) {
    for (item in visibleItems) {
        val candidateBooks = when (item) {
            is BookshelfDisplayItem.SingleBook -> listOf(item.book)
            is BookshelfDisplayItem.Group ->
                if (item.group.type == BookshelfGroupBy.Series) emptyList() else item.group.books
            is BookshelfDisplayItem.SectionHeader -> emptyList()
        }
        for (book in candidateBooks) {
            if (book.id in selectedBookIds &&
                book.id !in coveredBookIds &&
                book.id !in blockedBookIds
            ) {
                outBookUuids.add(book.bookUuid)
                coveredBookIds.add(book.id)
            }
        }
    }
}

// region 1. Entry & Action Routing

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfScreen(
    viewModel: BookshelfViewModel,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    onOpenBookDetail: (Long) -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    onNavigateToCategoryManagement: () -> Unit = {},
    onOpenCloudTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    onInitialRevealComplete: () -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    scrollToTopController: DockScrollToTopController? = null,
) {
    val resources = LocalResources.current
    val currentResources by rememberUpdatedState(resources)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsState()
    val currentLocale = currentJavaLocale

    LaunchedEffect(currentLocale) {
        viewModel.updateIndexLocale(resolveBookshelfIndexLocale(currentLocale))
    }

    val refreshCloudSyncedMsg = stringResource(R.string.bookshelf_refresh_cloud_synced)
    val refreshCloudFailedMsg = stringResource(R.string.bookshelf_refresh_cloud_failed)
    val refreshUpToDateMsg = stringResource(R.string.bookshelf_refresh_up_to_date)

    LaunchedEffect(Unit) {
        viewModel.refreshSummary.collect { summary ->
            val parts = mutableListOf<String>()
            if (!summary.silent && summary.inspection.healedCount > 0) {
                val count = summary.inspection.healedCount
                parts.add(currentResources.getQuantityString(R.plurals.bookshelf_refresh_healed_count, count, count))
            }
            if (summary.inspection.missingCount > 0) {
                val count = summary.inspection.missingCount
                parts.add(currentResources.getQuantityString(R.plurals.bookshelf_refresh_missing_count, count, count))
            }
            when (summary.cloudSyncOutcome) {
                is CloudSyncOutcome.Success -> if (!summary.silent) parts.add(refreshCloudSyncedMsg)
                is CloudSyncOutcome.Failed -> parts.add(refreshCloudFailedMsg)
                is CloudSyncOutcome.Skipped -> Unit
            }
            if (parts.isNotEmpty()) {
                snackbarHostState.showSnackbar(parts.joinToString(" · "), withDismissAction = true)
            } else if (!summary.silent) {
                snackbarHostState.showSnackbar(refreshUpToDateMsg, withDismissAction = true)
            }
        }
    }

    val onBookshelfAction: (BookshelfAction) -> Unit = remember(
        viewModel,
        onOpenBook,
        onOpenBookDetail,
        snackbarHostState,
        coroutineScope,
        resources
    ) {
        { action: BookshelfAction ->
            when (action) {
                is BookshelfAction.OpenBook -> onOpenBook(action.bookId, action.chapterIndex, action.isCover)
                is BookshelfAction.OpenBookDetail -> onOpenBookDetail(action.bookId)
                BookshelfAction.Refresh -> viewModel.refreshBookshelf()
                is BookshelfAction.SelectCategory -> viewModel.selectCategory(action.category)
                is BookshelfAction.AddCategory -> viewModel.addCategory(
                    categoryName = action.name,
                    autoRule = action.autoRule,
                    selectAfterCreate = action.selectAfterCreate
                )
                is BookshelfAction.SetBooksCategories -> {
                    val count = action.bookIds.size
                    viewModel.setBooksCategories(action.bookIds, action.categoryIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getQuantityString(R.plurals.bookshelf_set_category_batch_success, count, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.MergeGroups -> {
                    coroutineScope.launch {
                        val previousSnapshot = viewModel.mergeGroups(
                            scope = action.scope,
                            canonicalName = action.canonicalName,
                            sourceNames = action.sourceNames
                        )
                        val result = snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.bookshelf_merge_groups_success, action.canonicalName),
                            actionLabel = resources.getString(R.string.bookshelf_merge_groups_undo),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreGroupAliasMergeSnapshot(previousSnapshot)
                        }
                    }
                }
                is BookshelfAction.SetPinnedItems -> viewModel.setPinnedItems(
                    bookUuids = action.bookUuids,
                    groups = action.groups,
                    pinned = action.pinned
                )
                is BookshelfAction.DeleteBooks -> {
                    val count = action.bookIds.size
                    viewModel.deleteBooks(action.bookIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getQuantityString(R.plurals.bookshelf_delete_batch_success, count, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.SetViewMode -> viewModel.setViewMode(action.viewMode)
                is BookshelfAction.SetGroupBy -> viewModel.setGroupBy(action.groupBy)
                is BookshelfAction.SetSubGroupBy -> viewModel.setSubGroupBy(action.subGroupBy)
                is BookshelfAction.SetSubGroupStyle -> viewModel.setSubGroupStyle(action.style)
                is BookshelfAction.SetSortBy -> viewModel.setSortBy(action.sortBy)
                is BookshelfAction.SetSortOrder -> viewModel.setSortOrder(action.order)
                is BookshelfAction.SetRememberCategoryView -> viewModel.setRememberCategoryView(action.enabled)
                is BookshelfAction.OpenPrimaryGroup -> viewModel.openPrimaryGroup(action.group)
                is BookshelfAction.OpenSecondaryGroup -> viewModel.openSecondaryGroup(action.group)
                BookshelfAction.PopActiveGroup -> viewModel.popActiveGroup()
                BookshelfAction.ClearSearchFilters -> viewModel.clearSearchFilters()
            }
        }
    }
    val getCategoriesForBook = remember(viewModel) {
        { bookId: Long -> viewModel.getCategoriesForBook(bookId) }
    }

    BookshelfContent(
        uiState = uiState,
        onAction = onBookshelfAction,
        actions = actions,
        snackbarHostState = snackbarHostState,
        getCategoriesForBook = getCategoriesForBook,
        onNavigateToCategoryManagement = onNavigateToCategoryManagement,
        onNavigateToImport = onNavigateToImport,
        onOpenCloudTransfers = onOpenCloudTransfers,
        onOpenAccounts = onOpenAccounts,
        onInitialRevealComplete = onInitialRevealComplete,
        onSelectionModeChange = onSelectionModeChange,
        scrollToTopController = scrollToTopController,
    )
}

// endregion

// region 2. Main Assembly (BookshelfContent)

/**
 * 书架主体内容，协调脚手架、顶栏、物理钻取容器、悬浮分类坞与对话框。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfContent(
    uiState: BookshelfUiState,
    onAction: (BookshelfAction) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToImport: () -> Unit = {},
    onOpenCloudTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    getCategoriesForBook: (Long) -> Flow<List<Category>> = { emptyFlow() },
    onNavigateToCategoryManagement: () -> Unit = {},
    onInitialRevealComplete: () -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    scrollToTopController: DockScrollToTopController? = null,
) {
    val books = uiState.books
    val readingProgressMap = uiState.readingProgressMap
    val selectedCategory = uiState.selectedCategory
    val allCategories = uiState.allCategories
    val categoryBookCounts = uiState.categoryBookCounts
    val roomCategories = uiState.roomCategories
    val settings = uiState.settings
    val isInitialDataLoaded = uiState.isInitialDataLoaded
    val isRefreshing = uiState.isRefreshing

    val masterPullRefreshState = rememberPullToRefreshState()

    var interactionState by remember { mutableStateOf(BookshelfInteractionState()) }
    var isDragSelecting by remember { mutableStateOf(false) }
    val bookshelfScope = rememberCoroutineScope()
    val currentBookshelfResources by rememberUpdatedState(LocalResources.current)

    // 两级钻取状态优先直消费 ViewModel 后台预计算切片，仅测试直构无 drillDown 时回退本地解析。
    val activeGroupPath = uiState.activeGroupPath
    val fallbackDrillDown = remember(
        uiState.drillDown,
        activeGroupPath,
        uiState.displayItems,
        settings,
    ) {
        if (uiState.drillDown != null || activeGroupPath.isEmpty()) {
            null
        } else {
            val primaryKey = activeGroupPath.first()
            val primaryGroup = uiState.displayItems
                .filterIsInstance<BookshelfDisplayItem.Group>()
                .firstOrNull { it.group.type == primaryKey.type && it.group.key == primaryKey.key }
                ?.group
            if (primaryGroup == null) {
                BookshelfDrillDownState.Empty
            } else {
                val locale = resolveBookshelfIndexLocale()
                val primarySubItems = buildSubGroupDisplayItems(
                    parentGroup = primaryGroup,
                    settings = settings,
                    indexLocale = locale,
                    textBucketResolver = androidBookshelfTextBucketResolver(locale),
                )
                val secondaryKey = activeGroupPath.getOrNull(1)
                val secondaryGroup = if (
                    secondaryKey == null ||
                    settings.effectiveSubGroupBy == BookshelfGroupBy.None ||
                    settings.subGroupStyle != BookshelfSubGroupStyle.Folder
                ) {
                    null
                } else {
                    primarySubItems
                        .filterIsInstance<BookshelfDisplayItem.Group>()
                        .firstOrNull { it.group.type == secondaryKey.type && it.group.key == secondaryKey.key }
                        ?.group
                }
                BookshelfDrillDownState(
                    primaryGroup = primaryGroup,
                    primarySubItems = primarySubItems,
                    secondaryGroup = secondaryGroup,
                    secondaryItems = secondaryGroup?.let { buildGroupBookDisplayItems(it, settings) }.orEmpty(),
                )
            }
        }
    }
    val resolvedDrillDown = uiState.drillDown ?: fallbackDrillDown ?: BookshelfDrillDownState.Empty
    val currentPrimaryGroup = resolvedDrillDown.primaryGroup
    val primaryGroupSubItems = resolvedDrillDown.primarySubItems
    val currentSecondaryGroup = resolvedDrillDown.secondaryGroup
    val secondaryGroupItems = resolvedDrillDown.secondaryItems
    val currentActiveGroup = resolvedDrillDown.activeGroup
    val activeParentGroup = resolvedDrillDown.parentGroup
    val activeSelectionItems = when {
        currentSecondaryGroup != null -> secondaryGroupItems
        currentPrimaryGroup != null -> primaryGroupSubItems
        else -> uiState.displayItems
    }

    val targetSelectableBooks = currentActiveGroup?.books ?: books
    val validBookIds = remember(targetSelectableBooks) {
        targetSelectableBooks.map { it.id }.toSet()
    }
    val reconciledState = remember(interactionState, validBookIds) {
        interactionState.reconcile(validBookIds)
    }
    LaunchedEffect(reconciledState) {
        if (interactionState != reconciledState) {
            interactionState = reconciledState
        }
    }

    val selectedBookIds = reconciledState.selectedBookIds
    val isInSelectionMode = reconciledState.isInSelectionMode
    val activeModal = reconciledState.activeModal

    val currentOnSelectionModeChange by rememberUpdatedState(onSelectionModeChange)
    LaunchedEffect(isInSelectionMode) {
        currentOnSelectionModeChange(isInSelectionMode)
    }
    DisposableEffect(Unit) {
        onDispose { currentOnSelectionModeChange(false) }
    }

    val selectedLocalBookIds = remember(books, selectedBookIds) {
        if (selectedBookIds.isEmpty()) emptySet()
        else books.asSequence()
            .filter { it.id in selectedBookIds && it.resolveImportOrigin() == BookImportOrigin.Local }
            .mapTo(HashSet()) { it.id }
    }

    val activeMergeScope = when {
        currentPrimaryGroup == null -> settings.groupBy.toAliasScope()
        currentSecondaryGroup == null &&
            settings.effectiveSubGroupBy != BookshelfGroupBy.None &&
            settings.subGroupStyle == BookshelfSubGroupStyle.Folder -> settings.effectiveSubGroupBy.toAliasScope()
        else -> null
    }
    val mergeableSourceItems = if (currentPrimaryGroup == null) uiState.displayItems else primaryGroupSubItems
    val selectedMergeableGroups = remember(mergeableSourceItems, selectedBookIds, activeMergeScope) {
        if (activeMergeScope == null || selectedBookIds.isEmpty()) return@remember emptyList()
        val groups = mergeableSourceItems.filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }
        val fullySelected = groups.filter { group ->
            group.books.isNotEmpty() && group.books.all { it.id in selectedBookIds }
        }
        val coveredBookIds = fullySelected.flatMapTo(HashSet()) { group -> group.books.map { it.id } }
        if (fullySelected.size >= 2 && coveredBookIds == selectedBookIds) {
            fullySelected
        } else {
            emptyList()
        }
    }
    val pinSelectionTarget = remember(activeSelectionItems, selectedBookIds, settings, currentActiveGroup) {
        resolveBookshelfPinSelectionTarget(
            visibleItems = activeSelectionItems,
            selectedBookIds = selectedBookIds,
            settings = settings,
            activeGroup = currentActiveGroup
        )
    }

    // 缓存最后一次激活的各层分组与条目快照（非响应式引用），退出动画期间零重算且不闪白。
    val cachedPrimaryGroupRef = remember { LastNonNullRef<BookGroup>() }
    val cachedPrimarySubItemsRef = remember { LastNonNullRef<List<BookshelfDisplayItem>>() }
    if (currentPrimaryGroup != null) {
        cachedPrimaryGroupRef.value = currentPrimaryGroup
        cachedPrimarySubItemsRef.value = primaryGroupSubItems
    }
    val cachedSecondaryGroupRef = remember { LastNonNullRef<BookGroup>() }
    val cachedSecondaryItemsRef = remember { LastNonNullRef<List<BookshelfDisplayItem>>() }
    if (currentSecondaryGroup != null) {
        cachedSecondaryGroupRef.value = currentSecondaryGroup
        cachedSecondaryItemsRef.value = secondaryGroupItems
    } else if (currentPrimaryGroup == null) {
        cachedSecondaryGroupRef.value = null
        cachedSecondaryItemsRef.value = null
    }
    val cachedActiveGroupRef = remember { LastNonNullRef<BookGroup>() }
    val cachedParentGroupNameRef = remember { LastNonNullRef<String>() }
    val resolvedParentGroupName = activeParentGroup?.resolveDisplayName()
    if (currentActiveGroup != null) {
        cachedActiveGroupRef.value = currentActiveGroup
        cachedParentGroupNameRef.value = resolvedParentGroupName
    }

    val haptics = AperireHaptics.current
    val focusManager = LocalFocusManager.current
    val dismissKeyboardOnScroll = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }
    val currentInteractionState by rememberUpdatedState(reconciledState)
    val currentValidBookIds by rememberUpdatedState(validBookIds)

    val isSelectionBackEnabled = isInSelectionMode && !isDragSelecting && activeModal == BookshelfModal.None

    val applyInteractionState: (BookshelfInteractionState) -> Unit = remember {
        { next ->
            interactionState = next
            currentOnSelectionModeChange(next.isInSelectionMode)
        }
    }

    // 多选态手势优先拦截；进度仅通过 lambda 推迟到 graphicsLayer 阶段读取，阻断预测返回期间主树 120Hz 重组。
    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    val selectionBackProgressProvider: () -> Float = remember(selectionBackState) {
        {
            (selectionBackState.transitionState as? NavigationEventTransitionState.InProgress)
                ?.latestEvent?.progress ?: 0f
        }
    }
    ScopedNavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = isSelectionBackEnabled,
        onBackComplete = { applyInteractionState(currentInteractionState.clearSelection()) },
    )

    val setBookSelection: (Set<Long>) -> Unit = remember {
        { bookIds ->
            applyInteractionState(currentInteractionState.setSelectedBookIds(bookIds))
        }
    }

    val onDragSelectionStartPrepare: () -> Unit = remember(focusManager, haptics) {
        {
            focusManager.clearFocus()
            haptics.longPress()
        }
    }

    val onDragSelectionActiveChange: (Boolean) -> Unit = remember {
        { active -> isDragSelecting = active }
    }

    val toggleBookSelection: (Long) -> Unit = remember {
        { bookId ->
            applyInteractionState(currentInteractionState.toggleBookSelection(bookId))
        }
    }

    val toggleGroupSelection: (BookGroup) -> Unit = remember {
        { group ->
            applyInteractionState(currentInteractionState.toggleGroupSelection(group))
        }
    }

    val onBookSelectToggle: (Long) -> Unit = remember(haptics) {
        { bookId ->
            haptics.click()
            toggleBookSelection(bookId)
        }
    }

    val onGroupSelectToggle: (BookGroup) -> Unit = remember(haptics) {
        { group ->
            haptics.click()
            toggleGroupSelection(group)
        }
    }

    val onBookLongClick: (Long) -> Unit = remember(focusManager, haptics) {
        { bookId ->
            focusManager.clearFocus()
            haptics.longPress()
            toggleBookSelection(bookId)
        }
    }

    val onGroupLongClick: (BookGroup) -> Unit = remember(focusManager, haptics) {
        { group ->
            focusManager.clearFocus()
            haptics.longPress()
            toggleGroupSelection(group)
        }
    }

    val drillDownChromeProgress = remember { DrillDownChromeProgressHolder() }
    LaunchedEffect(currentPrimaryGroup == null) {
        if (currentPrimaryGroup == null) {
            drillDownChromeProgress.secondary = 0f
        }
    }
    val hasSecondaryGroup = currentSecondaryGroup != null
    val activeDrillDownGestureProgressProvider: () -> Float = remember(drillDownChromeProgress, hasSecondaryGroup) {
        { if (hasSecondaryGroup) drillDownChromeProgress.secondary else drillDownChromeProgress.primary }
    }
    val navBackExitProgressProvider: () -> Float = remember(drillDownChromeProgress, hasSecondaryGroup) {
        { if (hasSecondaryGroup) 0f else drillDownChromeProgress.primary }
    }

    val trimmedSearchQuery = uiState.searchQuery.trim()
    val hasActiveSearchFilter = uiState.searchFilter.isActive
    val isSearchFiltering = trimmedSearchQuery.isNotEmpty() || uiState.searchFilter.hasFacetFilter
    val showCategoryDock = !isInitialDataLoaded ||
        uiState.totalBookCount > 0 ||
        isSearchFiltering ||
        selectedCategory != BookshelfCategory.All ||
        allCategories.size > 1

    AperireScaffold(
        title = {
            BookshelfTopBarTitle(
                isInSelectionMode = isInSelectionMode,
                selectedCount = selectedBookIds.size,
                activeGroup = currentActiveGroup,
                cachedGroup = cachedActiveGroupRef.value,
                parentGroupName = resolvedParentGroupName,
                cachedParentGroupName = cachedParentGroupNameRef.value,
                drillDownGestureProgressProvider = activeDrillDownGestureProgressProvider,
                selectionBackProgressProvider = selectionBackProgressProvider,
            )
        },
        tier = if (currentActiveGroup != null && !isInSelectionMode) {
            AperireTopBarTier.Secondary
        } else {
            AperireTopBarTier.Primary
        },
        navigationIcon = {
            BookshelfTopBarNavigationIcon(
                isInSelectionMode = isInSelectionMode,
                activeGroup = currentActiveGroup,
                drillDownGestureProgressProvider = navBackExitProgressProvider,
                selectionBackProgressProvider = selectionBackProgressProvider,
                onCloseSelection = { applyInteractionState(currentInteractionState.clearSelection()) },
                onBackFromGroup = { onAction(BookshelfAction.PopActiveGroup) },
            )
        },
        actions = {
            BookshelfTopBarActions(
                isInSelectionMode = isInSelectionMode,
                selectedBookIds = selectedBookIds,
                selectionBackProgressProvider = selectionBackProgressProvider,
                targetSelectableBooks = targetSelectableBooks,
                onSelectAllToggle = { targetBooks ->
                    applyInteractionState(currentInteractionState.toggleSelectAll(targetBooks))
                },
                onOpenViewOptions = {
                    focusManager.clearFocus()
                    interactionState = currentInteractionState.openViewOptionsBottomSheet()
                },
                onNavigateToImport = onNavigateToImport,
                actions = actions,
            )
        },
        // 外层仅固定纯顶栏，Master/Detail 各自按真实滚动偏移执行内容顶缘溶解，避免跨层高度耦合。
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        featherEnabled = false,
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentWidth = AperireContentWidth.FullBleed,
        contentTopSpacing = 0.dp,
        modifier = modifier,
    ) { innerPadding ->
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val windowInfo = LocalWindowInfo.current
        val topBarBottomDp = innerPadding.calculateTopPadding()
        val topBarHeightPx = with(density) { topBarBottomDp.roundToPx() }
        val contentBottomPadding = innerPadding.calculateBottomPadding()
        val startPadding = innerPadding.calculateStartPadding(layoutDirection)
        val endPadding = innerPadding.calculateEndPadding(layoutDirection)
        val horizontalPadding = AperireScaffoldDefaults.ContentHorizontalPadding

        Box(modifier = Modifier.fillMaxSize()) {
            val contentWidthDp = (with(density) { windowInfo.containerSize.width.toDp() } -
                (startPadding - horizontalPadding).coerceAtLeast(0.dp) -
                (endPadding - horizontalPadding).coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
            val adaptiveColumns = resolveAdaptiveBookshelfGridColumns(contentWidthDp)
            val listColumns = resolveAdaptiveBookshelfListColumns(contentWidthDp)
            val columnCount = if (settings.gridColumns in 2..8) {
                settings.gridColumns
            } else {
                adaptiveColumns
            }

            val cardStyle = remember(
                settings.skeuomorphicCover,
                settings.gridProgressStyle,
                settings.listProgressStyle,
                settings.showImportOriginBadge,
                settings.gridTitleDisplay,
                settings.listDensity,
            ) {
                BookCardStyle(
                    skeuomorphicCover = settings.skeuomorphicCover,
                    gridProgressStyle = settings.gridProgressStyle,
                    listProgressStyle = settings.listProgressStyle,
                    showImportOriginBadge = settings.showImportOriginBadge,
                    gridTitleDisplay = settings.gridTitleDisplay,
                    listDensity = settings.listDensity,
                )
            }

            BookshelfDrillDownContainer(
                isDetailActive = currentPrimaryGroup != null,
                enabled = !isInSelectionMode && !isDragSelecting && activeModal == BookshelfModal.None && currentSecondaryGroup == null,
                onDismissRequest = { onAction(BookshelfAction.PopActiveGroup) },
                onGestureProgressChange = { drillDownChromeProgress.primary = it },
                modifier = Modifier.fillMaxSize(),
                masterContent = {
                        val listTopAnchorHeightPx = with(density) { BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT.toPx() }
                        val effectiveSearchScrollKey = Triple(
                            trimmedSearchQuery,
                            if (trimmedSearchQuery.isNotEmpty()) uiState.searchFilter.scope else null,
                            uiState.searchFilter.copy(scope = null)
                        )
                        val categoryDockHeightDp = CategoryDockMetrics.SlotHeight
                        val categoryDockHeightPx = with(density) { categoryDockHeightDp.roundToPx() }
                        val masterTopPadding = if (!showCategoryDock) {
                            topBarBottomDp + BOOKSHELF_CONTENT_TOP_SPACING
                        } else {
                            topBarBottomDp + categoryDockHeightDp + BOOKSHELF_CONTENT_TOP_SPACING
                        }
                        val masterContentPadding = remember(startPadding, endPadding, masterTopPadding, contentBottomPadding) {
                            PaddingValues(
                                start = startPadding,
                                end = endPadding,
                                top = masterTopPadding,
                                bottom = contentBottomPadding
                            )
                        }
                        val masterIndicatorTopPadding = if (!showCategoryDock) {
                            topBarBottomDp
                        } else {
                            topBarBottomDp + categoryDockHeightDp
                        }
                        val masterHeaderHeightPx = if (showCategoryDock) topBarHeightPx + categoryDockHeightPx else topBarHeightPx
                        val masterHeaderHeightPxProvider = remember(masterHeaderHeightPx) { { masterHeaderHeightPx } }

                        // 启动页淡出且首份原子快照就绪后，以纯 Canvas 零拦截帷幕对角揭开分类栏与书架画布。
                        val isSplashCleared = LocalStartupSplashCleared.current
                        val isReadyForReveal = isInitialDataLoaded && isSplashCleared
                        val masterRevealProgress = remember { Animatable(if (isReadyForReveal) 1f else 0f) }
                        var isMasterRevealActive by remember { mutableStateOf(!isReadyForReveal) }
                        var hasMasterRevealInterruptedByScroll by remember { mutableStateOf(false) }
                        val currentOnInitialRevealComplete by rememberUpdatedState(onInitialRevealComplete)

                        LaunchedEffect(isReadyForReveal) {
                            if (!isMasterRevealActive) {
                                currentOnInitialRevealComplete()
                                return@LaunchedEffect
                            }
                            if (isReadyForReveal) {
                                // 先完成一帧真实内容测量与封面预热派发，再满帧拉开扫光帷幕。
                                withFrameNanos { }
                                masterRevealProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = BOOKSHELF_REVEAL_DURATION_MS,
                                        easing = BOOKSHELF_REVEAL_EASING,
                                    ),
                                )
                                isMasterRevealActive = false
                                currentOnInitialRevealComplete()
                            }
                        }

                        // 若用户在揭幕中途立即滑动列表或切换分类，抢占动画并在 180ms 内平滑退场让路而不阻断交互。
                        val isMasterScrolling = isMasterRevealActive && hasMasterRevealInterruptedByScroll
                        LaunchedEffect(isMasterScrolling) {
                            if (isMasterScrolling && isReadyForReveal && masterRevealProgress.value < 1f) {
                                masterRevealProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = BOOKSHELF_REVEAL_SCROLL_DISMISS_MS,
                                        easing = LinearEasing,
                                    ),
                                )
                                isMasterRevealActive = false
                                currentOnInitialRevealComplete()
                            }
                        }

                        val revealScrollInterruptConnection = remember {
                            object : NestedScrollConnection {
                                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                    val isUserDrag = source == NestedScrollSource.UserInput && available != Offset.Zero
                                    val canInterrupt = isMasterRevealActive && !hasMasterRevealInterruptedByScroll
                                    if (isUserDrag && canInterrupt) {
                                        hasMasterRevealInterruptedByScroll = true
                                    }
                                    return Offset.Zero
                                }
                            }
                        }

                        val surfaceColor = MaterialTheme.colorScheme.surface
                        val isDarkSurface = remember(surfaceColor) { surfaceColor.luminance() < 0.5f }
                        val revealSheenColor = if (isDarkSurface) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        }
                        val revealSheenMaxAlpha = if (isDarkSurface) 0.16f else 0.42f
                        val skeletonContentTopDp = topBarBottomDp + CategoryDockMetrics.SlotHeight + BOOKSHELF_CONTENT_TOP_SPACING

                        Box(modifier = Modifier.fillMaxSize()) {
                            // 真实书架原生绘制垫底（零离屏 FBO），上方仅由单层轻量不透明骨架帷幕对角剥离显影。
                            if (isInitialDataLoaded) {
                                val initialCategoryIndex = remember {
                                    allCategories.indexOfFirst { it.key == selectedCategory.key }.coerceAtLeast(0)
                                }
                                val pagerState = rememberPagerState(
                                    initialPage = initialCategoryIndex,
                                    pageCount = { allCategories.size.coerceAtLeast(1) },
                                )
                                val pagerFlingBehavior = PagerDefaults.flingBehavior(
                                    state = pagerState,
                                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                                    snapPositionalThreshold = BOOKSHELF_CATEGORY_PAGER_SNAP_THRESHOLD,
                                )
                                val canSwipeCategories = allCategories.size > 1 &&
                                    currentPrimaryGroup == null &&
                                    !isInSelectionMode &&
                                    !isDragSelecting &&
                                    activeModal == BookshelfModal.None

                                val currentAllCategories by rememberUpdatedState(allCategories)
                                val currentSelectedCategory by rememberUpdatedState(selectedCategory)
                                val currentOnAction by rememberUpdatedState(onAction)
                                val pagerSyncState = remember(pagerState) {
                                    BookshelfPagerSyncState(initialCategoryKey = selectedCategory.key)
                                }

                                fun startProgrammaticScroll(
                                    targetKey: String?,
                                    targetIndex: Int,
                                    animate: Boolean,
                                ) {
                                    pagerSyncState.scrollJob?.cancel()
                                    pagerSyncState.programmaticTargetKey = targetKey
                                    pagerSyncState.scrollJob = bookshelfScope.launch {
                                        try {
                                            if (animate) {
                                                pagerState.animateScrollToPage(targetIndex)
                                            }
                                            if (
                                                !animate ||
                                                pagerState.currentPage != targetIndex ||
                                                abs(pagerState.currentPageOffsetFraction) > BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON
                                            ) {
                                                pagerState.scrollToPage(targetIndex)
                                            }
                                        } finally {
                                            if (targetKey != null && pagerSyncState.programmaticTargetKey == targetKey) {
                                                pagerSyncState.programmaticTargetKey = null
                                            }
                                        }
                                    }
                                }

                                DisposableEffect(pagerState) {
                                    onDispose {
                                        pagerSyncState.scrollJob?.cancel()
                                    }
                                }

                                LaunchedEffect(pagerState.isScrollInProgress) {
                                    if (pagerState.isScrollInProgress) {
                                        focusManager.clearFocus()
                                        if (isMasterRevealActive && !hasMasterRevealInterruptedByScroll) {
                                            hasMasterRevealInterruptedByScroll = true
                                        }
                                    }
                                }

                                // 监听滚动静止态：静止但存在半页残余偏移时自动平滑吸附归零，真正落定后再同步分类至 ViewModel。
                                LaunchedEffect(pagerState) {
                                    snapshotFlow {
                                        Triple(
                                            pagerState.isScrollInProgress,
                                            pagerState.currentPage,
                                            abs(pagerState.currentPageOffsetFraction) > BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON,
                                        )
                                    }
                                        .distinctUntilChanged()
                                        .collect { (inProgress, currentPage, hasResidualOffset) ->
                                            if (inProgress) return@collect

                                            if (hasResidualOffset) {
                                                if (pagerSyncState.scrollJob?.isActive != true && pagerState.layoutInfo.pageSize > 0) {
                                                    val targetPage = currentPage.coerceIn(
                                                        0,
                                                        (currentAllCategories.size - 1).coerceAtLeast(0),
                                                    )
                                                    startProgrammaticScroll(
                                                        targetKey = null,
                                                        targetIndex = targetPage,
                                                        animate = true,
                                                    )
                                                }
                                                return@collect
                                            }

                                            val settledCategory = currentAllCategories.getOrNull(currentPage) ?: return@collect
                                            pagerSyncState.lastSettledCategoryKey = settledCategory.key
                                            val pendingTarget = pagerSyncState.programmaticTargetKey
                                            if (pendingTarget != null) {
                                                if (pendingTarget == settledCategory.key) {
                                                    pagerSyncState.programmaticTargetKey = null
                                                    return@collect
                                                }
                                                if (pagerSyncState.scrollJob?.isActive == true) {
                                                    return@collect
                                                }
                                                pagerSyncState.programmaticTargetKey = null
                                            }
                                            if (settledCategory.key != currentSelectedCategory.key) {
                                                currentOnAction(BookshelfAction.SelectCategory(settledCategory))
                                            }
                                        }
                                }

                                // 外部状态驱动的分类切换（新建分类、点查看全部、详情跳搜索）与分类列表增删/重排索引对齐。
                                LaunchedEffect(selectedCategory.key, allCategories) {
                                    val targetIndex = allCategories.indexOfFirst { it.key == selectedCategory.key }
                                    if (targetIndex < 0) return@LaunchedEffect
                                    if (pagerSyncState.programmaticTargetKey == selectedCategory.key) return@LaunchedEffect

                                    val isPagerSettledOnTarget =
                                        pagerState.currentPage == targetIndex &&
                                            abs(pagerState.currentPageOffsetFraction) <= BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON
                                    val isConfirmationOfRecentSwipe =
                                        selectedCategory.key == pagerSyncState.lastSettledCategoryKey &&
                                            pagerState.isScrollInProgress &&
                                            pagerSyncState.scrollJob?.isActive != true

                                    if (!isPagerSettledOnTarget && !isConfirmationOfRecentSwipe) {
                                        val isExplicitCategorySwitch =
                                            allCategories.getOrNull(pagerState.currentPage)?.key == pagerSyncState.lastSettledCategoryKey &&
                                                selectedCategory.key != pagerSyncState.lastSettledCategoryKey
                                        val isInterruptingProgrammaticScroll = pagerSyncState.scrollJob?.isActive == true
                                        startProgrammaticScroll(
                                            targetKey = selectedCategory.key,
                                            targetIndex = targetIndex,
                                            animate = isExplicitCategorySwitch || isInterruptingProgrammaticScroll,
                                        )
                                    }
                                }

                                val pagerPositionProvider: () -> Float = remember(pagerState) {
                                    { pagerState.currentPage + pagerState.currentPageOffsetFraction }
                                }

                                PullToRefreshBox(
                                    isRefreshing = isRefreshing,
                                    onRefresh = { onAction(BookshelfAction.Refresh) },
                                    state = masterPullRefreshState,
                                    enabled = currentActiveGroup == null &&
                                        !isInSelectionMode &&
                                        !isDragSelecting &&
                                        activeModal == BookshelfModal.None &&
                                        !isSearchFiltering,
                                    indicator = {
                                        PullToRefreshDefaults.LoadingIndicator(
                                            state = masterPullRefreshState,
                                            isRefreshing = isRefreshing,
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = masterIndicatorTopPadding)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .nestedScroll(revealScrollInterruptConnection)
                                ) {
                                    HorizontalPager(
                                        state = pagerState,
                                        key = { page -> allCategories.getOrNull(page)?.key ?: "page_$page" },
                                        beyondViewportPageCount = 1,
                                        flingBehavior = pagerFlingBehavior,
                                        userScrollEnabled = canSwipeCategories,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG)
                                    ) { pageIndex ->
                                        val pageCategory = allCategories.getOrNull(pageIndex) ?: return@HorizontalPager
                                        val pageData = uiState.pageDataFor(pageCategory)
                                        val isCurrentPagerPage by remember(pagerState, pageIndex) {
                                            derivedStateOf { pagerState.currentPage == pageIndex }
                                        }
                                        val parentAnchorVisible = LocalCoverAnchorVisibleProvider.current
                                        val pageAnchorVisibleProvider: () -> Boolean = remember(
                                            parentAnchorVisible,
                                            pagerState,
                                            pageIndex,
                                        ) {
                                            { parentAnchorVisible() && pagerState.currentPage == pageIndex }
                                        }

                                        val pageSelectedBookIds = if (isCurrentPagerPage) selectedBookIds else emptySet()
                                        val pageIsInSelectionMode = isCurrentPagerPage && isInSelectionMode
                                        val currentPageDirectReading by rememberUpdatedState(pageData.settings.directReading)
                                        val pageOnBookClick = remember(pageCategory.key) {
                                            { book: Book, lastChapter: Int, isOpeningAsCover: Boolean ->
                                                if (currentInteractionState.isInSelectionMode) {
                                                    onBookSelectToggle(book.id)
                                                } else if (currentPageDirectReading && book.isReadable) {
                                                    currentOnAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                                } else {
                                                    currentOnAction(BookshelfAction.OpenBookDetail(book.id))
                                                }
                                            }
                                        }
                                        val pageOnBookLongClick = remember(pageCategory) {
                                            { bookId: Long ->
                                                if (pageCategory.key != currentSelectedCategory.key) {
                                                    currentOnAction(BookshelfAction.SelectCategory(pageCategory))
                                                }
                                                onBookLongClick(bookId)
                                            }
                                        }
                                        val pageOnGroupClick = remember(pageCategory, focusManager) {
                                            { group: BookGroup ->
                                                focusManager.clearFocus()
                                                if (pageCategory.key != currentSelectedCategory.key) {
                                                    currentOnAction(BookshelfAction.SelectCategory(pageCategory))
                                                }
                                                currentOnAction(BookshelfAction.OpenPrimaryGroup(group))
                                            }
                                        }
                                        val pageOnGroupLongClick = remember(pageCategory) {
                                            { group: BookGroup ->
                                                if (pageCategory.key != currentSelectedCategory.key) {
                                                    currentOnAction(BookshelfAction.SelectCategory(pageCategory))
                                                }
                                                onGroupLongClick(group)
                                            }
                                        }
                                        val pageOnGroupSelectToggle = remember(pageCategory) {
                                            { group: BookGroup ->
                                                if (pageCategory.key != currentSelectedCategory.key) {
                                                    currentOnAction(BookshelfAction.SelectCategory(pageCategory))
                                                }
                                                onGroupSelectToggle(group)
                                            }
                                        }
                                        val pageOnDragSelectionStartPrepare = remember(pageCategory, onDragSelectionStartPrepare) {
                                            {
                                                if (pageCategory.key != currentSelectedCategory.key) {
                                                    currentOnAction(BookshelfAction.SelectCategory(pageCategory))
                                                }
                                                onDragSelectionStartPrepare()
                                            }
                                        }
                                        val pageOnSelectAllCategory = remember {
                                            { currentOnAction(BookshelfAction.SelectCategory(BookshelfCategory.All)) }
                                        }
                                        val pageOnClearSearchFilters = remember {
                                            { currentOnAction(BookshelfAction.ClearSearchFilters) }
                                        }

                                        CompositionLocalProvider(
                                            LocalCoverAnchorVisibleProvider provides pageAnchorVisibleProvider
                                        ) {
                                            BookshelfCategoryPage(
                                                category = pageCategory,
                                                pageData = pageData,
                                                adaptiveColumns = adaptiveColumns,
                                                listColumns = listColumns,
                                                isCurrentPage = isCurrentPagerPage,
                                                isMasterActive = currentPrimaryGroup == null,
                                                isMasterRevealActive = isMasterRevealActive,
                                                isInitialDataLoaded = isInitialDataLoaded,
                                                isSearchFiltering = isSearchFiltering,
                                                trimmedSearchQuery = trimmedSearchQuery,
                                                hasActiveSearchFilter = hasActiveSearchFilter,
                                                allMatchedCount = categoryBookCounts[BookshelfCategory.All.key] ?: 0,
                                                effectiveSearchScrollKey = effectiveSearchScrollKey,
                                                readingProgressMap = readingProgressMap,
                                                uploadingBookProgressMap = uiState.uploadingBookProgressMap,
                                                unreadUpdateBookUuids = uiState.unreadUpdateBookUuids,
                                                selectedBookIds = pageSelectedBookIds,
                                                isInSelectionMode = pageIsInSelectionMode,
                                                contentPadding = masterContentPadding,
                                                topBarHeightPx = topBarHeightPx,
                                                headerHeightPxProvider = masterHeaderHeightPxProvider,
                                                listTopAnchorHeightPx = listTopAnchorHeightPx,
                                                scrollToTopController = scrollToTopController,
                                                dismissKeyboardOnScroll = dismissKeyboardOnScroll,
                                                onBookClick = pageOnBookClick,
                                                onBookLongClick = pageOnBookLongClick,
                                                onGroupClick = pageOnGroupClick,
                                                onGroupLongClick = pageOnGroupLongClick,
                                                onGroupSelectToggle = pageOnGroupSelectToggle,
                                                onSelectionChange = setBookSelection,
                                                onDragSelectionStartPrepare = pageOnDragSelectionStartPrepare,
                                                onDragSelectionActiveChange = onDragSelectionActiveChange,
                                                onSelectAllCategory = pageOnSelectAllCategory,
                                                onClearSearchFilters = pageOnClearSearchFilters,
                                            )
                                        }
                                    }
                                }

                                if (showCategoryDock) {
                                    val activeDockCategory by remember(pagerState, allCategories, selectedCategory) {
                                        derivedStateOf { allCategories.getOrNull(pagerState.currentPage) ?: selectedCategory }
                                    }
                                    BookshelfCategoryFloatingDock(
                                        categories = allCategories,
                                        selectedCategory = activeDockCategory,
                                        onCategorySelect = { clickedCategory ->
                                            focusManager.clearFocus()
                                            val targetIndex = allCategories.indexOfFirst { it.key == clickedCategory.key }
                                            val needsPagerMove = targetIndex >= 0 && (
                                                pagerState.currentPage != targetIndex ||
                                                    abs(pagerState.currentPageOffsetFraction) > BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON ||
                                                    pagerSyncState.scrollJob?.isActive == true
                                                )
                                            onAction(BookshelfAction.SelectCategory(clickedCategory))
                                            if (needsPagerMove) {
                                                startProgrammaticScroll(
                                                    targetKey = clickedCategory.key,
                                                    targetIndex = targetIndex,
                                                    animate = true,
                                                )
                                            }
                                        },
                                        onAddCategoryClick = {
                                            focusManager.clearFocus()
                                            interactionState = currentInteractionState.openAddCategoryDialog()
                                        },
                                        onManageCategoriesClick = {
                                            focusManager.clearFocus()
                                            onNavigateToCategoryManagement()
                                        },
                                        counts = if (settings.showCategoryCount) categoryBookCounts else emptyMap(),
                                        pagerPositionProvider = pagerPositionProvider,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .fillMaxWidth()
                                            .padding(top = topBarBottomDp)
                                            .padding(
                                                start = startPadding,
                                                end = endPadding,
                                                top = CategoryDockMetrics.VerticalPadding,
                                                bottom = CategoryDockMetrics.VerticalPadding
                                            )
                                    )
                                }
                            }

                            if (isMasterRevealActive) {
                                BookshelfRevealCurtain(
                                    viewMode = settings.viewMode,
                                    gridColumns = columnCount,
                                    cardStyle = cardStyle,
                                    topBarBottomDp = topBarBottomDp,
                                    contentTopDp = skeletonContentTopDp,
                                    horizontalPadding = horizontalPadding,
                                    isWaitingForData = !isReadyForReveal,
                                    revealProgressProvider = { masterRevealProgress.value },
                                    sheenColor = revealSheenColor,
                                    sheenMaxAlpha = revealSheenMaxAlpha,
                                    isDarkSurface = isDarkSurface,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    },
                    detailContent = {
                        val primaryGroupToRender = currentPrimaryGroup ?: cachedPrimaryGroupRef.value
                        if (primaryGroupToRender != null) {
                            key(primaryGroupToRender.type, primaryGroupToRender.key) {
                                val primaryItemsToRender = if (primaryGroupToRender == currentPrimaryGroup) {
                                    primaryGroupSubItems
                                } else {
                                    cachedPrimarySubItemsRef.value.orEmpty()
                                }
                                val detailContentPadding = remember(startPadding, endPadding, topBarBottomDp, contentBottomPadding) {
                                    PaddingValues(
                                        start = startPadding,
                                        end = endPadding,
                                        top = topBarBottomDp + BOOKSHELF_CONTENT_TOP_SPACING,
                                        bottom = contentBottomPadding
                                    )
                                }
                                val detailListTopAnchorHeightPx = with(density) { BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT.toPx() }
                                val onBookClickHandler: (Book, Int, Boolean) -> Unit = { book, lastChapter, isOpeningAsCover ->
                                    if (isInSelectionMode) {
                                        onBookSelectToggle(book.id)
                                    } else if (settings.directReading && book.isReadable) {
                                        onAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                    } else {
                                        onAction(BookshelfAction.OpenBookDetail(book.id))
                                    }
                                }

                                BookshelfDrillDownContainer(
                                    isDetailActive = currentSecondaryGroup != null,
                                    enabled = !isInSelectionMode &&
                                        !isDragSelecting &&
                                        activeModal == BookshelfModal.None &&
                                        currentSecondaryGroup != null,
                                    onDismissRequest = { onAction(BookshelfAction.PopActiveGroup) },
                                    onGestureProgressChange = { drillDownChromeProgress.secondary = it },
                                    modifier = Modifier.fillMaxSize(),
                                    masterContent = {
                                        val primaryFastScrollMode = remember(
                                            primaryGroupToRender.type,
                                            primaryItemsToRender,
                                            settings.sortBy,
                                            settings.effectiveSubGroupBy,
                                            settings.subGroupStyle,
                                        ) {
                                            val isFlatSeriesList = primaryGroupToRender.type == BookshelfGroupBy.Series &&
                                                primaryItemsToRender.none {
                                                    it is BookshelfDisplayItem.Group || it is BookshelfDisplayItem.SectionHeader
                                                }
                                            if (isFlatSeriesList) {
                                                BookshelfFastScrollMode.SeriesVolume
                                            } else {
                                                BookshelfFastScrollMode.Sorted(
                                                    sortBy = settings.sortBy,
                                                    groupBy = if (settings.subGroupStyle == BookshelfSubGroupStyle.Folder) {
                                                        settings.effectiveSubGroupBy
                                                    } else {
                                                        BookshelfGroupBy.None
                                                    },
                                                )
                                            }
                                        }
                                        BookshelfGroupDetailLayer(
                                            items = primaryItemsToRender,
                                            viewMode = settings.viewMode,
                                            gridColumns = columnCount,
                                            listColumns = listColumns,
                                            cardStyle = cardStyle,
                                            fastScrollMode = primaryFastScrollMode,
                                            isLayerActive = currentPrimaryGroup != null && currentSecondaryGroup == null,
                                            isInitialDataLoaded = isInitialDataLoaded,
                                            isRefreshing = isRefreshing,
                                            isRefreshEnabled = !isInSelectionMode &&
                                                !isDragSelecting &&
                                                activeModal == BookshelfModal.None &&
                                                !isSearchFiltering,
                                            readingProgressMap = readingProgressMap,
                                            uploadingBookProgressMap = uiState.uploadingBookProgressMap,
                                            unreadUpdateBookUuids = uiState.unreadUpdateBookUuids,
                                            selectedBookIds = selectedBookIds,
                                            isInSelectionMode = isInSelectionMode,
                                            contentPadding = detailContentPadding,
                                            topBarBottomDp = topBarBottomDp,
                                            topBarHeightPx = topBarHeightPx,
                                            listTopAnchorHeightPx = detailListTopAnchorHeightPx,
                                            scrollToTopController = scrollToTopController,
                                            dismissKeyboardOnScroll = dismissKeyboardOnScroll,
                                            onRefresh = { onAction(BookshelfAction.Refresh) },
                                            onBookClick = onBookClickHandler,
                                            onBookLongClick = onBookLongClick,
                                            onGroupClick = { subGroup ->
                                                focusManager.clearFocus()
                                                onAction(BookshelfAction.OpenSecondaryGroup(subGroup))
                                            },
                                            onGroupLongClick = onGroupLongClick,
                                            onGroupSelectToggle = onGroupSelectToggle,
                                            onSelectionChange = setBookSelection,
                                            onDragSelectionStartPrepare = onDragSelectionStartPrepare,
                                            onDragSelectionActiveChange = onDragSelectionActiveChange,
                                        )
                                    },
                                    detailContent = {
                                        val secondaryGroupToRender = currentSecondaryGroup ?: cachedSecondaryGroupRef.value
                                        if (secondaryGroupToRender != null) {
                                            key(secondaryGroupToRender.type, secondaryGroupToRender.key) {
                                                val secondaryItemsToRender = if (secondaryGroupToRender == currentSecondaryGroup) {
                                                    secondaryGroupItems
                                                } else {
                                                    cachedSecondaryItemsRef.value.orEmpty()
                                                }
                                                val secondaryFastScrollMode = remember(
                                                    secondaryGroupToRender.type,
                                                    settings.sortBy,
                                                ) {
                                                    if (secondaryGroupToRender.type == BookshelfGroupBy.Series) {
                                                        BookshelfFastScrollMode.SeriesVolume
                                                    } else {
                                                        BookshelfFastScrollMode.Sorted(sortBy = settings.sortBy)
                                                    }
                                                }
                                                BookshelfGroupDetailLayer(
                                                    items = secondaryItemsToRender,
                                                    viewMode = settings.viewMode,
                                                    gridColumns = columnCount,
                                                    listColumns = listColumns,
                                                    cardStyle = cardStyle,
                                                    fastScrollMode = secondaryFastScrollMode,
                                                    isLayerActive = currentSecondaryGroup != null,
                                                    isInitialDataLoaded = isInitialDataLoaded,
                                                    isRefreshing = isRefreshing,
                                                    isRefreshEnabled = !isInSelectionMode &&
                                                        !isDragSelecting &&
                                                        activeModal == BookshelfModal.None &&
                                                        !isSearchFiltering,
                                                    readingProgressMap = readingProgressMap,
                                                    uploadingBookProgressMap = uiState.uploadingBookProgressMap,
                                                    unreadUpdateBookUuids = uiState.unreadUpdateBookUuids,
                                                    selectedBookIds = selectedBookIds,
                                                    isInSelectionMode = isInSelectionMode,
                                                    contentPadding = detailContentPadding,
                                                    topBarBottomDp = topBarBottomDp,
                                                    topBarHeightPx = topBarHeightPx,
                                                    listTopAnchorHeightPx = detailListTopAnchorHeightPx,
                                                    scrollToTopController = scrollToTopController,
                                                    dismissKeyboardOnScroll = dismissKeyboardOnScroll,
                                                    onRefresh = { onAction(BookshelfAction.Refresh) },
                                                    onBookClick = onBookClickHandler,
                                                    onBookLongClick = onBookLongClick,
                                                    onGroupClick = null,
                                                    onGroupLongClick = null,
                                                    onGroupSelectToggle = null,
                                                    onSelectionChange = setBookSelection,
                                                    onDragSelectionStartPrepare = onDragSelectionStartPrepare,
                                                    onDragSelectionActiveChange = onDragSelectionActiveChange,
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
            )

            BookshelfSelectionDock(
                visible = isInSelectionMode,
                singleSelectedBookId = selectedBookIds.singleOrNull(),
                canTogglePin = pinSelectionTarget != null,
                isPinnedSelection = pinSelectionTarget?.allPinned == true,
                canMergeGroups = selectedMergeableGroups.size >= 2,
                canUploadToCloud = selectedLocalBookIds.isNotEmpty(),
                selectionBackProgressProvider = selectionBackProgressProvider,
                onTogglePin = {
                    pinSelectionTarget?.let { target ->
                        onAction(
                            BookshelfAction.SetPinnedItems(
                                bookUuids = target.bookUuids,
                                groups = target.groups,
                                pinned = !target.allPinned
                            )
                        )
                        applyInteractionState(currentInteractionState.clearSelection())
                    }
                },
                onOpenCategoryAssignment = {
                    interactionState = currentInteractionState.openCategoryAssignment(currentValidBookIds)
                },
                onOpenUploadToCloud = {
                    if (selectedLocalBookIds.isNotEmpty()) {
                        interactionState = currentInteractionState.openUploadToCloud(selectedLocalBookIds)
                    }
                },
                onOpenMergeGroups = {
                    if (activeMergeScope != null && selectedMergeableGroups.size >= 2) {
                        interactionState = currentInteractionState.openMergeGroups(activeMergeScope, selectedMergeableGroups)
                    }
                },
                onOpenBookDetail = { bookId -> onAction(BookshelfAction.OpenBookDetail(bookId)) },
                onOpenDeleteConfirm = {
                    interactionState = currentInteractionState.openDeleteConfirm(currentValidBookIds)
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    when (val modal = activeModal) {
        BookshelfModal.None -> Unit
        is BookshelfModal.AddCategoryDialog -> {
            val existingNames = remember(roomCategories) { roomCategories.map { it.name }.toSet() }
            CategoryEditorSheet(
                books = books,
                existingCategoryNames = existingNames,
                readingProgressMap = readingProgressMap,
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                },
                onConfirm = { result ->
                    onAction(
                        BookshelfAction.AddCategory(
                            name = result.name,
                            autoRule = result.autoRule,
                            selectAfterCreate = modal.returnToSelectionIds == null
                        )
                    )
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                }
            )
        }
        is BookshelfModal.CategoryAssignment -> {
            val singleBookId = modal.bookIds.singleOrNull()
            val assignedCategories by if (singleBookId != null) {
                getCategoriesForBook(singleBookId).collectAsState(initial = emptyList())
            } else {
                remember(singleBookId) { mutableStateOf(emptyList()) }
            }

            CategoryAssignmentDialog(
                allCategories = roomCategories,
                assignedCategories = assignedCategories,
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                },
                onCreateCategory = {
                    interactionState = currentInteractionState.openAddCategoryFromAssignment()
                },
                onConfirm = { categoryIds ->
                    onAction(BookshelfAction.SetBooksCategories(modal.bookIds, categoryIds))
                    interactionState = currentInteractionState.completeModalAction()
                }
            )
        }
        is BookshelfModal.DeleteConfirm -> {
            val count = modal.bookIds.size
            val confirmMessage = if (count == 1) {
                val singleBook = books.firstOrNull { it.id in modal.bookIds }
                stringResource(R.string.bookshelf_delete_confirm, singleBook?.title ?: "")
            } else {
                pluralStringResource(R.plurals.bookshelf_delete_multiple_confirm, count, count)
            }

            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_delete_title),
                message = confirmMessage,
                icon = AperireIcons.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(BookshelfAction.DeleteBooks(modal.bookIds))
                    interactionState = currentInteractionState.completeModalAction()
                },
                onDismiss = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                }
            )
        }
        is BookshelfModal.UploadToCloud -> {
            val targetBooks = remember(books, modal.bookIds) {
                books.filter { it.id in modal.bookIds && it.resolveImportOrigin() == BookImportOrigin.Local }
            }
            if (targetBooks.isNotEmpty()) {
                CloudUploadDestinationSheet(
                    books = targetBooks,
                    onDismissRequest = {
                        interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                    },
                    onEnqueued = { count ->
                        interactionState = currentInteractionState.completeModalAction()
                        if (count > 0) {
                            bookshelfScope.launch {
                                val res = snackbarHostState.showSnackbar(
                                    message = currentBookshelfResources.getQuantityString(
                                        R.plurals.cloud_upload_enqueued_snackbar,
                                        count,
                                        count
                                    ),
                                    actionLabel = currentBookshelfResources.getString(R.string.cloud_upload_snackbar_view),
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onOpenCloudTransfers()
                                }
                            }
                        }
                    },
                    onOpenAccounts = {
                        interactionState = currentInteractionState.completeModalAction()
                        onOpenAccounts()
                    }
                )
            }
        }
        is BookshelfModal.MergeGroups -> {
            MergeGroupsSheet(
                scope = modal.scope,
                groups = modal.groups,
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                },
                onConfirm = { canonicalName, sourceNames ->
                    onAction(
                        BookshelfAction.MergeGroups(
                            scope = modal.scope,
                            canonicalName = canonicalName,
                            sourceNames = sourceNames
                        )
                    )
                    interactionState = currentInteractionState.completeModalAction()
                }
            )
        }
        BookshelfModal.ViewOptionsBottomSheet -> {
            val currentCategoryLabel = when (selectedCategory) {
                BookshelfCategory.All -> stringResource(R.string.bookshelf_category_all)
                is BookshelfCategory.Custom -> selectedCategory.name
            }
            ViewOptionsBottomSheet(
                viewMode = settings.viewMode,
                groupBy = settings.groupBy,
                subGroupBy = settings.effectiveSubGroupBy,
                subGroupStyle = settings.subGroupStyle,
                sortBy = settings.sortBy,
                sortOrder = settings.sortOrder,
                rememberCategoryView = settings.rememberCategoryView,
                currentCategoryLabel = currentCategoryLabel,
                onViewModeChange = { newMode -> onAction(BookshelfAction.SetViewMode(newMode)) },
                onGroupByChange = { newGroupBy -> onAction(BookshelfAction.SetGroupBy(newGroupBy)) },
                onSubGroupByChange = { newSubGroupBy -> onAction(BookshelfAction.SetSubGroupBy(newSubGroupBy)) },
                onSubGroupStyleChange = { newStyle -> onAction(BookshelfAction.SetSubGroupStyle(newStyle)) },
                onSortByChange = { newSortBy -> onAction(BookshelfAction.SetSortBy(newSortBy)) },
                onSortOrderChange = { newSortOrder -> onAction(BookshelfAction.SetSortOrder(newSortOrder)) },
                onRememberCategoryViewChange = { enabled ->
                    onAction(BookshelfAction.SetRememberCategoryView(enabled))
                },
                onDismissRequest = {
                    interactionState = currentInteractionState.dismissModal(currentValidBookIds)
                }
            )
        }
    }
}

// endregion

// region 3. Top Bar & Selection Dock

@Composable
private fun BookshelfTopBarNavigationIcon(
    isInSelectionMode: Boolean,
    activeGroup: BookGroup?,
    drillDownGestureProgressProvider: () -> Float,
    selectionBackProgressProvider: () -> Float,
    onCloseSelection: () -> Unit,
    onBackFromGroup: () -> Unit,
) {
    AnimatedVisibility(
        visible = isInSelectionMode || activeGroup != null,
        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
            expandHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
            shrinkHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMedium)),
    ) {
        AnimatedContent(
            targetState = isInSelectionMode,
            transitionSpec = {
                (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                    scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ))
                    .togetherWith(
                        fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                            scaleOut(
                                targetScale = 0.72f,
                                animationSpec = spring(stiffness = Spring.StiffnessMedium)
                            )
                    )
            },
            label = "bookshelf_nav_icon_mode",
        ) { inSelection ->
            val progressProvider = if (inSelection) selectionBackProgressProvider else drillDownGestureProgressProvider
            IconButton(
                onClick = if (inSelection) onCloseSelection else onBackFromGroup,
                modifier = Modifier.graphicsLayer {
                    val p = progressProvider()
                    if (p > 0f) {
                        val s = 1f - p * 0.25f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - p * 0.85f).coerceIn(0f, 1f)
                    }
                }
            ) {
                Icon(
                    imageVector = if (inSelection) AperireIcons.Close else AperireIcons.ArrowBack,
                    contentDescription = stringResource(
                        if (inSelection) R.string.bookshelf_action_close_selection else R.string.action_back
                    )
                )
            }
        }
    }
}

@Composable
private fun BookshelfTopBarTitle(
    isInSelectionMode: Boolean,
    selectedCount: Int,
    activeGroup: BookGroup?,
    cachedGroup: BookGroup?,
    parentGroupName: String?,
    cachedParentGroupName: String?,
    drillDownGestureProgressProvider: () -> Float,
    selectionBackProgressProvider: () -> Float,
) {
    val targetState = when {
        isInSelectionMode -> "selection"
        activeGroup != null -> "group:${activeGroup.type.name}:${activeGroup.key}:${parentGroupName.orEmpty()}"
        else -> "home"
    }
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                .togetherWith(
                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                )
        },
        label = "bookshelf_title_anim"
    ) { mode ->
        when {
            mode == "selection" -> {
                Text(
                    text = pluralStringResource(R.plurals.bookshelf_selection_count, selectedCount, selectedCount),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        val p = selectionBackProgressProvider()
                        if (p > 0f) {
                            alpha = (1f - p * 0.75f).coerceIn(0f, 1f)
                            translationX = -p * 16.dp.toPx()
                        }
                    }
                )
            }
            mode.startsWith("group:") -> {
                val displayGroup = activeGroup ?: cachedGroup
                val displayParentName = if (activeGroup != null) parentGroupName else cachedParentGroupName
                displayGroup?.let { grp ->
                    val countText = pluralStringResource(R.plurals.bookshelf_group_book_count, grp.bookCount, grp.bookCount)
                    val subtitleText = if (!displayParentName.isNullOrBlank()) {
                        stringResource(R.string.bookshelf_subgroup_header_subtitle, displayParentName, countText)
                    } else {
                        countText
                    }
                    Column(
                        modifier = Modifier.graphicsLayer {
                            val p = drillDownGestureProgressProvider()
                            if (p > 0f) {
                                alpha = (1f - p * 0.75f).coerceIn(0f, 1f)
                                translationX = -p * 16.dp.toPx()
                            }
                        }
                    ) {
                        Text(
                            text = grp.resolveDisplayName(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            else -> {
                Text(
                    text = stringResource(R.string.bookshelf_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfTopBarActions(
    isInSelectionMode: Boolean,
    selectedBookIds: Set<Long>,
    selectionBackProgressProvider: () -> Float,
    targetSelectableBooks: List<Book>,
    onSelectAllToggle: (targetBooks: List<Book>) -> Unit,
    onOpenViewOptions: () -> Unit,
    onNavigateToImport: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    AnimatedContent(
        targetState = isInSelectionMode,
        transitionSpec = {
            (fadeIn(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) +
                scaleIn(
                    initialScale = 0.72f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ))
                .togetherWith(
                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                        scaleOut(
                            targetScale = 0.72f,
                            animationSpec = spring(stiffness = Spring.StiffnessMedium)
                        )
                )
        },
        label = "bookshelf_top_bar_actions"
    ) { inSelection ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (inSelection) {
                Modifier.graphicsLayer {
                    val p = selectionBackProgressProvider()
                    if (p > 0f) {
                        val s = 1f - p * 0.15f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - p * 0.85f).coerceIn(0f, 1f)
                    }
                }
            } else {
                Modifier
            }
        ) {
            if (inSelection) {
                val allSelected = targetSelectableBooks.isNotEmpty() && targetSelectableBooks.all { it.id in selectedBookIds }
                BookshelfTooltipIconButton(
                    icon = if (allSelected) AperireIcons.Deselect else AperireIcons.SelectAll,
                    label = stringResource(
                        if (allSelected) R.string.bookshelf_action_deselect_all else R.string.bookshelf_action_select_all
                    ),
                    onClick = { onSelectAllToggle(targetSelectableBooks) },
                )
            } else {
                BookshelfTooltipIconButton(
                    icon = AperireIcons.Sort,
                    label = stringResource(R.string.bookshelf_action_sort),
                    onClick = onOpenViewOptions,
                )
                BookshelfTooltipIconButton(
                    icon = AperireIcons.Add,
                    label = stringResource(R.string.bookshelf_import_cd),
                    onClick = onNavigateToImport,
                )
                actions()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfTooltipIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                Text(label)
            }
        },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            Icon(imageVector = icon, contentDescription = label)
        }
    }
}

/**
 * 书架多选态底部上下文悬浮操作栏：与主界面悬浮导航条共享相同底距与「左主药丸 + 右独立圆钮」几何语言，
 * 将批量对象操作下沉至拇指区并将删除动作独立隔离。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookshelfSelectionDock(
    visible: Boolean,
    singleSelectedBookId: Long?,
    canMergeGroups: Boolean,
    canUploadToCloud: Boolean,
    selectionBackProgressProvider: () -> Float,
    onOpenCategoryAssignment: () -> Unit,
    onOpenUploadToCloud: () -> Unit,
    onOpenMergeGroups: () -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    onOpenDeleteConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    canTogglePin: Boolean = false,
    isPinnedSelection: Boolean = false,
    onTogglePin: () -> Unit = {},
) {
    val navBars = WindowInsets.navigationBars
    val mandatoryGestures = WindowInsets.mandatorySystemGestures
    val ime = WindowInsets.ime
    val haptics = AperireHaptics.current
    val colors = MaterialTheme.colorScheme
    val shadowLevel = AperireShadowLevel.Floating

    // 退场过渡帧保留最后一次有效的单选 ID 与预测返回进度，避免按钮收缩或松手提交瞬间闪回跳变。
    val cachedSingleBookIdRef = remember { LastNonNullRef<Long>() }
    if (singleSelectedBookId != null) {
        cachedSingleBookIdRef.value = singleSelectedBookId
    }
    val latchedBackProgress = remember { floatArrayOf(0f) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
            scaleIn(
                initialScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = MotionTokens.BouncyInteractiveFloat,
            ) +
            slideInVertically(
                animationSpec = MotionTokens.bouncyInteractive<IntOffset>(),
                initialOffsetY = { it / 2 },
            ),
        exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
            scaleOut(
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = MotionTokens.SnappyNoBounceFloat,
            ) +
            slideOutVertically(
                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                targetOffsetY = { it / 2 },
            ),
        modifier = modifier
            .layout { measurable, constraints ->
                val rawBottom = maxOf(
                    navBars.getBottom(this),
                    mandatoryGestures.getBottom(this),
                    ime.getBottom(this),
                ) + DockMetrics.BottomMargin.roundToPx()
                val bleedBottomPx = shadowLevel.bleedBottom.roundToPx()
                val extraBottom = (rawBottom - bleedBottomPx).coerceAtLeast(0)
                val overflowOffsetY = (bleedBottomPx - rawBottom).coerceAtLeast(0)
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height + extraBottom) {
                    placeable.place(0, overflowOffsetY)
                }
            }
            .padding(
                top = (DockMetrics.ContentGap - shadowLevel.bleedTop).coerceAtLeast(0.dp),
                start = (DockMetrics.HorizontalMargin - shadowLevel.bleedHorizontal).coerceAtLeast(0.dp),
                end = (DockMetrics.HorizontalMargin - shadowLevel.bleedHorizontal).coerceAtLeast(0.dp),
            ),
    ) {
        // 离屏层（alpha < 1）外包阴影安全留白，防止预测返回与进出场淡变裁切 2D 双层软阴影。
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val p = if (visible) {
                        selectionBackProgressProvider().coerceIn(0f, 1f).also { latchedBackProgress[0] = it }
                    } else {
                        latchedBackProgress[0]
                    }
                    if (p > 0f) {
                        val scale = 1f - p * 0.08f
                        scaleX = scale
                        scaleY = scale
                        translationY = SELECTION_DOCK_BACK_SLIDE.toPx() * p
                        alpha = (1f - p * 0.85f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                }
                .padding(shadowLevel.bleedInsets),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SELECTION_DOCK_ITEM_GAP),
            ) {
                FloatingDockSurface {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .height(DockMetrics.Height)
                            .padding(horizontal = 8.dp),
                    ) {
                        SelectionDockActionButton(
                            icon = AperireIcons.Category,
                            label = stringResource(R.string.bookshelf_book_action_set_category),
                            tint = colors.primary,
                            onClick = onOpenCategoryAssignment,
                        )

                        SelectionDockConditionalSlot(visible = canTogglePin) {
                            val pinLabel = stringResource(
                                if (isPinnedSelection) R.string.bookshelf_action_unpin else R.string.bookshelf_action_pin
                            )
                            SelectionDockActionButton(
                                icon = if (isPinnedSelection) AperireIcons.KeepOff else AperireIcons.Keep,
                                label = pinLabel,
                                tint = if (isPinnedSelection) colors.onSecondaryContainer else colors.primary,
                                containerColor = if (isPinnedSelection) colors.secondaryContainer else Color.Transparent,
                                onClick = onTogglePin,
                            )
                        }

                        SelectionDockConditionalSlot(visible = canUploadToCloud) {
                            SelectionDockActionButton(
                                icon = AperireIcons.CloudUpload,
                                label = stringResource(R.string.bookshelf_book_action_upload_to_cloud),
                                tint = colors.primary,
                                onClick = onOpenUploadToCloud,
                            )
                        }

                        SelectionDockConditionalSlot(visible = canMergeGroups) {
                            SelectionDockActionButton(
                                icon = AperireIcons.Merge,
                                label = stringResource(R.string.bookshelf_action_merge_groups),
                                tint = colors.onSecondaryContainer,
                                containerColor = colors.secondaryContainer,
                                onClick = onOpenMergeGroups,
                            )
                        }

                        SelectionDockConditionalSlot(visible = singleSelectedBookId != null) {
                            SelectionDockActionButton(
                                icon = AperireIcons.Info,
                                label = stringResource(R.string.bookshelf_action_detail),
                                tint = colors.onSurfaceVariant,
                                onClick = {
                                    val targetId = singleSelectedBookId ?: cachedSingleBookIdRef.value
                                    if (targetId != null) {
                                        onOpenBookDetail(targetId)
                                    }
                                },
                            )
                        }
                    }
                }

                val deleteLabel = stringResource(R.string.bookshelf_book_action_delete)
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                            Text(deleteLabel)
                        }
                    },
                    state = rememberTooltipState(),
                ) {
                    FloatingDockSurface(
                        shape = CircleShape,
                        color = colors.errorContainer,
                        modifier = Modifier.size(DockMetrics.Height),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = ripple(color = colors.onErrorContainer),
                                    role = Role.Button,
                                    onClickLabel = deleteLabel,
                                ) {
                                    haptics.click()
                                    onOpenDeleteConfirm()
                                },
                        ) {
                            Icon(
                                imageVector = AperireIcons.Delete,
                                contentDescription = deleteLabel,
                                tint = colors.onErrorContainer,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionDockConditionalSlot(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
            scaleIn(initialScale = 0.78f, animationSpec = MotionTokens.SnappyToggleFloat) +
            expandHorizontally(animationSpec = MotionTokens.SmoothPlacementIntSize),
        exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
            scaleOut(targetScale = 0.78f, animationSpec = MotionTokens.SnappyNoBounceFloat) +
            shrinkHorizontally(animationSpec = MotionTokens.SnappyNoBounceIntSize),
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionDockActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    containerColor: Color = Color.Transparent,
) {
    val haptics = AperireHaptics.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                Text(label)
            }
        },
        state = rememberTooltipState(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = SELECTION_DOCK_ACTION_WIDTH, height = SELECTION_DOCK_ACTION_HEIGHT)
                .clip(PillShape)
                .background(containerColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(color = tint),
                    role = Role.Button,
                    onClickLabel = label,
                ) {
                    haptics.click()
                    onClick()
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

// endregion

// region 4. Drill-Down Container & Predictive Back

private const val DRILL_DOWN_BACKWARD_CLOSE_MS = 280
private const val DRILL_DOWN_TARGET_SCALE = 0.90f
private const val DRILL_DOWN_CLOSE_END_SCALE = 0.92f
private const val DRILL_DOWN_MASTER_SINK_SCALE = 0.93f
private val DRILL_DOWN_EDGE_MARGIN = 8.dp
private val DRILL_DOWN_MAX_Y_SHIFT = 16.dp
private val DRILL_DOWN_MAX_CORNER = 24.dp
private val DRILL_DOWN_MAX_ELEVATION = 10.dp
private const val DRILL_DOWN_SCRIM_LIGHT = 0.22f
private const val DRILL_DOWN_SCRIM_DARK = 0.65f

private class DrillDownFrameSnapshot(
    val masterScale: Float,
    val masterAlpha: Float,
    val detailScale: Float,
    val detailTranslationX: Float,
    val detailTranslationY: Float,
    val detailAlpha: Float,
    val detailCornerRadiusPx: Float,
    val detailShadowElevationPx: Float,
    val scrimAlpha: Float,
)

/**
 * 可变原子帧状态持有器：120Hz 动画全程原地更新各通道 FloatState（零堆分配），
 * 且 master / scrim / detail 三个图层各自只订阅相关字段，避免无效 Draw 失效。
 */
@Stable
private class DrillDownFrameState(initialDetailActive: Boolean) {
    var masterScale by mutableFloatStateOf(if (initialDetailActive) DRILL_DOWN_MASTER_SINK_SCALE else 1f)
    var masterAlpha by mutableFloatStateOf(if (initialDetailActive) 0f else 1f)
    var detailScale by mutableFloatStateOf(if (initialDetailActive) 1f else DRILL_DOWN_TARGET_SCALE)
    var detailTranslationX by mutableFloatStateOf(0f)
    var detailTranslationY by mutableFloatStateOf(0f)
    var detailAlpha by mutableFloatStateOf(if (initialDetailActive) 1f else 0f)
    var detailCornerRadiusPx by mutableFloatStateOf(0f)
    var detailShadowElevationPx by mutableFloatStateOf(0f)
    var scrimAlpha by mutableFloatStateOf(0f)

    fun snapshot(): DrillDownFrameSnapshot = DrillDownFrameSnapshot(
        masterScale = masterScale,
        masterAlpha = masterAlpha,
        detailScale = detailScale,
        detailTranslationX = detailTranslationX,
        detailTranslationY = detailTranslationY,
        detailAlpha = detailAlpha,
        detailCornerRadiusPx = detailCornerRadiusPx,
        detailShadowElevationPx = detailShadowElevationPx,
        scrimAlpha = scrimAlpha,
    )

    fun update(
        masterScale: Float = this.masterScale,
        masterAlpha: Float = this.masterAlpha,
        detailScale: Float = this.detailScale,
        detailTranslationX: Float = 0f,
        detailTranslationY: Float = 0f,
        detailAlpha: Float = this.detailAlpha,
        detailCornerRadiusPx: Float = 0f,
        detailShadowElevationPx: Float = 0f,
        scrimAlpha: Float = 0f,
    ) {
        this.masterScale = masterScale
        this.masterAlpha = masterAlpha
        this.detailScale = detailScale
        this.detailTranslationX = detailTranslationX
        this.detailTranslationY = detailTranslationY
        this.detailAlpha = detailAlpha
        this.detailCornerRadiusPx = detailCornerRadiusPx
        this.detailShadowElevationPx = detailShadowElevationPx
        this.scrimAlpha = scrimAlpha
    }

    fun resetToMasterIdle() = update(
        masterScale = 1f,
        masterAlpha = 1f,
        detailScale = DRILL_DOWN_TARGET_SCALE,
        detailAlpha = 0f,
    )

    fun resetToDetailIdle() = update(
        masterScale = DRILL_DOWN_MASTER_SINK_SCALE,
        masterAlpha = 0f,
        detailScale = 1f,
        detailAlpha = 1f,
    )
}

@Stable
private class BookshelfDrillDownController(
    initialActive: Boolean,
    private val scope: CoroutineScope,
    private val emphasizedEasing: Easing,
    private val onChromeProgressChange: (Float) -> Unit,
) {
    enum class Phase {
        Idle,
        Opening,
        Closing,
        PredictiveGesture,
        PredictiveCommit,
        PredictiveCancel,
    }

    private var phase = Phase.Idle
    var isDetailVisible by mutableStateOf(initialActive)
        private set
    var isMasterInputBlocked by mutableStateOf(initialActive)
        private set
    val frame = DrillDownFrameState(initialDetailActive = initialActive)

    var containerSize: IntSize = IntSize.Zero

    private val gestureInterpolator = createAospGestureInterpolator()
    private val animatorInterpolator = AccelerateDecelerateInterpolator()

    private var animationJob: Job? = null
    private var density = 1f
    private var maxCornerPx = 0f
    private var maxElevationPx = 0f
    private var marginPx = 0f
    private var maxYShiftPx = 0f
    private var maxScrimAlpha = DRILL_DOWN_SCRIM_LIGHT

    private var startY = 0f
    private var touchY = 0f
    private var swipeEdge = NavigationEvent.EDGE_LEFT
    private var rawProgress = 0f
    private var gestureProgress = 0f
    private var velocity = 0f
    private var lastEventTime = 0L
    private var chromeExitProgress = 0f

    fun updateMetrics(
        density: Float,
        windowCornerRadiusPx: Float,
        darkTheme: Boolean,
    ) {
        this.density = density
        marginPx = DRILL_DOWN_EDGE_MARGIN.value * density
        maxYShiftPx = DRILL_DOWN_MAX_Y_SHIFT.value * density
        maxElevationPx = DRILL_DOWN_MAX_ELEVATION.value * density
        maxCornerPx = minOf(windowCornerRadiusPx, DRILL_DOWN_MAX_CORNER.value * density)
        maxScrimAlpha = if (darkTheme) DRILL_DOWN_SCRIM_DARK else DRILL_DOWN_SCRIM_LIGHT
    }

    fun syncActiveState(active: Boolean) {
        if (active) {
            when (phase) {
                Phase.Opening, Phase.PredictiveGesture, Phase.PredictiveCancel -> Unit
                Phase.Idle -> if (!isDetailVisible) startOpening()
                Phase.Closing, Phase.PredictiveCommit -> startOpening()
            }
        } else {
            when (phase) {
                Phase.Closing, Phase.PredictiveCommit -> Unit
                Phase.Idle -> if (isDetailVisible) startBackwardClose()
                Phase.Opening, Phase.PredictiveGesture, Phase.PredictiveCancel -> startBackwardClose()
            }
        }
    }

    fun startPredictiveGesture(touchY: Float, swipeEdge: Int) {
        if (containerSize.width <= 0 || containerSize.height <= 0) return
        animationJob?.cancel()
        animationJob = null
        this.startY = touchY
        this.touchY = touchY
        this.swipeEdge = swipeEdge
        rawProgress = 0f
        gestureProgress = 0f
        velocity = 0f
        lastEventTime = SystemClock.uptimeMillis()
        isDetailVisible = true
        isMasterInputBlocked = true
        phase = Phase.PredictiveGesture
        updatePredictiveGestureFrame(0f)
    }

    fun updatePredictiveGesture(progress: Float, touchY: Float) {
        if (phase != Phase.PredictiveGesture) return
        val now = SystemClock.uptimeMillis()
        val dt = now - lastEventTime
        val clamped = progress.coerceIn(0f, 1f)
        if (dt > 0L) {
            velocity = (clamped - rawProgress) * 1000f / dt
        }
        lastEventTime = now
        this.touchY = touchY
        updatePredictiveGestureFrame(clamped)
    }

    fun commitPredictiveBack(onDismissRequest: () -> Unit) {
        if (phase != Phase.PredictiveGesture) {
            onDismissRequest()
            return
        }
        animationJob?.cancel()
        val startFrame = frame.snapshot()
        val startVelocity = if (gestureProgress < 0.1f) -1.2f else (-velocity).coerceIn(-10f, 0f)
        val dir = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        val targetX = startFrame.detailTranslationX + (ACTIVITY_OFFSET_DP * 0.45f * density) * dir

        // 必须先切入 PredictiveCommit 并独立于返回手势回调启动动画，再立即派发退栈状态。
        phase = Phase.PredictiveCommit
        animationJob = scope.launch {
            coroutineScope {
                val fling = Animatable(1f)
                val flingJob = launch {
                    fling.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                            visibilityThreshold = 0.0075f,
                        ),
                        initialVelocity = startVelocity,
                    )
                }
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = ACTIVITY_TRANSITION_MILLIS,
                        easing = { animatorInterpolator.getInterpolation(it) },
                    ),
                ) { fraction, _ ->
                    val spatialProgress = emphasizedEasing.transform(fraction)
                    val flingScale = min(fling.value, 1f)
                    val nextDetailAlpha = max(1f - fraction * 5f, 0f)
                    isMasterInputBlocked = nextDetailAlpha > 0.2f
                    frame.update(
                        masterScale = lerp(startFrame.masterScale, 1f, spatialProgress),
                        masterAlpha = 1f,
                        detailScale = lerp(startFrame.detailScale, DRILL_DOWN_TARGET_SCALE, spatialProgress) * flingScale,
                        detailTranslationX = lerp(startFrame.detailTranslationX, targetX, spatialProgress),
                        detailTranslationY = startFrame.detailTranslationY,
                        detailAlpha = nextDetailAlpha,
                        detailCornerRadiusPx = startFrame.detailCornerRadiusPx,
                        detailShadowElevationPx = startFrame.detailShadowElevationPx * max(1f - fraction * 3f, 0f),
                        scrimAlpha = startFrame.scrimAlpha * (1f - fraction),
                    )
                }
                flingJob.cancel()
            }
            settleMasterIdle()
        }
        onDismissRequest()
    }

    fun cancelPredictiveBack() {
        if (phase != Phase.PredictiveGesture) return
        animationJob?.cancel()
        phase = Phase.PredictiveCancel
        animationJob = scope.launch {
            if (rawProgress > 0f) {
                animate(
                    initialValue = rawProgress,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                        visibilityThreshold = 0.0075f,
                    ),
                ) { value, _ ->
                    updatePredictiveGestureFrame(value.coerceIn(0f, 1f))
                }
            }
            settleDetailIdle()
        }
    }

    private fun startOpening() {
        animationJob?.cancel()
        val startP = if (phase == Phase.Idle) {
            0f
        } else {
            ((frame.detailScale - DRILL_DOWN_TARGET_SCALE) / (1f - DRILL_DOWN_TARGET_SCALE)).coerceIn(0f, 0.5f)
        }
        phase = Phase.Opening
        isDetailVisible = true
        isMasterInputBlocked = true
        updateChromeProgress(0f)

        animationJob = scope.launch {
            animate(
                initialValue = startP,
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { value, _ ->
                val clamped = value.coerceIn(0f, 1f)
                frame.update(
                    masterScale = lerp(1f, DRILL_DOWN_MASTER_SINK_SCALE, clamped),
                    masterAlpha = (1f - clamped * 1.4f).coerceIn(0f, 1f),
                    detailScale = DRILL_DOWN_TARGET_SCALE + (1f - DRILL_DOWN_TARGET_SCALE) * value,
                    detailAlpha = (clamped / 0.55f).coerceIn(0f, 1f),
                    detailCornerRadiusPx = (maxCornerPx * 0.8f * (1f - clamped)).coerceAtLeast(0f),
                    detailShadowElevationPx = (maxElevationPx * (1f - clamped)).coerceAtLeast(0f),
                    scrimAlpha = maxScrimAlpha * clamped,
                )
            }
            settleDetailIdle()
        }
    }

    private fun startBackwardClose() {
        animationJob?.cancel()
        val startFrame = frame.snapshot()
        phase = Phase.Closing
        isDetailVisible = true
        updateChromeProgress(0f)

        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = DRILL_DOWN_BACKWARD_CLOSE_MS,
                    easing = LinearEasing,
                ),
            ) { fraction, _ ->
                val spatial = emphasizedEasing.transform(fraction)
                val nextDetailAlpha = max(startFrame.detailAlpha * (1f - fraction * 3.5f), 0f)
                isMasterInputBlocked = nextDetailAlpha > 0.2f
                frame.update(
                    masterScale = lerp(startFrame.masterScale, 1f, spatial),
                    masterAlpha = lerp(startFrame.masterAlpha, 1f, (fraction * 2f).coerceIn(0f, 1f)),
                    detailScale = lerp(startFrame.detailScale, DRILL_DOWN_CLOSE_END_SCALE, spatial),
                    detailAlpha = nextDetailAlpha,
                    detailCornerRadiusPx = maxCornerPx * 0.75f * spatial,
                    detailShadowElevationPx = maxElevationPx * (1f - fraction),
                    scrimAlpha = maxScrimAlpha * (1f - fraction),
                )
            }
            settleMasterIdle()
        }
    }

    private fun updatePredictiveGestureFrame(progress: Float) {
        rawProgress = progress
        gestureProgress = gestureInterpolator.getInterpolation(progress)

        val scale = lerp(1f, DRILL_DOWN_TARGET_SCALE, gestureProgress)
        val width = containerSize.width.toFloat()
        val height = containerSize.height.toFloat()
        val dir = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        val maxLateralShift = max(0f, width * (1f - DRILL_DOWN_TARGET_SCALE) / 2f - marginPx)
        val maxAllowedYShift = min(
            maxYShiftPx,
            max(0f, height * (1f - scale) / 2f - marginPx),
        )

        frame.update(
            masterScale = DRILL_DOWN_MASTER_SINK_SCALE +
                (1f - DRILL_DOWN_MASTER_SINK_SCALE) * (0.45f * gestureProgress),
            masterAlpha = 1f,
            detailScale = scale,
            detailTranslationX = maxLateralShift * gestureProgress * dir,
            detailTranslationY = computeAospVerticalShift(
                touchY = touchY,
                startY = startY,
                containerHeight = height,
                maxShiftPx = maxAllowedYShift,
            ),
            // 手势预测期顶层卡片始终保持完全不透明，避免两层封面重影。
            detailAlpha = 1f,
            detailCornerRadiusPx = maxCornerPx * gestureProgress,
            detailShadowElevationPx = maxElevationPx * gestureProgress,
            scrimAlpha = maxScrimAlpha * (1f - 0.35f * gestureProgress),
        )
        updateChromeProgress(gestureProgress)
    }

    private fun settleDetailIdle() {
        phase = Phase.Idle
        isDetailVisible = true
        isMasterInputBlocked = true
        frame.resetToDetailIdle()
        rawProgress = 0f
        gestureProgress = 0f
        updateChromeProgress(0f)
    }

    private fun settleMasterIdle() {
        phase = Phase.Idle
        isDetailVisible = false
        isMasterInputBlocked = false
        frame.resetToMasterIdle()
        rawProgress = 0f
        gestureProgress = 0f
        updateChromeProgress(0f)
    }

    private fun updateChromeProgress(value: Float) {
        if (chromeExitProgress != value) {
            chromeExitProgress = value
            onChromeProgressChange(value)
        }
    }
}

private class CachedRoundedShapeHolder {
    private var cachedRadiusPx: Int = -1
    private var cachedShape: RoundedCornerShape? = null

    fun resolve(radiusPx: Float): RoundedCornerShape {
        val rounded = radiusPx.roundToInt().coerceAtLeast(1)
        val existing = cachedShape
        if (existing != null && cachedRadiusPx == rounded) {
            return existing
        }
        return RoundedCornerShape(rounded.toFloat()).also {
            cachedRadiusPx = rounded
            cachedShape = it
        }
    }
}

@Composable
private fun BookshelfDrillDownContainer(
    isDetailActive: Boolean,
    onDismissRequest: () -> Unit,
    onGestureProgressChange: (Float) -> Unit,
    masterContent: @Composable () -> Unit,
    detailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val emphasizedEasing = rememberAospEmphasizedEasing()
    val isDrillDownBackEnabled = enabled && isDetailActive
    val currentOnGestureProgressChange by rememberUpdatedState(onGestureProgressChange)
    val controller = remember(scope, emphasizedEasing) {
        BookshelfDrillDownController(
            initialActive = isDetailActive,
            scope = scope,
            emphasizedEasing = emphasizedEasing,
            onChromeProgressChange = { currentOnGestureProgressChange(it) },
        )
    }

    val view = LocalView.current
    val density = LocalDensity.current.density
    val surfaceColor = MaterialTheme.colorScheme.surface
    val isDarkTheme = remember(surfaceColor) { surfaceColor.luminance() < 0.5f }
    val cornerRadiusPx = remember(view, density) { view.windowCornerRadius() }
    val detailShapeCache = remember { CachedRoundedShapeHolder() }

    controller.updateMetrics(
        density = density,
        windowCornerRadiusPx = cornerRadiusPx,
        darkTheme = isDarkTheme,
    )

    LaunchedEffect(isDetailActive) {
        controller.syncActiveState(isDetailActive)
    }

    var drillDownGestureStarted by remember { mutableStateOf(false) }
    NavigationBackGestureHandler(
        enabled = isDrillDownBackEnabled,
        onBackStart = { event ->
            drillDownGestureStarted = true
            controller.startPredictiveGesture(
                touchY = event.touchY,
                swipeEdge = event.swipeEdge,
            )
            controller.updatePredictiveGesture(
                progress = event.progress,
                touchY = event.touchY,
            )
        },
        onBackProgress = { event ->
            if (!drillDownGestureStarted) {
                drillDownGestureStarted = true
                controller.startPredictiveGesture(
                    touchY = event.touchY,
                    swipeEdge = event.swipeEdge,
                )
            }
            controller.updatePredictiveGesture(
                progress = event.progress,
                touchY = event.touchY,
            )
        },
        onBackCancel = {
            if (drillDownGestureStarted) {
                drillDownGestureStarted = false
                controller.cancelPredictiveBack()
            }
        },
        onBackComplete = {
            if (drillDownGestureStarted) {
                drillDownGestureStarted = false
                controller.commitPredictiveBack(onDismissRequest)
            } else {
                onDismissRequest()
            }
        },
    )

    val blockMasterInput = isDetailActive || controller.isMasterInputBlocked

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    controller.containerSize = size
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = controller.frame
                    scaleX = f.masterScale
                    scaleY = f.masterScale
                    alpha = f.masterAlpha
                }
                .then(
                    if (blockMasterInput) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val parentAnchorVisible = LocalCoverAnchorVisibleProvider.current
            val masterAnchorVisibleProvider: () -> Boolean = remember(parentAnchorVisible, isDetailActive) {
                { parentAnchorVisible() && !isDetailActive }
            }
            CompositionLocalProvider(LocalCoverAnchorVisibleProvider provides masterAnchorVisibleProvider) {
                masterContent()
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = controller.frame.scrimAlpha
                    if (alpha > 0.001f) {
                        drawRect(color = Color.Black, alpha = alpha)
                    }
                }
        )

        if (controller.isDetailVisible) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val f = controller.frame
                        translationX = f.detailTranslationX
                        translationY = f.detailTranslationY
                        scaleX = f.detailScale
                        scaleY = f.detailScale
                        alpha = f.detailAlpha
                        shadowElevation = f.detailShadowElevationPx
                        if (f.detailCornerRadiusPx > 0.5f) {
                            shape = detailShapeCache.resolve(f.detailCornerRadiusPx)
                            clip = true
                        } else {
                            shape = RectangleShape
                            clip = false
                        }
                    }
            ) {
                detailContent()
            }
        }
    }
}

// endregion

// region 5. Bookshelf Pages & Unified Item Canvas

private class BookshelfLayerScrollStates(
    val gridState: LazyGridState,
    val listState: LazyListState,
    val featherScrollOffsetProvider: () -> Float,
)

@Composable
private fun rememberBookshelfLayerScrollStates(
    viewMode: BookshelfViewMode,
    listColumns: Int,
    isInitialDataLoaded: Boolean,
    scrollToTopEnabled: Boolean,
    listTopAnchorHeightPx: Float,
    scrollToTopController: DockScrollToTopController?,
): BookshelfLayerScrollStates {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val currentViewMode by rememberUpdatedState(viewMode)
    val currentListColumns by rememberUpdatedState(listColumns)
    val currentInitialDataLoaded by rememberUpdatedState(isInitialDataLoaded)
    val usesGridContainer = viewMode == BookshelfViewMode.Grid || listColumns > 1

    DockScrollToTopEffect(
        controller = scrollToTopController,
        gridState = gridState,
        enabled = scrollToTopEnabled && usesGridContainer,
        hasZeroHeightTopAnchor = true,
    )
    DockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
        enabled = scrollToTopEnabled && !usesGridContainer,
        topAnchorHeightPx = listTopAnchorHeightPx,
    )
    val featherScrollOffsetProvider = remember(gridState, listState) {
        {
            if (!currentInitialDataLoaded) 0f
            else if (currentViewMode == BookshelfViewMode.Grid || currentListColumns > 1) gridState.headerFeatherScrollOffsetPx()
            else listState.headerFeatherScrollOffsetPx()
        }
    }
    return remember(gridState, listState, featherScrollOffsetProvider) {
        BookshelfLayerScrollStates(
            gridState = gridState,
            listState = listState,
            featherScrollOffsetProvider = featherScrollOffsetProvider,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfGroupDetailLayer(
    items: List<BookshelfDisplayItem>,
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    listColumns: Int,
    cardStyle: BookCardStyle,
    fastScrollMode: BookshelfFastScrollMode,
    isLayerActive: Boolean,
    isInitialDataLoaded: Boolean,
    isRefreshing: Boolean,
    isRefreshEnabled: Boolean,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    selectedBookIds: Set<Long>,
    isInSelectionMode: Boolean,
    contentPadding: PaddingValues,
    topBarBottomDp: Dp,
    topBarHeightPx: Int,
    listTopAnchorHeightPx: Float,
    scrollToTopController: DockScrollToTopController?,
    dismissKeyboardOnScroll: NestedScrollConnection,
    onRefresh: () -> Unit,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onBookLongClick: (Long) -> Unit,
    onGroupClick: ((BookGroup) -> Unit)?,
    onGroupLongClick: ((BookGroup) -> Unit)?,
    onGroupSelectToggle: ((BookGroup) -> Unit)?,
    onSelectionChange: (Set<Long>) -> Unit,
    onDragSelectionStartPrepare: () -> Unit,
    onDragSelectionActiveChange: (Boolean) -> Unit,
) {
    val pullRefreshState = rememberPullToRefreshState()
    val scrollStates = rememberBookshelfLayerScrollStates(
        viewMode = viewMode,
        listColumns = listColumns,
        isInitialDataLoaded = isInitialDataLoaded,
        scrollToTopEnabled = isLayerActive,
        listTopAnchorHeightPx = listTopAnchorHeightPx,
        scrollToTopController = scrollToTopController,
    )
    val topBarHeightPxProvider = remember(topBarHeightPx) { { topBarHeightPx } }

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullRefreshState,
            enabled = isLayerActive && isRefreshEnabled,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topBarBottomDp)
                )
            },
            modifier = Modifier.fillMaxSize()
        ) {
            BookshelfItemCanvas(
                items = items,
                viewMode = viewMode,
                gridColumns = gridColumns,
                listColumns = listColumns,
                cardStyle = cardStyle,
                fastScrollMode = fastScrollMode,
                isPageActive = isLayerActive,
                fastScrollerEnabled = isLayerActive,
                readingProgressMap = readingProgressMap,
                uploadingBookProgressMap = uploadingBookProgressMap,
                unreadUpdateBookUuids = unreadUpdateBookUuids,
                selectedBookIds = selectedBookIds,
                isInSelectionMode = isInSelectionMode,
                contentPadding = contentPadding,
                gridState = scrollStates.gridState,
                listState = scrollStates.listState,
                onBookClick = onBookClick,
                onBookLongClick = onBookLongClick,
                onGroupClick = onGroupClick,
                onGroupLongClick = onGroupLongClick,
                onGroupSelectToggle = onGroupSelectToggle,
                onSelectionChange = onSelectionChange,
                onDragSelectionStartPrepare = onDragSelectionStartPrepare,
                onDragSelectionActiveChange = onDragSelectionActiveChange,
                modifier = Modifier.nestedScroll(dismissKeyboardOnScroll),
                scrollContainerModifier = Modifier.aperireTopEdgeFade(
                    scrollOffsetPxProvider = scrollStates.featherScrollOffsetProvider,
                    headerHeightPxProvider = topBarHeightPxProvider,
                )
            )
        }
    }
}

@Composable
private fun BookshelfCategoryPage(
    category: BookshelfCategory,
    pageData: BookshelfCategoryPageData,
    adaptiveColumns: Int,
    listColumns: Int,
    isCurrentPage: Boolean,
    isMasterActive: Boolean,
    isMasterRevealActive: Boolean,
    isInitialDataLoaded: Boolean,
    isSearchFiltering: Boolean,
    trimmedSearchQuery: String,
    hasActiveSearchFilter: Boolean,
    allMatchedCount: Int,
    effectiveSearchScrollKey: Any,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    selectedBookIds: Set<Long>,
    isInSelectionMode: Boolean,
    contentPadding: PaddingValues,
    topBarHeightPx: Int,
    headerHeightPxProvider: () -> Int,
    listTopAnchorHeightPx: Float,
    scrollToTopController: DockScrollToTopController?,
    dismissKeyboardOnScroll: NestedScrollConnection,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onBookLongClick: (Long) -> Unit,
    onGroupClick: (BookGroup) -> Unit,
    onGroupLongClick: (BookGroup) -> Unit,
    onGroupSelectToggle: (BookGroup) -> Unit,
    onSelectionChange: (Set<Long>) -> Unit,
    onDragSelectionStartPrepare: () -> Unit,
    onDragSelectionActiveChange: (Boolean) -> Unit,
    onSelectAllCategory: () -> Unit,
    onClearSearchFilters: () -> Unit,
) {
    val pageSettings = pageData.settings
    val pageColumnCount = if (pageSettings.gridColumns in 2..8) {
        pageSettings.gridColumns
    } else {
        adaptiveColumns
    }
    val pageCardStyle = remember(
        pageSettings.skeuomorphicCover,
        pageSettings.gridProgressStyle,
        pageSettings.listProgressStyle,
        pageSettings.showImportOriginBadge,
        pageSettings.gridTitleDisplay,
        pageSettings.listDensity,
    ) {
        BookCardStyle(
            skeuomorphicCover = pageSettings.skeuomorphicCover,
            gridProgressStyle = pageSettings.gridProgressStyle,
            listProgressStyle = pageSettings.listProgressStyle,
            showImportOriginBadge = pageSettings.showImportOriginBadge,
            gridTitleDisplay = pageSettings.gridTitleDisplay,
            listDensity = pageSettings.listDensity,
        )
    }

    val scrollStates = rememberBookshelfLayerScrollStates(
        viewMode = pageSettings.viewMode,
        listColumns = listColumns,
        isInitialDataLoaded = isInitialDataLoaded,
        scrollToTopEnabled = isMasterActive && isCurrentPage,
        listTopAnchorHeightPx = listTopAnchorHeightPx,
        scrollToTopController = scrollToTopController,
    )
    val currentPageViewMode by rememberUpdatedState(pageSettings.viewMode)
    val currentListColumns by rememberUpdatedState(listColumns)
    val currentIsCurrentPage by rememberUpdatedState(isCurrentPage)

    var lastScrolledSearchKey by remember { mutableStateOf(effectiveSearchScrollKey) }
    LaunchedEffect(effectiveSearchScrollKey) {
        if (lastScrolledSearchKey != effectiveSearchScrollKey) {
            lastScrolledSearchKey = effectiveSearchScrollKey
            val currentUsesGrid = currentPageViewMode == BookshelfViewMode.Grid || currentListColumns > 1
            if (currentIsCurrentPage) {
                if (currentUsesGrid) {
                    scrollStates.gridState.scrollToTopSmoothly(hasZeroHeightTopAnchor = true)
                } else {
                    scrollStates.listState.scrollToTopSmoothly(topAnchorHeightPx = listTopAnchorHeightPx)
                }
            } else {
                if (currentUsesGrid) {
                    scrollStates.gridState.scrollToItem(0)
                } else {
                    scrollStates.listState.scrollToItem(0)
                }
            }
        }
    }

    val topBarHeightPxProvider = remember(topBarHeightPx) { { topBarHeightPx } }
    val isPageEmpty = pageData.books.isEmpty()

    Box(modifier = Modifier.fillMaxSize()) {
        BookshelfItemCanvas(
            items = pageData.displayItems,
            viewMode = pageSettings.viewMode,
            gridColumns = pageColumnCount,
            listColumns = listColumns,
            cardStyle = pageCardStyle,
            fastScrollMode = if (trimmedSearchQuery.isNotEmpty()) {
                BookshelfFastScrollMode.SearchRelevance
            } else {
                BookshelfFastScrollMode.Sorted(
                    sortBy = pageSettings.sortBy,
                    groupBy = pageSettings.groupBy,
                )
            },
            isPageActive = isMasterActive && isCurrentPage,
            fastScrollerEnabled = !isMasterRevealActive && !isPageEmpty && isCurrentPage && isMasterActive,
            readingProgressMap = readingProgressMap,
            uploadingBookProgressMap = uploadingBookProgressMap,
            unreadUpdateBookUuids = unreadUpdateBookUuids,
            selectedBookIds = selectedBookIds,
            isInSelectionMode = isInSelectionMode,
            contentPadding = contentPadding,
            gridState = scrollStates.gridState,
            listState = scrollStates.listState,
            onBookClick = onBookClick,
            onBookLongClick = onBookLongClick,
            onGroupClick = onGroupClick,
            onGroupLongClick = onGroupLongClick,
            onGroupSelectToggle = onGroupSelectToggle,
            onSelectionChange = onSelectionChange,
            onDragSelectionStartPrepare = onDragSelectionStartPrepare,
            onDragSelectionActiveChange = onDragSelectionActiveChange,
            modifier = Modifier.nestedScroll(dismissKeyboardOnScroll),
            scrollContainerModifier = Modifier.aperireTopEdgeFade(
                scrollOffsetPxProvider = scrollStates.featherScrollOffsetProvider,
                headerHeightPxProvider = headerHeightPxProvider,
                topBarHeightPxProvider = topBarHeightPxProvider,
            )
        )

        AnimatedVisibility(
            visible = isPageEmpty,
            enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
                scaleIn(initialScale = 0.94f, animationSpec = MotionTokens.SmoothPlacementFloat),
            exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
                scaleOut(targetScale = 0.96f, animationSpec = MotionTokens.SnappyNoBounceFloat),
            modifier = Modifier.fillMaxSize()
        ) {
            BookshelfCategoryEmptyState(
                category = category,
                isSearchFiltering = isSearchFiltering,
                trimmedSearchQuery = trimmedSearchQuery,
                hasActiveSearchFilter = hasActiveSearchFilter,
                allMatchedCount = allMatchedCount,
                contentPadding = contentPadding,
                onSelectAllCategory = onSelectAllCategory,
                onClearSearchFilters = onClearSearchFilters,
            )
        }
    }
}

@Composable
private fun BookshelfCategoryEmptyState(
    category: BookshelfCategory,
    isSearchFiltering: Boolean,
    trimmedSearchQuery: String,
    hasActiveSearchFilter: Boolean,
    allMatchedCount: Int,
    contentPadding: PaddingValues,
    onSelectAllCategory: () -> Unit,
    onClearSearchFilters: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        if (isSearchFiltering) {
            val showSwitchToAllAction = category != BookshelfCategory.All && allMatchedCount > 0
            val emptyTitle = if (trimmedSearchQuery.isNotEmpty()) {
                stringResource(R.string.search_not_found, trimmedSearchQuery)
            } else {
                stringResource(R.string.search_filter_not_found)
            }
            AperireEmptyState(
                icon = AperireIcons.Search,
                title = emptyTitle,
                decoration = AperireEmptyStateDecoration.Catalog,
                compact = true,
                action = when {
                    showSwitchToAllAction -> {
                        {
                            FilledTonalButton(onClick = onSelectAllCategory) {
                                Text(stringResource(R.string.search_view_all_results, allMatchedCount))
                            }
                        }
                    }
                    hasActiveSearchFilter -> {
                        {
                            FilledTonalButton(onClick = onClearSearchFilters) {
                                Text(stringResource(R.string.search_clear_filters))
                            }
                        }
                    }
                    else -> null
                }
            )
        } else {
            AperireEmptyState(
                icon = AperireIcons.Explore,
                title = stringResource(R.string.bookshelf_empty_title),
                description = stringResource(R.string.bookshelf_empty_desc),
                decoration = AperireEmptyStateDecoration.Sparkles,
            )
        }
    }
}

/**
 * 纯粹的图书陈列画布，合并网格/列表渲染管线与封面预热，供 Master 与 Detail 双层复用。
 */
@Composable
private fun BookshelfItemCanvas(
    items: List<BookshelfDisplayItem>,
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    cardStyle: BookCardStyle,
    fastScrollMode: BookshelfFastScrollMode,
    fastScrollerEnabled: Boolean,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    selectedBookIds: Set<Long>,
    isInSelectionMode: Boolean,
    contentPadding: PaddingValues,
    gridState: LazyGridState,
    listState: LazyListState,
    onBookClick: (Book, lastChapter: Int, isOpeningAsCover: Boolean) -> Unit,
    onBookLongClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    scrollContainerModifier: Modifier = Modifier,
    isPageActive: Boolean = true,
    listColumns: Int = 1,
    onGroupClick: ((BookGroup) -> Unit)? = null,
    onGroupLongClick: ((BookGroup) -> Unit)? = null,
    onGroupSelectToggle: ((BookGroup) -> Unit)? = null,
    onSelectionChange: ((Set<Long>) -> Unit)? = null,
    onDragSelectionStartPrepare: (() -> Unit)? = null,
    onDragSelectionActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val haptics = AperireHaptics.current
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val currentItems by rememberUpdatedState(items)
    val currentSelectedBookIds by rememberUpdatedState(selectedBookIds)
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnBookLongClick by rememberUpdatedState(onBookLongClick)
    val currentOnGroupClick by rememberUpdatedState(onGroupClick)
    val currentOnGroupLongClick by rememberUpdatedState(onGroupLongClick)
    val currentOnGroupSelectToggle by rememberUpdatedState(onGroupSelectToggle)
    val currentOnSelectionChange by rememberUpdatedState(onSelectionChange)
    val currentOnDragSelectionStartPrepare by rememberUpdatedState(onDragSelectionStartPrepare)
    val currentOnDragSelectionActiveChange by rememberUpdatedState(onDragSelectionActiveChange)
    val currentIsInSelectionMode by rememberUpdatedState(isInSelectionMode)
    val currentReadingProgressMap by rememberUpdatedState(readingProgressMap)
    var isFastScrollDragging by remember { mutableStateOf(false) }
    val dragSelectionController = rememberBookshelfDragSelectionController(
        onDragActiveChange = onDragSelectionActiveChange,
    )
    LaunchedEffect(!isPageActive, items.isEmpty(), isFastScrollDragging) {
        if (!isPageActive || items.isEmpty() || isFastScrollDragging) {
            dragSelectionController.finish(currentOnDragSelectionActiveChange)
        }
    }
    val startItemDragSelection: (String, () -> Unit) -> Unit = remember(dragSelectionController) {
        { itemId, fallbackLongClick ->
            val selectionUpdater = currentOnSelectionChange
            val dataIndex = currentItems.indexOfFirst { it.id == itemId }
            if (selectionUpdater != null && dataIndex >= 0) {
                currentOnDragSelectionStartPrepare?.invoke()
                dragSelectionController.startFromLongPress(
                    anchorIndex = dataIndex,
                    items = currentItems,
                    currentSelection = currentSelectedBookIds,
                    onSelectionChange = selectionUpdater,
                    onDragActiveChange = currentOnDragSelectionActiveChange,
                )
            } else {
                fallbackLongClick()
            }
        }
    }

    val usesGridContainer = viewMode == BookshelfViewMode.Grid || listColumns > 1
    val effectiveGridColumns = if (viewMode == BookshelfViewMode.Grid) gridColumns else listColumns

    val gridCoverSizePx = remember(containerWidthPx, contentPadding, layoutDirection, gridColumns, density) {
        val horizontalPaddingPx = with(density) {
            (contentPadding.calculateLeftPadding(layoutDirection) +
                contentPadding.calculateRightPadding(layoutDirection)).toPx()
        }
        val spacingPx = with(density) { 12.dp.toPx() * (gridColumns - 1).coerceAtLeast(0) }
        val cellWidthPx = ((containerWidthPx - horizontalPaddingPx - spacingPx) / gridColumns.coerceAtLeast(1))
            .roundToInt()
            .coerceAtLeast(1)
        val cellHeightPx = (cellWidthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(cellWidthPx, cellHeightPx)
    }
    val listCoverSizePx = remember(density, cardStyle.listDensity) {
        BookCardDefaults.resolveListCoverSizePx(density, cardStyle.listDensity)
    }

    LaunchedEffect(isPageActive, items, viewMode, usesGridContainer, effectiveGridColumns, gridCoverSizePx, listCoverSizePx) {
        if (!isPageActive || items.isEmpty()) return@LaunchedEffect
        val targetSize = if (viewMode == BookshelfViewMode.Grid) gridCoverSizePx else listCoverSizePx
        val lookaheadCount = if (usesGridContainer) effectiveGridColumns * 3 else 8
        val fallbackLastVisible = if (usesGridContainer) effectiveGridColumns * 2 else 6
        val prefetchedIndices = HashSet<Int>(lookaheadCount * 2)
        snapshotFlow {
            var firstVisible = -1
            var lastVisible = -1
            if (usesGridContainer) {
                val visible = gridState.layoutInfo.visibleItemsInfo
                for (i in visible.indices) {
                    val dataIndex = visible[i].index - 1
                    if (dataIndex >= 0) {
                        if (firstVisible < 0) firstVisible = dataIndex
                        lastVisible = dataIndex
                    }
                }
            } else {
                val visible = listState.layoutInfo.visibleItemsInfo
                for (i in visible.indices) {
                    val dataIndex = visible[i].index - 1
                    if (dataIndex >= 0) {
                        if (firstVisible < 0) firstVisible = dataIndex
                        lastVisible = dataIndex
                    }
                }
            }
            Triple(
                isFastScrollDragging,
                if (firstVisible >= 0) firstVisible else 0,
                if (lastVisible >= 0) lastVisible else fallbackLastVisible,
            )
        }.collectLatest { (dragging, firstVisible, lastVisible) ->
            if (dragging) {
                delay(80L)
            }
            val startIndex = firstVisible.coerceIn(0, items.lastIndex)
            val endExclusive = (lastVisible + 1 + lookaheadCount).coerceAtMost(items.size)
            val singleCoverFiles = mutableListOf<File>()
            val collageTileFiles = mutableListOf<File>()
            collectDisplayItemCoverFiles(
                context = context,
                items = items,
                startIndex = startIndex,
                endExclusive = endExclusive,
                singleCoverFiles = singleCoverFiles,
                collageTileFiles = collageTileFiles,
                prefetchedIndices = prefetchedIndices,
            )
            if (singleCoverFiles.isNotEmpty()) {
                preloadBookCovers(context, singleCoverFiles, targetSize)
            }
            if (collageTileFiles.isNotEmpty()) {
                val tileTargetSize = IntSize(
                    (targetSize.width / 2).coerceAtLeast(32),
                    (targetSize.height / 2).coerceAtLeast(45)
                )
                preloadBookCovers(context, collageTileFiles, tileTargetSize)
            }
        }
    }

    val isFastScrollerActive = fastScrollerEnabled && items.isNotEmpty()
    val progressPercentForFastScroll = remember(isFastScrollerActive, fastScrollMode, readingProgressMap) {
        if (isFastScrollerActive &&
            fastScrollMode is BookshelfFastScrollMode.Sorted &&
            fastScrollMode.sortBy == BookshelfSortBy.ReadingProgress
        ) {
            readingProgressMap.mapValues { (_, progress) -> progress.readProgressPercent }
        } else {
            emptyMap()
        }
    }
    val fastScrollLabels = rememberBookshelfFastScrollLabels(
        items = items,
        mode = fastScrollMode,
        readingProgressByBookId = progressPercentForFastScroll,
        enabled = isFastScrollerActive,
    )
    val isFullSpanItem = remember(items, viewMode) {
        { index: Int ->
            val item = items.getOrNull(index)
            item is BookshelfDisplayItem.SectionHeader ||
                (viewMode == BookshelfViewMode.List && item is BookshelfDisplayItem.Group)
        }
    }
    val listItemKindForIndex = remember(items) {
        { index: Int ->
            when (items.getOrNull(index)) {
                is BookshelfDisplayItem.SectionHeader -> FastScrollItemKind.SectionHeader
                is BookshelfDisplayItem.Group -> FastScrollItemKind.ExpandedGroup
                else -> FastScrollItemKind.Standard
            }
        }
    }
    val listTopAnchorHeightPx = with(density) { BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT.toPx() }
    val fastScrollState = if (usesGridContainer) {
        rememberLazyGridFastScrollState(
            gridState = gridState,
            itemCount = items.size,
            columns = effectiveGridColumns,
            isFullSpanItem = isFullSpanItem,
            headerItemCount = 1,
            topAnchorHeightPx = 0f,
        )
    } else {
        rememberLazyListFastScrollState(
            listState = listState,
            itemCount = items.size,
            itemKindForIndex = listItemKindForIndex,
            headerItemCount = 1,
            topAnchorHeightPx = listTopAnchorHeightPx,
        )
    }
    val fastScrollLabelForIndex = remember(fastScrollLabels) {
        { dataIndex: Int -> fastScrollLabels.getOrNull(dataIndex) }
    }

    val anchoredGridPadding = remember(contentPadding, layoutDirection) {
        PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = (contentPadding.calculateTopPadding() - BOOKSHELF_GRID_ITEM_SPACING).coerceAtLeast(0.dp),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding()
        )
    }
    val anchoredListPadding = remember(contentPadding, layoutDirection) {
        PaddingValues(
            start = (contentPadding.calculateStartPadding(layoutDirection) - BookCardDefaults.ListShadowBleedHorizontal).coerceAtLeast(0.dp),
            top = (contentPadding.calculateTopPadding() - BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT - BookCardDefaults.ListShadowBleedTop).coerceAtLeast(0.dp),
            end = (contentPadding.calculateEndPadding(layoutDirection) - BookCardDefaults.ListShadowBleedHorizontal).coerceAtLeast(0.dp),
            bottom = (contentPadding.calculateBottomPadding() - BookCardDefaults.ListShadowBleedBottom).coerceAtLeast(0.dp)
        )
    }
    val viewportTopInsetPx = with(density) { contentPadding.calculateTopPadding().toPx() }
    val viewportBottomInsetPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
    val activeContainerPadding = if (viewMode == BookshelfViewMode.Grid) anchoredGridPadding else anchoredListPadding
    val dragSelectBinding = if (isPageActive && onSelectionChange != null) {
        rememberBookshelfDragSelectBinding(
            controller = dragSelectionController,
            items = items,
            selectedBookIds = selectedBookIds,
            usesGridContainer = usesGridContainer,
            gridState = gridState,
            listState = listState,
            containerContentPadding = activeContainerPadding,
            viewportTopInsetPx = viewportTopInsetPx,
            viewportBottomInsetPx = viewportBottomInsetPx,
            onSelectionChange = onSelectionChange,
            onDragActiveChange = onDragSelectionActiveChange,
            onItemCross = { haptics.subtleTick() },
        )
    } else {
        null
    }
    val containerModifier = Modifier
        .then(if (dragSelectBinding != null) Modifier.bookshelfDragSelect(dragSelectBinding) else Modifier)
        .then(scrollContainerModifier)
        .fillMaxSize()

    val activeCoverTargetSizePx = if (viewMode == BookshelfViewMode.Grid) gridCoverSizePx else listCoverSizePx
    val sectionHorizontalPadding = if (viewMode == BookshelfViewMode.Grid) 0.dp else BookCardDefaults.ListShadowBleedHorizontal
    val stableIsInSelectionModeProvider = remember { { currentIsInSelectionMode } }
    val stableReadingProgressMapProvider = remember { { currentReadingProgressMap } }
    val stableOnBookClick: (Book, Int, Boolean) -> Unit = remember {
        { book, lastChapter, isOpeningAsCover -> currentOnBookClick(book, lastChapter, isOpeningAsCover) }
    }
    val stableOnBookLongClick: (Long) -> Unit = remember { { bookId -> currentOnBookLongClick(bookId) } }
    val stableOnGroupClick: (BookGroup) -> Unit = remember { { group -> currentOnGroupClick?.invoke(group) } }
    val stableOnGroupLongClick: (BookGroup) -> Unit = remember { { group -> currentOnGroupLongClick?.invoke(group) } }
    val stableOnGroupSelectToggle: (BookGroup) -> Unit = remember {
        { group -> (currentOnGroupSelectToggle ?: currentOnGroupLongClick)?.invoke(group) }
    }
    val hasGroupSelectionToggle = onGroupSelectToggle != null || onGroupLongClick != null
    val resolvedGroupSelectToggle = if (hasGroupSelectionToggle) stableOnGroupSelectToggle else null
    val cellCallbacks = remember(
        stableIsInSelectionModeProvider,
        stableReadingProgressMapProvider,
        stableOnBookClick,
        stableOnBookLongClick,
        stableOnGroupClick,
        stableOnGroupLongClick,
        resolvedGroupSelectToggle,
        startItemDragSelection,
    ) {
        BookshelfCellCallbacks(
            isInSelectionModeProvider = stableIsInSelectionModeProvider,
            readingProgressMapProvider = stableReadingProgressMapProvider,
            onBookClick = stableOnBookClick,
            onBookLongClick = stableOnBookLongClick,
            onGroupClick = stableOnGroupClick,
            onGroupLongClick = stableOnGroupLongClick,
            onGroupSelectToggle = resolvedGroupSelectToggle,
            startItemDragSelection = startItemDragSelection,
        )
    }

    @Composable
    fun RenderDisplayItem(index: Int, item: BookshelfDisplayItem, modifier: Modifier = Modifier) {
        when (item) {
            is BookshelfDisplayItem.SectionHeader -> {
                val sectionGroup = item.group
                val isAllSelected = sectionGroup != null &&
                    sectionGroup.books.isNotEmpty() &&
                    sectionGroup.books.all { it.id in selectedBookIds }
                BookshelfSectionHeader(
                    header = item,
                    isFirstSection = index == 0,
                    isInSelectionMode = isInSelectionMode,
                    isAllSelected = isAllSelected,
                    onToggleGroupSelection = resolvedGroupSelectToggle,
                    horizontalPadding = sectionHorizontalPadding,
                    modifier = modifier,
                )
            }
            is BookshelfDisplayItem.SingleBook -> {
                val book = item.book
                val readingProgress = readingProgressMap[book.id]
                val lastChapter = readingProgress?.resumeChapterIndex ?: 0
                val isOpeningAsCover = book.isOpeningAsCover(lastChapter)
                BookshelfSingleBookCell(
                    itemId = item.id,
                    book = book,
                    viewMode = viewMode,
                    cardStyle = cardStyle,
                    coverTargetSizePx = activeCoverTargetSizePx,
                    lastChapter = lastChapter,
                    isOpeningAsCover = isOpeningAsCover,
                    progressPercent = readingProgress?.readProgressPercent ?: 0f,
                    isUploading = uploadingBookProgressMap.containsKey(book.id),
                    uploadProgress = uploadingBookProgressMap[book.id],
                    hasRemoteUpdate = book.bookUuid in unreadUpdateBookUuids,
                    isPinned = item.isPinned,
                    isSelected = book.id in selectedBookIds,
                    isInSelectionMode = isInSelectionMode,
                    callbacks = cellCallbacks,
                    modifier = modifier,
                )
            }
            is BookshelfDisplayItem.Group -> {
                val group = item.group
                val groupSelection = BookGroupSelection.resolve(group, selectedBookIds)
                BookshelfGroupCell(
                    itemId = item.id,
                    group = group,
                    isPinned = item.isPinned,
                    viewMode = viewMode,
                    cardStyle = cardStyle,
                    coverTargetSizePx = activeCoverTargetSizePx,
                    groupSelection = groupSelection,
                    isInSelectionMode = isInSelectionMode,
                    uploadingBookProgressMap = uploadingBookProgressMap,
                    unreadUpdateBookUuids = unreadUpdateBookUuids,
                    callbacks = cellCallbacks,
                    modifier = modifier,
                )
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (usesGridContainer) {
            val isGridView = viewMode == BookshelfViewMode.Grid
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(effectiveGridColumns),
                contentPadding = activeContainerPadding,
                horizontalArrangement = Arrangement.spacedBy(if (isGridView) BOOKSHELF_GRID_ITEM_SPACING else 8.dp),
                verticalArrangement = if (isGridView) Arrangement.spacedBy(BOOKSHELF_GRID_ITEM_SPACING) else Arrangement.Top,
                modifier = containerModifier
            ) {
                // 零高度稳定顶部锚点，防止排序/搜索导致首项移位时 LazyGrid 追随旧首项 key 瞬移滚动位置，确保重排动画完整播放。
                item(
                    key = BOOKSHELF_TOP_ANCHOR_KEY,
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "top_anchor"
                ) {
                    Spacer(modifier = Modifier.fillMaxWidth().height(0.dp))
                }
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.id },
                    span = { _, item ->
                        if (item is BookshelfDisplayItem.SectionHeader || (!isGridView && item is BookshelfDisplayItem.Group)) {
                            GridItemSpan(maxLineSpan)
                        } else {
                            GridItemSpan(1)
                        }
                    },
                    contentType = { _, item -> bookshelfItemContentType(item) }
                ) { index, item ->
                    RenderDisplayItem(
                        index = index,
                        item = item,
                        modifier = Modifier.bookshelfAnimateItem(this),
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = anchoredListPadding,
                modifier = containerModifier
            ) {
                // 高度匹配顶栏羽化阈值，同时稳定首项锚点并保持顶部羽化滚动偏移连续递进。
                item(key = BOOKSHELF_TOP_ANCHOR_KEY, contentType = "top_anchor") {
                    Spacer(modifier = Modifier.fillMaxWidth().height(BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT))
                }
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.id },
                    contentType = { _, item -> bookshelfItemContentType(item) }
                ) { index, item ->
                    RenderDisplayItem(
                        index = index,
                        item = item,
                        modifier = Modifier.bookshelfAnimateItem(this),
                    )
                }
            }
        }

        AperireFastScrollerOverlay(
            state = fastScrollState,
            enabled = isFastScrollerActive && !dragSelectionController.isActive,
            trackPadding = contentPadding,
            labelForIndex = fastScrollLabelForIndex,
            onDraggingChange = { isFastScrollDragging = it },
        )
    }
}

private fun bookshelfItemContentType(item: BookshelfDisplayItem): String = when (item) {
    is BookshelfDisplayItem.SingleBook -> "single_book"
    is BookshelfDisplayItem.Group -> "group"
    is BookshelfDisplayItem.SectionHeader -> "section_header"
}

private fun Modifier.bookshelfAnimateItem(scope: LazyGridItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = MotionTokens.SmoothPlacementFloat,
        placementSpec = MotionTokens.ItemReorderPlacement,
        fadeOutSpec = MotionTokens.ItemReorderFadeOut,
    )
}

private fun Modifier.bookshelfAnimateItem(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = MotionTokens.SmoothPlacementFloat,
        placementSpec = MotionTokens.ItemReorderPlacement,
        fadeOutSpec = MotionTokens.ItemReorderFadeOut,
    )
}

@Stable
private class BookshelfCellCallbacks(
    val isInSelectionModeProvider: () -> Boolean,
    val readingProgressMapProvider: () -> Map<Long, ReadingProgress>,
    val onBookClick: (Book, Int, Boolean) -> Unit,
    val onBookLongClick: (Long) -> Unit,
    val onGroupClick: (BookGroup) -> Unit,
    val onGroupLongClick: (BookGroup) -> Unit,
    val onGroupSelectToggle: ((BookGroup) -> Unit)?,
    val startItemDragSelection: (String, () -> Unit) -> Unit,
)

/**
 * 仅消费单卡标量属性，避免全量集合（选中集合、阅读进度表）变化时触发未变动卡片的重组。
 */
@Composable
private fun BookshelfSingleBookCell(
    itemId: String,
    book: Book,
    viewMode: BookshelfViewMode,
    cardStyle: BookCardStyle,
    coverTargetSizePx: IntSize,
    lastChapter: Int,
    isOpeningAsCover: Boolean,
    progressPercent: Float,
    isUploading: Boolean,
    uploadProgress: Float?,
    hasRemoteUpdate: Boolean,
    isPinned: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    callbacks: BookshelfCellCallbacks,
    modifier: Modifier = Modifier,
) {
    val itemOnClick = remember(book, lastChapter, isOpeningAsCover, callbacks) {
        { callbacks.onBookClick(book, lastChapter, isOpeningAsCover) }
    }
    val itemOnLongClick = remember(itemId, book.id, callbacks) {
        { callbacks.startItemDragSelection(itemId) { callbacks.onBookLongClick(book.id) } }
    }
    BookCard(
        book = book,
        onClick = itemOnClick,
        onLongClick = itemOnLongClick,
        viewMode = viewMode,
        style = cardStyle,
        progressPercent = progressPercent,
        isUploading = isUploading,
        uploadProgress = uploadProgress,
        hasRemoteUpdate = hasRemoteUpdate,
        isOpeningAsCover = isOpeningAsCover,
        isPinned = isPinned,
        isSelected = isSelected,
        isInSelectionMode = isInSelectionMode,
        coverTargetSizePx = coverTargetSizePx,
        modifier = modifier,
    )
}

@Composable
private fun BookshelfGroupCell(
    itemId: String,
    group: BookGroup,
    isPinned: Boolean,
    viewMode: BookshelfViewMode,
    cardStyle: BookCardStyle,
    coverTargetSizePx: IntSize,
    groupSelection: BookGroupSelection,
    isInSelectionMode: Boolean,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    callbacks: BookshelfCellCallbacks,
    modifier: Modifier = Modifier,
) {
    val itemOnClick = remember(group, callbacks) {
        {
            if (callbacks.isInSelectionModeProvider()) {
                (callbacks.onGroupSelectToggle ?: callbacks.onGroupLongClick).invoke(group)
            } else {
                callbacks.onGroupClick(group)
            }
            Unit
        }
    }
    val itemOnLongClick = remember(itemId, group, callbacks) {
        { callbacks.startItemDragSelection(itemId) { callbacks.onGroupLongClick(group) } }
    }
    if (viewMode == BookshelfViewMode.Grid) {
        BookGroupCard(
            group = group,
            onClick = itemOnClick,
            onLongClick = itemOnLongClick,
            isPinned = isPinned,
            selection = groupSelection,
            isInSelectionMode = isInSelectionMode,
            viewMode = BookshelfViewMode.Grid,
            style = cardStyle,
            unreadUpdateBookUuids = unreadUpdateBookUuids,
            coverTargetSizePx = coverTargetSizePx,
            modifier = modifier,
        )
    } else {
        val itemOnBookClick = remember(itemId, callbacks) {
            { clickedBook: Book ->
                val lastChapter = callbacks.readingProgressMapProvider()[clickedBook.id]?.resumeChapterIndex ?: 0
                val isOpeningAsCover = clickedBook.isOpeningAsCover(lastChapter)
                callbacks.onBookClick(clickedBook, lastChapter, isOpeningAsCover)
            }
        }
        val itemOnBookLongClick = remember(itemId, callbacks) {
            { clickedBook: Book -> callbacks.onBookLongClick(clickedBook.id) }
        }
        val itemIsBookOpeningAsCover = remember(itemId, callbacks) {
            { clickedBook: Book ->
                val lastChapter = callbacks.readingProgressMapProvider()[clickedBook.id]?.resumeChapterIndex ?: 0
                clickedBook.isOpeningAsCover(lastChapter)
            }
        }
        BookGroupCard(
            group = group,
            onClick = itemOnClick,
            onLongClick = itemOnLongClick,
            onBookClick = itemOnBookClick,
            onBookLongClick = itemOnBookLongClick,
            isBookOpeningAsCover = itemIsBookOpeningAsCover,
            isPinned = isPinned,
            selection = groupSelection,
            isInSelectionMode = isInSelectionMode,
            viewMode = BookshelfViewMode.List,
            style = cardStyle,
            uploadingBookProgressMap = uploadingBookProgressMap,
            unreadUpdateBookUuids = unreadUpdateBookUuids,
            modifier = modifier,
        )
    }
}

internal fun resolveAdaptiveBookshelfGridColumns(contentWidthDp: Dp): Int = when {
    contentWidthDp < 600.dp -> 3
    contentWidthDp < 760.dp -> 4
    contentWidthDp < 920.dp -> 5
    contentWidthDp < 1120.dp -> 6
    contentWidthDp < 1320.dp -> 7
    else -> 8
}

internal fun resolveAdaptiveBookshelfListColumns(contentWidthDp: Dp): Int = when {
    contentWidthDp < 600.dp -> 1
    contentWidthDp < 1200.dp -> 2
    else -> 3
}

@Composable
private fun BookshelfSectionHeader(
    header: BookshelfDisplayItem.SectionHeader,
    isFirstSection: Boolean,
    isInSelectionMode: Boolean,
    isAllSelected: Boolean,
    onToggleGroupSelection: ((BookGroup) -> Unit)?,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier
) {
    val sectionTitle = header.resolveDisplayTitle()
    val sectionGroup = header.group
    val sectionIcon = when (header.subGroupType) {
        BookshelfGroupBy.Author -> AperireIcons.Person
        BookshelfGroupBy.Series -> AperireIcons.LibraryBooks
        BookshelfGroupBy.Directory -> AperireIcons.Folder
        BookshelfGroupBy.Origin -> AperireIcons.Cloud
        BookshelfGroupBy.None -> null
    }
    val canToggleSelection = isInSelectionMode && sectionGroup != null && onToggleGroupSelection != null

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = if (isFirstSection) 2.dp else 14.dp,
                bottom = 2.dp
            )
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (canToggleSelection) {
                    Modifier.clickable(
                        role = Role.Checkbox,
                        onClick = { onToggleGroupSelection.invoke(sectionGroup) }
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        if (sectionIcon != null && header.title != null) {
            Icon(
                imageVector = sectionIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = sectionTitle,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (header.isPinned) {
            Icon(
                imageVector = AperireIcons.KeepFilled,
                contentDescription = stringResource(R.string.bookshelf_pinned_badge_cd),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = pluralStringResource(R.plurals.bookshelf_group_book_count, header.bookCount, header.bookCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        if (canToggleSelection) {
            Icon(
                imageVector = if (isAllSelected) AperireIcons.CheckCircle else AperireIcons.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isAllSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// endregion

// region 6. Startup Reveal Curtain & Internal Holders

private data class CurtainRoundedRect(
    val topLeft: Offset,
    val size: Size,
    val cornerRadius: CornerRadius,
    val color: Color,
)

/**
 * 纯 Canvas 硬件绘制的冷启动扫光揭幕帷幕。
 *
 * 零子组件树与零指针拦截（100% 透传滑动与点击）；所有骨架几何在 [drawWithCache] 内按真实视口尺寸一次计算并铺满全屏，
 * 沿精确单位对角向量 `(cos60°, sin60°)` 执行单层离屏 `DstIn` 剥离与零离屏前沿光带，做到 `p = 1f` 与视觉揭完精确同帧收束。
 */
private val REVEAL_DST_IN_COLORS = listOf(Color.Transparent, Color.Black)

@Composable
private fun BookshelfRevealCurtain(
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    cardStyle: BookCardStyle,
    topBarBottomDp: Dp,
    contentTopDp: Dp,
    horizontalPadding: Dp,
    isWaitingForData: Boolean,
    revealProgressProvider: () -> Float,
    sheenColor: Color,
    sheenMaxAlpha: Float,
    isDarkSurface: Boolean,
    modifier: Modifier = Modifier,
) {
    // 仅在等待首份数据期间挂载无限 Shimmer 动画，进入揭幕即卸载以避免 680ms 额外 120Hz 空转。
    val shimmerPhaseProvider: () -> Float = if (isWaitingForData) {
        val shimmerTransition = rememberInfiniteTransition(label = "bookshelf_curtain_shimmer")
        val shimmerPhaseState = shimmerTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = BOOKSHELF_SHIMMER_DURATION_MS,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "bookshelf_curtain_shimmer_phase",
        )
        remember(shimmerPhaseState) { { shimmerPhaseState.value } }
    } else {
        remember { { 0f } }
    }

    val curtainBgColor = AperireScaffoldDefaults.containerColor
    val dockContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val dockActivePillColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val listCardContainerColor = MaterialTheme.colorScheme.surfaceBright
    val boneBaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val shimmerIdleAlpha = if (isDarkSurface) 0.08f else 0.28f
    val shimmerIdleColors = remember(sheenColor, shimmerIdleAlpha) {
        listOf(Color.Transparent, sheenColor.copy(alpha = shimmerIdleAlpha), Color.Transparent)
    }

    Box(modifier = modifier) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val canvasWidth = size.width
                    val canvasHeight = size.height
                    val totalSpan = canvasWidth * BOOKSHELF_REVEAL_COS + canvasHeight * BOOKSHELF_REVEAL_SIN
                    val feather = totalSpan * BOOKSHELF_REVEAL_FEATHER_RATIO
                    val shimmerBand = totalSpan * BOOKSHELF_SHIMMER_BAND_RATIO

                    val padH = horizontalPadding.toPx()
                    val topBarPx = topBarBottomDp.toPx()
                    val contentTopPx = contentTopDp.toPx()
                    val coverRadiusPx = (if (cardStyle.skeuomorphicCover) 3.dp else 6.dp).toPx()
                    val coverCorner = CornerRadius(coverRadiusPx, coverRadiusPx)
                    val textCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    val boneStrong = boneBaseColor.copy(alpha = 0.60f)
                    val boneMedium = boneBaseColor.copy(alpha = 0.48f)
                    val boneLight = boneBaseColor.copy(alpha = 0.34f)
                    val boneFaint = boneBaseColor.copy(alpha = 0.24f)

                    val shapes = buildList {
                        // 1. 悬浮分类栏骨架（与 BookshelfCategoryFloatingDock 像素级对齐）
                        val dockTop = topBarPx + CategoryDockMetrics.VerticalPadding.toPx()
                        val dockHeight = CategoryDockMetrics.Height.toPx()
                        val dockWidth = (canvasWidth - padH * 2f).coerceAtLeast(0f)
                        val dockCorner = CornerRadius(dockHeight / 2f, dockHeight / 2f)
                        add(CurtainRoundedRect(Offset(padH, dockTop), Size(dockWidth, dockHeight), dockCorner, dockContainerColor))

                        val pillGap = 6.dp.toPx()
                        val dockInnerPad = 6.dp.toPx()
                        var pillX = padH + dockInnerPad
                        val pillSpecs = listOf(
                            Triple(64.dp.toPx(), 26.dp.toPx(), dockActivePillColor),
                            Triple(54.dp.toPx(), 22.dp.toPx(), boneMedium),
                            Triple(68.dp.toPx(), 22.dp.toPx(), boneLight),
                        )
                        for ((pw, ph, color) in pillSpecs) {
                            if (pillX + pw < padH + dockWidth - 36.dp.toPx()) {
                                add(
                                    CurtainRoundedRect(
                                        topLeft = Offset(pillX, dockTop + (dockHeight - ph) / 2f),
                                        size = Size(pw, ph),
                                        cornerRadius = CornerRadius(ph / 2f, ph / 2f),
                                        color = color,
                                    )
                                )
                                pillX += pw + pillGap
                            }
                        }
                        val dotSize = 22.dp.toPx()
                        if (dockWidth > dotSize + dockInnerPad * 2f) {
                            add(
                                CurtainRoundedRect(
                                    topLeft = Offset(
                                        padH + dockWidth - dockInnerPad - dotSize,
                                        dockTop + (dockHeight - dotSize) / 2f
                                    ),
                                    size = Size(dotSize, dotSize),
                                    cornerRadius = CornerRadius(dotSize / 2f, dotSize / 2f),
                                    color = boneLight,
                                )
                            )
                        }

                        // 2. 书架网格 / 列表骨架（自动铺满视口高度）
                        if (viewMode == BookshelfViewMode.Grid) {
                            val cols = gridColumns.coerceAtLeast(1)
                            val spacing = BOOKSHELF_GRID_ITEM_SPACING.toPx()
                            val cellWidth = ((canvasWidth - padH * 2f - spacing * (cols - 1)) / cols).coerceAtLeast(1f)
                            val coverHeight = cellWidth / BUNKOBON_ASPECT_RATIO
                            val titleGap = 6.dp.toPx()
                            val lineGap = 4.dp.toPx()
                            val titleH = 14.dp.toPx()
                            val subH = 11.dp.toPx()
                            val textInset = 2.dp.toPx()
                            val isCoverOnly = cardStyle.gridTitleDisplay == BookshelfGridTitleDisplay.CoverOnly
                            val isTwoLines = cardStyle.gridTitleDisplay == BookshelfGridTitleDisplay.TwoLines
                            val rowHeight = if (isCoverOnly) {
                                coverHeight
                            } else {
                                coverHeight + titleGap + titleH +
                                    (if (isTwoLines) lineGap + titleH else 0f) +
                                    lineGap + subH
                            }

                            var rowTop = contentTopPx
                            while (rowTop < canvasHeight) {
                                for (col in 0 until cols) {
                                    val left = padH + col * (cellWidth + spacing)
                                    add(
                                        CurtainRoundedRect(
                                            Offset(left, rowTop),
                                            Size(cellWidth, coverHeight),
                                            coverCorner,
                                            boneStrong,
                                        )
                                    )
                                    if (!isCoverOnly) {
                                        var textY = rowTop + coverHeight + titleGap
                                        val innerW = (cellWidth - textInset * 2f).coerceAtLeast(0f)
                                        add(
                                            CurtainRoundedRect(
                                                Offset(left + textInset, textY),
                                                Size(innerW * 0.85f, titleH),
                                                textCorner,
                                                boneMedium,
                                            )
                                        )
                                        textY += titleH + lineGap
                                        if (isTwoLines) {
                                            add(
                                                CurtainRoundedRect(
                                                    Offset(left + textInset, textY),
                                                    Size(innerW * 0.62f, titleH),
                                                    textCorner,
                                                    boneLight,
                                                )
                                            )
                                            textY += titleH + lineGap
                                        }
                                        add(
                                            CurtainRoundedRect(
                                                Offset(left + textInset, textY),
                                                Size(innerW * 0.50f, subH),
                                                textCorner,
                                                boneLight,
                                            )
                                        )
                                    }
                                }
                                rowTop += rowHeight + spacing
                            }
                        } else {
                            appendListRevealCurtainShapes(
                                cardStyle = cardStyle,
                                canvasWidth = canvasWidth,
                                canvasHeight = canvasHeight,
                                padH = padH,
                                contentTopPx = contentTopPx,
                                coverCorner = coverCorner,
                                textCorner = textCorner,
                                listCardContainerColor = listCardContainerColor,
                                boneStrong = boneStrong,
                                boneMedium = boneMedium,
                                boneLight = boneLight,
                                boneFaint = boneFaint,
                                density = this@drawWithCache,
                            )
                        }
                    }

                    onDrawBehind {
                        drawRect(curtainBgColor)
                        for (index in shapes.indices) {
                            val rect = shapes[index]
                            drawRoundRect(
                                color = rect.color,
                                topLeft = rect.topLeft,
                                size = rect.size,
                                cornerRadius = rect.cornerRadius,
                            )
                        }

                        val p = revealProgressProvider()
                        if (p <= 0.001f) {
                            val phase = shimmerPhaseProvider()
                            val bandStart = lerp(-shimmerBand, totalSpan, phase)
                            val bandEnd = bandStart + shimmerBand
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = shimmerIdleColors,
                                    start = Offset(BOOKSHELF_REVEAL_COS * bandStart, BOOKSHELF_REVEAL_SIN * bandStart),
                                    end = Offset(BOOKSHELF_REVEAL_COS * bandEnd, BOOKSHELF_REVEAL_SIN * bandEnd),
                                ),
                            )
                        } else {
                            val tailDist = lerp(-feather, totalSpan, p)
                            val headDist = tailDist + feather
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = REVEAL_DST_IN_COLORS,
                                    start = Offset(BOOKSHELF_REVEAL_COS * tailDist, BOOKSHELF_REVEAL_SIN * tailDist),
                                    end = Offset(BOOKSHELF_REVEAL_COS * headDist, BOOKSHELF_REVEAL_SIN * headDist),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                }
        )

        // 零离屏前景光带，紧贴帷幕剥离前沿自左上向右下扫过。
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val p = revealProgressProvider()
                    if (p in 0.001f..0.999f) {
                        val envelope = sin(p * PI).toFloat().coerceIn(0f, 1f)
                        if (envelope > 0.001f) {
                            val totalSpan = size.width * BOOKSHELF_REVEAL_COS + size.height * BOOKSHELF_REVEAL_SIN
                            val feather = totalSpan * BOOKSHELF_REVEAL_FEATHER_RATIO
                            val tailDist = lerp(-feather, totalSpan, p)
                            val headDist = tailDist + feather
                            val beamStart = tailDist - totalSpan * BOOKSHELF_REVEAL_BEAM_TRAIL_RATIO
                            val beamEnd = headDist + totalSpan * BOOKSHELF_REVEAL_BEAM_LEAD_RATIO
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        sheenColor.copy(alpha = sheenMaxAlpha * envelope),
                                        Color.Transparent,
                                    ),
                                    start = Offset(BOOKSHELF_REVEAL_COS * beamStart, BOOKSHELF_REVEAL_SIN * beamStart),
                                    end = Offset(BOOKSHELF_REVEAL_COS * beamEnd, BOOKSHELF_REVEAL_SIN * beamEnd),
                                ),
                            )
                        }
                    }
                }
        )
    }
}

private fun MutableList<CurtainRoundedRect>.appendListRevealCurtainShapes(
    cardStyle: BookCardStyle,
    canvasWidth: Float,
    canvasHeight: Float,
    padH: Float,
    contentTopPx: Float,
    coverCorner: CornerRadius,
    textCorner: CornerRadius,
    listCardContainerColor: Color,
    boneStrong: Color,
    boneMedium: Color,
    boneLight: Color,
    boneFaint: Color,
    density: androidx.compose.ui.unit.Density,
) = with(density) {
    val isCompactList = cardStyle.listDensity == com.dollchestra.aperire.domain.library.BookshelfListDensity.Compact
    val cardHeight = BookCardDefaults.listCardHeight(cardStyle.listDensity).toPx()
    val cardGap = BOOKSHELF_LIST_ITEM_SPACING.toPx()
    val cardWidth = (canvasWidth - padH * 2f).coerceAtLeast(0f)
    val cardCorner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
    val innerPad = 6.dp.toPx()
    val coverH = (cardHeight - innerPad * 2f).coerceAtLeast(1f)
    val coverW = coverH * BUNKOBON_ASPECT_RATIO
    val textStartOffset = innerPad + coverW + (if (isCompactList) 10.dp else 12.dp).toPx()
    val textWidth = (cardWidth - textStartOffset - innerPad - 2.dp.toPx()).coerceAtLeast(0f)
    val titleH = 16.dp.toPx()
    val authorH = 12.dp.toPx()
    val descH = 11.dp.toPx()
    val lineGap = 6.dp.toPx()
    val progressH = 4.dp.toPx()
    val progressCorner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

    var cardTop = contentTopPx
    while (cardTop < canvasHeight) {
        add(CurtainRoundedRect(Offset(padH, cardTop), Size(cardWidth, cardHeight), cardCorner, listCardContainerColor))
        add(CurtainRoundedRect(Offset(padH + innerPad, cardTop + innerPad), Size(coverW, coverH), coverCorner, boneStrong))
        val textLeft = padH + textStartOffset
        var textY = cardTop + innerPad + 4.dp.toPx()
        add(CurtainRoundedRect(Offset(textLeft, textY), Size(textWidth * 0.70f, titleH), textCorner, boneMedium))
        textY += titleH + lineGap
        add(CurtainRoundedRect(Offset(textLeft, textY), Size(textWidth * 0.45f, authorH), textCorner, boneLight))
        if (!isCompactList) {
            textY += authorH + lineGap
            add(CurtainRoundedRect(Offset(textLeft, textY), Size(textWidth * 0.60f, descH), textCorner, boneFaint))
        }
        when (cardStyle.listProgressStyle) {
            com.dollchestra.aperire.domain.library.BookshelfListProgressStyle.LinearBar -> {
                add(
                    CurtainRoundedRect(
                        Offset(textLeft, cardTop + cardHeight - innerPad - 4.dp.toPx() - progressH),
                        Size(textWidth, progressH),
                        progressCorner,
                        boneLight,
                    )
                )
            }
            com.dollchestra.aperire.domain.library.BookshelfListProgressStyle.Ring,
            com.dollchestra.aperire.domain.library.BookshelfListProgressStyle.Badge -> {
                val pillW = 36.dp.toPx().coerceAtMost(textWidth)
                val pillH = 10.dp.toPx()
                val pillCorner = CornerRadius(pillH / 2f, pillH / 2f)
                add(
                    CurtainRoundedRect(
                        Offset(textLeft + textWidth - pillW, cardTop + cardHeight - innerPad - 4.dp.toPx() - pillH),
                        Size(pillW, pillH),
                        pillCorner,
                        boneLight,
                    )
                )
            }
            com.dollchestra.aperire.domain.library.BookshelfListProgressStyle.Hidden -> Unit
        }
        cardTop += cardHeight + cardGap
    }
}

private class BookshelfPagerSyncState(initialCategoryKey: String) {
    var programmaticTargetKey: String? = null
    var lastSettledCategoryKey: String = initialCategoryKey
    var scrollJob: Job? = null
}

private class LastNonNullRef<T>(var value: T? = null)

@Stable
private class DrillDownChromeProgressHolder {
    var primary by mutableFloatStateOf(0f)
    var secondary by mutableFloatStateOf(0f)
}

// endregion
