package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.resolveDisplayName
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.CARD_LONG_PRESS_HOLD_MS
import com.dollchestra.aperire.ui.designsystem.kit.selectableCardGesture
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
    val CompactListCardHeight: Dp = 96.dp
    val FlatListCardHeight: Dp = 148.dp
    val FlatCompactListCardHeight: Dp = 104.dp
    /**
     * 列表卡片外层阴影安全留白，由外层 [Modifier.animateItem] 容器承载以确保离屏淡入淡出不裁切 2D 阴影。
     * 上下留白之和等于列表项 10.dp 视觉间距，调用方需从列表 contentPadding / spacedBy 中等量扣减。
     */
    val ListShadowBleedHorizontal: Dp = AperireShadowLevel.Card.bleedHorizontal
    val ListShadowBleedTop: Dp = AperireShadowLevel.Card.bleedTop
    val ListShadowBleedBottom: Dp = AperireShadowLevel.Card.bleedBottom
    val ListShadowBleed: PaddingValues = AperireShadowLevel.Card.bleedInsets
    private val FlatListItemOuterVertical: Dp = 4.dp
    private val FlatListItemOuterPadding: PaddingValues = PaddingValues(vertical = FlatListItemOuterVertical)
    private val ListCardCoverVerticalPadding: Dp = 12.dp
    private val FlatListCoverVerticalPadding: Dp = 8.dp
    private val DarkCutEdgeColor = Color.White.copy(alpha = 0.08f)
    private val LightCutEdgeColor = Color.Black.copy(alpha = 0.05f)

    fun listCardHeight(
        listDensity: BookshelfListDensity,
        listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    ): Dp = when (listStyle) {
        BookshelfListStyle.Card -> when (listDensity) {
            BookshelfListDensity.Standard -> ListCardHeight
            BookshelfListDensity.Compact -> CompactListCardHeight
        }
        BookshelfListStyle.Flat -> when (listDensity) {
            BookshelfListDensity.Standard -> FlatListCardHeight
            BookshelfListDensity.Compact -> FlatCompactListCardHeight
        }
    }

    fun listItemOuterPadding(listStyle: BookshelfListStyle): PaddingValues = when (listStyle) {
        BookshelfListStyle.Card -> ListShadowBleed
        BookshelfListStyle.Flat -> FlatListItemOuterPadding
    }

    fun listItemOuterHorizontal(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> ListShadowBleedHorizontal
        BookshelfListStyle.Flat -> 0.dp
    }

    fun listItemOuterTop(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> ListShadowBleedTop
        BookshelfListStyle.Flat -> FlatListItemOuterVertical
    }

    fun listItemOuterBottom(listStyle: BookshelfListStyle): Dp = when (listStyle) {
        BookshelfListStyle.Card -> ListShadowBleedBottom
        BookshelfListStyle.Flat -> FlatListItemOuterVertical
    }

    fun resolveListCoverSizePx(
        density: Density,
        listDensity: BookshelfListDensity = BookshelfListDensity.Standard,
        listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    ): IntSize {
        val cardHeight = listCardHeight(listDensity, listStyle)
        val verticalPadding = when (listStyle) {
            BookshelfListStyle.Card -> ListCardCoverVerticalPadding
            BookshelfListStyle.Flat -> FlatListCoverVerticalPadding
        }
        val heightPx = with(density) { (cardHeight - verticalPadding).toPx() }
            .roundToInt()
            .coerceAtLeast(1)
        val widthPx = (heightPx * BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        return IntSize(widthPx, heightPx)
    }

    @Composable
    fun rememberCutEdgeColor(): Color {
        val surface = MaterialTheme.colorScheme.surface
        val isDark = remember(surface) { surface.luminance() < 0.5f }
        return if (isDark) DarkCutEdgeColor else LightCutEdgeColor
    }
}

@Immutable
data class BookCardStyle(
    val skeuomorphicCover: Boolean = true,
    val gridProgressStyle: BookshelfGridProgressStyle = BookshelfGridProgressStyle.Ring,
    val listProgressStyle: BookshelfListProgressStyle = BookshelfListProgressStyle.LinearBar,
    val showImportOriginBadge: Boolean = true,
    val gridTitleDisplay: BookshelfGridTitleDisplay = BookshelfGridTitleDisplay.SingleLine,
    val listDensity: BookshelfListDensity = BookshelfListDensity.Standard,
    val listStyle: BookshelfListStyle = BookshelfListStyle.Card,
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
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    progressPercent: Float = 0f,
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
    hasRemoteUpdate: Boolean = false,
    isOpeningAsCover: Boolean = false,
    isPinned: Boolean = false,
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
            isPinned = isPinned,
            progressPercent = progressPercent,
            isUploading = isUploading,
            uploadProgress = uploadProgress,
            hasRemoteUpdate = hasRemoteUpdate,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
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
            hasRemoteUpdate = hasRemoteUpdate,
            isOpeningAsCover = isOpeningAsCover,
            isPinned = isPinned,
            isSelected = isSelected,
            isInSelectionMode = isInSelectionMode,
            onLongClick = onLongClick,
            coverTargetSizePx = coverTargetSizePx
        )
    }
}

enum class BookCardSelectionState {
    None,
    Partial,
    Selected;

    val isActive: Boolean
        get() = this != None

    companion object {
        fun fromBoolean(isSelected: Boolean): BookCardSelectionState =
            if (isSelected) Selected else None
    }
}

@Immutable
data class BookGroupSelection(
    val state: BookCardSelectionState = BookCardSelectionState.None,
    val selectedBookIds: Set<Long> = emptySet(),
) {
    companion object {
        val None = BookGroupSelection()

        fun resolve(group: BookGroup, selectedBookIds: Set<Long>): BookGroupSelection {
            if (group.books.isEmpty() || selectedBookIds.isEmpty()) return None
            var matched: MutableSet<Long>? = null
            for (book in group.books) {
                if (book.id in selectedBookIds) {
                    if (matched == null) matched = HashSet(group.books.size)
                    matched.add(book.id)
                }
            }
            if (matched == null) return None
            val state = if (matched.size == group.books.size) {
                BookCardSelectionState.Selected
            } else {
                BookCardSelectionState.Partial
            }
            return BookGroupSelection(state = state, selectedBookIds = matched)
        }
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
    isPinned: Boolean = false,
    selection: BookGroupSelection = BookGroupSelection.None,
    isInSelectionMode: Boolean = false,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    style: BookCardStyle = BookCardStyle.Default,
    uploadingBookProgressMap: Map<Long, Float?> = emptyMap(),
    unreadUpdateBookUuids: Set<String> = emptySet(),
    coverTargetSizePx: IntSize? = null
) {
    when (viewMode) {
        BookshelfViewMode.Grid -> GridBookGroupCard(
            group = group,
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            isPinned = isPinned,
            selectionState = selection.state,
            isInSelectionMode = isInSelectionMode,
            style = style,
            hasRemoteUpdate = unreadUpdateBookUuids.isNotEmpty() && group.books.any { it.bookUuid in unreadUpdateBookUuids },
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
            isPinned = isPinned,
            selection = selection,
            isInSelectionMode = isInSelectionMode,
            style = style,
            uploadingBookProgressMap = uploadingBookProgressMap,
            unreadUpdateBookUuids = unreadUpdateBookUuids
        )
    }
}

// endregion

// region 2. 网格与列表变体实现 (Layer 2 - View Mode Variants)

private object BookCardTokens {
    val CardShape = RoundedCornerShape(12.dp)
    val GalleryItemWidth: Dp = 76.dp
    val CompactGalleryItemWidth: Dp = 60.dp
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
    isPinned: Boolean = false,
    progressPercent: Float = 0f,
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
    hasRemoteUpdate: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    coverTargetSizePx: IntSize? = null
) {
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val showOriginBadge = style.showImportOriginBadge || isUploading
    val showUpdateDot = hasRemoteUpdate && !isInSelectionMode
    val progressStyle = style.gridProgressStyle
    val isCoverOnly = style.gridTitleDisplay == BookshelfGridTitleDisplay.CoverOnly
    val showCoverProgressOverlay = when (progressStyle) {
        BookshelfGridProgressStyle.Hidden -> false
        BookshelfGridProgressStyle.Ring -> isCoverOnly
        BookshelfGridProgressStyle.BottomBar,
        BookshelfGridProgressStyle.Badge -> true
    }

    GridCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = BookCardSelectionState.fromBoolean(isSelected),
        isInSelectionMode = isInSelectionMode,
        style = style,
        title = book.title,
        modifier = modifier,
        titleFontWeight = FontWeight.Medium,
        coverContent = {
            BookCover(
                book = book,
                skeuomorphic = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover,
                targetSizePx = coverTargetSizePx
            )
        },
        coverFaceOverlay = if (showOriginBadge || showUpdateDot || showCoverProgressOverlay) {
            {
                if (showUpdateDot) {
                    RemoteUpdateIndicatorDot(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }
                if (showOriginBadge) {
                    val bottomOffset = if (progressStyle == BookshelfGridProgressStyle.BottomBar) 9.dp else 6.dp
                    BookCoverOriginBadge(
                        origin = importOrigin,
                        isUploading = isUploading,
                        uploadProgress = uploadProgress,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 6.dp, bottom = bottomOffset)
                    )
                }
                when (progressStyle) {
                    BookshelfGridProgressStyle.BottomBar -> {
                        CoverBottomProgressBar(
                            progress = progressPercent,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        )
                    }
                    BookshelfGridProgressStyle.Badge -> {
                        CoverProgressBadge(
                            progress = progressPercent,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                        )
                    }
                    BookshelfGridProgressStyle.Ring -> {
                        if (isCoverOnly) {
                            CoverProgressRingBadge(
                                progress = progressPercent,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                            )
                        }
                    }
                    BookshelfGridProgressStyle.Hidden -> Unit
                }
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
            if (progressStyle == BookshelfGridProgressStyle.Ring) {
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
    hasRemoteUpdate: Boolean = false,
    isOpeningAsCover: Boolean = false,
    isPinned: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    coverTargetSizePx: IntSize? = null
) {
    val selectionState = BookCardSelectionState.fromBoolean(isSelected)
    val badgeEndInset = resolveListBookBadgeEndInset(
        isSelectionActive = isInSelectionMode || selectionState.isActive,
        isPinned = isPinned
    )
    val isCompact = style.listDensity == BookshelfListDensity.Compact
    val isFlat = style.listStyle == BookshelfListStyle.Flat
    val cardHeight = BookCardDefaults.listCardHeight(style.listDensity, style.listStyle)
    val contentPadding = if (isFlat) 4.dp else 6.dp
    val density = LocalDensity.current
    val resolvedCoverSizePx = coverTargetSizePx ?: remember(density, style.listDensity, style.listStyle) {
        BookCardDefaults.resolveListCoverSizePx(density, style.listDensity, style.listStyle)
    }
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val showOriginBadge = style.showImportOriginBadge || isUploading
    val faceInset = if (style.skeuomorphicCover) PageBlockDepth else 0.dp
    val progressStyle = style.listProgressStyle

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        listStyle = style.listStyle,
        modifier = modifier,
        cardModifier = Modifier.height(cardHeight)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            Box(modifier = Modifier.fillMaxHeight()) {
                BookCover(
                    book = book,
                    modifier = Modifier.fillMaxHeight(),
                    skeuomorphic = style.skeuomorphicCover,
                    isOpeningAsCover = isOpeningAsCover,
                    targetSizePx = resolvedCoverSizePx
                )
                if (hasRemoteUpdate && !isInSelectionMode) {
                    RemoteUpdateIndicatorDot(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                    )
                }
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

            Spacer(modifier = Modifier.width(if (isCompact) 10.dp else 12.dp))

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
                        maxLines = if (isCompact) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    val author = book.author
                    if (!author.isNullOrBlank()) {
                        Text(
                            text = author,
                            style = BookCardTokens.ListAuthorStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val description = book.description
                    if (!isCompact && !description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = description,
                            style = BookCardTokens.ListDescStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f),
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                ListBookFooterSection(
                    series = book.series,
                    seriesPosition = book.seriesPosition,
                    progressPercent = progressPercent,
                    progressStyle = progressStyle,
                    isCompact = isCompact,
                    isFlat = isFlat,
                )
            }
        }
    }
}

@Composable
private fun ListBookFooterSection(
    series: String?,
    seriesPosition: Float?,
    progressPercent: Float,
    progressStyle: BookshelfListProgressStyle,
    isCompact: Boolean,
    isFlat: Boolean,
) {
    val hasSeries = !series.isNullOrBlank() || seriesPosition != null
    val topPadding = if (isCompact) 2.dp else 4.dp
    val progressTrackColor = if (isFlat) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }

    when (progressStyle) {
        BookshelfListProgressStyle.LinearBar -> {
            Column(
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topPadding),
            ) {
                ListBookLinearProgressRow(
                    progressPercent = progressPercent,
                    trackColor = progressTrackColor,
                )
                if (hasSeries) {
                    ListBookSeriesSection(
                        series = series,
                        seriesPosition = seriesPosition,
                        modifier = Modifier.padding(top = if (isCompact) 3.dp else 4.dp),
                    )
                }
            }
        }

        BookshelfListProgressStyle.Ring,
        BookshelfListProgressStyle.Badge -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topPadding),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f),
                ) {
                    if (hasSeries) {
                        ListBookSeriesSection(
                            series = series,
                            seriesPosition = seriesPosition,
                        )
                    }
                }
                ListBookInlineProgressIndicator(
                    progressPercent = progressPercent,
                    progressStyle = progressStyle,
                    trackColor = progressTrackColor,
                )
            }
        }

        BookshelfListProgressStyle.Hidden -> {
            if (hasSeries) {
                ListBookSeriesSection(
                    series = series,
                    seriesPosition = seriesPosition,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topPadding),
                )
            }
        }
    }
}

@Composable
private fun ListBookLinearProgressRow(
    progressPercent: Float,
    trackColor: Color,
) {
    val percentInt = (progressPercent.coerceIn(0f, 1f) * 100f).roundToInt()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        CompactLinearProgressIndicator(
            progress = progressPercent,
            color = MaterialTheme.colorScheme.primary,
            trackColor = trackColor,
            modifier = Modifier.weight(1f),
        )

        Text(
            text = stringResource(R.string.stats_progress_percent, percentInt),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ListBookInlineProgressIndicator(
    progressPercent: Float,
    progressStyle: BookshelfListProgressStyle,
    trackColor: Color,
) {
    val percentInt = (progressPercent.coerceIn(0f, 1f) * 100f).roundToInt()
    when (progressStyle) {
        BookshelfListProgressStyle.Ring -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                CompactCircularProgressIndicator(
                    progress = progressPercent,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = trackColor,
                    modifier = Modifier.size(14.dp),
                )

                Text(
                    text = stringResource(R.string.stats_progress_percent, percentInt),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        BookshelfListProgressStyle.Badge -> {
            Box(
                modifier = Modifier
                    .clip(PillShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.stats_progress_percent, percentInt),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        BookshelfListProgressStyle.Hidden,
        BookshelfListProgressStyle.LinearBar -> Unit
    }
}

@Composable
private fun ListBookSeriesSection(
    series: String?,
    seriesPosition: Float?,
    modifier: Modifier = Modifier,
) {
    val hasSeries = !series.isNullOrBlank()
    val hasPosition = seriesPosition != null
    if (!hasSeries && !hasPosition) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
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
                    text = series,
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
                    text = formatSeriesPosition(seriesPosition),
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

@Composable
private fun GridBookGroupCard(
    group: BookGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    isPinned: Boolean = false,
    selectionState: BookCardSelectionState = BookCardSelectionState.None,
    isInSelectionMode: Boolean = false,
    style: BookCardStyle = BookCardStyle.Default,
    hasRemoteUpdate: Boolean = false,
    coverTargetSizePx: IntSize? = null
) {
    GridCardShell(
        title = group.resolveDisplayName(),
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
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
        coverFaceOverlay = if (hasRemoteUpdate && !isInSelectionMode) {
            {
                RemoteUpdateIndicatorDot(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }
        } else {
            null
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

private data class ListBookGroupMetrics(
    val horizontalPadding: Dp,
    val headerTopPadding: Dp,
    val headerBottomPadding: Dp,
    val galleryBottomPadding: Dp,
    val galleryItemSpacing: Dp,
    val galleryItemWidth: Dp,
)

private fun resolveListBookGroupMetrics(
    listDensity: BookshelfListDensity,
    listStyle: BookshelfListStyle,
): ListBookGroupMetrics {
    val isCompact = listDensity == BookshelfListDensity.Compact
    val isFlat = listStyle == BookshelfListStyle.Flat
    val verticalEdgePadding = when {
        isFlat && isCompact -> 4.dp
        isFlat -> 6.dp
        isCompact -> 10.dp
        else -> 12.dp
    }
    return ListBookGroupMetrics(
        horizontalPadding = if (isFlat) 4.dp else 16.dp,
        headerTopPadding = verticalEdgePadding,
        headerBottomPadding = if (isCompact) 6.dp else 8.dp,
        galleryBottomPadding = verticalEdgePadding,
        galleryItemSpacing = if (isCompact) 8.dp else 10.dp,
        galleryItemWidth = if (isCompact) BookCardTokens.CompactGalleryItemWidth else BookCardTokens.GalleryItemWidth,
    )
}

@Composable
private fun ListBookGroupHeader(
    group: BookGroup,
    metrics: ListBookGroupMetrics,
    reserveTrailingBadgeSpace: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = metrics.horizontalPadding,
                end = metrics.horizontalPadding,
                top = metrics.headerTopPadding,
                bottom = metrics.headerBottomPadding,
            )
    ) {
        Text(
            text = group.resolveDisplayName(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = if (reserveTrailingBadgeSpace) 28.dp else 0.dp)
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
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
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
    isPinned: Boolean = false,
    selection: BookGroupSelection = BookGroupSelection.None,
    isInSelectionMode: Boolean = false,
    style: BookCardStyle = BookCardStyle.Default,
    uploadingBookProgressMap: Map<Long, Float?> = emptyMap(),
    unreadUpdateBookUuids: Set<String> = emptySet()
) {
    val selectionState = selection.state
    val selectedBookIds = selection.selectedBookIds
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnBookLongClick by rememberUpdatedState(onBookLongClick)

    val metrics = remember(style.listDensity, style.listStyle) {
        resolveListBookGroupMetrics(style.listDensity, style.listStyle)
    }
    val density = LocalDensity.current
    val galleryTargetSizePx = remember(density, metrics.galleryItemWidth) {
        val widthPx = with(density) { metrics.galleryItemWidth.toPx() }.roundToInt().coerceAtLeast(1)
        val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(widthPx, heightPx)
    }

    ListCardShell(
        onClick = onClick,
        onLongClick = onLongClick,
        isPinned = isPinned,
        selectionState = selectionState,
        isInSelectionMode = isInSelectionMode,
        listStyle = style.listStyle,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ListBookGroupHeader(
                group = group,
                metrics = metrics,
                reserveTrailingBadgeSpace = isInSelectionMode || selectionState.isActive || isPinned,
            )

            LazyRow(
                contentPadding = PaddingValues(
                    start = metrics.horizontalPadding,
                    end = metrics.horizontalPadding,
                    bottom = metrics.galleryBottomPadding,
                ),
                horizontalArrangement = Arrangement.spacedBy(metrics.galleryItemSpacing),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(group.books, key = { it.id }, contentType = { "gallery_book" }) { book ->
                    val isOpeningAsCover = isBookOpeningAsCover?.invoke(book) ?: false
                    val hasLongClick = onBookLongClick != null
                    val itemOnClick = remember(book) {
                        {
                            val handler = currentOnBookClick
                            if (handler != null) handler(book) else currentOnClick()
                        }
                    }
                    val itemOnLongClick = remember(book, hasLongClick) {
                        if (hasLongClick) ({ currentOnBookLongClick?.invoke(book); Unit }) else null
                    }
                    val isBookUploading = uploadingBookProgressMap.containsKey(book.id)
                    val bookUploadProgress = uploadingBookProgressMap[book.id]
                    GalleryBookItem(
                        book = book,
                        onClick = itemOnClick,
                        onLongClick = itemOnLongClick,
                        isOpeningAsCover = isOpeningAsCover,
                        isSelected = book.id in selectedBookIds,
                        isInSelectionMode = isInSelectionMode,
                        skeuomorphic = style.skeuomorphicCover,
                        showImportOriginBadge = style.showImportOriginBadge,
                        isUploading = isBookUploading,
                        uploadProgress = bookUploadProgress,
                        hasRemoteUpdate = book.bookUuid in unreadUpdateBookUuids,
                        targetSizePx = galleryTargetSizePx,
                        itemWidth = metrics.galleryItemWidth,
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

private const val GRID_CARD_PRESSED_SCALE = 0.94f
private const val LIST_CARD_PRESSED_SCALE = 0.972f
private const val GALLERY_BOOK_PRESSED_SCALE = 0.925f

// 下压蓄力曲线与 CARD_LONG_PRESS_HOLD_MS 严格等长，后段保持下沉速度直至触底瞬间触发选中并弹起。
private val CardLongPressHoldSpec = tween<Float>(
    durationMillis = CARD_LONG_PRESS_HOLD_MS.toInt(),
    easing = CubicBezierEasing(0.28f, 0f, 0.75f, 1f),
)

private val CardQuickPressInSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 900f,
)

private val CardPressReleaseSpec = spring<Float>(
    dampingRatio = 0.62f,
    stiffness = 950f,
)

private val SnappyColorSpec = spring<Color>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium,
)

@Composable
private fun rememberCardPressScaleState(
    isPressed: Boolean,
    pressedScale: Float,
    useLongPressCharge: Boolean,
    label: String,
): State<Float> = animateFloatAsState(
    targetValue = if (isPressed) pressedScale else 1f,
    animationSpec = when {
        !isPressed -> CardPressReleaseSpec
        useLongPressCharge -> CardLongPressHoldSpec
        else -> CardQuickPressInSpec
    },
    label = label,
)

@Composable
private fun GridCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    style: BookCardStyle,
    title: String,
    coverContent: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    isPinned: Boolean = false,
    titleFontWeight: FontWeight = FontWeight.Medium,
    coverFaceOverlay: (@Composable BoxScope.() -> Unit)? = null,
    subtitleContent: @Composable RowScope.() -> Unit
) {
    val coverShape = bookCoverShape(style.skeuomorphicCover)
    val interactionSource = remember { MutableInteractionSource() }
    var isPressed by remember { mutableStateOf(false) }
    val onPressedChange = remember { { pressed: Boolean -> isPressed = pressed } }
    val scaleState = rememberCardPressScaleState(
        isPressed = isPressed,
        pressedScale = GRID_CARD_PRESSED_SCALE,
        useLongPressCharge = !isInSelectionMode && onLongClick != null,
        label = "grid_card_press_scale",
    )

    val cardModifier = modifier
        .fillMaxWidth()
        .graphicsLayer {
            val scale = scaleState.value
            scaleX = scale
            scaleY = scale
        }
        .selectableCardGesture(
            interactionSource = interactionSource,
            onPressedChange = onPressedChange,
            onClick = onClick,
            onLongClick = onLongClick,
        )

    if (style.gridTitleDisplay == BookshelfGridTitleDisplay.CoverOnly) {
        Box(modifier = cardModifier) {
            GridCardCoverSlot(
                skeuomorphicCover = style.skeuomorphicCover,
                isPinned = isPinned,
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                coverShape = coverShape,
                interactionSource = interactionSource,
                coverContent = coverContent,
                coverFaceOverlay = coverFaceOverlay
            )
        }
    } else {
        Column(modifier = cardModifier) {
            GridCardCoverSlot(
                skeuomorphicCover = style.skeuomorphicCover,
                isPinned = isPinned,
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                coverShape = coverShape,
                interactionSource = interactionSource,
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
    isPinned: Boolean,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    coverShape: Shape,
    interactionSource: MutableInteractionSource,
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
                .clip(coverShape)
                .indication(interactionSource, LocalIndication.current)
        ) {
            coverFaceOverlay?.invoke(this)

            CardPinOverlay(
                isPinned = isPinned,
                isSelectionActive = isInSelectionMode || selectionState.isActive,
                badgePadding = 6.dp
            )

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

@Composable
private fun ListCardShell(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
    listStyle: BookshelfListStyle = BookshelfListStyle.Card,
    isPinned: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val cardShape = BookCardTokens.CardShape
    val isFlat = listStyle == BookshelfListStyle.Flat
    val outerPadding = BookCardDefaults.listItemOuterPadding(listStyle)
    val badgePadding = if (isFlat) 4.dp else 8.dp
    val interactionSource = remember { MutableInteractionSource() }
    var isPressed by remember { mutableStateOf(false) }
    val onPressedChange = remember { { pressed: Boolean -> isPressed = pressed } }
    val scaleState = rememberCardPressScaleState(
        isPressed = isPressed,
        pressedScale = LIST_CARD_PRESSED_SCALE,
        useLongPressCharge = !isInSelectionMode && onLongClick != null,
        label = "list_card_press_scale",
    )

    val containerColorState = rememberAnimatedListContainerColorState(selectionState, listStyle)

    // 外层承载 animateItem 等布局动画修饰符并预留卡片阴影或平铺项间距，避免离屏 alpha 合成裁切外扩阴影。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(outerPadding)
    ) {
        Box(
            modifier = cardModifier
                .fillMaxWidth()
                .graphicsLayer {
                    val scale = scaleState.value
                    scaleX = scale
                    scaleY = scale
                }
                .then(
                    if (isFlat) {
                        Modifier
                    } else {
                        Modifier.aperireDropShadow(shape = cardShape, level = AperireShadowLevel.Card)
                    }
                )
                .clip(cardShape)
                .drawBehind {
                    val bgColor = containerColorState.value
                    if (bgColor.alpha > 0f) {
                        drawRect(bgColor)
                    }
                }
                .indication(interactionSource, LocalIndication.current)
                .selectableCardGesture(
                    interactionSource = interactionSource,
                    onPressedChange = onPressedChange,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
        ) {
            content()

            CardPinOverlay(
                isPinned = isPinned,
                isSelectionActive = isInSelectionMode || selectionState.isActive,
                badgePadding = badgePadding
            )

            CardSelectionOverlay(
                selectionState = selectionState,
                isInSelectionMode = isInSelectionMode,
                shape = cardShape,
                badgePadding = badgePadding,
                showScrim = false
            )
        }
    }
}

@Composable
private fun rememberAnimatedListContainerColorState(
    selectionState: BookCardSelectionState,
    listStyle: BookshelfListStyle,
): State<Color> {
    val primary = MaterialTheme.colorScheme.primary
    val surfaceBright = MaterialTheme.colorScheme.surfaceBright
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val baseContainerColor = remember(primary, surfaceBright, listStyle) {
        when (listStyle) {
            BookshelfListStyle.Card -> primary.copy(alpha = 0.035f).compositeOver(surfaceBright)
            BookshelfListStyle.Flat -> Color.Transparent
        }
    }
    val targetColor = remember(selectionState, listStyle, primaryContainer, baseContainerColor) {
        when (listStyle) {
            BookshelfListStyle.Card -> when (selectionState) {
                BookCardSelectionState.Selected -> primaryContainer.copy(alpha = 0.35f).compositeOver(baseContainerColor)
                BookCardSelectionState.Partial -> primaryContainer.copy(alpha = 0.16f).compositeOver(baseContainerColor)
                BookCardSelectionState.None -> baseContainerColor
            }
            BookshelfListStyle.Flat -> when (selectionState) {
                BookCardSelectionState.Selected -> primaryContainer.copy(alpha = 0.32f)
                BookCardSelectionState.Partial -> primaryContainer.copy(alpha = 0.16f)
                BookCardSelectionState.None -> Color.Transparent
            }
        }
    }
    return animateColorAsState(
        targetValue = targetColor,
        animationSpec = SnappyColorSpec,
        label = "card_container_color"
    )
}

@Composable
private fun GalleryBookItem(
    book: Book,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isOpeningAsCover: Boolean,
    isSelected: Boolean,
    isInSelectionMode: Boolean,
    skeuomorphic: Boolean,
    showImportOriginBadge: Boolean,
    isUploading: Boolean,
    uploadProgress: Float?,
    targetSizePx: IntSize,
    modifier: Modifier = Modifier,
    itemWidth: Dp = BookCardTokens.GalleryItemWidth,
    hasRemoteUpdate: Boolean = false,
) {
    val coverShape = bookCoverShape(skeuomorphic)
    val selectionState = BookCardSelectionState.fromBoolean(isSelected)
    val interactionSource = remember { MutableInteractionSource() }
    var isPressed by remember { mutableStateOf(false) }
    val onPressedChange = remember { { pressed: Boolean -> isPressed = pressed } }
    val scaleState = rememberCardPressScaleState(
        isPressed = isPressed,
        pressedScale = GALLERY_BOOK_PRESSED_SCALE,
        useLongPressCharge = !isInSelectionMode && onLongClick != null,
        label = "gallery_book_press_scale",
    )
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val showOriginBadge = showImportOriginBadge || isUploading

    Box(
        modifier = modifier
            .width(itemWidth)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .graphicsLayer {
                val scale = scaleState.value
                scaleX = scale
                scaleY = scale
            }
            .then(if (isOpeningAsCover) Modifier.coverAnchor(book.id) else Modifier)
            .clip(coverShape)
            .indication(interactionSource, LocalIndication.current)
            .selectableCardGesture(
                interactionSource = interactionSource,
                onPressedChange = onPressedChange,
                onClick = onClick,
                onLongClick = onLongClick,
            )
    ) {
        BookCoverArtwork(
            title = book.title,
            author = book.author,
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

        if (hasRemoteUpdate && !isInSelectionMode) {
            RemoteUpdateIndicatorDot(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            )
        }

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
            selectionState = selectionState,
            isInSelectionMode = isInSelectionMode,
            shape = coverShape,
            badgePadding = 4.dp,
            showScrim = true
        )
    }
}

// endregion

// region 4. 原子指示器与多选叠加层 (Layer 4 - Atomic Overlays & Utilities)

private fun resolveListBookBadgeEndInset(
    isSelectionActive: Boolean,
    isPinned: Boolean
): Dp = when {
    isSelectionActive -> 32.dp
    isPinned -> 28.dp
    else -> 0.dp
}

@Composable
private fun RemoteUpdateIndicatorDot(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.bookshelf_remote_update_indicator)
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiary)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
            .semantics { contentDescription = label }
    )
}

@Composable
private fun BoxScope.CardPinOverlay(
    isPinned: Boolean,
    isSelectionActive: Boolean,
    badgePadding: Dp,
    modifier: Modifier = Modifier
) {
    val shouldShow = isPinned && !isSelectionActive
    var everShown by remember { mutableStateOf(shouldShow) }
    if (shouldShow) everShown = true
    if (!everShown) return

    AnimatedVisibility(
        visible = shouldShow,
        enter = fadeIn(animationSpec = MotionTokens.SnappyPlacementFloat) +
            scaleIn(
                initialScale = 0.55f,
                animationSpec = MotionTokens.SnappyToggleFloat
            ),
        exit = fadeOut(animationSpec = MotionTokens.SnappyPlacementFloat) +
            scaleOut(
                targetScale = 0.55f,
                animationSpec = MotionTokens.SnappyPlacementFloat
            ),
        modifier = modifier
            .align(Alignment.TopEnd)
            .padding(badgePadding)
    ) {
        val bgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
        val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Subtle)
                .drawBehind {
                    val strokePx = 0.75.dp.toPx()
                    drawCircle(color = bgColor)
                    drawCircle(
                        color = borderColor,
                        radius = (size.minDimension - strokePx) / 2f,
                        style = Stroke(width = strokePx)
                    )
                }
        ) {
            Icon(
                imageVector = AperireIcons.KeepFilled,
                contentDescription = stringResource(R.string.bookshelf_pinned_badge_cd),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.CardSelectionOverlay(
    selectionState: BookCardSelectionState,
    isInSelectionMode: Boolean,
    shape: Shape,
    badgePadding: Dp,
    showScrim: Boolean,
    modifier: Modifier = Modifier
) {
    val isSelectionActive = isInSelectionMode || selectionState.isActive
    var everSelectionActive by remember { mutableStateOf(isSelectionActive) }
    if (isSelectionActive) everSelectionActive = true
    if (!everSelectionActive) return

    AnimatedVisibility(
        visible = selectionState.isActive,
        enter = fadeIn(animationSpec = MotionTokens.SnappyPlacementFloat),
        exit = fadeOut(animationSpec = MotionTokens.SnappyPlacementFloat),
        modifier = Modifier.matchParentSize()
    ) {
        val isSelected = selectionState == BookCardSelectionState.Selected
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
        enter = fadeIn(animationSpec = MotionTokens.SnappyPlacementFloat) +
            scaleIn(
                initialScale = 0.55f,
                animationSpec = MotionTokens.SnappyToggleFloat
            ),
        exit = fadeOut(animationSpec = MotionTokens.SnappyPlacementFloat) +
            scaleOut(
                targetScale = 0.55f,
                animationSpec = MotionTokens.SnappyPlacementFloat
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
    state: BookCardSelectionState,
    modifier: Modifier = Modifier
) {
    val isActive = state.isActive
    val backgroundColorState = animateColorAsState(
        targetValue = when (state) {
            BookCardSelectionState.Selected -> MaterialTheme.colorScheme.primary
            BookCardSelectionState.Partial -> MaterialTheme.colorScheme.primaryContainer
            BookCardSelectionState.None -> MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
        },
        animationSpec = SnappyColorSpec,
        label = "selection_badge_bg"
    )
    val borderColorState = animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)
        },
        animationSpec = SnappyColorSpec,
        label = "selection_badge_border"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(24.dp)
            .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Subtle)
            .drawBehind {
                val strokePx = 1.5.dp.toPx()
                drawCircle(color = backgroundColorState.value)
                drawCircle(
                    color = borderColorState.value,
                    radius = (size.minDimension - strokePx) / 2f,
                    style = Stroke(width = strokePx)
                )
            }
    ) {
        AnimatedVisibility(
            visible = isActive,
            enter = fadeIn(animationSpec = MotionTokens.SnappyPlacementFloat) +
                scaleIn(
                    initialScale = 0.5f,
                    animationSpec = MotionTokens.SnappyToggleFloat
                ),
            exit = fadeOut(animationSpec = MotionTokens.SnappyPlacementFloat) +
                scaleOut(
                    targetScale = 0.5f,
                    animationSpec = MotionTokens.SnappyPlacementFloat
                )
        ) {
            Icon(
                imageVector = if (state == BookCardSelectionState.Partial) {
                    AperireIcons.Remove
                } else {
                    AperireIcons.Check
                },
                contentDescription = null,
                tint = if (state == BookCardSelectionState.Partial) {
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
private fun CoverBottomProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val trackColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.36f)
    val fillColor = MaterialTheme.colorScheme.primary
    Spacer(
        modifier = modifier
            .height(3.dp)
            .drawWithCache {
                val fillWidth = size.width * clampedProgress
                onDrawBehind {
                    drawRect(color = trackColor, size = size)
                    if (fillWidth > 0f) {
                        drawRect(
                            color = fillColor,
                            size = Size(width = fillWidth, height = size.height)
                        )
                    }
                }
            }
    )
}

@Composable
private fun CoverProgressBadge(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val percentInt = (progress.coerceIn(0f, 1f) * 100f).roundToInt()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(PillShape)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = stringResource(R.string.stats_progress_percent, percentInt),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.inverseOnSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun CoverProgressRingBadge(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.80f))
    ) {
        CompactCircularProgressIndicator(
            progress = progress,
            color = MaterialTheme.colorScheme.inversePrimary,
            trackColor = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.28f),
            strokeWidth = 2.dp,
            modifier = Modifier.size(13.dp)
        )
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
    totalChapters = 12,
    series = "川端康成文集",
    seriesPosition = 1f,
    source = com.dollchestra.aperire.domain.book.BookSource(
        bookId = 1L,
        localFileUri = "/fake/path/yukiguni.epub",
        fileSize = 1024L * 512L,
        format = "epub",
        charset = "UTF-8"
    )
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
