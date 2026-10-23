package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val tocJsonParser = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * 书籍插图元数据模型。
 *
 * @property path 归档内相对路径或文件 URI
 * @property chapterIndex 所属章节索引
 * @property chapterTitle 所属章节标题
 * @property alt 图片描述替代文本
 * @property width 图片像素宽度（若未测量则为 0）
 * @property height 图片像素高度（若未测量则为 0）
 * @property blockIndex 在章节富文本块流中的序号索引
 */
@Serializable
data class BookIllustration(
    val path: String,
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val alt: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val blockIndex: Int = 0
)

/**
 * 图书领域核心聚合根实体 (Domain Entity)。
 *
 * 保持纯 Kotlin 值对象设计，完全解耦 Android 框架与 Room 持久化注解。
 *
 * 属性隐性约束契约：
 * - [fileUri]：多态存储路径。沙盒副本书籍记录应用私有目录的绝对或相对路径；原位零拷贝引用书籍记录系统 SAF content:// URI。
 * - [fileHash]：快速内容指纹，由首尾各 64KB 与文件物理大小生成的 32 位 MD5 摘要，专用于秒级查重。
 * - [tocTree] / [illustrations]：延迟反序列化属性（采用 [LazyThreadSafetyMode.PUBLICATION] 线程安全模式），按需解析 JSON 文本。
 * - [createdAt] / [lastReadAt] / [fileLastModified]：统一为毫秒级物理绝对时间戳。
 */
data class Book(
    val id: Long = 0,
    val bookUuid: String = "",
    val title: String,
    val originalFileName: String = "",
    val sourceUri: String? = null,
    val fileHash: String? = null,
    val fileUri: String,
    val fileSize: Long,
    val format: String = BookFormat.TXT.extension,
    val charset: String,
    val totalChapters: Int,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val wordCount: Long = 0L,
    val originalTitle: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L,
    val fileLastModified: Long = 0L,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
) {
    val tocTree: List<TocNode> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (!tocJson.isNullOrEmpty()) {
            try {
                tocJsonParser.decodeFromString<List<TocNode>>(tocJson)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    val illustrations: List<BookIllustration> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (!illustrationsJson.isNullOrEmpty()) {
            try {
                tocJsonParser.decodeFromString<List<BookIllustration>>(illustrationsJson)
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }
}

/**
 * 图书伴生扩展清单，独立于书籍主表存储大文本 JSON（目录树、描述与插图清单）。
 */
data class BookManifest(
    val bookId: Long,
    val description: String? = null,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
)

private val COVER_TITLE_MARKERS = listOf("封面", "cover", "表紙", "表纸")

private fun parseResourcePaths(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    val pipeIndex = raw.indexOf('|')
    if (pipeIndex == -1) {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) emptyList() else listOf(trimmed)
    }
    val result = ArrayList<String>(4)
    var start = 0
    val len = raw.length
    while (start < len) {
        val nextPipe = raw.indexOf('|', start).let { if (it == -1) len else it }
        val segment = raw.substring(start, nextPipe).trim()
        if (segment.isNotEmpty()) {
            result.add(segment)
        }
        start = nextPipe + 1
    }
    return result
}

private fun hasCoverMarker(text: String): Boolean {
    for (marker in COVER_TITLE_MARKERS) {
        if (text.contains(marker, ignoreCase = true)) return true
    }
    return false
}

/**
 * 章节领域实体。
 *
 * @property startByteOffset 章节在源文件中的起始物理字节偏移（针对 TXT 快速随机 Seek）
 * @property byteLength 章节占用的物理字节跨度
 * @property resourcePath EPUB 内部相对资源路径，多卷拆分时以 '|' 分隔
 * @property charCount 章节包含的有效文本字符数，用于精准字数加权寻址
 * @property anchorId HTML 内嵌元素锚点标识（如 '#section-1'）
 */
data class Chapter(
    val id: Long = 0,
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long = 0L,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    /** 多卷合并章节中的所有子资源相对路径列表（构造时一次性固化计算） */
    val resourcePaths: List<String> = parseResourcePaths(resourcePath)

    /** 章节首选入口资源路径（构造时一次性固化计算） */
    val primaryResourcePath: String? = resourcePaths.firstOrNull()

    /**
     * 判断当前章节是否为封面章节（构造时一次性固化计算）。
     *
     * 判定契约为：索引必须为第 0 章，且标题或资源名中包含特定封面关键字。
     */
    val isCover: Boolean = index == 0 && (
        hasCoverMarker(title) || resourcePaths.any { hasCoverMarker(it) }
    )
}

/**
 * 书籍阅读进度双轨模型。
 *
 * 字段语义划分契约：
 * - [resumeChapterIndex] / [resumeCharOffset] / [resumeProgressPercent]：最后一次交互停留位置，用于下次打开时精确无缝续读；
 * - [readChapterIndex] / [readCharOffset] / [readProgressPercent]：实质阅读到达的最远进度，仅在连续阅读达标后推进，单调不减，用于书架与详情页的完成度统计。
 */
data class ReadingProgress(
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 自定义书架分类实体。
 */
data class Category(
    val id: Long = 0,
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 用户书签实体。
 *
 * @property globalCharOffset 全书全局累计字符偏移量，用于多卷排版跨章连续定位
 * @property snippet 截取的书签正文摘要预览
 */
data class Bookmark(
    val id: Long = 0,
    val bookmarkUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
    val globalCharOffset: Long = 0L,
    val resourcePath: String? = null,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 判断书签是否与指定章节与字符偏移在容差范围内命中匹配。
 *
 * @param targetChapterIndex 目标章节索引
 * @param targetCharOffset 目标字符绝对偏移量
 * @param threshold 允许的最大字符距离容差，默认为 100 字符
 * @return 若章节一致且字符偏移差值在阈值范围内返回 true，否则返回 false
 */
fun Bookmark.matchesOffset(
    targetChapterIndex: Int,
    targetCharOffset: Int,
    threshold: Int = 100,
    isEpub: Boolean = false
): Boolean {
    if (chapterIndex != targetChapterIndex) return false
    return if (isEpub) {
        charOffset == targetCharOffset
    } else {
        kotlin.math.abs(charOffset - targetCharOffset) < threshold
    }
}

/**
 * 用户划线批注实体。
 *
 * 上下文锚定遵循 W3C Web Annotation 规范：
 * 通过 [prefixText] 与 [suffixText] 保存划线前后的局部参照快照，
 * 配合 [FuzzyAnchoringEngine] 解决排版微调、简繁转换与断章重新计算时的划线错位。
 */
data class Highlight(
    val id: Long = 0,
    val highlightUuid: String = "",
    val bookId: Long,
    val chapterIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val globalStartCharOffset: Long = 0L,
    val globalEndCharOffset: Long = 0L,
    val prefixText: String = "",
    val suffixText: String = "",
    val selectedText: String,
    val note: String? = null,
    val styleType: Int = 0,
    val colorToken: Int = 1,
    val colorHex: String = "#FFEB3B",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * 待导入候选书籍文件描述模型。
 */
data class ImportCandidateBook(
    val uriString: String,
    val name: String,
    val size: Long,
    val isAlreadyInBookshelf: Boolean = false
)

/**
 * 待导入候选书籍目录分组模型。
 */
data class ImportCandidateGroup(
    val directoryName: String,
    val books: List<ImportCandidateBook>
)

/**
 * 导入确认弹窗 UI 状态载体。
 */
data class ImportConfirmState(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val standaloneBooks: List<ImportCandidateBook> = emptyList(),
    val groups: List<ImportCandidateGroup> = emptyList(),
    val initialSelectedCategoryIds: Set<Long> = emptySet(),
    val isSingleFileSource: Boolean = false
)

/**
 * 现有书库的多维防重特征索引集合。
 *
 * 聚合了外部源 URI、(文件名, 大小)、(标准化标题, 大小) 与快速 MD5 内容哈希。
 */
data class ExistingBookFingerprints(
    val sourceUris: Set<String> = emptySet(),
    val fileNamesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val titlesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val hashes: Set<String> = emptySet()
) {
    /**
     * 判断指定文件是否与库中已有书籍发生特征碰撞。
     *
     * @param uriString 外部 URI 字符串
     * @param name 文件名
     * @param size 文件物理字节大小
     * @return 若任意一项特征命中返回 true，否则返回 false
     */
    fun matches(uriString: String?, name: String, size: Long): Boolean {
        if (uriString != null && uriString in sourceUris) return true
        if (name to size in fileNamesAndSizes) return true
        val cleanName = name.substringBeforeLast('.').lowercase().trim()
        if (cleanName to size in titlesAndSizes) return true
        return false
    }
}
