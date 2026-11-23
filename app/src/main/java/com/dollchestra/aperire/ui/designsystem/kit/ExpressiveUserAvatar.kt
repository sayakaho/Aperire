package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.isActive
import java.io.File

private const val AVATAR_ICON_RATIO = 0.62f
private val EDIT_BADGE_SIZE = 28.dp
private val EDIT_BADGE_ICON_SIZE = 15.dp
private val EDIT_BADGE_BORDER_WIDTH = 2.dp
private val AvatarRotationEasing = CubicBezierEasing(0.333f, 0.0f, 0.833f, 0.809f)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val AvatarCookieMorph by lazy {
    Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveUserAvatar(
    avatar: UserAvatar,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    isHeartbeating: Boolean = false,
    enableCookieShape: Boolean = true,
    isConfigured: Boolean = false,
    showEditBadge: Boolean = false,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = remember(size, density) { with(density) { size.roundToPx() }.coerceAtLeast(1) }
    val localPath = avatar.localPath?.takeIf { it.isNotBlank() }
    var loadFailed by remember(localPath) { mutableStateOf(false) }

    val imageRequest = remember(context, localPath, sizePx) {
        localPath?.let { path ->
            ImageRequest.Builder(context)
                .data(File(context.filesDir, path))
                .size(sizePx, sizePx)
                .memoryCacheKey(path)
                .crossfade(true)
                .build()
        }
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
            }
        } else {
            animProgress.snapTo(0f)
        }
    }

    val avatarShape = remember {
        DynamicExpressiveCookieShape(AvatarCookieMorph, AvatarRotationEasing) { animProgress.value }
    }

    val containerColor = if (isConfigured) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val interactionSource = remember { MutableInteractionSource() }
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = ripple(bounded = false, radius = size / 2),
            role = Role.Button,
            onClickLabel = contentDescription,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .then(clickableModifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    clip = true
                    shape = if (enableCookieShape && animProgress.value in 0.001f..0.999f) {
                        avatarShape
                    } else {
                        CircleShape
                    }
                }
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            if (imageRequest != null && !loadFailed) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    onSuccess = { loadFailed = false },
                    onError = { loadFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = contentDescription,
                    tint = if (isConfigured) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(size * AVATAR_ICON_RATIO)
                )
            }
        }

        if (showEditBadge) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                border = BorderStroke(EDIT_BADGE_BORDER_WIDTH, MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(EDIT_BADGE_SIZE)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(EDIT_BADGE_ICON_SIZE)
                    )
                }
            }
        }
    }
}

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

@Preview(name = "Expressive User Avatar - Unconfigured", showBackground = true)
@Composable
private fun ExpressiveUserAvatarUnconfiguredPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            ExpressiveUserAvatar(
                avatar = UserAvatar.DEFAULT,
                isConfigured = false,
                size = 56.dp
            )
        }
    }
}

@Preview(name = "Expressive User Avatar - Editable", showBackground = true)
@Composable
private fun ExpressiveUserAvatarEditablePreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            ExpressiveUserAvatar(
                avatar = UserAvatar.DEFAULT,
                isConfigured = true,
                showEditBadge = true,
                size = 92.dp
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
                avatar = UserAvatar.DEFAULT,
                isConfigured = true,
                showEditBadge = true,
                size = 92.dp
            )
        }
    }
}
