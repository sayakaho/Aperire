package com.dollchestra.aperire.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.motion.bookCoverSharedBounds
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.collection.LruCache
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.bookCoverShape
import kotlin.math.abs

/**
 * 全局轻量封面位图内存 LRU 缓存池（容量 60 张降采样位图）。
 */
internal val coverMemoryCache = LruCache<String, ImageBitmap>(60)

/**
 * 多选模式下的浮动选中徽章指示器。
 */
@Composable
private fun SelectionBadge(
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "selection_badge_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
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
                visible = isSelected,
                enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                        scaleIn(
                            initialScale = 0.5f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        ),
                exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                       scaleOut(
                           targetScale = 0.5f,
                           animationSpec = spring(stiffness = Spring.StiffnessMedium)
                       )
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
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

private val ListCardHeight: Dp = 140.dp

/**
 * 通用书籍卡片容器，支持网格与列表视图模式切换及共享元素转场。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    progressPercent: Float = 0f,
    isOpeningAsCover: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false
) {
    val cardModifier = modifier.fillMaxWidth()

    when (viewMode) {
        BookshelfViewMode.Grid -> {
            GridBookCard(
                book = book,
                onClick = onClick,
                modifier = cardModifier,
                style = style,
                isOpeningAsCover = isOpeningAsCover,
                progressPercent = progressPercent,
                isSelected = isSelected,
                isInSelectionMode = isInSelectionMode,
                onLongClick = onLongClick
            )
        }
        BookshelfViewMode.List -> {
            ListBookCard(
                book = book,
                onClick = onClick,
                modifier = cardModifier,
                style = style,
                progressPercent = progressPercent,
                isOpeningAsCover = isOpeningAsCover,
                isSelected = isSelected,
                isInSelectionMode = isInSelectionMode,
                onLongClick = onLongClick
            )
        }
    }
}

/**
 * 实体书拟物展台与扁平卡片展示包装器。
 * 拟物模式渲染柔和微投影及右侧/下侧 2.5dp 书芯截面；转场时投影与书芯截面自然淡隐，由封面承载共享转场。
 */
@Composable
private fun BookPresentation(
    book: Book,
    modifier: Modifier = Modifier,
    skeuomorphicCover: Boolean = true,
    isOpeningAsCover: Boolean = false
) {
    val coverShape = bookCoverShape(skeuomorphicCover)
    val coverSharedModifier = Modifier.bookCoverSharedBounds(
        bookId = book.id,
        coverShape = coverShape,
        isOpeningAsCover = isOpeningAsCover
    )

    if (skeuomorphicCover) {
        val surfaceColor = MaterialTheme.colorScheme.surface
        val isDark = (surfaceColor.red * 0.299f + surfaceColor.green * 0.587f + surfaceColor.blue * 0.114f) < 0.5f
        val paperColor = if (isDark) Color(0xFF26231E) else Color(0xFFF6F1E8)
        val paperBorder = if (isDark) Color(0xFF38332A) else Color(0xFFE4DCBE)

        Box(
            modifier = modifier.aspectRatio(BUNKOBON_ASPECT_RATIO)
        ) {
            // 1. 底层接触与环境微投影 (Contact & Ambient Shadow) - 留在书架层，转场时不跟随放大
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 2.dp, top = 2.dp)
                    .shadow(
                        elevation = 4.dp,
                        shape = RoundedCornerShape(
                            topStart = 1.dp,
                            bottomStart = 2.dp,
                            topEnd = 6.dp,
                            bottomEnd = 6.dp
                        ),
                        clip = false
                    )
            )

            // 2. 书芯纸叠截面 (Page Block Thickness) - 留在书架层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 2.5.dp, top = 2.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 1.dp,
                            bottomStart = 2.dp,
                            topEnd = 5.dp,
                            bottomEnd = 5.dp
                        )
                    )
                    .background(paperColor)
                    .border(
                        width = 0.5.dp,
                        color = paperBorder,
                        shape = RoundedCornerShape(
                            topStart = 1.dp,
                            bottomStart = 2.dp,
                            topEnd = 5.dp,
                            bottomEnd = 5.dp
                        )
                    )
            ) {
                // 右侧书芯纸页层叠细微明暗纹理
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(2.5.dp)
                        .align(Alignment.CenterEnd)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    paperColor.copy(alpha = 0.6f),
                                    paperColor,
                                    paperBorder.copy(alpha = 0.4f)
                                )
                            )
                        )
                )
            }

            // 3. 封面主体表面 (Front Cover Surface) - 承载 sharedBounds，开书直接飞入阅读器
            Surface(
                shape = coverShape,
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 2.5.dp, bottom = 2.dp)
                    .then(coverSharedModifier)
            ) {
                BookCover(
                    title = book.title,
                    totalChapters = book.totalChapters,
                    bookId = book.id,
                    coverPath = book.coverPath,
                    showSpineLine = true,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        // 扁平现代卡片模式 (Flat Mode)
        Surface(
            shape = coverShape,
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surfaceBright,
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .then(coverSharedModifier)
        ) {
            BookCover(
                title = book.title,
                totalChapters = book.totalChapters,
                bookId = book.id,
                coverPath = book.coverPath,
                showSpineLine = false,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 网格视图书籍卡片。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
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
    onLongClick: (() -> Unit)? = null
) {
    val coverShape = bookCoverShape(style.skeuomorphicCover)
    val selectScale by animateFloatAsState(
        targetValue = if (isSelected) 0.95f else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "grid_select_scale"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.5.dp else 0.dp,
        animationSpec = MotionTokens.SmoothPlacementDp,
        label = "grid_border_width"
    )

    val coverSlot = @Composable {
        Box(modifier = Modifier.fillMaxWidth()) {
            BookPresentation(
                book = book,
                modifier = Modifier.fillMaxWidth(),
                skeuomorphicCover = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover
            )
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(coverShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                )
            }
            if (borderWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(borderWidth, MaterialTheme.colorScheme.primary, coverShape)
                )
            }
            AnimatedVisibility(
                visible = isInSelectionMode || isSelected,
                enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                        scaleIn(
                            initialScale = 0.4f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        ),
                exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                       scaleOut(
                           targetScale = 0.4f,
                           animationSpec = spring(stiffness = Spring.StiffnessMedium)
                       ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                SelectionBadge(isSelected = isSelected)
            }
        }
    }

    val cardModifier = modifier
        .graphicsLayer {
            scaleX = selectScale
            scaleY = selectScale
        }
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

            Column(
                modifier = Modifier.padding(horizontal = 2.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = if (style.twoLineTitle) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                    CircularProgressIndicator(
                        progress = { progressPercent.coerceIn(0f, 1f) },
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                }
            }
        }
    }
}

/**
 * 列表视图书籍卡片。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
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
    onLongClick: (() -> Unit)? = null
) {
    val cardShape = RoundedCornerShape(12.dp)
    val selectScale by animateFloatAsState(
        targetValue = if (isSelected) 0.97f else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "list_select_scale"
    )
    val borderAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "list_border_alpha"
    )

    val baseContainerColor = MaterialTheme.colorScheme.primary
        .copy(alpha = 0.035f)
        .compositeOver(MaterialTheme.colorScheme.surfaceBright)

    Surface(
        shape = cardShape,
        shadowElevation = if (style.showCardShadow) 3.dp else 0.dp,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                .compositeOver(baseContainerColor)
        } else {
            baseContainerColor
        },
        modifier = modifier
            .graphicsLayer {
                scaleX = selectScale
                scaleY = selectScale
            }
            .height(ListCardHeight)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                    .padding(6.dp)
            ) {
            BookPresentation(
                book = book,
                modifier = Modifier.fillMaxHeight(),
                skeuomorphicCover = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover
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
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }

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

                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (style.showProgressIndicator) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                LinearProgressIndicator(
                                    progress = { progressPercent.coerceIn(0f, 1f) },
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
                                    Box(
                                        contentAlignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .clip(seriesShape)
                                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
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
                                    ) {
                                        Text(
                                            text = formatSeriesPosition(book.seriesPosition!!),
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

        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = borderAlpha
                }
                .border(2.dp, MaterialTheme.colorScheme.primary, cardShape)
        )

        AnimatedVisibility(
            visible = isInSelectionMode || isSelected,
            enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                    scaleIn(
                        initialScale = 0.4f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ),
            exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                   scaleOut(
                       targetScale = 0.4f,
                       animationSpec = spring(stiffness = Spring.StiffnessMedium)
                   ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
        ) {
            SelectionBadge(isSelected = isSelected)
        }
    }
}
}

/**
 * 标准文库本书封组件。
 * 遵循 1 : √2 白银比例，融合书脊装订压槽、漫反射覆膜微光与古典文库装帧。
 */
@Composable
fun BookCover(
    title: String,
    totalChapters: Int,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    showSpineLine: Boolean = true
) {
    val coverBitmap by rememberCoverBitmap(bookId = bookId, coverPath = coverPath)
    val coverShape = bookCoverShape(showSpineLine)

    if (coverBitmap != null) {
        Box(
            modifier = modifier
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .clip(coverShape)
        ) {
            Image(
                bitmap = coverBitmap!!,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // 物理拟物光影层 (Spine Curve + Hinge Crease + Sheen + Bevel Highlight)
            if (showSpineLine) {
                // 1. 书脊微立体柱面弧度与装订折痕深压槽 (KOReader/Apple Books 级高精多段物理渐变)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.14f)
                        .align(Alignment.CenterStart)
                        .background(
                            Brush.horizontalGradient(
                                0.000f to Color.Black.copy(alpha = 0.22f),
                                0.015f to Color.White.copy(alpha = 0.14f),
                                0.045f to Color.Transparent,
                                0.065f to Color.Black.copy(alpha = 0.28f),
                                0.082f to Color.White.copy(alpha = 0.20f),
                                0.135f to Color.Transparent
                            )
                        )
                )

                // 2. 封面斜向漫反射亚光微覆膜 (Surface Sheen)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                0.0f to Color.White.copy(alpha = 0.07f),
                                0.35f to Color.Transparent
                            )
                        )
                )

                // 3. 封皮翻页切口边缘微倒角高光 (Right Edge Bevel Highlight)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .align(Alignment.CenterEnd)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.15f),
                                    Color.White.copy(alpha = 0.08f),
                                    Color.White.copy(alpha = 0.15f)
                                )
                            )
                        )
                )
            }
        }
        return
    }

    // 无封面书籍（Default Placeholder Cover）重构为经典文库本装帧
    val palette = rememberLiteraryCoverPalette(title)

    Box(
        modifier = modifier
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .clip(coverShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.background,
                        palette.backgroundGradientEnd
                    )
                )
            )
    ) {
        // 文库本古典双线烫金框与优雅排版
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .border(
                    width = 1.dp,
                    color = palette.accentBorder,
                    shape = RoundedCornerShape(2.dp)
                )
                .padding(2.5.dp)
                .border(
                    width = 0.5.dp,
                    color = palette.accentBorder.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(1.dp)
                )
                .padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 22.dp)
            ) {
                // 书名首字雅致印章
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .border(
                            width = 0.75.dp,
                            color = palette.accentBorder.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .background(palette.accentBorder.copy(alpha = 0.12f))
                ) {
                    Text(
                        text = title.take(1),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryText,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 精致文库图书名
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    lineHeight = 15.sp,
                    letterSpacing = 0.25.sp
                )
            }
        }

        // 实体书仿真腰封 (Obi Strip) - 极具收藏实体感
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(palette.obiBackground)
                .border(
                    width = 0.5.dp,
                    color = palette.accentBorder.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(0.dp)
                )
                .padding(horizontal = 6.dp, vertical = 3.5.dp)
        ) {
            Text(
                text = stringResource(R.string.book_total_chapters, totalChapters),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = palette.obiText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 10.sp
            )
        }

        // 物理拟物光影层 (Spine Crease + Sheen)
        if (showSpineLine) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.14f)
                    .align(Alignment.CenterStart)
                    .background(
                        Brush.horizontalGradient(
                            0.000f to Color.Black.copy(alpha = 0.22f),
                            0.015f to Color.White.copy(alpha = 0.14f),
                            0.045f to Color.Transparent,
                            0.065f to Color.Black.copy(alpha = 0.28f),
                            0.082f to Color.White.copy(alpha = 0.20f),
                            0.135f to Color.Transparent
                        )
                    )
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            0.0f to Color.White.copy(alpha = 0.07f),
                            0.35f to Color.Transparent
                        )
                    )
            )
        }
    }
}

private data class LiteraryCoverPalette(
    val background: Color,
    val backgroundGradientEnd: Color,
    val primaryText: Color,
    val accentBorder: Color,
    val obiBackground: Color,
    val obiText: Color
)

/**
 * 根据书名哈希生成典雅的日本文库本/古典藏书色彩方案
 */
@Composable
private fun rememberLiteraryCoverPalette(title: String): LiteraryCoverPalette {
    val palettes = remember {
        listOf(
            // 1. 经典藏青 (Classic Indigo Navy)
            LiteraryCoverPalette(
                background = Color(0xFF1E293B),
                backgroundGradientEnd = Color(0xFF131B27),
                primaryText = Color(0xFFF1F5F9),
                accentBorder = Color(0xFF94A3B8).copy(alpha = 0.45f),
                obiBackground = Color(0xFF0F172A).copy(alpha = 0.85f),
                obiText = Color(0xFFCBD5E1)
            ),
            // 2. 典雅酒红 (Burgundy Crimson)
            LiteraryCoverPalette(
                background = Color(0xFF3B1824),
                backgroundGradientEnd = Color(0xFF260F17),
                primaryText = Color(0xFFFDF2F8),
                accentBorder = Color(0xFFF472B6).copy(alpha = 0.40f),
                obiBackground = Color(0xFF240D15).copy(alpha = 0.85f),
                obiText = Color(0xFFFBCFE8)
            ),
            // 3. 竹林深墨 (Forest Pine)
            LiteraryCoverPalette(
                background = Color(0xFF1B2E24),
                backgroundGradientEnd = Color(0xFF111E17),
                primaryText = Color(0xFFF0FDF4),
                accentBorder = Color(0xFF86EFAC).copy(alpha = 0.40f),
                obiBackground = Color(0xFF0D1712).copy(alpha = 0.85f),
                obiText = Color(0xFFBBF7D0)
            ),
            // 4. 玄黑古籍 (Charcoal Obsidian)
            LiteraryCoverPalette(
                background = Color(0xFF22201E),
                backgroundGradientEnd = Color(0xFF171513),
                primaryText = Color(0xFFFEF3C7),
                accentBorder = Color(0xFFFCD34D).copy(alpha = 0.40f),
                obiBackground = Color(0xFF151412).copy(alpha = 0.88f),
                obiText = Color(0xFFFDE68A)
            ),
            // 5. 沉稳板岩 (Warm Slate Paper)
            LiteraryCoverPalette(
                background = Color(0xFF2D3748),
                backgroundGradientEnd = Color(0xFF1A202C),
                primaryText = Color(0xFFEDF2F7),
                accentBorder = Color(0xFFCBD5E0).copy(alpha = 0.45f),
                obiBackground = Color(0xFF1A202C).copy(alpha = 0.85f),
                obiText = Color(0xFFE2E8F0)
            )
        )
    }
    val hash = abs(title.hashCode())
    return palettes[hash % palettes.size]
}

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



