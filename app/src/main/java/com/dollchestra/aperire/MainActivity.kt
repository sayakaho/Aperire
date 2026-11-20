package com.dollchestra.aperire

import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.ui.navigation.AperireNavigation
import com.dollchestra.aperire.ui.reader.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.VolumeKeyManager
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.settings.AboutSettingsViewModel
import com.dollchestra.aperire.ui.settings.warmupCurrentAppLanguage
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.warmupSeedPresetSwatches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val volumeKeyManager = VolumeKeyManager()

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeyManager.handleKeyEvent(keyCode, isDown = true)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeyManager.handleKeyEvent(keyCode, isDown = false)) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false

        val initialAppearanceSettings = AppearanceSettingsStore.getInitialSettingsSync(applicationContext)
        val appearanceStore = AppDataRegistry.appearanceSettingsStore(applicationContext)

        setContent {
            val appearanceSettings by appearanceStore.settingsFlow.collectAsState(initial = initialAppearanceSettings)

            AperireTheme(appearanceSettings = appearanceSettings) {
                val isDark = appearanceSettings.isDark(isSystemInDarkTheme())
                val windowBackgroundColor = MaterialTheme.colorScheme.surfaceContainer

                DisposableEffect(isDark, windowBackgroundColor) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(
                            lightScrim = AndroidColor.TRANSPARENT,
                            darkScrim = AndroidColor.TRANSPARENT,
                        ) { isDark },
                        navigationBarStyle = SystemBarStyle.auto(
                            lightScrim = AndroidColor.TRANSPARENT,
                            darkScrim = AndroidColor.TRANSPARENT,
                        ) { isDark },
                    )
                    window.isNavigationBarContrastEnforced = false
                    window.setBackgroundDrawable(ColorDrawable(windowBackgroundColor.toArgb()))
                    onDispose {}
                }

                CompositionLocalProvider(LocalVolumeKeyDispatcher provides volumeKeyManager) {
                    AperireNavigation(appearanceSettings = appearanceSettings)
                }
            }
        }

        ReaderEngineWarmup.warmupOnIdle(applicationContext)

        lifecycleScope.launch(Dispatchers.IO) {
            appearanceStore.warmup()
            warmupCurrentAppLanguage(applicationContext)
            warmupSeedPresetSwatches(initialAppearanceSettings.paletteStyle)
            AboutSettingsViewModel.warmupVersionInfo(applicationContext)
            AppDataRegistry.bookshelfSettingsStore(applicationContext).warmup()
            AppDataRegistry.bookManagementSettingsStore(applicationContext).warmup()
            AppDataRegistry.readingSettingsStore(applicationContext).warmup()
            AppDataRegistry.localBackupSettingsStore(applicationContext).warmup()
            AppDataRegistry.cloudAutoSyncManager(applicationContext).syncWorkSchedule()
            AppDataRegistry.localAutoBackupManager(applicationContext).syncWorkSchedule()
        }
    }

    override fun onStart() {
        super.onStart()
        AppDataRegistry.cloudAutoSyncManager(applicationContext).requestPullOnForeground()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ReaderEngineWarmup.trimMemory(level)
    }
}
