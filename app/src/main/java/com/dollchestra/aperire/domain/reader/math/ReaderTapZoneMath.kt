package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.TapZoneLayout

/**
 * 阅读器点击热区几何数学判定引擎 (SSOT)
 *
 * 接收归一化相对坐标 (0f..1f) 与阅读设置，输出抽象点击意图 (PrevPage / NextPage / ToggleControls)。
 * 纯 Kotlin 逻辑，零 UI / Compose 依赖。
 */
object ReaderTapZoneMath {

    fun resolveTapActionByFraction(
        fractionX: Float,
        fractionY: Float,
        settings: ReadingSettings
    ): ReaderTapAction {
        if (!settings.tapSidesToTurn) {
            return ReaderTapAction.ToggleControls
        }

        val clampedX = fractionX.coerceIn(0f, 1f)
        val clampedY = fractionY.coerceIn(0f, 1f)

        val baseAction: ReaderTapAction = when (settings.tapZoneLayout) {
            TapZoneLayout.LeftRight -> {
                when {
                    clampedX < 0.30f -> ReaderTapAction.PrevPage
                    clampedX > 0.70f -> ReaderTapAction.NextPage
                    else -> ReaderTapAction.ToggleControls
                }
            }
            TapZoneLayout.UpDown -> {
                when {
                    clampedY < 0.30f -> ReaderTapAction.PrevPage
                    clampedY > 0.70f -> ReaderTapAction.NextPage
                    else -> ReaderTapAction.ToggleControls
                }
            }
            TapZoneLayout.EdgeOnly -> {
                when {
                    clampedX < 0.15f -> ReaderTapAction.PrevPage
                    clampedX > 0.85f -> ReaderTapAction.NextPage
                    else -> ReaderTapAction.ToggleControls
                }
            }
            TapZoneLayout.Custom -> {
                val x1 = settings.customTapGridX1
                val x2 = settings.customTapGridX2
                val y1 = settings.customTapGridY1
                val y2 = settings.customTapGridY2

                val col = when {
                    clampedX < x1 -> 0
                    clampedX < x2 -> 1
                    else -> 2
                }
                val row = when {
                    clampedY < y1 -> 0
                    clampedY < y2 -> 1
                    else -> 2
                }
                val index = row * 3 + col
                settings.customTapGridActions.getOrElse(index) { ReaderTapAction.ToggleControls }
            }
        }

        if (baseAction == ReaderTapAction.ToggleControls) {
            return ReaderTapAction.ToggleControls
        }

        // 单手模式：点击屏幕翻页热区统一翻向下一页；滑动返回上一页
        if (settings.oneHandedMode) {
            return ReaderTapAction.NextPage
        }

        // 交换翻页热区
        return if (settings.swapTapZones) {
            if (baseAction == ReaderTapAction.PrevPage) ReaderTapAction.NextPage else ReaderTapAction.PrevPage
        } else {
            baseAction
        }
    }
}
