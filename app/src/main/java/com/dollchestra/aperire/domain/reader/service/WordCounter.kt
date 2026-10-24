package com.dollchestra.aperire.domain.reader.service

/**
 * 中英文词素字数统计：
 * - 中日韩表意字（CJK）与假名：单字计 1；
 * - 连续拉丁字母/数字（含 2.0, don't, e-mail 等内部连接）：计 1 个词素；
 * - 纯空白符、控制符与独立标点分隔符不计入。
 */
object WordCounter {

    /**
     * 计算输入字符序列的有效词素总字数。
     */
    fun countWords(text: CharSequence?): Long {
        if (text == null || text.isEmpty()) return 0L

        var count = 0L
        var inWord = false
        val len = text.length

        for (i in 0 until len) {
            val c = text[i]
            when {
                // CJK 统一表意文字、汉字数字零及日韩字符
                c in '一'..'龥' || c in '㐀'..'䶿' || c in '぀'..'ヿ' ||
                    c == '〇' || c in '가'..'힯' || c in '豈'..'﫿' -> {
                    count++
                    inWord = false
                }
                // 字母或数字构成词素
                c.isWordLetterOrDigit() -> {
                    if (!inWord) {
                        count++
                        inWord = true
                    }
                }
                // 词素内部连接符（如 2.0, don't, e-mail），保持当前词素连续性
                inWord && (c == '.' || c == '\'' || c == '-' || c == '’') &&
                    i + 1 < len && text[i + 1].isWordLetterOrDigit() -> {
                    // 保持 inWord = true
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
