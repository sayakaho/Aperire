package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.Chapter

/**
 * 路径与章节资源寻址纯领域数学工具 (SSOT)
 *
 * 统一收拢 EPUB 规范化路径计算、相对路径寻址以及 HTML 内部锚点与章节实体的关联匹配算法。
 * 保持 100% 纯 Kotlin，零 Android Framework 与零 Compose 依赖。
 */
object ReaderPathMath {

    /**
     * 规范化路径：统一斜杠方向、处理相对路径中的 '.' 与 '..'，转为标准 UNIX 分隔符且去除首部斜杠。
     */
    fun normalizePath(path: String): String {
        val clean = path.replace('\\', '/').trim().removePrefix("/")
        val parts = clean.split('/')
        val stack = ArrayList<String>(parts.size)
        for (part in parts) {
            if (part.isEmpty() || part == ".") continue
            if (part == "..") {
                if (stack.isNotEmpty()) {
                    stack.removeAt(stack.size - 1)
                }
            } else {
                stack.add(part)
            }
        }
        return stack.joinToString("/")
    }

    /**
     * 解析相对于基准目录的相对路径并规范化。
     */
    fun resolveRelative(baseDir: String, relativePath: String): String {
        val cleanBase = baseDir.replace('\\', '/').trim().removePrefix("/")
        val cleanRel = relativePath.replace('\\', '/').trim().removePrefix("/")
        val combined = if (cleanBase.isEmpty()) cleanRel else "$cleanBase/$cleanRel"
        return normalizePath(combined)
    }

    /**
     * 根据目标相对路径或带有锚点 '#' 的 URL，在章节列表中精准匹配对应的目标章节。
     *
     * 匹配优先级：
     * 1. 包含锚点时，优先完全匹配包含对应锚点的资源路径（如 'part1.xhtml#section2'）；
     * 2. 若未精准命中特定锚点，则回退匹配文件基准路径相同（忽略锚点）的章节；
     * 3. 不包含锚点时，直接比对文件基准路径。
     */
    fun findChapterByPathOrAnchor(
        chapters: List<Chapter>,
        targetPath: String
    ): Chapter? {
        val clean = targetPath.trim()
        val normalizedFilePath = normalizePath(clean.substringBefore('#'))
        val anchor = clean.substringAfter('#', "")

        if (anchor.isNotEmpty()) {
            val targetExact = "$normalizedFilePath#$anchor"
            // 阶段一：优先精准匹配包含对应锚点的章节（如多卷分拆场景）
            val exactMatch = chapters.find { ch ->
                ch.resourcePaths.any { path ->
                    normalizePath(path).equals(targetExact, ignoreCase = true)
                }
            }
            if (exactMatch != null) return exactMatch
        }

        // 阶段二：回退匹配文件基准路径一致的章节
        return chapters.find { ch ->
            ch.resourcePaths.any { path ->
                normalizePath(path).substringBefore('#').equals(normalizedFilePath, ignoreCase = true)
            }
        }
    }
}
