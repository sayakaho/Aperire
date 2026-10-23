package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.Chapter

/**
 * 路径与章节资源寻址纯领域数学工具 (SSOT)。
 *
 * 统一收拢 EPUB 规范化路径计算、相对路径寻址以及 HTML 内部锚点与章节实体的关联匹配算法。
 * 保持 100% 纯 Kotlin，零 Android Framework 与零 Compose 依赖。
 */
object ReaderPathMath {

    /**
     * 规范化文件路径：统一斜杠方向、处理相对路径中的 '.' 与 '..'，转为标准 UNIX 分隔符并剥离首部斜杠。
     *
     * 针对已规范路径提供零分配快速路径（Fast-path）。
     *
     * @param path 原始路径字符串
     * @return 消除冗余段落的标准规范化相对路径
     */
    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""

        if (!trimmed.contains('\\') &&
            !trimmed.startsWith('/') &&
            !trimmed.contains("//") &&
            !trimmed.contains("/.") &&
            !trimmed.startsWith("./") &&
            !trimmed.startsWith("../")
        ) {
            return trimmed
        }

        val clean = trimmed.replace('\\', '/').removePrefix("/")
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
     * 解析相对于基准目录的相对路径并返回规范化路径。
     *
     * @param baseDir 基准父目录路径
     * @param relativePath 目标相对路径
     * @return 合并规范化后的完整相对路径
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
     * 匹配优先级契约：
     * 1. 自动兼容 URL 百分号编码（如 %20）；
     * 2. 包含锚点时，优先完全匹配包含对应锚点的资源路径（如 'part1.xhtml#section2'）；
     * 3. 若未精准命中特定锚点，则回退匹配文件基准路径一致（忽略锚点）的章节；
     * 4. 不包含锚点时，直接比对文件基准路径。
     *
     * @param chapters 候选章节列表
     * @param targetPath 目标资源路径或带锚点 URL
     * @return 匹配命中的 [Chapter]；若完全未匹配则返回 null
     */
    fun findChapterByPathOrAnchor(
        chapters: List<Chapter>,
        targetPath: String
    ): Chapter? {
        val decoded = safeDecodeUrl(targetPath.trim())
        val normalizedFilePath = normalizePath(decoded.substringBefore('#'))
        val anchor = decoded.substringAfter('#', "")

        if (anchor.isNotEmpty()) {
            val targetExact = "$normalizedFilePath#$anchor"
            val exactMatch = chapters.find { ch ->
                ch.resourcePaths.any { path ->
                    val normChPath = normalizePath(path)
                    normChPath.equals(targetExact, ignoreCase = true) ||
                        safeDecodeUrl(normChPath).equals(targetExact, ignoreCase = true)
                }
            }
            if (exactMatch != null) return exactMatch
        }

        return chapters.find { ch ->
            ch.resourcePaths.any { path ->
                val normChPath = normalizePath(path)
                val base = normChPath.substringBefore('#')
                base.equals(normalizedFilePath, ignoreCase = true) ||
                    safeDecodeUrl(base).equals(normalizedFilePath, ignoreCase = true)
            }
        }
    }

    private fun safeDecodeUrl(path: String): String {
        if (!path.contains('%')) return path
        return try {
            val guarded = path.replace("+", "%2B")
            java.net.URLDecoder.decode(guarded, "UTF-8")
        } catch (_: Exception) {
            path
        }
    }
}
