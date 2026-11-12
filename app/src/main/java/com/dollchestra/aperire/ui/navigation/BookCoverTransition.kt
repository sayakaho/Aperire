package com.dollchestra.aperire.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * 根据转场中的实时几何尺寸动态平滑插值圆角的自适应 Shape。
 * 在全屏大图尺寸（height >= 400dp）时输出纯正直角 Outline.Rectangle；
 * 随着缩减靠近卡片尺寸（height <= 180dp），圆角根据非线性加速曲线连续平滑演化为目标卡片圆角。
 */
class MorphingBookCoverShape(
    private val targetShape: RoundedCornerShape,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val heightDp = size.height / density.density
        val minHeightDp = 180f
        val maxHeightDp = 400f

        val fraction = ((heightDp - minHeightDp) / (maxHeightDp - minHeightDp)).coerceIn(0f, 1f)
        val shapeFactor = (1f - fraction) * (1f - fraction)

        if (shapeFactor <= 0.001f) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }

        val topStart = targetShape.topStart.toPx(size, density) * shapeFactor
        val topEnd = targetShape.topEnd.toPx(size, density) * shapeFactor
        val bottomEnd = targetShape.bottomEnd.toPx(size, density) * shapeFactor
        val bottomStart = targetShape.bottomStart.toPx(size, density) * shapeFactor

        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = CornerRadius(topStart),
                topRightCornerRadius = CornerRadius(topEnd),
                bottomRightCornerRadius = CornerRadius(bottomEnd),
                bottomLeftCornerRadius = CornerRadius(bottomStart),
            )
        )
    }
}

fun Shape.toMorphingShape(): Shape =
    if (this is RoundedCornerShape) MorphingBookCoverShape(this) else this

/**
 * 书籍卡片封面与阅读器全屏封面画板之间的共享元素转场契约 (Shared Bounds Transition)。
 */
object BookCoverTransitionDefaults {
    private const val COVER_KEY_PREFIX = "book_cover_"

    fun coverKey(bookId: Long): String = "$COVER_KEY_PREFIX$bookId"

    /**
     * 封面卡片展开为全屏阅读器画板的形变弹簧物理曲线。
     * dampingRatio = 0.90f (高阻尼平稳贴合，消除过冲抖动)
     * stiffness = 1800f (高响应轻快弹射，开书爆发起飞，退书临近卡片疾速吸入)
     */
    val BoundsSpring: FiniteAnimationSpec<Rect> = spring(
        dampingRatio = 0.90f,
        stiffness = 1800f,
    )

    val StateSpring: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 1800f,
    )
}

data class ActiveCoverTransition(
    val bookId: Long,
    val baseAlpha: Float,
)

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }
val LocalActiveCoverTransition = compositionLocalOf<ActiveCoverTransition?> { null }
val LocalActiveSharedCoverBookId = compositionLocalOf<Long?> { null }

/**
 * 为书籍卡片封面挂载共享边界 (sharedBounds)。
 * 仅在当前正处于该书的封面共享转场时启用，避免书架列表滑动期间几十张卡片持续上报 Lookahead 边界。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.bookCoverSharedBounds(
    bookId: Long,
    coverShape: Shape,
    sharedTransitionScope: SharedTransitionScope? = LocalSharedTransitionScope.current,
    animatedVisibilityScope: AnimatedVisibilityScope? = LocalNavAnimatedVisibilityScope.current,
    isOpeningAsCover: Boolean = false,
): Modifier {
    if (!isOpeningAsCover || LocalActiveSharedCoverBookId.current != bookId || sharedTransitionScope == null || animatedVisibilityScope == null) {
        return this
    }
    val morphingShape = remember(coverShape) { coverShape.toMorphingShape() }
    return with(sharedTransitionScope) {
        this@bookCoverSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = BookCoverTransitionDefaults.coverKey(bookId)),
            animatedVisibilityScope = animatedVisibilityScope,
            clipInOverlayDuringTransition = OverlayClip(morphingShape),
            enter = fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
            exit = fadeOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
            boundsTransform = { _, _ -> BookCoverTransitionDefaults.BoundsSpring },
            zIndexInOverlay = 1f,
        )
    }
}

/**
 * 为 EPUB 原生封面画板挂载共享边界 (sharedBounds)，开书处于封面页时精准接驳封面位图。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.epubNativeCoverSharedBounds(
    bookId: Long,
    transitionShape: Shape,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
): Modifier {
    if (sharedTransitionScope == null || animatedVisibilityScope == null) return this
    val morphingShape = remember(transitionShape) { transitionShape.toMorphingShape() }
    return with(sharedTransitionScope) {
        this@epubNativeCoverSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = BookCoverTransitionDefaults.coverKey(bookId)),
            animatedVisibilityScope = animatedVisibilityScope,
            clipInOverlayDuringTransition = OverlayClip(morphingShape),
            enter = fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
            exit = fadeOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
            boundsTransform = { _, _ -> BookCoverTransitionDefaults.BoundsSpring },
            zIndexInOverlay = 1f,
        )
    }
}
