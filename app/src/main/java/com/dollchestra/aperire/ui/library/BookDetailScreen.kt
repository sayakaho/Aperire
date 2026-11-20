package com.dollchestra.aperire.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.components.book.TocPane
import com.dollchestra.aperire.ui.components.book.TopNodeRail
import com.dollchestra.aperire.ui.components.book.resolveCoverFile
import com.dollchestra.aperire.ui.components.book.smoothJumpToItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity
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

    fun dispatchRawDelta(dy: Float): Float {
        cancelAnimation()
        val current = collapseOffsetPx
        val target = (current - dy).coerceIn(0f, maxCollapsePx)
        val consumed = current - target
        collapseOffsetPx = target
        return consumed
    }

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
                    val bookId = (uiState.loadState as? BookDetailLoadState.Ready)?.book?.id ?: viewModel.bookId
                    onOpenReader(bookId, action.chapterIndex)
                }
                BookDetailAction.ToggleDescription -> viewModel.toggleDescriptionExpanded()
                BookDetailAction.ResetProgress -> viewModel.resetProgress()
                is BookDetailAction.CopyText -> copyToClipboard(context, action.label, action.text)
            }
        }
    )
}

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

    when (val loadState = uiState.loadState) {
        is BookDetailLoadState.Loading -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        is BookDetailLoadState.Error -> {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = loadState.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    IconButton(onClick = { onAction(BookDetailAction.Back) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        is BookDetailLoadState.Ready -> {
            val book = loadState.book
            val listState = rememberLazyListState()
            val coroutineScope = rememberCoroutineScope()

            val context = LocalContext.current
            val coverFile = remember(book.id, book.coverPath, book.bookUuid) {
                resolveCoverFile(context, book.coverPath, book.bookUuid)
            }

            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val density = LocalDensity.current
            // 吸顶锚点高度：状态栏 + 浮动胶囊高度 (48dp) + 浮动胶囊上下外边距/呼吸留白 (22dp)
            val minSheetTopPx = remember(density, statusBarTop) {
                with(density) { (statusBarTop + 70.dp).toPx() }
            }

            val collapseState = remember(minSheetTopPx, coroutineScope) {
                BookDetailCollapseState(
                    minSheetTopPx = minSheetTopPx,
                    coroutineScope = coroutineScope
                )
            }

            val isScrolled by remember(collapseState) {
                derivedStateOf { collapseState.isScrolled }
            }

            val currentView = LocalView.current
            val window = remember(currentView) { currentView.context.findActivity()?.window }
            val insetsController = remember(window, currentView) {
                window?.let { WindowCompat.getInsetsController(it, currentView) }
            }
            val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f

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

            val nestedScrollConnection = remember(collapseState) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput) {
                            collapseState.cancelAnimation()
                        }
                        val dy = available.y
                        if (dy < 0f && collapseState.collapseOffsetPx < collapseState.maxCollapsePx) {
                            return Offset(0f, collapseState.dispatchRawDelta(dy))
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        val dy = available.y
                        if (dy > 0f && collapseState.collapseOffsetPx > 0f) {
                            return Offset(0f, collapseState.dispatchRawDelta(dy))
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        val vy = available.y
                        val current = collapseState.collapseOffsetPx
                        val max = collapseState.maxCollapsePx

                        if (vy < -500f && current < max) {
                            collapseState.animateTo(
                                target = max,
                                initialVelocity = -vy,
                                animationSpec = MotionTokens.smoothPlacement()
                            )
                            return Velocity(0f, vy)
                        }

                        if (vy > 500f && current > 0f) {
                            collapseState.animateTo(
                                target = 0f,
                                initialVelocity = -vy,
                                animationSpec = MotionTokens.smoothPlacement()
                            )
                            return Velocity(0f, vy)
                        }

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

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.navigationBars,
                modifier = modifier
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(nestedScrollConnection)
                ) {
                    CoverBlurBackdrop(
                        coverFile = coverFile,
                        alignment = Alignment.TopCenter,
                        scrim = CoverBlurScrim.ReaderDark(
                            dimColor = Color.Black,
                            dimAlpha = 0.35f
                        ),
                        modifier = Modifier.fillMaxSize()
                    )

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
                                loadState = loadState,
                                isDescriptionExpanded = uiState.isDescriptionExpanded,
                                onToggleDescription = { handleToggleDescription() },
                                onSelectChapter = { index -> onAction(BookDetailAction.OpenChapter(index)) },
                                onCopyText = { label, text -> onAction(BookDetailAction.CopyText(label, text)) },
                                bottomPadding = innerPadding.calculateBottomPadding(),
                                listState = listState
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    BookDetailFloatingTopBar(
                        title = book.title,
                        isScrolled = { isScrolled },
                        onBack = { onAction(BookDetailAction.Back) },
                        onCopyTitle = { onAction(BookDetailAction.CopyText(book.title, book.title)) },
                        onResetProgress = { showResetDialog = true }
                    )
                }
            }
        }
    }
}

/**
 * Sheet 采用最大可用视口高度固定测量一次，并在 placement 阶段读取偏移，避免拖拽期间重复触发测量。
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

@Composable
private fun BookDetailSheet(
    book: Book,
    loadState: BookDetailLoadState.Ready,
    isDescriptionExpanded: Boolean,
    onToggleDescription: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    bottomPadding: Dp,
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val tocTree = loadState.tocTree
    val topNodes = remember(tocTree) { tocTree }
    val hasMacroStructure = remember(tocTree) {
        tocTree.any { it.hasChildren || it.targetChapterIndex == null }
    }
    val showTopRail = hasMacroStructure && topNodes.size > 1

    val currentChapterIndex = loadState.progress?.resumeChapterIndex ?: 0
    val progressPercent = loadState.progress?.readProgressPercent ?: 0f

    val activeTopNodeId = remember(loadState.flatItems, currentChapterIndex) {
        loadState.flatItems.firstOrNull { it.node.targetChapterIndex == currentChapterIndex }?.topLevelId
    }

    val initialTocIndex = remember(loadState.flatItems, currentChapterIndex) {
        val pos = loadState.flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
        if (pos >= 0) (pos - 2).coerceAtLeast(0) else 0
    }
    val tocListState = remember(loadState.flatItems.isNotEmpty()) {
        LazyListState(firstVisibleItemIndex = initialTocIndex)
    }
    val topRailScrollState = rememberScrollState()
    var tocScrollJob by remember { mutableStateOf<Job?>(null) }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 1.dp,
        shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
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

                        items(loadState.metadataItems, key = { it.labelRes }) { item ->
                            MetadataRow(
                                item = item,
                                onCopyText = onCopyText
                            )
                        }
                    }
                }

                item(key = "section_header_toc") {
                    SectionHeader(
                        title = "${stringResource(R.string.book_detail_section_toc)} (${loadState.totalChapters})"
                    )
                }

                if (showTopRail) {
                    item(key = "toc_top_rail") {
                        TopNodeRail(
                            topNodes = topNodes,
                            activeTopNodeId = activeTopNodeId,
                            scrollState = topRailScrollState,
                            onSelectTopNode = { targetNode ->
                                val targetIndex = loadState.flatItems.indexOfFirst { it.node.id == targetNode.id }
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

                if (loadState.flatItems.isNotEmpty()) {
                    item(key = "toc_card") {
                        val cardHeight = if (loadState.flatItems.size < 8) {
                            (loadState.flatItems.size * 44 + 16).dp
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
                            TocPane(
                                flatItems = loadState.flatItems,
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
                                        if (loadState.chapters.isNotEmpty() && loadState.progress != null) {
                                            val chTitle = loadState.chapters.getOrNull(currentChapterIndex)?.title ?: ""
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
                                        text = stringResource(R.string.book_detail_bookmarks, loadState.bookmarkCount),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            )
                        }
                    }
                }

                item(key = "section_header_file") {
                    SectionHeader(title = stringResource(R.string.book_detail_section_file))
                }

                if (loadState.fileItems.isNotEmpty()) {
                    item(key = "file_group") {
                        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            items(loadState.fileItems, key = { it.labelRes }) { item ->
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
                translationY = -offset * 0.40f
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

        Text(
            text = book.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(0.92f)
        )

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

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.book_detail_copied), Toast.LENGTH_SHORT).show()
    }
}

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
        Surface(
            shape = DockShape,
            color = barColor.copy(alpha = barColor.alpha * morphProgress),
            shadowElevation = 8.dp * morphProgress,
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = barColor.copy(alpha = barColor.alpha * (1f - morphProgress)),
                    shadowElevation = 6.dp * (1f - morphProgress),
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

                Box {
                    Surface(
                        onClick = { showMoreMenu = true },
                        shape = CircleShape,
                        color = barColor.copy(alpha = barColor.alpha * (1f - morphProgress)),
                        shadowElevation = 6.dp * (1f - morphProgress),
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
                loadState = BookDetailLoadState.Ready(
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
                )
            ),
            onAction = {}
        )
    }
}
