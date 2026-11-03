package com.dollchestra.aperire.domain.book

import kotlinx.serialization.Serializable

private val CJK_COVER_MARKERS = arrayOf("封面", "表紙", "表纸")
private const val ASCII_COVER_MARKER = "cover"
private const val DEFAULT_COVER_TITLE = "封面"
private const val SYNTHETIC_COVER_NODE_ID = "toc_cover_0"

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

private fun Char.isAsciiLetter(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z'

private fun hasCoverMarker(text: String): Boolean {
    if (text.isEmpty()) return false
    for (marker in CJK_COVER_MARKERS) {
        if (text.contains(marker)) return true
    }
    var startIndex = 0
    val markerLen = ASCII_COVER_MARKER.length
    while (startIndex <= text.length - markerLen) {
        val matchIdx = text.indexOf(ASCII_COVER_MARKER, startIndex, ignoreCase = true)
        if (matchIdx == -1) break
        val leftBounded = matchIdx == 0 || !text[matchIdx - 1].isAsciiLetter()
        val endIdx = matchIdx + markerLen
        val rightBounded = endIdx == text.length || !text[endIdx].isAsciiLetter()
        if (leftBounded && rightBounded) return true
        startIndex = matchIdx + 1
    }
    return false
}

/**
 * 章节领域实体。
 *
 * [resourcePath] 在多卷合并时以 `|` 分隔；[isCover] 仅当索引为第 0 章且命中独立封面语义时成立。
 */
data class Chapter(
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long = 0L,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null
) {
    val resourcePaths: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        parseResourcePaths(resourcePath)
    }

    val primaryResourcePath: String
        get() = resourcePath?.let {
            val pipe = it.indexOf('|')
            if (pipe == -1) it.trim().ifEmpty { null } else it.substring(0, pipe).trim().ifEmpty { null }
        } ?: "chapter_${index}.html"

    val isCover: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
        index == 0 && (hasCoverMarker(title) || resourcePaths.any { hasCoverMarker(it) })
    }
}

/**
 * 树形分层大纲目录节点模型 (Table of Contents Node)。
 */
@Serializable
data class TocNode(
    val id: String,
    val title: String,
    val level: Int = 0,
    val targetChapterIndex: Int? = null,
    val targetAnchor: String? = null,
    val children: List<TocNode> = emptyList()
) {
    val hasChildren: Boolean
        get() = children.isNotEmpty()

    val isCategoryHeader: Boolean
        get() = targetChapterIndex == null && hasChildren

    val firstNavigableChapterIndex: Int?
        get() = targetChapterIndex ?: children.firstNotNullOfOrNull { it.firstNavigableChapterIndex }

    /**
     * 递归查找指定章节索引在当前子树下的有序祖先容器节点 ID 链条。
     */
    fun findAncestors(targetIndex: Int): List<String>? {
        val path = ArrayList<String>(4)
        return if (collectAncestors(targetIndex, path)) path else null
    }

    private fun collectAncestors(targetIndex: Int, path: ArrayList<String>): Boolean {
        if (children.isNotEmpty()) {
            path.add(id)
            for (child in children) {
                if (child.collectAncestors(targetIndex, path)) {
                    return true
                }
            }
            path.removeAt(path.size - 1)
        }
        return targetChapterIndex == targetIndex
    }
}

/**
 * 从顶级 [TocNode] 列表中查找包含目标章节索引的所有祖先节点 ID 集合。
 */
fun List<TocNode>.findAncestorsForChapter(chapterIndex: Int): Set<String> {
    for (node in this) {
        val ancestors = node.findAncestors(chapterIndex)
        if (ancestors != null) {
            return if (ancestors.isEmpty()) emptySet() else ancestors.toSet()
        }
    }
    return emptySet()
}

/**
 * 整合图书原始大纲目录树与底层物理章节列表，在物理首章为封面且未收录于大纲时自动前置合成封面节点。
 */
fun buildFullTocTree(
    bookTocTree: List<TocNode>,
    chapters: List<Chapter>,
    defaultCoverTitle: String = DEFAULT_COVER_TITLE
): List<TocNode> {
    val rawTocTree = bookTocTree.ifEmpty {
        chapters.map { ch ->
            TocNode(
                id = "ch_${ch.index}",
                title = ch.title,
                level = 0,
                targetChapterIndex = ch.index
            )
        }
    }

    val firstChapter = chapters.firstOrNull()
    val hasCoverChapter = firstChapter?.isCover == true
    val hasCoverInToc = hasCoverChapter && rawTocTree.any { it.findAncestors(0) != null }

    return if (hasCoverChapter && !hasCoverInToc) {
        listOf(
            TocNode(
                id = SYNTHETIC_COVER_NODE_ID,
                title = firstChapter.title.ifBlank { defaultCoverTitle },
                level = 0,
                targetChapterIndex = 0
            )
        ) + rawTocTree
    } else {
        rawTocTree
    }
}

/**
 * 中英文词素字数统计：
 * - 中日韩表意字（CJK）与假名：单字计 1；
 * - 连续拉丁字母/数字（含 2.0, don't, e-mail 等内部连接）：计 1 个词素；
 * - 纯空白符、控制符与独立标点分隔符不计入。
 */
object WordCounter {

    fun countWords(text: CharSequence?): Long {
        if (text == null || text.isEmpty()) return 0L

        var count = 0L
        var inWord = false
        val len = text.length

        for (i in 0 until len) {
            val c = text[i]
            when {
                c in '一'..'龥' || c in '㐀'..'䶿' || c in '぀'..'ヿ' ||
                    c == '〇' || c in '가'..'힯' || c in '豈'..'﫿' -> {
                    count++
                    inWord = false
                }
                c.isWordLetterOrDigit() -> {
                    if (!inWord) {
                        count++
                        inWord = true
                    }
                }
                inWord && (c == '.' || c == '\'' || c == '-' || c == '’') &&
                    i + 1 < len && text[i + 1].isWordLetterOrDigit() -> {
                    // 保持当前词素连续性
                }
                else -> {
                    inWord = false
                }
            }
        }
        return count
    }

    private fun Char.isWordLetterOrDigit(): Boolean =
        (this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9') || this.isLetterOrDigit()
}

