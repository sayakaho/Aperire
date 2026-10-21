package com.dollchestra.aperire.domain.text

/**
 * 高性能中英文词素字数统计器。
 *
 * 统计规则：
 * - 中日韩表意字（CJK）与假名：每个字符计为 1 字；
 * - 连续拉丁字母 / 数字（含内部缩写与小数如 2.0, don't, e-mail）：计为 1 个词素（Word）；
 * - 纯空白符、控制符与独立标点分隔符不计入字数；
 * - 单循环、零临时对象分配，纯 CPU 密集型极速统计。
 */
object WordCounter {

    /**
     * 计算输入字符序列的有效词素总字数。
     *
     * @param text 待统计的字符序列（支持可空）
     * @return 统计得到的字数/词素总数，输入为 null 或空串时返回 0
     */
    fun countWords(text: CharSequence?): Long {
        if (text == null || text.isEmpty()) return 0L

        var count = 0L
        var inWord = false
        val len = text.length

        for (i in 0 until len) {
            val c = text[i]
            when {
                // CJK 统一表意文字及日韩假名
                c in '一'..'龥' || c in '㐀'..'䶿' || c in '぀'..'ヿ' -> {
                    count++
                    inWord = false
                }
                // 字母或数字构成词素
                Character.isLetterOrDigit(c) -> {
                    if (!inWord) {
                        count++
                        inWord = true
                    }
                }
                // 词素内部连接符（如 2.0, don't, e-mail），保持当前词素连续性
                inWord && (c == '.' || c == '\'' || c == '-' || c == '’') &&
                    i + 1 < len && Character.isLetterOrDigit(text[i + 1]) -> {
                    // 保持 inWord = true
                }
                else -> {
                    inWord = false
                }
            }
        }
        return count
    }
}
