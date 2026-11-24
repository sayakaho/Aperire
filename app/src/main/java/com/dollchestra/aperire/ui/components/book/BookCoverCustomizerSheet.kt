package com.dollchestra.aperire.ui.components.book

import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.CoverSearchQueryBuilder
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REMOTE_PREVIEW_CACHE_SIZE = 64
private const val PREVIEW_DECODE_REQ_WIDTH = 280
private const val PREVIEW_DECODE_REQ_HEIGHT = 400

private sealed interface CoverSearchUiState {
    data object Idle : CoverSearchUiState
    data object Loading : CoverSearchUiState
    data class Success(val items: List<RemoteCoverCandidate>) : CoverSearchUiState
    data class Error(val message: String?) : CoverSearchUiState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookCoverCustomizerSheet(
    visible: Boolean,
    book: Book,
    isApplyingCover: Boolean,
    applyingCandidateId: String?,
    onPickLocalImage: () -> Unit,
    onRestoreOriginalCover: () -> Unit,
    onSearchRemoteCovers: suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>,
    onLoadRemotePreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onSelectRemoteCandidate: (RemoteCoverCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val suggestedQueries = remember(book.id, book.title, book.series, book.originalTitle, book.author, book.isbn) {
        CoverSearchQueryBuilder.buildSuggestedQueries(book)
    }
    var searchQuery by remember(book.id) {
        mutableStateOf(CoverSearchQueryBuilder.buildInitialQuery(book))
    }
    var selectedSource by remember(book.id) { mutableStateOf(CoverSearchSource.Bangumi) }
    var searchUiState by remember(book.id) { mutableStateOf<CoverSearchUiState>(CoverSearchUiState.Idle) }
    var activeSearchJob by remember { mutableStateOf<Job?>(null) }

    val resultCache = remember(book.id) {
        mutableStateMapOf<Pair<CoverSearchSource, String>, List<RemoteCoverCandidate>>()
    }
    val previewBitmapCache = remember(book.id) { LruCache<String, ImageBitmap>(REMOTE_PREVIEW_CACHE_SIZE) }

    DisposableEffect(book.id, previewBitmapCache) {
        onDispose {
            activeSearchJob?.cancel()
            previewBitmapCache.evictAll()
        }
    }

    fun triggerSearch(
        query: String = searchQuery,
        source: CoverSearchSource = selectedSource,
        forceRefresh: Boolean = false
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchUiState = CoverSearchUiState.Success(emptyList())
            return
        }
        val cacheKey = source to trimmed
        if (!forceRefresh) {
            resultCache[cacheKey]?.let { cached ->
                searchUiState = CoverSearchUiState.Success(cached)
                return
            }
        }
        activeSearchJob?.cancel()
        searchUiState = CoverSearchUiState.Loading
        activeSearchJob = scope.launch {
            val result = try {
                onSearchRemoteCovers(trimmed, source)
            } catch (e: CancellationException) {
                throw e
            }
            result.fold(
                onSuccess = { items ->
                    resultCache[cacheKey] = items
                    searchUiState = CoverSearchUiState.Success(items)
                },
                onFailure = { error ->
                    searchUiState = CoverSearchUiState.Error(error.localizedMessage)
                }
            )
        }
    }

    LaunchedEffect(visible, book.id) {
        if (visible && searchQuery.isNotBlank() && searchUiState is CoverSearchUiState.Idle) {
            triggerSearch(searchQuery, selectedSource)
        }
    }

    val canRestore = BookFormat.isArchiveFormat(book.format) || book.coverPath != null

    ModalBottomSheet(
        onDismissRequest = {
            if (!isApplyingCover) onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.reader_cover_customizer_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                if (canRestore) {
                    TextButton(
                        onClick = onRestoreOriginalCover,
                        enabled = !isApplyingCover,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.reader_cover_action_restore),
                            maxLines = 1
                        )
                    }
                }
            }

            FilledTonalButton(
                onClick = onPickLocalImage,
                enabled = !isApplyingCover,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.reader_cover_action_local),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                enabled = !isApplyingCover,
                placeholder = {
                    Text(
                        text = stringResource(R.string.reader_cover_search_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                enabled = !isApplyingCover
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.reader_search_clear)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                keyboardController?.hide()
                                triggerSearch(searchQuery, selectedSource, forceRefresh = true)
                            },
                            enabled = !isApplyingCover && searchQuery.isNotBlank()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.reader_cover_search_action)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        triggerSearch(searchQuery, selectedSource, forceRefresh = true)
                    }
                ),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (suggestedQueries.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(suggestedQueries, key = { it }) { chipQuery ->
                        SuggestionChip(
                            onClick = {
                                searchQuery = chipQuery
                                keyboardController?.hide()
                                triggerSearch(chipQuery, selectedSource)
                            },
                            enabled = !isApplyingCover,
                            label = {
                                Text(
                                    text = chipQuery,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                CoverSearchSource.entries.forEach { source ->
                    FilterChip(
                        selected = selectedSource == source,
                        onClick = {
                            if (selectedSource != source) {
                                selectedSource = source
                                triggerSearch(searchQuery, source)
                            }
                        },
                        enabled = !isApplyingCover,
                        label = { Text(text = stringResource(source.labelRes())) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 260.dp, max = 420.dp),
                contentAlignment = Alignment.Center
            ) {
                when (val state = searchUiState) {
                    is CoverSearchUiState.Idle,
                    is CoverSearchUiState.Loading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = stringResource(R.string.reader_cover_search_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is CoverSearchUiState.Error -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BrokenImage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = stringResource(R.string.reader_cover_search_error),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            FilledTonalButton(
                                onClick = { triggerSearch(searchQuery, selectedSource, forceRefresh = true) },
                                enabled = !isApplyingCover
                            ) {
                                Text(text = stringResource(R.string.reader_cover_search_retry))
                            }
                        }
                    }

                    is CoverSearchUiState.Success -> {
                        if (state.items.isEmpty()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SearchOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = stringResource(R.string.reader_cover_search_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.reader_cover_search_empty_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(state.items, key = { it.id }) { candidate ->
                                    RemoteCoverCandidateCard(
                                        candidate = candidate,
                                        isApplying = applyingCandidateId == candidate.id,
                                        enabled = !isApplyingCover,
                                        previewCache = previewBitmapCache,
                                        onLoadPreviewBytes = onLoadRemotePreviewBytes,
                                        onClick = { onSelectRemoteCandidate(candidate) }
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
private fun RemoteCoverCandidateCard(
    candidate: RemoteCoverCandidate,
    isApplying: Boolean,
    enabled: Boolean,
    previewCache: LruCache<String, ImageBitmap>,
    onLoadPreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onClick: () -> Unit
) {
    val previewState by produceState<PreviewLoadState>(
        initialValue = previewCache[candidate.thumbnailUrl]?.let { PreviewLoadState.Loaded(it) }
            ?: PreviewLoadState.Loading,
        key1 = candidate.thumbnailUrl
    ) {
        if (value is PreviewLoadState.Loaded) return@produceState
        val bitmap = withContext(Dispatchers.IO) {
            val bytes = onLoadPreviewBytes(candidate.thumbnailUrl, candidate.referer) ?: return@withContext null
            decodePreviewBitmap(bytes)?.also { decoded ->
                previewCache.put(candidate.thumbnailUrl, decoded)
            }
        }
        value = if (bitmap != null) {
            PreviewLoadState.Loaded(bitmap)
        } else {
            PreviewLoadState.Failed
        }
    }

    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    shape = shape
                ),
            contentAlignment = Alignment.Center
        ) {
            when (val state = previewState) {
                is PreviewLoadState.Loaded -> {
                    Image(
                        bitmap = state.bitmap,
                        contentDescription = candidate.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                is PreviewLoadState.Loading -> {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                }

                is PreviewLoadState.Failed -> {
                    Icon(
                        imageVector = Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (isApplying) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        Text(
            text = candidate.title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (!candidate.subtitle.isNullOrBlank()) {
            Text(
                text = candidate.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private sealed interface PreviewLoadState {
    data object Loading : PreviewLoadState
    data class Loaded(val bitmap: ImageBitmap) : PreviewLoadState
    data object Failed : PreviewLoadState
}

private fun CoverSearchSource.labelRes(): Int = when (this) {
    CoverSearchSource.Bangumi -> R.string.reader_cover_source_bangumi
    CoverSearchSource.GoogleBooks -> R.string.reader_cover_source_google_books
    CoverSearchSource.BingImages -> R.string.reader_cover_source_bing
}

private fun decodePreviewBitmap(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) return null

    var inSampleSize = 1
    if (h > PREVIEW_DECODE_REQ_HEIGHT || w > PREVIEW_DECODE_REQ_WIDTH) {
        val halfH = h / 2
        val halfW = w / 2
        while (inSampleSize > 0 &&
            (halfH / inSampleSize) >= PREVIEW_DECODE_REQ_HEIGHT &&
            (halfW / inSampleSize) >= PREVIEW_DECODE_REQ_WIDTH
        ) {
            inSampleSize *= 2
        }
    }
    val opts = BitmapFactory.Options().apply {
        this.inSampleSize = inSampleSize.coerceAtLeast(1)
        inPreferredConfig = android.graphics.Bitmap.Config.HARDWARE
    }
    return runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }.getOrNull() ?: runCatching {
        opts.inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }.getOrNull()
}
