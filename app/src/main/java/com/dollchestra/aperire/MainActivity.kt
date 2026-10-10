package com.dollchestra.aperire

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.rememberNavController
import com.dollchestra.aperire.data.datastore.AppearanceSettingsStore
import com.dollchestra.aperire.ui.navigation.AperireNavGraph
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.reader.host.EpubWebViewPool
import com.dollchestra.aperire.ui.theme.AperireTheme

import android.view.KeyEvent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

fun interface VolumeKeyDispatcher {
    fun setListener(listener: ((keyCode: Int, isDown: Boolean) -> Boolean)?)
}

val LocalVolumeKeyDispatcher = staticCompositionLocalOf<VolumeKeyDispatcher?> { null }

class MainActivity : ComponentActivity(), VolumeKeyDispatcher {

    private val bookshelfViewModel: BookshelfViewModel by viewModels()
    private var onVolumeKeyIntercept: ((keyCode: Int, isDown: Boolean) -> Boolean)? = null

    override fun setListener(listener: ((keyCode: Int, isDown: Boolean) -> Boolean)?) {
        onVolumeKeyIntercept = listener
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (onVolumeKeyIntercept?.invoke(keyCode, true) == true) {
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (onVolumeKeyIntercept?.invoke(keyCode, false) == true) {
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialAppearanceSettings = AppearanceSettingsStore.getInitialSettingsSync(applicationContext)
        val appearanceStore = AppearanceSettingsStore(applicationContext)

        setContent {
            val appearanceSettings by appearanceStore.settingsFlow.collectAsState(initial = initialAppearanceSettings)

            AperireTheme(appearanceSettings = appearanceSettings) {
                CompositionLocalProvider(LocalVolumeKeyDispatcher provides this) {
                    val navController = rememberNavController()
                    AperireNavGraph(
                        navController = navController,
                        bookshelfViewModel = bookshelfViewModel,
                        appearanceSettings = appearanceSettings
                    )
                }
            }
        }

        // 启动后主线程空闲时立即预热 WebView 实例与 Chromium 内核，确保用户首次点书时池中立即可取
        android.os.Looper.myQueue().addIdleHandler {
            try {
                EpubWebViewPool.warmup(applicationContext)
            } catch (_: Throwable) {
            }
            false
        }

        // 后台异步静默预热阅读器关键类，彻底消除主线程首次开书时的 VerifyClass 停顿与 JIT 锁冲突
        lifecycleScope.launch(Dispatchers.Default) {
            runCatching {
                Class.forName("com.dollchestra.aperire.ui.reader.ReaderScreenKt")
                Class.forName("com.dollchestra.aperire.ui.reader.canvas.ReaderCanvasKt")
                Class.forName("com.dollchestra.aperire.ui.reader.canvas.epub.EpubWebViewCanvasKt")
                Class.forName("com.dollchestra.aperire.ui.reader.canvas.txt.TextPaginator")
                Class.forName("com.dollchestra.aperire.data.datastore.ReadingSettingsStoreKt")
                Class.forName("androidx.compose.ui.text.TextMeasurer")
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        EpubWebViewPool.destroyAll()
    }
}