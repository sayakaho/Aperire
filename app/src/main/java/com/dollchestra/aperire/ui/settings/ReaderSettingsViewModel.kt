package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.parser.font.OpenTypeParser
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.readingSettingsStore(application)

    private val _settings = MutableStateFlow(ReadingSettings.DEFAULT)
    val settings: StateFlow<ReadingSettings> = _settings.asStateFlow()

    private var typographyDebounceJob: Job? = null
    private var hasPendingTypographyCommit: Boolean = false

    private var controlsDebounceJob: Job? = null
    private var hasPendingControlsCommit: Boolean = false

    private var marginsDebounceJob: Job? = null
    private var hasPendingMarginsCommit: Boolean = false

    private var statusBarDebounceJob: Job? = null
    private var hasPendingStatusBarCommit: Boolean = false

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { diskSettings ->
                val current = _settings.value
                var merged = diskSettings

                if (hasPendingTypographyCommit) {
                    merged = merged.copy(
                        fontSizeSp = current.fontSizeSp,
                        fontWeight = current.fontWeight,
                        lineHeightMultiplier = current.lineHeightMultiplier,
                        paragraphSpacingDp = current.paragraphSpacingDp,
                        letterSpacingSp = current.letterSpacingSp,
                        wordSpacingSp = current.wordSpacingSp,
                        indentChars = current.indentChars
                    )
                }

                if (hasPendingControlsCommit) {
                    merged = merged.copy(
                        dampedPullSensitivity = current.dampedPullSensitivity,
                        scrollOverlapDp = current.scrollOverlapDp,
                        autoTurnIntervalSeconds = current.autoTurnIntervalSeconds
                    )
                }

                if (hasPendingMarginsCommit) {
                    merged = merged.copy(
                        pagePaddingTopDp = current.pagePaddingTopDp,
                        pagePaddingBottomDp = current.pagePaddingBottomDp,
                        pagePaddingLeftDp = current.pagePaddingLeftDp,
                        pagePaddingRightDp = current.pagePaddingRightDp
                    )
                }

                if (hasPendingStatusBarCommit) {
                    merged = merged.copy(
                        statusBarFontSizeSp = current.statusBarFontSizeSp,
                        standardPageCharCount = current.standardPageCharCount
                    )
                }

                _settings.value = merged
            }
        }
    }

    // =========================================================================
    // Typography 领域处理与双模持久化
    // =========================================================================

    fun onTypographyAction(action: TypographyAction) {
        when (action) {
            is TypographyAction.SetFontSizeSp -> updateTypographySlider { copy(fontSizeSp = action.sizeSp) }
            is TypographyAction.SetFontWeight -> updateTypographySlider { copy(fontWeight = action.weight) }
            is TypographyAction.SetLineHeightMultiplier -> updateTypographySlider { copy(lineHeightMultiplier = action.multiplier) }
            is TypographyAction.SetParagraphSpacingDp -> updateTypographySlider { copy(paragraphSpacingDp = action.spacingDp) }
            is TypographyAction.SetLetterSpacingSp -> updateTypographySlider { copy(letterSpacingSp = action.spacingSp) }
            is TypographyAction.SetWordSpacingSp -> updateTypographySlider { copy(wordSpacingSp = action.spacingSp) }
            is TypographyAction.SetIndentChars -> updateTypographySlider { copy(indentChars = action.chars) }
            TypographyAction.CommitTypographyChanges -> commitPendingTypography()

            is TypographyAction.ToggleOverrideBookFont -> {
                _settings.update { it.copy(overrideBookFont = action.enabled) }
                viewModelScope.launch { settingsStore.updateOverrideBookFont(action.enabled) }
            }
            is TypographyAction.ToggleOverrideBookLayout -> {
                _settings.update { it.copy(overrideBookLayout = action.enabled) }
                viewModelScope.launch { settingsStore.updateOverrideBookLayout(action.enabled) }
            }
            is TypographyAction.SetTextAlign -> {
                _settings.update { it.copy(textAlign = action.align) }
                viewModelScope.launch { settingsStore.updateTextAlign(action.align) }
            }
            is TypographyAction.ToggleHyphenation -> {
                _settings.update { it.copy(isHyphenationEnabled = action.enabled) }
                viewModelScope.launch { settingsStore.updateHyphenationEnabled(action.enabled) }
            }
            is TypographyAction.SetDisabledCssFilters -> {
                _settings.update { it.copy(disabledCssFilters = action.filters) }
                viewModelScope.launch { settingsStore.updateDisabledCssFilters(action.filters) }
            }
            TypographyAction.NavigateToCustomCss,
            TypographyAction.NavigateToFontSettings -> Unit
        }
    }

    private fun updateTypographySlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        hasPendingTypographyCommit = true
        typographyDebounceJob?.cancel()
        typographyDebounceJob = viewModelScope.launch {
            delay(300L)
            commitPendingTypography()
        }
    }

    fun commitPendingTypography() {
        typographyDebounceJob?.cancel()
        typographyDebounceJob = null
        if (!hasPendingTypographyCommit) return
        hasPendingTypographyCommit = false
        val current = _settings.value
        viewModelScope.launch {
            settingsStore.updateTypographySliderSettings(
                fontSizeSp = current.fontSizeSp,
                fontWeight = current.fontWeight,
                lineHeightMultiplier = current.lineHeightMultiplier,
                paragraphSpacingDp = current.paragraphSpacingDp,
                letterSpacingSp = current.letterSpacingSp,
                wordSpacingSp = current.wordSpacingSp,
                indentChars = current.indentChars
            )
        }
    }

    // =========================================================================
    // Controls 领域处理与双模持久化
    // =========================================================================

    fun onControlsAction(action: ControlsAction) {
        when (action) {
            is ControlsAction.SelectPageMode -> {
                _settings.update { it.copy(pageMode = action.mode) }
                viewModelScope.launch { settingsStore.updatePageMode(action.mode) }
            }
            is ControlsAction.SelectDampedPullSensitivity -> updateControlsSlider { copy(dampedPullSensitivity = action.sensitivity) }
            is ControlsAction.SelectPageTurnAnimation -> {
                _settings.update { it.copy(pageTurnAnimation = action.animation) }
                viewModelScope.launch { settingsStore.updatePageTurnAnimation(action.animation) }
            }
            is ControlsAction.SetScrollOverlapDp -> updateControlsSlider { copy(scrollOverlapDp = action.overlapDp) }
            is ControlsAction.ToggleEdgeFadeMask -> {
                _settings.update { it.copy(edgeFadeMask = action.enabled) }
                viewModelScope.launch { settingsStore.updateEdgeFadeMask(action.enabled) }
            }
            is ControlsAction.ToggleTapSidesToTurn -> {
                _settings.update { it.copy(tapSidesToTurn = action.enabled) }
                viewModelScope.launch { settingsStore.updateTapSidesToTurn(action.enabled) }
            }
            is ControlsAction.ToggleSwapTapZones -> {
                _settings.update { it.copy(swapTapZones = action.enabled) }
                viewModelScope.launch { settingsStore.updateSwapTapZones(action.enabled) }
            }
            is ControlsAction.ToggleOneHandedMode -> {
                _settings.update { it.copy(oneHandedMode = action.enabled) }
                viewModelScope.launch { settingsStore.updateOneHandedMode(action.enabled) }
            }
            is ControlsAction.SelectTapZoneLayout -> {
                _settings.update { it.copy(tapZoneLayout = action.layout) }
                viewModelScope.launch { settingsStore.updateTapZoneLayout(action.layout) }
            }
            is ControlsAction.SaveCustomTapGrid -> {
                _settings.update {
                    it.copy(
                        customTapGridX1 = action.x1,
                        customTapGridX2 = action.x2,
                        customTapGridY1 = action.y1,
                        customTapGridY2 = action.y2,
                        customTapGridActions = action.actions
                    )
                }
                viewModelScope.launch {
                    settingsStore.updateCustomTapGrid(
                        x1 = action.x1,
                        x2 = action.x2,
                        y1 = action.y1,
                        y2 = action.y2,
                        actions = action.actions
                    )
                }
            }
            is ControlsAction.ToggleAutoTurnEnabled -> {
                _settings.update { it.copy(autoTurnEnabled = action.enabled) }
                viewModelScope.launch { settingsStore.updateAutoTurnEnabled(action.enabled) }
            }
            is ControlsAction.SetAutoTurnIntervalSeconds -> updateControlsSlider { copy(autoTurnIntervalSeconds = action.seconds) }
            is ControlsAction.SelectDoubleTapAction -> {
                _settings.update { it.copy(doubleTapAction = action.action) }
                viewModelScope.launch { settingsStore.updateDoubleTapAction(action.action) }
            }
            is ControlsAction.ToggleVolumeKeyTurn -> {
                _settings.update { it.copy(volumeKeyTurn = action.enabled) }
                viewModelScope.launch { settingsStore.updateVolumeKeyTurn(action.enabled) }
            }
            is ControlsAction.ToggleReverseVolumeKeys -> {
                _settings.update { it.copy(reverseVolumeKeys = action.enabled) }
                viewModelScope.launch { settingsStore.updateReverseVolumeKeys(action.enabled) }
            }
            is ControlsAction.ToggleHapticFeedback -> {
                _settings.update { it.copy(hapticFeedback = action.enabled) }
                viewModelScope.launch { settingsStore.updateHapticFeedback(action.enabled) }
            }
            is ControlsAction.ToggleBoundaryHapticFeedback -> {
                _settings.update { it.copy(boundaryHapticFeedback = action.enabled) }
                viewModelScope.launch { settingsStore.updateBoundaryHapticFeedback(action.enabled) }
            }
            is ControlsAction.ToggleKeepScreenOn -> {
                _settings.update { it.copy(keepScreenOn = action.enabled) }
                viewModelScope.launch { settingsStore.updateKeepScreenOn(action.enabled) }
            }
            ControlsAction.CommitControlsChanges -> commitPendingControls()
        }
    }

    private fun updateControlsSlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        hasPendingControlsCommit = true
        controlsDebounceJob?.cancel()
        controlsDebounceJob = viewModelScope.launch {
            delay(300L)
            commitPendingControls()
        }
    }

    fun commitPendingControls() {
        controlsDebounceJob?.cancel()
        controlsDebounceJob = null
        if (!hasPendingControlsCommit) return
        hasPendingControlsCommit = false
        val current = _settings.value
        viewModelScope.launch {
            settingsStore.updateControlsSliderSettings(
                sensitivity = current.dampedPullSensitivity,
                overlapDp = current.scrollOverlapDp,
                autoTurnInterval = current.autoTurnIntervalSeconds
            )
        }
    }

    // =========================================================================
    // Page & Theme 领域处理与双模持久化
    // =========================================================================

    fun onPageThemeAction(action: PageThemeAction) {
        when (action) {
            is PageThemeAction.AddCustomTheme -> {
                val current = _settings.value.customThemes
                val updatedThemes = listOf(action.theme) + current
                _settings.update { it.copy(customThemes = updatedThemes, selectedThemeId = action.theme.id) }
                viewModelScope.launch {
                    settingsStore.updateCustomThemes(updatedThemes)
                    settingsStore.updateSelectedThemeId(action.theme.id)
                }
            }
            is PageThemeAction.SelectTheme -> {
                _settings.update { it.copy(selectedThemeId = action.themeId) }
                viewModelScope.launch { settingsStore.updateSelectedThemeId(action.themeId) }
            }
            is PageThemeAction.RenameCustomTheme -> {
                val updatedThemes = _settings.value.customThemes.map {
                    if (it.id == action.themeId) it.copy(name = action.newName) else it
                }
                _settings.update { it.copy(customThemes = updatedThemes) }
                viewModelScope.launch { settingsStore.updateCustomThemes(updatedThemes) }
            }
            is PageThemeAction.DeleteCustomTheme -> {
                val isCurrentSelected = _settings.value.selectedThemeId == action.themeId
                val updatedThemes = _settings.value.customThemes.filterNot { it.id == action.themeId }
                val newSelectedThemeId = if (isCurrentSelected) action.fallbackThemeId else _settings.value.selectedThemeId
                _settings.update { it.copy(customThemes = updatedThemes, selectedThemeId = newSelectedThemeId) }
                viewModelScope.launch {
                    settingsStore.updateCustomThemes(updatedThemes)
                    if (isCurrentSelected) {
                        settingsStore.updateSelectedThemeId(newSelectedThemeId)
                    }
                }
            }
            is PageThemeAction.UpdateThemeColors -> {
                val updatedThemes = _settings.value.customThemes.map {
                    if (it.id == action.themeId) {
                        it.copy(
                            lightBgHex = action.lightBg,
                            lightTextHex = action.lightText,
                            darkBgHex = action.darkBg,
                            darkTextHex = action.darkText
                        )
                    } else it
                }
                _settings.update { it.copy(customThemes = updatedThemes) }
                viewModelScope.launch {
                    settingsStore.updateThemeColors(
                        themeId = action.themeId,
                        lightBg = action.lightBg,
                        lightText = action.lightText,
                        darkBg = action.darkBg,
                        darkText = action.darkText
                    )
                }
            }
            is PageThemeAction.ToggleThemeFollowSystem -> {
                _settings.update { it.copy(themeFollowSystem = action.follow) }
                viewModelScope.launch { settingsStore.updateThemeFollowSystem(action.follow) }
            }
            is PageThemeAction.SetThemeManualDarkMode -> {
                _settings.update { it.copy(themeManualDarkMode = action.isDark) }
                viewModelScope.launch { settingsStore.updateThemeManualDarkMode(action.isDark) }
            }
            is PageThemeAction.SetMarginTopDp -> updateMarginsSlider { copy(pagePaddingTopDp = action.margin) }
            is PageThemeAction.SetMarginBottomDp -> updateMarginsSlider { copy(pagePaddingBottomDp = action.margin) }
            is PageThemeAction.SetMarginLeftDp -> updateMarginsSlider { copy(pagePaddingLeftDp = action.margin) }
            is PageThemeAction.SetMarginRightDp -> updateMarginsSlider { copy(pagePaddingRightDp = action.margin) }
            PageThemeAction.CommitPageMarginsChanges -> commitPendingMargins()
        }
    }

    private fun updateMarginsSlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        hasPendingMarginsCommit = true
        marginsDebounceJob?.cancel()
        marginsDebounceJob = viewModelScope.launch {
            delay(300L)
            commitPendingMargins()
        }
    }

    fun commitPendingMargins() {
        marginsDebounceJob?.cancel()
        marginsDebounceJob = null
        if (!hasPendingMarginsCommit) return
        hasPendingMarginsCommit = false
        val current = _settings.value
        viewModelScope.launch {
            settingsStore.updatePageMargins(
                top = current.pagePaddingTopDp,
                bottom = current.pagePaddingBottomDp,
                left = current.pagePaddingLeftDp,
                right = current.pagePaddingRightDp
            )
        }
    }

    // =========================================================================
    // StatusBar 领域处理与双模持久化
    // =========================================================================

    fun onStatusBarAction(action: StatusBarAction) {
        when (action) {
            is StatusBarAction.SetStatusBarSlot -> {
                _settings.update {
                    when (action.slot) {
                        StatusBarSlot.HeaderLeft -> it.copy(headerLeftComponent = action.component)
                        StatusBarSlot.HeaderCenter -> it.copy(headerCenterComponent = action.component)
                        StatusBarSlot.HeaderRight -> it.copy(headerRightComponent = action.component)
                        StatusBarSlot.FooterLeft -> it.copy(footerLeftComponent = action.component)
                        StatusBarSlot.FooterCenter -> it.copy(footerCenterComponent = action.component)
                        StatusBarSlot.FooterRight -> it.copy(footerRightComponent = action.component)
                    }
                }
                viewModelScope.launch { settingsStore.updateStatusBarSlot(action.slot, action.component) }
            }
            StatusBarAction.ResetStatusBarSettings -> {
                val default = ReadingSettings.DEFAULT
                _settings.update {
                    it.copy(
                        headerLeftComponent = default.headerLeftComponent,
                        headerCenterComponent = default.headerCenterComponent,
                        headerRightComponent = default.headerRightComponent,
                        footerLeftComponent = default.footerLeftComponent,
                        footerCenterComponent = default.footerCenterComponent,
                        footerRightComponent = default.footerRightComponent,
                        statusBarFontSizeSp = default.statusBarFontSizeSp,
                        statusBarDimmed = default.statusBarDimmed,
                        timeBatteryVariant = default.timeBatteryVariant,
                        chapterTitleVariant = default.chapterTitleVariant,
                        progressVariant = default.progressVariant,
                        standardPageCharCount = default.standardPageCharCount
                    )
                }
                viewModelScope.launch { settingsStore.resetStatusBarSettings() }
            }
            is StatusBarAction.SetChapterTitleVariant -> {
                _settings.update { it.copy(chapterTitleVariant = action.variant) }
                viewModelScope.launch { settingsStore.updateChapterTitleVariant(action.variant) }
            }
            is StatusBarAction.SetTimeBatteryVariant -> {
                _settings.update { it.copy(timeBatteryVariant = action.variant) }
                viewModelScope.launch { settingsStore.updateTimeBatteryVariant(action.variant) }
            }
            is StatusBarAction.SetProgressVariant -> {
                _settings.update { it.copy(progressVariant = action.variant) }
                viewModelScope.launch { settingsStore.updateProgressVariant(action.variant) }
            }
            is StatusBarAction.SetStandardPageCharCount -> updateStatusBarSlider { copy(standardPageCharCount = action.count) }
            is StatusBarAction.SetStatusBarFontSize -> updateStatusBarSlider { copy(statusBarFontSizeSp = action.fontSize) }
            is StatusBarAction.SetStatusBarDimmed -> {
                _settings.update { it.copy(statusBarDimmed = action.dimmed) }
                viewModelScope.launch { settingsStore.updateStatusBarDimmed(action.dimmed) }
            }
            StatusBarAction.CommitStatusBarChanges -> commitPendingStatusBar()
        }
    }

    private fun updateStatusBarSlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        hasPendingStatusBarCommit = true
        statusBarDebounceJob?.cancel()
        statusBarDebounceJob = viewModelScope.launch {
            delay(300L)
            commitPendingStatusBar()
        }
    }

    fun commitPendingStatusBar() {
        statusBarDebounceJob?.cancel()
        statusBarDebounceJob = null
        if (!hasPendingStatusBarCommit) return
        hasPendingStatusBarCommit = false
        val current = _settings.value
        viewModelScope.launch {
            settingsStore.updateStatusBarSliderSettings(
                fontSizeSp = current.statusBarFontSizeSp,
                standardPageCharCount = current.standardPageCharCount
            )
        }
    }

    // =========================================================================
    // 独立业务方法（自定义字体管理与 CSS 变更通知）
    // =========================================================================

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

    fun notifyCustomCssChanged() {
        viewModelScope.launch {
            settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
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

    override fun onCleared() {
        super.onCleared()
        if (hasPendingTypographyCommit) commitPendingTypography()
        if (hasPendingControlsCommit) commitPendingControls()
        if (hasPendingMarginsCommit) commitPendingMargins()
        if (hasPendingStatusBarCommit) commitPendingStatusBar()
    }
}
