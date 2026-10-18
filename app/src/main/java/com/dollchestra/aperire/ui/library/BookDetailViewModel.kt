package com.dollchestra.aperire.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.model.Book
import com.dollchestra.aperire.domain.model.Chapter
import com.dollchestra.aperire.domain.model.ReadingProgress
import com.dollchestra.aperire.domain.model.TocNode
import com.dollchestra.aperire.domain.model.buildFullTocTree
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 图书元数据项的展示模型（Sealed Interface）。
 * 明确区分文本与标签胶囊流两种基础数据形态，URL/邮箱由展示层原生富文本链接自动识别。
 */
sealed interface BookDetailMetadataItem {
    val labelRes: Int

    /**
     * 纯文本展示项（支持次要弱化样式，包含链接/邮箱时由 UI 原生探测为超链接）
     */
    data class Text(
        override val labelRes: Int,
        val value: String,
        val isSecondary: Boolean = false
    ) : BookDetailMetadataItem

    /**
     * 标签胶囊列表项
     */
    data class Tags(
        override val labelRes: Int,
        val tags: List<String>
    ) : BookDetailMetadataItem
}

/**
 * 本地文件属性与沙箱信息展示项
 */
data class BookDetailFileItem(
    val labelRes: Int,
    val value: String
)

/**
 * 图书详情页 UI 视图状态
 */
data class BookDetailUiState(
    val isLoading: Boolean = true,
    val book: Book? = null,
    val metadataItems: List<BookDetailMetadataItem> = emptyList(),
    val fileItems: List<BookDetailFileItem> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val tocTree: List<TocNode> = emptyList(),
    val progress: ReadingProgress? = null,
    val bookmarkCount: Int = 0,
    val highlightCount: Int = 0,
    val isDescriptionExpanded: Boolean = false
)

class BookDetailViewModel(
    application: Application,
    val bookId: Long
) : AndroidViewModel(application) {

    private val repository = BookRepository(application)

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    fun loadData() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val book = repository.ensureBookMetadata(bookId)
            val chapters = repository.getChapters(bookId)
            val progress = repository.getProgress(bookId)
            val bookmarks = repository.getBookmarks(bookId).first()
            val highlights = repository.getHighlights(bookId).first()

            val metadataItems = book?.let { buildMetadataItems(it) }.orEmpty()
            val fileItems = book?.let { buildFileItems(getApplication(), it) }.orEmpty()
            val tocTree = book?.let { buildFullTocTree(it.tocTree, chapters) }.orEmpty()

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                book = book,
                metadataItems = metadataItems,
                fileItems = fileItems,
                chapters = chapters,
                tocTree = tocTree,
                progress = progress,
                bookmarkCount = bookmarks.size,
                highlightCount = highlights.size
            )
        }
    }

    fun toggleDescriptionExpanded() {
        _uiState.value = _uiState.value.copy(isDescriptionExpanded = !_uiState.value.isDescriptionExpanded)
    }

    fun resetProgress() {
        viewModelScope.launch {
            repository.saveProgress(
                ReadingProgress(
                    bookId = bookId,
                    chapterIndex = 0,
                    charOffset = 0,
                    chapterProgress = 0f,
                    progressPercent = 0f,
                    updatedAt = System.currentTimeMillis()
                )
            )
            val progress = repository.getProgress(bookId)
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
