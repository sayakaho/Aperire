package com.dollchestra.aperire.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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
import com.dollchestra.aperire.ui.components.BookCover
import com.dollchestra.aperire.ui.components.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.CoverBlurScrim
import com.dollchestra.aperire.ui.components.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.components.SectionHeader
import com.dollchestra.aperire.ui.components.SegmentedGroup
import com.dollchestra.aperire.ui.components.expressiveSegmentedColors
import com.dollchestra.aperire.ui.components.formatRelativeTime
import com.dollchestra.aperire.ui.components.rememberCoverBitmap
import com.dollchestra.aperire.ui.components.segmentedListItemShapes
import com.dollchestra.aperire.ui.motion.MotionTokens
import com.dollchestra.aperire.ui.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.theme.CardShape
import com.dollchestra.aperire.ui.theme.DockShape
import com.dollchestra.aperire.ui.theme.ElevationTokens
import com.dollchestra.aperire.ui.theme.PillShape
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
    val uiState by viewModel.uiState.collectAsState()
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        BookDetailResetConfirmDialog(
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

        val currentChapterIndex = uiState.progress?.chapterIndex ?: 0
        val progressPercent = uiState.progress?.progressPercent ?: 0f

        val coverBitmap by rememberCoverBitmap(
            bookId = book.id,
            coverPath = book.coverPath,
            bookUuid = book.bookUuid
        )

        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val density = LocalDensity.current

        // 吸顶锚点高度：状态栏 + 浮动胶囊高度 (48dp) + 浮动胶囊上外边距 (8dp) + 呼吸留白 (14dp)
        val minSheetTopPx = with(density) { (statusBarTop + 70.dp).toPx() }

        // 动态记录海报展台自然展开高度
        var heroHeightPx by remember { mutableFloatStateOf(0f) }

        // 海报最大可折叠距离 (从海报底部到吸顶锚点的滑动跨度)
        val maxCollapsePx by remember {
            derivedStateOf {
                (heroHeightPx - minSheetTopPx).coerceAtLeast(0f)
            }
        }

        // 折叠手势位移偏移量 (0f 初始海报完全展开 .. maxCollapsePx 彻底吸顶锁定)
        var collapseOffsetPx by remember { mutableFloatStateOf(0f) }

        // 归一化折叠进度 (0f .. 1f)
        val collapseProgress by remember {
            derivedStateOf {
                if (maxCollapsePx > 0f) (collapseOffsetPx / maxCollapsePx).coerceIn(0f, 1f) else 0f
            }
        }

        // Sheet 顶边缘绝对 Y 坐标 (自海报底部向上推进，到达 minSheetTopPx 即吸顶钉死！)
        val currentSheetTopPx by remember {
            derivedStateOf {
                if (heroHeightPx <= 0f) {
                    minSheetTopPx
                } else {
                    (heroHeightPx - collapseOffsetPx).coerceAtLeast(minSheetTopPx)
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

        val nestedScrollConnection = remember(maxCollapsePx) {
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

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.navigationBars,
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection)
            ) {
                // ==================== Layer 0: 最底层全屏封面模糊背景 ====================
                CoverBlurBackdrop(
                    coverBitmap = coverBitmap,
                    alignment = Alignment.TopCenter,
                    scrim = CoverBlurScrim.ReaderDark(
                        dimColor = Color.Black,
                        dimAlpha = 0.35f
                    ),
                    modifier = Modifier.fillMaxSize()
                )

                // ==================== Layer 1: 顶部海报展台 (Hero Section) ====================
                BookDetailHeroSection(
                    book = book,
                    collapseOffsetPx = collapseOffsetPx,
                    collapseProgress = collapseProgress,
                    statusBarTop = statusBarTop,
                    onHeroHeightMeasured = { height ->
                        if (heroHeightPx == 0f) {
                            heroHeightPx = height
                        }
                    },
                    animatedVisibilityScope = animatedVisibilityScope
                )

                // ==================== Layer 2: 实体大圆角 Sheet 内容区 (Content Section) ====================
                BookDetailSheet(
                    book = book,
                    metadataItems = uiState.metadataItems,
                    fileItems = uiState.fileItems,
                    chapters = uiState.chapters,
                    currentChapterIndex = currentChapterIndex,
                    progressPercent = progressPercent,
                    progress = uiState.progress,
                    bookmarkCount = uiState.bookmarkCount,
                    highlightCount = uiState.highlightCount,
                    isDescriptionExpanded = uiState.isDescriptionExpanded,
                    isTocExpanded = uiState.isTocExpanded,
                    onToggleDescription = { handleToggleDescription() },
                    onToggleToc = { viewModel.toggleTocExpanded() },
                    onSelectChapter = { index -> onOpenReader(book.id, index) },
                    currentSheetTopPx = currentSheetTopPx,
                    bottomPadding = innerPadding.calculateBottomPadding(),
                    statusBarTop = statusBarTop,
                    listState = listState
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
 * 核心组件一：顶部海报展台（Hero Section）。
 *
 * 位于内容区 Sheet 下方，固定展示于页面上半部。随用户向上滑动产生平缓微视差位移（-0.4x），
 * 并在后半程平滑淡出，最终将视觉重心无缝让渡给吸顶的内容区与浮动导航胶囊。
 *
 * @param book 当前展示的图书实体
 * @param collapseOffsetPx 当前折叠位移量（像素）
 * @param collapseProgress 归一化折叠进度（0f 完全展开 .. 1f 完全吸顶）
 * @param statusBarTop 系统状态栏顶部安全边距
 * @param onHeroHeightMeasured 海报展台自然展开高度初次测量完成时的回调，用于计算吸顶滑动跨度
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
    onHeroHeightMeasured: (Float) -> Unit,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                onHeroHeightMeasured(coordinates.size.height.toFloat())
            }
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
 * 2. 目录概览（就地平铺展开，高亮当前阅读章节）
 * 3. 阅读历史与数据统计（进度指示条、时间统计与重置操作）
 * 4. 本地文件属性与沙箱存储元数据
 *
 * @param book 当前图书实体
 * @param metadataItems 预先由 ViewModel 提取并结构化的图书元信息列表
 * @param fileItems 预先由 ViewModel 格式化的文件系统及沙箱存储信息列表
 * @param chapters 目录章节列表
 * @param currentChapterIndex 当前阅读所处的章节索引
 * @param progressPercent 当前阅读进度百分比（0.0 .. 1.0）
 * @param progress 阅读进度详情实体
 * @param bookmarkCount 关联书签数
 * @param highlightCount 关联高亮数
 * @param isDescriptionExpanded 简介是否展开全文
 * @param isTocExpanded 目录是否展开全部
 * @param onToggleDescription 切换简介展开状态回调
 * @param onToggleToc 切换目录展开状态回调
 * @param onSelectChapter 点击章节跳转阅读回调
 * @param currentSheetTopPx 内容区容器当前的绝对垂直偏移（Y 坐标）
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
    currentChapterIndex: Int,
    progressPercent: Float,
    progress: ReadingProgress?,
    bookmarkCount: Int,
    highlightCount: Int,
    isDescriptionExpanded: Boolean,
    isTocExpanded: Boolean,
    onToggleDescription: () -> Unit,
    onToggleToc: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    currentSheetTopPx: Float,
    bottomPadding: Dp,
    statusBarTop: Dp,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = ElevationTokens.Card.tonal,
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(0, currentSheetTopPx.roundToInt()) }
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
                    bottom = bottomPadding + 48.dp + statusBarTop + 70.dp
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

                // ==================== 板块二：目录概览 (就地展开) ====================
                item(key = "section_header_toc") {
                    SectionHeader(
                        title = "${stringResource(R.string.book_detail_section_toc)} (${chapters.size})"
                    )
                }

                if (chapters.isNotEmpty()) {
                    val maxPreviewCount = 5
                    val displayChapters = if (isTocExpanded || chapters.size <= maxPreviewCount) {
                        chapters
                    } else {
                        chapters.take(maxPreviewCount)
                    }

                    val totalSegmentCount = displayChapters.size + if (chapters.size > maxPreviewCount) 1 else 0

                    items(displayChapters.size, key = { "ch_${displayChapters[it].id}" }) { idx ->
                        val chapter = displayChapters[idx]
                        val isReadingNow = chapter.index == currentChapterIndex && progressPercent > 0f

                        SegmentedListItem(
                            selected = isReadingNow,
                            onClick = { onSelectChapter(chapter.index) },
                            shapes = segmentedListItemShapes(index = idx, count = totalSegmentCount),
                            colors = ListItemDefaults.expressiveSegmentedColors(),
                            leadingContent = {
                                Text(
                                    text = "${chapter.index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isReadingNow) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(32.dp)
                                )
                            },
                            trailingContent = if (isReadingNow) {
                                {
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(stringResource(R.string.book_detail_reading_now), style = MaterialTheme.typography.labelSmall) },
                                        shape = PillShape,
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            labelColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    )
                                }
                            } else null,
                            content = {
                                Text(
                                    text = chapter.title.ifEmpty { "第 ${chapter.index + 1} 章" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isReadingNow) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (chapters.size > maxPreviewCount) {
                        item(key = "toc_toggle_action") {
                            SegmentedListItem(
                                selected = false,
                                onClick = onToggleToc,
                                shapes = segmentedListItemShapes(index = displayChapters.size, count = totalSegmentCount),
                                colors = ListItemDefaults.expressiveSegmentedColors(),
                                content = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (isTocExpanded) stringResource(R.string.book_detail_collapse_chapters)
                                            else stringResource(R.string.book_detail_expand_all_chapters, chapters.size),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (isTocExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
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
                                        text = "${sdf.format(Date(book.lastReadAt))} (${formatRelativeTime(book.lastReadAt)})",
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
 * 重置阅读进度二次确认对话框。
 *
 * 遵循 Material 3 警告对话框设计规范，确认操作标注为破坏性操作色彩（error）。
 *
 * @param onConfirm 确认重置的回调
 * @param onDismiss 取消或点击外部关闭对话框的回调
 */
@Composable
private fun BookDetailResetConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_detail_reset_confirm_title)) },
        text = { Text(stringResource(R.string.book_detail_reset_confirm_msg)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.action_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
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
