package com.dollchestra.aperire.domain.model

/**
 * 阅读器排版渲染引擎的核心富文本中间表示（IR, Intermediate Representation）。
 *
 * 统一收拢 TXT 分页测量与 EPUB 原生解析后的内容块流，将异构书籍数据抽象为统一的数据管道输入。
 */
sealed interface ReaderBlock {

    /**
     * 富文本段落块。
     *
     * @property content 段落纯文本字符串
     * @property type 段落语义类型（标题、正文、引用等）
     * @property textAlign 对齐排版方式
     */
    data class Text(
        val content: String,
        val type: TextType = TextType.Paragraph,
        val textAlign: ReaderTextAlign = ReaderTextAlign.Start
    ) : ReaderBlock

    /**
     * 富文本插图块。
     *
     * @property imageId 图像在归档内的资源定位标识
     * @property altText 图片无障碍替代文本
     * @property width 预设物理宽度（像素）
     * @property height 预设物理高度（像素）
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
enum class ReaderTextAlign {
    Start,
    Center,
    End,
    Justify
}

/**
 * 依据字符偏移量从富文本块列表中提取指定长度的预览摘要纯文本 (Snippet)。
 *
 * @param charOffset 目标字符在章节内的绝对偏移量
 * @param maxLength 最大截取字符数，默认为 50
 * @return 截取出的纯文本片段；若偏移量超出正文范围则返回 null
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
