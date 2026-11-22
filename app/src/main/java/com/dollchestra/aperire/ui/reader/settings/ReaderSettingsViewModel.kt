package com.dollchestra.aperire.ui.reader.settings

import android.app.Application
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.parser.font.OpenTypeParser
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.ChapterTitleVariant
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.ProgressVariant
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.StatusBarSlot
import com.dollchestra.aperire.domain.reader.TapZoneLayout
import com.dollchestra.aperire.domain.reader.TimeBatteryVariant
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.reader.evictReaderFontFamilyCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// region 1. 动作契约

sealed interface TypographyAction {
    data class ToggleOverrideBookFont(val enabled: Boolean) : TypographyAction
    data class SetFontSizeSp(val sizeSp: Float) : TypographyAction
    data class SetFontWeight(val weight: Int) : TypographyAction
    data class ToggleOverrideBookLayout(val enabled: Boolean) : TypographyAction
    data class SetLineHeightMultiplier(val multiplier: Float) : TypographyAction
    data class SetParagraphSpacingDp(val spacingDp: Float) : TypographyAction
    data class SetLetterSpacingSp(val spacingSp: Float) : TypographyAction
    data class SetWordSpacingSp(val spacingSp: Float) : TypographyAction
    data class SetIndentChars(val chars: Float) : TypographyAction
    data class SetTextAlign(val align: String) : TypographyAction
    data class ToggleHyphenation(val enabled: Boolean) : TypographyAction
    data class ToggleDisabledCssFilter(val filterName: String) : TypographyAction
    data object CommitTypographyChanges : TypographyAction
}

sealed interface ControlsAction {
    data class SelectPageMode(val mode: PageMode) : ControlsAction
    data class SelectDampedPullSensitivity(val sensitivity: DampedPullSensitivity) : ControlsAction
    data class SelectPageTurnAnimation(val animation: PageTurnAnimation) : ControlsAction
    data class SetScrollOverlapDp(val overlapDp: Float) : ControlsAction
    data class ToggleEdgeFadeMask(val enabled: Boolean) : ControlsAction
    data class ToggleTapSidesToTurn(val enabled: Boolean) : ControlsAction
    data class ToggleSwapTapZones(val enabled: Boolean) : ControlsAction
    data class ToggleOneHandedMode(val enabled: Boolean) : ControlsAction
    data class SelectTapZoneLayout(val layout: TapZoneLayout) : ControlsAction
    data class SaveCustomTapGrid(
        val x1: Float,
        val x2: Float,
        val y1: Float,
        val y2: Float,
        val actions: List<ReaderTapAction>
    ) : ControlsAction
    data class ToggleAutoTurnEnabled(val enabled: Boolean) : ControlsAction
    data class SetAutoTurnIntervalSeconds(val seconds: Int) : ControlsAction
    data class SelectDoubleTapAction(val action: DoubleTapAction) : ControlsAction
    data class ToggleVolumeKeyTurn(val enabled: Boolean) : ControlsAction
    data class ToggleReverseVolumeKeys(val enabled: Boolean) : ControlsAction
    data class ToggleHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleBoundaryHapticFeedback(val enabled: Boolean) : ControlsAction
    data class ToggleKeepScreenOn(val enabled: Boolean) : ControlsAction
    data object CommitControlsChanges : ControlsAction
}

sealed interface PageThemeAction {
    data class AddCustomTheme(val theme: ReaderThemeItem) : PageThemeAction
    data class SelectTheme(val themeId: String) : PageThemeAction
    data class RenameCustomTheme(val themeId: String, val newName: String) : PageThemeAction
    data class DeleteCustomTheme(val themeId: String, val fallbackThemeId: String) : PageThemeAction
    data class UpdateThemeColors(
        val themeId: String,
        val lightBg: String,
        val lightText: String,
        val darkBg: String,
        val darkText: String
    ) : PageThemeAction
    data class SelectThemeMode(val mode: DarkModePreference) : PageThemeAction
    data class SelectWritingMode(val writingMode: WritingMode) : PageThemeAction
    data class SetMarginTopDp(val margin: Float) : PageThemeAction
    data class SetMarginBottomDp(val margin: Float) : PageThemeAction
    data class SetMarginLeftDp(val margin: Float) : PageThemeAction
    data class SetMarginRightDp(val margin: Float) : PageThemeAction
    data object CommitPageMarginsChanges : PageThemeAction
    data class SetStatusBarSlot(val slot: StatusBarSlot, val component: StatusBarComponent?) : PageThemeAction
    data object ResetStatusBarSettings : PageThemeAction
    data class SetChapterTitleVariant(val variant: ChapterTitleVariant) : PageThemeAction
    data class SetTimeBatteryVariant(val variant: TimeBatteryVariant) : PageThemeAction
    data class SetProgressVariant(val variant: ProgressVariant) : PageThemeAction
    data class SetStandardPageCharCount(val count: Int) : PageThemeAction
    data class SetStatusBarFontSize(val fontSize: Float) : PageThemeAction
    data class SetStatusBarDimmed(val dimmed: Boolean) : PageThemeAction
    data object CommitStatusBarChanges : PageThemeAction
}

sealed interface CssSaveResult {
    data object Saved : CssSaveResult
    data object Reset : CssSaveResult
    data object Error : CssSaveResult
}

sealed interface FontImportEvent {
    data class Success(val fontName: String) : FontImportEvent
    data object Failed : FontImportEvent
}

// endregion

// region 2. 防抖持久化执行器

private class DebouncedCommitter(
    private val scope: CoroutineScope,
    private val flushScope: CoroutineScope,
    private val onFlush: suspend () -> Unit
) {
    private var epoch: Long = 0L
    private var committedEpoch: Long = 0L
    private var debounceJob: Job? = null
    private val mutex = Mutex()

    val hasPendingCommit: Boolean
        get() = epoch > committedEpoch

    fun schedule() {
        epoch++
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(300L)
            flushInternal()
        }
    }

    suspend fun flushInternal() {
        val targetEpoch = epoch
        if (targetEpoch <= committedEpoch) return

        withContext(NonCancellable) {
            mutex.withLock {
                if (targetEpoch <= committedEpoch) return@withLock
                onFlush()
                committedEpoch = maxOf(committedEpoch, targetEpoch)
            }
        }
    }

    fun commit(): Job {
        debounceJob?.cancel()
        debounceJob = null
        return flushScope.launch(NonCancellable) {
            flushInternal()
        }
    }

    fun cancel() {
        debounceJob?.cancel()
        debounceJob = null
    }
}

// endregion

// region 3. ViewModel 核心状态流与构造

class ReaderSettingsViewModel internal constructor(
    application: Application,
    private val settingsStore: ReadingSettingsStore,
    private val flushScope: CoroutineScope,
    private val ownsFlushScope: Boolean = false
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        settingsStore = AppDataRegistry.readingSettingsStore(application),
        flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ownsFlushScope = true
    )

    private val _settings = MutableStateFlow(settingsStore.settingsState.value)
    val settings: StateFlow<ReadingSettings> = _settings.asStateFlow()

    private val typographyCommitter = DebouncedCommitter(viewModelScope, flushScope) {
        val current = _settings.value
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

    private val controlsCommitter = DebouncedCommitter(viewModelScope, flushScope) {
        val current = _settings.value
        settingsStore.updateControlsSliderSettings(
            sensitivity = current.dampedPullSensitivity,
            overlapDp = current.scrollOverlapDp,
            autoTurnInterval = current.autoTurnIntervalSeconds
        )
    }

    private val marginsCommitter = DebouncedCommitter(viewModelScope, flushScope) {
        val current = _settings.value
        settingsStore.updatePageMargins(
            top = current.pagePaddingTopDp,
            bottom = current.pagePaddingBottomDp,
            left = current.pagePaddingLeftDp,
            right = current.pagePaddingRightDp
        )
    }

    private val statusBarCommitter = DebouncedCommitter(viewModelScope, flushScope) {
        val current = _settings.value
        settingsStore.updateStatusBarSliderSettings(
            fontSizeSp = current.statusBarFontSizeSp,
            standardPageCharCount = current.standardPageCharCount
        )
    }

    val hasPendingTypographyCommit: Boolean get() = typographyCommitter.hasPendingCommit
    val hasPendingControlsCommit: Boolean get() = controlsCommitter.hasPendingCommit
    val hasPendingMarginsCommit: Boolean get() = marginsCommitter.hasPendingCommit
    val hasPendingStatusBarCommit: Boolean get() = statusBarCommitter.hasPendingCommit

    init {
        viewModelScope.launch {
            settingsStore.settingsState.collect { diskSettings ->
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

    // endregion

    // region 4. 领域动作调度 (Typography / Controls / PageTheme)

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
            is TypographyAction.ToggleDisabledCssFilter -> {
                val current = _settings.value.disabledCssFilters
                val updated = if (action.filterName in current) current - action.filterName else current + action.filterName
                _settings.update { it.copy(disabledCssFilters = updated) }
                viewModelScope.launch { settingsStore.updateDisabledCssFilters(updated) }
            }
        }
    }

    private fun updateTypographySlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        typographyCommitter.schedule()
    }

    fun commitPendingTypography(): Job = typographyCommitter.commit()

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
        controlsCommitter.schedule()
    }

    fun commitPendingControls(): Job = controlsCommitter.commit()

    fun onPageThemeAction(action: PageThemeAction) {
        when (action) {
            is PageThemeAction.AddCustomTheme -> {
                val current = _settings.value.customThemes
                val updatedThemes = listOf(action.theme) + current
                _settings.update { it.copy(customThemes = updatedThemes, selectedThemeId = action.theme.id) }
                viewModelScope.launch {
                    settingsStore.updateCustomThemes(updatedThemes, selectedThemeId = action.theme.id)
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
                    settingsStore.updateCustomThemes(
                        themes = updatedThemes,
                        selectedThemeId = if (isCurrentSelected) action.fallbackThemeId else null
                    )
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
            is PageThemeAction.SelectThemeMode -> {
                _settings.update { it.copy(themeMode = action.mode) }
                viewModelScope.launch { settingsStore.updateThemeMode(action.mode) }
            }
            is PageThemeAction.SelectWritingMode -> {
                _settings.update { it.copy(writingMode = action.writingMode) }
                viewModelScope.launch { settingsStore.updateWritingMode(action.writingMode) }
            }
            is PageThemeAction.SetMarginTopDp -> updateMarginsSlider { copy(pagePaddingTopDp = action.margin) }
            is PageThemeAction.SetMarginBottomDp -> updateMarginsSlider { copy(pagePaddingBottomDp = action.margin) }
            is PageThemeAction.SetMarginLeftDp -> updateMarginsSlider { copy(pagePaddingLeftDp = action.margin) }
            is PageThemeAction.SetMarginRightDp -> updateMarginsSlider { copy(pagePaddingRightDp = action.margin) }
            PageThemeAction.CommitPageMarginsChanges -> commitPendingMargins()

            is PageThemeAction.SetStatusBarSlot -> {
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
            PageThemeAction.ResetStatusBarSettings -> {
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
            is PageThemeAction.SetChapterTitleVariant -> {
                _settings.update { it.copy(chapterTitleVariant = action.variant) }
                viewModelScope.launch { settingsStore.updateChapterTitleVariant(action.variant) }
            }
            is PageThemeAction.SetTimeBatteryVariant -> {
                _settings.update { it.copy(timeBatteryVariant = action.variant) }
                viewModelScope.launch { settingsStore.updateTimeBatteryVariant(action.variant) }
            }
            is PageThemeAction.SetProgressVariant -> {
                _settings.update { it.copy(progressVariant = action.variant) }
                viewModelScope.launch { settingsStore.updateProgressVariant(action.variant) }
            }
            is PageThemeAction.SetStandardPageCharCount -> updateStatusBarSlider { copy(standardPageCharCount = action.count) }
            is PageThemeAction.SetStatusBarFontSize -> updateStatusBarSlider { copy(statusBarFontSizeSp = action.fontSize) }
            is PageThemeAction.SetStatusBarDimmed -> {
                _settings.update { it.copy(statusBarDimmed = action.dimmed) }
                viewModelScope.launch { settingsStore.updateStatusBarDimmed(action.dimmed) }
            }
            PageThemeAction.CommitStatusBarChanges -> commitPendingStatusBar()
        }
    }

    private fun updateMarginsSlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        marginsCommitter.schedule()
    }

    fun commitPendingMargins(): Job = marginsCommitter.commit()

    private fun updateStatusBarSlider(transform: ReadingSettings.() -> ReadingSettings) {
        _settings.update { it.transform() }
        statusBarCommitter.schedule()
    }

    fun commitPendingStatusBar(): Job = statusBarCommitter.commit()

    private fun cancelAllDebounceJobs() {
        typographyCommitter.cancel()
        controlsCommitter.cancel()
        marginsCommitter.cancel()
        statusBarCommitter.cancel()
    }

    private suspend fun flushAllInternal() {
        typographyCommitter.flushInternal()
        controlsCommitter.flushInternal()
        marginsCommitter.flushInternal()
        statusBarCommitter.flushInternal()
    }

    suspend fun flushPendingChanges() = withContext(NonCancellable) {
        cancelAllDebounceJobs()
        flushAllInternal()
    }

    fun flushPendingChangesNow(): Job {
        cancelAllDebounceJobs()
        return flushScope.launch(NonCancellable) {
            flushAllInternal()
        }
    }

    // endregion

    // region 5. 独立业务方法与生命周期管理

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

    private val cssMutex = Mutex()
    private val fontMutex = Mutex()
    private val _cssSaveEvent = MutableSharedFlow<CssSaveResult>(extraBufferCapacity = 1)
    val cssSaveEvent: SharedFlow<CssSaveResult> = _cssSaveEvent.asSharedFlow()

    private val _fontImportEvent = MutableSharedFlow<FontImportEvent>(extraBufferCapacity = 1)
    val fontImportEvent: SharedFlow<FontImportEvent> = _fontImportEvent.asSharedFlow()

    suspend fun loadCustomCss(): String = withContext(Dispatchers.IO) {
        ReaderResourceStorage.readCustomCss(getApplication())
    }

    fun saveCustomCss(cssText: String) {
        viewModelScope.launch(NonCancellable) {
            val success = cssMutex.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        ReaderResourceStorage.writeCustomCss(getApplication(), cssText)
                        settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                }
            }
            if (success) {
                _cssSaveEvent.emit(CssSaveResult.Saved)
            } else {
                _cssSaveEvent.emit(CssSaveResult.Error)
            }
        }
    }

    fun resetCustomCss() {
        viewModelScope.launch(NonCancellable) {
            val success = cssMutex.withLock {
                withContext(Dispatchers.IO) {
                    try {
                        ReaderResourceStorage.deleteCustomCss(getApplication())
                        settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                }
            }
            if (success) {
                _cssSaveEvent.emit(CssSaveResult.Reset)
            } else {
                _cssSaveEvent.emit(CssSaveResult.Error)
            }
        }
    }

    fun notifyCustomCssChanged() {
        viewModelScope.launch {
            settingsStore.updateCustomCssTimestamp(System.currentTimeMillis())
        }
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            fontMutex.withLock {
                val context = getApplication<Application>()
                val contentResolver = context.contentResolver
                val uuid = java.util.UUID.randomUUID().toString().replace("-", "").take(12)

                var displayName: String? = null
                val queryCursor = runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                }.getOrNull()
                queryCursor?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    }
                }
                val ext = displayName?.substringAfterLast('.', "")?.lowercase().takeIf { it in listOf("ttf", "otf", "woff", "woff2") } ?: "ttf"
                val fileName = "font_$uuid.$ext"

                val targetFile = ReaderResourceStorage.importFontFromUri(context, uri, fileName)
                if (targetFile == null) {
                    _fontImportEvent.emit(FontImportEvent.Failed)
                    return@withLock
                }

                val probeTypeface = runCatching {
                    Typeface.createFromFile(targetFile)
                }.getOrNull()
                if (probeTypeface == null) {
                    ReaderResourceStorage.deleteFontFile(context, fileName)
                    _fontImportEvent.emit(FontImportEvent.Failed)
                    return@withLock
                }

                val metadata = OpenTypeParser.parse(targetFile)
                val fallbackFontName = context.getString(com.dollchestra.aperire.R.string.reader_font_settings_custom_font_fallback)
                val fontName = metadata.familyName ?: metadata.fullName ?: displayName?.substringBeforeLast('.') ?: fallbackFontName

                val currentFonts = settings.value.customFonts
                val isDuplicate = currentFonts.any {
                    it.name.equals(fontName, ignoreCase = true) ||
                        (it.fileSize == targetFile.length() && it.classification == metadata.classification)
                }
                if (isDuplicate) {
                    ReaderResourceStorage.deleteFontFile(context, fileName)
                    _fontImportEvent.emit(FontImportEvent.Failed)
                    return@withLock
                }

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

                val updatedFonts = currentFonts + item
                settingsStore.updateCustomFonts(updatedFonts, fontPreset = fontId)
                _fontImportEvent.emit(FontImportEvent.Success(fontName))
            }
        }
    }

    fun deleteCustomFont(fontId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            fontMutex.withLock {
                val context = getApplication<Application>()
                val currentFonts = settings.value.customFonts
                val target = currentFonts.find { it.id == fontId }
                if (target != null) {
                    ReaderResourceStorage.deleteFontFile(context, target.fileName)
                    evictReaderFontFamilyCache(target.fileName)
                    val updatedFonts = currentFonts.filterNot { it.id == fontId }
                    val fallbackPreset = if (settings.value.fontPreset == fontId) "system" else null
                    settingsStore.updateCustomFonts(updatedFonts, fontPreset = fallbackPreset)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        cancelAllDebounceJobs()
        flushScope.launch(NonCancellable) {
            try {
                flushAllInternal()
            } finally {
                if (ownsFlushScope) {
                    flushScope.cancel()
                }
            }
        }
    }

    // endregion
}
