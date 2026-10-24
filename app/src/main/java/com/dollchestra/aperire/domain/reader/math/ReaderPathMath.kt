package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.book.Chapter

/**
 * 路径与章节资源寻址纯领域数学工具 (SSOT)。
 *
 * 统一收拢 EPUB 规范化路径计算、相对路径寻址以及 HTML 内部锚点与章节实体的关联匹配算法。
 * 保持 100% 纯 Kotlin，零 Android Framework 与零 Compose 依赖。
 */
object ReaderPathMath {

    /**
     * 规范化文件路径：统一斜杠方向、折叠相对跳跃 `.` 与 `..`、剥离首尾多余斜杠。
     * 对已处于规范形态的相对路径提供零分配快速返回路径。
     */
    fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return ""

        if (isAlreadyNormalized(trimmed)) {
            return trimmed
        }

        val clean = trimmed.replace('\\', '/')
        val stack = ArrayList<String>(8)
        var start = 0
        val len = clean.length
        while (start < len) {
            val nextSlash = clean.indexOf('/', start).let { if (it == -1) len else it }
            if (nextSlash > start) {
                val part = clean.substring(start, nextSlash)
                if (part == "..") {
                    if (stack.isNotEmpty()) {
                        stack.removeAt(stack.size - 1)
                    }
                } else if (part != ".") {
                    stack.add(part)
                }
            }
            start = nextSlash + 1
        }
        return stack.joinToString("/")
    }

    private fun isAlreadyNormalized(s: String): Boolean {
        if (s.startsWith('/') || s.endsWith('/') || s.startsWith("./") || s.startsWith("../")) {
            return false
        }
        for (i in s.indices) {
            val c = s[i]
            if (c == '\\') return false
            if (c == '/' && i + 1 < s.length) {
                val next = s[i + 1]
                if (next == '/' || next == '.') return false
            }
        }
        return true
    }

    /**
     * 解析相对于基准目录 [baseDir] 的相对路径 [relativePath] 并返回规范化路径。
     */
    fun resolveRelative(baseDir: String, relativePath: String): String {
        val cleanBase = baseDir.replace('\\', '/').trim().trim('/')
        val cleanRel = relativePath.replace('\\', '/').trim().removePrefix("/")
        if (cleanRel.isEmpty()) return normalizePath(cleanBase)
        val combined = if (cleanBase.isEmpty()) cleanRel else "$cleanBase/$cleanRel"
        return normalizePath(combined)
    }

    /**
     * 根据目标相对路径或带 `#` 锚点的 URL 在章节列表中定位目标章节。
     *
     * 包含锚点时优先精确匹配 `filePath#anchor`，未命中特定锚点时回退匹配基准文件路径。
     */
    fun findChapterByPathOrAnchor(
        chapters: List<Chapter>,
        targetPath: String
    ): Chapter? {
        if (chapters.isEmpty()) return null
        val rawTrimmed = targetPath.trim()
        if (rawTrimmed.isEmpty()) return null

        val rawBeforeHash = rawTrimmed.substringBefore('#').substringBefore('?')
        val rawAnchor = rawTrimmed.substringAfter('#', "").substringBefore('?')

        val normalizedFilePath = normalizePath(safeDecodeUrl(rawBeforeHash))
        val decodedAnchor = safeDecodeUrl(rawAnchor).trim()

        if (decodedAnchor.isNotEmpty()) {
            val targetExact = "$normalizedFilePath#$decodedAnchor"
            val exactMatch = chapters.find { ch ->
                val primary = ch.primaryResourcePath
                if (primary != null && matchesExactResourceWithAnchor(primary, targetExact)) {
                    true
                } else if (ch.resourcePath?.contains('|') == true) {
                    ch.resourcePaths.any { path -> matchesExactResourceWithAnchor(path, targetExact) }
                } else {
                    false
                }
            }
            if (exactMatch != null) return exactMatch
        }

        if (normalizedFilePath.isEmpty()) return null

        return chapters.find { ch ->
            val primary = ch.primaryResourcePath
            if (primary != null) {
                if (primary.equals(normalizedFilePath, ignoreCase = true)) {
                    return@find true
                }
                val primaryBase = normalizePath(safeDecodeUrl(primary.substringBefore('#')))
                if (primaryBase.equals(normalizedFilePath, ignoreCase = true)) {
                    return@find true
                }
            }
            if (ch.resourcePath?.contains('|') == true) {
                ch.resourcePaths.any { path ->
                    if (path.equals(normalizedFilePath, ignoreCase = true)) {
                        true
                    } else {
                        val chBase = normalizePath(safeDecodeUrl(path.substringBefore('#')))
                        chBase.equals(normalizedFilePath, ignoreCase = true)
                    }
                }
            } else {
                false
            }
        }
    }

    private fun matchesExactResourceWithAnchor(resourcePath: String, targetExact: String): Boolean {
        if (!resourcePath.contains('#')) return false
        if (resourcePath.equals(targetExact, ignoreCase = true)) return true
        val chBase = normalizePath(safeDecodeUrl(resourcePath.substringBefore('#')))
        val chAnchor = safeDecodeUrl(resourcePath.substringAfter('#', "")).trim()
        return "$chBase#$chAnchor".equals(targetExact, ignoreCase = true)
    }

    /**
     * 纯 Kotlin 容错 UTF-8 百分号解码器：仅对合法 `%XX` 十六进制字节序列按 UTF-8 解码，
     * 保留孤立 `%` 与 `+` 原义，彻底消除非法转义字符引发的异常中断。
     */
    private fun safeDecodeUrl(path: String): String {
        if (!path.contains('%')) return path
        val len = path.length
        val sb = StringBuilder(len)
        var byteBuffer: ByteArray? = null
        var i = 0
        while (i < len) {
            val c = path[i]
            if (c == '%' && i + 2 < len) {
                val h1 = hexDigitToInt(path[i + 1])
                val h2 = hexDigitToInt(path[i + 2])
                if (h1 >= 0 && h2 >= 0) {
                    val buf = byteBuffer ?: ByteArray(len).also { byteBuffer = it }
                    var byteCount = 0
                    while (i + 2 < len && path[i] == '%') {
                        val d1 = hexDigitToInt(path[i + 1])
                        val d2 = hexDigitToInt(path[i + 2])
                        if (d1 < 0 || d2 < 0) break
                        buf[byteCount++] = ((d1 shl 4) or d2).toByte()
                        i += 3
                    }
                    sb.append(buf.decodeToString(0, byteCount))
                    continue
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun hexDigitToInt(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
