package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.ReadingSettingsStore
import com.dollchestra.aperire.domain.model.DoubleTapAction
import com.dollchestra.aperire.domain.model.PageMode
import com.dollchestra.aperire.domain.model.PageTurnAnimation
import com.dollchestra.aperire.domain.model.DampedPullSensitivity
import com.dollchestra.aperire.domain.model.ReaderTapAction
import com.dollchestra.aperire.domain.model.ReadingSettings
import com.dollchestra.aperire.domain.model.TapZoneLayout
import com.dollchestra.aperire.domain.model.StatusBarComponent
import com.dollchestra.aperire.domain.model.StatusBarSlot
import com.dollchestra.aperire.domain.model.TimeBatteryVariant
import com.dollchestra.aperire.domain.model.ChapterTitleVariant
import com.dollchestra.aperire.domain.model.ProgressVariant
import com.dollchestra.aperire.domain.model.ReaderThemeItem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 阅读器偏好与排版控制设置页面的 ViewModel。
 *
 * 职责与业务边界：
 * - 响应式管理阅读器翻页模式（[PageMode]）、翻页动效（[PageTurnAnimation]）、阻尼下拉灵敏度；
 * - 管理字体、字号、字重、排版对齐、空行合并、简繁汉字转换以及 CSS 过滤器开关；
 * - 管理阅读状态栏九宫格槽位布局（[StatusBarSlot] 与 [StatusBarComponent]）；
 * - 管理预制与自定义阅读主题（[ReaderThemeItem]）、四向页边距及自动翻页等参数；
 * - 不负责阅读器即时渲染或特定书籍进度写盘（分别由 ReaderCanvas 与 ReaderViewModel 负责）。
 *
 * 生命周期与托管约束：
 * - 依附于 [ReaderSettingsRoute] 页面条目导航栈托管，或在阅读器底部抽屉中按需共享。
 *
 * 并发与线程安全模型：
 * - 在 `viewModelScope` 中调度写盘，底层 DataStore 保证并发写入的事务性与一致性。
 */
class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = ReadingSettingsStore(application)

    val settings: StateFlow<ReadingSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingSettings()
    )

    /**
     * 更新翻页模式。
     *
     * @param mode 目标翻页模式 [PageMode]
     */
    fun setPageMode(mode: PageMode) {
        viewModelScope.launch {
            settingsStore.updatePageMode(mode)
        }
    }

    /**
     * 更新阻尼下拉灵敏度。
     *
     * @param sensitivity 灵敏度枚举 [DampedPullSensitivity]
     */
    fun setDampedPullSensitivity(sensitivity: DampedPullSensitivity) {
        viewModelScope.launch {
            settingsStore.updateDampedPullSensitivity(sensitivity)
        }
    }

    /**
     * 更新仿真翻页动效类型。
     *
     * @param animation 动效类型 [PageTurnAnimation]
     */
    fun setPageTurnAnimation(animation: PageTurnAnimation) {
        viewModelScope.launch {
            settingsStore.updatePageTurnAnimation(animation)
        }
    }

    /**
     * 更新滚动模式下按键与轻触的重叠可视距离（单位：dp）。
     *
     * @param overlapDp 重叠距离
     */
    fun setScrollOverlapDp(overlapDp: Float) {
        viewModelScope.launch {
            settingsStore.updateScrollOverlapDp(overlapDp)
        }
    }

    /**
     * 更新是否开启滚动模式上下边缘渐变淡出消融遮罩。
     *
     * @param enabled 是否开启
     */
    fun setEdgeFadeMask(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateEdgeFadeMask(enabled)
        }
    }

    /**
     * 更新是否隐藏阅读器滚动条。
     *
     * @param hide 是否隐藏
     */
    fun setHideScrollBar(hide: Boolean) {
        viewModelScope.launch {
            settingsStore.updateHideScrollBar(hide)
        }
    }

    /**
     * 更新轻触屏幕边缘是否触发翻页。
     *
     * @param enabled 是否开启
     */
    fun setTapSidesToTurn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateTapSidesToTurn(enabled)
        }
    }

    /**
     * 更新是否对调左右轻触翻页区域。
     *
     * @param enabled 是否对调
     */
    fun setSwapTapZones(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateSwapTapZones(enabled)
        }
    }

    /**
     * 更新是否开启单手翻页模式。
     *
     * @param enabled 是否开启
     */
    fun setOneHandedMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateOneHandedMode(enabled)
        }
    }

    /**
     * 更新轻触热区预设布局。
     *
     * @param layout 热区布局枚举 [TapZoneLayout]
     */
    fun setTapZoneLayout(layout: TapZoneLayout) {
        viewModelScope.launch {
            settingsStore.updateTapZoneLayout(layout)
        }
    }

    /**
     * 更新自定义热区网格划分坐标线。
     *
     * @param x1 第一条垂直分割线（0.0 ~ 1.0）
     * @param x2 第二条垂直分割线（0.0 ~ 1.0）
     * @param y1 第一条水平分割线（0.0 ~ 1.0）
     * @param y2 第二条水平分割线（0.0 ~ 1.0）
     */
    fun setCustomTapGridLines(x1: Float, x2: Float, y1: Float, y2: Float) {
        viewModelScope.launch {
            settingsStore.updateCustomTapGridLines(x1, x2, y1, y2)
        }
    }

    /**
     * 更新自定义热区九宫格指定格子的轻触动作。
     *
     * @param index 格子索引（0..8）
     * @param action 目标轻触响应动作 [ReaderTapAction]
     */
    fun setCustomTapGridCellAction(index: Int, action: ReaderTapAction) {
        viewModelScope.launch {
            settingsStore.updateCustomTapGridCellAction(index, action)
        }
    }

    /**
     * 重置自定义热区九宫格至默认对称配置。
     */
    fun resetCustomTapGrid() {
        viewModelScope.launch {
            settingsStore.resetCustomTapGrid()
        }
    }

    /**
     * 更新是否开启定时自动翻页。
     *
     * @param enabled 是否开启
     */
    fun setAutoTurnEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateAutoTurnEnabled(enabled)
        }
    }

    /**
     * 更新定时自动翻页间隔物理秒数。
     *
     * @param seconds 间隔秒数
     */
    fun setAutoTurnIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsStore.updateAutoTurnIntervalSeconds(seconds)
        }
    }

    /**
     * 更新阅读器轻触屏幕双击响应行为。
     *
     * @param action 双击响应动作 [DoubleTapAction]
     */
    fun setDoubleTapAction(action: DoubleTapAction) {
        viewModelScope.launch {
            settingsStore.updateDoubleTapAction(action)
        }
    }

    /**
     * 更新是否允许使用物理音量键翻页。
     *
     * @param enabled 是否开启
     */
    fun setVolumeKeyTurn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateVolumeKeyTurn(enabled)
        }
    }

    /**
     * 更新音量键翻页方向是否反转。
     *
     * @param enabled 是否反转
     */
    fun setReverseVolumeKeys(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateReverseVolumeKeys(enabled)
        }
    }

    /**
     * 更新翻页时是否触发轻量触觉微震动。
     *
     * @param enabled 是否开启
     */
    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateHapticFeedback(enabled)
        }
    }

    /**
     * 更新滑至首末章边界时是否触发阻尼物理触觉反馈。
     *
     * @param enabled 是否开启
     */
    fun setBoundaryHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateBoundaryHapticFeedback(enabled)
        }
    }

    /**
     * 更新阅读时是否保持屏幕常亮不休眠。
     *
     * @param enabled 是否开启
     */
    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateKeepScreenOn(enabled)
        }
    }

    /**
     * 更新是否强制覆盖书籍内嵌字体设置。
     *
     * @param enabled 是否覆盖
     */
    fun setOverrideBookFont(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateOverrideBookFont(enabled)
        }
    }

    /**
     * 更新当前选中的字体预设标识。
     *
     * @param preset 字体预设名称
     */
    fun setFontPreset(preset: String) {
        viewModelScope.launch {
            settingsStore.updateFontPreset(preset)
        }
    }

    /**
     * 更新正文字号（单位：sp）。
     *
     * @param sizeSp 正文字号大小
     */
    fun setFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            settingsStore.updateFontSizeSp(sizeSp)
        }
    }

    /**
     * 更新正文字重粗细（100 ~ 900）。
     *
     * @param weight 字重数值
     */
    fun setFontWeight(weight: Int) {
        viewModelScope.launch {
            settingsStore.updateFontWeight(weight)
        }
    }

    /**
     * 更新是否强制覆盖书籍内嵌行高与段距排版样式。
     *
     * @param enabled 是否覆盖
     */
    fun setOverrideBookLayout(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateOverrideBookLayout(enabled)
        }
    }

    /**
     * 更新正文行高倍率系数。
     *
     * @param multiplier 行高倍率（如 1.6f）
     */
    fun setLineHeightMultiplier(multiplier: Float) {
        viewModelScope.launch {
            settingsStore.updateLineHeightMultiplier(multiplier)
        }
    }

    /**
     * 更新段间距（单位：dp）。
     *
     * @param spacingDp 段落垂直附加间距
     */
    fun setParagraphSpacingDp(spacingDp: Float) {
        viewModelScope.launch {
            settingsStore.updateParagraphSpacingDp(spacingDp)
        }
    }

    /**
     * 更新字间距（单位：sp）。
     *
     * @param spacingSp 字符水平附加间距
     */
    fun setLetterSpacingSp(spacingSp: Float) {
        viewModelScope.launch {
            settingsStore.updateLetterSpacingSp(spacingSp)
        }
    }

    /**
     * 更新词间距（单位：sp）。
     *
     * @param spacingSp 词语水平附加间距
     */
    fun setWordSpacingSp(spacingSp: Float) {
        viewModelScope.launch {
            settingsStore.updateWordSpacingSp(spacingSp)
        }
    }

    /**
     * 更新段首缩进字符数。
     *
     * @param chars 缩进字符数（如 2.0f）
     */
    fun setIndentChars(chars: Float) {
        viewModelScope.launch {
            settingsStore.updateIndentChars(chars)
        }
    }

    /**
     * 更新正文对齐方式（left / justify / center 等）。
     *
     * @param align CSS 对齐字符串
     */
    fun setTextAlign(align: String) {
        viewModelScope.launch {
            settingsStore.updateTextAlign(align)
        }
    }

    /**
     * 更新是否开启英文断词连字符（Hyphenation）。
     *
     * @param enabled 是否开启
     */
    fun setHyphenationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateHyphenationEnabled(enabled)
        }
    }

    /**
     * 更新被禁用的 CSS 样式过滤器集合。
     *
     * @param filters 禁用过滤项标识集合
     */
    fun setDisabledCssFilters(filters: Set<String>) {
        viewModelScope.launch {
            settingsStore.updateDisabledCssFilters(filters)
        }
    }

    /**
     * 更新简繁汉字转换偏好（0 原文 / 1 简体 / 2 繁体）。
     *
     * @param variant 汉字形态整型标识
     */
    fun setChineseVariant(variant: Int) {
        viewModelScope.launch {
            settingsStore.updateChineseVariant(variant)
        }
    }

    /**
     * 更新是否自动合并相邻的多余空行。
     *
     * @param enabled 是否开启
     */
    fun setMergeEmptyLinesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateMergeEmptyLinesEnabled(enabled)
        }
    }

    /**
     * 设置状态栏九宫格指定槽位展示的组件。
     *
     * @param slot 目标槽位 [StatusBarSlot]
     * @param component 目标组件 [StatusBarComponent]，为 null 时清空该槽位
     */
    fun setStatusBarSlot(slot: StatusBarSlot, component: StatusBarComponent?) {
        viewModelScope.launch {
            settingsStore.updateStatusBarSlot(slot, component)
        }
    }

    /**
     * 响应拖拽手势将组件分配、对调或移除出状态栏槽位。
     *
     * @param component 当前操作的目标组件
     * @param fromSlot 来源槽位（为 null 代表从组件工具箱拖入）
     * @param targetSlot 放置的目标槽位（为 null 代表拖出画板废弃）
     */
    fun assignComponentToSlot(
        component: StatusBarComponent,
        fromSlot: StatusBarSlot?,
        targetSlot: StatusBarSlot?
    ) {
        viewModelScope.launch {
            if (fromSlot == null) {
                // 从组件工具箱拖入槽位（允许组件在多个槽位重复使用）
                if (targetSlot != null) {
                    settingsStore.updateStatusBarSlot(targetSlot, component)
                }
            } else {
                // 从已有槽位拖出
                if (targetSlot == null) {
                    // 拖出画板：清空原槽位
                    settingsStore.updateStatusBarSlot(fromSlot, null)
                } else if (fromSlot != targetSlot) {
                    // 在两个槽位之间发生拖拽：将目标槽位现有的组件与原槽位进行对调 (Swap)
                    val currentOccupant = settings.value.getSlotComponent(targetSlot)
                    settingsStore.updateStatusBarSlot(fromSlot, currentOccupant)
                    settingsStore.updateStatusBarSlot(targetSlot, component)
                }
            }
        }
    }

    /**
     * 更新时间与电量组件的呈现样式变体。
     *
     * @param variant 时间电量样式 [TimeBatteryVariant]
     */
    fun setTimeBatteryVariant(variant: TimeBatteryVariant) {
        viewModelScope.launch {
            settingsStore.updateTimeBatteryVariant(variant)
        }
    }

    /**
     * 更新章节标题组件的呈现样式变体。
     *
     * @param variant 章节标题样式 [ChapterTitleVariant]
     */
    fun setChapterTitleVariant(variant: ChapterTitleVariant) {
        viewModelScope.launch {
            settingsStore.updateChapterTitleVariant(variant)
        }
    }

    /**
     * 更新阅读进度组件的呈现样式变体。
     *
     * @param variant 进度样式 [ProgressVariant]
     */
    fun setProgressVariant(variant: ProgressVariant) {
        viewModelScope.launch {
            settingsStore.updateProgressVariant(variant)
        }
    }

    /**
     * 更新分页计算标准页字数基准。
     *
     * @param count 单页标准字数
     */
    fun setStandardPageCharCount(count: Int) {
        viewModelScope.launch {
            settingsStore.updateStandardPageCharCount(count)
        }
    }

    /**
     * 更新阅读状态栏字体大小（单位：sp）。
     *
     * @param fontSizeSp 字号大小
     */
    fun setStatusBarFontSize(fontSizeSp: Float) {
        viewModelScope.launch {
            settingsStore.updateStatusBarFontSize(fontSizeSp)
        }
    }

    /**
     * 更新阅读状态栏是否开启半透明弱化显示。
     *
     * @param dimmed 是否开启弱化
     */
    fun setStatusBarDimmed(dimmed: Boolean) {
        viewModelScope.launch {
            settingsStore.updateStatusBarDimmed(dimmed)
        }
    }

    /**
     * 重置状态栏槽位与样式至出厂默认配置。
     */
    fun resetStatusBarSettings() {
        viewModelScope.launch {
            settingsStore.resetStatusBarSettings()
        }
    }

    /**
     * 更新当前激活选中的阅读主题 ID。
     *
     * @param themeId 目标主题唯一标识
     */
    fun setSelectedThemeId(themeId: String) {
        viewModelScope.launch {
            settingsStore.updateSelectedThemeId(themeId)
        }
    }

    /**
     * 新增自定义阅读主题并自动激活选中。
     *
     * @param theme 自定义主题实体 [ReaderThemeItem]
     */
    fun addCustomTheme(theme: ReaderThemeItem) {
        viewModelScope.launch {
            val current = settings.value.customThemes
            settingsStore.updateCustomThemes(listOf(theme) + current)
            settingsStore.updateSelectedThemeId(theme.id)
        }
    }

    /**
     * 删除指定自定义阅读主题。
     *
     * @param themeId 待删除主题 ID
     * @param fallbackThemeId 若被删除主题为当前活动主题，回退选中的默认主题 ID
     */
    fun deleteCustomTheme(themeId: String, fallbackThemeId: String = "parchment") {
        viewModelScope.launch {
            val current = settings.value.customThemes
            val updated = current.filterNot { it.id == themeId }
            settingsStore.updateCustomThemes(updated)
            if (settings.value.selectedThemeId == themeId) {
                settingsStore.updateSelectedThemeId(fallbackThemeId)
            }
        }
    }

    /**
     * 重命名自定义阅读主题。
     *
     * @param themeId 目标主题 ID
     * @param newName 新主题名称
     */
    fun renameCustomTheme(themeId: String, newName: String) {
        viewModelScope.launch {
            val current = settings.value.customThemes
            val updated = current.map {
                if (it.id == themeId) it.copy(name = newName) else it
            }
            settingsStore.updateCustomThemes(updated)
        }
    }

    /**
     * 更新指定自定义主题的浅色与深色背景及文本配色。
     *
     * @param themeId 目标主题 ID
     * @param lightBg 浅色模式背景 HEX
     * @param lightText 浅色模式文本 HEX
     * @param darkBg 深色模式背景 HEX
     * @param darkText 深色模式文本 HEX
     */
    fun updateThemeColors(
        themeId: String,
        lightBg: String,
        lightText: String,
        darkBg: String,
        darkText: String
    ) {
        viewModelScope.launch {
            settingsStore.updateThemeColors(themeId, lightBg, lightText, darkBg, darkText)
        }
    }

    /**
     * 更新阅读器主题是否跟随全局系统深浅色切换。
     *
     * @param follow 是否跟随系统
     */
    fun setThemeFollowSystem(follow: Boolean) {
        viewModelScope.launch {
            settingsStore.updateThemeFollowSystem(follow)
        }
    }

    /**
     * 更新阅读器主题手动深浅色覆盖偏好。
     *
     * @param isDark 是否为手动深色模式
     */
    fun setThemeManualDarkMode(isDark: Boolean) {
        viewModelScope.launch {
            settingsStore.updateThemeManualDarkMode(isDark)
        }
    }

    /**
     * 批量更新页面四向安全边距（单位：dp）。
     *
     * @param top 顶边距
     * @param bottom 底边距
     * @param left 左边距
     * @param right 右边距
     */
    fun setPageMargins(top: Float, bottom: Float, left: Float, right: Float) {
        viewModelScope.launch {
            settingsStore.updatePageMargins(top, bottom, left, right)
        }
    }

    /**
     * 更新页面顶边距（单位：dp）。
     *
     * @param margin 顶边距
     */
    fun setMarginTopDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginTopDp(margin)
        }
    }

    /**
     * 更新页面底边距（单位：dp）。
     *
     * @param margin 底边距
     */
    fun setMarginBottomDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginBottomDp(margin)
        }
    }

    /**
     * 更新页面左边距（单位：dp）。
     *
     * @param margin 左边距
     */
    fun setMarginLeftDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginLeftDp(margin)
        }
    }

    /**
     * 更新页面右边距（单位：dp）。
     *
     * @param margin 右边距
     */
    fun setMarginRightDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginRightDp(margin)
        }
    }
}
