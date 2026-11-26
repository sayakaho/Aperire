package com.dollchestra.aperire

import android.content.Intent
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.remote.CloudTransferForegroundService
import com.dollchestra.aperire.ui.navigation.AperireNavigation
import com.dollchestra.aperire.ui.reader.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.VolumeKeyManager
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer

/** 指示冷启动系统 Splash 退场动画是否已完成；默认 true 以确保预览与测试环境无需宿主注入。 */
val LocalStartupSplashCleared = compositionLocalOf { true }

class MainActivity : ComponentActivity() {

    private val volumeKeyManager = VolumeKeyManager()
    private var isSplashCleared by mutableStateOf(false)
    private var openCloudTransfersTrigger by mutableIntStateOf(0)
    private var splashWatchdog: Runnable? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(CloudTransferForegroundService.EXTRA_OPEN_CLOUD_TRANSFERS, false) == true) {
            intent.removeExtra(CloudTransferForegroundService.EXTRA_OPEN_CLOUD_TRANSFERS)
            openCloudTransfersTrigger += 1
        }
    }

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
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false

        isSplashCleared = savedInstanceState != null
        if (savedInstanceState == null) {
            splashScreen.setOnExitAnimationListener { splashScreenViewProvider ->
                cancelSplashWatchdog()
                splashScreenViewProvider.view.animate()
                    .alpha(0f)
                    .setDuration(SPLASH_EXIT_FADE_MS)
                    .withEndAction {
                        splashScreenViewProvider.remove()
                        isSplashCleared = true
                    }
                    .start()
            }
        }

        handleLaunchIntent(intent)

        val appearanceStore = AppDataRegistry.appearanceSettingsStore(applicationContext)

        setContent {
            val appearanceSettings by appearanceStore.settingsState.collectAsState()

            AperireTheme(appearanceSettings = appearanceSettings) {
                val isDark = appearanceSettings.isDark(isSystemInDarkTheme())
                val windowBackgroundColor = MaterialTheme.colorScheme.canvasContainer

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

                CompositionLocalProvider(
                    LocalVolumeKeyDispatcher provides volumeKeyManager,
                    LocalStartupSplashCleared provides isSplashCleared,
                ) {
                    AperireNavigation(
                        appearanceSettings = appearanceSettings,
                        openCloudTransfersTrigger = openCloudTransfersTrigger,
                    )
                }
            }
        }

        if (savedInstanceState == null && !isSplashCleared) {
            val watchdog = Runnable {
                splashWatchdog = null
                isSplashCleared = true
            }
            splashWatchdog = watchdog
            window.decorView.postDelayed(watchdog, SPLASH_EXIT_WATCHDOG_MS)
        }

        AppWarmupCoordinator.schedulePostFirstFrameWarmup(this)
    }

    override fun onDestroy() {
        cancelSplashWatchdog()
        super.onDestroy()
    }

    private fun cancelSplashWatchdog() {
        splashWatchdog?.let { window?.decorView?.removeCallbacks(it) }
        splashWatchdog = null
    }

    private companion object {
        const val SPLASH_EXIT_FADE_MS = 120L
        const val SPLASH_EXIT_WATCHDOG_MS = 350L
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
