package com.dollchestra.aperire.data.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * 本地书籍封面位图降采样解码器。
 * 采用二分法计算采样率 (`inSampleSize`)，优先使用 `Bitmap.Config.HARDWARE`，失败时降级 `ARGB_8888`。
 */
object CoverBitmapDecoder {

    fun decodeSampled(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        if (reqWidth <= 0 || reqHeight <= 0) return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, boundsOptions) }
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) return null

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
            inPreferredConfig = Bitmap.Config.HARDWARE
        }

        return runCatching {
            BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
        }.getOrNull() ?: runCatching {
            decodeOptions.inPreferredConfig = Bitmap.Config.ARGB_8888
            BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
        }.getOrNull()
    }
}
