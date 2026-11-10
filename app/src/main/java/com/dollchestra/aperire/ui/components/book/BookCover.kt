package com.dollchestra.aperire.ui.components.book

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.navigation.bookCoverSharedBounds
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * 封面模糊底板遮罩风格，支持阅读器全局暗化与详情页垂直表面渐变。
 */
sealed interface CoverBlurScrim {
    data class ReaderDark(
        val dimColor: Color = Color.Black,
        val dimAlpha: Float = 0.65f
    ) : CoverBlurScrim

    data class HeroGradient(
        val surfaceColor: Color
    ) : CoverBlurScrim
}

/**
 * 封面高斯模糊背景底板。
 * 针对 Android 12+ (minSdk=31) 采用系统级 GPU 硬件加速的 Modifier.blur()，
 * 并支持直接消费 Coil 3 本地封面文件句柄或现有 ImageBitmap。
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
    imageAlpha: Float = 0.85f,
    isPreblurred: Boolean = false
) {
    val context = LocalContext.current
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surface)) {
        val hasCover = coverFile != null || coverBitmap != null
        if (hasCover) {
            val blurModifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .then(if (!isPreblurred && blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                .graphicsLayer { alpha = imageAlpha }

            if (coverFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(coverFile)
                        .crossfade(true)
                        .build(),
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
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        scrim.surfaceColor.copy(alpha = 0.50f),
                                        scrim.surfaceColor.copy(alpha = 0.15f),
                                        scrim.surfaceColor.copy(alpha = 0.65f),
                                        scrim.surfaceColor
                                    )
                                )
                            )
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.2f),
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
            )
        }
    }
}

val PageBlockDepth: Dp = 3.dp

/** 书芯外轮廓：左/上被封面遮盖，右/下与封面保持同心倒角。 */
val PageBlockShape = RoundedCornerShape(
    topStart = 1.dp,
    topEnd = 3.dp,
    bottomEnd = 3.dp,
    bottomStart = 2.dp
)

private data class PagePalette(
    val paper: Color,
    val paperShade: Color,
    val pageLine: Color
)

@Composable
private fun rememberPagePalette(): PagePalette {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(isDark) {
        if (isDark) {
            PagePalette(
                paper = Color(0xFF2A2721),
                paperShade = Color(0xFF1B1915),
                pageLine = Color(0xFF4A453A)
            )
        } else {
            PagePalette(
                paper = Color(0xFFF7F2E7),
                paperShade = Color(0xFFDDD3B8),
                pageLine = Color(0xFFC9BE9E)
            )
        }
    }
}

/**
 * 绘制纸叠书芯截面底色、纸页纹理线与封面在书芯上的接触暗角（AO）。
 * [alpha] 支持在转场临近落地时平滑过渡书芯的不透明度。
 */
private fun Modifier.pageBlock(palette: PagePalette, alpha: Float = 1f): Modifier = this
    .clip(PageBlockShape)
    .background(
        brush = Brush.linearGradient(
            colors = listOf(
                palette.paper.copy(alpha = palette.paper.alpha * alpha),
                palette.paperShade.copy(alpha = palette.paperShade.alpha * alpha)
            ),
            start = Offset.Zero,
            end = Offset.Infinite
        ),
        shape = PageBlockShape
    )
    .drawWithCache {
        val depth = PageBlockDepth.toPx()
        val hair = 0.5.dp.toPx()
        val layers = 3
        val pageLineColor = palette.pageLine.copy(alpha = 0.55f * alpha)
        val aoWidth = 1.5.dp.toPx()

        val horizontalAoBrush = Brush.horizontalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f * alpha), Color.Transparent),
            startX = size.width - depth,
            endX = size.width - depth + aoWidth
        )
        val verticalAoBrush = Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f * alpha), Color.Transparent),
            startY = size.height - depth,
            endY = size.height - depth + aoWidth
        )

        val verticalLines = Array(layers) { i ->
            val x = size.width - depth + depth * (i + 1) / (layers + 1)
            Offset(x, 0f) to Offset(x, size.height - depth)
        }
        val horizontalLines = Array(layers) { i ->
            val y = size.height - depth + depth * (i + 1) / (layers + 1)
            Offset(0f, y) to Offset(size.width - depth, y)
        }

        onDrawBehind {
            for (line in verticalLines) {
                drawLine(
                    color = pageLineColor,
                    start = line.first,
                    end = line.second,
                    strokeWidth = hair
                )
            }
            for (line in horizontalLines) {
                drawLine(
                    color = pageLineColor,
                    start = line.first,
                    end = line.second,
                    strokeWidth = hair
                )
            }

            drawRect(
                brush = horizontalAoBrush,
                topLeft = Offset(size.width - depth, 0f),
                size = Size(aoWidth, size.height - depth + aoWidth)
            )
            drawRect(
                brush = verticalAoBrush,
                topLeft = Offset(0f, size.height - depth),
                size = Size(size.width - depth + aoWidth, aoWidth)
            )
        }
    }

/**
 * 封面物理光影层：在封面内容之上单层绘制微覆膜高光、书脊折痕与防融边微切口线，消除多层 Box 布局开销。
 */
internal fun Modifier.coverLighting(
    coverShape: Shape,
    cutEdgeColor: Color,
    showSpineLine: Boolean = true
): Modifier = this.drawWithCache {
    val highlightBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color.White.copy(alpha = 0.12f),
            0.35f to Color.Transparent,
            1.00f to Color.Black.copy(alpha = 0.08f)
        ),
        start = Offset.Zero,
        end = Offset(size.width, size.height)
    )

    val hingeWidth = size.width * 0.10f
    val spineBrush = if (showSpineLine) {
        Brush.horizontalGradient(
            colorStops = arrayOf(
                0.00f to Color.Black.copy(alpha = 0.12f),
                0.28f to Color.Black.copy(alpha = 0.26f),
                0.52f to Color.White.copy(alpha = 0.18f),
                1.00f to Color.Transparent
            ),
            startX = 0f,
            endX = hingeWidth
        )
    } else null

    val outline = coverShape.createOutline(size, layoutDirection, this)
    val strokeStyle = Stroke(width = 0.5.dp.toPx())

    onDrawWithContent {
        drawContent()

        drawRect(brush = highlightBrush)

        if (showSpineLine && spineBrush != null) {
            drawRect(
                brush = spineBrush,
                size = Size(hingeWidth, size.height)
            )
        }

        drawOutline(
            outline = outline,
            color = cutEdgeColor,
            style = strokeStyle
        )
    }
}

private data class LiteraryCoverPalette(
    val background: Color,
    val backgroundGradientEnd: Color,
    val primaryText: Color,
    val accentBorder: Color,
    val obiBackground: Color,
    val obiText: Color
)

@Composable
private fun rememberLiteraryCoverPalette(title: String): LiteraryCoverPalette {
    val palettes = remember {
        listOf(
            LiteraryCoverPalette(
                background = Color(0xFF1E293B),
                backgroundGradientEnd = Color(0xFF131B27),
                primaryText = Color(0xFFF1F5F9),
                accentBorder = Color(0xFF94A3B8).copy(alpha = 0.45f),
                obiBackground = Color(0xFF0F172A).copy(alpha = 0.85f),
                obiText = Color(0xFFCBD5E1)
            ),
            LiteraryCoverPalette(
                background = Color(0xFF3B1824),
                backgroundGradientEnd = Color(0xFF260F17),
                primaryText = Color(0xFFFDF2F8),
                accentBorder = Color(0xFFF472B6).copy(alpha = 0.40f),
                obiBackground = Color(0xFF240D15).copy(alpha = 0.85f),
                obiText = Color(0xFFFBCFE8)
            ),
            LiteraryCoverPalette(
                background = Color(0xFF1B2E24),
                backgroundGradientEnd = Color(0xFF111E17),
                primaryText = Color(0xFFF0FDF4),
                accentBorder = Color(0xFF86EFAC).copy(alpha = 0.40f),
                obiBackground = Color(0xFF0D1712).copy(alpha = 0.85f),
                obiText = Color(0xFFBBF7D0)
            ),
            LiteraryCoverPalette(
                background = Color(0xFF22201E),
                backgroundGradientEnd = Color(0xFF171513),
                primaryText = Color(0xFFFEF3C7),
                accentBorder = Color(0xFFFCD34D).copy(alpha = 0.40f),
                obiBackground = Color(0xFF151412).copy(alpha = 0.88f),
                obiText = Color(0xFFFDE68A)
            ),
            LiteraryCoverPalette(
                background = Color(0xFF2D3748),
                backgroundGradientEnd = Color(0xFF1A202C),
                primaryText = Color(0xFFEDF2F7),
                accentBorder = Color(0xFFCBD5E0).copy(alpha = 0.45f),
                obiBackground = Color(0xFF1A202C).copy(alpha = 0.85f),
                obiText = Color(0xFFE2E8F0)
            )
        )
    }
    val hash = abs(title.hashCode())
    return palettes[hash % palettes.size]
}

/**
 * 校验并解析本地私有沙箱中存在的书籍封面文件句柄。
 */
fun resolveCoverFile(
    context: Context,
    @Suppress("UNUSED_PARAMETER") bookId: Long?,
    coverPath: String?,
    bookUuid: String? = null
): java.io.File? {
    val candidateKeys = listOfNotNull(
        coverPath?.takeIf { it.isNotBlank() },
        bookUuid?.takeIf { it.isNotBlank() }?.let { BookStorageHelper.resolveCoverRelativePath(it) }
    ).distinct()
    return candidateKeys.firstNotNullOfOrNull { relativePath ->
        val file = java.io.File(context.filesDir, relativePath)
        if (file.isFile && file.length() > 0L) file else null
    }
}

/**
 * 预热封面位图至 Coil 内存缓存。
 */
fun preloadBookCovers(context: Context, files: List<File>) {
    if (files.isEmpty()) return
    val appContext = context.applicationContext
    val imageLoader = appContext.imageLoader
    for (file in files) {
        val request = ImageRequest.Builder(appContext)
            .data(file)
            .build()
        imageLoader.enqueue(request)
    }
}

/**
 * 书皮表面渲染层，承载封面位图或古典文库本占位排版，并叠加防融边微切口线与装订折痕。
 */
@Composable
fun BookCoverArtwork(
    title: String,
    totalChapters: Int,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    shape: Shape = bookCoverShape(true),
    showSpineLine: Boolean = true
) {
    val context = LocalContext.current
    val coverFile = remember(bookId, coverPath) {
        resolveCoverFile(context, bookId, coverPath)
    }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cutEdgeColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    if (coverFile != null) {
        Box(
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .clip(shape)
                .coverLighting(shape, cutEdgeColor, showSpineLine)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(coverFile)
                    .crossfade(true)
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val palette = rememberLiteraryCoverPalette(title)

    Box(
        modifier = modifier
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.background,
                        palette.backgroundGradientEnd
                    )
                )
            )
            .coverLighting(shape, cutEdgeColor, showSpineLine)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .border(
                    width = 1.dp,
                    color = palette.accentBorder,
                    shape = RoundedCornerShape(2.dp)
                )
                .padding(2.5.dp)
                .border(
                    width = 0.5.dp,
                    color = palette.accentBorder.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(1.dp)
                )
                .padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 22.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .border(
                            width = 0.75.dp,
                            color = palette.accentBorder.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .background(palette.accentBorder.copy(alpha = 0.12f))
                ) {
                    Text(
                        text = title.take(1),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryText,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    lineHeight = 15.sp,
                    letterSpacing = 0.25.sp
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(palette.obiBackground)
                .border(
                    width = 0.5.dp,
                    color = palette.accentBorder.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(0.dp)
                )
                .padding(horizontal = 6.dp, vertical = 3.5.dp)
        ) {
            Text(
                text = stringResource(R.string.book_total_chapters, totalChapters),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = palette.obiText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 10.sp
            )
        }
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
    shape: Shape = bookCoverShape(skeuomorphic),
    elevation: Dp = if (skeuomorphic) 0.dp else 2.dp,
    border: androidx.compose.foundation.BorderStroke? = null
) {
    BookCover(
        title = book.title,
        totalChapters = book.totalChapters,
        modifier = modifier,
        bookId = book.id,
        coverPath = book.coverPath,
        skeuomorphic = skeuomorphic,
        isOpeningAsCover = isOpeningAsCover,
        shape = shape,
        elevation = elevation,
        border = border
    )
}

/**
 * 通用物理封面展台容器：
 * 根据 [skeuomorphic] 自动渲染 3.dp 纸叠书芯（[PageBlockDepth]）与双层环境光/聚光阴影，
 * 或退化为扁平带阴影的悬浮 [Surface]。单书封面与分组多封面拼贴共享此物理底座。
 * [baseAlpha] 控制原位阴影与书芯底座的渐变凝聚不透明度，在转场飞行接近落位时实现平滑吸附。
 */
@Composable
fun BookCoverStage(
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = bookCoverShape(skeuomorphic),
    elevation: Dp = if (skeuomorphic) 0.dp else 2.dp,
    border: androidx.compose.foundation.BorderStroke? = null,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceBright,
    surfaceModifier: Modifier = Modifier,
    baseAlpha: Float = 1f,
    content: @Composable () -> Unit
) {
    if (skeuomorphic) {
        val palette = rememberPagePalette()
        val stageModifier = if (baseAlpha > 0.001f) {
            modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .shadow(
                    elevation = 6.dp * baseAlpha,
                    shape = PageBlockShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.22f * baseAlpha),
                    spotColor = Color.Black.copy(alpha = 0.30f * baseAlpha)
                )
                .pageBlock(palette, alpha = baseAlpha)
        } else {
            modifier.aspectRatio(BUNKOBON_ASPECT_RATIO)
        }
        Box(
            modifier = stageModifier
        ) {
            Surface(
                shape = shape,
                tonalElevation = 1.dp,
                border = border,
                color = surfaceColor,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = PageBlockDepth, bottom = PageBlockDepth)
                    .then(surfaceModifier),
                content = content
            )
        }
    } else {
        Surface(
            shape = shape,
            shadowElevation = elevation * baseAlpha,
            tonalElevation = 2.dp,
            border = border,
            color = surfaceColor,
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .then(surfaceModifier),
            content = content
        )
    }
}

/**
 * 基础元数据重载版本，用于详情页 Hero 展示或独立预览。
 */
@Composable
fun BookCover(
    title: String,
    totalChapters: Int,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    skeuomorphic: Boolean = true,
    isOpeningAsCover: Boolean = false,
    shape: Shape = bookCoverShape(skeuomorphic),
    elevation: Dp = if (skeuomorphic) 0.dp else 2.dp,
    border: androidx.compose.foundation.BorderStroke? = null
) {
    val activeTransition = LocalActiveCoverTransition.current
    val baseAlpha = if (isOpeningAsCover && bookId != null && activeTransition != null && activeTransition.bookId == bookId) {
        activeTransition.baseAlpha
    } else {
        1f
    }

    val coverSharedModifier = if (bookId != null) {
        Modifier.bookCoverSharedBounds(
            bookId = bookId,
            coverShape = shape,
            isOpeningAsCover = isOpeningAsCover
        )
    } else {
        Modifier
    }

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = shape,
        elevation = elevation,
        border = border,
        surfaceModifier = coverSharedModifier,
        baseAlpha = baseAlpha
    ) {
        BookCoverArtwork(
            title = title,
            totalChapters = totalChapters,
            bookId = bookId,
            coverPath = coverPath,
            shape = shape,
            showSpineLine = skeuomorphic,
            modifier = Modifier.fillMaxSize()
        )
    }
}

