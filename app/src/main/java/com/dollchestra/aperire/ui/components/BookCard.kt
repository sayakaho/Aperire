package com.dollchestra.aperire.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.unit.sp
import androidx.collection.LruCache
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.BookshelfViewMode
import com.dollchestra.aperire.ui.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.theme.PillShape
import com.dollchestra.aperire.ui.theme.bookCoverShape
import kotlin.math.abs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局轻量封面位图内存 LRU 缓存池（容量 60 张降采样位图，平均内存占用约 25MB）。
 *
 * 线程安全，供书架网格、列表及详情页共享使用，避免滑动时频繁触发磁盘与解码开销。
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
 * 通用书籍卡片容器组件。
 *
 * 严格按照文库本标准白银比例（1 : √2）设计，统一由书架视图模式（[BookshelfViewMode]）与只显示封面（[coverOnly]）驱动，
 * 全面复用于书架主界面与历史记录界面。
 *
 * @param book 目标书籍领域实体
 * @param onClick 单击卡片回调
 * @param modifier 外部布局修饰符
 * @param onLongClick 可选的长按卡片回调
 * @param viewMode 卡片呈现视图模式（网格模式 [BookshelfViewMode.Grid] 或列表模式 [BookshelfViewMode.List]）
 * @param coverOnly 是否仅展示文库本书封（极简纯图模式）
 * @param skeuomorphicCover 是否启用实体书拟物光影与立体书芯纸叠截面
 * @param showProgressIndicator 列表模式下是否展示横向阅读进度条
 * @param showCardShadow 列表模式下卡片是否展示立体阴影
 * @param twoLineTitle 网格模式下书名是否最多允许折为两行展示
 * @param listCardHeight 列表模式下卡片的固定高度（默认 140.dp）
 * @param progressPercent 当前阅读进度百分比（0.0f ~ 1.0f）
 * @param isOpeningAsCover 是否正在以封面转场模式启动全屏阅读器
 * @param isSelected 多选模式下当前卡片是否处于选中态
 * @param isInSelectionMode 书架当前是否处于批量多选模式
 * @param trailingMeta 列表模式下标题右侧可选的附属元数据 Composable 插槽
 * @param actionContent 列表模式下右下角可选的操作按钮 Composable 插槽
 * @param sharedTransitionScope 共享元素转场全局作用域 [SharedTransitionScope]
 * @param animatedVisibilityScope 动画可见性局部作用域 [AnimatedVisibilityScope]
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    viewMode: BookshelfViewMode = BookshelfViewMode.Grid,
    coverOnly: Boolean = false,
    skeuomorphicCover: Boolean = true,
    showProgressIndicator: Boolean = true,
    showCardShadow: Boolean = false,
    twoLineTitle: Boolean = false,
    listCardHeight: androidx.compose.ui.unit.Dp = 140.dp,
    progressPercent: Float = 0f,
    isOpeningAsCover: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    trailingMeta: (@Composable () -> Unit)? = null,
    actionContent: (@Composable () -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val cardModifier = modifier.fillMaxWidth()

    when (viewMode) {
        BookshelfViewMode.Grid -> {
            GridBookCard(
                book = book,
                coverOnly = coverOnly,
                skeuomorphicCover = skeuomorphicCover,
                isOpeningAsCover = isOpeningAsCover,
                progressPercent = progressPercent,
                twoLineTitle = twoLineTitle,
                isSelected = isSelected,
                isInSelectionMode = isInSelectionMode,
                onClick = onClick,
                onLongClick = onLongClick,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = cardModifier
            )
        }
        BookshelfViewMode.List -> {
            ListBookCard(
                book = book,
                onClick = onClick,
                cardHeight = listCardHeight,
                progressPercent = progressPercent,
                isOpeningAsCover = isOpeningAsCover,
                skeuomorphicCover = skeuomorphicCover,
                showProgressIndicator = showProgressIndicator,
                showCardShadow = showCardShadow,
                isSelected = isSelected,
                isInSelectionMode = isInSelectionMode,
                onLongClick = onLongClick,
                trailingMeta = trailingMeta,
                actionContent = actionContent,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = cardModifier
            )
        }
    }
}

/**
 * 书架实体书籍展示包装器 (BookPresentation)
 * 职责：
 * 1. 拟物模式：在书籍底层渲染柔和环境/接触双层微投影，以及右侧与下侧露出的 2.5dp 书芯纸叠截面（Page Block）；
 *    将 Modifier.sharedBounds 严格收敛于正面封面 Surface 上，转场时投影与书芯截面自然淡隐，绝不参与全屏缩放放大；
 * 2. 扁平模式：直接平滑退回到标准微圆角现代卡片，零多余阴影与纸叠，完全满足极简偏好。
 */
@Composable
private fun BookPresentation(
    book: Book,
    skeuomorphicCover: Boolean,
    coverShape: RoundedCornerShape,
    coverModifier: Modifier,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier
) {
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
                    .then(coverModifier)
            ) {
                BookCover(
                    title = book.title,
                    totalChapters = book.totalChapters,
                    bookId = book.id,
                    coverPath = book.coverPath,
                    showSpineLine = true,
                    animatedVisibilityScope = animatedVisibilityScope,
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
                .then(coverModifier)
        ) {
            BookCover(
                title = book.title,
                totalChapters = book.totalChapters,
                bookId = book.id,
                coverPath = book.coverPath,
                showSpineLine = false,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 网格视图书籍卡片（GridBookCard）。
 *
 * - coverOnly = false：保留紧凑网格效果，独立文库本书封 + 紧凑书籍名称与章节信息；
 * - coverOnly = true：极简纯封面网格，仅展示文库本书封。
 *
 * @param book 目标书籍数据实体
 * @param coverOnly 是否仅展示封面
 * @param onClick 单击回调
 * @param onLongClick 可选长按回调
 * @param skeuomorphicCover 是否启用拟物光影与书芯纸叠
 * @param isOpeningAsCover 是否以封面共享元素模式启动阅读器
 * @param progressPercent 阅读进度比率（0.0f ~ 1.0f）
 * @param twoLineTitle 书名是否最多折两行
 * @param isSelected 是否处于多选选中态
 * @param isInSelectionMode 是否处于多选模式中
 * @param sharedTransitionScope 共享元素转场全局作用域
 * @param animatedVisibilityScope 动画可见性局部作用域
 * @param modifier 外部布局修饰符
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun GridBookCard(
    book: Book,
    coverOnly: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    skeuomorphicCover: Boolean = true,
    isOpeningAsCover: Boolean = false,
    progressPercent: Float = 0f,
    twoLineTitle: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val coverShape = bookCoverShape(skeuomorphicCover)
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

    val coverModifier = Modifier.bookCoverSharedBounds(
        bookId = book.id,
        coverShape = coverShape,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        isOpeningAsCover = isOpeningAsCover
    )

    if (coverOnly) {
        Box(
            modifier = modifier
                .graphicsLayer {
                    scaleX = selectScale
                    scaleY = selectScale
                }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            BookPresentation(
                book = book,
                skeuomorphicCover = skeuomorphicCover,
                coverShape = coverShape,
                coverModifier = coverModifier,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier.fillMaxWidth()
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
    } else {
        Column(
            modifier = modifier
                .graphicsLayer {
                    scaleX = selectScale
                    scaleY = selectScale
                }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                BookPresentation(
                    book = book,
                    skeuomorphicCover = skeuomorphicCover,
                    coverShape = coverShape,
                    coverModifier = coverModifier,
                    animatedVisibilityScope = animatedVisibilityScope,
                    modifier = Modifier.fillMaxWidth()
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
                androidx.compose.animation.AnimatedVisibility(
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

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier.padding(horizontal = 2.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = if (twoLineTitle) 2 else 1,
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
 * 列表视图书籍卡片（ListBookCard）。
 *
 * 横向排列：固定高度统一规格，左侧文库本书封等比自适应撑满高度，右侧书名、章节信息与操作插槽。
 *
 * @param book 目标书籍数据实体
 * @param onClick 单击回调
 * @param modifier 外部布局修饰符
 * @param cardHeight 卡片固定高度（默认 140.dp）
 * @param progressPercent 阅读进度比率（0.0f ~ 1.0f）
 * @param skeuomorphicCover 是否启用实体拟物书封光影
 * @param isOpeningAsCover 是否以封面共享元素模式启动阅读器
 * @param showProgressIndicator 是否展示阅读进度条
 * @param showCardShadow 是否展示卡片阴影
 * @param isSelected 是否处于多选选中态
 * @param isInSelectionMode 是否处于批量多选模式中
 * @param onLongClick 可选长按回调
 * @param trailingMeta 标题行右侧附属 Composable 插槽
 * @param actionContent 右下角操作区域插槽
 * @param sharedTransitionScope 共享元素转场全局作用域
 * @param animatedVisibilityScope 动画可见性局部作用域
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun ListBookCard(
    book: Book,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardHeight: androidx.compose.ui.unit.Dp = 140.dp,
    progressPercent: Float = 0f,
    skeuomorphicCover: Boolean = true,
    isOpeningAsCover: Boolean = false,
    showProgressIndicator: Boolean = true,
    showCardShadow: Boolean = false,
    isSelected: Boolean = false,
    isInSelectionMode: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    trailingMeta: (@Composable () -> Unit)? = null,
    actionContent: (@Composable () -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val cardShape = RoundedCornerShape(12.dp)
    val coverShape = bookCoverShape(skeuomorphicCover)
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

    val coverModifier = Modifier.bookCoverSharedBounds(
        bookId = book.id,
        coverShape = coverShape,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        isOpeningAsCover = isOpeningAsCover
    )

    ElevatedCard(
        shape = cardShape,
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = if (showCardShadow) 3.dp else 0.dp
        ),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    .compositeOver(MaterialTheme.colorScheme.surfaceBright)
            } else {
                MaterialTheme.colorScheme.surfaceBright
            }
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = selectScale
                scaleY = selectScale
            }
            .height(cardHeight)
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
                    .padding(start = 6.dp, top = 6.dp, end = 12.dp, bottom = 6.dp)
            ) {
            BookPresentation(
                book = book,
                skeuomorphicCover = skeuomorphicCover,
                coverShape = coverShape,
                coverModifier = coverModifier,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(BUNKOBON_ASPECT_RATIO)
            )

            Spacer(modifier = Modifier.width(12.dp))

            // 右侧信息区：自上而下 4 层布局
            // 上半部分占满弹性剩余空间 (weight(1f))，底部组件行固定高度，确保绝不被挤压
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp)
            ) {
                // 上半部分：3 层元信息
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    // 第 1 层：书名（支持最大两行，超长不被截断）+ trailingMeta
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (trailingMeta != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            trailingMeta()
                        }
                    }

                    // 第 2 层：作者信息（纯作者展示，空间从容完整，绝不被挤压）
                    val authorName = if (!book.author.isNullOrBlank()) {
                        book.author
                    } else {
                        "TXT · ${formatFileSize(book.fileSize)}"
                    }
                    Text(
                        text = authorName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // 第 3 层：简介内容 (EPUB) / 阅读状态提示 (TXT)
                    val subtitleText = if (!book.description.isNullOrBlank()) {
                        book.description
                    } else {
                        if (progressPercent > 0.001f) {
                            stringResource(R.string.book_progress_percent_format, (progressPercent * 100).toInt())
                        } else {
                            stringResource(R.string.book_status_unread)
                        }
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 底部：状态与组件行
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                ) {
                    // 左列（占据剩余宽度，包含两行：第一行进度指示器+文字，第二行系列名称）
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        // 第一行：普通进度指示器 + 进度文字
                        if (showProgressIndicator) {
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
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // 第二行：系列与卷号连体胶囊 (Connected Series-Volume Chip)
                        val hasSeries = !book.series.isNullOrBlank()
                        val hasPosition = book.seriesPosition != null
                        if (hasSeries || hasPosition) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.5.dp)
                            ) {
                                if (hasSeries) {
                                    val seriesShape = if (hasPosition) {
                                        RoundedCornerShape(
                                            topStart = 999.dp,
                                            bottomStart = 999.dp,
                                            topEnd = 3.dp,
                                            bottomEnd = 3.dp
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
                                                start = 7.dp,
                                                end = if (hasPosition) 5.dp else 7.dp,
                                                top = 1.dp,
                                                bottom = 1.dp
                                            )
                                            .weight(1f, fill = false)
                                    ) {
                                        Text(
                                            text = book.series!!,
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
                                            topStart = 3.dp,
                                            bottomStart = 3.dp,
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
                                                start = if (hasSeries) 5.dp else 7.dp,
                                                end = 7.dp,
                                                top = 1.dp,
                                                bottom = 1.dp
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

                    // 右列：操作区插槽
                    if (actionContent != null) {
                        Spacer(modifier = Modifier.width(10.dp))
                        actionContent()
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

        androidx.compose.animation.AnimatedVisibility(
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
 * 标准文库本书封组件（BookCover）。
 *
 * 严格遵循 1 : √2 白银比例，融入真实书脊圆弧、装订折痕压槽（Hinge Crease）、
 * 漫反射覆膜微光（Surface Sheen）、切口微倒角高光以及古典文库本文学双线装帧与仿真腰封（Obi）。
 *
 * @param title 书籍标题
 * @param totalChapters 书籍总章节数
 * @param modifier 外部布局修饰符
 * @param bookId 可选书籍 ID（用于定位沙盒默认封面缓存）
 * @param coverPath 可选自定义封面沙盒相对路径
 * @param showSpineLine 是否渲染书脊高精物理光影压槽
 * @param animatedVisibilityScope 可选共享元素动画作用域
 */
@Composable
fun BookCover(
    title: String,
    totalChapters: Int,
    modifier: Modifier = Modifier,
    bookId: Long? = null,
    coverPath: String? = null,
    showSpineLine: Boolean = true,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val context = LocalContext.current
    val targetRelative = remember(coverPath, bookId) {
        when {
            coverPath == "" -> null
            !coverPath.isNullOrEmpty() -> coverPath
            bookId != null -> "covers/$bookId.jpg"
            else -> null
        }
    }
    val initialBitmap = remember(targetRelative) {
        targetRelative?.let { coverMemoryCache[it] }
    }
    val coverBitmap by produceState<ImageBitmap?>(initialValue = initialBitmap, key1 = targetRelative) {
        if (targetRelative != null) {
            val cached = coverMemoryCache[targetRelative]
            if (cached != null) {
                value = cached
                return@produceState
            }
            value = withContext(Dispatchers.IO) {
                val file = File(context.filesDir, targetRelative)
                if (file.exists() && file.length() > 0) {
                    try {
                        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)

                        // 书架卡片最大高度约 180dp，对应 3x 密度约 540px，宽度约 380px
                        val reqWidth = 380
                        val reqHeight = 540
                        var inSampleSize = 1
                        if (boundsOptions.outHeight > reqHeight || boundsOptions.outWidth > reqWidth) {
                            val halfHeight = boundsOptions.outHeight / 2
                            val halfWidth = boundsOptions.outWidth / 2
                            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                                inSampleSize *= 2
                            }
                        }

                        val decodeOptions = BitmapFactory.Options().apply {
                            this.inSampleSize = inSampleSize.coerceAtLeast(1)
                            inPreferredConfig = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                android.graphics.Bitmap.Config.HARDWARE
                            } else {
                                android.graphics.Bitmap.Config.RGB_565
                            }
                        }

                        val bitmap = try {
                            BitmapFactory.decodeFile(file.absolutePath, decodeOptions)?.asImageBitmap()
                        } catch (_: Throwable) {
                            val fallbackOptions = BitmapFactory.Options().apply {
                                this.inSampleSize = inSampleSize.coerceAtLeast(1)
                                inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                            }
                            BitmapFactory.decodeFile(file.absolutePath, fallbackOptions)?.asImageBitmap()
                        }

                        if (bitmap != null) {
                            coverMemoryCache.put(targetRelative, bitmap)
                        }
                        bitmap
                    } catch (_: Throwable) {
                        null
                    }
                } else null
            }
        }
    }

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
 * 将毫秒时间戳格式化为相对语义时间（“刚刚”、“X分钟前”、“X小时前”、“昨天”、“yyyy-MM-dd”）。
 *
 * @param timestamp 物理毫秒时间戳
 * @return 本地化相对时间字符串
 */
@Composable
fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> stringResource(R.string.time_just_now)
        diff < 3600_000 -> stringResource(R.string.time_minutes_ago, (diff / 60_000).toInt())
        diff < 86400_000 -> stringResource(R.string.time_hours_ago, (diff / 3600_000).toInt())
        diff < 86400_000 * 2 -> stringResource(R.string.time_yesterday)
        else -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(timestamp))
    }
}

/**
 * 格式化文件字节大小
 */
private fun formatFileSize(bytes: Long): String {
    return when {
        bytes <= 0L -> "0 B"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1024f)
        else -> String.format(Locale.getDefault(), "%.1f MB", bytes / (1024f * 1024f))
    }
}

/**
 * 格式化系列卷号信息
 * 遵守 EPUB 3 数值规范：
 * 若为整数（如 1.0f、14.0f），规范格式化为 "Vol. 1"、"Vol. 14"；
 * 若为小数（如 8.5f），规范格式化为 "Vol. 8.5"
 */
private fun formatSeriesPosition(position: Float): String {
    val formatted = if (position % 1.0f == 0f) {
        position.toInt().toString()
    } else {
        position.toString()
    }
    return "Vol. $formatted"
}


