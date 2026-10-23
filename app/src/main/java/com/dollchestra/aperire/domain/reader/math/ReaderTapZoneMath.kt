package com.dollchestra.aperire.domain.reader.math

import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.TapZoneLayout

/**
 * 阅读器点击热区几何数学判定引擎 (SSOT)。
 *
 * 接收归一化相对视口坐标 [0f, 1f] 与阅读偏好设置，输出抽象点击意图 (PrevPage / NextPage / ToggleControls)。
 * 纯 Kotlin 逻辑，零 UI / Compose 依赖。
 */
object ReaderTapZoneMath {

    /** 左右与上下分栏的默认边缘触发比例（小于 30% 翻上一页，大于 70% 翻下一页） */
    const val DEFAULT_SIDE_ZONE_RATIO = 0.30f
    const val DEFAULT_CENTER_ZONE_START_RATIO = 0.30f
    const val DEFAULT_CENTER_ZONE_END_RATIO = 0.70f

    /** 窄边模式触发阈值（两侧各占 15% 宽度，中间 70% 呼出菜单） */
    const val EDGE_ZONE_LEFT_RATIO = 0.15f
    const val EDGE_ZONE_RIGHT_RATIO = 0.85f

    /**
     * 依据视口归一化相对触摸坐标与阅读设置，裁决用户触发的点击行为意图。
     *
     * 决策流程：
     * 1. 若 [ReadingSettings.tapSidesToTurn] 为 false，所有点击直接视为切换控制坞显示；
     * 2. 将输入的 [fractionX] 与 [fractionY] 夹紧至 [0f, 1f] 合法视口区间；
     * 3. 依据 [ReadingSettings.tapZoneLayout] 划分几何矩形，解析出基础意图；
     * 4. 若为单手模式（[ReadingSettings.oneHandedMode]），两侧翻页热区统一映射为向后翻页；
     * 5. 若勾选翻页热区互换（[ReadingSettings.swapTapZones]），将 PrevPage 与 NextPage 对调输出。
     *
     * @param fractionX 触摸点横向相对于屏幕宽度的归一化比例 [0f, 1f]
     * @param fractionY 触摸点纵向相对于屏幕高度的归一化比例 [0f, 1f]
     * @param settings 当前生效的阅读交互配置模型
     * @return 经过单手模式与互换调整后的最终 [ReaderTapAction] 意图
     */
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
