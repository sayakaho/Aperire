package com.dollchestra.aperire.ui.library

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.util.Patterns
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import com.dollchestra.aperire.ui.components.AperireConfirmDialog
import com.dollchestra.aperire.ui.components.AperireScaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.ui.components.BookCover
import com.dollchestra.aperire.ui.components.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.CoverBlurScrim
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.TocListPane
import com.dollchestra.aperire.ui.components.TopNodeRail
import com.dollchestra.aperire.ui.components.expressiveSegmentedColors
import com.dollchestra.aperire.ui.components.flattenAllNodes
import com.dollchestra.aperire.ui.components.formatRelativeTime
import com.dollchestra.aperire.ui.components.rememberCoverBitmap
import com.dollchestra.aperire.ui.components.rememberCoverBlurBitmap
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.components.smoothJumpToItem
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.DockShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 图书详情页面组件。
 *
 * 负责绑定 [BookDetailViewModel] 状态流、处理初次加载指示器与二次确认弹窗，
 * 并统筹 NestedScroll 物理视差折叠手势系统与三大视觉层级：
 * - Layer 0：全屏沉浸式封面高斯模糊底衬（[CoverBlurBackdrop]）
 * - Layer 1：顶部文库本海报展台（[BookDetailHeroSection]）
 * - Layer 2：实体大圆角可滑动分段内容区（[BookDetailSheet]）
 * - Layer 3：随滚动弹性变形接力的独立悬浮导航胶囊（[BookDetailFloatingTopBar]）
 *
 * @param viewModel 图书详情 ViewModel
 * @param onBack 返回上一级页面的导航回调
 * @param onOpenReader 进入阅读器回调，携带图书 ID 与目标章节索引
 * @param sharedTransitionScope 跨页面连续元素共享变换作用域
 * @param animatedVisibilityScope 页面转场动画可见性作用域
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    onBack: () -> Unit,
    onOpenReader: (bookId: Long, chapterIndex: Int) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val currentView = LocalView.current
    val window = remember(currentView) {
        var ctx = currentView.context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return@remember ctx.window
            ctx = ctx.baseContext
        }
        null
    }
    val insetsController = remember(window, currentView) {
        window?.let { WindowCompat.getInsetsController(it, currentView) }
    }

    DisposableEffect(insetsController, currentView) {
        val rootInsets = ViewCompat.getRootWindowInsets(currentView)
        val systemBarsVisible = rootInsets?.isVisible(WindowInsetsCompat.Type.statusBars()) == true &&
            rootInsets.isVisible(WindowInsetsCompat.Type.navigationBars())
        insetsController?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            if (!systemBarsVisible) {
                show(WindowInsetsCompat.Type.systemBars())
                currentView.requestApplyInsets()
            }
        }
        onDispose {}
    }

    val uiState by viewModel.uiState.collectAsState()
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_detail_reset_confirm_title),
            message = stringResource(R.string.book_detail_reset_confirm_msg),
            isDestructive = true,
            confirmText = stringResource(R.string.action_confirm),
            onConfirm = {
                viewModel.resetProgress()
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false }
        )
    }

    if (uiState.isLoading && uiState.book == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    } else {
        val book = uiState.book ?: return

        val listState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()
        val context = LocalContext.current

        val currentChapterIndex = uiState.progress?.resumeChapterIndex ?: 0
        val progressPercent = uiState.progress?.readProgressPercent ?: 0f

        val coverBlurBitmap by rememberCoverBlurBitmap(
            bookId = book.id,
            coverPath = book.coverPath,
            bookUuid = book.bookUuid
        )

        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val density = LocalDensity.current

        // 吸顶锚点高度：状态栏 + 浮动胶囊高度 (48dp) + 浮动胶囊上外边距 (8dp) + 呼吸留白 (14dp)
        val minSheetTopPx = with(density) { (statusBarTop + 70.dp).toPx() }

        // 依据当前图书元数据动态预估初始海报展台高度，消灭首帧 0f 造成的吸顶突跳与二次排版
        val initialHeroHeightPx = remember(book, statusBarTop, density) {
            with(density) {
                var baseDp = statusBarTop + 60.dp + 181.dp + 16.dp + 20.dp
                baseDp += if (book.title.length > 18) 56.dp else 28.dp
                if (!book.subtitle.isNullOrBlank()) baseDp += 24.dp
                if (!book.originalTitle.isNullOrBlank()) baseDp += 20.dp
                if (!book.author.isNullOrBlank() || !book.illustrator.isNullOrBlank() || !book.translator.isNullOrBlank()) baseDp += 26.dp
                if (!book.series.isNullOrBlank() || !book.publicationType.isNullOrBlank()) baseDp += 40.dp
                baseDp.toPx()
            }
        }
        var heroHeightPx by remember(book.id) { mutableFloatStateOf(initialHeroHeightPx) }

        // 海报最大可折叠距离 (从海报底部到吸顶锚点的滑动跨度)
        val maxCollapsePx by remember {
            derivedStateOf {
                (heroHeightPx - minSheetTopPx).coerceAtLeast(0f)
            }
        }

        // 折叠手势位移偏移量 (0f 初始海报完全展开 .. maxCollapsePx 彻底吸顶锁定)
        var collapseOffsetPx by remember { mutableFloatStateOf(0f) }

        // 归一化折叠进度 (0f .. 1f)：未发生折叠偏移时短路返回 0f，避免首帧 Measure 回写 heroHeightPx 触发重组
        val collapseProgress by remember {
            derivedStateOf {
                if (collapseOffsetPx <= 0f) {
                    0f
                } else if (maxCollapsePx > 0f) {
                    (collapseOffsetPx / maxCollapsePx).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
        }

        // 浮动顶栏合体状态：海报大标题完全向上淡出隐退后 (collapseProgress >= 0.88f)，
        // 顶栏胶囊顺势弹性合体并浮现小书名，形成无缝“标题接力”
        val isScrolled by remember {
            derivedStateOf {
                collapseProgress >= 0.88f
            }
        }

        val nestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val dy = available.y
                    // 向上滑 (dy < 0)：优先折叠海报展台，推进 Sheet 上移
                    if (dy < 0f && collapseOffsetPx < maxCollapsePx) {
                        val toConsume = dy.coerceAtLeast(-(maxCollapsePx - collapseOffsetPx))
                        collapseOffsetPx -= toConsume
                        return Offset(0f, toConsume)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    val dy = available.y
                    // 向下滑 (dy > 0)：当内部 LazyColumn 滚到顶端（available.y > 0）无法继续下滚时，顺势下拉展开海报
                    if (dy > 0f && collapseOffsetPx > 0f) {
                        val toConsume = dy.coerceAtMost(collapseOffsetPx)
                        collapseOffsetPx -= toConsume
                        return Offset(0f, toConsume)
                    }
                    return Offset.Zero
                }
            }
        }

        fun handleToggleDescription() {
            val descriptionText = book.description.orEmpty()
            if (descriptionText.isNotBlank()) {
                if (uiState.isDescriptionExpanded) {
                    coroutineScope.launch {
                        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 40) {
                            listState.animateScrollToItem(index = 0, scrollOffset = 0)
                        }
                        viewModel.toggleDescriptionExpanded()
                    }
                } else {
                    viewModel.toggleDescriptionExpanded()
                }
            }
        }

        AperireScaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.navigationBars
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection)
            ) {
                // ==================== Layer 0: 最底层全屏封面模糊背景 ====================
                CoverBlurBackdrop(
                    coverBitmap = coverBlurBitmap,
                    isPreblurred = coverBlurBitmap != null,
                    alignment = Alignment.TopCenter,
                    scrim = CoverBlurScrim.ReaderDark(
                        dimColor = Color.Black,
                        dimAlpha = 0.35f
                    ),
                    modifier = Modifier.fillMaxSize()
                )

                // ==================== Layer 1 & 2: 单次测量自适应展台与 Sheet 内容区 ====================
                BookDetailCollapsingStage(
                    collapseOffsetPx = collapseOffsetPx,
                    minSheetTopPx = minSheetTopPx,
                    onHeroHeightMeasured = { height ->
                        if (heroHeightPx != height) {
                            heroHeightPx = height
                        }
                    },
                    heroContent = {
                        BookDetailHeroSection(
                            book = book,
                            collapseOffsetPx = collapseOffsetPx,
                            collapseProgress = collapseProgress,
                            statusBarTop = statusBarTop,
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                    },
                    sheetContent = {
                        BookDetailSheet(
                            book = book,
                            metadataItems = uiState.metadataItems,
                            fileItems = uiState.fileItems,
                            chapters = uiState.chapters,
                            tocTree = uiState.tocTree,
                            flatItems = uiState.flatItems,
                            totalChapters = uiState.totalChapters,
                            currentChapterIndex = currentChapterIndex,
                            progressPercent = progressPercent,
                            progress = uiState.progress,
                            bookmarkCount = uiState.bookmarkCount,
                            highlightCount = uiState.highlightCount,
                            isDescriptionExpanded = uiState.isDescriptionExpanded,
                            onToggleDescription = { handleToggleDescription() },
                            onSelectChapter = { index -> onOpenReader(book.id, index) },
                            bottomPadding = innerPadding.calculateBottomPadding(),
                            statusBarTop = statusBarTop,
                            listState = listState
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // ==================== 顶部独立悬浮灵动导航栏 (Floating TopBar) ====================
                BookDetailFloatingTopBar(
                    title = book.title,
                    isScrolled = isScrolled,
                    onBack = onBack,
                    onCopyTitle = { copyToClipboard(context, book.title, book.title) },
                    onResetProgress = { showResetDialog = true }
                )

            }
        }
    }
}

/**
 * 展台与可滑动分段内容区的单次测量自适应布局容器 (Single-pass Collapsing Layout)。
 *
 * 核心架构优势：
 * 1. 在首帧测量阶段（Measure Pass）直接测量海报展台的自然展开高度，并立即作为 Sheet 放置的基准 Y 偏移；
 * 2. 彻底消灭 [onGloballyPositioned] 导致的“首帧 0f 吸顶遮挡海报、第二帧突跳下移”的双帧视觉抖动与二次全量排版；
 * 3. 动态兼顾任意书籍的多行主标题、副标题、外文标题、创作者及系列徽章等不定高元素。
 */
@Composable
private fun BookDetailCollapsingStage(
    collapseOffsetPx: Float,
    minSheetTopPx: Float,
    heroContent: @Composable () -> Unit,
    sheetContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onHeroHeightMeasured: (Float) -> Unit = {}
) {
    Layout(
        content = {
            heroContent()
            sheetContent()
        },
        modifier = modifier
    ) { measurables, constraints ->
        val heroPlaceable = if (measurables.isNotEmpty()) {
            measurables[0].measure(constraints.copy(minHeight = 0))
        } else null

        val measuredHeroHeight = heroPlaceable?.height?.toFloat() ?: 0f
        if (measuredHeroHeight > 0f) {
            onHeroHeightMeasured(measuredHeroHeight)
        }

        val sheetTop = if (measuredHeroHeight > 0f) {
            (measuredHeroHeight - collapseOffsetPx).coerceAtLeast(minSheetTopPx).roundToInt()
        } else {
            minSheetTopPx.roundToInt()
        }
        val sheetHeight = (constraints.maxHeight - sheetTop).coerceAtLeast(0)

        val sheetPlaceable = if (measurables.size > 1) {
            measurables[1].measure(
                constraints.copy(
                    minHeight = sheetHeight,
                    maxHeight = sheetHeight
                )
            )
        } else null

        layout(constraints.maxWidth, constraints.maxHeight) {
            heroPlaceable?.placeRelative(0, 0)
            sheetPlaceable?.placeRelative(0, sheetTop)
        }
    }
}

/**
 * 核心组件一：顶部海报展台（Hero Section）。
 *
 * 位于内容区 Sheet 下方，固定展示于页面上半部。随用户向上滑动产生平缓微视差位移（-0.4x），
 * 并在后半程平滑淡出，最终将视觉重心无缝让渡给吸顶的内容区与浮动导航胶囊。
 *
 * @param book 当前展示的图书实体
 * @param collapseOffsetPx 当前折叠位移量（像素）
 * @param collapseProgress 归一化折叠进度（0f 完全展开 .. 1f 完全吸顶）
 * @param statusBarTop 系统状态栏顶部安全边距
 * @param animatedVisibilityScope 页面转场动画作用域，用于封面元素共享过渡
 * @param modifier 组件修饰符
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailHeroSection(
    book: Book,
    collapseOffsetPx: Float,
    collapseProgress: Float,
    statusBarTop: Dp,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                // 微视差平缓向上滑退 (负向位移 -0.40x)，避免向下倒错位移
                translationY = -collapseOffsetPx * 0.40f
                // 延迟渐隐：前 45% 进度坚实清晰，后半程 (45%..88%) 随 Sheet 覆盖平滑向上淡出
                val fadeProgress = ((collapseProgress - 0.45f) / (0.88f - 0.45f)).coerceIn(0f, 1f)
                alpha = 1f - fadeProgress
            }
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = statusBarTop + 60.dp,
                bottom = 20.dp
            )
    ) {
        // 现代风格卡片封面（文库本 1:√2 比例，12dp 统一圆角，关闭拟物光影）
        Surface(
            shape = CardShape,
            tonalElevation = 4.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
            modifier = Modifier
                .width(128.dp)
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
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

        Spacer(modifier = Modifier.height(16.dp))

        // 主标题
        Text(
            text = book.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(0.92f)
        )

        // 分卷副标题 (title-sub)
        if (!book.subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = book.subtitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 原版外语标题 (title-orig)
        if (!book.originalTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = book.originalTitle,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.outline
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 创作者信息栏：著者 / 插画 / 译者
        val authorLabel = stringResource(R.string.book_detail_author)
        val illLabel = stringResource(R.string.book_detail_illustrator)
        val trlLabel = stringResource(R.string.book_detail_translator)

        val creatorsList = remember(book.author, book.illustrator, book.translator, authorLabel, illLabel, trlLabel) {
            buildList {
                if (!book.author.isNullOrBlank()) add("$authorLabel: ${book.author}")
                if (!book.illustrator.isNullOrBlank()) add("$illLabel: ${book.illustrator}")
                if (!book.translator.isNullOrBlank()) add("$trlLabel: ${book.translator}")
            }
        }
        if (creatorsList.isNotEmpty()) {
            Text(
                text = creatorsList.joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 徽章胶囊组：系列名 / 出版形态
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (!book.series.isNullOrBlank()) {
                val seriesLabel = if (book.seriesPosition != null && book.seriesPosition > 0f) {
                    val posStr = if (book.seriesPosition % 1f == 0f) {
                        book.seriesPosition.toInt().toString()
                    } else {
                        book.seriesPosition.toString()
                    }
                    "${book.series} #$posStr"
                } else {
                    book.series
                }
                AssistChip(
                    onClick = {},
                    label = { Text(seriesLabel) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Category,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    shape = PillShape,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            if (!book.publicationType.isNullOrBlank()) {
                AssistChip(
                    onClick = {},
                    label = { Text(book.publicationType) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        labelColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    shape = PillShape,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
        }
    }
}

/**
 * 核心组件二：分段内容区（Sheet Content）。
 *
 * 采用实体大圆角表面容器承载，支持手势吸顶钉死与内部独立滚动的双层联动机制。
 * 内部列表统一采用 Material 3 Expressive 分段列表规范，顺序排布：
 * 1. 书籍简介与 OPF 元信息（含支持平滑回滚的展开/折叠长文本）
 * 2. 目录概览（内嵌独立滚动卡片，高亮当前阅读章节并支持分卷导航）
 * 3. 阅读历史与数据统计（进度指示条、时间统计与重置操作）
 * 4. 本地文件属性与沙箱存储元数据
 *
 * @param book 当前图书实体
 * @param metadataItems 预先由 ViewModel 提取并结构化的图书元信息列表
 * @param fileItems 预先由 ViewModel 格式化的文件系统及沙箱存储信息列表
 * @param chapters 目录章节列表
 * @param tocTree 图书完整大纲目录树
 * @param flatItems 扁平化后的全量目录节点清单
 * @param totalChapters 可导航有效章节总数
 * @param currentChapterIndex 当前阅读所处的章节索引
 * @param progressPercent 当前阅读进度百分比（0.0 .. 1.0）
 * @param progress 阅读进度详情实体
 * @param bookmarkCount 关联书签数
 * @param highlightCount 关联高亮数
 * @param isDescriptionExpanded 简介是否展开全文
 * @param onToggleDescription 切换简介展开状态回调
 * @param onSelectChapter 点击章节跳转阅读回调
 * @param bottomPadding 屏幕底部内边距
 * @param statusBarTop 状态栏顶部内边距
 * @param listState 内部 LazyColumn 的滚动状态，供回滚动画与视差联动读取
 * @param modifier 组件修饰符
 */
@Composable
private fun BookDetailSheet(
    book: Book,
    metadataItems: List<BookDetailMetadataItem>,
    fileItems: List<BookDetailFileItem>,
    chapters: List<Chapter>,
    tocTree: List<TocNode>,
    flatItems: List<com.dollchestra.aperire.ui.components.FlatTocItem>,
    totalChapters: Int,
    currentChapterIndex: Int,
    progressPercent: Float,
    progress: ReadingProgress?,
    bookmarkCount: Int,
    highlightCount: Int,
    isDescriptionExpanded: Boolean,
    onToggleDescription: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    bottomPadding: Dp,
    statusBarTop: Dp,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val topNodes = remember(tocTree) { tocTree }
    val hasMacroStructure = remember(tocTree) {
        tocTree.any { it.hasChildren || it.targetChapterIndex == null }
    }
    val showTopRail = hasMacroStructure && topNodes.size > 1

    val activeTopNodeId = remember(flatItems, currentChapterIndex) {
        flatItems.firstOrNull { it.node.targetChapterIndex == currentChapterIndex }?.topLevelId
    }

    val initialTocIndex = remember(flatItems, currentChapterIndex) {
        val pos = flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        if (pos >= 0) (pos - 2).coerceAtLeast(0) else 0
    }
    val tocListState = remember(flatItems.isNotEmpty()) {
        LazyListState(firstVisibleItemIndex = initialTocIndex)
    }
    val topRailScrollState = rememberScrollState()
    var tocScrollJob by remember { mutableStateOf<Job?>(null) }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = ElevationTokens.Card.tonal,
        shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 原生 M3 风格常驻固定拖动手柄
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
                )
            }

            // 内部滚动流
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottomPadding + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.fillMaxSize()
            ) {
                // ==================== 板块一：书籍简介与元信息 ====================
                item(key = "section_header_metadata") {
                    SectionHeader(title = stringResource(R.string.book_detail_section_metadata))
                }

                item(key = "metadata_group") {
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        val descriptionText = book.description.orEmpty()
                        item(key = "desc") {
                            ExpressiveSegmentedListItem(
                                selected = false,
                                onClick = onToggleDescription,
                                content = {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateContentSize()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = descriptionText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = if (isDescriptionExpanded) Int.MAX_VALUE else 4,
                                            overflow = TextOverflow.Ellipsis,
                                            lineHeight = 22.sp
                                        )
                                        if (descriptionText.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.End,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        if (isDescriptionExpanded) R.string.book_detail_collapse_description
                                                        else R.string.book_detail_expand_description
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Icon(
                                                    imageVector = if (isDescriptionExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        }

                        // 统一的多态元信息项渲染
                        items(metadataItems, key = { it.labelRes }) { item ->
                            MetadataRow(
                                item = item,
                                onCopyText = { label, text -> copyToClipboard(context, label, text) }
                            )
                        }
                    }
                }

                // ==================== 板块二：目录概览 ====================
                item(key = "section_header_toc") {
                    SectionHeader(
                        title = "${stringResource(R.string.book_detail_section_toc)} ($totalChapters)"
                    )
                }

                if (showTopRail) {
                    item(key = "toc_top_rail") {
                        TopNodeRail(
                            topNodes = topNodes,
                            activeTopNodeId = activeTopNodeId,
                            scrollState = topRailScrollState,
                            onSelectTopNode = { targetNode ->
                                val targetIndex = flatItems.indexOfFirst { it.node.id == targetNode.id }
                                if (targetIndex >= 0) {
                                    tocScrollJob?.cancel()
                                    tocScrollJob = coroutineScope.launch {
                                        tocListState.smoothJumpToItem(targetIndex)
                                    }
                                }
                            },
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }

                if (flatItems.isNotEmpty()) {
                    item(key = "toc_card") {
                        val cardHeight = if (flatItems.size < 8) {
                            (flatItems.size * 44 + 16).dp
                        } else {
                            360.dp
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(cardHeight)
                                .clip(CardShape)
                                .background(MaterialTheme.colorScheme.surfaceBright)
                        ) {
                            TocListPane(
                                flatItems = flatItems,
                                currentChapterIndex = currentChapterIndex,
                                onSelectChapter = onSelectChapter,
                                listState = tocListState,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                showLocateFab = false,
                                topNodes = topNodes,
                                activeTopNodeId = activeTopNodeId,
                                topRailScrollState = topRailScrollState,
                                isolateNestedScroll = false,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                // ==================== 板块三：阅读历史与统计 ====================
                item(key = "section_header_history") {
                    SectionHeader(title = stringResource(R.string.book_detail_section_history))
                }

                item(key = "history_group") {
                    val sdf = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
                    SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        item(key = "history_progress") {
                            ExpressiveSegmentedListItem(
                                selected = false,
                                leadingContent = {
                                    Text(
                                        text = stringResource(R.string.book_detail_progress_percent, (progressPercent * 100).toInt()),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(100.dp)
                                    )
                                },
                                content = {
                                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        LinearProgressIndicator(
                                            progress = { progressPercent },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(PillShape)
                                        )
                                        if (chapters.isNotEmpty() && progress != null) {
                                            val chTitle = chapters.getOrNull(currentChapterIndex)?.title ?: ""
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "${stringResource(R.string.book_detail_reading_now)}: $chTitle",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            )
                        }

                        item(key = "history_last_read") {
                            ExpressiveSegmentedListItem(
                                selected = false,
                                leadingContent = {
                                    Text(
                                        text = stringResource(R.string.book_detail_last_read, ""),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(100.dp)
                                    )
                                },
                                content = {
                                    Text(
                                        text = if (book.lastReadAt > 0) {
                                            "${sdf.format(Date(book.lastReadAt))} (${formatRelativeTime(book.lastReadAt)})"
                                        } else {
                                            stringResource(R.string.book_status_unread)
                                        },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            )
                        }

                        item(key = "history_annotations") {
                            ExpressiveSegmentedListItem(
                                selected = false,
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.Default.Bookmark,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                content = {
                                    Text(
                                        text = stringResource(R.string.book_detail_bookmarks_highlights, bookmarkCount, highlightCount),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            )
                        }
                    }
                }

                // ==================== 板块四：本地文件与沙箱信息 ====================
                item(key = "section_header_file") {
                    SectionHeader(title = stringResource(R.string.book_detail_section_file))
                }

                if (fileItems.isNotEmpty()) {
                    item(key = "file_group") {
                        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            items(fileItems, key = { it.labelRes }) { item ->
                                val labelText = stringResource(item.labelRes)
                                ExpressiveSegmentedListItem(
                                    selected = false,
                                    onLongClick = { copyToClipboard(context, labelText, item.value) },
                                    leadingContent = {
                                        Text(
                                            text = labelText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(96.dp)
                                        )
                                    },
                                    content = {
                                        val shortText = if (item.labelRes == R.string.book_detail_file_hash && item.value.length > 16) {
                                            "${item.value.take(8)}...${item.value.takeLast(8)}"
                                        } else {
                                            item.value
                                        }
                                        Text(
                                            text = shortText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 利用 Android 系统模式匹配器与 Compose 官方 LinkAnnotation，
 * 智能为文本中的网址 (http/https/ftp) 和电子邮箱注入原生超链接。
 */
@Composable
private fun rememberLinkifiedText(
    text: String,
    linkColor: Color = MaterialTheme.colorScheme.primary
): AnnotatedString {
    return remember(text, linkColor) {
        val hasPotentialUrl = text.contains("http://", ignoreCase = true) ||
                text.contains("https://", ignoreCase = true) ||
                text.contains("ftp://", ignoreCase = true) ||
                text.contains("www.", ignoreCase = true)
        val hasPotentialEmail = text.contains('@')

        if (!hasPotentialUrl && !hasPotentialEmail) {
            return@remember AnnotatedString(text)
        }

        val linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor))
        buildAnnotatedString {
            append(text)

            // 1. 扫描 Web URL
            val urlMatcher = Patterns.WEB_URL.matcher(text)
            while (urlMatcher.find()) {
                val rawUrl = urlMatcher.group()
                val normalizedUrl = if (rawUrl.startsWith("http://", ignoreCase = true) ||
                    rawUrl.startsWith("https://", ignoreCase = true) ||
                    rawUrl.startsWith("ftp://", ignoreCase = true)
                ) {
                    rawUrl
                } else {
                    "https://$rawUrl"
                }
                addLink(
                    url = LinkAnnotation.Url(url = normalizedUrl, styles = linkStyles),
                    start = urlMatcher.start(),
                    end = urlMatcher.end()
                )
            }

            // 2. 扫描 Email
            val emailMatcher = Patterns.EMAIL_ADDRESS.matcher(text)
            while (emailMatcher.find()) {
                val email = emailMatcher.group()
                addLink(
                    url = LinkAnnotation.Url(url = "mailto:$email", styles = linkStyles),
                    start = emailMatcher.start(),
                    end = emailMatcher.end()
                )
            }
        }
    }
}

/**
 * 图书元数据行渲染组件。
 *
 * 共享统一的外侧列表项骨架与 88dp 标签宽度。
 * 纯文本项自动由 [rememberLinkifiedText] 处理行内网址与邮箱超链接，由 Compose 官方底层处理精准点击与外链调用。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataRow(
    item: BookDetailMetadataItem,
    onCopyText: (label: String, text: String) -> Unit
) {
    val labelText = stringResource(item.labelRes)

    when (item) {
        is BookDetailMetadataItem.Tags -> {
            ExpressiveSegmentedListItem(
                selected = false,
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        item.tags.forEach { tag ->
                            AssistChip(
                                onClick = {},
                                label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                                shape = PillShape,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                        }
                    }
                }
            )
        }
        is BookDetailMetadataItem.Text -> {
            val annotatedText = rememberLinkifiedText(
                text = item.value,
                linkColor = MaterialTheme.colorScheme.primary
            )

            ExpressiveSegmentedListItem(
                selected = false,
                onLongClick = { onCopyText(labelText, item.value) },
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    Text(
                        text = annotatedText,
                        style = if (item.isSecondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (item.isSecondary) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
                    )
                }
            )
        }
    }
}

/**
 * 将指定文本复制到系统剪贴板，并向用户展示微提示 Toast。
 *
 * @param context 当前上下文
 * @param label 剪贴板内容标签说明
 * @param text 需要复制的纯文本字符串
 */
private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    Toast.makeText(context, context.getString(R.string.book_detail_copied), Toast.LENGTH_SHORT).show()
}

/**
 * 书籍详情页专用悬浮灵动导航栏 (Morphing Floating TopBar)。
 *
 * 姿态与动效机制：
 * - 顶部静止态（isScrolled == false）：
 *   解构为独立的分离式圆形浮动岛（[CircleShape]）。左侧为 44dp 圆形返回按钮，右侧为对称的 44dp 圆形更多操作岛，
 *   中间完全透明留空，确保底层书籍封面的沉浸式高斯模糊能够无缝贯穿至屏幕顶端。
 * - 向上滚动态（isScrolled == true）：
 *   随页面向上滚动、封面滑出视口，通过 MD3E 物理弹簧动效（bouncyInteractive）合体展开为
 *   横贯左右的单体悬浮胶囊（[DockShape]）。包含左侧返回键、居中单体加粗书名与右侧操作项，
 *   为长列表阅读提供稳定坚固的视觉锚点。
 *
 * @param title 书籍标题
 * @param isScrolled 是否处于已滚动吸顶状态
 * @param onBack 返回回调
 * @param onCopyTitle 复制书名回调
 * @param onResetProgress 请求重置进度回调
 * @param modifier 组件修饰符
 */
@Composable
private fun BookDetailFloatingTopBar(
    title: String,
    isScrolled: Boolean,
    onBack: () -> Unit,
    onCopyTitle: () -> Unit,
    onResetProgress: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMoreMenu by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // 1. 已滚动态：单体贯通悬浮胶囊 (Full Connected Floating Capsule)
        AnimatedVisibility(
            visible = isScrolled,
            enter = fadeIn(MotionTokens.bouncyInteractive()) + scaleIn(
                initialScale = 0.92f,
                animationSpec = MotionTokens.bouncyInteractive()
            ),
            exit = fadeOut(MotionTokens.snappyToggle()) + scaleOut(
                targetScale = 0.92f,
                animationSpec = MotionTokens.snappyToggle()
            )
        ) {
            Surface(
                shape = DockShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = ElevationTokens.ElevatedDock.tonal,
                shadowElevation = ElevationTokens.ElevatedDock.shadow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )

                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.book_detail_more_actions),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        BookDetailMoreDropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            onCopyTitle = onCopyTitle,
                            onResetProgress = onResetProgress
                        )
                    }
                }
            }
        }

        // 2. 顶部静止态：解构分离式圆形浮动岛 (Split Floating Action Dots)
        AnimatedVisibility(
            visible = !isScrolled,
            enter = fadeIn(MotionTokens.bouncyInteractive()) + scaleIn(
                initialScale = 0.85f,
                animationSpec = MotionTokens.bouncyInteractive()
            ),
            exit = fadeOut(MotionTokens.snappyToggle()) + scaleOut(
                targetScale = 0.85f,
                animationSpec = MotionTokens.snappyToggle()
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                // 左侧：独立圆形返回按钮
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.82f),
                    tonalElevation = ElevationTokens.CompactDock.tonal,
                    shadowElevation = ElevationTokens.CompactDock.shadow,
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // 右侧：独立圆形操作按钮
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.82f),
                    tonalElevation = ElevationTokens.CompactDock.tonal,
                    shadowElevation = ElevationTokens.CompactDock.shadow,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.book_detail_more_actions),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        BookDetailMoreDropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            onCopyTitle = onCopyTitle,
                            onResetProgress = onResetProgress
                        )
                    }
                }
            }
        }
    }
}

/**
 * 更多操作下拉菜单。
 */
@Composable
private fun BookDetailMoreDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onCopyTitle: () -> Unit,
    onResetProgress: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.book_detail_copy_title)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null
                )
            },
            onClick = {
                onDismissRequest()
                onCopyTitle()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.book_detail_reset_progress)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Restore,
                    contentDescription = null
                )
            },
            onClick = {
                onDismissRequest()
                onResetProgress()
            }
        )
    }
}
