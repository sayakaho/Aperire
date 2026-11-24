package com.dollchestra.aperire.ui.reader.chrome

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.collection.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.ui.designsystem.icons.MyLocationIcon
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

// region 1. 入口与对外契约

const val READER_COVER_VIRTUAL_URL = "aperire://cover"

private const val VIEWER_BACKDROP_MAX_ALPHA = 0.95f
private const val VIEWER_BACKDROP_DISMISS_FACTOR = 0.75f
private const val VIEWER_BACKDROP_SCALE_FACTOR = 0.14f
private val ViewerHudBackground = Color.Black.copy(alpha = 0.55f)
private val ViewerAltTagBackground = Color.Black.copy(alpha = 0.60f)
private val ViewerThumbnailBorderColor = Color.White.copy(alpha = 0.25f)
private val ViewerPageCounterTextColor = Color.White.copy(alpha = 0.90f)
private val ViewerContentColor = Color.White

@Serializable
data class ReaderImagePreview(
    val url: String,
    val alt: String? = null,
    val width: Int = 0,
    val height: Int = 0
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderImageViewer(
    preview: ReaderImagePreview?,
    bookId: Long = 0L,
    book: Book? = null,
    isFirstChapterCover: Boolean = false,
    illustrations: List<BookIllustration> = emptyList(),
    currentChapterIndex: Int = 0,
    currentChapterTitle: String = "",
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onJumpToLocation: ((chapterIndex: Int, blockIndex: Int, imagePath: String) -> Unit)? = null,
    onSearchRemoteCovers: (suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>)? = null,
    onLoadRemotePreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)? = null,
    onApplyCoverFromUri: (suspend (Uri) -> Result<Book>)? = null,
    onApplyCoverFromBytes: (suspend (ByteArray) -> Result<Book>)? = null,
    onApplyCoverFromRemoteCandidate: (suspend (RemoteCoverCandidate) -> Result<Book>)? = null,
    onRestoreOriginalCover: (suspend () -> Result<Book>)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewerState: GalleryViewerState = rememberGalleryViewerState()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thumbnailCache = remember(bookId) { LruCache<String, ImageBitmap>(64) }
    val coverLabel = stringResource(R.string.reader_cover_label)

    var showCoverCustomizer by remember(preview != null) { mutableStateOf(false) }
    var isApplyingCover by remember(preview != null) { mutableStateOf(false) }
    var applyingCandidateId by remember(preview != null) { mutableStateOf<String?>(null) }

    val localCoverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || onApplyCoverFromUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isApplyingCover = true
            applyingCandidateId = null
            val result = onApplyCoverFromUri(uri)
            isApplyingCover = false
            if (result.isSuccess) {
                showCoverCustomizer = false
                Toast.makeText(context, context.getString(R.string.reader_cover_updated), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, context.getString(R.string.reader_cover_update_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    DisposableEffect(bookId, thumbnailCache) {
        onDispose {
            thumbnailCache.evictAll()
        }
    }

    LaunchedEffect(preview == null) {
        if (preview == null) {
            thumbnailCache.evictAll()
            showCoverCustomizer = false
            isApplyingCover = false
            applyingCandidateId = null
        }
    }

    val activeCoverPath = book?.coverPath
    val (galleryItems, initialIndex) = remember(
        preview,
        bookId,
        activeCoverPath,
        isFirstChapterCover,
        coverLabel,
        illustrations,
        currentChapterIndex,
        currentChapterTitle
    ) {
        if (preview == null) {
            emptyList<GalleryImageItem>() to 0
        } else {
            resolveGalleryItems(
                preview = preview,
                bookId = bookId,
                illustrations = illustrations,
                currentChapterIndex = currentChapterIndex,
                currentChapterTitle = currentChapterTitle,
                coverPath = activeCoverPath,
                coverLabel = coverLabel,
                isFirstChapterCover = isFirstChapterCover
            )
        }
    }

    val handleDismiss = {
        viewerState.resetAll()
        onDismiss()
    }

    AnimatedVisibility(
        visible = preview != null && galleryItems.isNotEmpty(),
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(150)),
        modifier = modifier
    ) {
        var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
        var predictiveSwipeEdge by remember { mutableIntStateOf(0) }

        PredictiveBackHandler(enabled = preview != null) { progress ->
            var dismissed = false
            try {
                progress.collect { backEvent ->
                    predictiveBackProgress = backEvent.progress
                    predictiveSwipeEdge = backEvent.swipeEdge
                }
                dismissed = true
                handleDismiss()
            } finally {
                if (!dismissed) {
                    predictiveBackProgress = 0f
                }
            }
        }

        val pagerState = rememberPagerState(
            initialPage = initialIndex.coerceIn(0, (galleryItems.size - 1).coerceAtLeast(0)),
            pageCount = { galleryItems.size }
        )
        val thumbnailListState = rememberLazyListState()

        var showHud by remember(preview?.url) { mutableStateOf(true) }
        var hasAlignedFullGallery by remember(preview?.url) { mutableStateOf(false) }
        val dismissDragY = remember { Animatable(0f) }

        LaunchedEffect(preview?.url, galleryItems.size, initialIndex) {
            viewerState.resetAll()
            dismissDragY.snapTo(0f)
            predictiveBackProgress = 0f
            if (preview != null && galleryItems.isNotEmpty()) {
                val isFullList = galleryItems.size > 1
                if (!hasAlignedFullGallery || isFullList) {
                    val targetPage = initialIndex.coerceIn(0, galleryItems.size - 1)
                    val targetItem = galleryItems.getOrNull(targetPage)
                    if (pagerState.currentPage != targetPage) {
                        pagerState.scrollToPage(targetPage)
                    }
                    if (targetItem != null) {
                        viewerState.selectPage(targetPage, targetItem.key)
                    }
                    if (isFullList) {
                        hasAlignedFullGallery = true
                    }
                }
            }
        }

        LaunchedEffect(pagerState.currentPage, galleryItems.size) {
            val currentItem = galleryItems.getOrNull(pagerState.currentPage)
            if (currentItem != null) {
                viewerState.selectPage(pagerState.currentPage, currentItem.key)
            }
            if (galleryItems.size > 1) {
                val targetIndex = (pagerState.currentPage - 2).coerceAtLeast(0)
                thumbnailListState.animateScrollToItem(targetIndex)
            }
        }

        val dismissThresholdPx = with(density) { 110.dp.toPx() }
        val pullProgress = (dismissDragY.value / dismissThresholdPx).coerceIn(0f, 1f)
        val combinedDismissProgress = maxOf(pullProgress, predictiveBackProgress)
        val backdropAlpha = (1f - combinedDismissProgress * VIEWER_BACKDROP_DISMISS_FACTOR).coerceIn(0f, 1f)
        val currentItem = galleryItems.getOrNull(pagerState.currentPage)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha * VIEWER_BACKDROP_MAX_ALPHA))
                .pointerInput(preview?.url) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var isDraggingDismiss = false

                        do {
                            val event = awaitPointerEvent()
                            val count = event.changes.size
                            if (count > 1 || viewerState.isCurrentPageZoomed || pagerState.isScrollInProgress) {
                                if (isDraggingDismiss) {
                                    isDraggingDismiss = false
                                    scope.launch {
                                        dismissDragY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                    }
                                }
                                break
                            }

                            val change = event.changes.firstOrNull() ?: break
                            val deltaX = change.position.x - change.previousPosition.x
                            val deltaY = change.position.y - change.previousPosition.y

                            if (!isDraggingDismiss) {
                                if (kotlin.math.abs(deltaX) > kotlin.math.abs(deltaY) && kotlin.math.abs(deltaX) > 6f) {
                                    break
                                }
                                if (deltaY > 10f && dismissDragY.value <= 0f) {
                                    isDraggingDismiss = true
                                }
                            }

                            if (isDraggingDismiss) {
                                change.consume()
                                val nextDrag = (dismissDragY.value + deltaY).coerceAtLeast(0f)
                                scope.launch { dismissDragY.snapTo(nextDrag) }
                            }
                        } while (event.changes.any { it.pressed })

                        if (isDraggingDismiss) {
                            if (dismissDragY.value >= dismissThresholdPx) {
                                handleDismiss()
                            } else {
                                scope.launch {
                                    dismissDragY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        }
                    }
                }
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !viewerState.isCurrentPageZoomed && dismissDragY.value <= 2f && predictiveBackProgress <= 0.01f,
                beyondViewportPageCount = 1,
                key = { page -> galleryItems[page].key },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val dragScale = 1f - combinedDismissProgress * VIEWER_BACKDROP_SCALE_FACTOR
                        scaleX = dragScale
                        scaleY = dragScale
                        val edgeDirection = if (predictiveSwipeEdge == 0) 1f else -1f
                        translationX = edgeDirection * predictiveBackProgress * 36.dp.toPx()
                        translationY = dismissDragY.value
                    }
            ) { pageIndex ->
                val item = galleryItems[pageIndex]
                val isSelectedPage = pagerState.currentPage == pageIndex
                val pageState = viewerState.getPageState(item.key)
                GalleryZoomablePage(
                    item = item,
                    isSelectedPage = isSelectedPage,
                    pageState = pageState,
                    onLoadImageBytes = onLoadImageBytes,
                    onToggleHud = {
                        if (galleryItems.size > 1) {
                            showHud = !showHud
                        } else {
                            handleDismiss()
                        }
                    }
                )
            }

            AnimatedVisibility(
                visible = showHud && dismissDragY.value <= 10f && predictiveBackProgress <= 0.05f,
                enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { -it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout)
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = handleDismiss,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = ViewerHudBackground,
                            contentColor = ViewerContentColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.reader_image_viewer_close)
                        )
                    }

                    Text(
                        text = currentItem?.chapterTitle.orEmpty(),
                        color = ViewerContentColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    )

                    val canCustomizeCover = currentItem?.isCover == true &&
                        book != null &&
                        onApplyCoverFromUri != null &&
                        onSearchRemoteCovers != null &&
                        onLoadRemotePreviewBytes != null &&
                        onApplyCoverFromRemoteCandidate != null &&
                        onRestoreOriginalCover != null

                    if (canCustomizeCover) {
                        FilledTonalIconButton(
                            onClick = { showCoverCustomizer = true },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = ViewerHudBackground,
                                contentColor = ViewerContentColor
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.reader_cover_customize)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                    } else if (currentItem != null && !currentItem.isCover && onApplyCoverFromBytes != null) {
                        FilledTonalIconButton(
                            onClick = {
                                if (isApplyingCover) return@FilledTonalIconButton
                                scope.launch {
                                    isApplyingCover = true
                                    val bytes = withContext(Dispatchers.IO) {
                                        resolveImageBytes(currentItem.sourceUrlOrPath, onLoadImageBytes)
                                    }
                                    val success = if (bytes != null && bytes.isNotEmpty()) {
                                        onApplyCoverFromBytes(bytes).isSuccess
                                    } else {
                                        false
                                    }
                                    isApplyingCover = false
                                    val msgRes = if (success) {
                                        R.string.reader_cover_updated
                                    } else {
                                        R.string.reader_cover_update_failed
                                    }
                                    Toast.makeText(context, context.getString(msgRes), Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = ViewerHudBackground,
                                contentColor = ViewerContentColor
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CollectionsBookmark,
                                contentDescription = stringResource(R.string.reader_cover_set_as_cover)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    if (onJumpToLocation != null && currentItem != null && !currentItem.isCover) {
                        FilledTonalIconButton(
                            onClick = {
                                onJumpToLocation(
                                    currentItem.chapterIndex,
                                    currentItem.blockIndex,
                                    currentItem.sourceUrlOrPath
                                )
                            },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = ViewerHudBackground,
                                contentColor = ViewerContentColor
                            )
                        ) {
                            Icon(
                                imageVector = MyLocationIcon,
                                contentDescription = stringResource(R.string.reader_image_jump_to_location)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    FilledTonalIconButton(
                        onClick = {
                            val target = currentItem ?: return@FilledTonalIconButton
                            scope.launch {
                                val bytes = withContext(Dispatchers.IO) {
                                    resolveImageBytes(target.sourceUrlOrPath, onLoadImageBytes)
                                }
                                if (bytes != null && bytes.isNotEmpty()) {
                                    val ext = resolveExtension(target.sourceUrlOrPath)
                                    val success = ReaderResourceStorage.saveImageToGallery(context, bytes, ext)
                                    val msgRes = if (success) R.string.reader_image_saved else R.string.reader_image_save_failed
                                    Toast.makeText(context, context.getString(msgRes), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, context.getString(R.string.reader_image_save_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = ViewerHudBackground,
                            contentColor = ViewerContentColor
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = stringResource(R.string.reader_image_save)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showHud && dismissDragY.value <= 10f && predictiveBackProgress <= 0.05f && (!currentItem?.alt.isNullOrBlank() || galleryItems.size > 1),
                enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (galleryItems.size > 1) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(18.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(ViewerHudBackground)
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.reader_gallery_page_counter,
                                    pagerState.currentPage + 1,
                                    galleryItems.size
                                ),
                                color = ViewerPageCounterTextColor,
                                fontSize = 10.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (!currentItem?.alt.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 24.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(ViewerAltTagBackground)
                                .padding(horizontal = 16.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = currentItem.alt.orEmpty(),
                                color = ViewerContentColor,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (galleryItems.size > 1) {
                        LazyRow(
                            state = thumbnailListState,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(
                                items = galleryItems,
                                key = { _, item -> item.key }
                            ) { index, item ->
                                GalleryThumbnailCard(
                                    item = item,
                                    isSelected = index == pagerState.currentPage,
                                    thumbnailCache = thumbnailCache,
                                    onLoadImageBytes = onLoadImageBytes,
                                    onClick = {
                                        scope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (book != null &&
                onSearchRemoteCovers != null &&
                onLoadRemotePreviewBytes != null &&
                onApplyCoverFromRemoteCandidate != null &&
                onRestoreOriginalCover != null
            ) {
                ReaderCoverCustomizerSheet(
                    visible = showCoverCustomizer,
                    book = book,
                    isApplyingCover = isApplyingCover,
                    applyingCandidateId = applyingCandidateId,
                    onPickLocalImage = {
                        localCoverPickerLauncher.launch(arrayOf("image/*"))
                    },
                    onRestoreOriginalCover = {
                        scope.launch {
                            isApplyingCover = true
                            applyingCandidateId = null
                            val result = onRestoreOriginalCover()
                            isApplyingCover = false
                            if (result.isSuccess) {
                                showCoverCustomizer = false
                                Toast.makeText(context, context.getString(R.string.reader_cover_restored), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, context.getString(R.string.reader_cover_update_failed), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onSearchRemoteCovers = onSearchRemoteCovers,
                    onLoadRemotePreviewBytes = onLoadRemotePreviewBytes,
                    onSelectRemoteCandidate = { candidate ->
                        scope.launch {
                            isApplyingCover = true
                            applyingCandidateId = candidate.id
                            val result = onApplyCoverFromRemoteCandidate(candidate)
                            isApplyingCover = false
                            applyingCandidateId = null
                            if (result.isSuccess) {
                                showCoverCustomizer = false
                                Toast.makeText(context, context.getString(R.string.reader_cover_updated), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, context.getString(R.string.reader_cover_update_failed), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onDismiss = { showCoverCustomizer = false }
                )
            }
        }
    }
}

// endregion

// region 2. 状态机与手势控制

data class GalleryTransformTarget(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float
)

@Stable
class GalleryPageState {
    var scale by mutableFloatStateOf(DEFAULT_SCALE)
        internal set

    var offsetX by mutableFloatStateOf(0f)
        internal set

    var offsetY by mutableFloatStateOf(0f)
        internal set

    val isZoomed: Boolean
        get() = scale > ZOOMED_THRESHOLD

    fun reset() {
        scale = DEFAULT_SCALE
        offsetX = 0f
        offsetY = 0f
    }

    fun setTransform(
        newScale: Float,
        newOffsetX: Float,
        newOffsetY: Float,
        viewportSize: Size? = null
    ) {
        val clampedScale = newScale.coerceIn(MIN_SCALE, MAX_SCALE)
        if (clampedScale <= ZOOMED_THRESHOLD) {
            reset()
            return
        }
        scale = clampedScale
        if (viewportSize != null && viewportSize.width > 0f && viewportSize.height > 0f) {
            val maxOffsetX = (viewportSize.width * (clampedScale - 1f)) / 2f
            val maxOffsetY = (viewportSize.height * (clampedScale - 1f)) / 2f
            offsetX = newOffsetX.coerceIn(-maxOffsetX, maxOffsetX)
            offsetY = newOffsetY.coerceIn(-maxOffsetY, maxOffsetY)
        } else {
            offsetX = newOffsetX
            offsetY = newOffsetY
        }
    }

    suspend fun animateTransformTo(
        targetScale: Float,
        targetX: Float,
        targetY: Float,
        animationSpec: AnimationSpec<Float> = spring(stiffness = Spring.StiffnessMediumLow)
    ) {
        val startScale = scale
        val startX = offsetX
        val startY = offsetY
        val progress = Animatable(0f)
        progress.animateTo(1f, animationSpec) {
            val f = value
            scale = startScale + (targetScale - startScale) * f
            offsetX = startX + (targetX - startX) * f
            offsetY = startY + (targetY - startY) * f
        }
        scale = targetScale
        offsetX = targetX
        offsetY = targetY
    }

    fun calculateDoubleTapTarget(
        tapOffset: Offset,
        viewportSize: Size,
        targetScale: Float = DOUBLE_TAP_SCALE
    ): GalleryTransformTarget {
        if (scale > DOUBLE_TAP_ZOOM_THRESHOLD) {
            return GalleryTransformTarget(scale = DEFAULT_SCALE, offsetX = 0f, offsetY = 0f)
        }
        val clampedScale = targetScale.coerceIn(MIN_SCALE, MAX_SCALE)
        val centerX = viewportSize.width / 2f
        val centerY = viewportSize.height / 2f
        val maxOffsetX = (viewportSize.width * (clampedScale - 1f)) / 2f
        val maxOffsetY = (viewportSize.height * (clampedScale - 1f)) / 2f
        val targetOffsetX = ((centerX - tapOffset.x) * (clampedScale - 1f))
            .coerceIn(-maxOffsetX, maxOffsetX)
        val targetOffsetY = ((centerY - tapOffset.y) * (clampedScale - 1f))
            .coerceIn(-maxOffsetY, maxOffsetY)
        return GalleryTransformTarget(
            scale = clampedScale,
            offsetX = targetOffsetX,
            offsetY = targetOffsetY
        )
    }

    fun toggleDoubleTap(
        tapOffset: Offset,
        viewportSize: Size,
        targetScale: Float = DOUBLE_TAP_SCALE
    ): GalleryTransformTarget {
        val target = calculateDoubleTapTarget(tapOffset, viewportSize, targetScale)
        scale = target.scale
        offsetX = target.offsetX
        offsetY = target.offsetY
        return target
    }

    fun onGestureTransform(
        zoomChange: Float,
        panChange: Offset,
        centroid: Offset,
        viewportSize: Size
    ) {
        val oldScale = scale
        val newScale = (oldScale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
        val effectiveZoom = if (oldScale > 0f) newScale / oldScale else 1f

        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        val focalX = if (centroid != Offset.Unspecified) centroid.x - center.x else 0f
        val focalY = if (centroid != Offset.Unspecified) centroid.y - center.y else 0f

        val maxOffsetX = (viewportSize.width * (newScale - 1f)) / 2f
        val maxOffsetY = (viewportSize.height * (newScale - 1f)) / 2f

        if (newScale > 1.01f) {
            val rawOffsetX = focalX * (1f - effectiveZoom) + offsetX * effectiveZoom + panChange.x
            val rawOffsetY = focalY * (1f - effectiveZoom) + offsetY * effectiveZoom + panChange.y
            offsetX = rawOffsetX.coerceIn(-maxOffsetX, maxOffsetX)
            offsetY = rawOffsetY.coerceIn(-maxOffsetY, maxOffsetY)
        } else {
            offsetX = 0f
            offsetY = 0f
        }
        scale = newScale
    }

    fun onGestureFinished() {
        if (scale <= ZOOMED_THRESHOLD) {
            reset()
        }
    }

    companion object {
        const val DEFAULT_SCALE = 1.0f
        const val MIN_SCALE = 1.0f
        const val MAX_SCALE = 5.0f
        const val DOUBLE_TAP_SCALE = 2.5f
        const val ZOOMED_THRESHOLD = 1.02f
        const val DOUBLE_TAP_ZOOM_THRESHOLD = 1.05f
    }
}

@Stable
class GalleryViewerState(
    initialPage: Int = 0,
    initialKey: String = ""
) {
    var currentPageIndex by mutableIntStateOf(initialPage)
        internal set

    var currentPageKey by mutableStateOf(initialKey)
        internal set

    private val pageTransforms = mutableMapOf<String, GalleryPageState>()

    val isCurrentPageZoomed: Boolean
        get() = if (currentPageKey.isNotEmpty()) {
            pageTransforms[currentPageKey]?.isZoomed ?: false
        } else {
            false
        }

    fun getPageState(key: String): GalleryPageState {
        return pageTransforms.getOrPut(key) { GalleryPageState() }
    }

    operator fun get(key: String): GalleryPageState = getPageState(key)

    fun selectPage(pageIndex: Int, pageKey: String) {
        currentPageIndex = pageIndex
        currentPageKey = pageKey
        resetOtherPages(keepKey = pageKey)
    }

    fun resetOtherPages(keepKey: String) {
        pageTransforms.forEach { (key, state) ->
            if (key != keepKey) {
                state.reset()
            }
        }
    }

    fun resetAll() {
        pageTransforms.values.forEach { it.reset() }
    }
}

@Composable
fun rememberGalleryViewerState(
    initialPage: Int = 0,
    initialKey: String = ""
): GalleryViewerState {
    return remember {
        GalleryViewerState(
            initialPage = initialPage,
            initialKey = initialKey
        )
    }
}

// endregion

// region 3. 画廊页面与缩略图卡片

@Composable
private fun GalleryZoomablePage(
    item: GalleryImageItem,
    isSelectedPage: Boolean,
    pageState: GalleryPageState,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onToggleHud: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var loadedBitmap by remember(item.key) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(item.key) { mutableStateOf(true) }

    LaunchedEffect(isSelectedPage) {
        if (!isSelectedPage && pageState.scale > GalleryPageState.DEFAULT_SCALE) {
            pageState.reset()
        }
    }

    LaunchedEffect(item.key) {
        isLoading = true
        withContext(Dispatchers.IO) {
            val bytes = resolveImageBytes(item.sourceUrlOrPath, onLoadImageBytes)
            if (bytes != null && bytes.isNotEmpty()) {
                val maxDimension = maxOf(item.width, item.height)
                val inSampleSize = if (maxDimension > 4096) 2 else 1
                val options = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.HARDWARE
                    this.inSampleSize = inSampleSize
                }
                loadedBitmap = runCatching {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                }.getOrNull()
            }
            isLoading = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.key) {
                detectTapGestures(
                    onTap = {
                        if (pageState.scale > GalleryPageState.DOUBLE_TAP_ZOOM_THRESHOLD) {
                            scope.launch {
                                pageState.animateTransformTo(
                                    targetScale = GalleryPageState.DEFAULT_SCALE,
                                    targetX = 0f,
                                    targetY = 0f
                                )
                            }
                        } else {
                            onToggleHud()
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        scope.launch {
                            if (pageState.scale > GalleryPageState.DOUBLE_TAP_ZOOM_THRESHOLD) {
                                pageState.animateTransformTo(
                                    targetScale = GalleryPageState.DEFAULT_SCALE,
                                    targetX = 0f,
                                    targetY = 0f
                                )
                            } else {
                                val target = pageState.calculateDoubleTapTarget(
                                    tapOffset = tapOffset,
                                    viewportSize = Size(size.width.toFloat(), size.height.toFloat())
                                )
                                pageState.animateTransformTo(
                                    targetScale = target.scale,
                                    targetX = target.offsetX,
                                    targetY = target.offsetY
                                )
                            }
                        }
                    }
                )
            }
            .pointerInput(item.key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pressedCount >= 2 || pageState.scale > GalleryPageState.ZOOMED_THRESHOLD) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            pageState.onGestureTransform(
                                zoomChange = zoomChange,
                                panChange = panChange,
                                centroid = centroid,
                                viewportSize = Size(size.width.toFloat(), size.height.toFloat())
                            )

                            event.changes.forEach { change ->
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    pageState.onGestureFinished()
                }
            }
    ) {
        val currentBitmap = loadedBitmap
        if (currentBitmap != null) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = item.alt,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pageState.scale
                        scaleY = pageState.scale
                        translationX = pageState.offsetX
                        translationY = pageState.offsetY
                    }
            )
        } else if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = ViewerContentColor
            )
        } else if (item.isCover) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ImageNotSupported,
                    contentDescription = null,
                    tint = ViewerContentColor.copy(alpha = 0.65f),
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = stringResource(R.string.reader_cover_empty_hint),
                    color = ViewerContentColor.copy(alpha = 0.78f),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun GalleryThumbnailCard(
    item: GalleryImageItem,
    isSelected: Boolean,
    thumbnailCache: LruCache<String, ImageBitmap>,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onClick: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val cardScale by animateFloatAsState(
        targetValue = if (isSelected) 1.06f else 0.94f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "thumb_scale"
    )
    val cardAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.58f,
        animationSpec = tween(150),
        label = "thumb_alpha"
    )

    val thumbBitmap by produceState<ImageBitmap?>(
        initialValue = thumbnailCache[item.key],
        key1 = item.key
    ) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = resolveImageBytes(item.sourceUrlOrPath, onLoadImageBytes) ?: return@withContext null
            decodeThumbnailBitmap(bytes, item.width, item.height)?.also { bmp ->
                thumbnailCache.put(item.key, bmp)
            }
        }
    }

    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
                alpha = cardAlpha
            }
            .size(width = 54.dp, height = 74.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) primaryColor else ViewerThumbnailBorderColor,
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val bitmap = thumbBitmap
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = item.alt,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// endregion

// region 4. 数据解析与位图工具

internal data class GalleryImageItem(
    val key: String,
    val sourceUrlOrPath: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val alt: String?,
    val width: Int,
    val height: Int,
    val blockIndex: Int = 0,
    val isCover: Boolean = false
)

internal fun resolveGalleryItems(
    preview: ReaderImagePreview,
    bookId: Long,
    illustrations: List<BookIllustration>,
    currentChapterIndex: Int,
    currentChapterTitle: String,
    coverPath: String? = null,
    coverLabel: String = "",
    isFirstChapterCover: Boolean = false
): Pair<List<GalleryImageItem>, Int> {
    val isVirtualCoverPreview = preview.url == READER_COVER_VIRTUAL_URL
    val clickedPath = extractNormalizedArchivePath(preview.url)
    val shouldIncludeCoverItem = isVirtualCoverPreview || !coverPath.isNullOrBlank()
    val coverItem = if (shouldIncludeCoverItem) {
        GalleryImageItem(
            key = "cover_${bookId}_${coverPath.orEmpty()}",
            sourceUrlOrPath = READER_COVER_VIRTUAL_URL,
            chapterIndex = 0,
            chapterTitle = coverLabel.ifEmpty { currentChapterTitle },
            alt = null,
            width = 0,
            height = 0,
            blockIndex = 0,
            isCover = true
        )
    } else {
        null
    }

    if (illustrations.isEmpty()) {
        if (isVirtualCoverPreview && coverItem != null) {
            return listOf(coverItem) to 0
        }
        val single = GalleryImageItem(
            key = "${bookId}_${clickedPath.ifEmpty { preview.url }}",
            sourceUrlOrPath = preview.url,
            chapterIndex = currentChapterIndex,
            chapterTitle = currentChapterTitle,
            alt = preview.alt,
            width = preview.width,
            height = preview.height
        )
        return if (coverItem != null) {
            listOf(coverItem, single) to 1
        } else {
            listOf(single) to 0
        }
    }

    val firstIllustration = illustrations.firstOrNull()
    val firstIllustrationIsEmbeddedCover = coverItem != null &&
        isFirstChapterCover &&
        firstIllustration != null &&
        firstIllustration.chapterIndex == 0 &&
        firstIllustration.blockIndex == 0
    val embeddedCoverPath = if (firstIllustrationIsEmbeddedCover) {
        ReaderPathMath.normalizePath(firstIllustration.path)
    } else {
        null
    }

    val mapped = mutableListOf<GalleryImageItem>()
    if (coverItem != null) {
        mapped.add(coverItem)
    }
    illustrations.forEachIndexed { idx, illust ->
        if (idx == 0 && firstIllustrationIsEmbeddedCover) return@forEachIndexed
        val normPath = ReaderPathMath.normalizePath(illust.path)
        mapped.add(
            GalleryImageItem(
                key = "${bookId}_${illust.chapterIndex}_${illust.blockIndex}_$normPath",
                sourceUrlOrPath = normPath,
                chapterIndex = illust.chapterIndex,
                chapterTitle = illust.chapterTitle,
                alt = illust.alt,
                width = illust.width,
                height = illust.height,
                blockIndex = illust.blockIndex
            )
        )
    }

    if (isVirtualCoverPreview && coverItem != null) {
        return mapped to 0
    }
    if (embeddedCoverPath != null && clickedPath.isNotEmpty() && clickedPath.equals(embeddedCoverPath, ignoreCase = true)) {
        return mapped to 0
    }

    val matchedIndex = if (clickedPath.isNotEmpty()) {
        mapped.indexOfFirst { !it.isCover && it.sourceUrlOrPath.equals(clickedPath, ignoreCase = true) }
    } else {
        -1
    }

    if (matchedIndex >= 0) {
        return mapped to matchedIndex
    }

    // 若长按的图片不在预提取插画集中（如特殊内嵌图），动态插入当前章节位置，保证全书画廊不中断
    val fallbackItem = GalleryImageItem(
        key = "adhoc_${bookId}_${clickedPath.ifEmpty { preview.url.hashCode().toString() }}",
        sourceUrlOrPath = preview.url,
        chapterIndex = currentChapterIndex,
        chapterTitle = currentChapterTitle,
        alt = preview.alt,
        width = preview.width,
        height = preview.height
    )
    val startSearchIdx = if (coverItem != null) 1 else 0
    val insertPos = mapped.drop(startSearchIdx).indexOfFirst { it.chapterIndex > currentChapterIndex }
        .let { if (it == -1) mapped.size else it + startSearchIdx }
    mapped.add(insertPos, fallbackItem)
    return mapped to insertPos
}

internal fun extractNormalizedArchivePath(urlOrPath: String): String {
    if (urlOrPath == READER_COVER_VIRTUAL_URL) return ""
    if (urlOrPath.startsWith("data:", ignoreCase = true)) return ""
    val clean = if (urlOrPath.contains(".epub.local/")) {
        urlOrPath.substringAfter(".epub.local/")
    } else {
        urlOrPath
    }
    return ReaderPathMath.extractBookArchivePath(clean)
}

private fun decodeThumbnailBitmap(bytes: ByteArray, rawWidth: Int, rawHeight: Int): ImageBitmap? {
    val reqWidth = 160
    val reqHeight = 220
    var w = rawWidth
    var h = rawHeight
    if (w <= 0 || h <= 0) {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        w = boundsOpts.outWidth
        h = boundsOpts.outHeight
    }
    var inSampleSize = 1
    if (h > reqHeight || w > reqWidth) {
        val halfH = h / 2
        val halfW = w / 2
        while (inSampleSize > 0 && (halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    val decodeOpts = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.HARDWARE
        this.inSampleSize = inSampleSize.coerceAtLeast(1)
    }
    return runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.asImageBitmap()
    }.getOrNull()
}

private suspend fun resolveImageBytes(
    urlOrPath: String,
    onLoadImageBytes: (suspend (String) -> ByteArray?)?
): ByteArray? {
    if (urlOrPath == READER_COVER_VIRTUAL_URL) {
        return onLoadImageBytes?.invoke(READER_COVER_VIRTUAL_URL)
    }
    if (urlOrPath.startsWith("data:image/", ignoreCase = true)) {
        val base64Part = urlOrPath.substringAfter("base64,", "")
        if (base64Part.isNotEmpty()) {
            return runCatching { Base64.decode(base64Part, Base64.DEFAULT) }.getOrNull()
        }
    }

    val targetPath = extractNormalizedArchivePath(urlOrPath)
    if (targetPath.isNotEmpty()) {
        return onLoadImageBytes?.invoke(targetPath)
    }
    return null
}

private fun resolveExtension(url: String?): String {
    if (url == null) return "jpg"
    if (url.startsWith("data:image/", ignoreCase = true)) {
        val mimeSubtype = url.substringAfter("data:image/", "").substringBefore(';').lowercase().trim()
        return when (mimeSubtype) {
            "png" -> "png"
            "webp" -> "webp"
            "gif" -> "gif"
            "svg+xml", "svg" -> "svg"
            "jpeg", "jpg" -> "jpg"
            else -> "jpg"
        }
    }
    val cleanUrl = url.substringBefore('?').substringBefore('#')
    return when {
        cleanUrl.endsWith(".png", ignoreCase = true) -> "png"
        cleanUrl.endsWith(".webp", ignoreCase = true) -> "webp"
        cleanUrl.endsWith(".gif", ignoreCase = true) -> "gif"
        cleanUrl.endsWith(".svg", ignoreCase = true) -> "svg"
        cleanUrl.endsWith(".jpeg", ignoreCase = true) -> "jpg"
        else -> "jpg"
    }
}

// endregion
