package com.dollchestra.aperire.domain.model

import kotlinx.serialization.Serializable

/**
 * 树形分层大纲目录节点模型 (Table of Contents Node)。
 *
 * @property id 节点全局唯一标识符
 * @property title 目录章节标题
 * @property level 嵌套缩进层级（从 0 开始）
 * @property targetChapterIndex 点击导航的目标章节索引，若为纯分组卷容器则为 null
 * @property targetAnchor HTML 内嵌锚点 ID（例如 "#ch1_sec2"）
 * @property children 包含的子级目录节点列表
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
    /** 当前节点是否包含子节点 */
    val hasChildren: Boolean
        get() = children.isNotEmpty()

    /** 当前节点是否为无法直接跳转、仅作为分组容器的卷标题 */
    val isCategoryHeader: Boolean
        get() = targetChapterIndex == null && hasChildren

    /** 递归寻找当前节点及其子树中首个可导航定位的章节索引 */
    val firstNavigableChapterIndex: Int?
        get() = targetChapterIndex ?: children.firstNotNullOfOrNull { it.firstNavigableChapterIndex }

    /**
     * 递归查找指定章节索引在当前子树下的完整祖先节点 ID 链条。
     *
     * 优先深度遍历子节点，保证卷容器与首个子章节 targetChapterIndex 相同（如均为 0）时卷节点能被正确命中展开。
     * 采用回溯路径收集，消除递归过程中的中间集合分配。
     *
     * @param targetIndex 目标章节序号
     * @return 若命中则返回包含自身在内的有序祖先 ID 列表，未命中返回 null
     */
    fun findAncestors(targetIndex: Int): List<String>? {
        val path = ArrayList<String>()
        return if (collectAncestors(targetIndex, path)) path else null
    }

    private fun collectAncestors(targetIndex: Int, path: ArrayList<String>): Boolean {
        for (child in children) {
            path.add(id)
            if (child.collectAncestors(targetIndex, path)) {
                return true
            }
            path.removeAt(path.size - 1)
        }
        return targetChapterIndex == targetIndex
    }
}

/**
 * 从一组顶级 [TocNode] 根节点中查找包含目标章节索引的所有祖先节点 ID 集合。
 *
 * @param chapterIndex 目标章节序号
 * @return 命中的所有祖先节点 ID 集合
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

/**
 * 整合图书原始大纲目录树与底层章节物理列表，生成包含可选封面根节点的完整可用目录树。
 *
 * 若原大纲为空，以物理章节列表平铺降级兜底；若物理首章为封面但大纲中未收录，自动前置合成封面节点。
 *
 * @param bookTocTree 图书解析器产出的原始目录树
 * @param chapters 图书底层的物理章节列表
 * @return 聚合修正后的完整目录树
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
                id = "toc_cover_0",
                title = firstChapter.title.ifBlank { "封面" },
                level = 0,
                targetChapterIndex = 0
            )
        ) + rawTocTree
    } else {
        rawTocTree
    }
}
