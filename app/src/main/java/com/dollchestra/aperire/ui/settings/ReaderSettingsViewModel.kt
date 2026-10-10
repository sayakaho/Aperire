package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.datastore.ReadingSettingsStore
import com.dollchestra.aperire.domain.model.DoubleTapAction
import com.dollchestra.aperire.domain.model.PageMode
import com.dollchestra.aperire.domain.model.PageTurnAnimation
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

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = ReadingSettingsStore(application)

    val settings: StateFlow<ReadingSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingSettings()
    )

    fun setPageMode(mode: PageMode) {
        viewModelScope.launch {
            settingsStore.updatePageMode(mode)
        }
    }

    fun setPageTurnAnimation(animation: PageTurnAnimation) {
        viewModelScope.launch {
            settingsStore.updatePageTurnAnimation(animation)
        }
    }

    fun setIsolatedChapters(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateIsolatedChapters(enabled)
        }
    }

    fun setSelectedChapterDividerId(id: String) {
        viewModelScope.launch {
            settingsStore.updateSelectedChapterDividerId(id)
        }
    }

    fun addCustomChapterDivider(svg: String) {
        viewModelScope.launch {
            settingsStore.addCustomChapterDivider(svg)
        }
    }

    fun deleteCustomChapterDivider(id: String) {
        viewModelScope.launch {
            settingsStore.deleteCustomChapterDivider(id)
        }
    }

    fun setScrollOverlapDp(overlapDp: Float) {
        viewModelScope.launch {
            settingsStore.updateScrollOverlapDp(overlapDp)
        }
    }

    fun setHideScrollBar(hide: Boolean) {
        viewModelScope.launch {
            settingsStore.updateHideScrollBar(hide)
        }
    }

    fun setTapSidesToTurn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateTapSidesToTurn(enabled)
        }
    }

    fun setSwapTapZones(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateSwapTapZones(enabled)
        }
    }

    fun setOneHandedMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateOneHandedMode(enabled)
        }
    }

    fun setTapZoneLayout(layout: TapZoneLayout) {
        viewModelScope.launch {
            settingsStore.updateTapZoneLayout(layout)
        }
    }

    fun setCustomTapGridLines(x1: Float, x2: Float, y1: Float, y2: Float) {
        viewModelScope.launch {
            settingsStore.updateCustomTapGridLines(x1, x2, y1, y2)
        }
    }

    fun setCustomTapGridCellAction(index: Int, action: ReaderTapAction) {
        viewModelScope.launch {
            settingsStore.updateCustomTapGridCellAction(index, action)
        }
    }

    fun resetCustomTapGrid() {
        viewModelScope.launch {
            settingsStore.resetCustomTapGrid()
        }
    }

    fun setAutoTurnEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateAutoTurnEnabled(enabled)
        }
    }

    fun setAutoTurnIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsStore.updateAutoTurnIntervalSeconds(seconds)
        }
    }

    fun setDoubleTapAction(action: DoubleTapAction) {
        viewModelScope.launch {
            settingsStore.updateDoubleTapAction(action)
        }
    }

    fun setVolumeKeyTurn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateVolumeKeyTurn(enabled)
        }
    }

    fun setReverseVolumeKeys(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateReverseVolumeKeys(enabled)
        }
    }

    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateHapticFeedback(enabled)
        }
    }

    fun setBoundaryHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateBoundaryHapticFeedback(enabled)
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateKeepScreenOn(enabled)
        }
    }

    fun setOverrideBookFont(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateOverrideBookFont(enabled)
        }
    }

    fun setFontPreset(preset: String) {
        viewModelScope.launch {
            settingsStore.updateFontPreset(preset)
        }
    }

    fun setFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            settingsStore.updateFontSizeSp(sizeSp)
        }
    }

    fun setFontWeight(weight: Int) {
        viewModelScope.launch {
            settingsStore.updateFontWeight(weight)
        }
    }

    fun setOverrideBookLayout(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateOverrideBookLayout(enabled)
        }
    }

    fun setLineHeightMultiplier(multiplier: Float) {
        viewModelScope.launch {
            settingsStore.updateLineHeightMultiplier(multiplier)
        }
    }

    fun setParagraphSpacingDp(spacingDp: Float) {
        viewModelScope.launch {
            settingsStore.updateParagraphSpacingDp(spacingDp)
        }
    }

    fun setLetterSpacingSp(spacingSp: Float) {
        viewModelScope.launch {
            settingsStore.updateLetterSpacingSp(spacingSp)
        }
    }

    fun setWordSpacingSp(spacingSp: Float) {
        viewModelScope.launch {
            settingsStore.updateWordSpacingSp(spacingSp)
        }
    }

    fun setIndentChars(chars: Float) {
        viewModelScope.launch {
            settingsStore.updateIndentChars(chars)
        }
    }

    fun setTextAlign(align: String) {
        viewModelScope.launch {
            settingsStore.updateTextAlign(align)
        }
    }

    fun setHyphenationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateHyphenationEnabled(enabled)
        }
    }

    fun setDisabledCssFilters(filters: Set<String>) {
        viewModelScope.launch {
            settingsStore.updateDisabledCssFilters(filters)
        }
    }

    fun setChineseVariant(variant: Int) {
        viewModelScope.launch {
            settingsStore.updateChineseVariant(variant)
        }
    }

    fun setMergeEmptyLinesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateMergeEmptyLinesEnabled(enabled)
        }
    }

    fun setStatusBarSlot(slot: StatusBarSlot, component: StatusBarComponent?) {
        viewModelScope.launch {
            settingsStore.updateStatusBarSlot(slot, component)
        }
    }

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

    fun setTimeBatteryVariant(variant: TimeBatteryVariant) {
        viewModelScope.launch {
            settingsStore.updateTimeBatteryVariant(variant)
        }
    }

    fun setChapterTitleVariant(variant: ChapterTitleVariant) {
        viewModelScope.launch {
            settingsStore.updateChapterTitleVariant(variant)
        }
    }

    fun setProgressVariant(variant: ProgressVariant) {
        viewModelScope.launch {
            settingsStore.updateProgressVariant(variant)
        }
    }

    fun setStandardPageCharCount(count: Int) {
        viewModelScope.launch {
            settingsStore.updateStandardPageCharCount(count)
        }
    }

    fun setStatusBarFontSize(fontSizeSp: Float) {
        viewModelScope.launch {
            settingsStore.updateStatusBarFontSize(fontSizeSp)
        }
    }

    fun setStatusBarDimmed(dimmed: Boolean) {
        viewModelScope.launch {
            settingsStore.updateStatusBarDimmed(dimmed)
        }
    }

    fun resetStatusBarSettings() {
        viewModelScope.launch {
            settingsStore.resetStatusBarSettings()
        }
    }

    fun setSelectedThemeId(themeId: String) {
        viewModelScope.launch {
            settingsStore.updateSelectedThemeId(themeId)
        }
    }

    fun addCustomTheme(theme: ReaderThemeItem) {
        viewModelScope.launch {
            val current = settings.value.customThemes
            settingsStore.updateCustomThemes(listOf(theme) + current)
            settingsStore.updateSelectedThemeId(theme.id)
        }
    }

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

    fun renameCustomTheme(themeId: String, newName: String) {
        viewModelScope.launch {
            val current = settings.value.customThemes
            val updated = current.map {
                if (it.id == themeId) it.copy(name = newName) else it
            }
            settingsStore.updateCustomThemes(updated)
        }
    }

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

    fun setThemeFollowSystem(follow: Boolean) {
        viewModelScope.launch {
            settingsStore.updateThemeFollowSystem(follow)
        }
    }

    fun setThemeManualDarkMode(isDark: Boolean) {
        viewModelScope.launch {
            settingsStore.updateThemeManualDarkMode(isDark)
        }
    }

    fun setPageMargins(top: Float, bottom: Float, left: Float, right: Float) {
        viewModelScope.launch {
            settingsStore.updatePageMargins(top, bottom, left, right)
        }
    }

    fun setMarginTopDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginTopDp(margin)
        }
    }

    fun setMarginBottomDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginBottomDp(margin)
        }
    }

    fun setMarginLeftDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginLeftDp(margin)
        }
    }

    fun setMarginRightDp(margin: Float) {
        viewModelScope.launch {
            settingsStore.updateMarginRightDp(margin)
        }
    }
}
