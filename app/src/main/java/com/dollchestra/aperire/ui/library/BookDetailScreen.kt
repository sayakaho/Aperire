package com.dollchestra.aperire.ui.library

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.collection.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.PreparedShareBook
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.data.storage.BitmapScaleMode
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.extractCloudDirectoryPath
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.extension.RemoteUpdateCheckResult
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.discover.labelResOrNull
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.parseBookSubjects
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.ui.components.category.CategoryAssignmentDialog
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.cloud.CloudUploadDestinationSheet
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.components.book.BookCardDefaults
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.BookImportOriginStatusGlyph
import com.dollchestra.aperire.ui.components.book.BookImageAnchorRegistry
import com.dollchestra.aperire.ui.components.book.BookImagePreview
import com.dollchestra.aperire.ui.components.book.BookImageViewer
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.components.book.FlatTocItem
import com.dollchestra.aperire.ui.components.book.TocPane
import com.dollchestra.aperire.ui.components.book.TocPreviewList
import com.dollchestra.aperire.ui.components.book.TopNodeRail
import com.dollchestra.aperire.ui.components.book.bookCoverAnchorKey
import com.dollchestra.aperire.ui.components.book.bookIllustrationAnchorKey
import com.dollchestra.aperire.ui.components.book.decodeBookThumbnailBitmap
import com.dollchestra.aperire.ui.components.book.rememberTocNavigationState
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.AdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireInWindowModalSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItemVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedShape
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.FlatBookShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val DATE_ONLY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

private fun formatDateOnly(timestamp: Long): String = DATE_ONLY_FORMATTER
    .format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))

private object BookDetailDefaults {
    val HeaderCardTopMargin = 8.dp
    val HeaderActionRowHeight = 48.dp
    val HeaderInfoTopPadding = 2.dp
    val HeaderInfoBottomPadding = 12.dp
    val HeaderCoverSlotHeight = 86.dp
    val HeaderInfoHeight = HeaderInfoTopPadding + HeaderCoverSlotHeight + HeaderInfoBottomPadding
    val HeaderCardHeight = HeaderActionRowHeight + HeaderInfoHeight
    val HeaderCardHorizontalPadding = 16.dp
    val HeaderInfoStartPadding = 12.dp
    val HeaderInfoEndPadding = 12.dp
    val SheetPinnedGap = 12.dp
    val HeroCoverWidth = 128.dp
    val HeroTopPadding = 60.dp
    val HeroHorizontalPadding = 20.dp
    val HeroBottomPadding = 16.dp
    val HeroIndicatorSlotHeight = 32.dp
    val HeroIndicatorVisualCenterOffsetY = (-4).dp
    val HeroCtaTopSpacing = 16.dp
    const val CollapseSnapProgressThreshold = 0.12f
    val CollapseSnapMaxDistance = 30.dp
    val CollapseFlingVelocityThreshold = 90.dp
    val ReadCtaHeight = 48.dp
    val ReadCtaPinnedSize = 48.dp
    // 与吸顶卡片 ExpressiveShapes.large(24.dp) 减去 12.dp 右下内边距构成同心圆角
    val ReadCtaPinnedCornerRadius = 12.dp
    val ReadCtaExpandedCornerRadius = ReadCtaHeight / 2
    val ReadCtaExpandedShadowElevation = 4.dp
    const val TocPreviewLimit = 5
    const val TocSheetHeightFraction = 0.85f
    val IllustrationStripHeight = 188.dp
    const val IllustrationMinAspectRatio = 0.62f
    const val IllustrationMaxAspectRatio = 1.65f
    const val IllustrationThumbCacheSize = 48

    val ExpandedStageMaxWidth = 1400.dp
    val ExpandedOuterMarginCompact = 20.dp
    val ExpandedOuterMarginWide = 24.dp
    val ExpandedWideMarginThreshold = 1000.dp
    val ExpandedCoverMinWidth = 104.dp
    val ExpandedCoverMaxWidth = 140.dp
    val ExpandedCoverScaleMinHeight = 380.dp
    val ExpandedCoverScaleMaxHeight = 560.dp
    val ExpandedHeroTopMinPadding = 12.dp
    val ExpandedHeroBottomMinPadding = 20.dp
    const val ExpandedHeroOpticalCenterBias = 0.42f
    // 40dp 圆形顶栏按钮在 48dp 顶栏行内上下各留 4dp，右侧面板顶边与之切齐
    val ExpandedTopActionCircleInset = 4.dp

    const val SlotHero = 0
    const val SlotSheet = 1
    const val SlotPinnedHeader = 2
    const val SlotCover = 3
    const val SlotCarousel = 4
    const val SlotReadCta = 5
}

sealed interface BookDetailAction {
    data object Back : BookDetailAction
    data class OpenChapter(val chapterIndex: Int, val bookId: Long? = null) : BookDetailAction
    data class SelectSeriesBook(val bookId: Long) : BookDetailAction
    data object ToggleDescription : BookDetailAction
    data object ToggleBookmarks : BookDetailAction
    data object MarkAsFinished : BookDetailAction
    data object ResetProgress : BookDetailAction
    data object RemoveFromShelf : BookDetailAction
    data object PurgeBook : BookDetailAction
    data class CopyText(val label: String, val text: String) : BookDetailAction
    data class SetCategories(val categoryIds: List<Long>) : BookDetailAction
    data class CreateAndAssignCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null
    ) : BookDetailAction
    data class DeleteBookmark(val bookmarkId: Long) : BookDetailAction
    data class SearchByEntity(val entity: BookshelfSearchEntityFilter) : BookDetailAction
}

private data class BookDetailBackdropKey(
    val bookId: Long,
    val coverPath: String?,
    val bookUuid: String
)

@Stable
private class BookDetailCollapseState(
    val minSheetTopPx: Float,
    val headerCardTopPx: Float,
    val heroTopPaddingPx: Float,
    val coverSlotLeftPx: Float,
    val coverSlotTopPx: Float,
    val coverSlotHeightPx: Float,
    val heroCoverWidthPx: Float,
    val heroHorizontalPaddingPx: Float,
    val heroBottomPaddingPx: Float,
    val ctaHeightPx: Float,
    val ctaPinnedSizePx: Float,
    val ctaPinnedRightInsetPx: Float,
    private val coroutineScope: CoroutineScope
) {
    var heroHeightPx by mutableFloatStateOf(0f)
        private set

    var collapseOffsetPx by mutableFloatStateOf(0f)
        internal set

    private val heroCoverHeightPx: Float = heroCoverWidthPx / BUNKOBON_ASPECT_RATIO
    val coverTargetScale: Float = if (heroCoverHeightPx > 0f) coverSlotHeightPx / heroCoverHeightPx else 1f
    val coverDeltaY: Float = (coverSlotTopPx + coverSlotHeightPx / 2f) - (heroTopPaddingPx + heroCoverHeightPx / 2f)
    val ctaPinnedTopPx: Float = coverSlotTopPx + coverSlotHeightPx - ctaPinnedSizePx

    private var viewportWidthPx: Float = 0f

    val coverDeltaX: Float
        get() {
            val coverStartX = ((viewportWidthPx - heroCoverWidthPx) / 2f).coerceAtLeast(0f)
            val slotW = coverSlotHeightPx * BUNKOBON_ASPECT_RATIO
            val targetCenterX = coverSlotLeftPx + slotW / 2f
            return targetCenterX - (coverStartX + heroCoverWidthPx / 2f)
        }

    private val animatable = Animatable(0f)
    private var animationJob: Job? = null
    private var isTrackingGesture = false
    private var gestureStartOffsetPx = 0f
    var lastPointerVelocityY: Float = 0f
        private set

    val maxCollapsePx: Float
        get() = (heroHeightPx - minSheetTopPx).coerceAtLeast(0f)

    val collapseProgress: Float
        get() {
            val max = maxCollapsePx
            return if (max > 0f) (collapseOffsetPx / max).coerceIn(0f, 1f) else 0f
        }

    val isExpanded: Boolean
        get() = collapseProgress <= COLLAPSE_HANDOFF_EPSILON

    val isPinnedInteractive: Boolean
        get() = collapseProgress >= 0.72f

    fun updateHeroHeight(heightPx: Float) {
        if (heroHeightPx != heightPx) {
            heroHeightPx = heightPx
            val max = maxCollapsePx
            if (collapseOffsetPx > max) {
                collapseOffsetPx = max
            }
        }
    }

    fun updateViewportWidth(widthPx: Float) {
        viewportWidthPx = widthPx
    }

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    fun dispatchRawDelta(dy: Float): Float {
        cancelAnimation()
        val current = collapseOffsetPx
        if (!isTrackingGesture) {
            gestureStartOffsetPx = current
            isTrackingGesture = true
        }
        val target = (current - dy).coerceIn(0f, maxCollapsePx)
        val consumed = current - target
        collapseOffsetPx = target
        return consumed
    }

    val hasTrackedGestureDelta: Boolean
        get() = isTrackingGesture

    fun recordPointerVelocityY(velocityY: Float) {
        lastPointerVelocityY = velocityY
    }

    fun consumeGestureStartOffset(): Float {
        val start = if (isTrackingGesture) gestureStartOffsetPx else collapseOffsetPx
        isTrackingGesture = false
        return start
    }

    fun finishGesture() {
        isTrackingGesture = false
    }

    fun animateTo(
        target: Float,
        initialVelocity: Float = 0f,
        animationSpec: AnimationSpec<Float> = MotionTokens.smoothPlacement()
    ) {
        cancelAnimation()
        isTrackingGesture = false
        val clampedTarget = target.coerceIn(0f, maxCollapsePx)
        animationJob = coroutineScope.launch {
            animatable.snapTo(collapseOffsetPx)
            animatable.animateTo(
                targetValue = clampedTarget,
                initialVelocity = initialVelocity,
                animationSpec = animationSpec
            ) {
                collapseOffsetPx = value
            }
        }
    }
}

internal fun resolveBookDetailCollapseTarget(
    currentOffsetPx: Float,
    gestureStartOffsetPx: Float,
    maxCollapsePx: Float,
    velocityY: Float,
    snapDistanceThresholdPx: Float,
    flingVelocityThresholdPx: Float
): Float {
    if (maxCollapsePx <= 0f) return 0f
    if (velocityY <= -flingVelocityThresholdPx) return maxCollapsePx
    if (velocityY >= flingVelocityThresholdPx) return 0f

    val effectiveThreshold = snapDistanceThresholdPx.coerceIn(0f, maxCollapsePx * 0.45f)
    val startedCollapsed = gestureStartOffsetPx >= maxCollapsePx * 0.5f
    return if (startedCollapsed) {
        val pulledDownPx = maxCollapsePx - currentOffsetPx
        if (pulledDownPx >= effectiveThreshold) 0f else maxCollapsePx
    } else {
        if (currentOffsetPx >= effectiveThreshold) maxCollapsePx else 0f
    }
}

@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    onBack: () -> Unit,
    onOpenReader: (bookId: Long, chapterIndex: Int) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit = {},
    onOpenCloudTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenDiscoverWorkDetail: ((extensionId: String, workId: String, title: String) -> Unit)? = null,
    isEnteringTransitionProvider: () -> Boolean = { false }
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val seriesBooks by viewModel.seriesBooks.collectAsState()
    val isMultiVolume = seriesBooks.size >= 2
    val allReadingProgressMap = if (isMultiVolume) {
        viewModel.allReadingProgressMap.collectAsState().value
    } else {
        emptyMap()
    }
    val allBookCategoriesMap = if (isMultiVolume) {
        viewModel.allBookCategoriesMap.collectAsState().value
    } else {
        emptyMap()
    }

    BookDetailContent(
        uiState = uiState,
        allBooksFlow = viewModel.allBooks,
        seriesBooks = seriesBooks,
        allReadingProgressMap = allReadingProgressMap,
        allReadingProgressFlow = viewModel.allReadingProgressMap,
        allBookCategoriesMap = allBookCategoriesMap,
        isEnteringTransitionProvider = isEnteringTransitionProvider,
        onOpenCloudTransfers = onOpenCloudTransfers,
        onOpenAccounts = onOpenAccounts,
        onOpenDiscoverWorkDetail = onOpenDiscoverWorkDetail,
        onCheckRemoteUpdates = viewModel::checkRemoteUpdates,
        onEnqueueRemoteUpdate = viewModel::enqueueRemoteUpdate,
        onClearRemoteCache = viewModel::clearRemoteChapterCache,
        onLoadBookImageBytes = { targetBookId, path ->
            viewModel.resolveImageBytes(path, targetBookId)
        },
        onPeekCoverBitmap = viewModel::peekCoverBitmap,
        onPeekBackdropBitmap = viewModel::peekBackdropBitmap,
        onResolveBackdropBitmap = viewModel::loadBackdropBitmap,
        onSearchRemoteCovers = viewModel::searchRemoteCovers,
        onLoadRemotePreviewBytes = viewModel::fetchRemoteCoverPreviewBytes,
        onApplyCoverFromUri = viewModel::applyCoverFromUri,
        onApplyCoverFromBytes = viewModel::applyCoverFromBytes,
        onApplyCoverFromRemoteCandidate = viewModel::applyCoverFromRemoteCandidate,
        onRestoreOriginalCover = viewModel::restoreOriginalCover,
        onReparseBook = viewModel::reparseBook,
        onReleaseLocalFile = viewModel::releaseLocalFile,
        onAttachLocalSource = viewModel::attachLocalSource,
        onResolveExportSpec = viewModel::resolveExportSpec,
        onExportBookToUri = viewModel::exportBookToUri,
        onPrepareShareBook = viewModel::prepareShareBook,
        onAction = { action ->
            dispatchBookDetailAction(
                action = action,
                context = context,
                viewModel = viewModel,
                uiState = uiState,
                seriesBooks = seriesBooks,
                onBack = onBack,
                onOpenReader = onOpenReader,
                onSearchByEntity = onSearchByEntity
            )
        }
    )
}

private fun dispatchBookDetailAction(
    action: BookDetailAction,
    context: Context,
    viewModel: BookDetailViewModel,
    uiState: BookDetailUiState,
    seriesBooks: List<Book>,
    onBack: () -> Unit,
    onOpenReader: (bookId: Long, chapterIndex: Int) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit
) {
    when (action) {
        BookDetailAction.Back -> onBack()
        is BookDetailAction.OpenChapter -> {
            val resolvedBookId = resolveOpenChapterBookId(
                requestedBookId = action.bookId,
                uiState = uiState,
                seriesBooks = seriesBooks,
                fallbackBookId = viewModel.activeBookId
            ) ?: return
            onOpenReader(resolvedBookId, action.chapterIndex)
        }
        is BookDetailAction.SelectSeriesBook -> viewModel.selectBook(action.bookId)
        BookDetailAction.ToggleDescription -> viewModel.toggleDescriptionExpanded()
        BookDetailAction.ToggleBookmarks -> viewModel.toggleBookmarksExpanded()
        BookDetailAction.MarkAsFinished -> viewModel.markAsFinished()
        BookDetailAction.ResetProgress -> viewModel.resetProgress()
        BookDetailAction.RemoveFromShelf -> viewModel.removeFromShelf(onRemoved = onBack)
        BookDetailAction.PurgeBook -> viewModel.purgeBook(onPurged = onBack)
        is BookDetailAction.CopyText -> copyToClipboard(context, action.label, action.text)
        is BookDetailAction.SetCategories -> viewModel.setBookCategories(action.categoryIds)
        is BookDetailAction.CreateAndAssignCategory -> viewModel.createAndAssignCategory(
            name = action.name,
            autoRule = action.autoRule
        )
        is BookDetailAction.DeleteBookmark -> viewModel.deleteBookmark(action.bookmarkId)
        is BookDetailAction.SearchByEntity -> onSearchByEntity(action.entity)
    }
}

private fun resolveOpenChapterBookId(
    requestedBookId: Long?,
    uiState: BookDetailUiState,
    seriesBooks: List<Book>,
    fallbackBookId: Long
): Long? {
    val readyBook = (uiState.loadState as? BookDetailLoadState.Ready)?.book
    val targetBook = requestedBookId?.let { id ->
        seriesBooks.firstOrNull { it.id == id } ?: readyBook?.takeIf { it.id == id }
    } ?: readyBook
    if (targetBook?.isReadable != true) return null
    return targetBook?.id ?: requestedBookId ?: fallbackBookId
}

@Composable
fun BookDetailContent(
    uiState: BookDetailUiState,
    onAction: (BookDetailAction) -> Unit,
    modifier: Modifier = Modifier,
    allBooks: List<Book> = emptyList(),
    allBooksFlow: StateFlow<List<Book>>? = null,
    seriesBooks: List<Book> = emptyList(),
    allReadingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    allReadingProgressFlow: StateFlow<Map<Long, ReadingProgress>>? = null,
    allBookCategoriesMap: Map<Long, List<Category>> = emptyMap(),
    isEnteringTransitionProvider: () -> Boolean = { false },
    onOpenCloudTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenDiscoverWorkDetail: ((extensionId: String, workId: String, title: String) -> Unit)? = null,
    onCheckRemoteUpdates: (suspend () -> Result<RemoteUpdateCheckResult>)? = null,
    onEnqueueRemoteUpdate: (() -> Boolean)? = null,
    onClearRemoteCache: (suspend () -> Result<Unit>)? = null,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)? = null,
    onLoadBookImageBytes: (suspend (bookId: Long, path: String) -> ByteArray?)? = null,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)? = null,
    onPeekBackdropBitmap: ((bookId: Long) -> ImageBitmap?)? = null,
    onResolveBackdropBitmap: (suspend (bookId: Long) -> ImageBitmap?)? = null,
    onSearchRemoteCovers: (suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>)? = null,
    onLoadRemotePreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)? = null,
    onApplyCoverFromUri: (suspend (Uri) -> Result<Book>)? = null,
    onApplyCoverFromBytes: (suspend (ByteArray) -> Result<Book>)? = null,
    onApplyCoverFromRemoteCandidate: (suspend (RemoteCoverCandidate) -> Result<Book>)? = null,
    onRestoreOriginalCover: (suspend () -> Result<Book>)? = null,
    onReparseBook: (suspend () -> Result<Unit>)? = null,
    onReleaseLocalFile: (suspend () -> Result<Unit>)? = null,
    onAttachLocalSource: (suspend (Uri, String) -> Result<Book>)? = null,
    onResolveExportSpec: ((Book) -> BookExportSpec)? = null,
    onExportBookToUri: (suspend (bookId: Long, destinationUri: Uri) -> Result<Unit>)? = null,
    onPrepareShareBook: (suspend (bookId: Long) -> Result<PreparedShareBook>)? = null
) {
    var showResetDialog by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf(false) }
    var showPurgeDialog by remember { mutableStateOf(false) }
    var showUploadToCloudSheet by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showCreateCategorySheet by remember { mutableStateOf(false) }
    var showFullTocSheet by remember { mutableStateOf(false) }
    var activeImagePreview by remember { mutableStateOf<BookImagePreview?>(null) }
    var pendingExportBookId by remember { mutableStateOf<Long?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val currentSnackbarResources by rememberUpdatedState(LocalResources.current)
    val currentOnExportBookToUri by rememberUpdatedState(onExportBookToUri)
    val currentOnAttachLocalSource by rememberUpdatedState(onAttachLocalSource)
    val contentContext = LocalContext.current

    val attachSourceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri ->
        if (pickedUri == null) return@rememberLauncherForActivityResult
        val displayName = resolveDocumentDisplayName(contentContext, pickedUri)
        snackbarScope.launch {
            val result = currentOnAttachLocalSource?.invoke(pickedUri, displayName)
                ?: Result.failure(IllegalStateException("Attach handler unavailable"))
            val message = if (result.isSuccess) {
                currentSnackbarResources.getString(R.string.book_detail_attach_success)
            } else {
                val reason = result.exceptionOrNull()?.localizedMessage.orEmpty()
                currentSnackbarResources.getString(R.string.book_detail_attach_failed, reason)
            }
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val exportBookLauncher = rememberLauncherForActivityResult(
        contract = CreateBookDocumentContract()
    ) { destinationUri ->
        val bookId = pendingExportBookId
        pendingExportBookId = null
        if (destinationUri == null || bookId == null) return@rememberLauncherForActivityResult
        snackbarScope.launch {
            val result = currentOnExportBookToUri?.invoke(bookId, destinationUri)
                ?: Result.failure(IllegalStateException("Export handler unavailable"))
            val msgRes = if (result.isSuccess) {
                R.string.book_detail_export_success
            } else {
                R.string.book_detail_export_failed
            }
            snackbarHostState.showSnackbar(
                message = currentSnackbarResources.getString(msgRes),
                duration = SnackbarDuration.Short
            )
        }
    }

    if (showResetDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_detail_reset_confirm_title),
            message = stringResource(R.string.book_detail_reset_confirm_msg),
            isDestructive = true,
            confirmText = stringResource(R.string.action_confirm),
            onConfirm = {
                onAction(BookDetailAction.ResetProgress)
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false }
        )
    }

    val readyState = uiState.loadState as? BookDetailLoadState.Ready
    if (showRemoveDialog && readyState != null) {
        BookDetailRemoveDialog(
            book = readyState.book,
            onConfirm = {
                showRemoveDialog = false
                onAction(BookDetailAction.RemoveFromShelf)
            },
            onDismiss = { showRemoveDialog = false }
        )
    }
    if (showPurgeDialog && readyState != null) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_purge_confirm_title),
            message = stringResource(R.string.book_purge_confirm_msg, readyState.book.title),
            isDestructive = true,
            confirmText = stringResource(R.string.book_purge_record_action),
            onConfirm = {
                showPurgeDialog = false
                onAction(BookDetailAction.PurgeBook)
            },
            onDismiss = { showPurgeDialog = false }
        )
    }
    if (showUploadToCloudSheet && readyState != null) {
        CloudUploadDestinationSheet(
            books = listOf(readyState.book),
            onDismissRequest = { showUploadToCloudSheet = false },
            onEnqueued = { count ->
                if (count > 0) {
                    snackbarScope.launch {
                        val res = snackbarHostState.showSnackbar(
                            message = currentSnackbarResources.getQuantityString(
                                R.plurals.cloud_upload_enqueued_snackbar,
                                count,
                                count
                            ),
                            actionLabel = currentSnackbarResources.getString(R.string.cloud_upload_snackbar_view),
                            withDismissAction = true,
                            duration = SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            onOpenCloudTransfers()
                        }
                    }
                }
            },
            onOpenAccounts = onOpenAccounts
        )
    }
    if (showCategoryDialog && readyState != null) {
        CategoryAssignmentDialog(
            allCategories = readyState.allCategories,
            assignedCategories = readyState.bookCategories,
            onDismissRequest = { showCategoryDialog = false },
            onCreateCategory = {
                showCategoryDialog = false
                showCreateCategorySheet = true
            },
            onConfirm = { selectedIds ->
                onAction(BookDetailAction.SetCategories(selectedIds))
                showCategoryDialog = false
            }
        )
    }

    if (showCreateCategorySheet && readyState != null) {
        val resolvedAllBooks = allBooksFlow?.collectAsState()?.value ?: allBooks
        val resolvedProgressMap = allReadingProgressFlow?.collectAsState()?.value ?: allReadingProgressMap
        val existingNames = remember(readyState.allCategories) {
            readyState.allCategories.map { it.name }.toSet()
        }
        CategoryEditorSheet(
            books = resolvedAllBooks,
            existingCategoryNames = existingNames,
            readingProgressMap = resolvedProgressMap,
            onDismissRequest = {
                showCreateCategorySheet = false
                showCategoryDialog = true
            },
            onConfirm = { result ->
                onAction(
                    BookDetailAction.CreateAndAssignCategory(
                        name = result.name,
                        autoRule = result.autoRule
                    )
                )
                showCreateCategorySheet = false
                showCategoryDialog = true
            }
        )
    }

    when (val loadState = uiState.loadState) {
        is BookDetailLoadState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.canvasContainer),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        is BookDetailLoadState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.canvasContainer),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = loadState.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    IconButton(onClick = { onAction(BookDetailAction.Back) }) {
                        Icon(
                            imageVector = AperireIcons.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        is BookDetailLoadState.Ready -> {
            val book = loadState.book
            val coroutineScope = rememberCoroutineScope()
            val haptics = AperireHaptics.current
            val imageAnchorRegistry = remember { BookImageAnchorRegistry() }
            val resolvedLoadImageBytes: (suspend (String) -> ByteArray?)? = remember(
                book.id,
                onLoadBookImageBytes,
                onLoadImageBytes
            ) {
                when {
                    onLoadBookImageBytes != null -> { path -> onLoadBookImageBytes(book.id, path) }
                    else -> onLoadImageBytes
                }
            }

            val effectiveSeriesBooks = remember(seriesBooks, book) {
                if (seriesBooks.size >= 2 && seriesBooks.any { it.id == book.id }) {
                    seriesBooks.map { candidate -> if (candidate.id == book.id) book else candidate }
                } else {
                    listOf(book)
                }
            }
            val isMultiVolumeSeries = effectiveSeriesBooks.size >= 2
            val seriesIds = remember(effectiveSeriesBooks) { effectiveSeriesBooks.map { it.id } }
            val activeSeriesIndex = remember(seriesIds, book.id) {
                seriesIds.indexOf(book.id).coerceAtLeast(0)
            }
            val pagerState = key(seriesIds) {
                rememberPagerState(
                    initialPage = activeSeriesIndex,
                    pageCount = { seriesIds.size.coerceAtLeast(1) }
                )
            }
            var isScrubbingSeries by remember(seriesIds) { mutableStateOf(false) }
            val displayBook by remember(effectiveSeriesBooks, pagerState, book) {
                derivedStateOf {
                    if (isMultiVolumeSeries) {
                        effectiveSeriesBooks.getOrNull(pagerState.currentPage) ?: book
                    } else {
                        book
                    }
                }
            }
            val scrubPageChannel = remember(seriesIds) { Channel<Float>(Channel.CONFLATED) }
            val latestCommittedBookId by rememberUpdatedState(book.id)
            val latestOnAction by rememberUpdatedState(onAction)
            val latestResolveBackdrop by rememberUpdatedState(onResolveBackdropBitmap)

            if (isMultiVolumeSeries) {
                LaunchedEffect(pagerState, scrubPageChannel, seriesIds) {
                    val maxIdx = (seriesIds.size - 1).coerceAtLeast(0)
                    for (exactPage in scrubPageChannel) {
                        val targetPage = exactPage.roundToInt().coerceIn(0, maxIdx)
                        val fraction = (exactPage - targetPage).coerceIn(-0.5f, 0.5f)
                        pagerState.scrollToPage(targetPage, fraction)
                    }
                }

                LaunchedEffect(pagerState, seriesIds) {
                    var lastFeedbackPage = pagerState.currentPage
                    snapshotFlow { pagerState.currentPage }
                        .distinctUntilChanged()
                        .collect { page ->
                            if (page != lastFeedbackPage) {
                                lastFeedbackPage = page
                                if (!isScrubbingSeries && pagerState.isScrollInProgress) {
                                    haptics.tick()
                                }
                            }
                        }
                }

                LaunchedEffect(pagerState, seriesIds) {
                    snapshotFlow {
                        Triple(pagerState.settledPage, pagerState.isScrollInProgress, isScrubbingSeries)
                    }
                        .distinctUntilChanged()
                        .collect { (settledPage, scrolling, scrubbing) ->
                            if (!scrolling && !scrubbing) {
                                val targetId = seriesIds.getOrNull(settledPage) ?: return@collect
                                if (targetId != latestCommittedBookId) {
                                    latestOnAction(BookDetailAction.SelectSeriesBook(targetId))
                                }
                            }
                        }
                }

                // 入场转场落地并静止后预热 ±2 卷的模糊背景图，保证左右连续切卷时 0ms 命中内存缓存
                LaunchedEffect(displayBook.id, seriesIds, isScrubbingSeries, isEnteringTransitionProvider) {
                    if (isScrubbingSeries) return@LaunchedEffect
                    snapshotFlow { isEnteringTransitionProvider() }.first { !it }
                    val idx = seriesIds.indexOf(displayBook.id)
                    if (idx >= 0) {
                        val neighbors = listOfNotNull(
                            seriesIds.getOrNull(idx - 1),
                            seriesIds.getOrNull(idx + 1),
                            seriesIds.getOrNull(idx - 2),
                            seriesIds.getOrNull(idx + 2)
                        )
                        neighbors.forEach { neighborId ->
                            launch {
                                latestResolveBackdrop?.invoke(neighborId)
                            }
                        }
                    }
                }
            }

            val listState = rememberLazyListState()
            LaunchedEffect(displayBook.id) {
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    listState.scrollToItem(0)
                }
            }

            val context = LocalContext.current
            LaunchedEffect(
                displayBook.id,
                displayBook.isReadable,
                isScrubbingSeries,
                isEnteringTransitionProvider
            ) {
                if (displayBook.isReadable && !isScrubbingSeries) {
                    snapshotFlow { isEnteringTransitionProvider() }.first { !it }
                    ReaderEngineWarmup.prewarmBookData(context, displayBook.id)
                }
            }

            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val density = LocalDensity.current
            val collapseState = remember(density, statusBarTop, coroutineScope) {
                with(density) {
                    val headerCardTop = statusBarTop + BookDetailDefaults.HeaderCardTopMargin
                    val minSheetTop = headerCardTop + BookDetailDefaults.HeaderCardHeight +
                        BookDetailDefaults.SheetPinnedGap
                    val slotLeft = BookDetailDefaults.HeaderCardHorizontalPadding +
                        BookDetailDefaults.HeaderInfoStartPadding
                    val slotTop = headerCardTop + BookDetailDefaults.HeaderActionRowHeight +
                        BookDetailDefaults.HeaderInfoTopPadding
                    BookDetailCollapseState(
                        minSheetTopPx = minSheetTop.toPx(),
                        headerCardTopPx = headerCardTop.toPx(),
                        heroTopPaddingPx = (statusBarTop + BookDetailDefaults.HeroTopPadding).toPx(),
                        coverSlotLeftPx = slotLeft.toPx(),
                        coverSlotTopPx = slotTop.toPx(),
                        coverSlotHeightPx = BookDetailDefaults.HeaderCoverSlotHeight.toPx(),
                        heroCoverWidthPx = BookDetailDefaults.HeroCoverWidth.toPx(),
                        heroHorizontalPaddingPx = BookDetailDefaults.HeroHorizontalPadding.toPx(),
                        heroBottomPaddingPx = BookDetailDefaults.HeroBottomPadding.toPx(),
                        ctaHeightPx = BookDetailDefaults.ReadCtaHeight.toPx(),
                        ctaPinnedSizePx = BookDetailDefaults.ReadCtaPinnedSize.toPx(),
                        ctaPinnedRightInsetPx = (
                            BookDetailDefaults.HeaderCardHorizontalPadding +
                                BookDetailDefaults.HeaderInfoEndPadding
                        ).toPx(),
                        coroutineScope = coroutineScope
                    )
                }
            }

            val isPinnedInteractive by remember(collapseState) {
                derivedStateOf { collapseState.isPinnedInteractive }
            }
            val canSwipeSeries by remember(collapseState) {
                derivedStateOf { !collapseState.isPinnedInteractive && collapseState.isExpanded }
            }

            val currentView = LocalView.current
            val window = remember(currentView) { currentView.context.findActivity()?.window }
            val insetsController = remember(window, currentView) {
                window?.let { WindowCompat.getInsetsController(it, currentView) }
            }
            val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val isImageViewerOpen = activeImagePreview != null

            DisposableEffect(insetsController, isDarkTheme, isImageViewerOpen) {
                val controller = insetsController
                val desiredLightStatusBars = if (isImageViewerOpen) false else !isDarkTheme
                val prevLightStatusBars = controller?.isAppearanceLightStatusBars
                val needsUpdate = controller != null && prevLightStatusBars != desiredLightStatusBars
                if (needsUpdate) {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    controller.isAppearanceLightStatusBars = desiredLightStatusBars
                }
                onDispose {
                    if (needsUpdate && prevLightStatusBars != null) {
                        controller.isAppearanceLightStatusBars = prevLightStatusBars
                    }
                }
            }

            val nestedScrollConnection = remember(collapseState, listState, density) {
                val maxSnapDistancePx = with(density) { BookDetailDefaults.CollapseSnapMaxDistance.toPx() }
                val flingVelocityThresholdPx = with(density) { BookDetailDefaults.CollapseFlingVelocityThreshold.toPx() }
                var settledInPreFling = false

                fun settleHeroCollapse(velocityY: Float, allowEdgeFlingExpand: Boolean): Boolean {
                    val current = collapseState.collapseOffsetPx
                    val max = collapseState.maxCollapsePx
                    val hadTrackedDelta = collapseState.hasTrackedGestureDelta
                    val start = collapseState.consumeGestureStartOffset()
                    if (max <= 0f) return false

                    // Sheet 随手指 1:1 位移会导致 LazyColumn 局部坐标速度衰减，合并固定根坐标系采样速度
                    val effectiveVelocityY = when {
                        abs(velocityY) >= flingVelocityThresholdPx -> velocityY
                        hadTrackedDelta -> collapseState.lastPointerVelocityY
                        else -> velocityY
                    }

                    if (effectiveVelocityY <= -flingVelocityThresholdPx && current < max - 0.5f) {
                        collapseState.animateTo(
                            target = max,
                            initialVelocity = -effectiveVelocityY,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return true
                    }

                    val canEdgeExpand = allowEdgeFlingExpand && !listState.canScrollBackward
                    if (canEdgeExpand && effectiveVelocityY >= flingVelocityThresholdPx && current > 0.5f) {
                        collapseState.animateTo(
                            target = 0f,
                            initialVelocity = -effectiveVelocityY,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return true
                    }

                    if (current > 0.5f && current < max - 0.5f) {
                        val snapDistancePx = minOf(
                            max * BookDetailDefaults.CollapseSnapProgressThreshold,
                            maxSnapDistancePx
                        )
                        val target = resolveBookDetailCollapseTarget(
                            currentOffsetPx = current,
                            gestureStartOffsetPx = start,
                            maxCollapsePx = max,
                            velocityY = effectiveVelocityY,
                            snapDistanceThresholdPx = snapDistancePx,
                            flingVelocityThresholdPx = flingVelocityThresholdPx
                        )
                        val isFastFling = abs(effectiveVelocityY) >= flingVelocityThresholdPx
                        val startedCollapsed = start >= max * 0.5f
                        val isStateSwitch = (startedCollapsed && target == 0f) || (!startedCollapsed && target == max)
                        val initialVelocity = when {
                            target == 0f && effectiveVelocityY > 0f -> -effectiveVelocityY
                            target == max && effectiveVelocityY < 0f -> -effectiveVelocityY
                            else -> 0f
                        }
                        collapseState.animateTo(
                            target = target,
                            initialVelocity = initialVelocity,
                            animationSpec = if (isFastFling || isStateSwitch) {
                                MotionTokens.smoothPlacement()
                            } else {
                                MotionTokens.bouncyInteractive()
                            }
                        )
                        return true
                    }

                    return false
                }

                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput) {
                            settledInPreFling = false
                            collapseState.cancelAnimation()
                        }
                        val dy = available.y
                        if (dy < 0f && collapseState.collapseOffsetPx < collapseState.maxCollapsePx - 0.5f) {
                            return Offset(0f, collapseState.dispatchRawDelta(dy))
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        val dy = available.y
                        val isUserPullDown = dy > 0f && source == NestedScrollSource.UserInput
                        val canExpandFromTop = collapseState.collapseOffsetPx > 0.5f &&
                            !listState.canScrollBackward
                        if (isUserPullDown && canExpandFromTop) {
                            return Offset(0f, collapseState.dispatchRawDelta(dy))
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        settledInPreFling = settleHeroCollapse(available.y, allowEdgeFlingExpand = true)
                        return if (settledInPreFling) {
                            Velocity(0f, available.y)
                        } else {
                            Velocity.Zero
                        }
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (settledInPreFling) {
                            settledInPreFling = false
                            return Velocity.Zero
                        }
                        return if (settleHeroCollapse(available.y, allowEdgeFlingExpand = false)) {
                            Velocity(0f, available.y)
                        } else {
                            collapseState.finishGesture()
                            Velocity.Zero
                        }
                    }
                }
            }

            fun handleToggleDescription() {
                val descriptionText = book.description.orEmpty()
                if (descriptionText.isNotBlank()) {
                    if (uiState.isDescriptionExpanded) {
                        coroutineScope.launch {
                            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 40) {
                                listState.animateScrollToItem(index = 0, scrollOffset = 0)
                            }
                            onAction(BookDetailAction.ToggleDescription)
                        }
                    } else {
                        onAction(BookDetailAction.ToggleDescription)
                    }
                }
            }

            val adaptiveLayout = currentAperireAdaptiveLayout()
            val isExpandedTwoPane = adaptiveLayout.isExpanded
            LaunchedEffect(isExpandedTwoPane) {
                if (isExpandedTwoPane && collapseState.collapseOffsetPx > 0f) {
                    collapseState.animateTo(target = 0f, animationSpec = MotionTokens.smoothPlacement())
                }
            }

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.navigationBars,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                modifier = modifier
            ) { innerPadding ->
                val collapseGestureModifier = if (isExpandedTwoPane) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(collapseState) {
                            val velocityTracker = VelocityTracker()
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial
                                )
                                velocityTracker.resetTracking()
                                velocityTracker.addPointerInputChange(down)
                                collapseState.recordPointerVelocityY(0f)
                                var tracking = true
                                while (tracking) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        tracking = false
                                    } else {
                                        velocityTracker.addPointerInputChange(change)
                                        if (!change.pressed) {
                                            collapseState.recordPointerVelocityY(velocityTracker.calculateVelocity().y)
                                            tracking = false
                                        }
                                    }
                                }
                            }
                        }
                        .nestedScroll(nestedScrollConnection)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(collapseGestureModifier)
                ) {
                    BookDetailBackdrop(
                        displayBook = displayBook,
                        isScrubbingSeries = isScrubbingSeries,
                        onPeekBackdropBitmap = onPeekBackdropBitmap,
                        onResolveBackdropBitmap = latestResolveBackdrop
                    )

                    val isSameAsCommitted = displayBook.id == loadState.book.id
                    val previewProgress = if (isSameAsCommitted) {
                        loadState.progress
                    } else {
                        allReadingProgressMap[displayBook.id]
                    }
                    val previewResumeChapterIndex = previewProgress?.resumeChapterIndex ?: 0
                    val previewHasStartedReading = previewProgress != null && (
                        previewProgress.resumeChapterIndex > 0 ||
                            previewProgress.resumeCharOffset > 0 ||
                            previewProgress.readProgressPercent > 0f
                    )
                    val showReadCta = displayBook.isReadable

                    val stageModifier = when {
                        isExpandedTwoPane -> Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(
                                WindowInsets.navigationBars
                                    .union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Horizontal)
                            )
                            .widthIn(max = BookDetailDefaults.ExpandedStageMaxWidth)
                            .fillMaxSize()
                        adaptiveLayout.isMediumOrWider -> Modifier
                            .align(Alignment.TopCenter)
                            .widthIn(max = AdaptiveBreakpoints.EditorialContentMaxWidth)
                            .fillMaxSize()
                        else -> Modifier.fillMaxSize()
                    }

                    val remotePathLabel = stringResource(R.string.book_detail_remote_path)
                    val canOperateOnShelfFile = isSameAsCommitted && displayBook.hasLocalSource
                    val canExportOrShare = isSameAsCommitted && displayBook.canExportEpub
                    val canRemoveFromShelf = isSameAsCommitted && displayBook.isOnShelf
                    val canUploadToCloud = canOperateOnShelfFile &&
                        displayBook.resolveImportOrigin() == BookImportOrigin.Local
                    val isBookFinished = remember(displayBook, previewProgress) {
                        displayBook.resolveReadingStatus(previewProgress) ==
                            BookshelfReadingStatusFilter.Finished
                    }
                    val previewCategories = if (isSameAsCommitted) {
                        loadState.bookCategories
                    } else {
                        allBookCategoriesMap[displayBook.id].orEmpty()
                    }

                    val topActionBarContent: @Composable (
                        collapseProgressProvider: () -> Float,
                        showCollapsingTitle: Boolean,
                        horizontalPadding: Dp
                    ) -> Unit = { collapseProgressProvider, showCollapsingTitle, horizontalPadding ->
                        BookDetailTopActionBar(
                            book = displayBook,
                            isUploadingToCloud = if (isSameAsCommitted) loadState.isUploadingToCloud else false,
                            uploadProgress = if (isSameAsCommitted) loadState.uploadProgress else null,
                            isFinished = isBookFinished,
                            isReparsing = uiState.isReparsing,
                            collapseProgress = collapseProgressProvider,
                            showCollapsingTitle = showCollapsingTitle,
                            horizontalPadding = horizontalPadding,
                            onBack = { onAction(BookDetailAction.Back) },
                            onCopyTitle = { onAction(BookDetailAction.CopyText(displayBook.title, displayBook.title)) },
                            onCopyRemotePath = { path -> onAction(BookDetailAction.CopyText(remotePathLabel, path)) },
                            onOpenCloudTransfers = onOpenCloudTransfers,
                            onMarkComplete = if (isSameAsCommitted) {
                                {
                                    onAction(BookDetailAction.MarkAsFinished)
                                    snackbarScope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = currentSnackbarResources.getString(
                                                R.string.book_detail_mark_finished_done
                                            ),
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            onResetProgress = if (isSameAsCommitted) {
                                { showResetDialog = true }
                            } else {
                                null
                            },
                            onReparseBook = if (canOperateOnShelfFile && onReparseBook != null) {
                                {
                                    snackbarScope.launch {
                                        val result = onReparseBook()
                                        val msgRes = if (result.isSuccess) {
                                            R.string.book_detail_reparse_success
                                        } else {
                                            R.string.book_detail_reparse_failed
                                        }
                                        snackbarHostState.showSnackbar(
                                            message = currentSnackbarResources.getString(msgRes),
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            onExportBook = if (
                                canExportOrShare &&
                                onExportBookToUri != null &&
                                onResolveExportSpec != null
                            ) {
                                {
                                    val spec = onResolveExportSpec(displayBook)
                                    pendingExportBookId = spec.bookId
                                    exportBookLauncher.launch(spec)
                                }
                            } else {
                                null
                            },
                            onShareBook = if (canExportOrShare && onPrepareShareBook != null) {
                                {
                                    val targetId = displayBook.id
                                    snackbarScope.launch {
                                        val shareResult = onPrepareShareBook(targetId).mapCatching { prepared ->
                                            sharePreparedBookFile(
                                                context = context,
                                                prepared = prepared,
                                                chooserTitle = currentSnackbarResources.getString(
                                                    R.string.book_detail_share_file
                                                )
                                            )
                                        }
                                        if (shareResult.isFailure) {
                                            snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(
                                                    R.string.book_detail_share_failed
                                                ),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onUploadToCloud = if (canUploadToCloud) {
                                { showUploadToCloudSheet = true }
                            } else {
                                null
                            },
                            onReleaseLocalFile = if (canOperateOnShelfFile && onReleaseLocalFile != null) {
                                {
                                    snackbarScope.launch {
                                        if (onReleaseLocalFile().isSuccess) {
                                            snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(
                                                    R.string.book_detail_release_local_success
                                                ),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onRequestRemove = if (canRemoveFromShelf) {
                                { showRemoveDialog = true }
                            } else {
                                null
                            },
                            onRequestPurge = if (isSameAsCommitted && (displayBook.isArchived || !displayBook.isReadable)) {
                                { showPurgeDialog = true }
                            } else {
                                null
                            }
                        )
                    }

                    val sheetBodyContent: @Composable (showDragHandle: Boolean) -> Unit = { showDragHandle ->
                        BookDetailSheet(
                            loadState = loadState,
                            previewBook = displayBook,
                            previewProgress = previewProgress,
                            previewCategories = previewCategories,
                            pagerState = pagerState,
                            isMultiVolumeSeries = isMultiVolumeSeries,
                            isDescriptionExpanded = uiState.isDescriptionExpanded,
                            isBookmarksExpanded = uiState.isBookmarksExpanded,
                            showDragHandle = showDragHandle,
                            onToggleDescription = { handleToggleDescription() },
                            onToggleBookmarks = { onAction(BookDetailAction.ToggleBookmarks) },
                            onSelectChapter = { index ->
                                onAction(BookDetailAction.OpenChapter(index, displayBook.id))
                            },
                            onOpenFullToc = { showFullTocSheet = true },
                            onDeleteBookmark = { bookmarkId -> onAction(BookDetailAction.DeleteBookmark(bookmarkId)) },
                            onOpenCategoryEditor = {
                                if (isSameAsCommitted) {
                                    showCategoryDialog = true
                                }
                            },
                            onCopyText = { label, text -> onAction(BookDetailAction.CopyText(label, text)) },
                            onSearchByEntity = { entity -> onAction(BookDetailAction.SearchByEntity(entity)) },
                            onRequestPurge = {
                                if (isSameAsCommitted) {
                                    showPurgeDialog = true
                                }
                            },
                            onRequestAttachLocalSource = if (isSameAsCommitted && onAttachLocalSource != null) {
                                {
                                    attachSourceLauncher.launch(
                                        arrayOf(
                                            "application/epub+zip",
                                            "text/plain",
                                            "application/x-mobipocket-ebook",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            } else {
                                null
                            },
                            onLoadImageBytes = resolvedLoadImageBytes,
                            anchorRegistry = imageAnchorRegistry,
                            onOpenIllustration = { illustration ->
                                activeImagePreview = BookImagePreview(
                                    url = illustration.path,
                                    alt = illustration.alt,
                                    width = illustration.width,
                                    height = illustration.height
                                )
                            },
                            onOpenDiscoverWorkDetail = if (isSameAsCommitted) onOpenDiscoverWorkDetail else null,
                            onCheckRemoteUpdates = if (isSameAsCommitted && onCheckRemoteUpdates != null) {
                                {
                                    snackbarScope.launch {
                                        val result = onCheckRemoteUpdates()
                                        result.onSuccess { check ->
                                            val delta = check.newChapterCount + check.updatedChapterCount
                                            val msg = if (delta > 0) {
                                                currentSnackbarResources.getString(R.string.discover_remote_updates_found, delta)
                                            } else {
                                                currentSnackbarResources.getString(R.string.discover_remote_up_to_date)
                                            }
                                            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                                        }.onFailure {
                                            snackbarHostState.showSnackbar(
                                                currentSnackbarResources.getString(R.string.discover_remote_check_failed),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onEnqueueRemoteUpdate = if (isSameAsCommitted && onEnqueueRemoteUpdate != null) {
                                {
                                    if (onEnqueueRemoteUpdate()) {
                                        snackbarScope.launch {
                                            val snackbarResult = snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(R.string.discover_work_cache_queued),
                                                actionLabel = currentSnackbarResources.getString(R.string.discover_work_view_transfers),
                                                duration = SnackbarDuration.Short
                                            )
                                            if (snackbarResult == SnackbarResult.ActionPerformed) {
                                                onOpenCloudTransfers()
                                            }
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onClearRemoteCache = if (isSameAsCommitted && onClearRemoteCache != null) {
                                {
                                    snackbarScope.launch {
                                        if (onClearRemoteCache().isSuccess) {
                                            snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(R.string.discover_remote_cache_cleared),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            bottomPadding = innerPadding.calculateBottomPadding(),
                            listState = listState
                        )
                    }

                    if (isExpandedTwoPane) {
                        BookDetailExpandedTwoPaneStage(
                            statusBarTop = statusBarTop,
                            bottomPadding = innerPadding.calculateBottomPadding(),
                            modifier = stageModifier,
                            topBarContent = { horizontalPadding ->
                                topActionBarContent({ 0f }, false, horizontalPadding)
                            },
                            heroBodyContent = { coverWidth, horizontalPadding ->
                                BookDetailTwoPaneHeroBody(
                                    book = displayBook,
                                    seriesBooks = effectiveSeriesBooks,
                                    pagerState = pagerState,
                                    coverWidth = coverWidth,
                                    horizontalPadding = horizontalPadding,
                                    canSwipeHero = isMultiVolumeSeries && canSwipeSeries && !isScrubbingSeries,
                                    canSwipeCarousel = canSwipeSeries,
                                    isScrubbingSeries = isScrubbingSeries,
                                    showReadCta = showReadCta,
                                    hasStartedReading = previewHasStartedReading,
                                    imageAnchorRegistry = imageAnchorRegistry,
                                    onPeekCoverBitmap = onPeekCoverBitmap,
                                    onOpenActiveCoverPreview = { targetBook ->
                                        if (targetBook.id != book.id) {
                                            onAction(BookDetailAction.SelectSeriesBook(targetBook.id))
                                        }
                                        activeImagePreview = BookImagePreview(
                                            url = BOOK_COVER_VIRTUAL_URL,
                                            alt = targetBook.title
                                        )
                                    },
                                    onScrubbingSeriesChange = { isScrubbingSeries = it },
                                    onScrubToExactPage = { exactPage -> scrubPageChannel.trySend(exactPage) },
                                    onFinishScrub = { finalIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(finalIndex)
                                        }
                                    },
                                    onStepToIndex = { targetIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(targetIndex)
                                        }
                                    },
                                    onSearchByEntity = { entity -> onAction(BookDetailAction.SearchByEntity(entity)) },
                                    onReadClick = {
                                        onAction(
                                            BookDetailAction.OpenChapter(
                                                chapterIndex = previewResumeChapterIndex,
                                                bookId = displayBook.id
                                            )
                                        )
                                    }
                                )
                            },
                            sheetContent = { sheetBodyContent(false) }
                        )
                    } else {
                        BookDetailCollapsingStage(
                            collapseState = collapseState,
                            modifier = stageModifier,
                            heroContent = {
                                BookDetailHeroSection(
                                    book = displayBook,
                                    seriesBooks = effectiveSeriesBooks,
                                    pagerState = pagerState,
                                    canSwipeHero = isMultiVolumeSeries && canSwipeSeries && !isScrubbingSeries,
                                    showReadCtaSlot = showReadCta,
                                    isScrubbingSeries = isScrubbingSeries,
                                    onScrubbingSeriesChange = { isScrubbingSeries = it },
                                    onScrubToExactPage = { exactPage -> scrubPageChannel.trySend(exactPage) },
                                    onFinishScrub = { finalIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(finalIndex)
                                        }
                                    },
                                    onStepToIndex = { targetIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(targetIndex)
                                        }
                                    },
                                    collapseOffset = { collapseState.collapseOffsetPx },
                                    collapseProgress = { collapseState.collapseProgress },
                                    statusBarTop = statusBarTop,
                                    onSearchByEntity = { entity -> onAction(BookDetailAction.SearchByEntity(entity)) },
                                    modifier = Modifier.onSizeChanged { size ->
                                        collapseState.updateHeroHeight(size.height.toFloat())
                                    }
                                )
                            },
                            carouselContent = if (isMultiVolumeSeries) {
                                {
                                    BookDetailCoverCarousel(
                                        carouselBooks = effectiveSeriesBooks,
                                        pagerState = pagerState,
                                        coverWidth = BookDetailDefaults.HeroCoverWidth,
                                        collapseProgress = { collapseState.collapseProgress },
                                        canSwipeCarousel = canSwipeSeries,
                                        isPinnedInteractive = isPinnedInteractive,
                                        isScrubbing = isScrubbingSeries,
                                        imageAnchorRegistry = imageAnchorRegistry,
                                        onPeekCoverBitmap = onPeekCoverBitmap,
                                        onOpenActiveCoverPreview = { targetBook ->
                                            if (targetBook.id != book.id) {
                                                onAction(BookDetailAction.SelectSeriesBook(targetBook.id))
                                            }
                                            activeImagePreview = BookImagePreview(
                                                url = BOOK_COVER_VIRTUAL_URL,
                                                alt = targetBook.title
                                            )
                                        },
                                        onRequestSelectPage = { targetPage ->
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(targetPage)
                                            }
                                        }
                                    )
                                }
                            } else {
                                null
                            },
                            readCtaContent = if (showReadCta) {
                                {
                                    BookDetailMorphingReadCta(
                                        hasStartedReading = previewHasStartedReading,
                                        collapseProgress = { collapseState.collapseProgress },
                                        heroHorizontalPaddingPx = collapseState.heroHorizontalPaddingPx,
                                        pinnedRightInsetPx = collapseState.ctaPinnedRightInsetPx,
                                        onClick = {
                                            onAction(
                                                BookDetailAction.OpenChapter(
                                                    chapterIndex = previewResumeChapterIndex,
                                                    bookId = displayBook.id
                                                )
                                            )
                                        }
                                    )
                                }
                            } else {
                                null
                            },
                            sheetContent = { sheetBodyContent(true) },
                            pinnedCardContent = {
                                BookDetailPinnedHeader(
                                    book = displayBook,
                                    showReadCtaSlot = showReadCta,
                                    collapseProgress = { collapseState.collapseProgress },
                                    isInteractive = isPinnedInteractive,
                                    onExpandToTop = {
                                        collapseState.animateTo(
                                            target = 0f,
                                            animationSpec = MotionTokens.smoothPlacement()
                                        )
                                    },
                                    actionBar = {
                                        topActionBarContent({ collapseState.collapseProgress }, true, 4.dp)
                                    }
                                )
                            },
                            coverContent = {
                                BookDetailSingleCover(
                                    book = displayBook,
                                    coverWidth = BookDetailDefaults.HeroCoverWidth,
                                    isMultiVolumeSeries = isMultiVolumeSeries,
                                    isPinnedInteractive = isPinnedInteractive,
                                    collapseState = collapseState,
                                    imageAnchorRegistry = imageAnchorRegistry,
                                    onPeekCoverBitmap = onPeekCoverBitmap,
                                    onOpenCoverPreview = {
                                        activeImagePreview = BookImagePreview(
                                            url = BOOK_COVER_VIRTUAL_URL,
                                            alt = displayBook.title
                                        )
                                    }
                                )
                            }
                        )
                    }

                    var tocSheetMounted by remember { mutableStateOf(false) }
                    if (showFullTocSheet) tocSheetMounted = true
                    if (tocSheetMounted) {
                        BookDetailTocSheet(
                            visible = showFullTocSheet,
                            tocTree = loadState.tocTree,
                            flatItems = loadState.flatItems,
                            totalChapters = loadState.totalChapters,
                            currentChapterIndex = loadState.progress?.resumeChapterIndex ?: 0,
                            onSelectChapter = { index ->
                                showFullTocSheet = false
                                onAction(BookDetailAction.OpenChapter(index))
                            },
                            onDismiss = { showFullTocSheet = false }
                        )
                    }

                    var imageViewerMounted by remember { mutableStateOf(false) }
                    if (activeImagePreview != null) imageViewerMounted = true
                    if (imageViewerMounted) {
                        val allowArchiveActions = book.hasLocalSource
                        BookImageViewer(
                            preview = activeImagePreview,
                            bookId = book.id,
                            book = book,
                            isFirstChapterCover = loadState.isFirstChapterCover,
                            illustrations = if (allowArchiveActions) loadState.illustrations else emptyList(),
                            currentChapterIndex = loadState.progress?.resumeChapterIndex ?: 0,
                            currentChapterTitle = book.title,
                            onLoadImageBytes = resolvedLoadImageBytes,
                            onJumpToLocation = if (allowArchiveActions) {
                                { chapterIndex, _, _ ->
                                    activeImagePreview = null
                                    onAction(BookDetailAction.OpenChapter(chapterIndex))
                                }
                            } else {
                                null
                            },
                            onSearchRemoteCovers = if (allowArchiveActions) onSearchRemoteCovers else null,
                            onLoadRemotePreviewBytes = if (allowArchiveActions) onLoadRemotePreviewBytes else null,
                            onApplyCoverFromUri = if (allowArchiveActions) onApplyCoverFromUri else null,
                            onApplyCoverFromBytes = if (allowArchiveActions) onApplyCoverFromBytes else null,
                            onApplyCoverFromRemoteCandidate = if (allowArchiveActions) onApplyCoverFromRemoteCandidate else null,
                            onRestoreOriginalCover = if (allowArchiveActions) onRestoreOriginalCover else null,
                            anchorRegistry = imageAnchorRegistry,
                            onDismiss = { activeImagePreview = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookDetailBackdrop(
    displayBook: Book,
    isScrubbingSeries: Boolean,
    onPeekBackdropBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onResolveBackdropBitmap: (suspend (bookId: Long) -> ImageBitmap?)?
) {
    val targetBackdropKey = remember(displayBook.id, displayBook.coverPath, displayBook.bookUuid) {
        BookDetailBackdropKey(
            bookId = displayBook.id,
            coverPath = displayBook.coverPath,
            bookUuid = displayBook.bookUuid
        )
    }
    // 始终走 CPU 预模糊位图通道（0dp GPU 模糊），冷态不触发全屏 24dp 实时 RenderEffect 模糊掉帧。
    val lastBackdropKeyRef = remember { arrayOf(targetBackdropKey) }
    val hasWarmBackdrop = remember(targetBackdropKey) {
        onPeekBackdropBitmap?.invoke(targetBackdropKey.bookId) != null
    }
    val activeBackdropKey = if (!isScrubbingSeries || hasWarmBackdrop) {
        lastBackdropKeyRef[0] = targetBackdropKey
        targetBackdropKey
    } else {
        lastBackdropKeyRef[0]
    }
    val canvasColor = MaterialTheme.colorScheme.canvasContainer

    Box(modifier = Modifier.fillMaxSize()) {
        CoverBlurBackdrop(
            coverFile = null,
            coverBitmap = null,
            blurRadius = 0.dp,
            alignment = Alignment.TopCenter,
            scrim = CoverBlurScrim.HeroGradient(canvasColor),
            modifier = Modifier.fillMaxSize()
        )
        Crossfade(
            targetState = activeBackdropKey,
            animationSpec = tween(
                durationMillis = 280,
                easing = MotionTokens.M3DecelerateEasing
            ),
            label = "book_detail_backdrop_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { keyItem ->
            val initialBitmap = remember(keyItem) { onPeekBackdropBitmap?.invoke(keyItem.bookId) }
            val preBlurredBackdrop by produceState<ImageBitmap?>(
                initialValue = initialBitmap,
                key1 = keyItem
            ) {
                if (value == null) {
                    val resolved = onResolveBackdropBitmap?.invoke(keyItem.bookId)
                    if (resolved != null) {
                        value = resolved
                    }
                }
            }
            val revealAlpha = if (initialBitmap != null) {
                null
            } else {
                animateFloatAsState(
                    targetValue = if (preBlurredBackdrop != null) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = 160,
                        easing = MotionTokens.M3DecelerateEasing
                    ),
                    label = "book_detail_backdrop_reveal"
                )
            }
            if (preBlurredBackdrop != null) {
                CoverBlurBackdrop(
                    coverFile = null,
                    coverBitmap = preBlurredBackdrop,
                    blurRadius = 0.dp,
                    alignment = Alignment.TopCenter,
                    scrim = CoverBlurScrim.HeroGradient(canvasColor),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (revealAlpha != null) {
                                Modifier.graphicsLayer { alpha = revealAlpha.value }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}

@Composable
private fun BookDetailExpandedTwoPaneStage(
    statusBarTop: Dp,
    bottomPadding: Dp,
    topBarContent: @Composable (horizontalPadding: Dp) -> Unit,
    heroBodyContent: @Composable (coverWidth: Dp, horizontalPadding: Dp) -> Unit,
    sheetContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val leftScrollState = rememberScrollState()

    BoxWithConstraints(modifier = modifier) {
        val totalWidth = maxWidth
        val totalHeight = maxHeight
        val paneMargin = if (totalWidth >= BookDetailDefaults.ExpandedWideMarginThreshold) {
            BookDetailDefaults.ExpandedOuterMarginWide
        } else {
            BookDetailDefaults.ExpandedOuterMarginCompact
        }
        val leadWidth = (totalWidth * 0.36f).coerceIn(
            AdaptiveBreakpoints.BookDetailLeadPaneMinWidth,
            AdaptiveBreakpoints.BookDetailLeadPaneMaxWidth
        )
        val topBarTop = statusBarTop + BookDetailDefaults.HeaderCardTopMargin
        val topBarBottom = topBarTop + BookDetailDefaults.HeaderActionRowHeight
        val topBarBottomPx = with(density) { topBarBottom.roundToPx() }
        val availableBodyHeight = (totalHeight - topBarBottom - bottomPadding).coerceAtLeast(0.dp)
        val heightScaleSpan = BookDetailDefaults.ExpandedCoverScaleMaxHeight -
            BookDetailDefaults.ExpandedCoverScaleMinHeight
        val heightFraction = ((availableBodyHeight - BookDetailDefaults.ExpandedCoverScaleMinHeight) / heightScaleSpan)
            .coerceIn(0f, 1f)
        val maxCoverWidthForPane = ((leadWidth - paneMargin * 2) * 0.56f)
            .coerceAtLeast(BookDetailDefaults.ExpandedCoverMinWidth)
        val coverWidth = (
            BookDetailDefaults.ExpandedCoverMinWidth +
                (BookDetailDefaults.ExpandedCoverMaxWidth - BookDetailDefaults.ExpandedCoverMinWidth) * heightFraction
            ).coerceAtMost(maxCoverWidthForPane)

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(leadWidth)
                    .fillMaxHeight()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .aperireTopEdgeFade(
                            scrollOffsetPxProvider = { leftScrollState.value.toFloat() },
                            headerHeightPxProvider = { topBarBottomPx },
                            topBarHeightPxProvider = { topBarBottomPx }
                        )
                        .verticalScroll(leftScrollState)
                ) {
                    BookDetailTwoPaneHeroViewport(
                        viewportHeight = totalHeight,
                        topClearance = topBarBottom,
                        topMinPadding = BookDetailDefaults.ExpandedHeroTopMinPadding,
                        bottomMinPadding = bottomPadding + BookDetailDefaults.ExpandedHeroBottomMinPadding,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        heroBodyContent(coverWidth, paneMargin)
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(top = topBarTop)
                ) {
                    topBarContent(paneMargin)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        top = topBarTop + BookDetailDefaults.ExpandedTopActionCircleInset,
                        end = paneMargin
                    )
            ) {
                sheetContent()
            }
        }
    }
}

@Composable
private fun BookDetailTwoPaneHeroViewport(
    viewportHeight: Dp,
    topClearance: Dp,
    topMinPadding: Dp,
    bottomMinPadding: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val viewportHeightPx = viewportHeight.roundToPx().coerceAtLeast(0)
        val topClearancePx = topClearance.roundToPx().coerceAtLeast(0)
        val topMinPadPx = topMinPadding.roundToPx().coerceAtLeast(0)
        val bottomMinPadPx = bottomMinPadding.roundToPx().coerceAtLeast(0)

        val placeable = measurables.firstOrNull()?.measure(
            constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        )
        val contentHeightPx = placeable?.height ?: 0
        val requiredHeightPx = topClearancePx + topMinPadPx + contentHeightPx + bottomMinPadPx
        val fitsViewport = requiredHeightPx <= viewportHeightPx
        val layoutHeightPx = maxOf(viewportHeightPx, requiredHeightPx)

        val contentY = if (fitsViewport) {
            val availableCenterSpacePx = (viewportHeightPx - topClearancePx - bottomMinPadPx - contentHeightPx)
                .coerceAtLeast(0)
            (topClearancePx + (availableCenterSpacePx * BookDetailDefaults.ExpandedHeroOpticalCenterBias).roundToInt())
                .coerceAtLeast(topClearancePx + topMinPadPx)
        } else {
            topClearancePx + topMinPadPx
        }

        layout(constraints.maxWidth, layoutHeightPx) {
            placeable?.placeRelative(0, contentY)
        }
    }
}

@Composable
private fun BookDetailTwoPaneHeroBody(
    book: Book,
    seriesBooks: List<Book>,
    pagerState: PagerState,
    coverWidth: Dp,
    horizontalPadding: Dp,
    canSwipeHero: Boolean,
    canSwipeCarousel: Boolean,
    isScrubbingSeries: Boolean,
    showReadCta: Boolean,
    hasStartedReading: Boolean,
    imageAnchorRegistry: BookImageAnchorRegistry,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onOpenActiveCoverPreview: (Book) -> Unit,
    onScrubbingSeriesChange: (Boolean) -> Unit,
    onScrubToExactPage: (Float) -> Unit,
    onFinishScrub: (Int) -> Unit,
    onStepToIndex: (Int) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    onReadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val searchByEntityLabel = stringResource(R.string.book_detail_search_by_entity)
    val isMultiVolumeSeries = seriesBooks.size >= 2
    val heroSwipeFlingBehavior = rememberBookDetailCarouselFlingBehavior(pagerState)
    val reverseSwipeDirection = ScrollableDefaults.reverseDirection(
        layoutDirection = LocalLayoutDirection.current,
        orientation = Orientation.Horizontal,
        reverseScrolling = false
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isMultiVolumeSeries) {
                    Modifier.scrollable(
                        state = pagerState,
                        orientation = Orientation.Horizontal,
                        enabled = canSwipeHero,
                        reverseDirection = reverseSwipeDirection,
                        flingBehavior = heroSwipeFlingBehavior
                    )
                } else {
                    Modifier
                }
            )
    ) {
        if (isMultiVolumeSeries) {
            BookDetailCoverCarousel(
                carouselBooks = seriesBooks,
                pagerState = pagerState,
                coverWidth = coverWidth,
                collapseProgress = { 0f },
                canSwipeCarousel = canSwipeCarousel,
                isPinnedInteractive = false,
                isScrubbing = isScrubbingSeries,
                imageAnchorRegistry = imageAnchorRegistry,
                onPeekCoverBitmap = onPeekCoverBitmap,
                onOpenActiveCoverPreview = onOpenActiveCoverPreview,
                onRequestSelectPage = onStepToIndex
            )
        } else {
            BookDetailSingleCover(
                book = book,
                coverWidth = coverWidth,
                isMultiVolumeSeries = false,
                isPinnedInteractive = false,
                collapseState = null,
                imageAnchorRegistry = imageAnchorRegistry,
                onPeekCoverBitmap = onPeekCoverBitmap,
                onOpenCoverPreview = { onOpenActiveCoverPreview(book) }
            )
        }

        if (isMultiVolumeSeries) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            ) {
                BookDetailHeroMetaContent(
                    targetBook = book,
                    searchByEntityLabel = searchByEntityLabel,
                    onSearchByEntity = onSearchByEntity,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = BookDetailDefaults.HeroIndicatorSlotHeight)
                        .animateContentSize(animationSpec = MotionTokens.smoothPlacement())
                        .pagerCoupledSlideFade(
                            pagerState = pagerState,
                            enabled = true,
                            maxShiftDp = 40.dp
                        )
                )
                BookDetailCarouselIndicator(
                    carouselBooks = seriesBooks,
                    pagerState = pagerState,
                    isScrubbing = isScrubbingSeries,
                    onScrubbingChange = onScrubbingSeriesChange,
                    onScrubToExactPage = onScrubToExactPage,
                    onFinishScrub = onFinishScrub,
                    onStepToIndex = onStepToIndex,
                    visualCenterOffsetY = BookDetailDefaults.HeroIndicatorVisualCenterOffsetY
                )
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
            BookDetailHeroMetaContent(
                targetBook = book,
                searchByEntityLabel = searchByEntityLabel,
                onSearchByEntity = onSearchByEntity,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            )
        }

        if (showReadCta) {
            Spacer(modifier = Modifier.height(BookDetailDefaults.HeroCtaTopSpacing))
            BookDetailMorphingReadCta(
                hasStartedReading = hasStartedReading,
                collapseProgress = { 0f },
                heroHorizontalPaddingPx = with(density) { horizontalPadding.toPx() },
                pinnedRightInsetPx = 0f,
                onClick = onReadClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BookDetailDefaults.ReadCtaHeight)
            )
        }
    }
}

@Composable
private fun BookDetailSingleCover(
    book: Book,
    coverWidth: Dp,
    isMultiVolumeSeries: Boolean,
    isPinnedInteractive: Boolean,
    collapseState: BookDetailCollapseState?,
    imageAnchorRegistry: BookImageAnchorRegistry,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onOpenCoverPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val coverAnchorKey = remember(book.id) { bookCoverAnchorKey(book.id) }
    val latestPeekCover by rememberUpdatedState(onPeekCoverBitmap)
    var coverCoords by remember(book.id) { mutableStateOf<LayoutCoordinates?>(null) }

    if (!isMultiVolumeSeries) {
        DisposableEffect(imageAnchorRegistry, coverAnchorKey) {
            onDispose {
                imageAnchorRegistry.unregister(coverAnchorKey, coverCoords)
            }
        }

        LaunchedEffect(isPinnedInteractive, coverCoords, imageAnchorRegistry, coverAnchorKey) {
            val coords = coverCoords
            if (!isPinnedInteractive && coords != null && coords.isAttached) {
                imageAnchorRegistry.register(
                    key = coverAnchorKey,
                    coordinates = coords,
                    shape = FlatBookShape,
                    placeholderProvider = { latestPeekCover?.invoke(book.id) }
                )
            } else {
                imageAnchorRegistry.unregister(coverAnchorKey, coords)
            }
        }
    }

    Box(
        modifier = modifier
            .width(coverWidth)
            .graphicsLayer {
                val t = collapseState?.collapseProgress ?: 0f
                val scale = if (collapseState != null) lerp(1f, collapseState.coverTargetScale, t) else 1f
                val shadowProgress = 1f - (t / 0.45f).coerceIn(0f, 1f)
                val isHiddenForFlight = imageAnchorRegistry.activeHiddenKey == coverAnchorKey
                val isHandedOffToCarousel = isMultiVolumeSeries && t <= COLLAPSE_HANDOFF_EPSILON
                alpha = if (isHiddenForFlight || isHandedOffToCarousel) 0f else 1f
                scaleX = scale
                scaleY = scale
                translationX = (collapseState?.coverDeltaX ?: 0f) * t
                translationY = (collapseState?.coverDeltaY ?: 0f) * t
                shadowElevation = 10.dp.toPx() * shadowProgress
                ambientShadowColor = Color.Black.copy(alpha = 0.24f * shadowProgress)
                spotShadowColor = Color.Black.copy(alpha = 0.38f * shadowProgress)
                shape = FlatBookShape
                clip = false
            }
    ) {
        val heroCoverSizePx = remember(density, coverWidth) {
            resolveCoverTargetSizePx(coverWidth, density)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!isMultiVolumeSeries) {
                        Modifier.onGloballyPositioned { coords ->
                            coverCoords = coords
                            if (!isPinnedInteractive) {
                                imageAnchorRegistry.register(
                                    key = coverAnchorKey,
                                    coordinates = coords,
                                    shape = FlatBookShape,
                                    placeholderProvider = { latestPeekCover?.invoke(book.id) }
                                )
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .clip(FlatBookShape)
                .then(
                    if (!isMultiVolumeSeries && !isPinnedInteractive) {
                        Modifier.clickable(onClick = onOpenCoverPreview)
                    } else {
                        Modifier
                    }
                )
        ) {
            BookCover(
                book = book,
                skeuomorphic = false,
                border = BorderStroke(1.dp, borderColor),
                targetSizePx = heroCoverSizePx,
                crossfadeMillis = 0,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Sheet 采用最大可用视口高度固定测量一次，并在 placement 阶段读取偏移；
 * 多槽位按语义索引独立解包，MeasurePolicy 严格保持纯函数无状态写回。
 */
@Composable
private fun BookDetailCollapsingStage(
    collapseState: BookDetailCollapseState,
    heroContent: @Composable () -> Unit,
    sheetContent: @Composable () -> Unit,
    pinnedCardContent: @Composable () -> Unit,
    coverContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    carouselContent: (@Composable () -> Unit)? = null,
    readCtaContent: (@Composable () -> Unit)? = null
) {
    val hasCarousel = carouselContent != null
    val hasReadCta = readCtaContent != null
    Layout(
        contents = listOf(
            heroContent,
            sheetContent,
            pinnedCardContent,
            coverContent,
            carouselContent ?: {},
            readCtaContent ?: {}
        ),
        modifier = modifier.onSizeChanged { size ->
            collapseState.updateViewportWidth(size.width.toFloat())
        }
    ) { measurables, constraints ->
        val heroPlaceable = measurables[BookDetailDefaults.SlotHero].firstOrNull()
            ?.measure(constraints.copy(minHeight = 0))
        val measuredHeroHeight = heroPlaceable?.height?.toFloat() ?: 0f

        val sheetMaxHeight = (constraints.maxHeight - collapseState.minSheetTopPx.roundToInt()).coerceAtLeast(0)
        val sheetPlaceable = measurables[BookDetailDefaults.SlotSheet].firstOrNull()?.measure(
            constraints.copy(
                minHeight = sheetMaxHeight,
                maxHeight = sheetMaxHeight
            )
        )
        val pinnedCardPlaceable = measurables[BookDetailDefaults.SlotPinnedHeader].firstOrNull()
            ?.measure(constraints.copy(minHeight = 0))
        val coverPlaceable = measurables[BookDetailDefaults.SlotCover].firstOrNull()
            ?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val carouselPlaceable = if (hasCarousel) {
            measurables[BookDetailDefaults.SlotCarousel].firstOrNull()
                ?.measure(constraints.copy(minHeight = 0))
        } else {
            null
        }
        val readCtaHeightPx = collapseState.ctaHeightPx.roundToInt().coerceAtLeast(0)
        val readCtaPlaceable = if (hasReadCta) {
            measurables[BookDetailDefaults.SlotReadCta].firstOrNull()
                ?.measure(Constraints.fixed(constraints.maxWidth, readCtaHeightPx))
        } else {
            null
        }

        val coverW = coverPlaceable?.width?.toFloat() ?: 0f
        val coverStartX = ((constraints.maxWidth - coverW) / 2f).coerceAtLeast(0f)
        val coverStartY = collapseState.heroTopPaddingPx

        layout(constraints.maxWidth, constraints.maxHeight) {
            val currentOffset = collapseState.collapseOffsetPx
            val progress = collapseState.collapseProgress
            val currentSheetTop = (measuredHeroHeight - currentOffset)
                .coerceAtLeast(collapseState.minSheetTopPx)
                .roundToInt()
            val isExpanded = collapseState.isExpanded

            heroPlaceable?.placeRelative(0, 0, zIndex = 0f)
            carouselPlaceable?.placeRelative(
                x = 0,
                y = coverStartY.roundToInt(),
                zIndex = if (isExpanded) 3.5f else 1f
            )
            sheetPlaceable?.placeRelative(0, currentSheetTop, zIndex = 2f)
            pinnedCardPlaceable?.placeRelative(0, collapseState.headerCardTopPx.roundToInt(), zIndex = 3f)
            if (!hasCarousel || !isExpanded) {
                coverPlaceable?.placeRelative(coverStartX.roundToInt(), coverStartY.roundToInt(), zIndex = 4f)
            }
            if (readCtaPlaceable != null && measuredHeroHeight > 0f) {
                val ctaStartTop = measuredHeroHeight - collapseState.heroBottomPaddingPx - collapseState.ctaHeightPx
                val ctaTop = lerp(ctaStartTop, collapseState.ctaPinnedTopPx, progress).roundToInt()
                readCtaPlaceable.placeRelative(0, ctaTop, zIndex = 4f)
            }
        }
    }
}

private class DynamicRoundedRectShape(
    private val cornerRadiusPx: () -> Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val radius = cornerRadiusPx().coerceIn(0f, minOf(size.width, size.height) / 2f)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(radius, radius)
            )
        )
    }
}

@Composable
private fun BookDetailMorphingReadCta(
    hasStartedReading: Boolean,
    collapseProgress: () -> Float,
    heroHorizontalPaddingPx: Float,
    pinnedRightInsetPx: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(
        if (hasStartedReading) {
            R.string.book_detail_action_continue_reading
        } else {
            R.string.book_detail_action_start_reading
        }
    )
    val density = LocalDensity.current
    val containerColor = MaterialTheme.colorScheme.primary
    val contentColor = MaterialTheme.colorScheme.onPrimary
    val pinnedSizePx = with(density) { BookDetailDefaults.ReadCtaPinnedSize.toPx() }
    val startRadiusPx = with(density) { BookDetailDefaults.ReadCtaExpandedCornerRadius.toPx() }
    val endRadiusPx = with(density) { BookDetailDefaults.ReadCtaPinnedCornerRadius.toPx() }
    val maxShadowPx = with(density) { BookDetailDefaults.ReadCtaExpandedShadowElevation.toPx() }
    val iconTextGapPx = with(density) { 8.dp.toPx() }
    val textExitShiftPx = with(density) { 6.dp.toPx() }

    val widthMorphProgress = remember(collapseProgress) {
        {
            val raw = (collapseProgress().coerceIn(0f, 1f) / 0.85f).coerceIn(0f, 1f)
            1f - (1f - raw) * (1f - raw)
        }
    }
    val dynamicShape = remember(startRadiusPx, endRadiusPx, widthMorphProgress) {
        DynamicRoundedRectShape {
            lerp(startRadiusPx, endRadiusPx, widthMorphProgress())
        }
    }
    val interactionSource = remember { MutableInteractionSource() }

    // 外层满宽透明载体仅作 relayout 边界隔离与右缘对齐，不拦截非按钮区域的触摸事件
    Layout(
        content = {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val t = collapseProgress().coerceIn(0f, 1f)
                        val shadowProgress = 1f - ((t - 0.50f) / (0.84f - 0.50f)).coerceIn(0f, 1f)
                        shadowElevation = maxShadowPx * shadowProgress
                        ambientShadowColor = Color.Black.copy(alpha = 0.20f * shadowProgress)
                        spotShadowColor = Color.Black.copy(alpha = 0.30f * shadowProgress)
                        shape = dynamicShape
                        clip = true
                    }
                    .background(containerColor)
                    .semantics {
                        contentDescription = label
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(color = contentColor),
                        onClick = onClick
                    )
            ) {
                Layout(
                    content = {
                        Icon(
                            imageVector = AperireIcons.PlayArrow,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    val t = collapseProgress().coerceIn(0f, 1f)
                                    val iconProgress = MotionTokens.M3DecelerateEasing.transform(
                                        (t / 0.55f).coerceIn(0f, 1f)
                                    )
                                    val scale = lerp(1f, 1.1f, iconProgress)
                                    scaleX = scale
                                    scaleY = scale
                                }
                        )
                        Crossfade(
                            targetState = label,
                            animationSpec = tween(durationMillis = 160),
                            label = "book_detail_read_cta_label",
                            modifier = Modifier.graphicsLayer {
                                val t = collapseProgress().coerceIn(0f, 1f)
                                val textAlpha = 1f - (t / 0.26f).coerceIn(0f, 1f)
                                alpha = textAlpha
                                translationX = -(1f - textAlpha) * textExitShiftPx
                            }
                        ) { currentLabel ->
                            Text(
                                text = currentLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.clearAndSetSemantics {}
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { innerMeasurables, innerConstraints ->
                    val iconPlaceable = innerMeasurables[0].measure(Constraints())
                    val textPlaceable = innerMeasurables[1].measure(Constraints())
                    val boxWidth = innerConstraints.maxWidth
                    val boxHeight = innerConstraints.maxHeight

                    layout(boxWidth, boxHeight) {
                        val t = collapseProgress().coerceIn(0f, 1f)
                        val iconProgress = MotionTokens.M3DecelerateEasing.transform(
                            (t / 0.55f).coerceIn(0f, 1f)
                        )
                        val groupWidth = iconPlaceable.width + iconTextGapPx + textPlaceable.width
                        val iconStartX = (boxWidth - groupWidth) / 2f
                        val iconEndX = (boxWidth - iconPlaceable.width) / 2f
                        val iconX = lerp(iconStartX, iconEndX, iconProgress)
                        val iconY = (boxHeight - iconPlaceable.height) / 2
                        val textX = iconX + iconPlaceable.width + iconTextGapPx
                        val textY = (boxHeight - textPlaceable.height) / 2

                        iconPlaceable.placeRelative(iconX.roundToInt(), iconY)
                        textPlaceable.placeRelative(textX.roundToInt(), textY)
                    }
                }
            }
        },
        modifier = modifier
    ) { measurables, constraints ->
        val maxWidth = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight
        val t = collapseProgress().coerceIn(0f, 1f)
        val morphT = widthMorphProgress()
        val startWidth = (maxWidth - heroHorizontalPaddingPx * 2f).coerceAtLeast(pinnedSizePx)
        val currentWidth = lerp(startWidth, pinnedSizePx, morphT)
            .roundToInt()
            .coerceIn(pinnedSizePx.roundToInt(), constraints.maxWidth.coerceAtLeast(pinnedSizePx.roundToInt()))
        val buttonPlaceable = measurables[0].measure(
            Constraints.fixed(width = currentWidth, height = heightPx)
        )
        val startRight = maxWidth - heroHorizontalPaddingPx
        val endRight = maxWidth - pinnedRightInsetPx
        val currentRight = lerp(startRight, endRight, t)
        val currentLeft = (currentRight - currentWidth).roundToInt().coerceAtLeast(0)

        layout(constraints.maxWidth, heightPx) {
            buttonPlaceable.placeRelative(currentLeft, 0)
        }
    }
}

@Composable
private fun BookDetailPinnedHeader(
    book: Book,
    showReadCtaSlot: Boolean,
    collapseProgress: () -> Float,
    isInteractive: Boolean,
    onExpandToTop: () -> Unit,
    actionBar: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val cutEdgeColor = BookCardDefaults.rememberCutEdgeColor()
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val creatorSummary = rememberPinnedCreatorText(book)
    val seriesLabel = rememberBookSeriesLabel(book)
    val subtitle = book.subtitle?.takeIf { it.isNotBlank() }
    val originalTitle = book.originalTitle?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BookDetailDefaults.HeaderCardHorizontalPadding)
            .height(BookDetailDefaults.HeaderCardHeight)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val shadowProgress = ((collapseProgress() - 0.84f) / (0.98f - 0.84f)).coerceIn(0f, 1f)
                    shadowElevation = 6.dp.toPx() * shadowProgress
                    ambientShadowColor = Color.Black.copy(alpha = 0.22f * shadowProgress)
                    spotShadowColor = Color.Black.copy(alpha = 0.32f * shadowProgress)
                    shape = ExpressiveShapes.large
                    clip = false
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val morph = ((collapseProgress() - 0.44f) / (0.84f - 0.44f)).coerceIn(0f, 1f)
                        alpha = morph
                        compositingStrategy = if (morph > 0f && morph < 1f) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleX = lerp(0.96f, 1f, morph)
                        scaleY = lerp(0.94f, 1f, morph)
                    }
                    .clip(ExpressiveShapes.large)
                    .background(containerColor)
                    .border(0.5.dp, cutEdgeColor, ExpressiveShapes.large)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (isInteractive) Modifier.clickable(onClick = onExpandToTop) else Modifier)
                ) {
                    Spacer(modifier = Modifier.height(BookDetailDefaults.HeaderActionRowHeight))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(
                                start = BookDetailDefaults.HeaderInfoStartPadding,
                                end = BookDetailDefaults.HeaderInfoEndPadding,
                                top = BookDetailDefaults.HeaderInfoTopPadding,
                                bottom = BookDetailDefaults.HeaderInfoBottomPadding
                            )
                    ) {
                        // 左侧透明占位槽，宽度与高度严格对齐飞入后的封面尺寸
                        Spacer(
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        BookDetailPinnedInfoMeta(
                            subtitle = subtitle,
                            originalTitle = originalTitle,
                            creatorSummary = creatorSummary,
                            formatLabel = book.format.uppercase(),
                            seriesLabel = seriesLabel,
                            showReadCtaSlot = showReadCtaSlot,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        actionBar()
    }
}

@Composable
private fun BookDetailTopActionBar(
    book: Book,
    isUploadingToCloud: Boolean,
    uploadProgress: Float?,
    isFinished: Boolean,
    isReparsing: Boolean,
    collapseProgress: () -> Float,
    showCollapsingTitle: Boolean,
    horizontalPadding: Dp,
    onBack: () -> Unit,
    onCopyTitle: () -> Unit,
    onCopyRemotePath: (String) -> Unit,
    onOpenCloudTransfers: () -> Unit,
    modifier: Modifier = Modifier,
    onMarkComplete: (() -> Unit)? = null,
    onResetProgress: (() -> Unit)? = null,
    onReparseBook: (() -> Unit)? = null,
    onExportBook: (() -> Unit)? = null,
    onShareBook: (() -> Unit)? = null,
    onUploadToCloud: (() -> Unit)? = null,
    onReleaseLocalFile: (() -> Unit)? = null,
    onRequestRemove: (() -> Unit)? = null,
    onRequestPurge: (() -> Unit)? = null
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    var showOriginMenu by remember { mutableStateOf(false) }
    val cutEdgeColor = BookCardDefaults.rememberCutEdgeColor()
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val cloudRemotePath = remember(book.sourceUri, book.sourceDisplayPath) { book.extractCloudDirectoryPath() }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(BookDetailDefaults.HeaderActionRowHeight)
            .padding(horizontal = horizontalPadding)
    ) {
        HeaderFloatingIconButton(
            buttonColor = containerColor,
            cutEdgeColor = cutEdgeColor,
            collapseProgress = collapseProgress,
            onClick = onBack
        ) {
            Icon(
                imageVector = AperireIcons.ArrowBack,
                contentDescription = stringResource(R.string.reader_back),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }

        if (showCollapsingTitle) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .graphicsLayer {
                        val morph = ((collapseProgress() - 0.44f) / (0.84f - 0.44f)).coerceIn(0f, 1f)
                        alpha = morph
                        translationY = (1f - morph) * 6.dp.toPx()
                    }
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        Box {
            val originClickHandler: (() -> Unit)? = when {
                isUploadingToCloud -> onOpenCloudTransfers
                importOrigin == BookImportOrigin.Local -> onUploadToCloud
                else -> {
                    { showOriginMenu = true }
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .then(
                        if (originClickHandler != null) {
                            Modifier.clickable(onClick = originClickHandler)
                        } else {
                            Modifier
                        }
                    )
            ) {
                BookImportOriginStatusGlyph(
                    origin = importOrigin,
                    isUploading = isUploadingToCloud,
                    uploadProgress = uploadProgress,
                    iconSize = 20.dp,
                    progressSize = 22.dp,
                    progressStrokeWidth = 2.2.dp,
                    progressWavelength = 8.dp,
                    progressWaveSpeed = 8.dp,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    progressColor = MaterialTheme.colorScheme.primary,
                    progressTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
                )
            }

            if (importOrigin.isCloud && !isUploadingToCloud) {
                AperirePopoverMenu(
                    expanded = showOriginMenu,
                    onDismissRequest = { showOriginMenu = false },
                    alignment = PopoverAlignment.End
                ) {
                    AperireMenuItem(
                        text = stringResource(importOrigin.labelRes),
                        onClick = { showOriginMenu = false },
                        enabled = false
                    )
                    if (!cloudRemotePath.isNullOrBlank()) {
                        AperireMenuItem(
                            text = cloudRemotePath,
                            leadingIcon = {
                                Icon(
                                    imageVector = AperireIcons.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showOriginMenu = false
                                onCopyRemotePath(cloudRemotePath)
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Box {
            HeaderFloatingIconButton(
                buttonColor = containerColor,
                cutEdgeColor = cutEdgeColor,
                collapseProgress = collapseProgress,
                onClick = { showMoreMenu = true }
            ) {
                Icon(
                    imageVector = AperireIcons.MoreVert,
                    contentDescription = stringResource(R.string.book_detail_more_actions),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            BookDetailMoreDropdownMenu(
                expanded = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
                isFinished = isFinished,
                isReparsing = isReparsing,
                onCopyTitle = onCopyTitle,
                onMarkComplete = onMarkComplete,
                onResetProgress = onResetProgress,
                onReparseBook = onReparseBook,
                onExportBook = onExportBook,
                onShareBook = onShareBook,
                onUploadToCloud = onUploadToCloud,
                onReleaseLocalFile = onReleaseLocalFile,
                onRequestRemove = onRequestRemove,
                onRequestPurge = onRequestPurge
            )
        }
    }
}

@Composable
private fun BookDetailPinnedInfoMeta(
    subtitle: String?,
    originalTitle: String?,
    creatorSummary: String?,
    formatLabel: String,
    seriesLabel: String?,
    showReadCtaSlot: Boolean,
    modifier: Modifier = Modifier
) {
    val readCtaClearance = if (showReadCtaSlot) {
        BookDetailDefaults.ReadCtaPinnedSize + 12.dp
    } else {
        0.dp
    }
    // 按钮位于 86.dp 信息区底部 48.dp 区域；仅当副标题与原标题同时存在时，第 3 行创作者才会进入按钮上沿高度区间
    val creatorClearance = if (subtitle != null && originalTitle != null) {
        readCtaClearance
    } else {
        0.dp
    }

    Box(modifier = modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
        ) {
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (originalTitle != null) {
                Text(
                    text = originalTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (creatorSummary != null) {
                Text(
                    text = creatorSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (subtitle == null && originalTitle == null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = creatorClearance)
                )
            } else if (subtitle == null && originalTitle == null) {
                Text(
                    text = formatLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        if (seriesLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(end = readCtaClearance)
                    .clip(PillShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = seriesLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HeaderFloatingIconButton(
    buttonColor: Color,
    cutEdgeColor: Color,
    collapseProgress: () -> Float,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Box(modifier = Modifier.size(40.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val shadowProgress = 1f - ((collapseProgress() - 0.26f) / (0.46f - 0.26f)).coerceIn(0f, 1f)
                    shadowElevation = 4.dp.toPx() * shadowProgress
                    ambientShadowColor = Color.Black.copy(alpha = 0.22f * shadowProgress)
                    spotShadowColor = Color.Black.copy(alpha = 0.32f * shadowProgress)
                    shape = CircleShape
                    clip = false
                }
        ) {
            Surface(
                shape = CircleShape,
                color = buttonColor,
                border = BorderStroke(0.5.dp, cutEdgeColor),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val bgAlpha = 1f - ((collapseProgress() - 0.44f) / (0.76f - 0.44f)).coerceIn(0f, 1f)
                        alpha = bgAlpha
                    }
            ) {}
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            icon()
        }
    }
}

@Composable
private fun rememberPinnedCreatorText(book: Book): String? {
    val illLabel = stringResource(R.string.book_detail_illustrator)
    val trlLabel = stringResource(R.string.book_detail_translator)

    return remember(book.author, book.illustrator, book.translator, illLabel, trlLabel) {
        book.author?.takeIf { it.isNotBlank() }
            ?: buildList {
                book.illustrator?.takeIf { it.isNotBlank() }?.let { add("$illLabel $it") }
                book.translator?.takeIf { it.isNotBlank() }?.let { add("$trlLabel $it") }
            }.takeIf { it.isNotEmpty() }?.joinToString("  ")
    }
}

@Composable
private fun rememberBookSeriesLabel(book: Book): String? {
    return remember(book.series, book.seriesPosition) {
        book.series?.takeIf { it.isNotBlank() }?.let { series ->
            val pos = book.seriesPosition
            if (pos != null && pos > 0f) {
                val posStr = if (pos % 1f == 0f) pos.toInt().toString() else pos.toString()
                "$series #$posStr"
            } else {
                series
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailSheet(
    loadState: BookDetailLoadState.Ready,
    previewBook: Book,
    previewProgress: ReadingProgress?,
    previewCategories: List<Category>,
    pagerState: PagerState,
    isMultiVolumeSeries: Boolean,
    isDescriptionExpanded: Boolean,
    isBookmarksExpanded: Boolean,
    showDragHandle: Boolean,
    onToggleDescription: () -> Unit,
    onToggleBookmarks: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onOpenFullToc: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onOpenCategoryEditor: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    onRequestPurge: () -> Unit,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    anchorRegistry: BookImageAnchorRegistry,
    onOpenIllustration: (BookIllustration) -> Unit,
    bottomPadding: Dp,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    onRequestAttachLocalSource: (() -> Unit)? = null,
    onOpenDiscoverWorkDetail: ((extensionId: String, workId: String, title: String) -> Unit)? = null,
    onCheckRemoteUpdates: (() -> Unit)? = null,
    onEnqueueRemoteUpdate: (() -> Unit)? = null,
    onClearRemoteCache: (() -> Unit)? = null
) {
    val horizontalPadding = AperireScaffoldDefaults.ContentHorizontalPadding
    val sheetContext = LocalContext.current
    val developerSettings by remember(sheetContext) {
        AppDataRegistry.developerSettingsStore(sheetContext).settingsState
    }.collectAsState()
    val showParseDiagnostics = developerSettings.showBookParseDiagnostics
    val isLightweightPreview = previewBook.id != loadState.book.id
    val animatedLoadState = remember(loadState, previewBook, previewProgress, previewCategories, isLightweightPreview) {
        if (!isLightweightPreview) {
            loadState
        } else {
            BookDetailLoadState.Ready(
                book = previewBook,
                metadataItems = buildMetadataItems(previewBook),
                progress = previewProgress,
                bookCategories = previewCategories
            )
        }
    }
    val book = animatedLoadState.book
    val progress = animatedLoadState.progress
    val resumeChapterIndex = progress?.resumeChapterIndex ?: 0

    val previewTocItems = remember(animatedLoadState.flatItems, resumeChapterIndex) {
        selectTocPreviewItems(
            flatItems = animatedLoadState.flatItems,
            currentChapterIndex = resumeChapterIndex,
            limit = BookDetailDefaults.TocPreviewLimit
        )
    }
    val hasMoreTocItems = animatedLoadState.flatItems.size > BookDetailDefaults.TocPreviewLimit

    val descriptionText = book.description.orEmpty()
    val hasMetadataSection = descriptionText.isNotBlank() || animatedLoadState.metadataItems.isNotEmpty()
    val galleryIllustrations = remember(
        isLightweightPreview,
        animatedLoadState.illustrations,
        book.coverPath,
        animatedLoadState.isFirstChapterCover
    ) {
        if (isLightweightPreview) emptyList() else animatedLoadState.galleryIllustrations
    }
    val showIllustrationsSection = galleryIllustrations.isNotEmpty() && book.hasLocalSource
    val paneDescExpanded = if (!isLightweightPreview) isDescriptionExpanded else false
    val paneBookmarksExpanded = if (!isLightweightPreview) isBookmarksExpanded else false
    val visibleBookmarks = remember(animatedLoadState.bookmarks, paneBookmarksExpanded) {
        if (paneBookmarksExpanded) animatedLoadState.bookmarks else animatedLoadState.bookmarks.take(3)
    }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showDragHandle) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
                    )
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = if (showDragHandle) 0.dp else 12.dp,
                    bottom = bottomPadding + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pagerCoupledSlideFade(
                        pagerState = pagerState,
                        enabled = isMultiVolumeSeries,
                        maxShiftDp = 44.dp
                    )
            ) {
                    item(key = "primary_read_cta") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding)
                                .padding(top = 4.dp, bottom = 4.dp)
                        ) {
                            if (!book.isReadable) {
                                val bannerTitleRes = if (book.isArchived) {
                                    R.string.book_detail_removed_banner_title
                                } else {
                                    R.string.book_detail_source_unattached_title
                                }
                                val bannerDescRes = when {
                                    book.isArchived -> R.string.book_detail_removed_banner_desc
                                    book.hasRemoteSource -> R.string.book_detail_source_remote_desc
                                    else -> R.string.book_detail_source_unattached_desc
                                }
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp)
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = stringResource(bannerTitleRes),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(bannerDescRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (onRequestAttachLocalSource != null) {
                                                FilledTonalButton(
                                                    onClick = onRequestAttachLocalSource,
                                                    shape = PillShape
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.book_detail_action_attach_file),
                                                        style = MaterialTheme.typography.labelLarge
                                                    )
                                                }
                                            }
                                            if (book.isArchived) {
                                                FilledTonalButton(
                                                    onClick = onRequestPurge,
                                                    shape = PillShape
                                                ) {
                                                    Icon(
                                                        imageVector = AperireIcons.Delete,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = stringResource(R.string.book_purge_record_action),
                                                        style = MaterialTheme.typography.labelLarge
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                item(key = "book_categories") {
                                    ExpressiveSegmentedListItem(
                                        selected = false,
                                        onClick = onOpenCategoryEditor,
                                        leadingContent = {
                                            Text(
                                                text = stringResource(R.string.book_detail_categories),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.width(88.dp)
                                            )
                                        },
                                        content = {
                                            if (animatedLoadState.bookCategories.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.book_detail_categories_none),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            } else {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(vertical = 2.dp)
                                                ) {
                                                    animatedLoadState.bookCategories.forEach { category ->
                                                        val chipBg = MaterialTheme.colorScheme.secondaryContainer
                                                            .copy(alpha = 0.8f)
                                                        StaticInfoPill(
                                                            text = category.name,
                                                            containerColor = chipBg,
                                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        trailingContent = {
                                            Icon(
                                                imageVector = AperireIcons.Edit,
                                                contentDescription = stringResource(R.string.book_detail_categories_edit),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                }
                            }

                            val remoteBinding = if (!isLightweightPreview) animatedLoadState.remoteBinding else null
                            if (remoteBinding != null) {
                                val remoteCheck = animatedLoadState.lastRemoteUpdateCheck
                                val pendingUpdateCount = (remoteCheck?.newChapterCount ?: 0) + (remoteCheck?.updatedChapterCount ?: 0)
                                val hasRemoteUpdate = remoteBinding.hasUnreadRemoteUpdate || pendingUpdateCount > 0
                                val sourceTitle = animatedLoadState.remoteSourceName
                                    ?.takeIf { it.isNotBlank() }
                                    ?: remoteBinding.extensionId
                                val statusRes = remoteBinding.workStatus.labelResOrNull()
                                val cachedChapterCount = animatedLoadState.cachedChapterCount
                                val totalKnownChapters = maxOf(
                                    remoteBinding.latestKnownChapterCount,
                                    animatedLoadState.totalChapters
                                )
                                val subtitleParts = buildList {
                                    statusRes?.let { add(stringResource(it)) }
                                    if (totalKnownChapters > 0) {
                                        add(
                                            pluralStringResource(
                                                R.plurals.discover_remote_cache_progress,
                                                totalKnownChapters,
                                                cachedChapterCount.coerceAtMost(totalKnownChapters),
                                                totalKnownChapters
                                            )
                                        )
                                    }
                                }

                                SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                                    item(key = "remote_source_header") {
                                        ExpressiveSegmentedListItem(
                                            selected = false,
                                            onClick = if (onOpenDiscoverWorkDetail != null) {
                                                {
                                                    onOpenDiscoverWorkDetail(
                                                        remoteBinding.extensionId,
                                                        remoteBinding.remoteWorkId,
                                                        book.title
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                            leadingContent = {
                                                Icon(
                                                    imageVector = AperireIcons.Public,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            content = {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = sourceTitle,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (hasRemoteUpdate) {
                                                            StaticInfoPill(
                                                                text = if (pendingUpdateCount > 0) {
                                                                    stringResource(
                                                                        R.string.discover_remote_updates_found,
                                                                        pendingUpdateCount
                                                                    )
                                                                } else {
                                                                    stringResource(R.string.discover_update_available)
                                                                },
                                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                                            )
                                                        }
                                                    }
                                                    if (subtitleParts.isNotEmpty()) {
                                                        Text(
                                                            text = subtitleParts.joinToString(" · "),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            },
                                            trailingContent = if (onOpenDiscoverWorkDetail != null) {
                                                {
                                                    Icon(
                                                        imageVector = AperireIcons.KeyboardArrowRight,
                                                        contentDescription = stringResource(R.string.discover_remote_source_view),
                                                        tint = MaterialTheme.colorScheme.outline
                                                    )
                                                }
                                            } else {
                                                null
                                            }
                                        )
                                    }

                                    if (onCheckRemoteUpdates != null || onEnqueueRemoteUpdate != null) {
                                        item(key = "remote_source_actions") {
                                            ExpressiveSegmentedListItem(
                                                selected = false,
                                                content = {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 2.dp)
                                                    ) {
                                                        if (onCheckRemoteUpdates != null) {
                                                            FilledTonalButton(
                                                                onClick = onCheckRemoteUpdates,
                                                                enabled = !animatedLoadState.isCheckingRemoteUpdate,
                                                                shape = PillShape,
                                                                modifier = Modifier.weight(1f)
                                                            ) {
                                                                if (animatedLoadState.isCheckingRemoteUpdate) {
                                                                    CircularProgressIndicator(
                                                                        strokeWidth = 2.dp,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                } else {
                                                                    Icon(
                                                                        imageVector = AperireIcons.Sync,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                }
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text(
                                                                    text = stringResource(
                                                                        if (animatedLoadState.isCheckingRemoteUpdate) {
                                                                            R.string.discover_remote_checking_updates
                                                                        } else {
                                                                            R.string.discover_remote_check_updates
                                                                        }
                                                                    ),
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }

                                                        if (onEnqueueRemoteUpdate != null) {
                                                            val updateLabel = when {
                                                                pendingUpdateCount > 0 -> stringResource(
                                                                    R.string.discover_remote_update_now_count,
                                                                    pendingUpdateCount
                                                                )
                                                                hasRemoteUpdate -> stringResource(
                                                                    R.string.discover_remote_update_now
                                                                )
                                                                else -> stringResource(
                                                                    R.string.discover_remote_cache_all
                                                                )
                                                            }
                                                            if (hasRemoteUpdate) {
                                                                Button(
                                                                    onClick = onEnqueueRemoteUpdate,
                                                                    shape = PillShape,
                                                                    modifier = Modifier.weight(1f)
                                                                ) {
                                                                    Icon(
                                                                        imageVector = AperireIcons.Download,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    Text(
                                                                        text = updateLabel,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            } else {
                                                                FilledTonalButton(
                                                                    onClick = onEnqueueRemoteUpdate,
                                                                    shape = PillShape,
                                                                    modifier = Modifier.weight(1f)
                                                                ) {
                                                                    Icon(
                                                                        imageVector = AperireIcons.Download,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    Text(
                                                                        text = updateLabel,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    if (cachedChapterCount > 0 && onClearRemoteCache != null) {
                                        item(key = "remote_clear_cache") {
                                            ExpressiveSegmentedListItem(
                                                selected = false,
                                                onClick = onClearRemoteCache,
                                                leadingContent = {
                                                    Icon(
                                                        imageVector = AperireIcons.Delete,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                content = {
                                                    Text(
                                                        text = stringResource(R.string.discover_remote_clear_cache),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (hasMetadataSection) {
                        item(key = "section_header_metadata") {
                            SectionHeader(
                                title = stringResource(R.string.book_detail_section_metadata),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "metadata_group") {
                            SegmentedGroup(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding)
                            ) {
                                if (descriptionText.isNotBlank()) {
                                    item(key = "desc") {
                                        ExpressiveSegmentedListItem(
                                            selected = false,
                                            onClick = onToggleDescription,
                                            content = {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .animateContentSize()
                                                        .padding(vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = descriptionText,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = if (paneDescExpanded) Int.MAX_VALUE else 4,
                                                        overflow = TextOverflow.Ellipsis,
                                                        lineHeight = 22.sp
                                                    )
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.End,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = stringResource(
                                                                if (paneDescExpanded) R.string.book_detail_collapse_description
                                                                else R.string.book_detail_expand_description
                                                            ),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Icon(
                                                            imageVector = if (paneDescExpanded) {
                                                                AperireIcons.ExpandLess
                                                            } else {
                                                                AperireIcons.ExpandMore
                                                            },
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }

                                items(animatedLoadState.metadataItems, key = { it.labelRes }) { item ->
                                    MetadataRow(
                                        item = item,
                                        onCopyText = onCopyText,
                                        onSearchTag = { tag ->
                                            onSearchByEntity(
                                                BookshelfSearchEntityFilter(
                                                    kind = BookshelfSearchSuggestionKind.Subject,
                                                    value = tag
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (!isLightweightPreview && showIllustrationsSection) {
                        item(key = "section_header_illustrations") {
                            SectionHeader(
                                title = "${stringResource(R.string.book_detail_illustrations)} (${galleryIllustrations.size})",
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "illustrations_gallery") {
                            BookDetailIllustrationStrip(
                                bookId = book.id,
                                illustrations = galleryIllustrations,
                                anchorRegistry = anchorRegistry,
                                onLoadImageBytes = onLoadImageBytes,
                                onOpenIllustration = onOpenIllustration,
                                contentPadding = PaddingValues(horizontal = horizontalPadding)
                            )
                        }
                    }

                    if (!isLightweightPreview && (book.isReadable || animatedLoadState.flatItems.isNotEmpty())) {
                        item(key = "section_header_toc") {
                            SectionHeader(
                                title = "${stringResource(R.string.book_detail_section_toc)} (${animatedLoadState.totalChapters})",
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        if (previewTocItems.isNotEmpty()) {
                            item(key = "toc_group") {
                                SegmentedGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    item(key = "toc_preview") {
                                        val segmentShape = LocalSegmentedShape.current ?: CardShape
                                        Surface(
                                            shape = segmentShape,
                                            color = defaultSegmentedContainerColor(),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            TocPreviewList(
                                                items = previewTocItems,
                                                currentChapterIndex = resumeChapterIndex,
                                                onSelectChapter = onSelectChapter,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                    }

                                    if (hasMoreTocItems) {
                                        item(key = "toc_view_all") {
                                            ExpressiveSegmentedListItem(
                                                selected = false,
                                                onClick = onOpenFullToc,
                                                content = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = pluralStringResource(
                                                                R.plurals.book_detail_toc_view_all,
                                                                animatedLoadState.totalChapters,
                                                                animatedLoadState.totalChapters
                                                            ),
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Icon(
                                                            imageVector = AperireIcons.KeyboardArrowRight,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isLightweightPreview) {
                        item(key = "section_header_history") {
                            SectionHeader(
                                title = stringResource(R.string.book_detail_section_history),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "history_card") {
                            BookDetailReadingHistoryCard(
                                progress = progress,
                                lastReadAt = book.lastReadAt,
                                chapters = animatedLoadState.chapters,
                                historySummary = animatedLoadState.historySummary,
                                onSelectChapter = onSelectChapter,
                                formatRelativeTime = { timestamp -> formatRelativeTime(timestamp) },
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "section_header_bookmarks") {
                            SectionHeader(
                                title = stringResource(R.string.book_detail_bookmarks_header, animatedLoadState.bookmarks.size),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "bookmarks_group") {
                            SegmentedGroup(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding)
                            ) {
                                if (animatedLoadState.bookmarks.isEmpty()) {
                                    item(key = "bookmarks_empty") {
                                        ExpressiveSegmentedListItem(
                                            selected = false,
                                            leadingContent = {
                                                Icon(
                                                    imageVector = AperireIcons.Bookmark,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.outline,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            content = {
                                                Text(
                                                    text = stringResource(R.string.book_detail_bookmarks_empty),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            }
                                        )
                                    }
                                } else {
                                    items(visibleBookmarks, key = { it.id }) { bookmark ->
                                        val chapterTitle = animatedLoadState.chapters
                                            .getOrNull(bookmark.chapterIndex)
                                            ?.title
                                            ?.takeIf(String::isNotBlank)
                                            ?: bookmark.chapterTitle.orEmpty()
                                        ExpressiveSegmentedListItem(
                                            selected = false,
                                            onClick = if (!book.isReadable) null else {
                                                { onSelectChapter(bookmark.chapterIndex) }
                                            },
                                            leadingContent = {
                                                Icon(
                                                    imageVector = AperireIcons.Bookmark,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            content = {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = bookmark.title.ifBlank { chapterTitle },
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (bookmark.snippet.isNotBlank()) {
                                                        Text(
                                                            text = bookmark.snippet,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    val metaSuffix = formatRelativeTime(bookmark.createdAt)
                                                    val metaText = if (chapterTitle.isNotEmpty() && bookmark.title != chapterTitle) {
                                                        "$chapterTitle · $metaSuffix"
                                                    } else {
                                                        metaSuffix
                                                    }
                                                    Text(
                                                        text = metaText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.outline,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            },
                                            trailingContent = {
                                                IconButton(
                                                    onClick = { onDeleteBookmark(bookmark.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = AperireIcons.Delete,
                                                        contentDescription = stringResource(R.string.action_delete),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        )
                                    }

                                    if (animatedLoadState.bookmarks.size > 3) {
                                        item(key = "bookmarks_toggle") {
                                            ExpressiveSegmentedListItem(
                                                selected = false,
                                                onClick = onToggleBookmarks,
                                                content = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = if (paneBookmarksExpanded) {
                                                                stringResource(R.string.book_detail_bookmarks_collapse)
                                                            } else {
                                                                pluralStringResource(
                                                                    R.plurals.book_detail_bookmarks_expand,
                                                                    animatedLoadState.bookmarks.size,
                                                                    animatedLoadState.bookmarks.size
                                                                )
                                                            },
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Icon(
                                                            imageVector = if (paneBookmarksExpanded) {
                                                                AperireIcons.ExpandLess
                                                            } else {
                                                                AperireIcons.ExpandMore
                                                            },
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "section_header_file") {
                            SectionHeader(
                                title = stringResource(R.string.book_detail_section_file),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        if (animatedLoadState.fileItems.isNotEmpty()) {
                            item(key = "file_group") {
                                SegmentedGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    items(animatedLoadState.fileItems, key = { it.labelRes }) { item ->
                                        val labelText = stringResource(item.labelRes)
                                        val displayText = when {
                                            item.valuePluralRes != null -> pluralStringResource(
                                                item.valuePluralRes,
                                                item.pluralQuantity,
                                                *item.valueArgs.toTypedArray()
                                            )
                                            item.valueRes != null -> stringResource(
                                                item.valueRes,
                                                *item.valueArgs.toTypedArray()
                                            )
                                            else -> item.displayValue
                                        }
                                        val copyValue = if (item.valuePluralRes != null || item.valueRes != null) {
                                            displayText
                                        } else {
                                            item.value
                                        }
                                        ExpressiveSegmentedListItem(
                                            selected = false,
                                            onLongClick = { onCopyText(labelText, copyValue) },
                                            leadingContent = {
                                                Text(
                                                    text = labelText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.width(96.dp)
                                                )
                                            },
                                            content = {
                                                Text(
                                                    text = displayText,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (showParseDiagnostics) {
                            val diagnosticRows = buildBookParseDiagnosticRows(
                                book = animatedLoadState.book,
                                chapterCount = animatedLoadState.totalChapters,
                                tocNodeCount = animatedLoadState.tocTree.size,
                                hasCoverChapter = animatedLoadState.isFirstChapterCover,
                                firstChapterPath = animatedLoadState.chapters.firstOrNull()?.primaryResourcePath,
                            )
                            item(key = "section_header_parse_diagnostics") {
                                SectionHeader(
                                    title = stringResource(R.string.book_detail_section_parse_diagnostics),
                                    modifier = Modifier.padding(horizontal = horizontalPadding)
                                )
                            }
                            item(key = "parse_diagnostics_group") {
                                SegmentedGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    items(diagnosticRows, key = { it.labelRes }) { row ->
                                        val labelText = stringResource(row.labelRes)
                                        ExpressiveSegmentedListItem(
                                            selected = false,
                                            onLongClick = { onCopyText(labelText, row.value) },
                                            leadingContent = {
                                                Text(
                                                    text = labelText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.width(96.dp)
                                                )
                                            },
                                            content = {
                                                Text(
                                                    text = row.value,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun BookDetailIllustrationStrip(
    bookId: Long,
    illustrations: List<BookIllustration>,
    anchorRegistry: BookImageAnchorRegistry,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onOpenIllustration: (BookIllustration) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val thumbnailCache = remember(bookId) {
        LruCache<String, ImageBitmap>(BookDetailDefaults.IllustrationThumbCacheSize)
    }

    DisposableEffect(bookId, thumbnailCache) {
        onDispose {
            thumbnailCache.evictAll()
        }
    }

    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(
            items = illustrations,
            key = { "${it.chapterIndex}_${it.blockIndex}_${ReaderPathMath.normalizePath(it.path)}" }
        ) { illustration ->
            BookDetailIllustrationCard(
                bookId = bookId,
                illustration = illustration,
                anchorRegistry = anchorRegistry,
                thumbnailCache = thumbnailCache,
                onLoadImageBytes = onLoadImageBytes,
                onClick = { onOpenIllustration(illustration) }
            )
        }
    }
}

@Composable
private fun BookDetailIllustrationCard(
    bookId: Long,
    illustration: BookIllustration,
    anchorRegistry: BookImageAnchorRegistry,
    thumbnailCache: LruCache<String, ImageBitmap>,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onClick: () -> Unit
) {
    val density = LocalDensity.current
    val normalizedPath = remember(illustration.path) {
        ReaderPathMath.normalizePath(illustration.path)
    }
    val anchorKey = remember(bookId, illustration.chapterIndex, illustration.blockIndex, normalizedPath) {
        bookIllustrationAnchorKey(bookId, illustration.chapterIndex, illustration.blockIndex, normalizedPath)
    }
    val targetHeightPx = remember(density) {
        with(density) { BookDetailDefaults.IllustrationStripHeight.toPx() }
            .roundToInt()
            .coerceAtLeast(1)
    }
    val targetWidthPx = remember(targetHeightPx, illustration.width, illustration.height) {
        val ratio = if (illustration.width > 0 && illustration.height > 0) {
            (illustration.width.toFloat() / illustration.height.toFloat()).coerceIn(
                BookDetailDefaults.IllustrationMinAspectRatio,
                BookDetailDefaults.IllustrationMaxAspectRatio
            )
        } else {
            BookDetailDefaults.IllustrationMaxAspectRatio
        }
        (targetHeightPx * ratio).roundToInt().coerceAtLeast(1)
    }
    val cacheKey = "${anchorKey}_${targetWidthPx}x${targetHeightPx}"
    val thumbnailBitmap by produceState<ImageBitmap?>(
        initialValue = thumbnailCache[cacheKey],
        key1 = cacheKey,
        key2 = onLoadImageBytes
    ) {
        if (value != null || onLoadImageBytes == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = onLoadImageBytes(normalizedPath) ?: return@withContext null
            decodeBookThumbnailBitmap(
                bytes = bytes,
                reqWidth = targetWidthPx,
                reqHeight = targetHeightPx,
                scaleMode = BitmapScaleMode.FILL,
                sharpenOnDownscale = true
            )?.also { decoded ->
                thumbnailCache.put(cacheKey, decoded)
            }
        }
    }

    val latestThumbnail by rememberUpdatedState(thumbnailBitmap)
    var cardCoords by remember(anchorKey) { mutableStateOf<LayoutCoordinates?>(null) }

    DisposableEffect(anchorRegistry, anchorKey) {
        onDispose {
            anchorRegistry.unregister(anchorKey, cardCoords)
        }
    }

    val aspectRatio = remember(illustration.width, illustration.height, thumbnailBitmap) {
        val rawRatio = when {
            illustration.width > 0 && illustration.height > 0 ->
                illustration.width.toFloat() / illustration.height.toFloat()
            thumbnailBitmap != null && thumbnailBitmap!!.height > 0 ->
                thumbnailBitmap!!.width.toFloat() / thumbnailBitmap!!.height.toFloat()
            else -> BUNKOBON_ASPECT_RATIO
        }
        rawRatio.coerceIn(
            BookDetailDefaults.IllustrationMinAspectRatio,
            BookDetailDefaults.IllustrationMaxAspectRatio
        )
    }

    val cardShape = ExpressiveShapes.medium
    Box(
        modifier = Modifier
            .height(BookDetailDefaults.IllustrationStripHeight)
            .aspectRatio(aspectRatio)
            .onGloballyPositioned { coords ->
                cardCoords = coords
                anchorRegistry.register(
                    key = anchorKey,
                    coordinates = coords,
                    shape = cardShape,
                    placeholderProvider = { latestThumbnail }
                )
            }
            .graphicsLayer {
                alpha = if (anchorRegistry.activeHiddenKey == anchorKey) 0f else 1f
            }
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                shape = cardShape
            )
            .clickable(onClick = onClick)
    ) {
        val bitmap = thumbnailBitmap
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = illustration.alt?.takeIf { it.isNotBlank() } ?: illustration.chapterTitle,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BookDetailTocSheet(
    visible: Boolean,
    tocTree: List<TocNode>,
    flatItems: List<FlatTocItem>,
    totalChapters: Int,
    currentChapterIndex: Int,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AperireInWindowModalSheet(
        visible = visible,
        heightFraction = BookDetailDefaults.TocSheetHeightFraction,
        sideSheetEdge = AdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.NavigationSideSheetWidth,
        onDismiss = onDismiss
    ) {
        val tocNavigationState = rememberTocNavigationState(
            flatItems = flatItems,
            topNodes = tocTree,
            currentChapterIndex = currentChapterIndex
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.book_detail_section_toc),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = pluralStringResource(R.plurals.book_total_chapters, totalChapters, totalChapters),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (tocNavigationState.showTopRail) {
                TopNodeRail(
                    navigationState = tocNavigationState,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            TocPane(
                flatItems = flatItems,
                currentChapterIndex = currentChapterIndex,
                onSelectChapter = onSelectChapter,
                navigationState = tocNavigationState,
                showLocateFab = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }
    }
}

private fun selectTocPreviewItems(
    flatItems: List<FlatTocItem>,
    currentChapterIndex: Int,
    limit: Int
): List<FlatTocItem> {
    if (flatItems.size <= limit) return flatItems
    val currentPos = flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
    val start = if (currentPos <= 1) {
        0
    } else {
        (currentPos - 1).coerceIn(0, flatItems.size - limit)
    }
    return flatItems.subList(start, start + limit)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailHeroSection(
    book: Book,
    seriesBooks: List<Book>,
    pagerState: PagerState,
    canSwipeHero: Boolean,
    showReadCtaSlot: Boolean,
    isScrubbingSeries: Boolean,
    onScrubbingSeriesChange: (Boolean) -> Unit,
    onScrubToExactPage: (Float) -> Unit,
    onFinishScrub: (Int) -> Unit,
    onStepToIndex: (Int) -> Unit,
    collapseOffset: () -> Float,
    collapseProgress: () -> Float,
    statusBarTop: Dp,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchByEntityLabel = stringResource(R.string.book_detail_search_by_entity)
    val isMultiVolumeSeries = seriesBooks.size >= 2
    val heroSwipeFlingBehavior = rememberBookDetailCarouselFlingBehavior(pagerState)
    val reverseSwipeDirection = ScrollableDefaults.reverseDirection(
        layoutDirection = LocalLayoutDirection.current,
        orientation = Orientation.Horizontal,
        reverseScrolling = false
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isMultiVolumeSeries) {
                    Modifier.scrollable(
                        state = pagerState,
                        orientation = Orientation.Horizontal,
                        enabled = canSwipeHero,
                        reverseDirection = reverseSwipeDirection,
                        flingBehavior = heroSwipeFlingBehavior
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                val offset = collapseOffset()
                val progress = collapseProgress()
                translationY = -offset * 0.30f
                alpha = 1f - (progress / 0.48f).coerceIn(0f, 1f)
            }
            .padding(
                start = BookDetailDefaults.HeroHorizontalPadding,
                end = BookDetailDefaults.HeroHorizontalPadding,
                top = statusBarTop + BookDetailDefaults.HeroTopPadding,
                bottom = BookDetailDefaults.HeroBottomPadding
            )
    ) {
        // 占位尺寸与顶层独立飞行的 BookCover 起始尺寸严格对齐
        Spacer(
            modifier = Modifier
                .width(BookDetailDefaults.HeroCoverWidth)
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
        )

        if (isMultiVolumeSeries) {
            // 视觉间距收紧至 32dp，但通过叠层保持指示器完整 40dp 触摸热区（向下延伸覆盖标题顶部非交互留白）
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxWidth()
            ) {
                BookDetailHeroMetaContent(
                    targetBook = book,
                    searchByEntityLabel = searchByEntityLabel,
                    onSearchByEntity = onSearchByEntity,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = BookDetailDefaults.HeroIndicatorSlotHeight)
                        .animateContentSize(animationSpec = MotionTokens.smoothPlacement())
                        .pagerCoupledSlideFade(
                            pagerState = pagerState,
                            enabled = true,
                            maxShiftDp = 40.dp
                        )
                )
                BookDetailCarouselIndicator(
                    carouselBooks = seriesBooks,
                    pagerState = pagerState,
                    isScrubbing = isScrubbingSeries,
                    onScrubbingChange = onScrubbingSeriesChange,
                    onScrubToExactPage = onScrubToExactPage,
                    onFinishScrub = onFinishScrub,
                    onStepToIndex = onStepToIndex,
                    visualCenterOffsetY = BookDetailDefaults.HeroIndicatorVisualCenterOffsetY
                )
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
            BookDetailHeroMetaContent(
                targetBook = book,
                searchByEntityLabel = searchByEntityLabel,
                onSearchByEntity = onSearchByEntity,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showReadCtaSlot) {
            Spacer(modifier = Modifier.height(BookDetailDefaults.HeroCtaTopSpacing))
            // 占位尺寸与顶层独立飞行的继续阅读按钮起始尺寸严格对齐
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BookDetailDefaults.ReadCtaHeight)
            )
        }
    }
}

/**
 * 将内容位移与透明度直接耦合到 [PagerState.currentPageOffsetFraction]（纯 Draw 阶段执行）：
 * 离开当前卷时随封面同向淡出微移，过中线 alpha=0 处无痕换卷后再从对侧滑入，
 * 避免 `AnimatedContent` 叠层重建子树导致快拖掉帧或生硬闪现。
 */
private fun Modifier.pagerCoupledSlideFade(
    pagerState: PagerState,
    enabled: Boolean,
    maxShiftDp: Dp
): Modifier = if (!enabled) {
    this
} else {
    this.graphicsLayer {
        val offset = pagerState.currentPageOffsetFraction
        val normalized = (abs(offset) / 0.45f).coerceIn(0f, 1f)
        alpha = 1f - normalized * normalized
        translationX = -offset * maxShiftDp.toPx()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailHeroMetaContent(
    targetBook: Book,
    searchByEntityLabel: String,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = targetBook.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(0.92f)
        )

        if (!targetBook.subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = targetBook.subtitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!targetBook.originalTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = targetBook.originalTitle,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.outline
            )
        }

        val author = targetBook.author?.trim()?.takeIf { it.isNotEmpty() }
        val illustrator = targetBook.illustrator?.trim()?.takeIf { it.isNotEmpty() }
        val illustratorNames = remember(illustrator) { parseBookSubjects(illustrator) }
        val translator = targetBook.translator?.trim()?.takeIf { it.isNotEmpty() }

        if (author != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = author,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(PillShape)
                    .clickable(onClickLabel = searchByEntityLabel) {
                        onSearchByEntity(
                            BookshelfSearchEntityFilter(
                                kind = BookshelfSearchSuggestionKind.Author,
                                value = author
                            )
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }

        if (illustrator != null || translator != null) {
            Spacer(modifier = Modifier.height(if (author != null) 2.dp else 6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(0.92f)
            ) {
                if (illustratorNames.size > 1) {
                    illustratorNames.forEach { artist ->
                        HeroSecondaryCredit(
                            roleLabel = stringResource(R.string.book_detail_illustrator),
                            names = artist,
                            onClickLabel = searchByEntityLabel,
                            onClick = {
                                onSearchByEntity(
                                    BookshelfSearchEntityFilter(
                                        kind = BookshelfSearchSuggestionKind.Illustrator,
                                        value = artist
                                    )
                                )
                            }
                        )
                    }
                } else if (illustrator != null) {
                    HeroSecondaryCredit(
                        roleLabel = stringResource(R.string.book_detail_illustrator),
                        names = illustrator,
                        onClickLabel = searchByEntityLabel,
                        onClick = {
                            onSearchByEntity(
                                BookshelfSearchEntityFilter(
                                    kind = BookshelfSearchSuggestionKind.Illustrator,
                                    value = illustrator
                                )
                            )
                        }
                    )
                }
                if (translator != null) {
                    HeroSecondaryCredit(
                        roleLabel = stringResource(R.string.book_detail_translator),
                        names = translator
                    )
                }
            }
        }

        val seriesName = targetBook.series?.trim()?.takeIf { it.isNotEmpty() }
        val seriesLabel = rememberBookSeriesLabel(targetBook)
        if (seriesLabel != null && seriesName != null) {
            Spacer(modifier = Modifier.height(10.dp))
            StaticInfoPill(
                text = seriesLabel,
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClickLabel = searchByEntityLabel,
                onClick = {
                    onSearchByEntity(
                        BookshelfSearchEntityFilter(
                            kind = BookshelfSearchSuggestionKind.Series,
                            value = seriesName
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun HeroSecondaryCredit(
    roleLabel: String,
    names: String,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    val labelStyle = SpanStyle(
        color = MaterialTheme.colorScheme.outline,
        fontSize = MaterialTheme.typography.labelSmall.fontSize,
        fontWeight = FontWeight.Normal
    )
    val nameStyle = SpanStyle(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = MaterialTheme.typography.bodySmall.fontSize
    )
    val text = remember(roleLabel, names, labelStyle, nameStyle) {
        buildAnnotatedString {
            withStyle(labelStyle) {
                append(roleLabel)
            }
            append(' ')
            withStyle(nameStyle) {
                append(names)
            }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(PillShape)
                        .clickable(onClickLabel = onClickLabel, onClick = onClick)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                } else {
                    Modifier.padding(vertical = 2.dp)
                }
            )
    )
}

@Composable
private fun StaticInfoPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.then(
            if (onClick != null) {
                Modifier
                    .clip(PillShape)
                    .clickable(onClickLabel = onClickLabel, onClick = onClick)
            } else {
                Modifier
            }
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun rememberLinkifiedText(
    text: String,
    linkColor: Color = MaterialTheme.colorScheme.primary
): AnnotatedString {
    return remember(text, linkColor) {
        val hasPotentialUrl = text.contains("http://", ignoreCase = true) ||
                text.contains("https://", ignoreCase = true) ||
                text.contains("ftp://", ignoreCase = true) ||
                text.contains("www.", ignoreCase = true)
        val hasPotentialEmail = text.contains('@')

        if (!hasPotentialUrl && !hasPotentialEmail) {
            return@remember AnnotatedString(text)
        }

        val linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor))
        buildAnnotatedString {
            append(text)

            val urlMatcher = Patterns.WEB_URL.matcher(text)
            while (urlMatcher.find()) {
                val rawUrl = urlMatcher.group()
                val normalizedUrl = if (rawUrl.startsWith("http://", ignoreCase = true) ||
                    rawUrl.startsWith("https://", ignoreCase = true) ||
                    rawUrl.startsWith("ftp://", ignoreCase = true)
                ) {
                    rawUrl
                } else {
                    "https://$rawUrl"
                }
                addLink(
                    url = LinkAnnotation.Url(url = normalizedUrl, styles = linkStyles),
                    start = urlMatcher.start(),
                    end = urlMatcher.end()
                )
            }

            val emailMatcher = Patterns.EMAIL_ADDRESS.matcher(text)
            while (emailMatcher.find()) {
                val email = emailMatcher.group()
                addLink(
                    url = LinkAnnotation.Url(url = "mailto:$email", styles = linkStyles),
                    start = emailMatcher.start(),
                    end = emailMatcher.end()
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataRow(
    item: BookDetailMetadataItem,
    onCopyText: (label: String, text: String) -> Unit,
    onSearchTag: (String) -> Unit
) {
    val labelText = stringResource(item.labelRes)
    val searchByEntityLabel = stringResource(R.string.book_detail_search_by_entity)

    when (item) {
        is BookDetailMetadataItem.Tags -> {
            ExpressiveSegmentedListItem(
                selected = false,
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        item.tags.forEach { tag ->
                            StaticInfoPill(
                                text = tag,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClickLabel = searchByEntityLabel,
                                onClick = { onSearchTag(tag) }
                            )
                        }
                    }
                }
            )
        }
        is BookDetailMetadataItem.Text -> {
            val annotatedText = rememberLinkifiedText(
                text = item.value,
                linkColor = MaterialTheme.colorScheme.primary
            )

            ExpressiveSegmentedListItem(
                selected = false,
                onLongClick = { onCopyText(labelText, item.value) },
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    Text(
                        text = annotatedText,
                        style = if (item.isSecondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (item.isSecondary) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
                    )
                }
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.book_detail_copied), Toast.LENGTH_SHORT).show()
    }
}

private class CreateBookDocumentContract : ActivityResultContract<BookExportSpec, Uri?>() {
    override fun createIntent(context: Context, input: BookExportSpec): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.fileName)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

private fun sharePreparedBookFile(
    context: Context,
    prepared: PreparedShareBook,
    chooserTitle: String
) {
    val contentUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        prepared.file
    )
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = prepared.mimeType
        putExtra(Intent.EXTRA_STREAM, contentUri)
        putExtra(Intent.EXTRA_SUBJECT, prepared.fileName)
        clipData = ClipData.newRawUri(prepared.fileName, contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    context.startActivity(chooser)
}

@Composable
private fun BookDetailMoreDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    isFinished: Boolean,
    isReparsing: Boolean,
    onCopyTitle: () -> Unit,
    onMarkComplete: (() -> Unit)? = null,
    onResetProgress: (() -> Unit)? = null,
    onReparseBook: (() -> Unit)? = null,
    onExportBook: (() -> Unit)? = null,
    onShareBook: (() -> Unit)? = null,
    onUploadToCloud: (() -> Unit)? = null,
    onReleaseLocalFile: (() -> Unit)? = null,
    onRequestRemove: (() -> Unit)? = null,
    onRequestPurge: (() -> Unit)? = null
) {
    val hasProgressSection = onMarkComplete != null || onResetProgress != null
    val hasDestructiveFooter = onReleaseLocalFile != null || onRequestRemove != null || onRequestPurge != null
    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        alignment = PopoverAlignment.End,
        width = 220.dp,
        maxHeight = 420.dp,
        footer = if (hasDestructiveFooter) {
            {
                if (onReleaseLocalFile != null) {
                    AperireMenuItem(
                        text = stringResource(R.string.book_detail_action_release_local_file),
                        variant = AperireMenuItemVariant.Destructive,
                        leadingIcon = {
                            Icon(
                                imageVector = AperireIcons.Delete,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onDismissRequest()
                            onReleaseLocalFile()
                        }
                    )
                }
                if (onRequestRemove != null) {
                    AperireMenuItem(
                        text = stringResource(R.string.book_detail_remove_from_shelf),
                        variant = AperireMenuItemVariant.Destructive,
                        leadingIcon = {
                            Icon(
                                imageVector = AperireIcons.Delete,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onDismissRequest()
                            onRequestRemove()
                        }
                    )
                }
                if (onRequestPurge != null) {
                    AperireMenuItem(
                        text = stringResource(R.string.book_purge_record_action),
                        variant = AperireMenuItemVariant.Destructive,
                        leadingIcon = {
                            Icon(
                                imageVector = AperireIcons.Delete,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            onDismissRequest()
                            onRequestPurge()
                        }
                    )
                }
            }
        } else {
            null
        }
    ) {
        if (onUploadToCloud != null) {
            AperireMenuItem(
                text = stringResource(R.string.book_detail_upload_to_cloud),
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.CloudUpload,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onUploadToCloud()
                }
            )
        }
        AperireMenuItem(
            text = stringResource(R.string.book_detail_copy_title),
            leadingIcon = {
                Icon(
                    imageVector = AperireIcons.ContentCopy,
                    contentDescription = null
                )
            },
            onClick = {
                onDismissRequest()
                onCopyTitle()
            }
        )
        if (onExportBook != null) {
            AperireMenuItem(
                text = stringResource(R.string.book_detail_export_file),
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.SaveAlt,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onExportBook()
                }
            )
        }
        if (onShareBook != null) {
            AperireMenuItem(
                text = stringResource(R.string.book_detail_share_file),
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.Share,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onShareBook()
                }
            )
        }
        if (onReparseBook != null) {
            AperireMenuItem(
                text = stringResource(R.string.book_detail_reparse_book),
                enabled = !isReparsing,
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.Refresh,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onReparseBook()
                }
            )
        }
        if (hasProgressSection) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
        if (onMarkComplete != null) {
            AperireMenuItem(
                text = stringResource(R.string.book_detail_mark_finished),
                enabled = !isFinished,
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.CheckCircleOutline,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onMarkComplete()
                }
            )
        }
        if (onResetProgress != null) {
            AperireMenuItem(
                text = stringResource(R.string.book_detail_reset_progress),
                leadingIcon = {
                    Icon(
                        imageVector = AperireIcons.Restore,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onResetProgress()
                }
            )
        }
    }
}

@Composable
private fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> stringResource(R.string.time_just_now)
        diff < 3600_000 -> {
            val minutes = (diff / 60_000).toInt()
            pluralStringResource(R.plurals.time_minutes_ago, minutes, minutes)
        }
        diff < 86400_000 -> {
            val hours = (diff / 3600_000).toInt()
            pluralStringResource(R.plurals.time_hours_ago, hours, hours)
        }
        diff < 86400_000 * 2 -> stringResource(R.string.time_yesterday)
        else -> formatDateOnly(timestamp)
    }
}

@Composable
private fun BookDetailRemoveDialog(
    book: Book,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val coverWidth = 44.dp
    val coverTargetSizePx = remember(density) {
        resolveCoverTargetSizePx(coverWidth, density)
    }
    val metaLine = remember(book.author, book.format) {
        buildList {
            book.author?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            book.format.trim().takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)?.let(::add)
        }.joinToString(" · ")
    }

    AperireDialog(
        title = stringResource(R.string.book_detail_remove_confirm_title),
        icon = AperireIcons.Delete,
        isDestructive = true,
        onDismissRequest = onDismiss,
        confirmButton = {
            AperireDialogConfirmButton(
                text = stringResource(R.string.book_detail_remove_action),
                isDestructive = true,
                onClick = onConfirm
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = ExpressiveShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    BookCover(
                        book = book,
                        skeuomorphic = false,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        ),
                        targetSizePx = coverTargetSizePx,
                        modifier = Modifier
                            .width(coverWidth)
                            .clip(FlatBookShape)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (metaLine.isNotEmpty()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
                Text(
                    text = stringResource(R.string.book_detail_remove_confirm_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

private data class BookParseDiagnosticRow(
    @get:StringRes val labelRes: Int,
    val value: String,
)

private fun buildBookParseDiagnosticRows(
    book: Book,
    chapterCount: Int,
    tocNodeCount: Int,
    hasCoverChapter: Boolean,
    firstChapterPath: String?,
): List<BookParseDiagnosticRow> {
    val resolvedAuto = book.resolveWritingLayout(WritingMode.Auto)
    val declaredWriting = buildString {
        append("wm=")
        append(book.primaryWritingMode?.ifBlank { "-" } ?: "-")
        append(", ppd=")
        append(book.pageProgressionDirection?.ifBlank { "-" } ?: "-")
        append(" -> ")
        append(resolvedAuto.writingDirection.name)
        append('/')
        append(resolvedAuto.progression.name)
    }
    val chapterSummary = buildString {
        append("chapters=$chapterCount, toc=$tocNodeCount, coverCh=$hasCoverChapter")
        append(", illus=${book.illustrations.size}")
        if (!firstChapterPath.isNullOrBlank()) {
            append(" · ch0=$firstChapterPath")
        }
    }
    val coverProbeSummary = buildString {
        append(book.coverProbeState.name)
        if (!book.coverPath.isNullOrBlank()) {
            append(" · ")
            append(book.coverPath)
        }
    }
    return listOf(
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_identity,
            value = "#${book.id} · ${book.bookUuid.ifBlank { "-" }}",
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_hash,
            value = book.fileHash?.ifBlank { "-" } ?: "-",
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_writing,
            value = declaredWriting,
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_chapters,
            value = chapterSummary,
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_cover_probe,
            value = coverProbeSummary,
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_sandbox_uri,
            value = book.fileUri.ifBlank { "-" },
        ),
    )
}

private fun resolveDocumentDisplayName(context: Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
    return queried?.takeIf(String::isNotBlank)
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
        ?: "book.epub"
}

@Preview(showBackground = true)
@Composable
private fun BookDetailRemoveDialogPreview() {
    MaterialTheme {
        BookDetailRemoveDialog(
            book = Book(
                id = 1L,
                title = "银河铁道之夜",
                author = "宫泽贤治",
                totalChapters = 12,
                source = com.dollchestra.aperire.domain.book.BookSource(
                    bookId = 1L,
                    localFileUri = "content://preview/book.epub",
                    fileSize = 1024L * 1024L,
                    format = "epub",
                    charset = "UTF-8"
                )
            ),
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview(
    name = "Phone Portrait",
    device = "spec:width=411dp,height=915dp,dpi=420",
    showBackground = true
)
@Composable
private fun BookDetailContentPreview() {
    MaterialTheme {
        BookDetailContent(
            uiState = BookDetailUiState(
                loadState = BookDetailLoadState.Ready(
                    book = Book(
                        id = 1L,
                        title = "浮生六记",
                        author = "沈复",
                        description = "清代沈复自传体散文名作，记闺房之乐、闲情记趣、坎坷记愁与浪游记快。",
                        totalChapters = 3,
                        source = com.dollchestra.aperire.domain.book.BookSource(
                            bookId = 1L,
                            localFileUri = "content://preview/book.epub",
                            fileSize = 1024L * 1024L,
                            format = "epub",
                            charset = "UTF-8"
                        )
                    )
                )
            ),
            onAction = {}
        )
    }
}

@Preview(
    name = "Tablet Landscape",
    device = "spec:width=1280dp,height=800dp,dpi=320",
    showBackground = true
)
@Composable
private fun BookDetailTabletLandscapePreview() {
    BookDetailContentPreview()
}

@Preview(
    name = "Tablet Compact Height Overflow",
    device = "spec:width=960dp,height=480dp,dpi=320",
    showBackground = true
)
@Composable
private fun BookDetailCompactHeightTwoPanePreview() {
    MaterialTheme {
        BookDetailContent(
            uiState = BookDetailUiState(
                loadState = BookDetailLoadState.Ready(
                    book = Book(
                        id = 2L,
                        title = "银河铁道之夜与春与修罗全集典藏版（附手稿校勘与导读长卷）",
                        subtitle = "宫泽贤治幻想文学经典合集",
                        originalTitle = "銀河鉄道の夜・春と修羅",
                        author = "宫泽贤治",
                        translator = "周作人",
                        series = "日本近代文学文库",
                        seriesPosition = 1f,
                        description = "收录宫泽贤治代表童话与心象素描诗集，呈现清澄而深邃的星空叙事。",
                        totalChapters = 12,
                        source = com.dollchestra.aperire.domain.book.BookSource(
                            bookId = 2L,
                            localFileUri = "content://preview/book2.epub",
                            fileSize = 2048L * 1024L,
                            format = "epub",
                            charset = "UTF-8"
                        )
                    )
                )
            ),
            onAction = {}
        )
    }
}
