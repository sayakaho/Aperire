package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.settings.ReaderTapAction
import com.dollchestra.aperire.domain.model.settings.ReadingSettings
import com.dollchestra.aperire.domain.model.settings.TapZoneLayout

/**
 * 阅读器点击热区几何数学判定引擎 (SSOT)。
 *
 * 接收归一化相对视口坐标 `[0f, 1f]` 与阅读偏好设置，输出抽象点击意图。
 * 纯 Kotlin 逻辑，零 UI / Compose 依赖。
 */
object ReaderTapZoneMath {

    const val DEFAULT_SIDE_ZONE_RATIO: Float = 0.30f
    const val DEFAULT_CENTER_ZONE_START_RATIO: Float = 0.30f
    const val DEFAULT_CENTER_ZONE_END_RATIO: Float = 0.70f

    const val EDGE_ZONE_LEFT_RATIO: Float = 0.15f
    const val EDGE_ZONE_RIGHT_RATIO: Float = 0.85f

    private const val GRID_COLUMNS: Int = 3

    /**
     * 依据视口归一化触摸坐标与阅读设置裁决点击行为意图。
     *
     * 对非有限浮点坐标安全回退为呼出控制栏；对自定义 3x3 网格分割线自动执行有序夹紧，防止逆序配置产生死区。
     */
    fun resolveTapActionByFraction(
        fractionX: Float,
        fractionY: Float,
        settings: ReadingSettings
    ): ReaderTapAction {
        if (!settings.tapSidesToTurn || !fractionX.isFinite() || !fractionY.isFinite()) {
            return ReaderTapAction.ToggleControls
        }

        val clampedX = fractionX.coerceIn(0f, 1f)
        val clampedY = fractionY.coerceIn(0f, 1f)

        val baseAction: ReaderTapAction = when (settings.tapZoneLayout) {
            TapZoneLayout.LeftRight -> {
                when {
                    clampedX < DEFAULT_CENTER_ZONE_START_RATIO -> ReaderTapAction.PrevPage
                    clampedX > DEFAULT_CENTER_ZONE_END_RATIO -> ReaderTapAction.NextPage
                    else -> ReaderTapAction.ToggleControls
                }
            }
            TapZoneLayout.UpDown -> {
                when {
                    clampedY < DEFAULT_CENTER_ZONE_START_RATIO -> ReaderTapAction.PrevPage
                    clampedY > DEFAULT_CENTER_ZONE_END_RATIO -> ReaderTapAction.NextPage
                    else -> ReaderTapAction.ToggleControls
                }
            }
            TapZoneLayout.EdgeOnly -> {
                when {
                    clampedX < EDGE_ZONE_LEFT_RATIO -> ReaderTapAction.PrevPage
                    clampedX > EDGE_ZONE_RIGHT_RATIO -> ReaderTapAction.NextPage
                    else -> ReaderTapAction.ToggleControls
                }
            }
            TapZoneLayout.Custom -> {
                val rawX1 = if (settings.customTapGridX1.isFinite()) settings.customTapGridX1.coerceIn(0f, 1f) else DEFAULT_CENTER_ZONE_START_RATIO
                val rawX2 = if (settings.customTapGridX2.isFinite()) settings.customTapGridX2.coerceIn(0f, 1f) else DEFAULT_CENTER_ZONE_END_RATIO
                val x1 = minOf(rawX1, rawX2)
                val x2 = maxOf(rawX1, rawX2)

                val rawY1 = if (settings.customTapGridY1.isFinite()) settings.customTapGridY1.coerceIn(0f, 1f) else DEFAULT_CENTER_ZONE_START_RATIO
                val rawY2 = if (settings.customTapGridY2.isFinite()) settings.customTapGridY2.coerceIn(0f, 1f) else DEFAULT_CENTER_ZONE_END_RATIO
                val y1 = minOf(rawY1, rawY2)
                val y2 = maxOf(rawY1, rawY2)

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
                val index = row * GRID_COLUMNS + col
                settings.customTapGridActions.getOrElse(index) { ReaderTapAction.ToggleControls }
            }
        }

        if (baseAction == ReaderTapAction.ToggleControls) {
            return ReaderTapAction.ToggleControls
        }

        if (settings.oneHandedMode) {
            return ReaderTapAction.NextPage
        }

        return if (settings.swapTapZones) {
            when (baseAction) {
                ReaderTapAction.PrevPage -> ReaderTapAction.NextPage
                ReaderTapAction.NextPage -> ReaderTapAction.PrevPage
                else -> baseAction
            }
        } else {
            baseAction
        }
    }
}
