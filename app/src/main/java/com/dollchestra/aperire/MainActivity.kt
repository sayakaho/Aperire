package com.dollchestra.aperire

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.ui.navigation.AperireNavigation
import com.dollchestra.aperire.ui.reader.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.VolumeKeyManager
import com.dollchestra.aperire.ui.reader.host.ReaderEngineWarmup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme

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
                CompositionLocalProvider(LocalVolumeKeyDispatcher provides volumeKeyManager) {
                    AperireNavigation(appearanceSettings = appearanceSettings)
                }
            }
        }

        ReaderEngineWarmup.warmupOnIdle(applicationContext)
    }
}
