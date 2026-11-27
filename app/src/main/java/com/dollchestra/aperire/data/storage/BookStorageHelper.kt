package com.dollchestra.aperire.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * 本地沙盒与外部 SAF 书籍文件的底层存储访问与物理状态探针工具。
 */
object BookStorageHelper {

    const val SANDBOX_BOOKS_DIR = "books"
    const val COVERS_DIR = "covers"
    const val COVER_IMAGE_EXTENSION = "jpg"
    const val TEMP_FILE_SUFFIX = ".tmp"

    private const val FINGERPRINT_SAMPLE_BYTES = 64 * 1024
    private const val CONTENT_URI_SCHEME_PREFIX = "content://"
    private const val FILE_SIZE_BUFFER_BYTES = 8
    private const val DEFAULT_COVER_MAX_DIMENSION_PX = 1800
    private const val DEFAULT_COVER_JPEG_QUALITY = 92

    fun resolveCoverRelativePath(bookUuid: String): String = "$COVERS_DIR/$bookUuid.$COVER_IMAGE_EXTENSION"

    fun resolveVersionedCoverRelativePath(
        bookUuid: String,
        versionToken: Long = System.currentTimeMillis()
    ): String = "$COVERS_DIR/${bookUuid}_$versionToken.$COVER_IMAGE_EXTENSION"

    fun resolveCoverFile(context: Context, bookUuid: String): File {
        val dir = File(context.filesDir, COVERS_DIR).apply { if (!exists()) mkdirs() }
        return File(dir, "$bookUuid.$COVER_IMAGE_EXTENSION")
    }

    fun deleteStaleBookCovers(
        context: Context,
        bookUuid: String,
        keepRelativePath: String? = null
    ) {
        if (bookUuid.isBlank()) return
        val dir = File(context.filesDir, COVERS_DIR)
        if (!dir.isDirectory) return
        val keepName = keepRelativePath?.substringAfterLast('/')
        val legacyName = "$bookUuid.$COVER_IMAGE_EXTENSION"
        val versionPrefix = "${bookUuid}_"
        val suffix = ".$COVER_IMAGE_EXTENSION"
        dir.listFiles()?.forEach { file ->
            val name = file.name
            if (name == keepName) return@forEach
            val isOwnedCover = name == legacyName || (name.startsWith(versionPrefix) && name.endsWith(suffix))
            if (isOwnedCover && file.isFile) {
                file.delete()
            }
        }
    }

    /**
     * 通过 ImageDecoder 解码任意格式图片（自动修正 EXIF 方向），保持原始宽高比限制最大边并编码为 JPEG。
     */
    fun writeNormalizedCoverJpeg(
        source: ImageDecoder.Source,
        outputFile: File,
        maxDimensionPx: Int = DEFAULT_COVER_MAX_DIMENSION_PX,
        quality: Int = DEFAULT_COVER_JPEG_QUALITY
    ) {
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val maxEdge = maxOf(srcW, srcH)
            if (maxEdge > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / maxEdge.toFloat()
                decoder.setTargetSize(
                    (srcW * scale).roundToInt().coerceAtLeast(1),
                    (srcH * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }

        val opaqueBitmap = if (decoded.hasAlpha()) {
            val flattened = createBitmap(decoded.width, decoded.height)
            Canvas(flattened).apply {
                drawColor(Color.WHITE)
                drawBitmap(decoded, 0f, 0f, null)
            }
            decoded.recycle()
            flattened
        } else {
            decoded
        }

        try {
            outputFile.parentFile?.mkdirs()
            val encoded = FileOutputStream(outputFile).use { out ->
                opaqueBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            if (!encoded || !outputFile.isFile || outputFile.length() <= 0L) {
                throw IOException("Failed to encode normalized cover JPEG")
            }
        } finally {
            if (!opaqueBitmap.isRecycled) {
                opaqueBitmap.recycle()
            }
        }
    }

    /**
     * 将同目录暂存文件原子提交到终态路径；仅当文件系统不支持 `ATOMIC_MOVE` 时降级同目录 `renameTo`，失败时清理暂存文件。
     */
    fun commitStagingFile(stagingFile: File, targetFile: File): Boolean {
        if (!stagingFile.isFile || stagingFile.length() <= 0L) {
            stagingFile.delete()
            return false
        }
        targetFile.parentFile?.mkdirs()
        return try {
            try {
                Files.move(
                    stagingFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
                true
            } catch (_: AtomicMoveNotSupportedException) {
                if (targetFile.exists() && !targetFile.delete()) {
                    stagingFile.delete()
                    return false
                }
                val renamed = stagingFile.renameTo(targetFile)
                if (!renamed) {
                    stagingFile.delete()
                }
                renamed
            }
        } catch (t: Throwable) {
            stagingFile.delete()
            throw t
        }
    }

    fun isSandboxBook(fileUri: String): Boolean = !fileUri.startsWith(CONTENT_URI_SCHEME_PREFIX)

    fun getSandboxFileOrNull(context: Context, fileUri: String): File? {
        if (!isSandboxBook(fileUri)) return null
        return if (fileUri.startsWith("/")) {
            File(fileUri)
        } else {
            File(context.filesDir, fileUri)
        }
    }

    /**
     * 打开只读输入流，根据 URI 类型分发沙盒物理文件或 SAF 原位流。
     */
    fun openInputStream(context: Context, fileUri: String): InputStream {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            FileInputStream(sandboxFile)
        } else {
            try {
                context.contentResolver.openInputStream(fileUri.toUri())
                    ?: throw StoragePermissionRevokedException(fileUri)
            } catch (e: SecurityException) {
                throw StoragePermissionRevokedException(fileUri, e)
            } catch (e: FileNotFoundException) {
                throw BookFileNotFoundException(fileUri, e)
            }
        }
    }

    /**
     * 打开原生只读 ParcelFileDescriptor，供随机 Seek、Channel 或 Zip 归档访问。
     */
    fun openFileDescriptor(context: Context, fileUri: String): ParcelFileDescriptor {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            ParcelFileDescriptor.open(sandboxFile, ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            try {
                context.contentResolver.openFileDescriptor(fileUri.toUri(), "r")
                    ?: throw FileDescriptorOpenFailedException(fileUri)
            } catch (e: SecurityException) {
                throw StoragePermissionRevokedException(fileUri, e)
            } catch (e: FileNotFoundException) {
                throw BookFileNotFoundException(fileUri, e)
            }
        }
    }

    /**
     * 极速探测底层物理文件的大小与最后修改时间戳。
     */
    fun probeFile(context: Context, fileUri: String): FileProbe? = runCatching {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            if (!sandboxFile.exists()) return@runCatching null
            FileProbe(
                size = sandboxFile.length(),
                lastModified = sandboxFile.lastModified()
            )
        } else {
            val parsedUri = fileUri.toUri()
            var size = 0L
            var lastModified = 0L
            runCatching {
                context.contentResolver.query(
                    parsedUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) {
                            size = cursor.getLong(sizeIdx)
                        }
                        val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        if (modifiedIdx != -1 && !cursor.isNull(modifiedIdx)) {
                            lastModified = cursor.getLong(modifiedIdx)
                        }
                    }
                }
            }
            if (size <= 0L) {
                size = context.contentResolver.openFileDescriptor(parsedUri, "r")?.use { it.statSize } ?: 0L
            }
            if (size <= 0L) return@runCatching null
            FileProbe(size = size, lastModified = lastModified)
        }
    }.getOrNull()

    @OptIn(ExperimentalStdlibApi::class)
    private fun computeChannelFingerprint(channel: FileChannel, size: Long): String {
        val md = MessageDigest.getInstance("MD5")
        val sizeBytes = ByteBuffer.allocate(FILE_SIZE_BUFFER_BYTES).putLong(size).array()
        md.update(sizeBytes)
        val buffer = ByteArray(FINGERPRINT_SAMPLE_BYTES)
        val byteBuffer = ByteBuffer.wrap(buffer)
        channel.position(0)
        val readFirst = channel.read(byteBuffer)
        if (readFirst > 0) {
            md.update(buffer, 0, readFirst)
        }
        if (size > FINGERPRINT_SAMPLE_BYTES) {
            val tailStart = maxOf(FINGERPRINT_SAMPLE_BYTES.toLong(), size - FINGERPRINT_SAMPLE_BYTES)
            channel.position(tailStart)
            byteBuffer.clear()
            val readLast = channel.read(byteBuffer)
            if (readLast > 0) {
                md.update(buffer, 0, readLast)
            }
        }
        return md.digest().toHexString()
    }

    /**
     * 为本地沙盒物理文件生成极速内容指纹。
     */
    fun calculateFastFingerprint(file: File): String =
        FileInputStream(file).use { computeChannelFingerprint(it.channel, file.length()) }

    /**
     * 为原生 [ParcelFileDescriptor] 生成极速内容指纹。
     */
    fun calculateFastFingerprint(pfd: ParcelFileDescriptor): String {
        val channel = FileInputStream(pfd.fileDescriptor).channel
        return computeChannelFingerprint(channel, pfd.statSize)
    }

    /**
     * 依据文件 URI 自动选择沙盒物理路径或 SAF 描述符并计算极速内容指纹。
     */
    fun calculateFastFingerprint(context: Context, fileUri: String): String {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            calculateFastFingerprint(sandboxFile)
        } else {
            openFileDescriptor(context, fileUri).use { calculateFastFingerprint(it) }
        }
    }

    /**
     * 本地书籍封面位图降采样解码。
     * 采用二分法计算采样率 (`inSampleSize`)，优先使用 `Bitmap.Config.HARDWARE`，失败时降级 `ARGB_8888`。
     */
    fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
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

data class FileProbe(
    val size: Long,
    val lastModified: Long
)
