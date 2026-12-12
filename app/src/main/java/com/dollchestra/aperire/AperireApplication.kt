package com.dollchestra.aperire

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.decode.StaticImageDecoder
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import com.dollchestra.aperire.data.AppDataConfig
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.remote.transfer.CloudTransferForegroundService
import com.dollchestra.aperire.data.tts.TtsPlaybackService
import com.dollchestra.aperire.ui.reader.engine.BookSessionPool

class AperireApplication : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        AppDataRegistry.configure(
            AppDataConfig(
                isDebug = BuildConfig.DEBUG,
                isNightly = BuildConfig.IS_NIGHTLY,
                buildType = BuildConfig.BUILD_TYPE,
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE.toLong(),
                oneDriveClientId = BuildConfig.ONEDRIVE_CLIENT_ID,
                oneDriveRedirectUri = BuildConfig.ONEDRIVE_REDIRECT_URI,
                googleOAuthClientId = BuildConfig.GOOGLE_OAUTH_CLIENT_ID,
                googleOAuthRedirectUri = BuildConfig.GOOGLE_OAUTH_REDIRECT_URI,
                googleDriveReadOnlyEnabled = BuildConfig.GOOGLE_DRIVE_READONLY_ENABLED,
                updateGithubRepo = BuildConfig.UPDATE_GITHUB_REPO,
                updateGithubToken = BuildConfig.UPDATE_GITHUB_TOKEN,
                onEvictBookSession = BookSessionPool::evict,
                onClearImageDiskCache = { appCtx ->
                    runCatching {
                        val diskCache = SingletonImageLoader.get(appCtx).diskCache
                        diskCache?.clear()
                        diskCache?.directory?.toFile()?.canonicalFile
                    }.getOrNull()
                },
                onCloudTransferForegroundChanged = { appCtx, needed ->
                    if (needed) CloudTransferForegroundService.start(appCtx)
                },
                onTtsServiceStateChanged = { appCtx, active ->
                    if (active) TtsPlaybackService.startOrUpdate(appCtx) else TtsPlaybackService.stop(appCtx)
                },
                permissionExpiredMessage = { appCtx ->
                    appCtx.getString(R.string.cloud_transfers_error_permission_expired)
                },
            )
        )
        DiagnosticLogManager.initialize(this)
        AppWarmupCoordinator.warmupApplication(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(StaticImageDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.22)
                    .build()
            }
            .allowHardware(true)
            .crossfade(false)
            .build()
    }
}
