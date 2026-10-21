package com.dollchestra.aperire.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.theme.AperireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

import androidx.compose.ui.Alignment

/**
 * 封面模糊底板遮罩风格契约，支持阅读器全局暗化与详情页垂直表面渐变。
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
 * 在后台线程对小分辨率位图执行滑动窗口盒式平滑模糊。
 */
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

    // 水平方向卷积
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

    // 垂直方向卷积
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
 * 将原图安全转换为极低分辨率平滑模糊位图（36x54），供全屏背景直接拉伸采样。
 */
internal fun generatePreblurredBitmap(source: Bitmap): ImageBitmap {
    val mutableBitmap = if (source.config == Bitmap.Config.HARDWARE || !source.isMutable) {
        source.copy(Bitmap.Config.ARGB_8888, true)
    } else {
        source
    }
    val small = Bitmap.createScaledBitmap(mutableBitmap, 36, 54, true)
    val smallMutable = if (small.isMutable) small else small.copy(Bitmap.Config.ARGB_8888, true)
    fastBoxBlur(smallMutable, radius = 2)
    fastBoxBlur(smallMutable, radius = 2) // 二次平滑消除阶梯效应
    return smallMutable.asImageBitmap()
}

/**
 * 统一的封面预模糊位图异步加载与内存缓存获取器。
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
                // 先尝试利用已有封面缓存直接派生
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
                            inSampleSize = 4 // 大幅降低解码分辨率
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
 * 统一的封面位图异步加载与内存缓存获取器。
 * 优先同步命中全局 LRU 位图缓存，未命中时在 IO 线程异步读取并采样解码。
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

                        // 限制采样尺寸，确保模糊底图高效解码且不溢出堆内存
                        val reqWidth = 380
                        val reqHeight = 540
                        var inSampleSize = 1
                        if (boundsOptions.outHeight > reqHeight || boundsOptions.outWidth > reqWidth) {
                            val halfHeight = boundsOptions.outHeight / 2
                            val halfWidth = boundsOptions.outWidth / 2
                            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                                inSampleSize *= 2
                            }
                        }

                        val decodeOptions = BitmapFactory.Options().apply {
                            this.inSampleSize = inSampleSize.coerceAtLeast(1)
                            inPreferredConfig = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                android.graphics.Bitmap.Config.HARDWARE
                            } else {
                                android.graphics.Bitmap.Config.RGB_565
                            }
                        }

                        val bitmap = try {
                            BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
                        } catch (_: Throwable) {
                            val fallbackOptions = BitmapFactory.Options().apply {
                                this.inSampleSize = inSampleSize.coerceAtLeast(1)
                                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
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
 * 统一的封面高斯模糊背景底板。
 * 默认采用 1.25f 边缘防黑边外扩缩放倍率与 20dp 模糊半径；无封面时优雅回退为 Material 3 表面层级渐变。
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
            // 空封面优雅回退：使用 MD3E surfaceContainer 层次渐变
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

@Preview(name = "Cover Blur Backdrop - Placeholder", showBackground = true, widthDp = 300, heightDp = 200)
@Composable
private fun CoverBlurBackdropPlaceholderPreview() {
    AperireTheme {
        CoverBlurBackdrop(
            coverBitmap = null,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Preview(name = "Cover Blur Backdrop - Hero Gradient", showBackground = true, widthDp = 300, heightDp = 200)
@Composable
private fun CoverBlurBackdropHeroGradientPreview() {
    AperireTheme {
        CoverBlurBackdrop(
            coverBitmap = null,
            scrim = CoverBlurScrim.HeroGradient(surfaceColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxSize()
        )
    }
}

