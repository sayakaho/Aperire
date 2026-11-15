package com.dollchestra.aperire.ui.designsystem.kit

import android.content.Context
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.isActive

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
 * 触发用户头像位图预热加载（直接接入全局 Coil 3 管线）。
 */
internal suspend fun preloadAvatarBitmap(context: Context, avatarUri: String?) {
    val normalizedUri = avatarUri?.takeIf { it.isNotBlank() }?.let { normalizeAvatarUrl(it) } ?: return
    val request = ImageRequest.Builder(context)
        .data(normalizedUri)
        .build()
    context.imageLoader.execute(request)
}

/**
 * 封装 9 瓣 Cookie 动态蒙版形状，在 Render 阶段计算以消除重组开销。
 */
private class DynamicExpressiveCookieShape(
    private val morph: Morph,
    private val rotationEasing: CubicBezierEasing,
    private val progressProvider: () -> Float
) : Shape {
    private val androidPath = AndroidPath()
    private val matrix = Matrix()
    private val composePath = androidPath.asComposePath()

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val t = progressProvider()
        if (t <= 0f || t >= 1f) {
            return CircleShape.createOutline(size, layoutDirection, density)
        }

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

        androidPath.rewind()
        morph.toPath(morphProgress, androidPath)
        matrix.reset()
        val baseScale = minOf(size.width, size.height) * scaleFactor
        matrix.postTranslate(-0.5f, -0.5f)
        matrix.postRotate(rotationAngle)
        matrix.postScale(baseScale, baseScale)
        matrix.postTranslate(size.width / 2f, size.height / 2f)
        androidPath.transform(matrix)
        return Outline.Generic(composePath)
    }
}

/**
 * Material 3 Expressive 用户头像通用组件。
 *
 * 采用全局单例 Coil 3 加载网络与本地图片；动画期间状态读取推迟至 Render 阶段，心跳动效 0 重组开销。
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
    val context = LocalContext.current
    val currentOnClick by rememberUpdatedState(onClick)
    val normalizedUri = remember(avatarUri) {
        avatarUri?.takeIf { it.isNotBlank() }?.let { normalizeAvatarUrl(it) }
    }
    var loadFailed by remember(normalizedUri) { mutableStateOf(false) }

    val imageRequest = remember(context, normalizedUri) {
        normalizedUri?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(true)
                .build()
        }
    }

    val cookieMorph = remember {
        Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
    }

    val rotationEasing = remember {
        CubicBezierEasing(0.333f, 0.0f, 0.833f, 0.809f)
    }

    val animProgress = remember { Animatable(0f) }

    LaunchedEffect(isHeartbeating, enableCookieShape) {
        if (isHeartbeating && enableCookieShape) {
            while (isActive) {
                animProgress.snapTo(0f)
                animProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 2200, easing = LinearEasing)
                )
                if (!isHeartbeating) break
            }
        } else {
            animProgress.snapTo(0f)
        }
    }

    val avatarShape = remember(cookieMorph, rotationEasing) {
        DynamicExpressiveCookieShape(cookieMorph, rotationEasing) { animProgress.value }
    }

    val containerColor = if (isConfigured) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { currentOnClick?.invoke() }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                clip = true
                shape = if (enableCookieShape && animProgress.value in 0.001f..0.999f) {
                    avatarShape
                } else {
                    CircleShape
                }
            }
            .background(containerColor)
            .then(clickableModifier),
        contentAlignment = Alignment.Center
    ) {
        if (imageRequest != null && !loadFailed) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = null,
                tint = if (isConfigured) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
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
