package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable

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
     * 递归查找指定 targetChapterIndex 的所有祖先节点 ID
     * 优先深层递归子节点，确保卷容器与首个子章节 targetChapterIndex 相同（如均为 0）时卷节点能被正确展开
     */
    fun findAncestors(targetIndex: Int): List<String>? {
        for (child in children) {
            val childAncestors = child.findAncestors(targetIndex)
            if (childAncestors != null) {
                return listOf(id) + childAncestors
            }
        }
        if (targetChapterIndex == targetIndex) {
            return emptyList()
        }
        return null
    }
}

/**
 * 从一组顶级 TocNode 中查找包含目标章节索引的所有祖先节点 ID 集合
 */
fun List<TocNode>.findAncestorsForChapter(chapterIndex: Int): Set<String> {
    val result = mutableSetOf<String>()
    for (node in this) {
        val ancestors = node.findAncestors(chapterIndex)
        if (ancestors != null) {
            result.addAll(ancestors)
            break
        }
    }
    return result
}
