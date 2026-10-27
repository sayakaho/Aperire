package com.dollchestra.aperire.ui.components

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
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.motion.bookCoverSharedBounds
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.theme.bookCoverShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

private const val COVER_CACHE_MAX_SIZE = 60
private const val PREBLUR_WIDTH = 36
private const val PREBLUR_HEIGHT = 54
private const val COVER_TARGET_WIDTH = 380
private const val COVER_TARGET_HEIGHT = 540

internal val coverMemoryCache = LruCache<String, ImageBitmap>(COVER_CACHE_MAX_SIZE)

internal fun fastBoxBlur(bitmap: Bitmap, radius: Int = 2) {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0 || radius <= 0) return

    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val div = radius + radius + 1

    val r = IntArray(w * h)
    val g = IntArray(w * h)
    val b = IntArray(w * h)

    for (y in 0 until h) {
        var rSum = 0
        var gSum = 0
        var bSum = 0
        val yi = y * w

        for (i in -radius..radius) {
            val p = pix[yi + i.coerceIn(0, wm)]
            rSum += (p shr 16) and 0xff
            gSum += (p shr 8) and 0xff
            bSum += p and 0xff
        }

        for (x in 0 until w) {
            r[yi + x] = rSum / div
            g[yi + x] = gSum / div
            b[yi + x] = bSum / div

            val pOut = pix[yi + (x - radius).coerceIn(0, wm)]
            val pIn = pix[yi + (x + radius + 1).coerceIn(0, wm)]
            rSum += ((pIn shr 16) and 0xff) - ((pOut shr 16) and 0xff)
            gSum += ((pIn shr 8) and 0xff) - ((pOut shr 8) and 0xff)
            bSum += (pIn and 0xff) - (pOut and 0xff)
        }
    }

    for (x in 0 until w) {
        var rSum = 0
        var gSum = 0
        var bSum = 0

        for (i in -radius..radius) {
            val yi = i.coerceIn(0, hm) * w
            rSum += r[yi + x]
            gSum += g[yi + x]
            bSum += b[yi + x]
        }

        for (y in 0 until h) {
            val idx = y * w + x
            val red = rSum / div
            val green = gSum / div
            val blue = bSum / div
            pix[idx] = (0xff shl 24) or (red shl 16) or (green shl 8) or blue

            val yOut = (y - radius).coerceIn(0, hm) * w
            val yIn = (y + radius + 1).coerceIn(0, hm) * w
            rSum += r[yIn + x] - r[yOut + x]
            gSum += g[yIn + x] - g[yOut + x]
            bSum += b[yIn + x] - b[yOut + x]
        }
    }

    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
}

/**
 * 将原图转换为极低分辨率平滑模糊位图（36x54），供全屏背景直接拉伸采样。
 * 两次盒式模糊以极低开销近似高斯平滑并消除阶梯伪影。
 */
internal fun generatePreblurredBitmap(source: Bitmap): ImageBitmap {
    val mutableBitmap = if (source.config == Bitmap.Config.HARDWARE || !source.isMutable) {
        source.copy(Bitmap.Config.ARGB_8888, true)
    } else {
        source
    }
    val small = Bitmap.createScaledBitmap(mutableBitmap, PREBLUR_WIDTH, PREBLUR_HEIGHT, true)
    val smallMutable = if (small.isMutable) small else small.copy(Bitmap.Config.ARGB_8888, true)
    fastBoxBlur(smallMutable, radius = 2)
    fastBoxBlur(smallMutable, radius = 2)
    return smallMutable.asImageBitmap()
}

/**
 * 优先同步命中内存缓存中的预模糊位图，未命中时在 IO 线程生成并存入缓存。
 */
@Composable
fun rememberCoverBlurBitmap(
    bookId: Long?,
    coverPath: String?,
    bookUuid: String? = null
): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(
        initialValue = run {
            val candidateKeys = listOfNotNull(
                coverPath?.takeIf { it.isNotEmpty() },
                bookId?.let { "covers/$it.jpg" },
                bookUuid?.takeIf { it.isNotEmpty() }?.let { "covers/$it.jpg" }
            )
            candidateKeys.firstNotNullOfOrNull { coverMemoryCache["${it}_blur"] }
        },
        key1 = coverPath,
        key2 = bookId,
        key3 = bookUuid
    ) {
        val candidateKeys = listOfNotNull(
            coverPath?.takeIf { it.isNotEmpty() },
            bookId?.let { "covers/$it.jpg" },
            bookUuid?.takeIf { it.isNotEmpty() }?.let { "covers/$it.jpg" }
        )
        val cachedBlur = candidateKeys.firstNotNullOfOrNull { coverMemoryCache["${it}_blur"] }
        if (cachedBlur != null) {
            value = cachedBlur
            return@produceState
        }

        value = withContext(Dispatchers.IO) {
            candidateKeys.firstNotNullOfOrNull { relativePath ->
                val cachedCover = coverMemoryCache[relativePath]
                if (cachedCover != null) {
                    val preblurred = generatePreblurredBitmap(cachedCover.asAndroidBitmap())
                    coverMemoryCache.put("${relativePath}_blur", preblurred)
                    return@firstNotNullOfOrNull preblurred
                }

                val file = File(context.filesDir, relativePath)
                if (file.exists() && file.length() > 0) {
                    try {
                        val decodeOptions = BitmapFactory.Options().apply {
                            inSampleSize = 4
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return@firstNotNullOfOrNull null
                        val preblurred = generatePreblurredBitmap(rawBitmap)
                        coverMemoryCache.put("${relativePath}_blur", preblurred)
                        preblurred
                    } catch (_: Throwable) {
                        null
                    }
                } else null
            }
        }
    }
}

/**
 * 优先同步命中全局 LRU 位图缓存，未命中时在 IO 线程降采样解码。
 */
@Composable
fun rememberCoverBitmap(
    bookId: Long?,
    coverPath: String?,
    bookUuid: String? = null
): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(
        initialValue = run {
            val candidateKeys = listOfNotNull(
                coverPath?.takeIf { it.isNotEmpty() },
                bookId?.let { "covers/$it.jpg" },
                bookUuid?.takeIf { it.isNotEmpty() }?.let { "covers/$it.jpg" }
            )
            candidateKeys.firstNotNullOfOrNull { coverMemoryCache[it] }
        },
        key1 = coverPath,
        key2 = bookId,
        key3 = bookUuid
    ) {
        val candidateKeys = listOfNotNull(
            coverPath?.takeIf { it.isNotEmpty() },
            bookId?.let { "covers/$it.jpg" },
            bookUuid?.takeIf { it.isNotEmpty() }?.let { "covers/$it.jpg" }
        )
        val cached = candidateKeys.firstNotNullOfOrNull { coverMemoryCache[it] }
        if (cached != null) {
            value = cached
            return@produceState
        }

        value = withContext(Dispatchers.IO) {
            candidateKeys.firstNotNullOfOrNull { relativePath ->
                val file = File(context.filesDir, relativePath)
                if (file.exists() && file.length() > 0) {
                    try {
                        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)

                        var inSampleSize = 1
                        if (boundsOptions.outHeight > COVER_TARGET_HEIGHT || boundsOptions.outWidth > COVER_TARGET_WIDTH) {
                            val halfHeight = boundsOptions.outHeight / 2
                            val halfWidth = boundsOptions.outWidth / 2
                            while ((halfHeight / inSampleSize) >= COVER_TARGET_HEIGHT && (halfWidth / inSampleSize) >= COVER_TARGET_WIDTH) {
                                inSampleSize *= 2
                            }
                        }

                        val decodeOptions = BitmapFactory.Options().apply {
                            this.inSampleSize = inSampleSize.coerceAtLeast(1)
                            inPreferredConfig = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                Bitmap.Config.HARDWARE
                            } else {
                                Bitmap.Config.RGB_565
                            }
                        }

                        val bitmap = try {
                            BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
                        } catch (_: Throwable) {
                            val fallbackOptions = BitmapFactory.Options().apply {
                                this.inSampleSize = inSampleSize.coerceAtLeast(1)
                                inPreferredConfig = Bitmap.Config.ARGB_8888
                            }
                            BitmapFactory.decodeFile(file.absolutePath, fallbackOptions)?.asImageBitmap()
                        }

                        if (bitmap != null) {
                            coverMemoryCache.put(relativePath, bitmap)
                            runCatching {
                                val preblurred = generatePreblurredBitmap(bitmap.asAndroidBitmap())
                                coverMemoryCache.put("${relativePath}_blur", preblurred)
                            }
                        }
                        bitmap
                    } catch (_: Throwable) {
                        null
                    }
                } else null
            }
        }
    }
}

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
 * 采用 1.25f 边缘缩放以消除高斯模糊边缘渐晕黑边；无封面时回退为表面层级渐变。
 */
@Composable
fun CoverBlurBackdrop(
    coverBitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
    scrim: CoverBlurScrim = CoverBlurScrim.ReaderDark(),
    alignment: Alignment = Alignment.Center,
    blurRadius: Dp = 20.dp,
    scale: Float = 1.25f,
    imageAlpha: Float = 0.85f,
    isPreblurred: Boolean = false
) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surface)) {
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap,
                contentDescription = null,
                alignment = alignment,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(scale)
                    .then(if (!isPreblurred && blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                    .graphicsLayer { alpha = imageAlpha }
            )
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
 */
private fun Modifier.pageBlock(palette: PagePalette): Modifier = this
    .clip(PageBlockShape)
    .background(
        brush = Brush.linearGradient(
            colors = listOf(palette.paper, palette.paperShade),
            start = Offset.Zero,
            end = Offset.Infinite
        ),
        shape = PageBlockShape
    )
    .drawBehind {
        val depth = PageBlockDepth.toPx()
        val hair = 0.5.dp.toPx()
        val layers = 3

        for (i in 1..layers) {
            val x = size.width - depth + depth * i / (layers + 1)
            drawLine(
                color = palette.pageLine.copy(alpha = 0.55f),
                start = Offset(x, 0f),
                end = Offset(x, size.height - depth),
                strokeWidth = hair
            )
        }
        for (i in 1..layers) {
            val y = size.height - depth + depth * i / (layers + 1)
            drawLine(
                color = palette.pageLine.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(size.width - depth, y),
                strokeWidth = hair
            )
        }

        val aoWidth = 1.5.dp.toPx()
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
                startX = size.width - depth,
                endX = size.width - depth + aoWidth
            ),
            topLeft = Offset(size.width - depth, 0f),
            size = Size(aoWidth, size.height - depth + aoWidth)
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
                startY = size.height - depth,
                endY = size.height - depth + aoWidth
            ),
            topLeft = Offset(0f, size.height - depth),
            size = Size(size.width - depth + aoWidth, aoWidth)
        )
    }

/**
 * 封面物理光影层：在封面内容之上单层绘制微覆膜高光、书脊折痕与防融边微切口线，消除多层 Box 布局开销。
 */
private fun Modifier.coverLighting(
    coverShape: Shape,
    cutEdgeColor: Color,
    showSpineLine: Boolean = true
): Modifier = this.drawWithContent {
    drawContent()

    drawRect(
        brush = Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to Color.White.copy(alpha = 0.12f),
                0.35f to Color.Transparent,
                1.00f to Color.Black.copy(alpha = 0.08f)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    )

    if (showSpineLine) {
        val hingeWidth = size.width * 0.10f
        drawRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to Color.Black.copy(alpha = 0.12f),
                    0.28f to Color.Black.copy(alpha = 0.26f),
                    0.52f to Color.White.copy(alpha = 0.18f),
                    1.00f to Color.Transparent
                ),
                startX = 0f,
                endX = hingeWidth
            ),
            size = Size(hingeWidth, size.height)
        )
    }

    val outline = coverShape.createOutline(size, layoutDirection, this)
    drawOutline(
        outline = outline,
        color = cutEdgeColor,
        style = Stroke(width = 0.5.dp.toPx())
    )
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
    val coverBitmap by rememberCoverBitmap(bookId = bookId, coverPath = coverPath)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cutEdgeColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    if (coverBitmap != null) {
        Box(
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .clip(shape)
                .coverLighting(shape, cutEdgeColor, showSpineLine)
        ) {
            Image(
                bitmap = coverBitmap!!,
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
    val coverSharedModifier = if (bookId != null) {
        Modifier.bookCoverSharedBounds(
            bookId = bookId,
            coverShape = shape,
            isOpeningAsCover = isOpeningAsCover
        )
    } else {
        Modifier
    }

    if (skeuomorphic) {
        val palette = rememberPagePalette()
        Box(modifier = modifier.aspectRatio(BUNKOBON_ASPECT_RATIO)) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 1.dp, top = 2.5.dp)
                        .shadow(
                            elevation = 8.dp,
                            shape = PageBlockShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.22f),
                            spotColor = Color.Black.copy(alpha = 0.30f)
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 1.dp, top = 1.dp)
                        .shadow(
                            elevation = 1.5.dp,
                            shape = PageBlockShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.35f),
                            spotColor = Color.Black.copy(alpha = 0.35f)
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 1.dp, top = 1.5.dp)
                        .pageBlock(palette)
                )
            }

            Surface(
                shape = shape,
                tonalElevation = 1.dp,
                border = border,
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = PageBlockDepth, bottom = PageBlockDepth)
                    .then(coverSharedModifier)
            ) {
                BookCoverArtwork(
                    title = title,
                    totalChapters = totalChapters,
                    bookId = bookId,
                    coverPath = coverPath,
                    shape = shape,
                    showSpineLine = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        Surface(
            shape = shape,
            shadowElevation = elevation,
            tonalElevation = 2.dp,
            border = border,
            color = MaterialTheme.colorScheme.surfaceBright,
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .then(coverSharedModifier)
        ) {
            BookCoverArtwork(
                title = title,
                totalChapters = totalChapters,
                bookId = bookId,
                coverPath = coverPath,
                shape = shape,
                showSpineLine = false,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

