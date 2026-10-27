package com.dollchestra.aperire.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import com.dollchestra.aperire.ui.motion.MotionTokens
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.theme.AperireTheme
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.bookCoverShape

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
        animationSpec = MotionTokens.smoothPlacement(),
        label = "selection_badge_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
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
                visible = isSelected,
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
            BookCover(
                book = book,
                skeuomorphic = style.skeuomorphicCover,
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
                    verticalAlignment = Alignment.CenterVertically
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
        animationSpec = if (isSelected) {
            MotionTokens.snappyToggle()
        } else {
            tween(durationMillis = 150, easing = MotionTokens.M3AccelerateEasing)
        },
        label = "list_border_alpha"
    )

    val cardBorder = if (borderAlpha > 0.02f) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = borderAlpha))
    } else {
        null
    }

    val baseContainerColor = MaterialTheme.colorScheme.primary
        .copy(alpha = 0.035f)
        .compositeOver(MaterialTheme.colorScheme.surfaceBright)

    val targetContainerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            .compositeOver(baseContainerColor)
    } else {
        baseContainerColor
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "list_container_color"
    )

    val shadowElevation = if (style.showCardShadow) 3.dp else 0.dp

    val cardModifier = modifier
        .graphicsLayer {
            scaleX = selectScale
            scaleY = selectScale
        }
        .height(ListCardHeight)

    Surface(
        shape = cardShape,
        shadowElevation = shadowElevation,
        color = containerColor,
        border = cardBorder,
        modifier = cardModifier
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
            BookCover(
                book = book,
                modifier = Modifier.fillMaxHeight(),
                skeuomorphic = style.skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.weight(1f)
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

        AnimatedVisibility(
            visible = isInSelectionMode || isSelected,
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
            SelectionBadge(isSelected = isSelected)
        }
    }
}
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



