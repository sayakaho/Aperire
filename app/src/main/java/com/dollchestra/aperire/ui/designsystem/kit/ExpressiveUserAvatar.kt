package com.dollchestra.aperire.ui.designsystem.kit

import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.collection.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 全局轻量用户头像内存 LRU 缓存池（最大容量 8 张位图）。
 */
internal val avatarMemoryCache = LruCache<String, ImageBitmap>(8)

private val avatarHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

private const val AVATAR_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L

private fun getAvatarCacheFile(context: Context, uri: String): File {
    val dir = File(context.filesDir, "avatars").apply { if (!exists()) mkdirs() }
    val md = MessageDigest.getInstance("SHA-256")
    val digest = md.digest(uri.toByteArray(Charsets.UTF_8))
    val hash = digest.joinToString("") { "%02x".format(it) }
    return File(dir, "$hash.png")
}

private fun decodeDiskAvatar(cacheFile: File): ImageBitmap? {
    if (!cacheFile.exists() || cacheFile.length() <= 0L) return null
    return try {
        BitmapFactory.decodeFile(cacheFile.absolutePath)?.asImageBitmap()
    } catch (_: Throwable) {
        cacheFile.delete()
        null
    }
}

private fun downloadAndCacheAvatar(context: Context, url: String): ImageBitmap? {
    return try {
        val request = Request.Builder().url(url).get().build()
        avatarHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                val bytes = response.body?.bytes() ?: return null
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() ?: return null
                try {
                    val cacheFile = getAvatarCacheFile(context, url)
                    val tempFile = File(cacheFile.parentFile, "${cacheFile.name}.${java.util.UUID.randomUUID()}.tmp")
                    tempFile.writeBytes(bytes)
                    if (!tempFile.renameTo(cacheFile)) {
                        cacheFile.delete()
                        tempFile.renameTo(cacheFile)
                    }
                } catch (_: Throwable) {}
                bitmap
            } else null
        }
    } catch (_: Throwable) {
        null
    }
}

private fun decodeLocalAvatar(context: Context, uriString: String): ImageBitmap? {
    return try {
        when {
            uriString.startsWith("content://") -> {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.asImageBitmap()
                }
            }
            uriString.startsWith("file://") -> {
                val path = Uri.parse(uriString).path ?: uriString.removePrefix("file://")
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            }
            else -> {
                BitmapFactory.decodeFile(uriString)?.asImageBitmap()
            }
        }
    } catch (_: Throwable) {
        null
    }
}

/**
 * 智能重写 Google 头像 URL 尺寸参数，将小图升级为点对点高清规格（默认 384px）。
 */
internal fun normalizeAvatarUrl(url: String, targetSizePx: Int = 384): String {
    if (!url.contains("googleusercontent.com")) return url
    val regex = Regex("=s\\d+.*$")
    return if (regex.containsMatchIn(url)) {
        url.replace(regex, "=s$targetSizePx-c")
    } else if (!url.contains("=")) {
        "$url=s$targetSizePx-c"
    } else {
        url
    }
}

/**
 * 在后台线程预热用户头像位图至内存缓存。
 */
internal suspend fun preloadAvatarBitmap(context: Context, avatarUri: String?) {
    val normalizedUri = avatarUri?.takeIf { it.isNotBlank() }?.let { normalizeAvatarUrl(it) } ?: return
    if (avatarMemoryCache[normalizedUri] != null) return

    val appContext = context.applicationContext
    if (normalizedUri.startsWith("http://", ignoreCase = true) || normalizedUri.startsWith("https://", ignoreCase = true)) {
        val (diskBitmap, isFresh) = withContext(Dispatchers.IO) {
            val cacheFile = getAvatarCacheFile(appContext, normalizedUri)
            val bitmap = decodeDiskAvatar(cacheFile)
            val fresh = if (bitmap != null) {
                System.currentTimeMillis() - cacheFile.lastModified() < AVATAR_CACHE_MAX_AGE_MS
            } else false
            Pair(bitmap, fresh)
        }
        if (diskBitmap != null) {
            avatarMemoryCache.put(normalizedUri, diskBitmap)
            if (isFresh) return
        }
        val remoteBitmap = withContext(Dispatchers.IO) {
            downloadAndCacheAvatar(appContext, normalizedUri)
        }
        if (remoteBitmap != null) {
            avatarMemoryCache.put(normalizedUri, remoteBitmap)
        }
    } else {
        val localBitmap = withContext(Dispatchers.IO) {
            decodeLocalAvatar(appContext, normalizedUri)
        }
        if (localBitmap != null) {
            avatarMemoryCache.put(normalizedUri, localBitmap)
        }
    }
}

/**
 * 跨界面通用的异步用户头像位图加载器（带内存+磁盘双级缓存）。
 */
@Composable
fun rememberAvatarBitmap(avatarUri: String?): State<ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    val normalizedUri = remember(avatarUri) {
        avatarUri?.takeIf { it.isNotBlank() }?.let { normalizeAvatarUrl(it) }
    }
    val initial = remember(normalizedUri) {
        if (normalizedUri.isNullOrBlank()) null else avatarMemoryCache[normalizedUri]
    }
    return produceState<ImageBitmap?>(initialValue = initial, key1 = normalizedUri) {
        if (normalizedUri.isNullOrBlank()) {
            value = null
            return@produceState
        }
        val cached = avatarMemoryCache[normalizedUri]
        if (cached != null) {
            value = cached
            return@produceState
        }

        if (normalizedUri.startsWith("http://", ignoreCase = true) || normalizedUri.startsWith("https://", ignoreCase = true)) {
            val (diskBitmap, isFresh) = withContext(Dispatchers.IO) {
                val cacheFile = getAvatarCacheFile(context, normalizedUri)
                val bitmap = decodeDiskAvatar(cacheFile)
                val fresh = if (bitmap != null) {
                    System.currentTimeMillis() - cacheFile.lastModified() < AVATAR_CACHE_MAX_AGE_MS
                } else false
                Pair(bitmap, fresh)
            }
            if (diskBitmap != null) {
                avatarMemoryCache.put(normalizedUri, diskBitmap)
                value = diskBitmap

                if (isFresh) return@produceState
            }

            val remoteBitmap = withContext(Dispatchers.IO) {
                downloadAndCacheAvatar(context, normalizedUri)
            }
            if (remoteBitmap != null) {
                avatarMemoryCache.put(normalizedUri, remoteBitmap)
                value = remoteBitmap
            }
        } else {
            val localBitmap = withContext(Dispatchers.IO) {
                decodeLocalAvatar(context, normalizedUri)
            }
            if (localBitmap != null) {
                avatarMemoryCache.put(normalizedUri, localBitmap)
                value = localBitmap
            }
        }
    }
}

/**
 * 封装单一 9 瓣 Cookie 动态蒙版形状（复用 Path 与 Matrix 消除每帧内存分配）
 */
private class Cookie9Shape(
    private val morph: Morph
) : Shape {
    var progress: Float = 0f
    var rotationAngle: Float = 0f
    var scaleFactor: Float = 1f

    private val androidPath = AndroidPath()
    private val matrix = Matrix()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        androidPath.rewind()
        morph.toPath(progress, androidPath)
        matrix.reset()
        val baseScale = minOf(size.width, size.height) * scaleFactor
        matrix.postTranslate(-0.5f, -0.5f)
        matrix.postRotate(rotationAngle)
        matrix.postScale(baseScale, baseScale)
        matrix.postTranslate(size.width / 2f, size.height / 2f)
        androidPath.transform(matrix)
        return Outline.Generic(androidPath.asComposePath())
    }
}

/**
 * 独立通用的 Expressive 用户头像组件。
 * 内置 Material 3 Expressive 9-Sided Cookie Shape Morphing 心跳形变，未配置或加载中时降级为标准用户轮廓。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveUserAvatar(
    avatarUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    isHeartbeating: Boolean = false,
    enableCookieShape: Boolean = true,
    isConfigured: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val avatarBitmap by rememberAvatarBitmap(avatarUri)

    val cookieMorph = remember {
        Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
    }

    val rotationEasing = remember {
        CubicBezierEasing(0.333f, 0.0f, 0.833f, 0.809f)
    }

    val animProgress = remember { Animatable(0f) }
    var isRunning by remember { mutableStateOf(false) }

    val cookieShape = remember(cookieMorph) { Cookie9Shape(cookieMorph) }

    LaunchedEffect(isHeartbeating, enableCookieShape) {
        if (isHeartbeating && enableCookieShape) {
            isRunning = true
            try {
                while (isActive) {
                    animProgress.snapTo(0f)
                    animProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 2200, easing = LinearEasing)
                    )
                    if (!isHeartbeating) break
                }
            } finally {
                withContext(NonCancellable) {
                    animProgress.snapTo(0f)
                    isRunning = false
                }
            }
        } else {
            animProgress.snapTo(0f)
            isRunning = false
        }
    }

    val t = animProgress.value
    val avatarShape = if (!enableCookieShape || !isRunning || t <= 0f || t >= 1f) {
        CircleShape
    } else {
        val morphProgress = when {
            t < 0.2f -> FastOutSlowInEasing.transform(t / 0.2f)
            t < 0.8f -> 1f
            else -> 1f - FastOutSlowInEasing.transform((t - 0.8f) / 0.2f)
        }

        val rotationAngle = 184f * (1f - rotationEasing.transform(t))

        val scaleFactor = when {
            t < 0.25f -> 1.0f + 0.10f * (t / 0.25f)
            t < 0.60f -> 1.10f - 0.16f * ((t - 0.25f) / 0.35f)
            t < 0.85f -> 0.94f + 0.09f * ((t - 0.60f) / 0.25f)
            else -> 1.03f - 0.03f * ((t - 0.85f) / 0.15f)
        }

        cookieShape.apply {
            progress = morphProgress
            this.rotationAngle = rotationAngle
            this.scaleFactor = scaleFactor
        }
    }

    val containerColor = if (isConfigured) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    } else Modifier

    Box(
        modifier = modifier
            .size(size)
            .clip(avatarShape)
            .background(containerColor)
            .then(clickableModifier),
        contentAlignment = Alignment.Center
    ) {
        if (avatarBitmap != null) {
            Image(
                bitmap = avatarBitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = null,
                tint = if (isConfigured) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.62f)
            )
        }
    }
}

@Preview(name = "Expressive User Avatar - Unconfigured", showBackground = true)
@Composable
private fun ExpressiveUserAvatarUnconfiguredPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            ExpressiveUserAvatar(
                avatarUri = null,
                isConfigured = false,
                size = 56.dp
            )
        }
    }
}

@Preview(name = "Expressive User Avatar - Configured", showBackground = true)
@Composable
private fun ExpressiveUserAvatarConfiguredPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            ExpressiveUserAvatar(
                avatarUri = null,
                isConfigured = true,
                size = 56.dp
            )
        }
    }
}

@Preview(name = "Expressive User Avatar - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExpressiveUserAvatarDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Box(modifier = Modifier.padding(16.dp)) {
            ExpressiveUserAvatar(
                avatarUri = null,
                isConfigured = true,
                size = 56.dp
            )
        }
    }
}

