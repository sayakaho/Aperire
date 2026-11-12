package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.navigation.coverAnchor

// ============================================================================
// 1. 状态模型与视觉配置 (Data Models & Visual Tokens)
// ============================================================================

/**
 * 书架卡片多选状态（支持单书二态与分组三态表达）。
 */
enum class CardSelectionState {
    None,
    Partial,
    Selected;

    val isActive: Boolean
        get() = this != None

    companion object {
        fun fromBoolean(isSelected: Boolean): CardSelectionState =
            if (isSelected) Selected else None
    }
}

/**
 * 根据当前选中书籍 ID 集合，推导分组卡片的三态选择状态。
 */
fun BookGroup.resolveSelectionState(selectedBookIds: Set<Long>): CardSelectionState {
    if (books.isEmpty() || selectedBookIds.isEmpty()) return CardSelectionState.None
    val selectedCount = books.count { it.id in selectedBookIds }
    return when (selectedCount) {
        0 -> CardSelectionState.None
        books.size -> CardSelectionState.Selected
        else -> CardSelectionState.Partial
    }
}

/**
 * 书籍卡片基础尺寸、形状与统一色彩规范。
 */
object BookCardDefaults {
    val CardShape = RoundedCornerShape(12.dp)
    val ListCardHeight: Dp = 140.dp
    val GalleryItemWidth: Dp = 76.dp

    /**
     * 计算自适应环境明暗的防融边微切口描边色。
     */
    @Composable
    fun rememberCutEdgeColor(): Color {
        val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        return if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    }

    /**
     * 统一浮岛卡片容器底色（基于 surfaceBright 注入极低浓度 primary）。
     */
    @Composable
    fun rememberBaseContainerColor(): Color {
        return MaterialTheme.colorScheme.primary
            .copy(alpha = 0.035f)
            .compositeOver(MaterialTheme.colorScheme.surfaceBright)
    }

    /**
     * 根据选中状态动态计算列表卡片底色。
     */
    @Composable
    fun rememberContainerColor(selectionState: CardSelectionState): Color {
        val baseContainerColor = rememberBaseContainerColor()
        val targetColor = when (selectionState) {
            CardSelectionState.Selected -> MaterialTheme.colorScheme.primaryContainer
                .copy(alpha = 0.35f)
                .compositeOver(baseContainerColor)
            CardSelectionState.Partial -> MaterialTheme.colorScheme.primaryContainer
                .copy(alpha = 0.16f)
                .compositeOver(baseContainerColor)
            CardSelectionState.None -> baseContainerColor
        }
        val animatedColor by animateColorAsState(
            targetValue = targetColor,
            animationSpec = MotionTokens.smoothPlacement(),
            label = "card_container_color"
        )
        return animatedColor
    }
}

/**
 * 书籍卡片展示与视觉动效配置。
 */
@Immutable
data class BookCardStyle(
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
    val showCardShadow: Boolean = false,
    val twoLineTitle: Boolean = false,
    val coverOnly: Boolean = false
) {
    companion object {
        val Default = BookCardStyle()
    }
}

// ============================================================================
// 2. 内部交互微组件与外壳 (Internal Atomic Overlays & Shells)
// ============================================================================

/**
 * 多选模式下的浮动选中徽章指示器，支持未选、半选（横杠）与全选（对勾）三态过渡。
 */
@Composable
private fun SelectionBadge(
    state: CardSelectionState,
    modifier: Modifier = Modifier
) {
    val isActive = state.isActive
    val backgroundColor by animateColorAsState(
        targetValue = when (state) {
            CardSelectionState.Selected -> MaterialTheme.colorScheme.primary
            CardSelectionState.Partial -> MaterialTheme.colorScheme.primaryContainer
            CardSelectionState.None -> MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "selection_badge_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "selection_badge_border"
    )

    Surface(
        shape = CircleShape,
        color = backgroundColor,
        border = BorderStroke(1.5.dp, borderColor),
        shadowElevation = 2.dp,
        modifier = modifier.size(24.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedVisibility(
                visible = isActive,
                enter = fadeIn(animationSpec = MotionTokens.snappyToggle()) +
                        scaleIn(
                            initialScale = 0.5f,
                            animationSpec = MotionTokens.snappyToggle()
                        ),
                exit = fadeOut(animationSpec = MotionTokens.snappyToggle()) +
                       scaleOut(
                            targetScale = 0.5f,
                            animationSpec = MotionTokens.snappyToggle()
                       )
            ) {
                Icon(
                    imageVector = if (state == CardSelectionState.Partial) {
                        Icons.Default.Remove
                    } else {
                        Icons.Default.Check
                    },
                    contentDescription = null,
                    tint = if (state == CardSelectionState.Partial) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * 封面多选模式叠加层（半透明 scrim + 边框 + 动画三态徽章）。
 */
@Composable
private fun CompactCircularProgressIndicator(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Spacer(
        modifier = modifier.drawWithCache {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(
                width = (size.width - strokePx).coerceAtLeast(0f),
                height = (size.height - strokePx).coerceAtLeast(0f)
            )
            val topLeft = Offset(inset, inset)
            val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
            val sweepAngle = 360f * clampedProgress
            onDrawBehind {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                if (sweepAngle > 0f) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = sweepAngle,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = stroke
                    )
                }
            }
        }
    )
}

@Composable
private fun CompactLinearProgressIndicator(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Spacer(
        modifier = modifier
            .height(4.dp)
            .drawWithCache {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                val fillWidth = size.width * clampedProgress
                onDrawBehind {
                    drawRoundRect(
                        color = trackColor,
                        cornerRadius = radius,
                        size = size
                    )
                    if (fillWidth > 0f) {
                        drawRoundRect(
                            color = color,
                            cornerRadius = radius,
                            size = Size(width = fillWidth, height = size.height)
                        )
                    }
                }
            }
    )
}

@Composable
private fun BoxScope.CoverSelectionOverlay(
    selectionState: CardSelectionState,
    isInSelectionMode: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    badgePadding: Dp = 6.dp
) {
    val badgeVisibleState = remember { MutableTransitionState(false) }
    badgeVisibleState.targetState = isInSelectionMode || selectionState.isActive

    if (selectionState.isActive) {
        val scrimAlpha = if (selectionState == CardSelectionState.Selected) 0.14f else 0.08f
        val borderWidth = if (selectionState == CardSelectionState.Selected) 2.dp else 1.5.dp
        val borderAlpha = if (selectionState == CardSelectionState.Selected) 1f else 0.7f
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = scrimAlpha))
                .border(borderWidth, MaterialTheme.colorScheme.primary.copy(alpha = borderAlpha), shape)
        )
    }
    AnimatedVisibility(
        visibleState = badgeVisibleState,
        enter = fadeIn(animationSpec = MotionTokens.snappyToggle()) +
                scaleIn(
                    initialScale = 0.4f,
                    animationSpec = MotionTokens.snappyToggle()
                ),
        exit = fadeOut(animationSpec = MotionTokens.snappyToggle()) +
               scaleOut(
                    targetScale = 0.4f,
                    animationSpec = MotionTokens.snappyToggle()
               ),
        modifier = modifier
            .align(Alignment.TopEnd)
            .padding(badgePadding)
    ) {
        SelectionBadge(state = selectionState)
    }
}

/**
 * 网格视图卡片通用物理与交互容器壳：
 * 统一承载封面展台槽、精确对齐封面的三态选中蒙层与徽章、0.95f 弹性缩放、点击/长按手势及底部标题槽。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: CardSelectionState,
    isInSelectionMode: Boolean,
    style: BookCardStyle,
    title: String,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
    prewarmKey: Any? = onPressDown,
    titleFontWeight: FontWeight = FontWeight.Medium,
    coverContent: @Composable BoxScope.() -> Unit,
    subtitleContent: @Composable RowScope.() -> Unit
) {
    val coverShape = bookCoverShape(style.skeuomorphicCover)
    // 常规滚动时不挂载动画与图层节点，仅在首次进入多选/选中态时按需启用
    var selectionChromeMounted by remember {
        mutableStateOf(isInSelectionMode || selectionState.isActive)
    }
    if (isInSelectionMode || selectionState.isActive) {
        selectionChromeMounted = true
    }

    val selectScale = if (selectionChromeMounted) {
        val animatedScale by animateFloatAsState(
            targetValue = if (selectionState == CardSelectionState.Selected) 0.95f else 1f,
            animationSpec = MotionTokens.BouncyInteractiveFloat,
            label = "grid_card_select_scale"
        )
        animatedScale
    } else {
        1f
    }

    val coverSlot = @Composable {
        Box(modifier = Modifier.fillMaxWidth()) {
            coverContent()

            if (selectionChromeMounted) {
                val faceInset = if (style.skeuomorphicCover) PageBlockDepth else 0.dp
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(end = faceInset, bottom = faceInset)
                ) {
                    CoverSelectionOverlay(
                        selectionState = selectionState,
                        isInSelectionMode = isInSelectionMode,
                        shape = coverShape,
                        badgePadding = 6.dp
                    )
                }
            }
        }
    }

    val baseModifier = modifier.fillMaxWidth()
    val scaleModifier = if (selectionChromeMounted) {
        baseModifier.graphicsLayer {
            scaleX = selectScale
            scaleY = selectScale
        }
    } else {
        baseModifier
    }
    val cardModifier = scaleModifier
        .onPressDownPrewarm(onPressDown, key = prewarmKey, guardScroll = true)
        .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )

    if (style.coverOnly) {
        Box(modifier = cardModifier) {
            coverSlot()
        }
    } else {
        Column(modifier = cardModifier) {
            coverSlot()

            Spacer(modifier = Modifier.height(6.dp))

            Column(modifier = Modifier.padding(horizontal = 2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = titleFontWeight,
                    maxLines = if (style.twoLineTitle) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    subtitleContent()
                }
            }
        }
    }
}

/**
 * 列表视图卡片通用物理与交互容器壳：
 * 统一承载 12.dp 圆角浮岛 Surface、0.5.dp 防融边微切口、多选态底色/边框/缩放过渡、
 * 整卡级触摸水波纹（Ripple）与长按手势，以及右上角三态多选徽章。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: CardSelectionState,
    isInSelectionMode: Boolean,
    showCardShadow: Boolean,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
    prewarmKey: Any? = onPressDown,
    content: @Composable BoxScope.(containerColor: Color) -> Unit
) {
    val cardShape = BookCardDefaults.CardShape
    var selectionChromeMounted by remember {
        mutableStateOf(isInSelectionMode || selectionState.isActive)
    }
    if (isInSelectionMode || selectionState.isActive) {
        selectionChromeMounted = true
    }

    val selectScale = if (selectionChromeMounted) {
        val animatedScale by animateFloatAsState(
            targetValue = if (selectionState == CardSelectionState.Selected) 0.97f else 1f,
            animationSpec = MotionTokens.BouncyInteractiveFloat,
            label = "list_card_select_scale"
        )
        animatedScale
    } else {
        1f
    }
    val borderAlpha = if (selectionChromeMounted) {
        val animatedAlpha by animateFloatAsState(
            targetValue = when (selectionState) {
                CardSelectionState.Selected -> 1f
                CardSelectionState.Partial -> 0.65f
                CardSelectionState.None -> 0f
            },
            animationSpec = if (selectionState.isActive) {
                MotionTokens.snappyToggle()
            } else {
                tween(durationMillis = 150, easing = MotionTokens.M3AccelerateEasing)
            },
            label = "list_card_border_alpha"
        )
        animatedAlpha
    } else {
        0f
    }

    val cutEdgeColor = BookCardDefaults.rememberCutEdgeColor()
    val defaultBorder = remember(cutEdgeColor, showCardShadow) {
        if (!showCardShadow) BorderStroke(0.5.dp, cutEdgeColor) else null
    }
    val cardBorder = when {
        borderAlpha > 0.02f -> BorderStroke(
            width = if (selectionState == CardSelectionState.Selected) 2.dp else 1.5.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = borderAlpha)
        )
        else -> defaultBorder
    }

    val containerColor = if (selectionChromeMounted) {
        BookCardDefaults.rememberContainerColor(selectionState)
    } else {
        BookCardDefaults.rememberBaseContainerColor()
    }
    val shadowElevation = if (showCardShadow) 3.dp else 0.dp

    val surfaceModifier = modifier.fillMaxWidth().let { base ->
        if (selectionChromeMounted) {
            base.graphicsLayer {
                scaleX = selectScale
                scaleY = selectScale
            }
        } else {
            base
        }
    }

    Surface(
        shape = cardShape,
        shadowElevation = shadowElevation,
        color = containerColor,
        border = cardBorder,
        modifier = surfaceModifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .onPressDownPrewarm(onPressDown, key = prewarmKey, guardScroll = true)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            content(containerColor)

            if (selectionChromeMounted) {
                val badgeVisibleState = remember { MutableTransitionState(false) }
                badgeVisibleState.targetState = isInSelectionMode || selectionState.isActive
                AnimatedVisibility(
                    visibleState = badgeVisibleState,
                    enter = fadeIn(animationSpec = MotionTokens.snappyToggle()) +
                            scaleIn(
                                initialScale = 0.4f,
                                animationSpec = MotionTokens.snappyToggle()
                            ),
                    exit = fadeOut(animationSpec = MotionTokens.snappyToggle()) +
                           scaleOut(
                                targetScale = 0.4f,
                                animationSpec = MotionTokens.snappyToggle()
                            ),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    SelectionBadge(state = selectionState)
                }
            }
        }
    }
}

// ============================================================================
// 3. 单书卡片组件 (Single Book Cards)
// ============================================================================

/**
 * 通用书籍卡片容器，支持网格与列表视图模式切换及共享元素转场。
 */
@Composable
fun BookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    progressPercent: Float = 0f,
    isOpeningAsCover: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    coverTargetSizePx: IntSize? = null
) {
    when (viewMode) {
        BookshelfViewMode.Grid -> GridBookCard(
            book = book,
            onClick = onClick,
            modifier = modifier,
            style = style,
            isOpeningAsCover = isOpeningAsCover,
            progressPercent = progressPercent,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            onPressDown = onPressDown,
            coverTargetSizePx = coverTargetSizePx
        )
        BookshelfViewMode.List -> ListBookCard(
            book = book,
            onClick = onClick,
            modifier = modifier,
            style = style,
            progressPercent = progressPercent,
            isOpeningAsCover = isOpeningAsCover,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            onPressDown = onPressDown,
            coverTargetSizePx = coverTargetSizePx
        )
    }
}

/**
 * 网格视图单本书籍卡片。
 */
@Composable
fun GridBookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BookCardStyle = BookCardStyle.Default,
    isOpeningAsCover: Boolean = false,
    progressPercent: Float = 0f,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    coverTargetSizePx: IntSize? = null
) {
    GridCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = CardSelectionState.fromBoolean(isSelected),
        isInSelectionMode = isInSelectionMode,
        style = style,
        title = book.title,
        modifier = modifier,
        onPressDown = onPressDown,
        prewarmKey = if (onPressDown != null) book.id to isOpeningAsCover else null,
        titleFontWeight = FontWeight.Medium,
        coverContent = {
            BookCover(
                book = book,
                skeuomorphic = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover,
                targetSizePx = coverTargetSizePx
            )
        },
        subtitleContent = {
            val authorText = if (!book.author.isNullOrBlank()) {
                book.author
            } else {
                book.format.uppercase()
            }
            Text(
                text = authorText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(6.dp))
            CompactCircularProgressIndicator(
                progress = progressPercent,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.size(13.dp)
            )
        }
    )
}

/**
 * 列表视图单本书籍卡片。
 */
@Composable
fun ListBookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BookCardStyle = BookCardStyle.Default,
    progressPercent: Float = 0f,
    isOpeningAsCover: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    coverTargetSizePx: IntSize? = null
) {
    val selectionState = CardSelectionState.fromBoolean(isSelected)
    val badgeEndInset = if (isInSelectionMode || selectionState.isActive) 32.dp else 0.dp
    val density = LocalDensity.current
    val resolvedCoverSizePx = coverTargetSizePx ?: remember(density) {
        val heightPx = with(density) { (BookCardDefaults.ListCardHeight - 12.dp).toPx() }
            .roundToInt()
            .coerceAtLeast(1)
        val widthPx = (heightPx * BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(widthPx, heightPx)
    }

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        showCardShadow = style.showCardShadow,
        modifier = modifier.height(BookCardDefaults.ListCardHeight),
        onPressDown = onPressDown,
        prewarmKey = if (onPressDown != null) book.id to isOpeningAsCover else null,
    ) { containerColor ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
        ) {
            BookCover(
                book = book,
                modifier = Modifier.fillMaxHeight(),
                skeuomorphic = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover,
                targetSizePx = resolvedCoverSizePx
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = badgeEndInset)
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!book.author.isNullOrBlank()) {
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.2.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!book.description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = book.description,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
                            ),
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.Bottom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp)
                ) {
                    if (style.showProgressIndicator) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CompactLinearProgressIndicator(
                                progress = progressPercent,
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.weight(1f)
                            )

                            Text(
                                text = "${(progressPercent * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    val hasSeries = !book.series.isNullOrBlank()
                    val hasPosition = book.seriesPosition != null
                    if (hasSeries || hasPosition) {
                        if (style.showProgressIndicator) {
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (hasSeries) {
                                val seriesShape = if (hasPosition) {
                                    RoundedCornerShape(
                                        topStart = 999.dp,
                                        bottomStart = 999.dp,
                                        topEnd = 2.dp,
                                        bottomEnd = 2.dp
                                    )
                                } else {
                                    PillShape
                                }
                                val seriesBackgroundColor = MaterialTheme.colorScheme.secondaryContainer
                                    .copy(alpha = 0.7f)
                                    .compositeOver(containerColor)
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .clip(seriesShape)
                                        .background(seriesBackgroundColor)
                                        .padding(
                                            start = 8.dp,
                                            end = if (hasPosition) 6.dp else 8.dp,
                                            top = 2.dp,
                                            bottom = 2.dp
                                        )
                                        .weight(1f, fill = false)
                                ) {
                                    Text(
                                        text = book.series,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (hasPosition) {
                                val positionShape = if (hasSeries) {
                                    RoundedCornerShape(
                                        topStart = 2.dp,
                                        bottomStart = 2.dp,
                                        topEnd = 999.dp,
                                        bottomEnd = 999.dp
                                    )
                                } else {
                                    PillShape
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .clip(positionShape)
                                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                                        .padding(
                                            start = if (hasSeries) 6.dp else 8.dp,
                                            end = 8.dp,
                                            top = 2.dp,
                                            bottom = 2.dp
                                        )
                                        .weight(1f, fill = false)
                                ) {
                                    Text(
                                        text = formatSeriesPosition(book.seriesPosition),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 4. 分组聚合卡片组件 (Book Group Cards)
// ============================================================================

/**
 * 书架作者/系列聚合分组卡片，支持网格与列表双模呈现及整组长按多选。
 */
@Composable
fun BookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onBookClick: ((Book) -> Unit)? = null,
    onBookLongClick: ((Book) -> Unit)? = null,
    isBookOpeningAsCover: ((Book) -> Boolean)? = null,
    onBookPrewarm: ((Book, Boolean) -> Unit)? = null,
    selectionState: CardSelectionState = CardSelectionState.None,
    selectedBookIds: Set<Long> = emptySet(),
    isInSelectionMode: Boolean = false,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    coverTargetSizePx: IntSize? = null
) {
    val effectiveSelection = if (selectionState.isActive || selectedBookIds.isEmpty()) {
        selectionState
    } else {
        group.resolveSelectionState(selectedBookIds)
    }

    when (viewMode) {
        BookshelfViewMode.Grid -> GridBookGroupCard(
            group = group,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            selectionState = effectiveSelection,
            isInSelectionMode = isInSelectionMode,
            style = style,
            coverTargetSizePx = coverTargetSizePx
        )
        BookshelfViewMode.List -> ListBookGroupCard(
            group = group,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            onBookClick = onBookClick,
            onBookLongClick = onBookLongClick,
            isBookOpeningAsCover = isBookOpeningAsCover,
            onBookPrewarm = onBookPrewarm,
            selectionState = effectiveSelection,
            selectedBookIds = selectedBookIds,
            isInSelectionMode = isInSelectionMode,
            style = style
        )
    }
}

/**
 * 网格视图书架分组卡片，复用 [GridCardShell] 与 [GroupCoverCollage] 拟物舞台。
 */
@Composable
fun GridBookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selectionState: CardSelectionState = CardSelectionState.None,
    isInSelectionMode: Boolean = false,
    style: BookCardStyle = BookCardStyle.Default,
    coverTargetSizePx: IntSize? = null
) {
    GridCardShell(
        title = group.name,
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        style = style,
        modifier = modifier,
        titleFontWeight = FontWeight.SemiBold,
        coverContent = {
            GroupCoverCollage(
                group = group,
                skeuomorphic = style.skeuomorphicCover,
                coverTargetSizePx = coverTargetSizePx,
                modifier = Modifier.fillMaxWidth()
            )
        },
        subtitleContent = {
            Text(
                text = stringResource(R.string.bookshelf_group_book_count, group.bookCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

/**
 * 列表视图书架分组卡片：
 * 依托 [ListCardShell] 实现全卡统一按压水波纹、长按选择缩放与三态角标；
 * 头部第一行展示标题/系列名，第二行展示作者（若为系列）与册数入口；
 * 下方为水平画廊滚动容器，支持单册独立点击阅读或长按单选。
 */
@Composable
fun ListBookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onBookClick: ((Book) -> Unit)? = null,
    onBookLongClick: ((Book) -> Unit)? = null,
    isBookOpeningAsCover: ((Book) -> Boolean)? = null,
    onBookPrewarm: ((Book, Boolean) -> Unit)? = null,
    selectionState: CardSelectionState = CardSelectionState.None,
    selectedBookIds: Set<Long> = emptySet(),
    isInSelectionMode: Boolean = false,
    style: BookCardStyle = BookCardStyle.Default
) {
    val effectiveSelection = if (selectionState.isActive || selectedBookIds.isEmpty()) {
        selectionState
    } else {
        group.resolveSelectionState(selectedBookIds)
    }

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = effectiveSelection,
        isInSelectionMode = isInSelectionMode,
        showCardShadow = style.showCardShadow,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
            ) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        end = if (isInSelectionMode || selectionState.isActive) 28.dp else 0.dp
                    )
                )

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val authorText = if (group.type == BookshelfGroupBy.Series) {
                        group.books.firstOrNull { !it.author.isNullOrBlank() }?.author?.trim()
                    } else {
                        null
                    }

                    if (!authorText.isNullOrBlank()) {
                        Text(
                            text = authorText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.2.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bookshelf_group_book_count, group.bookCount),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(group.books, key = { it.id }, contentType = { "gallery_book" }) { book ->
                    val isOpeningAsCover = isBookOpeningAsCover?.invoke(book) ?: false
                    GalleryBookItem(
                        book = book,
                        onClick = {
                            if (onBookClick != null) onBookClick(book) else onClick()
                        },
                        onLongClick = onBookLongClick?.let { { it(book) } },
                        onPressDown = if (onBookPrewarm != null) {
                            { onBookPrewarm(book, isOpeningAsCover) }
                        } else {
                            null
                        },
                        isOpeningAsCover = isOpeningAsCover,
                        isSelected = book.id in selectedBookIds,
                        isInSelectionMode = isInSelectionMode,
                        skeuomorphic = style.skeuomorphicCover
                    )
                }
            }
        }
    }
}

/**
 * 画廊内的单本书籍微缩卡片，纯封面陈列，保持文库本比例。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryBookItem(
    book: Book,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onPressDown: (() -> Unit)?,
    isOpeningAsCover: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier
) {
    val coverShape = bookCoverShape(skeuomorphic)
    val density = LocalDensity.current
    val targetSizePx = remember(density) {
        val widthPx = with(density) { BookCardDefaults.GalleryItemWidth.toPx() }.roundToInt().coerceAtLeast(1)
        val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(widthPx, heightPx)
    }
    val activeTransition = LocalActiveCoverTransition.current
    val isTransitionTarget = isOpeningAsCover && activeTransition != null && activeTransition.bookId == book.id
    val baseAlpha = if (isTransitionTarget) activeTransition.baseAlpha else 1f
    val hideFace = isTransitionTarget && activeTransition.hideSourceFace

    Box(
        modifier = modifier
            .width(BookCardDefaults.GalleryItemWidth)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .then(if (isOpeningAsCover) Modifier.coverAnchor(book.id, targetSizePx) else Modifier)
            .clip(coverShape)
            .onPressDownPrewarm(
                onPressDown = onPressDown,
                key = book.id to isOpeningAsCover,
                guardScroll = true,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        BookCoverArtwork(
            title = book.title,
            bookId = book.id,
            coverPath = book.coverPath,
            shape = coverShape,
            showSpineLine = skeuomorphic,
            targetSizePx = targetSizePx,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (hideFace) 0f else baseAlpha }
        )

        if (isInSelectionMode || isSelected) {
            CoverSelectionOverlay(
                selectionState = CardSelectionState.fromBoolean(isSelected),
                isInSelectionMode = isInSelectionMode,
                shape = coverShape,
                badgePadding = 4.dp
            )
        }
    }
}

/**
 * 分组多封面拼贴容器（供 Grid 模式使用），依托 [BookCoverStage] 提供与单书一致的 3D 纸张书口与微高光切边。
 */
@Composable
private fun GroupCoverCollage(
    group: BookGroup,
    skeuomorphic: Boolean,
    coverTargetSizePx: IntSize? = null,
    modifier: Modifier = Modifier
) {
    val containerShape = bookCoverShape(skeuomorphic)
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cutEdgeColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val previewBooks = group.books.take(4)

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = containerShape,
        surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        when (previewBooks.size) {
            0 -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .coverLighting(containerShape, cutEdgeColor, showSpineLine = skeuomorphic)
                )
            }
            1 -> {
                val single = previewBooks[0]
                BookCoverArtwork(
                    title = single.title,
                    bookId = single.id,
                    coverPath = single.coverPath,
                    shape = containerShape,
                    showSpineLine = skeuomorphic,
                    targetSizePx = coverTargetSizePx,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                val tileTargetSizePx = remember(coverTargetSizePx) {
                    coverTargetSizePx?.let {
                        IntSize((it.width / 2).coerceAtLeast(32), (it.height / 2).coerceAtLeast(45))
                    }
                }
                val tileShape = RoundedCornerShape(3.dp)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .coverLighting(containerShape, cutEdgeColor, showSpineLine = false)
                        .padding(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(2) { row ->
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            repeat(2) { col ->
                                val book = previewBooks.getOrNull(row * 2 + col)
                                if (book != null) {
                                    BookCoverArtwork(
                                        title = book.title,
                                        bookId = book.id,
                                        coverPath = book.coverPath,
                                        shape = tileShape,
                                        showSpineLine = false,
                                        targetSizePx = tileTargetSizePx,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clip(tileShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 5. 辅助格式化与 Preview (Utilities & Previews)
// ============================================================================

/**
 * 格式化系列卷号信息。
 */
private fun formatSeriesPosition(position: Float): String {
    val formatted = if (position % 1.0f == 0f) {
        position.toInt().toString()
    } else {
        position.toString()
    }
    return "Vol. $formatted"
}

private val previewMockBook = Book(
    id = 1L,
    title = "雪国",
    author = "川端康成",
    fileUri = "/fake/path/yukiguni.epub",
    fileSize = 1024L * 512L,
    format = "epub",
    charset = "UTF-8",
    totalChapters = 12,
    series = "川端康成文集",
    seriesPosition = 1f
)

@Preview(name = "Grid Book Card - Normal", showBackground = true, widthDp = 160)
@Composable
private fun GridBookCardPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            GridBookCard(
                book = previewMockBook,
                progressPercent = 0.45f,
                onClick = {}
            )
        }
    }
}

@Preview(name = "Grid Book Card - Selected", showBackground = true, widthDp = 160)
@Composable
private fun GridBookCardSelectedPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            GridBookCard(
                book = previewMockBook,
                progressPercent = 0.45f,
                isSelected = true,
                isInSelectionMode = true,
                onClick = {}
            )
        }
    }
}

@Preview(name = "List Book Card - Normal", showBackground = true, widthDp = 360)
@Composable
private fun ListBookCardPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            ListBookCard(
                book = previewMockBook,
                progressPercent = 0.65f,
                onClick = {}
            )
        }
    }
}

@Preview(name = "Book Card - Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookCardDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Box(modifier = Modifier.padding(16.dp)) {
            ListBookCard(
                book = previewMockBook,
                progressPercent = 0.65f,
                isSelected = true,
                isInSelectionMode = true,
                onClick = {}
            )
        }
    }
}
