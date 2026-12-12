package com.dollchestra.aperire.domain.reader

import com.dollchestra.aperire.domain.book.Chapter

/**
 * 路径与章节资源寻址计算：规范化文件路径、相对路径解析及章节与锚点匹配。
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

    fun resolveRelative(baseDir: String, relativePath: String): String {
        val trimmedRel = relativePath.trim()
        if (trimmedRel.isEmpty()) return normalizePath(baseDir)
        val trimmedBase = baseDir.trim()
        if (trimmedBase.isEmpty()) return normalizePath(trimmedRel)
        return normalizePath("$trimmedBase/$trimmedRel")
    }

    /**
     * 从虚拟域名 URL（`https://reader.aperire.local/books/{uuid}/...`）或站内绝对/相对路径剥离出归档内部相对路径。
     */
    fun extractBookArchivePath(urlOrPath: String): String {
        if (urlOrPath.startsWith("data:", ignoreCase = true)) return ""
        val withoutQueryOrHash = urlOrPath.substringBefore('?').substringBefore('#')
        val decoded = safeDecodeUrl(withoutQueryOrHash)
        val bookRelative = when {
            decoded.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true) -> {
                val afterOrigin = decoded.substring(READER_VIRTUAL_ORIGIN.length)
                if (afterOrigin.startsWith("books/", ignoreCase = true)) {
                    afterOrigin.substringAfter("books/", "").substringAfter('/', "")
                } else {
                    afterOrigin
                }
            }
            decoded.startsWith("/books/", ignoreCase = true) -> {
                decoded.substring("/books/".length).substringAfter('/', "")
            }
            else -> decoded
        }
        return normalizePath(bookRelative)
    }

    /**
     * 根据目标相对路径或带 `#` 锚点的 URL 在章节列表中定位目标章节。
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
            val exactMatch = chapters.find { ch ->
                val primary = ch.primaryResourcePath
                if (primary != null && matchesResourceWithAnchor(primary, normalizedFilePath, decodedAnchor)) {
                    true
                } else if (ch.resourcePath?.contains('|') == true) {
                    ch.resourcePaths.any { path -> matchesResourceWithAnchor(path, normalizedFilePath, decodedAnchor) }
                } else {
                    false
                }
            }
            if (exactMatch != null) return exactMatch
        }

        if (normalizedFilePath.isEmpty()) return null

        return chapters.find { ch ->
            val primary = ch.primaryResourcePath
            if (primary != null && matchesResourceBase(primary, normalizedFilePath)) {
                true
            } else if (ch.resourcePath?.contains('|') == true) {
                ch.resourcePaths.any { path -> matchesResourceBase(path, normalizedFilePath) }
            } else {
                false
            }
        }
    }

    private fun matchesResourceWithAnchor(
        resourcePath: String,
        normalizedFile: String,
        decodedAnchor: String
    ): Boolean {
        val hashIdx = resourcePath.indexOf('#')
        if (hashIdx == -1) return false
        val rawAnchor = resourcePath.substring(hashIdx + 1)
        val chAnchor = if (rawAnchor.contains('%')) safeDecodeUrl(rawAnchor).trim() else rawAnchor.trim()
        if (!chAnchor.equals(decodedAnchor, ignoreCase = true)) return false
        val rawBase = resourcePath.substring(0, hashIdx)
        if (rawBase.equals(normalizedFile, ignoreCase = true)) return true
        val chBase = normalizePath(safeDecodeUrl(rawBase))
        return chBase.equals(normalizedFile, ignoreCase = true)
    }

    private fun matchesResourceBase(resourcePath: String, normalizedFile: String): Boolean {
        if (resourcePath.equals(normalizedFile, ignoreCase = true)) return true
        val hashIdx = resourcePath.indexOf('#')
        val rawBase = if (hashIdx != -1) resourcePath.substring(0, hashIdx) else resourcePath
        if (rawBase.equals(normalizedFile, ignoreCase = true)) return true
        val chBase = normalizePath(safeDecodeUrl(rawBase))
        return chBase.equals(normalizedFile, ignoreCase = true)
    }

    /**
     * 容错 UTF-8 百分号解码：仅对合法 `%XX` 字节序列按 UTF-8 解码，保留孤立 `%` 与 `+` 原义。
     */
    fun safeDecodeUrl(path: String): String {
        if (!path.contains('%')) return path
        val len = path.length
        val sb = StringBuilder(len)
        var buf = ByteArray(minOf(len, 64))
        var i = 0
        while (i < len) {
            val c = path[i]
            if (c == '%' && i + 2 < len) {
                val h1 = hexDigitToInt(path[i + 1])
                val h2 = hexDigitToInt(path[i + 2])
                if (h1 >= 0 && h2 >= 0) {
                    var byteCount = 0
                    while (i + 2 < len && path[i] == '%') {
                        val d1 = hexDigitToInt(path[i + 1])
                        val d2 = hexDigitToInt(path[i + 2])
                        if (d1 < 0 || d2 < 0) break
                        if (byteCount >= buf.size) {
                            buf = buf.copyOf(buf.size * 2)
                        }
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

    /**
     * 对归档内部路径按 `/` 分段执行 RFC 3986 百分号编码，安全转义 `#`、`?`、`%`、空格及非 ASCII 字符。
     */
    fun encodePathSegments(path: String): String {
        val normalized = normalizePath(path)
        if (normalized.isEmpty()) return ""
        val sb = StringBuilder(normalized.length + 16)
        for (i in normalized.indices) {
            val ch = normalized[i]
            if (isSafeUriPathChar(ch)) {
                sb.append(ch)
            } else {
                val bytes = if (Character.isHighSurrogate(ch) && i + 1 < normalized.length && Character.isLowSurrogate(normalized[i + 1])) {
                    continue
                } else if (Character.isLowSurrogate(ch) && i > 0 && Character.isHighSurrogate(normalized[i - 1])) {
                    normalized.substring(i - 1, i + 1).toByteArray(Charsets.UTF_8)
                } else {
                    ch.toString().toByteArray(Charsets.UTF_8)
                }
                for (b in bytes) {
                    val unsigned = b.toInt() and 0xFF
                    sb.append('%')
                    sb.append(HEX_UPPER[unsigned ushr 4])
                    sb.append(HEX_UPPER[unsigned and 0x0F])
                }
            }
        }
        return sb.toString()
    }

    private fun isSafeUriPathChar(ch: Char): Boolean =
        ch in 'a'..'z' ||
            ch in 'A'..'Z' ||
            ch in '0'..'9' ||
            ch == '/' || ch == '-' || ch == '_' || ch == '.' || ch == '~' ||
            ch == '!' || ch == '$' || ch == '&' || ch == '(' || ch == ')' ||
            ch == '*' || ch == '+' || ch == ',' || ch == ';' || ch == '=' ||
            ch == ':' || ch == '@'

    private val HEX_UPPER = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'
    )
}
