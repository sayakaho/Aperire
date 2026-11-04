package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.domain.reader.ChapterTitleVariant
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import android.net.Uri
import android.provider.OpenableColumns
import com.dollchestra.aperire.data.parser.font.OpenTypeParser
import com.dollchestra.aperire.domain.reader.CustomFontItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.readingSettingsStore(application)

    val settings: StateFlow<ReadingSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReadingSettings.DEFAULT
    )

    fun setPageMode(mode: PageMode) {
        viewModelScope.launch {
            settingsStore.updatePageMode(mode)
        }
    }

    fun setDampedPullSensitivity(sensitivity: DampedPullSensitivity) {
        viewModelScope.launch {
            settingsStore.updateDampedPullSensitivity(sensitivity)
        }
    }

    fun setPageTurnAnimation(animation: PageTurnAnimation) {
        viewModelScope.launch {
            settingsStore.updatePageTurnAnimation(animation)
        }
    }

    fun setScrollOverlapDp(overlapDp: Float) {
        viewModelScope.launch {
            settingsStore.updateScrollOverlapDp(overlapDp)
        }
    }

    fun setEdgeFadeMask(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateEdgeFadeMask(enabled)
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

    fun setCustomFontSpecimenText(text: String) {
        viewModelScope.launch {
            settingsStore.updateCustomFontSpecimenText(text)
        }
    }

    fun importCustomFont(uri: Uri, onResult: (success: Boolean, fontName: String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val contentResolver = context.contentResolver
            val uuid = java.util.UUID.randomUUID().toString().replace("-", "").take(12)

            var displayName: String? = null
            var fileSize: Long = 0L
            val queryCursor = runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            }.getOrNull()
            queryCursor?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx)
                }
            }
            val ext = displayName?.substringAfterLast('.', "")?.lowercase().takeIf { it in listOf("ttf", "otf", "woff", "woff2") } ?: "ttf"
            val fileName = "font_$uuid.$ext"

            val fontsDir = context.filesDir.resolve("fonts")
            if (!fontsDir.exists()) fontsDir.mkdirs()
            val targetFile = fontsDir.resolve(fileName)

            val copySuccess = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }.isSuccess

            if (!copySuccess || !targetFile.exists() || targetFile.length() == 0L) {
                targetFile.delete()
                withContext(Dispatchers.Main) {
                    onResult(false, null)
                }
                return@launch
            }

            val metadata = OpenTypeParser.parse(targetFile)
            val fontName = metadata.familyName ?: metadata.fullName ?: displayName?.substringBeforeLast('.') ?: "Custom Font"
            val fontId = "custom_$uuid"
            val item = CustomFontItem(
                id = fontId,
                name = fontName,
                fileName = fileName,
                fileSize = targetFile.length(),
                classification = metadata.classification,
                isVariable = metadata.isVariable,
                minWeight = metadata.minWeight,
                maxWeight = metadata.maxWeight,
                nativeWeight = metadata.nativeWeight
            )

            val updatedFonts = settings.value.customFonts + item
            settingsStore.updateCustomFonts(updatedFonts)
            settingsStore.updateFontPreset(fontId)

            withContext(Dispatchers.Main) {
                onResult(true, fontName)
            }
        }
    }

    fun deleteCustomFont(fontId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val currentFonts = settings.value.customFonts
            val target = currentFonts.find { it.id == fontId }
            if (target != null) {
                val file = context.filesDir.resolve("fonts").resolve(target.fileName)
                if (file.exists()) file.delete()
                val updatedFonts = currentFonts.filterNot { it.id == fontId }
                settingsStore.updateCustomFonts(updatedFonts)
                if (settings.value.fontPreset == fontId) {
                    settingsStore.updateFontPreset("system")
                }
            }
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

    fun notifyCustomCssChanged() {
        viewModelScope.launch {
            settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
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
