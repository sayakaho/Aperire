package com.dollchestra.aperire.ui.reader.canvas.txt

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.domain.model.ReaderBlock
import com.dollchestra.aperire.domain.model.ReaderPage
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.ReaderTextAlign
import com.dollchestra.aperire.domain.model.TextType
import com.dollchestra.aperire.ui.theme.toReaderFontFamily

/**
 * 文本排版分页计算所需的物理视口约束。
 *
 * @property containerWidthPx 可用排版容器像素宽度
 * @property containerHeightPx 可用排版容器像素高度
 * @property density 屏幕显示密度上下文 [Density]
 */
data class PaginatorConstraints(
    val containerWidthPx: Int,
    val containerHeightPx: Int,
    val density: Density
)

/**
 * TXT 纯文本离线分页与精确排版切片度量引擎。
 *
 * 承担职责：
 * 基于 Compose [TextMeasurer] 在内存中以行级精确度度量段落高宽，
 * 依据行距、字号、字重、段间距、首行缩进与断行规则，将章节抽象内容块（[ReaderBlock]）
 * 切片打包为可直接在水平 Pager 中翻阅的物理页面序列（[ReaderPage]）。
 * 边界声明：仅负责纯粹的离线度量计算，不负责绘制与手势监听。
 *
 * 属于 UI Canvas 辅助计算服务，无状态，线程安全。
 *
 * @param textMeasurer Compose 原生文本度量器 [TextMeasurer]
 */
class TextPaginator(
    private val textMeasurer: TextMeasurer
) {

    /**
     * 将指定章节的富文本内容块切片分页。
     *
     * @param chapterIndex 目标章节索引
     * @param blocks 章节内部的文本与结构块列表 [ReaderBlock]
     * @param constraints 容器尺寸与屏幕密度约束 [PaginatorConstraints]
     * @param settings 当前生效的排版偏好 [ReadingSettings]
     * @return 分割打包完成的离线阅读页面列表 [ReaderPage]
     */
    fun paginate(
        chapterIndex: Int,
        blocks: List<ReaderBlock>,
        constraints: PaginatorConstraints,
        settings: ReadingSettings
    ): List<ReaderPage> {
        val density = constraints.density.density
        val paragraphSpacingPx = (settings.paragraphSpacingDp * density).toInt()

        val usableWidth = constraints.containerWidthPx.coerceAtLeast(100)
        val maxPageHeight = constraints.containerHeightPx.coerceAtLeast(100)

        val pages = mutableListOf<ReaderPage>()
        var currentPageBlocks = mutableListOf<ReaderBlock>()
        var remainingHeight = maxPageHeight
        var pageStartCharOffset = 0
        var currentCharOffset = 0

        fun finishCurrentPage() {
            if (currentPageBlocks.isNotEmpty()) {
                pages.add(
                    ReaderPage(
                        chapterIndex = chapterIndex,
                        pageIndex = pages.size,
                        totalPagesInChapter = 0, // 稍后统一回填
                        blocks = currentPageBlocks.toList(),
                        startCharOffset = pageStartCharOffset,
                        endCharOffset = currentCharOffset
                    )
                )
                currentPageBlocks = mutableListOf()
                remainingHeight = maxPageHeight
                pageStartCharOffset = currentCharOffset
            }
        }

        val targetFamily = settings.fontPreset.toReaderFontFamily()
        val letterSpacing = settings.letterSpacingSp.sp

        fun getTextStyle(type: TextType, textAlign: ReaderTextAlign): TextStyle {
            val baseSp = settings.fontSizeSp
            val lineHeight = (baseSp * settings.lineHeightMultiplier).sp
            val align = when (textAlign) {
                ReaderTextAlign.Start -> TextAlign.Start
                ReaderTextAlign.Center -> TextAlign.Center
                ReaderTextAlign.End -> TextAlign.End
                ReaderTextAlign.Justify -> TextAlign.Justify
            }
            val effectiveAlign = if (settings.overrideBookLayout) {
                if (settings.textAlign == "left") TextAlign.Start else TextAlign.Justify
            } else {
                align
            }

            return when (type) {
                TextType.Title -> TextStyle(
                    fontFamily = targetFamily,
                    fontSize = (baseSp * 1.4f).sp,
                    lineHeight = (baseSp * 1.4f * 1.4f).sp,
                    fontWeight = FontWeight((settings.fontWeight + 300).coerceAtMost(900)),
                    letterSpacing = letterSpacing,
                    textAlign = effectiveAlign
                )
                TextType.Heading -> TextStyle(
                    fontFamily = targetFamily,
                    fontSize = (baseSp * 1.2f).sp,
                    lineHeight = (baseSp * 1.2f * 1.4f).sp,
                    fontWeight = FontWeight((settings.fontWeight + 200).coerceAtMost(900)),
                    letterSpacing = letterSpacing,
                    textAlign = effectiveAlign
                )
                TextType.Paragraph -> TextStyle(
                    fontFamily = targetFamily,
                    fontSize = baseSp.sp,
                    lineHeight = lineHeight,
                    fontWeight = FontWeight(settings.fontWeight),
                    letterSpacing = letterSpacing,
                    textAlign = effectiveAlign,
                    textIndent = if (settings.indentChars > 0f) TextIndent(firstLine = (baseSp * settings.indentChars).sp) else TextIndent.None
                )
                TextType.Quote -> TextStyle(
                    fontFamily = targetFamily,
                    fontSize = (baseSp * 0.95f).sp,
                    lineHeight = lineHeight,
                    fontWeight = FontWeight(settings.fontWeight),
                    letterSpacing = letterSpacing,
                    textAlign = effectiveAlign
                )
            }
        }

        for (block in blocks) {
            when (block) {
                is ReaderBlock.Text -> {
                    var remainingText = block.content
                    val textType = block.type
                    val textAlign = block.textAlign
                    val style = getTextStyle(textType, textAlign)

                    while (remainingText.isNotEmpty()) {
                        val textConstraints = Constraints(maxWidth = usableWidth)
                        val layoutResult = textMeasurer.measure(
                            text = remainingText,
                            style = style,
                            constraints = textConstraints
                        )

                        val textHeight = layoutResult.size.height

                        if (textHeight <= remainingHeight) {
                            currentPageBlocks.add(ReaderBlock.Text(remainingText, textType, textAlign))
                            remainingHeight -= (textHeight + paragraphSpacingPx)
                            currentCharOffset += remainingText.length
                            remainingText = ""
                        } else {
                            // 当前段落无法完整容纳，寻找最大截断行
                            var fittingLineIndex = -1
                            for (line in 0 until layoutResult.lineCount) {
                                val lineBottom = layoutResult.getLineBottom(line)
                                if (lineBottom <= remainingHeight) {
                                    fittingLineIndex = line
                                } else {
                                    break
                                }
                            }

                            if (fittingLineIndex >= 0) {
                                val rawBreakOffset = layoutResult.getLineEnd(fittingLineIndex, visibleEnd = true)
                                val breakOffset = if (rawBreakOffset <= 0) {
                                    layoutResult.getLineEnd(fittingLineIndex, visibleEnd = false).coerceAtLeast(1)
                                } else {
                                    rawBreakOffset
                                }
                                val fittingSlice = remainingText.substring(0, breakOffset)
                                currentPageBlocks.add(ReaderBlock.Text(fittingSlice, textType, textAlign))
                                currentCharOffset += breakOffset

                                val nextSlice = if (breakOffset < remainingText.length) {
                                    // 跳过换行符
                                    val startNext = if (remainingText[breakOffset] == '\n') breakOffset + 1 else breakOffset
                                    currentCharOffset += (startNext - breakOffset)
                                    remainingText.substring(startNext, remainingText.length)
                                } else {
                                    ""
                                }

                                finishCurrentPage()
                                remainingText = nextSlice
                            } else {
                                // 当前页剩余空间甚至连 1 行都放不下
                                if (currentPageBlocks.isNotEmpty()) {
                                    // 开启新页重试
                                    finishCurrentPage()
                                } else {
                                    // 极端情况：单行高度超过一整页，强制放入至少 1 行以防死循环
                                    val breakOffset = layoutResult.getLineEnd(0, visibleEnd = true).coerceAtLeast(1)
                                    val fittingSlice = remainingText.substring(0, breakOffset)
                                    currentPageBlocks.add(ReaderBlock.Text(fittingSlice, textType, textAlign))
                                    currentCharOffset += breakOffset

                                    val startNext = if (breakOffset < remainingText.length && remainingText[breakOffset] == '\n') {
                                        breakOffset + 1
                                    } else {
                                        breakOffset
                                    }
                                    remainingText = remainingText.substring(startNext.coerceAtMost(remainingText.length))
                                    finishCurrentPage()
                                }
                            }
                        }
                    }
                }

                is ReaderBlock.Image -> {
                    val imageHeightPx = if (block.width != null && block.height != null && block.width > 0 && block.height > 0) {
                        val proportionalHeight = (usableWidth.toFloat() * block.height / block.width).toInt()
                        proportionalHeight.coerceAtMost(maxPageHeight)
                    } else {
                        ((block.height ?: 300) * density).toInt().coerceAtMost(maxPageHeight)
                    }

                    // 如果图片过大（占据页面 75% 以上）或者剩余空间不足，开启新页展示
                    val isFullPageOrLarge = imageHeightPx >= (maxPageHeight * 0.75f).toInt()
                    if ((imageHeightPx > remainingHeight || isFullPageOrLarge) && currentPageBlocks.isNotEmpty()) {
                        finishCurrentPage()
                    }

                    currentPageBlocks.add(block)
                    remainingHeight -= (imageHeightPx + paragraphSpacingPx)

                    // 大插画或全屏插画独占当前页，避免下方挤入零碎断行文本
                    if (isFullPageOrLarge || remainingHeight < (maxPageHeight * 0.15f).toInt()) {
                        finishCurrentPage()
                    }
                }

                is ReaderBlock.Divider -> {
                    val dividerHeightPx = (16 * density).toInt()
                    if (dividerHeightPx > remainingHeight && currentPageBlocks.isNotEmpty()) {
                        finishCurrentPage()
                    }
                    currentPageBlocks.add(block)
                    remainingHeight -= (dividerHeightPx + paragraphSpacingPx)
                }
            }
        }

        // 提交最后一页
        finishCurrentPage()

        // 统一填充分页总数
        val totalCount = pages.size
        return pages.map { it.copy(totalPagesInChapter = totalCount) }
    }

    /**
     * 根据全局字符偏移量，在分页结果中检索其落入的目标页索引。
     *
     * @param pages 已完成切片分页的页面列表
     * @param charOffset 目标字符偏移量
     * @return 匹配的目标页面索引（0-based）
     */
    fun findPageIndexForOffset(pages: List<ReaderPage>, charOffset: Int): Int {
        if (pages.isEmpty()) return 0
        val target = pages.indexOfFirst { page ->
            charOffset >= page.startCharOffset && charOffset < page.endCharOffset
        }
        return if (target >= 0) target else (pages.size - 1).coerceAtLeast(0)
    }
}
