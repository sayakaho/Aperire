package com.dollchestra.aperire.domain.model.book

import kotlinx.serialization.Serializable

private const val DEFAULT_COVER_TITLE = "封面"
private const val SYNTHETIC_COVER_NODE_ID = "toc_cover_0"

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
fun buildFullTocTree(bookTocTree: List<TocNode>, chapters: List<Chapter>): List<TocNode> {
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
                title = firstChapter.title.ifBlank { DEFAULT_COVER_TITLE },
                level = 0,
                targetChapterIndex = 0
            )
        ) + rawTocTree
    } else {
        rawTocTree
    }
}
