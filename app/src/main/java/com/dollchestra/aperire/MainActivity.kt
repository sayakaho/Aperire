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
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.ui.navigation.AperireNavigation
import com.dollchestra.aperire.ui.reader.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.VolumeKeyManager
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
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

        val appearanceStore = AppDataRegistry.appearanceSettingsStore(applicationContext)

        setContent {
            val appearanceSettings by appearanceStore.settingsState.collectAsState()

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

        AppWarmupCoordinator.schedulePostFirstFrameWarmup(this)
    }

    override fun onStart() {
        super.onStart()
        AppWarmupCoordinator.onForeground(applicationContext)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ReaderEngineWarmup.trimMemory(level)
        AppDataRegistry.bookRepository(applicationContext).trimMemory(level)
    }
}
