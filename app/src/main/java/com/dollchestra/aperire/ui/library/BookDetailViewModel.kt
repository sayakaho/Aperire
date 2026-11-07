package com.dollchestra.aperire.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.buildFullTocTree
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.ui.components.FlatTocItem
import com.dollchestra.aperire.ui.components.flattenAllNodes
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

/**
 * 图书元数据项展示多态模型，划分纯文本项与标签胶囊流项。
 */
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

/**
 * 本地文件系统属性与应用沙箱存储信息展示项。
 */
data class BookDetailFileItem(
    val labelRes: Int,
    val value: String,
    val displayValue: String = value
)

/**
 * 图书详情页 UI 视图状态。
 */
data class BookDetailUiState(
    val isLoading: Boolean = true,
    val book: Book? = null,
    val metadataItems: List<BookDetailMetadataItem> = emptyList(),
    val fileItems: List<BookDetailFileItem> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val tocTree: List<TocNode> = emptyList(),
    val flatItems: List<FlatTocItem> = emptyList(),
    val totalChapters: Int = 0,
    val progress: ReadingProgress? = null,
    val bookmarkCount: Int = 0,
    val highlightCount: Int = 0,
    val isDescriptionExpanded: Boolean = false
)

private data class IoLoadedDetailData(
    val book: Book?,
    val chapters: List<Chapter>,
    val progress: ReadingProgress?,
    val bookmarkCount: Int,
    val highlightCount: Int
)

private data class ProcessedDetailData(
    val metadataItems: List<BookDetailMetadataItem>,
    val fileItems: List<BookDetailFileItem>,
    val tocTree: List<TocNode>,
    val flatItems: List<FlatTocItem>,
    val totalChapters: Int
)

/**
 * 图书详情页状态与交互 ViewModel，负责加载图书元数据、目录树与阅读进度。
 */
class BookDetailViewModel(
    application: Application,
    val bookId: Long,
    initialBook: Book? = null,
    initialProgress: ReadingProgress? = null
) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val annotationRepository = AppDataRegistry.annotationRepository(application)
    private val bookLibraryService = AppDataRegistry.bookLibraryService(application)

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
            BookDetailUiState(
                isLoading = book == null,
                book = book,
                metadataItems = book?.let { buildMetadataItems(it) }.orEmpty(),
                fileItems = book?.let { buildFileItems(application, it) }.orEmpty(),
                chapters = cachedChapters,
                tocTree = initialTree,
                flatItems = initialFlats,
                totalChapters = initialTotal,
                progress = progress
            )
        }
    )
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    /**
     * 触发异步加载书籍详情全量数据（元数据自愈保证、章节、阅读进度、书签与划线统计）。
     */
    fun loadData() {
        viewModelScope.launch {
            val current = _uiState.value
            if (current.book == null) {
                _uiState.value = current.copy(isLoading = true)
            }

            val app = getApplication<Application>()
            val (book, chapters, progress, bookmarkCount, highlightCount) = withContext(Dispatchers.IO) {
                val loadedBook = bookLibraryService.ensureBookMetadata(bookId)
                val loadedChapters = bookRepository.getChapters(bookId)
                val loadedProgress = bookRepository.getProgress(bookId)
                val bCount = annotationRepository.getBookmarkCount(bookId)
                val hCount = annotationRepository.getHighlightCount(bookId)
                IoLoadedDetailData(loadedBook, loadedChapters, loadedProgress, bCount, hCount)
            }

            val processed = withContext(Dispatchers.Default) {
                val stateSnapshot = _uiState.value
                val reuseMetaAndFiles = stateSnapshot.book === book &&
                    stateSnapshot.metadataItems.isNotEmpty() &&
                    stateSnapshot.fileItems.isNotEmpty()
                val meta = if (reuseMetaAndFiles) {
                    stateSnapshot.metadataItems
                } else {
                    book?.let { buildMetadataItems(it) }.orEmpty()
                }
                val files = if (reuseMetaAndFiles) {
                    stateSnapshot.fileItems
                } else {
                    book?.let { buildFileItems(app, it) }.orEmpty()
                }
                val reuseToc = stateSnapshot.book === book &&
                    stateSnapshot.chapters === chapters &&
                    stateSnapshot.flatItems.isNotEmpty()
                val tree = if (reuseToc) {
                    stateSnapshot.tocTree
                } else {
                    book?.let { buildFullTocTree(it.tocTree, chapters) }.orEmpty()
                }
                val flats = if (reuseToc) {
                    stateSnapshot.flatItems
                } else {
                    flattenAllNodes(tree)
                }
                val total = if (reuseToc) {
                    stateSnapshot.totalChapters
                } else {
                    val navigableCount = flats.count { it.node.targetChapterIndex != null }
                    if (navigableCount > 0) navigableCount else flats.size
                }
                ProcessedDetailData(meta, files, tree, flats, total)
            }

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                book = book,
                metadataItems = processed.metadataItems,
                fileItems = processed.fileItems,
                chapters = chapters,
                tocTree = processed.tocTree,
                flatItems = processed.flatItems,
                totalChapters = processed.totalChapters,
                progress = progress,
                bookmarkCount = bookmarkCount,
                highlightCount = highlightCount
            )
        }
    }

    /**
     * 切换书籍简介正文的全文展开与收起状态。
     */
    fun toggleDescriptionExpanded() {
        _uiState.value = _uiState.value.copy(isDescriptionExpanded = !_uiState.value.isDescriptionExpanded)
    }

    /**
     * 重置当前书籍的阅读进度与位置记录至未读状态。
     */
    fun resetProgress() {
        viewModelScope.launch {
            bookRepository.resetProgress(bookId)
            val progress = bookRepository.getProgress(bookId)
            _uiState.value = _uiState.value.copy(progress = progress)
        }
    }
}

// =============================================================================
// 数据清洗与格式化纯函数（UI State 生产逻辑）
// =============================================================================

/**
 * 解析并构建图书元信息结构化条目列表。
 */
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

/**
 * 依据当前系统 Locale 动态解析语言代码的本地化显示名称（自适应全球语言）。
 *
 * 针对电子书中常见的双段式中文标签（zh-cn / zh-tw 等），预先补齐 BCP 47 标准中的 Script 维度（Hans / Hant），
 * 确保能够正确解析出“简体中文 / 繁体中文”的完整语言环境名称。
 */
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

/**
 * 将字数格式化为友好的本地化显示文本。
 * 中日文环境以“万字”为单位，英文环境以“k words”为单位。
 */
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

/**
 * 构建图书文件属性与沙箱存储相关的条目列表。
 */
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
