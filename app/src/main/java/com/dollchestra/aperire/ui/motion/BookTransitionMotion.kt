package com.dollchestra.aperire.ui.motion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape

/**
 * 书籍卡片与阅读器之间的共享元素转场动画规范 (PixelMotion)
 */
object BookTransitionMotionDefaults {
    /** 共享元素唯一标识前缀 */
    private const val COVER_KEY_PREFIX = "book_cover_"

    fun coverKey(bookId: Long): String = "$COVER_KEY_PREFIX$bookId"

    /**
     * 封面与阅读器容器的形变弹簧物理曲线
     * dampingRatio = 0.88f (弱弹性，快速平稳贴合)
     * stiffness = Spring.StiffnessMedium (1500f 高刚度轻快弹射，消除拖沓感)
     */
    val BoundsSpring: FiniteAnimationSpec<Rect> = spring(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMedium
    )

    /** 封面端淡入淡出曲线：退场时 40ms 迅速浮现并滑向原位；进场时 60ms 极速消融（在半空中彻底消失，避免全屏残影） */
    val CoverEnterFade: EnterTransition = fadeIn(
        animationSpec = tween(
            durationMillis = 100,
            delayMillis = 40,
            easing = LinearOutSlowInEasing
        )
    )

    val CoverExitFade: ExitTransition = fadeOut(
        animationSpec = tween(
            durationMillis = 70,
            delayMillis = 60,
            easing = androidx.compose.animation.core.LinearEasing
        )
    )

    /** 阅读器端淡入淡出曲线：进场延时 50ms 迅速接管；退场快速淡隐消融 (60ms) */
    val ReaderEnterFade: EnterTransition = fadeIn(
        animationSpec = tween(
            durationMillis = 80,
            delayMillis = 50,
            easing = LinearOutSlowInEasing
        )
    )

    val ReaderExitFade: ExitTransition = fadeOut(
        animationSpec = tween(
            durationMillis = 60,
            easing = FastOutLinearInEasing
        )
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 为书籍封面挂载共享边界 (sharedBounds)。
 * 仅在开书/退书处于封面章节（isOpeningAsCover = true）时启用 1:1 封面位图共享过渡。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.bookCoverSharedBounds(
    bookId: Long,
    coverShape: Shape,
    sharedTransitionScope: SharedTransitionScope? = LocalSharedTransitionScope.current,
    animatedVisibilityScope: AnimatedVisibilityScope? = LocalNavAnimatedVisibilityScope.current,
    isOpeningAsCover: Boolean = false
): Modifier {
    if (!isOpeningAsCover || sharedTransitionScope == null || animatedVisibilityScope == null) return this
    return with(sharedTransitionScope) {
        this@bookCoverSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = BookTransitionMotionDefaults.coverKey(bookId)),
            animatedVisibilityScope = animatedVisibilityScope,
            clipInOverlayDuringTransition = OverlayClip(coverShape),
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = { _, _ -> BookTransitionMotionDefaults.BoundsSpring },
            zIndexInOverlay = 1f
        )
    }
}

/**
 * 为正文阅读器容器挂载共享边界 (sharedBounds)，承接卡片封面飞入展开为全屏。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.readerContainerSharedBounds(
    bookId: Long,
    transitionShape: Shape,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    enabled: Boolean = true
): Modifier {
    if (!enabled || sharedTransitionScope == null || animatedVisibilityScope == null) return this
    return with(sharedTransitionScope) {
        this@readerContainerSharedBounds
            .sharedBounds(
                sharedContentState = rememberSharedContentState(key = BookTransitionMotionDefaults.coverKey(bookId)),
                animatedVisibilityScope = animatedVisibilityScope,
                clipInOverlayDuringTransition = OverlayClip(transitionShape),
                enter = BookTransitionMotionDefaults.ReaderEnterFade,
                exit = BookTransitionMotionDefaults.ReaderExitFade,
                boundsTransform = { _, _ -> BookTransitionMotionDefaults.BoundsSpring },
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds
            )
            .skipToLookaheadSize()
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
    animatedVisibilityScope: AnimatedVisibilityScope?
): Modifier {
    if (sharedTransitionScope == null || animatedVisibilityScope == null) return this
    return with(sharedTransitionScope) {
        this@epubNativeCoverSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = BookTransitionMotionDefaults.coverKey(bookId)),
            animatedVisibilityScope = animatedVisibilityScope,
            clipInOverlayDuringTransition = OverlayClip(transitionShape),
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = { _, _ -> BookTransitionMotionDefaults.BoundsSpring },
            zIndexInOverlay = 1f
        )
    }
}
