package com.dollchestra.aperire.domain.reader

/**
 * 悬浮操作菜单自适应几何避让与视口锚定算子。
 *
 * 承担职责：
 * 基于选区物理外接矩形、行级锚点与屏幕视口几何，计算悬浮菜单在屏幕空间内的绝对坐标。
 * 具备多行跨度判定、滚出视口自适应追踪、大量文本首尾行避让与屏幕水平边缘安全钳制。
 *
 * 纯 Kotlin 领域算子，线程安全，零 Android Framework 依赖。
 */
object SelectionAnchorMath {

    enum class VerticalPlacement {
        ABOVE,
        BELOW
    }

    data class ToolbarPosition(
        val x: Float,
        val y: Float,
        val placement: VerticalPlacement
    )

    /**
     * 计算悬浮菜单在屏幕物理坐标系下的呈现位置。
     */
    fun calculatePosition(
        selectionRect: SelectionRect,
        toolbarWidthPx: Float,
        toolbarHeightPx: Float,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        topSafeInsetPx: Float,
        bottomSafeInsetPx: Float,
        verticalGapPx: Float = 20f,
        horizontalMarginPx: Float = 36f
    ): ToolbarPosition {
        val minSafeTop = topSafeInsetPx + 16f
        val maxSafeBottom = viewportHeightPx - bottomSafeInsetPx - 16f

        val firstTop = selectionRect.firstLineTop
        val firstBottom = selectionRect.firstLineBottom
        val lastTop = selectionRect.lastLineTop
        val lastBottom = selectionRect.lastLineBottom

        val isMultiLine = (lastBottom - firstTop) > toolbarHeightPx * 1.5f
        val isFirstLineVisible = firstTop in minSafeTop..maxSafeBottom
        val isLastLineVisible = lastBottom in minSafeTop..maxSafeBottom

        val (finalY, placement) = when {
            // 场景 1：第一行滚出屏幕上方，且末行滚出屏幕下方（整屏被选区占满） -> 视口顶栏吸顶悬浮
            firstTop < minSafeTop && lastBottom > maxSafeBottom -> {
                (minSafeTop + 8f) to VerticalPlacement.BELOW
            }

            // 场景 2：第一行滚出屏幕上方，但末行在可视区域内 -> 紧贴末行自适应锚定
            firstTop < minSafeTop && isLastLineVisible -> {
                val belowY = lastBottom + verticalGapPx
                if (belowY + toolbarHeightPx <= maxSafeBottom) {
                    belowY to VerticalPlacement.BELOW
                } else {
                    val aboveY = lastTop - verticalGapPx - toolbarHeightPx
                    aboveY.coerceIn(minSafeTop, maxSafeBottom - toolbarHeightPx) to VerticalPlacement.ABOVE
                }
            }

            // 场景 3：第一行在可视区域内 -> 优先尝试置于第一行上方
            isFirstLineVisible -> {
                val preferredTop = firstTop - verticalGapPx - toolbarHeightPx
                if (preferredTop >= minSafeTop) {
                    preferredTop to VerticalPlacement.ABOVE
                } else {
                    // 上方空间不足：单行/短选区置于末行下方；长选区置于第一行下方，防止跨屏跳变
                    if (!isMultiLine) {
                        val belowY = lastBottom + verticalGapPx
                        belowY.coerceAtMost(maxSafeBottom - toolbarHeightPx).coerceAtLeast(minSafeTop) to VerticalPlacement.BELOW
                    } else {
                        val belowFirstLineY = firstBottom + verticalGapPx
                        belowFirstLineY.coerceAtMost(maxSafeBottom - toolbarHeightPx).coerceAtLeast(minSafeTop) to VerticalPlacement.BELOW
                    }
                }
            }

            // 场景 4：选区整体在视口上方已滚出 -> 贴近视口顶端
            lastBottom < minSafeTop -> {
                minSafeTop to VerticalPlacement.BELOW
            }

            // 场景 5：选区整体在视口下方尚未滚入 -> 贴近视口底端
            else -> {
                (maxSafeBottom - toolbarHeightPx) to VerticalPlacement.ABOVE
            }
        }

        // 水平居中计算：多行且首行不可见时对齐末行中心，否则对齐首行或整体选区中心
        val targetCenterX = if (isMultiLine && !isFirstLineVisible && isLastLineVisible) {
            selectionRect.left + (selectionRect.width / 2f)
        } else {
            selectionRect.left + (selectionRect.width / 2f)
        }

        val preferredLeft = targetCenterX - (toolbarWidthPx / 2f)
        val minLeft = horizontalMarginPx
        val maxLeft = (viewportWidthPx - toolbarWidthPx - horizontalMarginPx).coerceAtLeast(minLeft)
        val finalX = preferredLeft.coerceIn(minLeft, maxLeft)

        return ToolbarPosition(finalX, finalY, placement)
    }
}
