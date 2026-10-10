package com.dollchestra.aperire.domain.model

sealed interface ReaderBlock {
    data class Text(
        val content: String,
        val type: TextType = TextType.Paragraph,
        val textAlign: ReaderTextAlign = ReaderTextAlign.Start
    ) : ReaderBlock

    data class Image(
        val imageId: String,
        val altText: String? = null,
        val width: Int? = null,
        val height: Int? = null
    ) : ReaderBlock

    data object Divider : ReaderBlock
}

enum class TextType {
    Title,
    Heading,
    Paragraph,
    Quote
}

enum class ReaderTextAlign {
    Start,
    Center,
    End,
    Justify
}

/**
 * 领域纯函数：根据字符偏移量从富文本块列表中提取指定长度的预览摘要 (Snippet)
 */
fun List<ReaderBlock>.extractSnippet(charOffset: Int, maxLength: Int = 50): String? {
    var accumulatedOffset = 0
    for (block in this) {
        if (block is ReaderBlock.Text) {
            val blockLength = block.content.length
            if (charOffset in accumulatedOffset until (accumulatedOffset + blockLength)) {
                val relativeOffset = (charOffset - accumulatedOffset).coerceIn(0, blockLength)
                val sub = block.content.substring(relativeOffset).trim()
                return if (sub.isNotBlank()) sub.take(maxLength) else block.content.take(maxLength)
            }
            accumulatedOffset += blockLength
        }
    }
    return null
}
