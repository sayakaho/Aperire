package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.resolveDisplayName
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.navigation.coverAnchor
import kotlin.math.roundToInt

// region 1. 公共配置与核心卡片入口 (Layer 1 - Public Entry Points)

object BookCardDefaults {
    val ListCardHeight: Dp = 140.dp
    /**
     * 列表卡片外层阴影安全留白，由外层 [Modifier.animateItem] 容器承载以确保离屏淡入淡出不裁切 2D 阴影。
     * 上下留白之和等于列表项 10.dp 视觉间距，调用方需从列表 contentPadding / spacedBy 中等量扣减。
     */
    val ListShadowBleedHorizontal: Dp = AperireShadowLevel.Card.bleedHorizontal
    val ListShadowBleedTop: Dp = AperireShadowLevel.Card.bleedTop
    val ListShadowBleedBottom: Dp = AperireShadowLevel.Card.bleedBottom
    val ListShadowBleed: PaddingValues = AperireShadowLevel.Card.bleedInsets
    private val ListCardCoverVerticalPadding: Dp = 12.dp
    private val DarkCutEdgeColor = Color.White.copy(alpha = 0.08f)
    private val LightCutEdgeColor = Color.Black.copy(alpha = 0.05f)

    fun resolveListCoverSizePx(density: Density): IntSize {
        val heightPx = with(density) { (ListCardHeight - ListCardCoverVerticalPadding).toPx() }
            .roundToInt()
            .coerceAtLeast(1)
        val widthPx = (heightPx * BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        return IntSize(widthPx, heightPx)
    }

    @Composable
    fun rememberCutEdgeColor(): Color {
        val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        return if (isDark) DarkCutEdgeColor else LightCutEdgeColor
    }
}

@Immutable
data class BookCardStyle(
    val skeuomorphicCover: Boolean = true,
    val showProgressIndicator: Boolean = true,
    val showImportOriginBadge: Boolean = true,
    val gridTitleDisplay: BookshelfGridTitleDisplay = BookshelfGridTitleDisplay.SingleLine
) {
    companion object {
        val Default = BookCardStyle()
    }
}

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
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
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
            isUploading = isUploading,
            uploadProgress = uploadProgress,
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
            isUploading = isUploading,
            uploadProgress = uploadProgress,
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
    selectedBookIds: Set<Long> = emptySet(),
    isInSelectionMode: Boolean = false,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    uploadingBookProgressMap: Map<Long, Float?> = emptyMap(),
    coverTargetSizePx: IntSize? = null
) {
    val selectionState = remember(group.books, selectedBookIds) {
        group.resolveSelectionState(selectedBookIds)
    }

    when (viewMode) {
        BookshelfViewMode.Grid -> GridBookGroupCard(
            group = group,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            selectionState = selectionState,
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
            selectionState = selectionState,
            selectedBookIds = selectedBookIds,
            isInSelectionMode = isInSelectionMode,
            style = style,
            uploadingBookProgressMap = uploadingBookProgressMap
        )
    }
}

// endregion

// region 2. 网格与列表变体实现 (Layer 2 - View Mode Variants)

private enum class CardSelectionState {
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

private fun BookGroup.resolveSelectionState(selectedBookIds: Set<Long>): CardSelectionState {
    if (books.isEmpty() || selectedBookIds.isEmpty()) return CardSelectionState.None
    val selectedCount = books.count { it.id in selectedBookIds }
    return when (selectedCount) {
        0 -> CardSelectionState.None
        books.size -> CardSelectionState.Selected
        else -> CardSelectionState.Partial
    }
}

private object BookCardTokens {
    val CardShape = RoundedCornerShape(12.dp)
    val GalleryItemWidth: Dp = 76.dp
    val SeriesHeadShape = RoundedCornerShape(
        topStart = CornerSize(50),
        bottomStart = CornerSize(50),
        topEnd = CornerSize(2.dp),
        bottomEnd = CornerSize(2.dp)
    )
    val SeriesTailShape = RoundedCornerShape(
        topStart = CornerSize(2.dp),
        bottomStart = CornerSize(2.dp),
        topEnd = CornerSize(50),
        bottomEnd = CornerSize(50)
    )

    val ListTitleStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.titleSmall.copy(
            fontSize = 14.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    val ListAuthorStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        )
    val ListDescStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.bodySmall.copy(
            fontSize = 10.sp,
            lineHeight = 12.sp
        )
    val GroupCountStyle: TextStyle
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
}

@Composable
private fun GridBookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BookCardStyle = BookCardStyle.Default,
    isOpeningAsCover: Boolean = false,
    progressPercent: Float = 0f,
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onPressDown: (() -> Unit)? = null,
    coverTargetSizePx: IntSize? = null
) {
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val showOriginBadge = style.showImportOriginBadge || isUploading

    GridCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = CardSelectionState.fromBoolean(isSelected),
        isInSelectionMode = isInSelectionMode,
        style = style,
        title = book.title,
        modifier = modifier,
        onPressDown = onPressDown,
        titleFontWeight = FontWeight.Medium,
        coverContent = {
            BookCover(
                book = book,
                skeuomorphic = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover,
                targetSizePx = coverTargetSizePx
            )
        },
        coverFaceOverlay = if (showOriginBadge) {
            {
                BookCoverOriginBadge(
                    origin = importOrigin,
                    isUploading = isUploading,
                    uploadProgress = uploadProgress,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                )
            }
        } else {
            null
        },
        subtitleContent = {
            val authorText = book.author?.takeIf { it.isNotBlank() } ?: book.format.uppercase()
            Text(
                text = authorText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (style.showProgressIndicator) {
                Spacer(modifier = Modifier.width(6.dp))
                CompactCircularProgressIndicator(
                    progress = progressPercent,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    )
}

@Composable
private fun ListBookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BookCardStyle = BookCardStyle.Default,
    progressPercent: Float = 0f,
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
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
        BookCardDefaults.resolveListCoverSizePx(density)
    }
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val showOriginBadge = style.showImportOriginBadge || isUploading
    val faceInset = if (style.skeuomorphicCover) PageBlockDepth else 0.dp

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        modifier = modifier,
        cardModifier = Modifier.height(BookCardDefaults.ListCardHeight),
        onPressDown = onPressDown
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
        ) {
            Box(modifier = Modifier.fillMaxHeight()) {
                BookCover(
                    book = book,
                    modifier = Modifier.fillMaxHeight(),
                    skeuomorphic = style.skeuomorphicCover,
                    isOpeningAsCover = isOpeningAsCover,
                    targetSizePx = resolvedCoverSizePx
                )
                if (showOriginBadge) {
                    BookCoverOriginBadge(
                        origin = importOrigin,
                        isUploading = isUploading,
                        uploadProgress = uploadProgress,
                        compact = true,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = faceInset + 4.dp, bottom = faceInset + 4.dp)
                    )
                }
            }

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
                        style = BookCardTokens.ListTitleStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!book.author.isNullOrBlank()) {
                        Text(
                            text = book.author,
                            style = BookCardTokens.ListAuthorStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!book.description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = book.description,
                            style = BookCardTokens.ListDescStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f),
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
                                text = stringResource(R.string.stats_progress_percent, (progressPercent * 100).toInt()),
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
                                val seriesShape = if (hasPosition) BookCardTokens.SeriesHeadShape else PillShape
                                val seriesBackgroundColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clip(seriesShape)
                                        .background(seriesBackgroundColor)
                                        .padding(
                                            start = 8.dp,
                                            end = if (hasPosition) 6.dp else 8.dp,
                                            top = 2.dp,
                                            bottom = 2.dp
                                        )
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
                                val positionShape = if (hasSeries) BookCardTokens.SeriesTailShape else PillShape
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
                                        text = formatSeriesPosition(book.seriesPosition),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun GridBookGroupCard(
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
        title = group.resolveDisplayName(),
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        style = style,
        modifier = modifier,
        titleFontWeight = FontWeight.SemiBold,
        coverContent = {
            BookCoverCollage(
                books = group.books,
                skeuomorphic = style.skeuomorphicCover,
                coverTargetSizePx = coverTargetSizePx,
                modifier = Modifier.fillMaxWidth()
            )
        },
        subtitleContent = {
            Text(
                text = pluralStringResource(R.plurals.bookshelf_group_book_count, group.bookCount, group.bookCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@Composable
private fun ListBookGroupCard(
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
    style: BookCardStyle = BookCardStyle.Default,
    uploadingBookProgressMap: Map<Long, Float?> = emptyMap()
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnBookLongClick by rememberUpdatedState(onBookLongClick)
    val currentOnBookPrewarm by rememberUpdatedState(onBookPrewarm)

    val density = LocalDensity.current
    val galleryTargetSizePx = remember(density) {
        val widthPx = with(density) { BookCardTokens.GalleryItemWidth.toPx() }.roundToInt().coerceAtLeast(1)
        val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(widthPx, heightPx)
    }

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
            ) {
                Text(
                    text = group.resolveDisplayName(),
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
                    val authorText = remember(group.type, group.books) {
                        if (group.type == BookshelfGroupBy.Series) {
                            group.books.firstOrNull { !it.author.isNullOrBlank() }?.author?.trim()
                        } else {
                            null
                        }
                    }

                    if (!authorText.isNullOrBlank()) {
                        Text(
                            text = authorText,
                            style = BookCardTokens.ListAuthorStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            text = pluralStringResource(R.plurals.bookshelf_group_book_count, group.bookCount, group.bookCount),
                            style = BookCardTokens.GroupCountStyle,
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
                    val hasLongClick = onBookLongClick != null
                    val hasPrewarm = onBookPrewarm != null
                    val itemOnClick = remember(book) {
                        {
                            val handler = currentOnBookClick
                            if (handler != null) handler(book) else currentOnClick()
                        }
                    }
                    val itemOnLongClick = remember(book, hasLongClick) {
                        if (hasLongClick) ({ currentOnBookLongClick?.invoke(book); Unit }) else null
                    }
                    val itemOnPressDown = remember(book, isOpeningAsCover, hasPrewarm) {
                        if (hasPrewarm) ({ currentOnBookPrewarm?.invoke(book, isOpeningAsCover); Unit }) else null
                    }
                    val isBookUploading = uploadingBookProgressMap.containsKey(book.id)
                    val bookUploadProgress = uploadingBookProgressMap[book.id]
                    GalleryBookItem(
                        book = book,
                        onClick = itemOnClick,
                        onLongClick = itemOnLongClick,
                        onPressDown = itemOnPressDown,
                        isOpeningAsCover = isOpeningAsCover,
                        isSelected = book.id in selectedBookIds,
                        isInSelectionMode = isInSelectionMode,
                        skeuomorphic = style.skeuomorphicCover,
                        showImportOriginBadge = style.showImportOriginBadge,
                        isUploading = isBookUploading,
                        uploadProgress = bookUploadProgress,
                        targetSizePx = galleryTargetSizePx,
                        modifier = Modifier.animateItem(
                            fadeInSpec = MotionTokens.SmoothPlacementFloat,
                            placementSpec = MotionTokens.ItemReorderPlacement,
                            fadeOutSpec = MotionTokens.ItemReorderFadeOut,
                        )
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 交互外壳与卡片骨架 (Layer 3 - Shells & Skeletons)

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
    titleFontWeight: FontWeight = FontWeight.Medium,
    coverContent: @Composable BoxScope.() -> Unit,
    coverFaceOverlay: (@Composable BoxScope.() -> Unit)? = null,
    subtitleContent: @Composable RowScope.() -> Unit
) {
    val coverShape = bookCoverShape(style.skeuomorphicCover)
    val selectScaleState = animateFloatAsState(
        targetValue = if (selectionState == CardSelectionState.Selected) 0.95f else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "grid_card_select_scale"
    )

    val cardModifier = modifier
        .fillMaxWidth()
        .graphicsLayer {
            val scale = selectScaleState.value
            scaleX = scale
            scaleY = scale
        }
        .onPressDownPrewarm(onPressDown, guardScroll = true)
        .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )

    if (style.gridTitleDisplay == BookshelfGridTitleDisplay.CoverOnly) {
        Box(modifier = cardModifier) {
            GridCardCoverSlot(
                skeuomorphicCover = style.skeuomorphicCover,
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                coverShape = coverShape,
                coverContent = coverContent,
                coverFaceOverlay = coverFaceOverlay
            )
        }
    } else {
        Column(modifier = cardModifier) {
            GridCardCoverSlot(
                skeuomorphicCover = style.skeuomorphicCover,
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                coverShape = coverShape,
                coverContent = coverContent,
                coverFaceOverlay = coverFaceOverlay
            )

            Spacer(modifier = Modifier.height(6.dp))

            Column(modifier = Modifier.padding(horizontal = 2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = titleFontWeight,
                    maxLines = if (style.gridTitleDisplay == BookshelfGridTitleDisplay.TwoLines) 2 else 1,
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

@Composable
private fun GridCardCoverSlot(
    skeuomorphicCover: Boolean,
    selectionState: CardSelectionState,
    isInSelectionMode: Boolean,
    coverShape: Shape,
    coverContent: @Composable BoxScope.() -> Unit,
    coverFaceOverlay: (@Composable BoxScope.() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        coverContent()

        val faceInset = if (skeuomorphicCover) PageBlockDepth else 0.dp
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(end = faceInset, bottom = faceInset)
        ) {
            coverFaceOverlay?.invoke(this)

            CardSelectionOverlay(
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                shape = coverShape,
                badgePadding = 6.dp,
                showScrim = true
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: CardSelectionState,
    isInSelectionMode: Boolean,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val cardShape = BookCardTokens.CardShape
    val selectScaleState = animateFloatAsState(
        targetValue = if (selectionState == CardSelectionState.Selected) 0.97f else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "list_card_select_scale"
    )

    val containerColorState = rememberAnimatedListContainerColorState(selectionState)

    // 外层承载 animateItem 等布局动画修饰符并预留阴影留白，避免离屏 alpha 合成裁切外扩阴影。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(BookCardDefaults.ListShadowBleed)
    ) {
        Box(
            modifier = cardModifier
                .fillMaxWidth()
                .graphicsLayer {
                    val scale = selectScaleState.value
                    scaleX = scale
                    scaleY = scale
                }
                .aperireDropShadow(shape = cardShape, level = AperireShadowLevel.Card)
                .clip(cardShape)
                .drawBehind { drawRect(containerColorState.value) }
                .onPressDownPrewarm(onPressDown, guardScroll = true)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            content()

            CardSelectionOverlay(
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                shape = cardShape,
                badgePadding = 8.dp,
                showScrim = false
            )
        }
    }
}

@Composable
private fun rememberAnimatedListContainerColorState(selectionState: CardSelectionState): State<Color> {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceBright = MaterialTheme.colorScheme.surfaceBright
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val baseContainerColor = remember(primary, surfaceBright) {
        primary.copy(alpha = 0.035f).compositeOver(surfaceBright)
    }
    val targetColor = remember(selectionState, primaryContainer, baseContainerColor) {
        when (selectionState) {
            CardSelectionState.Selected -> primaryContainer.copy(alpha = 0.35f).compositeOver(baseContainerColor)
            CardSelectionState.Partial -> primaryContainer.copy(alpha = 0.16f).compositeOver(baseContainerColor)
            CardSelectionState.None -> baseContainerColor
        }
    }
    return animateColorAsState(
        targetValue = targetColor,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "card_container_color"
    )
}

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
    showImportOriginBadge: Boolean,
    isUploading: Boolean,
    uploadProgress: Float?,
    targetSizePx: IntSize,
    modifier: Modifier = Modifier
) {
    val coverShape = bookCoverShape(skeuomorphic)
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val showOriginBadge = showImportOriginBadge || isUploading

    Box(
        modifier = modifier
            .width(BookCardTokens.GalleryItemWidth)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .then(if (isOpeningAsCover) Modifier.coverAnchor(book.id, targetSizePx) else Modifier)
            .clip(coverShape)
            .onPressDownPrewarm(
                onPressDown = onPressDown,
                guardScroll = true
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
            enforceAspectRatio = false,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (transitionState.hideSourceFaceProvider()) {
                        0f
                    } else {
                        transitionState.baseAlphaProvider()
                    }
                }
        )

        if (showOriginBadge) {
            BookCoverOriginBadge(
                origin = importOrigin,
                isUploading = isUploading,
                uploadProgress = uploadProgress,
                compact = true,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            )
        }

        CardSelectionOverlay(
            selectionState = CardSelectionState.fromBoolean(isSelected),
            isInSelectionMode = isInSelectionMode,
            shape = coverShape,
            badgePadding = 4.dp,
            showScrim = true
        )
    }
}

// endregion

// region 4. 原子指示器与多选叠加层 (Layer 4 - Atomic Overlays & Utilities)

@Composable
private fun BoxScope.CardSelectionOverlay(
    selectionState: CardSelectionState,
    isInSelectionMode: Boolean,
    shape: Shape,
    badgePadding: Dp,
    showScrim: Boolean,
    modifier: Modifier = Modifier
) {
    val isSelectionActive = isInSelectionMode || selectionState.isActive

    AnimatedVisibility(
        visible = selectionState.isActive,
        enter = fadeIn(animationSpec = MotionTokens.snappyToggle()),
        exit = fadeOut(animationSpec = MotionTokens.snappyToggle()),
        modifier = Modifier.matchParentSize()
    ) {
        val isSelected = selectionState == CardSelectionState.Selected
        val borderWidth = if (isSelected) 2.dp else 1.5.dp
        val borderAlpha = if (isSelected) 1f else 0.7f
        val scrimModifier = if (showScrim) {
            val scrimAlpha = if (isSelected) 0.14f else 0.08f
            Modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = scrimAlpha))
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(scrimModifier)
                .border(borderWidth, MaterialTheme.colorScheme.primary.copy(alpha = borderAlpha), shape)
        )
    }

    AnimatedVisibility(
        visible = isSelectionActive,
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

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(24.dp)
            .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Subtle)
            .clip(CircleShape)
            .background(backgroundColor)
            .border(BorderStroke(1.5.dp, borderColor), CircleShape)
    ) {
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
                val sweepAngle = 360f * clampedProgress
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
private fun formatSeriesPosition(position: Float): String {
    val formatted = if (position % 1.0f == 0f) {
        position.toInt().toString()
    } else {
        position.toString()
    }
    return stringResource(R.string.book_series_volume_format, formatted)
}

// endregion

// region 5. 预览与模拟数据 (Previews)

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
            BookCard(
                book = previewMockBook,
                progressPercent = 0.45f,
                viewMode = BookshelfViewMode.Grid,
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
            BookCard(
                book = previewMockBook,
                progressPercent = 0.45f,
                isSelected = true,
                isInSelectionMode = true,
                viewMode = BookshelfViewMode.Grid,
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
            BookCard(
                book = previewMockBook,
                progressPercent = 0.65f,
                viewMode = BookshelfViewMode.List,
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
            BookCard(
                book = previewMockBook,
                progressPercent = 0.65f,
                isSelected = true,
                isInSelectionMode = true,
                viewMode = BookshelfViewMode.List,
                onClick = {}
            )
        }
    }
}

// endregion
