package com.dollchestra.aperire.ui.library

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Patterns
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.dollchestra.aperire.ui.components.AperireMenuItem
import com.dollchestra.aperire.ui.components.AperirePopoverMenu
import com.dollchestra.aperire.ui.components.PopoverAlignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.components.AperireConfirmDialog
import com.dollchestra.aperire.ui.components.AperireScaffold
import com.dollchestra.aperire.ui.components.BookCover
import com.dollchestra.aperire.ui.components.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.CoverBlurScrim
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.FlatTocItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.TocListPane
import com.dollchestra.aperire.ui.components.TopNodeRail
import com.dollchestra.aperire.ui.components.resolveCoverFile
import com.dollchestra.aperire.ui.components.smoothJumpToItem
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.DockShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val minuteDateTimeFormatter: DateTimeFormatter = DateTimeFormatter
    .ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault())
    .withZone(ZoneId.systemDefault())

private val dateOnlyDateTimeFormatter: DateTimeFormatter = DateTimeFormatter
    .ofPattern("yyyy-MM-dd", Locale.getDefault())
    .withZone(ZoneId.systemDefault())

sealed interface BookDetailAction {
    data object Back : BookDetailAction
    data class OpenChapter(val chapterIndex: Int) : BookDetailAction
    data object ToggleDescription : BookDetailAction
    data object ResetProgress : BookDetailAction
    data class CopyText(val label: String, val text: String) : BookDetailAction
}

/**
 * 图书详情海报与 Sheet 折叠手势与物理状态机。
 */
@Stable
private class BookDetailCollapseState(
    val minSheetTopPx: Float,
    private val coroutineScope: CoroutineScope
) {
    var heroHeightPx by mutableFloatStateOf(0f)
        internal set

    var collapseOffsetPx by mutableFloatStateOf(0f)
        internal set

    private val animatable = Animatable(0f)
    private var animationJob: Job? = null

    val maxCollapsePx: Float
        get() = (heroHeightPx - minSheetTopPx).coerceAtLeast(0f)

    val collapseProgress: Float
        get() {
            val max = maxCollapsePx
            return if (max > 0f) (collapseOffsetPx / max).coerceIn(0f, 1f) else 0f
        }

    val isScrolled: Boolean
        get() = collapseProgress >= 0.88f

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    /**
     * 手势即时同步拖拽消费，零调度延迟跟手。
     */
    fun dispatchRawDelta(dy: Float): Float {
        cancelAnimation()
        val current = collapseOffsetPx
        val target = (current - dy).coerceIn(0f, maxCollapsePx)
        val consumed = current - target
        collapseOffsetPx = target
        return consumed
    }

    /**
     * 平滑动画过渡至目标偏移（支持 Fling 与 Snap）。
     */
    fun animateTo(
        target: Float,
        initialVelocity: Float = 0f,
        animationSpec: AnimationSpec<Float> = MotionTokens.smoothPlacement()
    ) {
        cancelAnimation()
        val clampedTarget = target.coerceIn(0f, maxCollapsePx)
        animationJob = coroutineScope.launch {
            animatable.snapTo(collapseOffsetPx)
            animatable.animateTo(
                targetValue = clampedTarget,
                initialVelocity = initialVelocity,
                animationSpec = animationSpec
            ) {
                collapseOffsetPx = value
            }
        }
    }
}

/**
 * 图书详情页面，负责状态流绑定与交互事件分发。
 */
@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    onBack: () -> Unit,
    onOpenReader: (bookId: Long, chapterIndex: Int) -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    BookDetailContent(
        uiState = uiState,
        onAction = { action ->
            when (action) {
                BookDetailAction.Back -> onBack()
                is BookDetailAction.OpenChapter -> {
                    uiState.book?.id?.let { onOpenReader(it, action.chapterIndex) }
                }
                BookDetailAction.ToggleDescription -> viewModel.toggleDescriptionExpanded()
                BookDetailAction.ResetProgress -> viewModel.resetProgress()
                is BookDetailAction.CopyText -> copyToClipboard(context, action.label, action.text)
            }
        }
    )
}

/**
 * 图书详情展示内容，包含视差展台、分段大纲浏览与悬浮导航栏。
 */
@Composable
fun BookDetailContent(
    uiState: BookDetailUiState,
    onAction: (BookDetailAction) -> Unit,
    modifier: Modifier = Modifier
) {
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_detail_reset_confirm_title),
            message = stringResource(R.string.book_detail_reset_confirm_msg),
            isDestructive = true,
            confirmText = stringResource(R.string.action_confirm),
            onConfirm = {
                onAction(BookDetailAction.ResetProgress)
                showResetDialog = false
            },
            onDismiss = { showResetDialog = false }
        )
    }

    if (uiState.isLoading && uiState.book == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    } else {
        val book = uiState.book ?: return

        val listState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()

        val currentChapterIndex = uiState.progress?.resumeChapterIndex ?: 0
        val progressPercent = uiState.progress?.readProgressPercent ?: 0f

        val context = LocalContext.current
        val coverFile = remember(book.id, book.coverPath, book.bookUuid) {
            resolveCoverFile(context, book.id, book.coverPath, book.bookUuid)
        }

        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val density = LocalDensity.current

        // 吸顶锚点高度：状态栏 + 浮动胶囊高度 (48dp) + 浮动胶囊上外边距 (8dp) + 呼吸留白 (14dp)
        val minSheetTopPx = with(density) { (statusBarTop + 70.dp).toPx() }

        val collapseState = remember(minSheetTopPx) {
            BookDetailCollapseState(
                minSheetTopPx = minSheetTopPx,
                coroutineScope = coroutineScope
            )
        }

        // 动态状态栏图标反色控制：海报展开时为暗色蒙层保持浅色图标，折叠被浅色 Sheet 覆盖时反色为深色图标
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
        val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val isScrolled by remember(collapseState) {
            derivedStateOf { collapseState.isScrolled }
        }

        DisposableEffect(insetsController, isDarkTheme, isScrolled) {
            val prevLightStatusBars = insetsController?.isAppearanceLightStatusBars ?: true
            insetsController?.apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                isAppearanceLightStatusBars = !isDarkTheme && isScrolled
            }
            onDispose {
                insetsController?.isAppearanceLightStatusBars = prevLightStatusBars
            }
        }

        // 完备的手势物理连接：包含即时阻尼追踪、动能 Fling 衰减与松手 Snap 吸附
        val nestedScrollConnection = remember(collapseState) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput) {
                        collapseState.cancelAnimation()
                    }
                    val dy = available.y
                    // 向上滑 (dy < 0)：优先折叠海报展台
                    if (dy < 0f && collapseState.collapseOffsetPx < collapseState.maxCollapsePx) {
                        val consumedY = collapseState.dispatchRawDelta(dy)
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource
                ): Offset {
                    val dy = available.y
                    // 向下滑 (dy > 0)：当内部 LazyColumn 滚到顶端无法继续下滚时，顺势下拉展开海报
                    if (dy > 0f && collapseState.collapseOffsetPx > 0f) {
                        val consumedY = collapseState.dispatchRawDelta(dy)
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val vy = available.y
                    val current = collapseState.collapseOffsetPx
                    val max = collapseState.maxCollapsePx

                    // 高速向上甩动 (vy < -500f) 且海报尚未完全折叠：惯性折叠
                    if (vy < -500f && current < max) {
                        collapseState.animateTo(
                            target = max,
                            initialVelocity = -vy,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return Velocity(0f, vy)
                    }

                    // 高速向下甩动 (vy > 500f) 且海报部分折叠：惯性展开
                    if (vy > 500f && current > 0f) {
                        collapseState.animateTo(
                            target = 0f,
                            initialVelocity = -vy,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return Velocity(0f, vy)
                    }

                    // 低速或手势释放：执行 Snap 磁吸吸附
                    if (current > 0f && current < max) {
                        val target = if (collapseState.collapseProgress > 0.40f) max else 0f
                        collapseState.animateTo(
                            target = target,
                            animationSpec = MotionTokens.bouncyInteractive()
                        )
                        return Velocity(0f, vy)
                    }

                    return Velocity.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    val vy = available.y
                    // 内部列表向下滑动到顶部后剩余的向下动量，顺势展开海报
                    if (vy > 0f && collapseState.collapseOffsetPx > 0f) {
                        collapseState.animateTo(
                            target = 0f,
                            initialVelocity = -vy,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return Velocity(0f, vy)
                    }
                    return Velocity.Zero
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
                        onAction(BookDetailAction.ToggleDescription)
                    }
                } else {
                    onAction(BookDetailAction.ToggleDescription)
                }
            }
        }

        AperireScaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.navigationBars,
            modifier = modifier
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection)
            ) {
                // ==================== Layer 0: 最底层全屏封面模糊背景 ====================
                CoverBlurBackdrop(
                    coverFile = coverFile,
                    alignment = Alignment.TopCenter,
                    scrim = CoverBlurScrim.ReaderDark(
                        dimColor = Color.Black,
                        dimAlpha = 0.35f
                    ),
                    modifier = Modifier.fillMaxSize()
                )

                // ==================== Layer 1 & 2: 单次测量自适应展台与 Sheet 内容区 ====================
                BookDetailCollapsingStage(
                    collapseState = collapseState,
                    heroContent = {
                        BookDetailHeroSection(
                            book = book,
                            collapseOffset = { collapseState.collapseOffsetPx },
                            collapseProgress = { collapseState.collapseProgress },
                            statusBarTop = statusBarTop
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
                            onSelectChapter = { index -> onAction(BookDetailAction.OpenChapter(index)) },
                            onCopyText = { label, text -> onAction(BookDetailAction.CopyText(label, text)) },
                            bottomPadding = innerPadding.calculateBottomPadding(),
                            statusBarTop = statusBarTop,
                            listState = listState
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // ==================== 顶部独立悬浮灵动导航栏 (Single Morphing TopBar) ====================
                BookDetailFloatingTopBar(
                    title = book.title,
                    isScrolled = { collapseState.isScrolled },
                    onBack = { onAction(BookDetailAction.Back) },
                    onCopyTitle = { onAction(BookDetailAction.CopyText(book.title, book.title)) },
                    onResetProgress = { showResetDialog = true }
                )
            }
        }
    }
}

/**
 * 展台与可滑动分段内容区的阶段解耦布局容器。
 *
 * 核心优化：
 * 1. Sheet 采用屏幕最大可用视口高度固定测量一次，手势滑动期间完全杜绝逐像素 Re-measure；
 * 2. 在 layout placement 阶段读取偏移状态，滑动时仅重新执行摆放，彻底跳过重组与测量。
 */
@Composable
private fun BookDetailCollapsingStage(
    collapseState: BookDetailCollapseState,
    heroContent: @Composable () -> Unit,
    sheetContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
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
        if (collapseState.heroHeightPx != measuredHeroHeight) {
            collapseState.heroHeightPx = measuredHeroHeight
        }

        // Sheet 采用最大可用高度进行一次固定约束测量，手势拖拽绝不触发重新测量
        val sheetMaxHeight = (constraints.maxHeight - collapseState.minSheetTopPx.roundToInt()).coerceAtLeast(0)
        val sheetPlaceable = if (measurables.size > 1) {
            measurables[1].measure(
                constraints.copy(
                    minHeight = sheetMaxHeight,
                    maxHeight = sheetMaxHeight
                )
            )
        } else null

        layout(constraints.maxWidth, constraints.maxHeight) {
            val currentOffset = collapseState.collapseOffsetPx
            val currentSheetTop = (measuredHeroHeight - currentOffset)
                .coerceAtLeast(collapseState.minSheetTopPx)
                .roundToInt()

            heroPlaceable?.placeRelative(0, 0)
            sheetPlaceable?.placeRelative(0, currentSheetTop)
        }
    }
}

/**
 * 顶部海报展台，展示封面、标题与创作者元数据。
 * 位移与透明度计算完全在 Draw Phase（graphicsLayer）内按需读取，手势拖拽期间 Composable 函数体 0 次重组。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailHeroSection(
    book: Book,
    collapseOffset: () -> Float,
    collapseProgress: () -> Float,
    statusBarTop: Dp,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val offset = collapseOffset()
                val progress = collapseProgress()
                // 微视差平缓向上滑退 (负向位移 -0.40x)，避免向下倒错位移
                translationY = -offset * 0.40f
                // 延迟渐隐：前 45% 进度坚实清晰，后半程 (45%..88%) 随 Sheet 覆盖平滑向上淡出
                val fadeProgress = ((progress - 0.45f) / (0.88f - 0.45f)).coerceIn(0f, 1f)
                alpha = 1f - fadeProgress
            }
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = statusBarTop + 60.dp,
                bottom = 20.dp
            )
    ) {
        BookCover(
            book = book,
            skeuomorphic = false,
            elevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
            modifier = Modifier.width(128.dp)
        )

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
 * 分段内容区，承载简介、目录树、阅读历史与文件属性。
 */
@Composable
private fun BookDetailSheet(
    book: Book,
    metadataItems: List<BookDetailMetadataItem>,
    fileItems: List<BookDetailFileItem>,
    chapters: List<Chapter>,
    tocTree: List<TocNode>,
    flatItems: List<FlatTocItem>,
    totalChapters: Int,
    currentChapterIndex: Int,
    progressPercent: Float,
    progress: ReadingProgress?,
    bookmarkCount: Int,
    highlightCount: Int,
    isDescriptionExpanded: Boolean,
    onToggleDescription: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    bottomPadding: Dp,
    statusBarTop: Dp,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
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
                                onCopyText = onCopyText
                            )
                        }
                    }
                }

                // ==================== 板块二：目录概览（保留内嵌形态） ====================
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
                                            "${minuteDateTimeFormatter.format(Instant.ofEpochMilli(book.lastReadAt))} (${formatRelativeTime(book.lastReadAt)})"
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
                                    onLongClick = { onCopyText(labelText, item.value) },
                                    leadingContent = {
                                        Text(
                                            text = labelText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(96.dp)
                                        )
                                    },
                                    content = {
                                        Text(
                                            text = item.displayValue,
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
 * 将指定文本复制到系统剪贴板。在 Android 13 以下弹出 Toast 确认，Android 13+ 依赖系统原生浮层预览。
 */
private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.book_detail_copied), Toast.LENGTH_SHORT).show()
    }
}

/**
 * 书籍详情页悬浮导航栏，采用单体自适应胶囊变形设计（Single Morphing TopBar）。
 * 左右端点常驻挂载，无重影无重复 DropdownMenu。
 */
@Composable
private fun BookDetailFloatingTopBar(
    title: String,
    isScrolled: () -> Boolean,
    onBack: () -> Unit,
    onCopyTitle: () -> Unit,
    onResetProgress: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    val scrolled = isScrolled()

    // 平滑自适应合体进度：0f（分离圆点态）-> 1f（单体通栏长胶囊态）
    val morphProgress by animateFloatAsState(
        targetValue = if (scrolled) 1f else 0f,
        animationSpec = MotionTokens.snappyToggle(),
        label = "TopBarMorph"
    )

    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(48.dp)
    ) {
        // 单体自适应贯通胶囊背景
        Surface(
            shape = DockShape,
            color = barColor.copy(alpha = barColor.alpha * morphProgress),
            shadowElevation = ElevationTokens.FloatingBar.shadow * morphProgress,
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
            ) {
                // 左侧常驻返回按钮（未合体时带有独立圆形投影背景，合体后融入通栏）
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = barColor.copy(alpha = barColor.alpha * (1f - morphProgress)),
                    shadowElevation = ElevationTokens.CompactDock.shadow * (1f - morphProgress),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // 中间标题：仅文字平滑淡入浮现（实现与海报大标题的“接力”）
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .graphicsLayer {
                            alpha = morphProgress
                            translationY = (1f - morphProgress) * 12f
                        }
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // 右侧常驻更多操作按钮及唯一 DropdownMenu 实例
                Box {
                    Surface(
                        onClick = { showMoreMenu = true },
                        shape = CircleShape,
                        color = barColor.copy(alpha = barColor.alpha * (1f - morphProgress)),
                        shadowElevation = ElevationTokens.CompactDock.shadow * (1f - morphProgress),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.book_detail_more_actions),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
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
    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        alignment = PopoverAlignment.End,
        width = 180.dp
    ) {
        AperireMenuItem(
            text = stringResource(R.string.book_detail_copy_title),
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
        AperireMenuItem(
            text = stringResource(R.string.book_detail_reset_progress),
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

@Composable
private fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> stringResource(R.string.time_just_now)
        diff < 3600_000 -> stringResource(R.string.time_minutes_ago, (diff / 60_000).toInt())
        diff < 86400_000 -> stringResource(R.string.time_hours_ago, (diff / 3600_000).toInt())
        diff < 86400_000 * 2 -> stringResource(R.string.time_yesterday)
        else -> dateOnlyDateTimeFormatter.format(Instant.ofEpochMilli(timestamp))
    }
}

@Preview(showBackground = true)
@Composable
private fun BookDetailContentPreview() {
    MaterialTheme {
        BookDetailContent(
            uiState = BookDetailUiState(
                isLoading = false,
                book = Book(
                    id = 1L,
                    title = "银河铁道之夜",
                    author = "宫泽贤治",
                    format = "epub",
                    totalChapters = 12,
                    fileUri = "content://preview/book.epub",
                    fileSize = 1024L * 1024L,
                    charset = "UTF-8"
                )
            ),
            onAction = {}
        )
    }
}
