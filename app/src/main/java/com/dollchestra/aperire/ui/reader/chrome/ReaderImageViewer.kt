package com.dollchestra.aperire.ui.reader.chrome

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.ui.designsystem.icons.MyLocationIcon
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * 待展示的阅读器插图预览元数据模型。
 */
@Serializable
data class ReaderImagePreview(
    val url: String,
    val alt: String? = null,
    val width: Int = 0,
    val height: Int = 0
)

internal data class GalleryImageItem(
    val key: String,
    val sourceUrlOrPath: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val alt: String?,
    val width: Int,
    val height: Int,
    val blockIndex: Int = 0
)

private val thumbnailMemoryCache = LruCache<String, ImageBitmap>(64)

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

    val currentPageState: GalleryPageState
        get() = getPageState(currentPageKey)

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

    fun resetPage(key: String) {
        pageTransforms[key]?.reset()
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

/**
 * 原生全屏大图画廊查看浮层。
 *
 * 承担职责：
 * 1. 全书插图聚合浏览：支持 HorizontalPager 左右翻页与底部缩略图卡片条（LazyRow）快速定位；
 * 2. 硬件位图安全解码：主图与缩略图均采用 [Bitmap.Config.HARDWARE] 显存驻留解码，杜绝 Java 堆内存溢出；
 * 3. 手势与防冲突系统：原始比例（1.0x）下支持左右翻页与单指向下拉动退出（Pull-to-dismiss）；双指放大态锁定翻页，支持双轴画布平移；
 * 4. 辅助操作：支持将插图一键保存至系统相册，以及反向定位跳转至正文插图所在位置。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderImageViewer(
    preview: ReaderImagePreview?,
    bookId: Long = 0L,
    illustrations: List<BookIllustration> = emptyList(),
    currentChapterIndex: Int = 0,
    currentChapterTitle: String = "",
    onLoadImageBytes: ((path: String) -> ByteArray?)?,
    onJumpToLocation: ((chapterIndex: Int, blockIndex: Int, imagePath: String) -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewerState: GalleryViewerState = rememberGalleryViewerState()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val (galleryItems, initialIndex) = remember(preview, bookId, illustrations, currentChapterIndex, currentChapterTitle) {
        if (preview == null) {
            emptyList<GalleryImageItem>() to 0
        } else {
            resolveGalleryItems(
                preview = preview,
                bookId = bookId,
                illustrations = illustrations,
                currentChapterIndex = currentChapterIndex,
                currentChapterTitle = currentChapterTitle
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
        val backdropAlpha = (1f - combinedDismissProgress * 0.75f).coerceIn(0f, 1f)
        val currentItem = galleryItems.getOrNull(pagerState.currentPage)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha * 0.95f))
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
            // 1. 主图横向画廊视口
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !viewerState.isCurrentPageZoomed && dismissDragY.value <= 2f && predictiveBackProgress <= 0.01f,
                beyondViewportPageCount = 1,
                key = { page -> galleryItems[page].key },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val dragScale = 1f - combinedDismissProgress * 0.14f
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

            // 2. 顶部悬浮控制栏 (关闭、章节标题与页码、保存原图)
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
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.reader_image_viewer_close)
                        )
                    }

                    Text(
                        text = currentItem?.chapterTitle.orEmpty(),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    )

                    if (onJumpToLocation != null && currentItem != null) {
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
                                containerColor = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White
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
                                    val success = saveImageToGallery(context, bytes, ext)
                                    val msgRes = if (success) R.string.reader_image_saved else R.string.reader_image_save_failed
                                    Toast.makeText(context, context.getString(msgRes), Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, context.getString(R.string.reader_image_save_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = stringResource(R.string.reader_image_save)
                        )
                    }
                }
            }

            // 3. 底部说明文字与缩略图卡片画廊栏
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
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 8.dp)
                        ) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${galleryItems.size}",
                                color = Color.White.copy(alpha = 0.9f),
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
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(horizontal = 16.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = currentItem?.alt.orEmpty(),
                                color = Color.White,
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
        }
    }
}

@Composable
private fun GalleryZoomablePage(
    item: GalleryImageItem,
    isSelectedPage: Boolean,
    pageState: GalleryPageState,
    onLoadImageBytes: ((path: String) -> ByteArray?)?,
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
                color = Color.White
            )
        }
    }
}

@Composable
private fun GalleryThumbnailCard(
    item: GalleryImageItem,
    isSelected: Boolean,
    onLoadImageBytes: ((path: String) -> ByteArray?)?,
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
        initialValue = thumbnailMemoryCache[item.key],
        key1 = item.key
    ) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = resolveImageBytes(item.sourceUrlOrPath, onLoadImageBytes) ?: return@withContext null
            decodeThumbnailBitmap(bytes, item.width, item.height)?.also { bmp ->
                thumbnailMemoryCache.put(item.key, bmp)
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
                color = if (isSelected) primaryColor else Color.White.copy(alpha = 0.25f),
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

internal fun resolveGalleryItems(
    preview: ReaderImagePreview,
    bookId: Long,
    illustrations: List<BookIllustration>,
    currentChapterIndex: Int,
    currentChapterTitle: String
): Pair<List<GalleryImageItem>, Int> {
    val clickedPath = extractNormalizedArchivePath(preview.url)

    if (illustrations.isEmpty()) {
        val single = GalleryImageItem(
            key = "${bookId}_${clickedPath.ifEmpty { preview.url }}",
            sourceUrlOrPath = preview.url,
            chapterIndex = currentChapterIndex,
            chapterTitle = currentChapterTitle,
            alt = preview.alt,
            width = preview.width,
            height = preview.height
        )
        return listOf(single) to 0
    }

    val mapped = illustrations.map { illust ->
        val normPath = ReaderPathMath.normalizePath(illust.path)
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
    }.toMutableList()

    val matchedIndex = if (clickedPath.isNotEmpty()) {
        mapped.indexOfFirst { it.sourceUrlOrPath.equals(clickedPath, ignoreCase = true) }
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
    val insertPos = mapped.indexOfFirst { it.chapterIndex > currentChapterIndex }
        .let { if (it == -1) mapped.size else it }
    mapped.add(insertPos, fallbackItem)
    return mapped to insertPos
}

internal fun extractNormalizedArchivePath(urlOrPath: String): String {
    if (urlOrPath.startsWith("data:", ignoreCase = true)) return ""
    val rawPath = if (urlOrPath.contains(".epub.local/")) {
        urlOrPath.substringAfter(".epub.local/").substringBefore('?').substringBefore('#')
    } else {
        urlOrPath.substringBefore('?').substringBefore('#')
    }
    val decoded = runCatching { Uri.decode(rawPath) }.getOrNull() ?: rawPath
    return ReaderPathMath.normalizePath(decoded)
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

private fun resolveImageBytes(
    urlOrPath: String,
    onLoadImageBytes: ((String) -> ByteArray?)?
): ByteArray? {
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

private suspend fun saveImageToGallery(
    context: Context,
    imageBytes: ByteArray,
    suggestedExt: String = "jpg"
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val extension = suggestedExt.lowercase().trim().ifEmpty { "jpg" }
        val mimeType = when (extension) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            else -> "image/jpeg"
        }
        val filename = "Aperire_${System.currentTimeMillis()}.$extension"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Aperire")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        var writeSuccess = false
        try {
            val outputStream = resolver.openOutputStream(uri)
            if (outputStream != null) {
                outputStream.use { stream ->
                    stream.write(imageBytes)
                    stream.flush()
                }
                writeSuccess = true
            }
        } catch (_: Exception) {
            writeSuccess = false
        }

        if (writeSuccess) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        } else {
            resolver.delete(uri, null, null)
            false
        }
    }.getOrDefault(false)
}

@Preview(showBackground = true)
@Composable
private fun ReaderImageViewerPreview() {
    AperireTheme {
        ReaderImageViewer(
            preview = ReaderImagePreview(
                url = "preview_art.jpg",
                alt = "概念插图预览",
                width = 1200,
                height = 800
            ),
            bookId = 1L,
            illustrations = listOf(
                BookIllustration(
                    path = "preview_art.jpg",
                    chapterIndex = 0,
                    chapterTitle = "第一章 初始之地",
                    alt = "概念插图预览",
                    width = 1200,
                    height = 800
                )
            ),
            currentChapterIndex = 0,
            currentChapterTitle = "第一章 初始之地",
            onLoadImageBytes = { null },
            onDismiss = {}
        )
    }
}
