package com.dollchestra.aperire.data.parser.epub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.File

/**
 * 本地书籍封面位图硬件加速降采样解码器。
 *
 * 职责与业务边界：
 * - 专门负责超大封面图片的采样率计算（`inSampleSize` 二分法），避免大图直接载入主堆引发 OOM；
 * - 优先采用 `Bitmap.Config.HARDWARE` 直接分配显存；
 * - 不负责封面图片的提取与磁盘写入（由 [EpubParser] 负责）。
 *
 * 生命周期与托管约束：
 * - 全局静态无状态单例对象（`object`）。
 *
 * 并发与线程安全模型：
 * - 无可变内部状态，属于线程安全实现。
 */
object CoverBitmapDecoder {

    /**
     * 对指定的位图文件执行安全降采样解码。
     *
     * @param file 封面图片物理文件
     * @param reqWidth 目标请求宽度（像素）
     * @param reqHeight 目标请求高度（像素）
     * @return 降采样后的位图 [Bitmap]，若文件损坏、尺寸非法则返回 null
     */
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
