package com.dollchestra.aperire.ui.components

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
 * 封面模糊底板遮罩风格
 */
sealed interface CoverBlurScrim {
    /**
     * 阅读器全屏沉浸风格：全局柔光暗化
     */
    data class ReaderDark(
        val dimColor: Color = Color.Black,
        val dimAlpha: Float = 0.65f
    ) : CoverBlurScrim

    /**
     * 详情页 Hero 展台风格：状态栏保护 + 垂直四阶平滑淡出融入页面底色
     */
    data class HeroGradient(
        val surfaceColor: Color
    ) : CoverBlurScrim
}

/**
 * 统一的封面位图异步加载与内存缓存获取器
 *
 * 逻辑策略：
 * 1. 优先以同步方式命中全局 LRU 硬件位图缓存（[coverMemoryCache]），保障无缝转场与零白屏；
 * 2. 未命中时在 IO 线程安全异步读取应用私有目录文件并采样解码，成功后自动回填缓存。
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
 * 统一的封面高斯模糊背景底板 (CoverBlurBackdrop)
 *
 * 规范：
 * - 统一标准缩放系数（scale = 1.25f），消除高斯模糊边缘渗黑/虚边；
 * - 统一标准模糊半径（20.dp）与底图混合通透度（alpha = 0.85f）；
 * - 统一遮罩体系（阅读器深色全局柔光 vs 详情页四阶垂直表面渐变）；
 * - 空封面状态下自动回退为 Material 3 surfaceContainer 优雅材质渐变。
 */
@Composable
fun CoverBlurBackdrop(
    coverBitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
    scrim: CoverBlurScrim = CoverBlurScrim.ReaderDark(),
    alignment: Alignment = Alignment.Center,
    blurRadius: Dp = 20.dp,
    scale: Float = 1.25f,
    imageAlpha: Float = 0.85f
) {
    Box(modifier = modifier) {
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap,
                contentDescription = null,
                alignment = alignment,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(scale)
                    .blur(blurRadius)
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
