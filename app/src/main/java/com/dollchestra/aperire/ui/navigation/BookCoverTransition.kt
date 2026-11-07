package com.dollchestra.aperire.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape

/**
 * 书籍卡片封面与阅读器全屏封面画板之间的共享元素转场契约 (Shared Bounds Transition)。
 */
object BookCoverTransitionDefaults {
    private const val COVER_KEY_PREFIX = "book_cover_"

    fun coverKey(bookId: Long): String = "$COVER_KEY_PREFIX$bookId"

    /**
     * 封面卡片展开为全屏阅读器画板的形变弹簧物理曲线。
     * dampingRatio = 0.88f (弱弹性，快速平稳贴合)
     * stiffness = Spring.StiffnessMedium (1500f 高刚度轻快弹射，消除拖沓感)
     */
    val BoundsSpring: FiniteAnimationSpec<Rect> = spring(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMedium,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 为书籍卡片封面挂载共享边界 (sharedBounds)。
 * 仅在开书/退书处于封面章节（isOpeningAsCover = true）时启用 1:1 封面位图共享过渡。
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
    if (!isOpeningAsCover || sharedTransitionScope == null || animatedVisibilityScope == null) return this
    return with(sharedTransitionScope) {
        this@bookCoverSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = BookCoverTransitionDefaults.coverKey(bookId)),
            animatedVisibilityScope = animatedVisibilityScope,
            clipInOverlayDuringTransition = OverlayClip(coverShape),
            enter = EnterTransition.None,
            exit = ExitTransition.None,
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
    return with(sharedTransitionScope) {
        this@epubNativeCoverSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = BookCoverTransitionDefaults.coverKey(bookId)),
            animatedVisibilityScope = animatedVisibilityScope,
            clipInOverlayDuringTransition = OverlayClip(transitionShape),
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = { _, _ -> BookCoverTransitionDefaults.BoundsSpring },
            zIndexInOverlay = 1f,
        )
    }
}
