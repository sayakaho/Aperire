package com.dollchestra.aperire.ui.components.book

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale as CoilScale
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.navigation.coverAnchor
import java.io.File
import kotlin.math.roundToInt

// region 1. 契约配置与公共封面入口 (Layer 1 - Public Entry Points)

sealed interface CoverBlurScrim {
    data class ReaderDark(
        val dimColor: Color = Color.Black,
        val dimAlpha: Float = 0.65f
    ) : CoverBlurScrim

    data class HeroGradient(
        val surfaceColor: Color
    ) : CoverBlurScrim
}

internal val PageBlockDepth: Dp = 3.dp

private val PageBlockShape = RoundedCornerShape(
    topStart = 1.dp,
    topEnd = 3.dp,
    bottomEnd = 3.dp,
    bottomStart = 2.dp
)

private val DARK_COVER_CUT_EDGE = Color.White.copy(alpha = 0.12f)
private val LIGHT_COVER_CUT_EDGE = Color.Black.copy(alpha = 0.08f)

private const val TRANSITION_ALPHA_EPSILON = 0.001f

@Stable
internal class CoverTransitionVisualState(
    val baseAlphaProvider: () -> Float,
    val hideSourceFaceProvider: () -> Boolean,
) {
    companion object {
        val Inactive = CoverTransitionVisualState(
            baseAlphaProvider = { 1f },
            hideSourceFaceProvider = { false },
        )
    }
}

@Composable
internal fun rememberCoverTransitionVisualState(
    bookId: Long?,
    isOpeningAsCover: Boolean,
): CoverTransitionVisualState {
    val activeTransition = LocalActiveCoverTransition.current
    return if (isOpeningAsCover && bookId != null && activeTransition?.bookId == bookId) {
        remember(activeTransition) {
            CoverTransitionVisualState(
                baseAlphaProvider = activeTransition.baseAlphaProvider,
                hideSourceFaceProvider = activeTransition.hideSourceFaceProvider,
            )
        }
    } else {
        CoverTransitionVisualState.Inactive
    }
}

/**
 * 书籍封面展台组件，根据 [skeuomorphic] 在实体拟物书芯与扁平悬浮卡片形态间自适应切换。
 */
@Composable
fun BookCover(
    book: Book,
    modifier: Modifier = Modifier,
    skeuomorphic: Boolean = true,
    isOpeningAsCover: Boolean = false,
    border: BorderStroke? = null,
    targetSizePx: IntSize? = null
) {
    val shape = bookCoverShape(skeuomorphic)
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val anchorModifier = if (isOpeningAsCover) {
        Modifier.coverAnchor(book.id, targetSizePx)
    } else {
        Modifier
    }

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = shape,
        border = border,
        surfaceModifier = anchorModifier,
        baseAlphaProvider = transitionState.baseAlphaProvider,
        hideSurfaceFaceProvider = transitionState.hideSourceFaceProvider
    ) {
        BookCoverArtwork(
            title = book.title,
            bookId = book.id,
            coverPath = book.coverPath,
            shape = shape,
            showSpineLine = skeuomorphic,
            targetSizePx = targetSizePx,
            modifier = Modifier.fillMaxSize(),
            enforceAspectRatio = false
        )
    }
}

/**
 * 最多拼贴 4 册封面的拟物展台容器，供书架分组卡片与多维阅读排行榜复用。
 */
@Composable
fun BookCoverCollage(
    books: List<Book>,
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
    coverTargetSizePx: IntSize? = null,
    tilePadding: Dp = 3.dp,
    tileSpacing: Dp = 3.dp,
    tileCorner: Dp = 3.dp
) {
    val containerShape = bookCoverShape(skeuomorphic)
    val cutEdgeColor = coverCutEdgeColor(isDarkSurface())
    val previewBooks = remember(books) { books.take(4) }

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = containerShape,
        surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        when (previewBooks.size) {
            0 -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .coverLighting(containerShape, cutEdgeColor, showSpineLine = skeuomorphic)
                )
            }
            1 -> {
                val single = previewBooks[0]
                BookCoverArtwork(
                    title = single.title,
                    bookId = single.id,
                    coverPath = single.coverPath,
                    shape = containerShape,
                    showSpineLine = skeuomorphic,
                    targetSizePx = coverTargetSizePx,
                    modifier = Modifier.fillMaxSize(),
                    enforceAspectRatio = false
                )
            }
            else -> {
                val tileTargetSizePx = remember(coverTargetSizePx) {
                    coverTargetSizePx?.let {
                        IntSize((it.width / 2).coerceAtLeast(32), (it.height / 2).coerceAtLeast(45))
                    }
                }
                val tileShape = remember(tileCorner) { RoundedCornerShape(tileCorner) }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .coverLighting(containerShape, cutEdgeColor, showSpineLine = false)
                        .padding(tilePadding),
                    verticalArrangement = Arrangement.spacedBy(tileSpacing)
                ) {
                    repeat(2) { row ->
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(tileSpacing)
                        ) {
                            repeat(2) { col ->
                                val book = previewBooks.getOrNull(row * 2 + col)
                                if (book != null) {
                                    BookCoverArtwork(
                                        title = book.title,
                                        bookId = book.id,
                                        coverPath = book.coverPath,
                                        shape = tileShape,
                                        showSpineLine = false,
                                        targetSizePx = tileTargetSizePx,
                                        enforceAspectRatio = false,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(tileShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f))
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

/**
 * 书皮表面渲染层，承载封面位图或东方题签/瑞士字体排印占位封面，并叠加防融边微切口线与装订折痕。
 */
@Composable
fun BookCoverArtwork(
    title: String,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    shape: Shape = bookCoverShape(true),
    showSpineLine: Boolean = true,
    targetSizePx: IntSize? = null,
    enforceAspectRatio: Boolean = true,
    crossfadeMillis: Int = DEFAULT_COVER_CROSSFADE_MILLIS,
) {
    val context = LocalContext.current
    var decodeFailed by remember(bookId, coverPath) { mutableStateOf(false) }
    val coverFile = remember(context, coverPath, decodeFailed) {
        if (decodeFailed) null else resolveCoverFileHandle(context, coverPath)
    }
    val isDark = isDarkSurface()
    val cutEdgeColor = coverCutEdgeColor(isDark)
    val ratioModifier = if (enforceAspectRatio) modifier.aspectRatio(BUNKOBON_ASPECT_RATIO) else modifier

    if (coverFile != null) {
        val decodeSizePx = remember(targetSizePx) { resolveCoverDecodeSize(targetSizePx) }
        val request = remember(context, coverFile, decodeSizePx, crossfadeMillis) {
            buildCoverImageRequest(context, coverFile, decodeSizePx, crossfadeMillis)
        }
        val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
        AsyncImage(
            model = request,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            onError = { decodeFailed = true },
            modifier = ratioModifier
                .clip(shape)
                .background(placeholderColor)
                .coverLighting(shape, cutEdgeColor, showSpineLine)
        )
    } else {
        val palette = rememberCoverArtworkPalette(title, isDark)
        val titleFontFamily = MaterialTheme.typography.headlineLarge.fontFamily ?: FontFamily.Serif
        val unknownTitle = stringResource(R.string.bookshelf_unknown_book)
        val cleanTitle = remember(title, unknownTitle) { title.trim().ifEmpty { unknownTitle } }
        val isCjk = remember(cleanTitle) { isCjkBookTitle(cleanTitle) }
        val firstGlyph = remember(cleanTitle) { firstUnicodeGlyph(cleanTitle) }
        val textMeasurer = rememberTextMeasurer(cacheSize = 16)

        Spacer(
            modifier = ratioModifier
                .clip(shape)
                .background(palette.background)
                .drawWithCache {
                    drawProceduralBookCover(
                        cleanTitle = cleanTitle,
                        firstGlyph = firstGlyph,
                        isCjk = isCjk,
                        palette = palette,
                        titleFontFamily = titleFontFamily,
                        textMeasurer = textMeasurer
                    )
                }
                .coverLighting(shape, cutEdgeColor, showSpineLine)
        )
    }
}

/**
 * 封面高斯模糊背景底板。
 * [blurRadius] 设为 `0.dp` 时跳过 GPU 模糊（适用于预模糊位图），[scale] 默认 `1.25f` 消除边缘采样穿帮。
 */
@Composable
fun CoverBlurBackdrop(
    modifier: Modifier = Modifier,
    coverFile: File? = null,
    coverBitmap: ImageBitmap? = null,
    scrim: CoverBlurScrim = CoverBlurScrim.ReaderDark(),
    alignment: Alignment = Alignment.Center,
    blurRadius: Dp = 24.dp,
    scale: Float = 1.25f,
    imageAlpha: Float = 0.85f
) {
    val context = LocalContext.current
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surface)) {
        if (coverFile != null || coverBitmap != null) {
            val blurModifier = Modifier
                .fillMaxSize()
                .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = imageAlpha
                }

            if (coverFile != null) {
                val request = remember(context, coverFile) {
                    ImageRequest.Builder(context)
                        .data(coverFile)
                        .size(COVER_BLUR_DECODE_WIDTH_PX, COVER_BLUR_DECODE_HEIGHT_PX)
                        .precision(Precision.INEXACT)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            } else if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            }

            when (scrim) {
                is CoverBlurScrim.ReaderDark -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(scrim.dimColor.copy(alpha = scrim.dimAlpha))
                    )
                }
                is CoverBlurScrim.HeroGradient -> {
                    val gradientBrush = remember(scrim.surfaceColor) {
                        Brush.verticalGradient(
                            listOf(
                                scrim.surfaceColor.copy(alpha = 0.50f),
                                scrim.surfaceColor.copy(alpha = 0.15f),
                                scrim.surfaceColor.copy(alpha = 0.65f),
                                scrim.surfaceColor
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(gradientBrush)
                    )
                }
            }
        } else {
            val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
            val surface = MaterialTheme.colorScheme.surface
            val fallbackBrush = remember(surfaceContainerHigh, surface) {
                Brush.verticalGradient(
                    listOf(
                        surfaceContainerHigh.copy(alpha = 0.6f),
                        surfaceContainerHigh.copy(alpha = 0.2f),
                        surface
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(fallbackBrush)
            )
        }
    }
}

/**
 * 根据已知相对路径直接构建沙箱封面句柄（零主线程文件系统 stat 系统调用）。
 */
fun resolveCoverFileHandle(
    context: Context,
    coverPath: String?
): File? {
    val normalized = coverPath?.takeIf { it.isNotBlank() } ?: return null
    return File(context.filesDir, normalized)
}

/**
 * 校验并解析本地私有沙箱中存在的书籍封面文件句柄（用于后台线程或详情页确认）。
 */
fun resolveCoverFile(
    context: Context,
    coverPath: String?,
    bookUuid: String? = null
): File? {
    val candidateKeys = listOfNotNull(
        coverPath?.takeIf { it.isNotBlank() },
        bookUuid?.takeIf { it.isNotBlank() }?.let { BookStorageHelper.resolveCoverRelativePath(it) }
    ).distinct()
    return candidateKeys.firstNotNullOfOrNull { relativePath ->
        val file = File(context.filesDir, relativePath)
        if (file.isFile && file.length() > 0L) file else null
    }
}

private const val COVER_MICRO_MAX_WIDTH_PX = 170
private const val COVER_STANDARD_MAX_WIDTH_PX = 360
private const val COVER_LARGE_MAX_WIDTH_PX = 540
private const val COVER_XLARGE_SUPERSAMPLE_FACTOR = 1.25f
private const val COVER_XLARGE_MAX_WIDTH_PX = 1080
private val COVER_DECODE_TIER_MICRO = IntSize(288, 408)
private val COVER_DECODE_TIER_STANDARD = IntSize(540, 764)
private val COVER_DECODE_TIER_LARGE = IntSize(768, 1086)

fun resolveCoverTargetSizePx(width: Dp, density: Density): IntSize {
    val widthPx = with(density) { width.toPx() }.roundToInt().coerceAtLeast(1)
    val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
    return IntSize(widthPx, heightPx)
}

/**
 * 将显示目标像素映射至阶梯清晰度分桶，保留约 1.4x~2.0x 超采样余量供 GPU Bicubic 高质量缩小，
 * 并统一书架、列表、历史与转场的内存缓存键。
 */
internal fun resolveCoverDecodeSize(targetSizePx: IntSize?): IntSize {
    if (targetSizePx == null || targetSizePx.width <= 0 || targetSizePx.height <= 0) {
        return COVER_DECODE_TIER_STANDARD
    }
    val effectiveWidthPx = maxOf(
        targetSizePx.width,
        (targetSizePx.height * BUNKOBON_ASPECT_RATIO).roundToInt()
    )
    return when {
        effectiveWidthPx <= COVER_MICRO_MAX_WIDTH_PX -> COVER_DECODE_TIER_MICRO
        effectiveWidthPx <= COVER_STANDARD_MAX_WIDTH_PX -> COVER_DECODE_TIER_STANDARD
        effectiveWidthPx <= COVER_LARGE_MAX_WIDTH_PX -> COVER_DECODE_TIER_LARGE
        else -> {
            val widthPx = (effectiveWidthPx * COVER_XLARGE_SUPERSAMPLE_FACTOR)
                .roundToInt()
                .coerceAtMost(COVER_XLARGE_MAX_WIDTH_PX)
            val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
            IntSize(widthPx, heightPx)
        }
    }
}

/**
 * 预热封面缩略图至 Coil 内存缓存。按统一清晰度分桶构建请求，与视图卡片命中同一缓存键。
 */
fun preloadBookCovers(
    context: Context,
    files: List<File>,
    targetSizePx: IntSize? = null
) {
    if (files.isEmpty()) return
    val appContext = context.applicationContext
    val imageLoader = appContext.imageLoader
    val decodeSizePx = resolveCoverDecodeSize(targetSizePx)
    for (file in files) {
        imageLoader.enqueue(buildCoverImageRequest(appContext, file, decodeSizePx))
    }
}

private const val DEFAULT_COVER_CROSSFADE_MILLIS = 160
private const val COVER_BLUR_DECODE_WIDTH_PX = 128
private const val COVER_BLUR_DECODE_HEIGHT_PX = 180

private fun buildCoverImageRequest(
    context: Context,
    file: File,
    decodeSizePx: IntSize,
    crossfadeMillis: Int = 0,
): ImageRequest = ImageRequest.Builder(context)
    .data(file)
    .apply {
        if (crossfadeMillis > 0) crossfade(crossfadeMillis) else crossfade(false)
    }
    .size(decodeSizePx.width, decodeSizePx.height)
    .scale(CoilScale.FILL)
    .precision(Precision.INEXACT)
    .build()

// endregion

// region 2. 封面展台与视觉装帧修饰符 (Layer 2 & 3 - Stage & Decorators)

private val DarkPaperPalette = PagePalette(
    paper = Color(0xFF2A2721),
    paperShade = Color(0xFF1B1915),
    pageLine = Color(0xFF4A453A)
)

private val LightPaperPalette = PagePalette(
    paper = Color(0xFFF7F2E7),
    paperShade = Color(0xFFDDD3B8),
    pageLine = Color(0xFFC9BE9E)
)

private data class PagePalette(
    val paper: Color,
    val paperShade: Color,
    val pageLine: Color
)

@Composable
private fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

private fun coverCutEdgeColor(isDark: Boolean): Color =
    if (isDark) DARK_COVER_CUT_EDGE else LIGHT_COVER_CUT_EDGE

/**
 * 物理封面展台容器：拟物态以单层 Canvas 纸叠书芯与接触暗角替代 RenderNode 阴影开销。
 */
@Composable
private fun BookCoverStage(
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = bookCoverShape(skeuomorphic),
    border: BorderStroke? = null,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceBright,
    surfaceModifier: Modifier = Modifier,
    baseAlphaProvider: () -> Float = { 1f },
    hideSurfaceFaceProvider: () -> Boolean = { false },
    content: @Composable () -> Unit
) {
    val faceAlphaModifier = Modifier.graphicsLayer {
        alpha = if (hideSurfaceFaceProvider()) 0f else 1f
    }
    if (skeuomorphic) {
        val palette = if (isDarkSurface()) DarkPaperPalette else LightPaperPalette
        Box(
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .pageBlock(palette = palette, alphaProvider = baseAlphaProvider)
        ) {
            Surface(
                shape = shape,
                border = border,
                color = surfaceColor,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = PageBlockDepth, bottom = PageBlockDepth)
                    .then(surfaceModifier)
                    .then(faceAlphaModifier),
                content = content
            )
        }
    } else {
        Surface(
            shape = shape,
            border = border,
            color = surfaceColor,
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .then(surfaceModifier)
                .then(faceAlphaModifier),
            content = content
        )
    }
}

/**
 * 绘制纸叠书芯截面、纸页纹理线与接触暗角（AO）。
 * 静态画笔与路径仅在尺寸或明暗切换时构建一次，转场透明度在 Draw 阶段延迟读取。
 */
private fun Modifier.pageBlock(
    palette: PagePalette,
    alphaProvider: () -> Float,
    contactShadowColor: Color = Color.Black
): Modifier = this
    .clip(PageBlockShape)
    .drawWithCache {
        val depth = PageBlockDepth.toPx()
        val hair = 0.5.dp.toPx()
        val layers = 3
        val pageLineColor = palette.pageLine.copy(alpha = 0.55f)
        val aoWidth = 1.5.dp.toPx()
        val blockBrush = Brush.linearGradient(
            colors = listOf(palette.paper, palette.paperShade),
            start = Offset.Zero,
            end = Offset.Infinite
        )
        val blockOutline = PageBlockShape.createOutline(size, layoutDirection, this)
        val rimStroke = Stroke(width = 1.dp.toPx())
        val rimColor = contactShadowColor.copy(alpha = 0.08f)

        val widthMinusDepth = size.width - depth
        val heightMinusDepth = size.height - depth

        val horizontalAoBrush = Brush.horizontalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
            startX = widthMinusDepth,
            endX = widthMinusDepth + aoWidth
        )
        val verticalAoBrush = Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
            startY = heightMinusDepth,
            endY = heightMinusDepth + aoWidth
        )

        val horizontalAoTopLeft = Offset(widthMinusDepth, 0f)
        val horizontalAoSize = Size(aoWidth, heightMinusDepth + aoWidth)
        val verticalAoTopLeft = Offset(0f, heightMinusDepth)
        val verticalAoSize = Size(widthMinusDepth + aoWidth, aoWidth)

        val pageLinesPath = Path().apply {
            for (i in 1..layers) {
                val step = depth * i / (layers + 1)
                val x = widthMinusDepth + step
                moveTo(x, 0f)
                lineTo(x, heightMinusDepth)
                val y = heightMinusDepth + step
                moveTo(0f, y)
                lineTo(widthMinusDepth, y)
            }
        }
        val pageLineStroke = Stroke(width = hair)

        onDrawBehind {
            val alpha = alphaProvider().coerceIn(0f, 1f)
            if (alpha <= TRANSITION_ALPHA_EPSILON) return@onDrawBehind

            drawOutline(outline = blockOutline, brush = blockBrush, alpha = alpha)
            drawPath(path = pageLinesPath, color = pageLineColor, alpha = alpha, style = pageLineStroke)
            drawRect(
                brush = horizontalAoBrush,
                topLeft = horizontalAoTopLeft,
                size = horizontalAoSize,
                alpha = alpha
            )
            drawRect(
                brush = verticalAoBrush,
                topLeft = verticalAoTopLeft,
                size = verticalAoSize,
                alpha = alpha
            )
            drawOutline(outline = blockOutline, color = rimColor, alpha = alpha, style = rimStroke)
        }
    }

private val COVER_HIGHLIGHT_STOPS = arrayOf(
    0.00f to Color.White.copy(alpha = 0.12f),
    0.35f to Color.Transparent,
    1.00f to Color.Black.copy(alpha = 0.08f)
)

private val COVER_SPINE_STOPS = arrayOf(
    0.00f to Color.Black.copy(alpha = 0.12f),
    0.28f to Color.Black.copy(alpha = 0.26f),
    0.52f to Color.White.copy(alpha = 0.18f),
    1.00f to Color.Transparent
)

/**
 * 封面物理光影层：在封面内容之上单层绘制微覆膜高光、书脊折痕与防融边微切口线，消除多层 Box 布局开销。
 */
internal fun Modifier.coverLighting(
    coverShape: Shape,
    cutEdgeColor: Color,
    showSpineLine: Boolean = true
): Modifier = this.drawWithCache {
    val highlightBrush = Brush.linearGradient(
        colorStops = COVER_HIGHLIGHT_STOPS,
        start = Offset.Zero,
        end = Offset(size.width, size.height)
    )

    val hingeWidth = size.width * 0.10f
    val spineBrush = if (showSpineLine) {
        Brush.horizontalGradient(
            colorStops = COVER_SPINE_STOPS,
            startX = 0f,
            endX = hingeWidth
        )
    } else null

    val outline = coverShape.createOutline(size, layoutDirection, this)
    val strokeStyle = Stroke(width = 0.5.dp.toPx())
    val spineSize = if (showSpineLine) Size(hingeWidth, size.height) else Size.Zero

    onDrawWithContent {
        drawContent()
        drawRect(brush = highlightBrush)

        if (showSpineLine && spineBrush != null) {
            drawRect(brush = spineBrush, size = spineSize)
        }

        drawOutline(
            outline = outline,
            color = cutEdgeColor,
            style = strokeStyle
        )
    }
}

// endregion

// region 3. 程序化占位封面绘制与调色 (Layer 3 - Procedural Cover Renderer)

private val REFERENCE_COVER_WIDTH = 140.dp
private val COMPACT_WIDTH_THRESHOLD = 64.dp
private const val DAISAN_MARGIN_TOP_DP = 18f
private const val DAISAN_MARGIN_BOTTOM_DP = 20f
private const val DAISAN_MARGIN_START_DP = 22f
private const val DAISAN_MARGIN_END_DP = 18f
private const val DAISAN_GLYPH_CELL_RATIO = 1.12f
private const val DAISAN_FROST_ALPHA = 0.85f
private const val CJK_SCRIPT_THRESHOLD_RATIO = 0.25f
private const val LATIN_LONG_TITLE_THRESHOLD = 22
private const val LATIN_EXTRA_LONG_TITLE_THRESHOLD = 42
private const val ACADEMIC_LIGHT_BASE_SATURATION = 16f
private const val ACADEMIC_DARK_BASE_SATURATION = 20f
private const val ACADEMIC_ACCENT_SATURATION_MULTIPLIER = 1.15f
private const val ACADEMIC_MIN_SATURATION = 6
private const val ACADEMIC_MAX_SATURATION = 42
private const val ACADEMIC_ACCENT_LIGHTNESS = 56f
private const val ACADEMIC_INK_LIGHTNESS = 16f
private const val WATERMARK_LIGHT_BG_THRESHOLD = 0.30f

private val DAISAN_SHADOW_OUTER_COLOR = Color.Black.copy(alpha = 0.07f)
private val DAISAN_SHADOW_INNER_COLOR = Color.Black.copy(alpha = 0.11f)
private val DAISAN_FROST_COLOR = Color.White.copy(alpha = DAISAN_FROST_ALPHA)

private fun CacheDrawScope.drawProceduralBookCover(
    cleanTitle: String,
    firstGlyph: String,
    isCjk: Boolean,
    palette: CoverArtworkPalette,
    titleFontFamily: FontFamily,
    textMeasurer: TextMeasurer
): DrawResult {
    val widthDp = size.width / density
    val scale = (widthDp / REFERENCE_COVER_WIDTH.value).coerceAtLeast(0.25f)

    if (widthDp < COMPACT_WIDTH_THRESHOLD.value) {
        return drawCompactProceduralCover(
            cleanTitle = cleanTitle,
            isCjk = isCjk,
            scale = scale,
            palette = palette,
            titleFontFamily = titleFontFamily,
            textMeasurer = textMeasurer
        )
    }

    val watermarkSize = scaledSp(if (isCjk) 108f else 132f, scale)
    val watermarkResult = textMeasurer.measure(
        text = firstGlyph,
        style = TextStyle(
            fontFamily = titleFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = watermarkSize,
            color = palette.watermarkColor
        ),
        softWrap = false,
        maxLines = 1
    )
    val watermarkTopLeft = if (isCjk) {
        Offset(8.dp.toPx() * scale, size.height - watermarkResult.size.height)
    } else {
        Offset(
            size.width - watermarkResult.size.width - 4.dp.toPx() * scale,
            size.height - watermarkResult.size.height
        )
    }

    return if (isCjk) {
        drawDaisanVerticalCover(
            cleanTitle = cleanTitle,
            scale = scale,
            palette = palette,
            titleFontFamily = titleFontFamily,
            textMeasurer = textMeasurer,
            watermarkResult = watermarkResult,
            watermarkTopLeft = watermarkTopLeft
        )
    } else {
        drawSwissLatinCover(
            cleanTitle = cleanTitle,
            scale = scale,
            palette = palette,
            titleFontFamily = titleFontFamily,
            textMeasurer = textMeasurer,
            watermarkResult = watermarkResult,
            watermarkTopLeft = watermarkTopLeft
        )
    }
}

private fun CacheDrawScope.drawCompactProceduralCover(
    cleanTitle: String,
    isCjk: Boolean,
    scale: Float,
    palette: CoverArtworkPalette,
    titleFontFamily: FontFamily,
    textMeasurer: TextMeasurer
): DrawResult {
    val fontSize = scaledSp(if (isCjk) 22f else 20f, scale)
    if (isCjk) {
        val padH = 4.dp.toPx()
        val padV = 6.dp.toPx()
        val boxWidth = size.width * 0.76f
        val textMaxWidth = (boxWidth - padH * 2f).roundToInt().coerceAtLeast(1)
        val textResult = textMeasurer.measure(
            text = cleanTitle,
            style = TextStyle(
                fontFamily = titleFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                lineHeight = fontSize * 1.2f,
                color = palette.labelInk,
                textAlign = TextAlign.Center
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = textMaxWidth)
        )
        val boxHeight = textResult.size.height + padV * 2f
        val boxTopLeft = Offset((size.width - boxWidth) / 2f, (size.height - boxHeight) / 2f)
        val boxCorner = CornerRadius((2.dp * scale.coerceAtLeast(0.5f)).toPx())
        val textTopLeft = Offset(
            (size.width - textResult.size.width) / 2f,
            (size.height - textResult.size.height) / 2f
        )
        return onDrawBehind {
            drawRoundRect(
                color = DAISAN_FROST_COLOR,
                topLeft = boxTopLeft,
                size = Size(boxWidth, boxHeight),
                cornerRadius = boxCorner
            )
            drawText(textResult, topLeft = textTopLeft)
        }
    }

    val padH = 5.dp.toPx()
    val textMaxWidth = (size.width - padH * 2f).roundToInt().coerceAtLeast(1)
    val textResult = textMeasurer.measure(
        text = cleanTitle,
        style = TextStyle(
            fontFamily = titleFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            lineHeight = fontSize * 1.2f,
            color = palette.swissInk
        ),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = textMaxWidth)
    )
    val textTopLeft = Offset(padH, (size.height - textResult.size.height) / 2f)
    return onDrawBehind {
        drawText(textResult, topLeft = textTopLeft)
    }
}

private fun CacheDrawScope.drawDaisanVerticalCover(
    cleanTitle: String,
    scale: Float,
    palette: CoverArtworkPalette,
    titleFontFamily: FontFamily,
    textMeasurer: TextMeasurer,
    watermarkResult: TextLayoutResult,
    watermarkTopLeft: Offset
): DrawResult {
    val refHeightDp = (size.height / density) / scale
    val maxDaisanWidthDp = REFERENCE_COVER_WIDTH.value - DAISAN_MARGIN_START_DP - DAISAN_MARGIN_END_DP
    val maxDaisanHeightDp = (refHeightDp - DAISAN_MARGIN_TOP_DP - DAISAN_MARGIN_BOTTOM_DP).coerceAtLeast(40f)
    val layout = planVerticalDaisanLayout(
        title = cleanTitle,
        maxDaisanWidthDp = maxDaisanWidthDp,
        maxDaisanHeightDp = maxDaisanHeightDp
    )
    val glyphSize = scaledSp(layout.glyphSizeDp, scale)
    val cellSizePx = layout.cellSizeDp.dp.toPx() * scale
    val glyphGapPx = layout.glyphGapDp.dp.toPx() * scale
    val colGapPx = layout.colGapDp.dp.toPx() * scale
    val padHPx = layout.padHorizontalDp.dp.toPx() * scale
    val padVPx = layout.padVerticalDp.dp.toPx() * scale
    val cornerPx = (2.dp * scale).toPx()

    val topPadPx = DAISAN_MARGIN_TOP_DP.dp.toPx() * scale
    val endPadPx = DAISAN_MARGIN_END_DP.dp.toPx() * scale

    val maxRowsInCol = layout.columns.maxOfOrNull { it.size } ?: 1
    val numCols = layout.columns.size.coerceAtLeast(1)
    val contentWidthPx = numCols * cellSizePx + (numCols - 1) * colGapPx
    val contentHeightPx = maxRowsInCol * cellSizePx + (maxRowsInCol - 1).coerceAtLeast(0) * glyphGapPx
    val boxWidthPx = contentWidthPx + padHPx * 2f
    val boxHeightPx = contentHeightPx + padVPx * 2f
    val boxTopLeft = Offset(size.width - endPadPx - boxWidthPx, topPadPx)
    val boxSize = Size(boxWidthPx, boxHeightPx)
    val boxCorner = CornerRadius(cornerPx)

    val shadowOuterTopLeft = boxTopLeft + Offset(0f, 1.5.dp.toPx() * scale)
    val shadowInnerTopLeft = boxTopLeft + Offset(0f, 0.75.dp.toPx() * scale)

    val glyphStyle = TextStyle(
        fontFamily = titleFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = glyphSize,
        color = palette.labelInk,
        textAlign = TextAlign.Center
    )
    val measuredGlyphs = HashMap<String, TextLayoutResult>(cleanTitle.length.coerceAtLeast(4))
    val measuredList = ArrayList<MeasuredVerticalGlyph>(cleanTitle.length.coerceAtLeast(1))
    val contentStartX = boxTopLeft.x + padHPx
    val contentStartY = boxTopLeft.y + padVPx

    var visualCol = 0
    for (colIndex in layout.columns.lastIndex downTo 0) {
        val colLeft = contentStartX + visualCol * (cellSizePx + colGapPx)
        val colGlyphs = layout.columns[colIndex]
        for (rowIndex in colGlyphs.indices) {
            val glyph = colGlyphs[rowIndex]
            val cellTop = contentStartY + rowIndex * (cellSizePx + glyphGapPx)
            val cellCenterX = colLeft + cellSizePx / 2f
            val cellCenterY = cellTop + cellSizePx / 2f
            val res = if (glyph.mode != VerticalGlyphMode.VerticalColon && glyph.mode != VerticalGlyphMode.VerticalSemicolon) {
                measuredGlyphs.getOrPut(glyph.text) {
                    textMeasurer.measure(
                        text = glyph.text,
                        style = glyphStyle,
                        softWrap = false,
                        maxLines = 1
                    )
                }
            } else {
                null
            }

            val drawX: Float
            val drawY: Float
            when (glyph.mode) {
                VerticalGlyphMode.UpperRightOffset -> {
                    drawX = cellCenterX - (res?.size?.width ?: 0) / 2f + cellSizePx * 0.20f
                    drawY = cellCenterY - (res?.size?.height ?: 0) / 2f - cellSizePx * 0.22f
                }
                VerticalGlyphMode.Rotate90, VerticalGlyphMode.Upright -> {
                    drawX = cellCenterX - (res?.size?.width ?: 0) / 2f
                    drawY = cellCenterY - (res?.size?.height ?: 0) / 2f
                }
                else -> {
                    drawX = cellCenterX
                    drawY = cellCenterY
                }
            }
            measuredList.add(MeasuredVerticalGlyph(cellCenterX, cellCenterY, drawX, drawY, glyph, res))
        }
        visualCol++
    }

    return onDrawBehind {
        drawText(watermarkResult, topLeft = watermarkTopLeft)
        drawRoundRect(color = DAISAN_SHADOW_OUTER_COLOR, topLeft = shadowOuterTopLeft, size = boxSize, cornerRadius = boxCorner)
        drawRoundRect(color = DAISAN_SHADOW_INNER_COLOR, topLeft = shadowInnerTopLeft, size = boxSize, cornerRadius = boxCorner)
        drawRoundRect(color = DAISAN_FROST_COLOR, topLeft = boxTopLeft, size = boxSize, cornerRadius = boxCorner)

        val punctRadius = cellSizePx * 0.085f
        val punctDy = cellSizePx * 0.16f
        for (index in 0 until measuredList.size) {
            val item = measuredList[index]
            when (item.glyph.mode) {
                VerticalGlyphMode.VerticalColon -> {
                    val cx = item.centerX
                    val cy = item.centerY
                    drawCircle(color = palette.labelInk, radius = punctRadius, center = Offset(cx, cy - punctDy))
                    drawCircle(color = palette.labelInk, radius = punctRadius, center = Offset(cx, cy + punctDy))
                }
                VerticalGlyphMode.VerticalSemicolon -> {
                    val cx = item.centerX
                    val cy = item.centerY
                    drawCircle(color = palette.labelInk, radius = punctRadius, center = Offset(cx, cy - punctDy))
                    val lowerY = cy + punctDy * 0.85f
                    drawCircle(color = palette.labelInk, radius = punctRadius, center = Offset(cx, lowerY))
                    drawLine(
                        color = palette.labelInk,
                        start = Offset(cx + punctRadius * 0.35f, lowerY),
                        end = Offset(cx - punctRadius * 0.9f, lowerY + punctRadius * 1.9f),
                        strokeWidth = punctRadius * 1.15f,
                        cap = StrokeCap.Round
                    )
                }
                VerticalGlyphMode.Rotate90 -> {
                    val res = item.textResult ?: continue
                    val center = Offset(item.centerX, item.centerY)
                    withTransform({ rotate(90f, pivot = center) }) {
                        drawText(res, topLeft = Offset(item.drawX, item.drawY))
                    }
                }
                VerticalGlyphMode.UpperRightOffset, VerticalGlyphMode.Upright -> {
                    val res = item.textResult ?: continue
                    drawText(res, topLeft = Offset(item.drawX, item.drawY))
                }
            }
        }
    }
}

private fun CacheDrawScope.drawSwissLatinCover(
    cleanTitle: String,
    scale: Float,
    palette: CoverArtworkPalette,
    titleFontFamily: FontFamily,
    textMeasurer: TextMeasurer,
    watermarkResult: TextLayoutResult,
    watermarkTopLeft: Offset
): DrawResult {
    val titleSize = scaledSp(
        when {
            cleanTitle.length > LATIN_EXTRA_LONG_TITLE_THRESHOLD -> 12.5f
            cleanTitle.length > LATIN_LONG_TITLE_THRESHOLD -> 14.5f
            else -> 17f
        },
        scale
    )
    val padH = 18.dp.toPx() * scale
    val padTop = 26.dp.toPx() * scale
    val ruleWidth = 28.dp.toPx() * scale
    val ruleHeight = 1.6.dp.toPx() * scale
    val gapAfterRule = 10.dp.toPx() * scale
    val textMaxWidth = (size.width - padH * 2f).roundToInt().coerceAtLeast(1)
    val titleResult = textMeasurer.measure(
        text = cleanTitle,
        style = TextStyle(
            fontFamily = titleFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = titleSize,
            lineHeight = titleSize * 1.25f,
            color = palette.swissInk
        ),
        maxLines = 7,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = textMaxWidth)
    )
    val ruleTopLeft = Offset(padH, padTop)
    val ruleSize = Size(ruleWidth, ruleHeight)
    val titleTopLeft = Offset(padH, padTop + ruleHeight + gapAfterRule)

    return onDrawBehind {
        drawText(watermarkResult, topLeft = watermarkTopLeft)
        drawRect(color = palette.ruleColor, topLeft = ruleTopLeft, size = ruleSize)
        drawText(titleResult, topLeft = titleTopLeft)
    }
}

private fun CacheDrawScope.scaledSp(refDp: Float, scale: Float) = (refDp * scale).dp.toSp()

internal data class CoverArtworkPalette(
    val background: Color,
    val labelInk: Color,
    val swissInk: Color,
    val watermarkColor: Color,
    val ruleColor: Color
)

internal fun hslToColor(hueDegrees: Float, saturationPercent: Float, lightnessPercent: Float): Color {
    val h = ((hueDegrees % 360f) + 360f) % 360f
    val s = (saturationPercent / 100f).coerceIn(0f, 1f)
    val l = (lightnessPercent / 100f).coerceIn(0f, 1f)
    val a = s * minOf(l, 1f - l)
    fun channel(n: Int): Float {
        val k = (n + h / 30f) % 12f
        return (l - a * maxOf(minOf(k - 3f, 9f - k, 1f), -1f)).coerceIn(0f, 1f)
    }
    return Color(red = channel(0), green = channel(8), blue = channel(4))
}

internal fun generateAcademicCoverPalette(title: String, isDark: Boolean): CoverArtworkPalette {
    val hue = ((title.hashCode() and Int.MAX_VALUE) % 360).toFloat()
    val baseS = if (isDark) ACADEMIC_DARK_BASE_SATURATION else ACADEMIC_LIGHT_BASE_SATURATION
    val s = kotlin.math.round(baseS * ACADEMIC_ACCENT_SATURATION_MULTIPLIER)
        .toInt()
        .coerceIn(ACADEMIC_MIN_SATURATION, ACADEMIC_MAX_SATURATION)
        .toFloat()
    val background = hslToColor(hue, s, ACADEMIC_ACCENT_LIGHTNESS)
    val labelInk = hslToColor(hue, minOf(s + 4f, 24f), ACADEMIC_INK_LIGHTNESS)
    val watermarkColor = if (background.luminance() > WATERMARK_LIGHT_BG_THRESHOLD) {
        Color.Black.copy(alpha = 0.075f)
    } else {
        Color.White.copy(alpha = 0.085f)
    }
    return CoverArtworkPalette(
        background = background,
        labelInk = labelInk,
        swissInk = Color.White,
        watermarkColor = watermarkColor,
        ruleColor = Color.White.copy(alpha = 0.38f)
    )
}

@Composable
private fun rememberCoverArtworkPalette(title: String, isDark: Boolean): CoverArtworkPalette =
    remember(title, isDark) { generateAcademicCoverPalette(title, isDark) }

// endregion

// region 4. 纵向排版算法与文字度量 (Layer 4 - Typography & Layout Engine)

internal enum class VerticalGlyphMode {
    Upright,
    Rotate90,
    UpperRightOffset,
    VerticalColon,
    VerticalSemicolon
}

internal data class VerticalPresentationGlyph(
    val text: String,
    val mode: VerticalGlyphMode = VerticalGlyphMode.Upright
)

private class MeasuredVerticalGlyph(
    val centerX: Float,
    val centerY: Float,
    val drawX: Float,
    val drawY: Float,
    val glyph: VerticalPresentationGlyph,
    val textResult: TextLayoutResult? = null
)

// Normalize ASCII/halfwidth punctuation into bundled source_han_serif_bold glyphs so vertical rotation never hits missing U+FE10..U+FE4F codepoints.
private val VERTICAL_GLYPH_RULES: Map<String, VerticalPresentationGlyph> = mapOf(
    "：" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    ":" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    "‥" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    "；" to VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon),
    ";" to VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon),
    "，" to VerticalPresentationGlyph("，", VerticalGlyphMode.UpperRightOffset),
    "," to VerticalPresentationGlyph("，", VerticalGlyphMode.UpperRightOffset),
    "、" to VerticalPresentationGlyph("、", VerticalGlyphMode.UpperRightOffset),
    "。" to VerticalPresentationGlyph("。", VerticalGlyphMode.UpperRightOffset),
    "!" to VerticalPresentationGlyph("！", VerticalGlyphMode.Upright),
    "?" to VerticalPresentationGlyph("？", VerticalGlyphMode.Upright),
    "（" to VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90),
    "(" to VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90),
    "）" to VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90),
    ")" to VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90),
    "［" to VerticalPresentationGlyph("［", VerticalGlyphMode.Rotate90),
    "[" to VerticalPresentationGlyph("［", VerticalGlyphMode.Rotate90),
    "］" to VerticalPresentationGlyph("］", VerticalGlyphMode.Rotate90),
    "]" to VerticalPresentationGlyph("］", VerticalGlyphMode.Rotate90),
    "｛" to VerticalPresentationGlyph("｛", VerticalGlyphMode.Rotate90),
    "{" to VerticalPresentationGlyph("｛", VerticalGlyphMode.Rotate90),
    "｝" to VerticalPresentationGlyph("｝", VerticalGlyphMode.Rotate90),
    "}" to VerticalPresentationGlyph("｝", VerticalGlyphMode.Rotate90),
    "“" to VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90),
    "”" to VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90),
    "‘" to VerticalPresentationGlyph("『", VerticalGlyphMode.Rotate90),
    "’" to VerticalPresentationGlyph("』", VerticalGlyphMode.Rotate90),
    "「" to VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90),
    "」" to VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90),
    "『" to VerticalPresentationGlyph("『", VerticalGlyphMode.Rotate90),
    "』" to VerticalPresentationGlyph("』", VerticalGlyphMode.Rotate90),
    "《" to VerticalPresentationGlyph("《", VerticalGlyphMode.Rotate90),
    "》" to VerticalPresentationGlyph("》", VerticalGlyphMode.Rotate90),
    "〈" to VerticalPresentationGlyph("〈", VerticalGlyphMode.Rotate90),
    "〉" to VerticalPresentationGlyph("〉", VerticalGlyphMode.Rotate90),
    "【" to VerticalPresentationGlyph("【", VerticalGlyphMode.Rotate90),
    "】" to VerticalPresentationGlyph("】", VerticalGlyphMode.Rotate90),
    "〔" to VerticalPresentationGlyph("〔", VerticalGlyphMode.Rotate90),
    "〕" to VerticalPresentationGlyph("〕", VerticalGlyphMode.Rotate90),
    "—" to VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90),
    "─" to VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90),
    "–" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "－" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "-" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "…" to VerticalPresentationGlyph("…", VerticalGlyphMode.Rotate90),
    "〜" to VerticalPresentationGlyph("〜", VerticalGlyphMode.Rotate90),
    "～" to VerticalPresentationGlyph("～", VerticalGlyphMode.Rotate90),
    "~" to VerticalPresentationGlyph("～", VerticalGlyphMode.Rotate90),
    "ー" to VerticalPresentationGlyph("ー", VerticalGlyphMode.Rotate90),
    "／" to VerticalPresentationGlyph("／", VerticalGlyphMode.Rotate90),
    "/" to VerticalPresentationGlyph("／", VerticalGlyphMode.Rotate90)
)

private fun firstUnicodeGlyph(text: String): String =
    if (text.isEmpty()) "" else String(Character.toChars(text.codePointAt(0)))

internal fun splitUnicodeGlyphs(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val result = ArrayList<String>(text.length)
    var index = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        result.add(String(Character.toChars(cp)))
        index += Character.charCount(cp)
    }
    return result
}

internal fun isCjkBookTitle(title: String): Boolean {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return true
    var totalCount = 0
    var cjkCount = 0
    var index = 0
    while (index < trimmed.length) {
        val cp = trimmed.codePointAt(index)
        index += Character.charCount(cp)
        if (Character.isWhitespace(cp)) continue
        totalCount++
        if (isCjkCodePoint(cp)) cjkCount++
    }
    if (totalCount == 0) return true
    return cjkCount >= kotlin.math.max(1f, totalCount * CJK_SCRIPT_THRESHOLD_RATIO)
}

private fun isCjkCodePoint(cp: Int): Boolean =
    cp in 0x4E00..0x9FFF ||
        cp in 0x3400..0x4DBF ||
        cp in 0xF900..0xFAFF ||
        cp in 0x20000..0x2EBFF ||
        cp in 0x3000..0x303F ||
        cp in 0x3040..0x309F ||
        cp in 0x30A0..0x30FF ||
        cp in 0x31F0..0x31FF ||
        cp in 0xAC00..0xD7AF ||
        cp in 0x1100..0x11FF ||
        cp in 0x3130..0x318F ||
        cp in 0xFF01..0xFF60

internal fun toVerticalPresentationGlyph(glyph: String): VerticalPresentationGlyph =
    VERTICAL_GLYPH_RULES[glyph] ?: VerticalPresentationGlyph(text = glyph, mode = VerticalGlyphMode.Upright)

internal data class VerticalDaisanLayout(
    val columns: List<List<VerticalPresentationGlyph>>,
    val glyphSizeDp: Float,
    val cellSizeDp: Float,
    val glyphGapDp: Float,
    val colGapDp: Float,
    val padHorizontalDp: Float,
    val padVerticalDp: Float
)

private data class VerticalDaisanTier(
    val glyphSizeDp: Float,
    val glyphGapDp: Float,
    val colGapDp: Float,
    val preferredMaxRows: Int,
    val padHorizontalDp: Float,
    val padVerticalDp: Float
)

private val STATIC_DAISAN_TIERS = listOf(
    VerticalDaisanTier(13.8f, 3.5f, 5.0f, 6, 9f, 12f),
    VerticalDaisanTier(12.6f, 2.5f, 4.5f, 8, 8f, 11f),
    VerticalDaisanTier(11.2f, 2.0f, 3.5f, 10, 7f, 10f),
    VerticalDaisanTier(9.8f, 1.6f, 2.8f, 12, 6.5f, 9f),
    VerticalDaisanTier(8.4f, 1.2f, 2.2f, 14, 6f, 8f),
    VerticalDaisanTier(7.2f, 1.0f, 1.8f, 16, 5.5f, 7f)
)
private val SHORT_TITLE_TIER = VerticalDaisanTier(15f, 3.5f, 5.0f, 6, 9f, 12f)

internal fun planVerticalDaisanLayout(
    title: String,
    maxDaisanWidthDp: Float = 100f,
    maxDaisanHeightDp: Float = 160f
): VerticalDaisanLayout {
    val glyphs = splitUnicodeGlyphs(title.trim())
        .filterNot { it.isBlank() }
        .map(::toVerticalPresentationGlyph)
        .ifEmpty { listOf(VerticalPresentationGlyph("?")) }

    val startTier = if (glyphs.size <= 6) 0 else 1
    for (i in startTier until STATIC_DAISAN_TIERS.size) {
        val tier = if (i == 0 && glyphs.size <= 4) SHORT_TITLE_TIER else STATIC_DAISAN_TIERS[i]
        val cellSize = tier.glyphSizeDp * DAISAN_GLYPH_CELL_RATIO
        val availH = (maxDaisanHeightDp - tier.padVerticalDp * 2f).coerceAtLeast(cellSize)
        val availW = (maxDaisanWidthDp - tier.padHorizontalDp * 2f).coerceAtLeast(cellSize)
        val maxRowsByHeight = kotlin.math.floor((availH + tier.glyphGapDp) / (cellSize + tier.glyphGapDp))
            .toInt()
            .coerceAtLeast(1)

        val preferredRows = minOf(tier.preferredMaxRows, maxRowsByHeight)
        val preferredCols = kotlin.math.ceil(glyphs.size / preferredRows.toFloat()).toInt()
        val preferredWidth = preferredCols * cellSize + (preferredCols - 1) * tier.colGapDp
        if (preferredWidth <= availW) {
            return VerticalDaisanLayout(
                columns = glyphs.chunked(preferredRows),
                glyphSizeDp = tier.glyphSizeDp,
                cellSizeDp = cellSize,
                glyphGapDp = tier.glyphGapDp,
                colGapDp = tier.colGapDp,
                padHorizontalDp = tier.padHorizontalDp,
                padVerticalDp = tier.padVerticalDp
            )
        }

        if (i == STATIC_DAISAN_TIERS.lastIndex) {
            val fullCols = kotlin.math.ceil(glyphs.size / maxRowsByHeight.toFloat()).toInt()
            val fullWidth = fullCols * cellSize + (fullCols - 1) * tier.colGapDp
            if (fullWidth <= availW) {
                return VerticalDaisanLayout(
                    columns = glyphs.chunked(maxRowsByHeight),
                    glyphSizeDp = tier.glyphSizeDp,
                    cellSizeDp = cellSize,
                    glyphGapDp = tier.glyphGapDp,
                    colGapDp = tier.colGapDp,
                    padHorizontalDp = tier.padHorizontalDp,
                    padVerticalDp = tier.padVerticalDp
                )
            }
            val aspectRatio = availW / availH
            val colsEstimate = kotlin.math.ceil(kotlin.math.sqrt(glyphs.size.toDouble() * aspectRatio))
                .toInt()
                .coerceAtLeast(1)
            val rowsEstimate = kotlin.math.ceil(glyphs.size / colsEstimate.toFloat())
                .toInt()
                .coerceAtLeast(1)
            val fitCellW = (availW - (colsEstimate - 1) * 1.2f) / colsEstimate
            val fitCellH = (availH - (rowsEstimate - 1) * 1.0f) / rowsEstimate
            val fittedCell = minOf(fitCellW, fitCellH).coerceAtLeast(4f)
            return VerticalDaisanLayout(
                columns = glyphs.chunked(rowsEstimate),
                glyphSizeDp = fittedCell / DAISAN_GLYPH_CELL_RATIO,
                cellSizeDp = fittedCell,
                glyphGapDp = 1.0f,
                colGapDp = 1.2f,
                padHorizontalDp = tier.padHorizontalDp,
                padVerticalDp = tier.padVerticalDp
            )
        }
    }
    return VerticalDaisanLayout(listOf(glyphs), 15f, 15f * DAISAN_GLYPH_CELL_RATIO, 3.5f, 5f, 9f, 12f)
}

// endregion
