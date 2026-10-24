package com.dollchestra.aperire.domain.reader

/**
 * 阅读器排版渲染引擎的核心富文本中间表示（IR, Intermediate Representation）。
 */
sealed interface ReaderBlock {

    /**
     * 富文本段落块。
     */
    data class Text(
        val content: String,
        val type: TextType = TextType.Paragraph,
        val textAlign: BlockTextAlign = BlockTextAlign.Start
    ) : ReaderBlock

    /**
     * 富文本插图块。
     */
    data class Image(
        val imageId: String,
        val altText: String? = null,
        val width: Int? = null,
        val height: Int? = null
    ) : ReaderBlock

    /**
     * 章节内部逻辑或视觉分割线块。
     */
    data object Divider : ReaderBlock
}

/**
 * 正文段落语义类型。
 */
enum class TextType {
    Title,
    Heading,
    Paragraph,
    Quote
}

/**
 * 正文文本对齐方式。
 */
enum class BlockTextAlign {
    Start,
    Center,
    End,
    Justify
}

/**
 * 依据字符偏移量从富文本块列表中提取指定长度的预览摘要纯文本 (Snippet)。
 */
fun List<ReaderBlock>.extractSnippet(charOffset: Int, maxLength: Int = 50): String? {
    if (charOffset < 0 || maxLength <= 0) return null
    var accumulatedOffset = 0
    for (block in this) {
        if (block is ReaderBlock.Text) {
            val content = block.content
            val blockLength = content.length
            if (charOffset in accumulatedOffset until (accumulatedOffset + blockLength)) {
                val relativeOffset = charOffset - accumulatedOffset
                var start = relativeOffset
                while (start < blockLength && content[start].isWhitespace()) {
                    start++
                }
                return if (start < blockLength) {
                    val end = minOf(blockLength, start + maxLength)
                    content.substring(start, end).trimEnd()
                } else {
                    content.trim().take(maxLength)
                }
            }
            accumulatedOffset += blockLength
        }
    }
    return null
}

/**
 * 离线文本分页测量引擎 (TextMeasurer Offline Paginator) 计算产出的单页物理渲染切片。
 */
data class ReaderPage(
    val chapterIndex: Int,
    val pageIndex: Int,
    val totalPagesInChapter: Int,
    val blocks: List<ReaderBlock>,
    val startCharOffset: Int,
    val endCharOffset: Int
)
