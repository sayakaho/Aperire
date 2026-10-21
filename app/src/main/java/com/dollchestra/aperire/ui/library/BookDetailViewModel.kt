package com.dollchestra.aperire.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.RepositoryProvider
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.model.buildFullTocTree
import com.dollchestra.aperire.ui.components.FlatTocItem
import com.dollchestra.aperire.ui.components.flattenAllNodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 图书元数据项的展示多态密封模型（[BookDetailMetadataItem]）。
 *
 * 划分纯文本项（[Text]）与标签胶囊流项（[Tags]），URL 与邮箱由 UI 原生探测为超链接。
 */
sealed interface BookDetailMetadataItem {
    val labelRes: Int

    /**
     * 纯文本展示项。
     *
     * @property labelRes 属性标签资源 ID
     * @property value 属性文本内容
     * @property isSecondary 是否作为次要属性弱化呈现
     */
    data class Text(
        override val labelRes: Int,
        val value: String,
        val isSecondary: Boolean = false
    ) : BookDetailMetadataItem

    /**
     * 标签胶囊列表项。
     *
     * @property labelRes 属性标签资源 ID
     * @property tags 标签字符串列表
     */
    data class Tags(
        override val labelRes: Int,
        val tags: List<String>
    ) : BookDetailMetadataItem
}

/**
 * 本地文件系统属性与应用沙箱存储信息展示项。
 *
 * @property labelRes 文件属性标签资源 ID
 * @property value 文件属性文本内容
 */
data class BookDetailFileItem(
    val labelRes: Int,
    val value: String
)

/**
 * 图书详情页 UI 视图状态契约。
 *
 * @property isLoading 是否正在进行全量元数据或目录查询
 * @property book 当前展示的图书领域实体
 * @property metadataItems 结构化图书元信息项列表
 * @property fileItems 文件系统属性条目列表
 * @property chapters 原始章节实体列表
 * @property tocTree 多叉树状目录结构
 * @property flatItems 扁平化目录展示条目列表
 * @property totalChapters 可导航的有效章节总数
 * @property progress 当前阅读进度快照实体
 * @property bookmarkCount 关联的书签总数
 * @property highlightCount 关联的划线高亮总数
 * @property isDescriptionExpanded 简介正文是否处于全文展开态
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
 * 图书详情页面的 ViewModel。
 *
 * 职责与业务边界：
 * - 负责加载单本书籍的完整元数据、章节列表、批注高亮统计与持久化阅读进度；
 * - 驱动树状目录扁平化计算、文件系统元数据提取与简介长文本折叠状态；
 * - 负责重置指定书籍的阅读进度与位置锚点；
 * - 不负责阅读器内部排版渲染或书架全局列表管理。
 *
 * 生命周期与托管约束：
 * - 依附于 [BookDetailRoute] 页面条目导航栈独立托管，通过自定义 Factory 注入初始缓存参数。
 *
 * 并发与线程安全模型：
 * - 在 `viewModelScope` 协程内调度，I/O 查询严格分发到 `Dispatchers.IO`，树状扁平计算分发到 `Dispatchers.Default`；
 * - 状态通过不可变 [StateFlow] 向上暴露。
 */
class BookDetailViewModel(
    application: Application,
    val bookId: Long,
    initialBook: Book? = BookRepository.getCachedBook(bookId),
    initialProgress: ReadingProgress? = BookRepository.getCachedProgress(bookId)
) : AndroidViewModel(application) {

    private val bookRepository = RepositoryProvider.bookRepository(application)
    private val annotationRepository = RepositoryProvider.annotationRepository(application)
    private val integrityHealer = RepositoryProvider.bookIntegrityHealer(application)

    private val _uiState = MutableStateFlow(
        run {
            val book = initialBook ?: BookRepository.getCachedBook(bookId)
            val cachedChapters = BookRepository.getCachedChapters(bookId).orEmpty()
            val progress = initialProgress ?: BookRepository.getCachedProgress(bookId)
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
                val loadedBook = integrityHealer.ensureBookMetadata(bookId)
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
 * 将字节大小格式化为易读的文件大小字符串（B / KB / MB）。
 */
private fun formatFileSize(size: Long): String {
    return when {
        size >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", size / (1024.0 * 1024.0))
        size >= 1024 -> String.format(Locale.US, "%.1f KB", size / 1024.0)
        else -> "$size B"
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

/**
 * 构建图书文件属性与沙箱存储相关的条目列表。
 */
private fun buildFileItems(application: Application, book: Book): List<BookDetailFileItem> {
    val formattedSize = formatFileSize(book.fileSize)
    val formattedWordCount = formatWordCount(application, book.wordCount)
    val formattedImportTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(book.createdAt))
    return buildList {
        add(BookDetailFileItem(R.string.book_detail_file_name, book.originalFileName.ifEmpty { book.title }))
        add(BookDetailFileItem(R.string.book_detail_file_format, book.format.uppercase()))
        add(BookDetailFileItem(R.string.book_detail_file_size, formattedSize))
        add(BookDetailFileItem(R.string.book_detail_word_count, formattedWordCount))
        add(BookDetailFileItem(R.string.book_detail_charset, book.charset))
        if (!book.fileHash.isNullOrBlank()) {
            add(BookDetailFileItem(R.string.book_detail_file_hash, book.fileHash))
        }
        add(BookDetailFileItem(R.string.book_detail_import_date, formattedImportTime))
        add(BookDetailFileItem(R.string.book_detail_sandbox_path, book.fileUri))
    }
}
