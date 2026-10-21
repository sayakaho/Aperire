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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

import androidx.compose.ui.Alignment

/**
 * 封面模糊底板遮罩风格密封契约。
 *
 * 区分阅读器全屏全局柔光暗化（[ReaderDark]）与详情页展台垂直渐变保护（[HeroGradient]）。
 */
sealed interface CoverBlurScrim {
    /**
     * 阅读器全屏沉浸风格：全局柔光暗化。
     *
     * @property dimColor 遮罩底色（默认为纯黑）
     * @property dimAlpha 遮罩不透明度（默认 0.65f）
     */
    data class ReaderDark(
        val dimColor: Color = Color.Black,
        val dimAlpha: Float = 0.65f
    ) : CoverBlurScrim

    /**
     * 详情页 Hero 展台风格：状态栏保护与垂直四阶平滑淡出融入页面底色。
     *
     * @property surfaceColor 目标界面的背景底色，用于平滑过渡融合
     */
    data class HeroGradient(
        val surfaceColor: Color
    ) : CoverBlurScrim
}

/**
 * 在后台线程对小分辨率位图执行滑动窗口盒式平滑模糊。
 *
 * 纯内存整数运算，在 36x54 像素矩阵下耗时 < 0.2ms，零 GPU 着色器开销。
 *
 * @param bitmap 待就地执行模糊卷积的可变 [Bitmap] 实例
 * @param radius 盒式卷积窗口半径（默认为 2）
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
 *
 * @param source 原始源位图 [Bitmap]
 * @return 双重盒式卷积平滑后的微缩 [ImageBitmap]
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
 *
 * 命中缓存时直接同步返回预模糊位图，彻底免除 GPU 实时高斯模糊开销。
 *
 * @param bookId 目标书籍主键 ID
 * @param coverPath 沙盒中封面图片的相对路径
 * @param bookUuid 可选的书籍全局 UUID 标识
 * @return 承载预模糊位图的响应式状态 [State]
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
 *
 * 调度策略：
 * 1. 优先以同步方式命中全局 LRU 硬件位图缓存（[coverMemoryCache]），保障无缝转场与零白屏；
 * 2. 未命中时在 IO 线程安全异步读取应用私有目录文件并采样解码，成功后自动回填缓存。
 *
 * @param bookId 目标书籍主键 ID
 * @param coverPath 沙盒中封面图片的相对路径
 * @param bookUuid 可选的书籍全局 UUID 标识
 * @return 承载封面位图的响应式状态 [State]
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
 * 统一的封面高斯模糊背景底板（CoverBlurBackdrop）。
 *
 * 核心规范：
 * - 统一标准缩放系数（scale = 1.25f），消除高斯模糊边缘渗黑与虚边；
 * - 统一标准模糊半径（20.dp）与底图混合通透度（alpha = 0.85f）；
 * - 若使用预模糊位图（[isPreblurred] = true），自动绕过系统 [Modifier.blur]，享受零着色器 GPU 硬件加速；
 * - 统一遮罩体系（阅读器深色全局柔光 vs 详情页四阶垂直表面渐变）；
 * - 空封面状态下自动回退为 Material 3 surfaceContainer 优雅材质渐变。
 *
 * @param coverBitmap 待模糊展示的封面位图（可为原图或预模糊微缩图），为 null 时展示材质渐变兜底
 * @param modifier 外部布局修饰符
 * @param scrim 遮罩层配置方案（[CoverBlurScrim]）
 * @param alignment 底图在视窗中的对齐方式（默认为居中对齐）
 * @param blurRadius 动态高斯模糊半径（dp）
 * @param scale 底图防黑边外扩缩放倍率
 * @param imageAlpha 模糊底图的渲染透明度
 * @param isPreblurred 位图是否已经过离线盒式模糊（为 true 时绕过系统 Compose Blur 修饰符）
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
