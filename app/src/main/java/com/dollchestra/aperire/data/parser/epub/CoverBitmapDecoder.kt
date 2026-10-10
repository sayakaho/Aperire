package com.dollchestra.aperire.data.parser.epub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.File

/**
 * 针对封面大图的硬件加速降采样解码器 (Data/Platform Layer)
 *
 * 核心优化：
 * 1. inJustDecodeBounds 计算二分采样率 inSampleSize，杜绝超大位图全量载入引发 OOM；
 * 2. 默认使用 Bitmap.Config.HARDWARE 直通 GPU 显存，大幅节省主堆内存（Android O+）。
 */
object CoverBitmapDecoder {

    fun decodeSampled(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        if (reqWidth <= 0 || reqHeight <= 0) return null

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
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
            inPreferredConfig = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Bitmap.Config.HARDWARE
            } else {
                Bitmap.Config.RGB_565
            }
        }

        return BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
    }
}
