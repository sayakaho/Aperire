package com.dollchestra.aperire.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.buildFullTocTree
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.ui.components.book.FlatTocItem
import com.dollchestra.aperire.ui.components.book.flattenAllNodes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface BookDetailMetadataItem {
    val labelRes: Int

    data class Text(
        override val labelRes: Int,
        val value: String,
        val isSecondary: Boolean = false
    ) : BookDetailMetadataItem

    data class Tags(
        override val labelRes: Int,
        val tags: List<String>
    ) : BookDetailMetadataItem
}

data class BookDetailFileItem(
    val labelRes: Int,
    val value: String,
    val displayValue: String = value
)

sealed interface BookDetailLoadState {
    data object Loading : BookDetailLoadState

    data class Ready(
        val book: Book,
        val metadataItems: List<BookDetailMetadataItem> = emptyList(),
        val fileItems: List<BookDetailFileItem> = emptyList(),
        val chapters: List<Chapter> = emptyList(),
        val tocTree: List<TocNode> = emptyList(),
        val flatItems: List<FlatTocItem> = emptyList(),
        val totalChapters: Int = 0,
        val progress: ReadingProgress? = null,
        val bookmarkCount: Int = 0
    ) : BookDetailLoadState

    data class Error(val message: String) : BookDetailLoadState
}

data class BookDetailUiState(
    val loadState: BookDetailLoadState = BookDetailLoadState.Loading,
    val isDescriptionExpanded: Boolean = false
)

private data class IoLoadedDetailData(
    val book: Book?,
    val chapters: List<Chapter>,
    val progress: ReadingProgress?,
    val bookmarkCount: Int
)

private data class ProcessedDetailData(
    val metadataItems: List<BookDetailMetadataItem>,
    val fileItems: List<BookDetailFileItem>,
    val tocTree: List<TocNode>,
    val flatItems: List<FlatTocItem>,
    val totalChapters: Int
)

class BookDetailViewModel(
    application: Application,
    val bookId: Long,
    initialBook: Book? = null,
    initialProgress: ReadingProgress? = null,
    private val bookRepository: BookRepository = AppDataRegistry.bookRepository(application),
    private val annotationRepository: AnnotationRepository = AppDataRegistry.annotationRepository(application),
    private val bookLibraryService: BookLibraryService = AppDataRegistry.bookLibraryService(application),
    private val ensureMetadata: suspend (Long) -> Book? = bookLibraryService::ensureBookMetadata
) : AndroidViewModel(application) {

    companion object {
        fun provideFactory(application: Application, bookId: Long): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    BookDetailViewModel(application = application, bookId = bookId) as T
            }
    }

    private val _uiState = MutableStateFlow(
        run {
            val book = initialBook ?: bookRepository.peekBook(bookId)
            val cachedChapters = bookRepository.peekChapters(bookId).orEmpty()
            val progress = initialProgress ?: bookRepository.peekProgress(bookId)
            val initialTree = if (book != null && (cachedChapters.isNotEmpty() || book.tocTree.isNotEmpty())) {
                buildFullTocTree(book.tocTree, cachedChapters)
            } else {
                emptyList()
            }
            val initialFlats = if (initialTree.isNotEmpty()) flattenAllNodes(initialTree) else emptyList()
            val initialTotal = if (initialFlats.isNotEmpty()) {
                val navigableCount = initialFlats.count { it.node.targetChapterIndex != null }
                if (navigableCount > 0) navigableCount else initialFlats.size
            } else {
                book?.totalChapters ?: 0
            }
            val initialLoadState = if (book != null) {
                BookDetailLoadState.Ready(
                    book = book,
                    metadataItems = buildMetadataItems(book),
                    fileItems = buildFileItems(application, book),
                    chapters = cachedChapters,
                    tocTree = initialTree,
                    flatItems = initialFlats,
                    totalChapters = initialTotal,
                    progress = progress,
                    bookmarkCount = 0
                )
            } else {
                BookDetailLoadState.Loading
            }
            BookDetailUiState(
                loadState = initialLoadState,
                isDescriptionExpanded = false
            )
        }
    )
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    fun loadData() {
        viewModelScope.launch {
            val currentLoadState = _uiState.value.loadState
            if (currentLoadState !is BookDetailLoadState.Ready) {
                _uiState.value = _uiState.value.copy(loadState = BookDetailLoadState.Loading)
            }

            val app = getApplication<Application>()
            try {
                val (book, chapters, progress, bookmarkCount) = withContext(Dispatchers.IO) {
                    val loadedBook = ensureMetadata(bookId)
                    val loadedChapters = bookRepository.getChapters(bookId)
                    val loadedProgress = bookRepository.getProgress(bookId)
                    val bCount = annotationRepository.getBookmarkCount(bookId)
                    IoLoadedDetailData(loadedBook, loadedChapters, loadedProgress, bCount)
                }

                if (book == null) {
                    _uiState.value = _uiState.value.copy(
                        loadState = BookDetailLoadState.Error("Book not found")
                    )
                    return@launch
                }

                val processed = withContext(Dispatchers.Default) {
                    val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready
                    val reuseMetaAndFiles = currentReady?.book === book &&
                        currentReady.metadataItems.isNotEmpty() &&
                        currentReady.fileItems.isNotEmpty()
                    val meta = if (reuseMetaAndFiles && currentReady != null) {
                        currentReady.metadataItems
                    } else {
                        buildMetadataItems(book)
                    }
                    val files = if (reuseMetaAndFiles && currentReady != null) {
                        currentReady.fileItems
                    } else {
                        buildFileItems(app, book)
                    }
                    val reuseToc = currentReady?.book === book &&
                        currentReady.chapters === chapters &&
                        currentReady.flatItems.isNotEmpty()
                    val tree = if (reuseToc && currentReady != null) {
                        currentReady.tocTree
                    } else {
                        buildFullTocTree(book.tocTree, chapters)
                    }
                    val flats = if (reuseToc && currentReady != null) {
                        currentReady.flatItems
                    } else {
                        flattenAllNodes(tree)
                    }
                    val total = if (reuseToc && currentReady != null) {
                        currentReady.totalChapters
                    } else {
                        val navigableCount = flats.count { it.node.targetChapterIndex != null }
                        if (navigableCount > 0) navigableCount else flats.size
                    }
                    ProcessedDetailData(meta, files, tree, flats, total)
                }

                _uiState.value = _uiState.value.copy(
                    loadState = BookDetailLoadState.Ready(
                        book = book,
                        metadataItems = processed.metadataItems,
                        fileItems = processed.fileItems,
                        chapters = chapters,
                        tocTree = processed.tocTree,
                        flatItems = processed.flatItems,
                        totalChapters = processed.totalChapters,
                        progress = progress,
                        bookmarkCount = bookmarkCount
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    loadState = BookDetailLoadState.Error(e.message ?: "Failed to load book")
                )
            }
        }
    }

    fun toggleDescriptionExpanded() {
        _uiState.value = _uiState.value.copy(isDescriptionExpanded = !_uiState.value.isDescriptionExpanded)
    }

    fun resetProgress() {
        viewModelScope.launch {
            bookRepository.resetProgress(bookId)
            val progress = bookRepository.getProgress(bookId)
            val currentReady = _uiState.value.loadState as? BookDetailLoadState.Ready ?: return@launch
            _uiState.value = _uiState.value.copy(
                loadState = currentReady.copy(progress = progress)
            )
        }
    }
}

private fun buildMetadataItems(book: Book): List<BookDetailMetadataItem> {
    return buildList {
        if (!book.publisher.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_publisher, book.publisher))
        }
        if (!book.publishDate.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_publish_date, book.publishDate))
        }
        if (!book.extent.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_extent, book.extent))
        }
        if (!book.language.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_language, formatLanguageDisplayName(book.language)))
        }
        if (!book.isbn.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_isbn, book.isbn))
        }
        if (!book.sourceUrl.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_source_url, book.sourceUrl))
        }
        if (!book.subjects.isNullOrBlank()) {
            val tags = book.subjects.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (tags.isNotEmpty()) {
                add(BookDetailMetadataItem.Tags(R.string.book_detail_subjects, tags))
            }
        }
        if (!book.rights.isNullOrBlank()) {
            add(BookDetailMetadataItem.Text(R.string.book_detail_rights, book.rights, isSecondary = true))
        }
    }
}

private fun formatLanguageDisplayName(languageCode: String): String {
    val cleanCode = languageCode.trim().replace('_', '-')
    val normalizedTag = when (cleanCode.lowercase()) {
        "zh-cn" -> "zh-Hans-CN"
        "zh-tw" -> "zh-Hant-TW"
        "zh-hk" -> "zh-Hant-HK"
        "zh" -> "zh-Hans"
        else -> cleanCode
    }
    return try {
        val locale = Locale.forLanguageTag(normalizedTag)
        val displayName = locale.getDisplayName(Locale.getDefault())
        if (displayName.isNotBlank() && !displayName.equals(cleanCode, ignoreCase = true)) {
            displayName.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        } else {
            languageCode
        }
    } catch (_: Exception) {
        languageCode
    }
}

private fun formatWordCount(application: Application, count: Long): String {
    return when {
        count >= 10000 -> {
            val isCJK = Locale.getDefault().language in setOf("zh", "ja")
            val (divisor, resId) = if (isCJK) {
                10000.0 to R.string.book_detail_word_count_unit_k
            } else {
                1000.0 to R.string.book_detail_word_count_unit_k
            }
            application.getString(resId, count / divisor)
        }
        count > 0 -> application.getString(R.string.book_detail_word_count_unit, count)
        else -> "-"
    }
}

private val importDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    .withZone(ZoneId.systemDefault())

private fun buildFileItems(application: Application, book: Book): List<BookDetailFileItem> {
    val formattedSize = book.fileSize.formatFileSize()
    val formattedWordCount = formatWordCount(application, book.wordCount)
    val formattedImportTime = importDateTimeFormatter.format(Instant.ofEpochMilli(book.createdAt))
    return buildList {
        add(BookDetailFileItem(R.string.book_detail_file_name, book.originalFileName.ifEmpty { book.title }))
        add(BookDetailFileItem(R.string.book_detail_file_format, book.format.uppercase()))
        add(BookDetailFileItem(R.string.book_detail_file_size, formattedSize))
        add(BookDetailFileItem(R.string.book_detail_word_count, formattedWordCount))
        add(BookDetailFileItem(R.string.book_detail_charset, book.charset))
        if (!book.fileHash.isNullOrBlank()) {
            val shortHash = if (book.fileHash.length > 16) {
                "${book.fileHash.take(8)}...${book.fileHash.takeLast(8)}"
            } else {
                book.fileHash
            }
            add(BookDetailFileItem(R.string.book_detail_file_hash, book.fileHash, displayValue = shortHash))
        }
        add(BookDetailFileItem(R.string.book_detail_import_date, formattedImportTime))
        add(BookDetailFileItem(R.string.book_detail_sandbox_path, book.fileUri))
    }
}
