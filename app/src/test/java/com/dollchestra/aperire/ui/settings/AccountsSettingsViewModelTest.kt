package com.dollchestra.aperire.ui.settings

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.FakeAndroidKeyStoreProvider
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpec
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpecBuilder
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.sync.CloudSyncRepository
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.AvatarImageEncoder
import com.dollchestra.aperire.data.repository.UserAvatarRepository
import com.dollchestra.aperire.domain.system.AvatarSource
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.WebDavProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.security.Security

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowKeyGenParameterSpec::class, ShadowKeyGenParameterSpecBuilder::class])
class AccountsSettingsViewModelTest {

    companion object {
        @BeforeClass
        @JvmStatic
        fun setUpSecurityProvider() {
            if (Security.getProvider("AndroidKeyStore") == null) {
                Security.addProvider(FakeAndroidKeyStoreProvider())
            }
        }
    }

    private lateinit var context: Context
    private lateinit var webDavConfigStore: WebDavConfigStore
    private lateinit var googleAccountStore: GoogleAccountStore
    private lateinit var userAvatarRepository: UserAvatarRepository
    private lateinit var syncSettingsStore: SyncSettingsStore
    private lateinit var viewModelStore: ViewModelStore
    private var viewModelSeq = 0

    private var mockWebDavCode = 200

    @Before
    fun setUp() {
        AppDataRegistry.resetForTest()
        viewModelStore = ViewModelStore()
        viewModelSeq = 0
        context = RuntimeEnvironment.getApplication()
        webDavConfigStore = WebDavConfigStore(context)
        googleAccountStore = GoogleAccountStore(context)
        syncSettingsStore = SyncSettingsStore(context)
        userAvatarRepository = UserAvatarRepository(
            context = context,
            googleAccountStore = googleAccountStore,
            httpClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("avatar".toResponseBody("image/webp".toMediaType()))
                        .build()
                }
                .build(),
            imageEncoder = object : AvatarImageEncoder {
                override fun encodeUriToSquareWebp(sourceUri: Uri, outputFile: java.io.File, targetSizePx: Int) {
                    outputFile.writeBytes("custom".toByteArray())
                }

                override fun encodeBytesToSquareWebp(bytes: ByteArray, outputFile: java.io.File, targetSizePx: Int) {
                    outputFile.writeBytes(bytes)
                }
            },
            autoSyncGoogleAvatar = false
        )
        runBlocking {
            webDavConfigStore.clearConfig()
            googleAccountStore.clearProfile()
            userAvatarRepository.clearCustomAvatar()
        }
        mockWebDavCode = 200
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        AppDataRegistry.resetForTest()
    }

    private fun createRepository(): CloudSyncRepository {
        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(mockWebDavCode)
                    .message(if (mockWebDavCode == 200) "OK" else "Unauthorized")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        return CloudSyncRepository(
            googleAccountStore = googleAccountStore,
            webDavConfigStore = webDavConfigStore,
            syncCoordinator = AppDataRegistry.syncCoordinator(context),
            googleAuthManager = GoogleAuthManager(context),
            webDavClient = WebDavClient(okHttpClient)
        )
    }

    private fun createViewModel(
        repository: CloudSyncRepository = createRepository()
    ): AccountsSettingsViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AccountsSettingsViewModel(
                    application = RuntimeEnvironment.getApplication(),
                    savedStateHandle = SavedStateHandle(),
                    repository = repository,
                    webDavConfigStore = webDavConfigStore,
                    googleAccountStore = googleAccountStore,
                    userAvatarRepository = userAvatarRepository,
                    syncSettingsStore = syncSettingsStore,
                    googleAuthManager = GoogleAuthManager(context)
                ) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[
            "vm-${++viewModelSeq}",
            AccountsSettingsViewModel::class.java
        ]
    }

    private fun drainMain(rounds: Int = 10) {
        repeat(rounds) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    @Test
    fun draftConfig_isolatedFromSavedConfig_untilExplicitlySaved() = runBlocking {
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        assertEquals("", viewModel.uiState.value.draftConfig.serverUrl)
        assertEquals("", viewModel.uiState.value.savedConfig.serverUrl)

        viewModel.onServerUrlChange("https://dav.test.com")
        viewModel.onUsernameChange("testuser")
        viewModel.onPasswordChange("testpass")
        viewModel.onRootDirChange("/library")
        drainMain()

        assertEquals("https://dav.test.com", viewModel.uiState.value.draftConfig.serverUrl)
        assertEquals("testuser", viewModel.uiState.value.draftConfig.username)
        assertEquals("testpass", viewModel.uiState.value.draftConfig.password)
        assertEquals("/library", viewModel.uiState.value.draftConfig.rootDirectory)

        assertEquals("", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals("", webDavConfigStore.configFlow.first().serverUrl)

        viewModel.saveConfig()
        drainMain()

        assertEquals("https://dav.test.com", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals("https://dav.test.com", webDavConfigStore.configFlow.first().serverUrl)

        viewModel.onServerUrlChange("https://uncommitted.test.com")
        drainMain()

        assertEquals("https://uncommitted.test.com", viewModel.uiState.value.draftConfig.serverUrl)
        assertEquals("https://dav.test.com", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals("https://dav.test.com", webDavConfigStore.configFlow.first().serverUrl)

        collectJob.cancel()
    }

    @Test
    fun failedTestConnection_doesNotPolluteSavedConfig() = runBlocking {
        mockWebDavCode = 401
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        viewModel.onServerUrlChange("https://failing-dav.test.com")
        viewModel.onUsernameChange("failuser")
        viewModel.onPasswordChange("wrongpass")
        drainMain()

        viewModel.testConnection()
        drainMain(20)

        assertTrue(viewModel.uiState.value.webDavState is SyncServiceState.Error)
        assertEquals("", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals("", webDavConfigStore.configFlow.first().serverUrl)

        collectJob.cancel()
    }

    @Test
    fun clearConfig_clearsBothDraftAndSavedConfig() = runBlocking {
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        viewModel.onServerUrlChange("https://dav.test.com")
        viewModel.onUsernameChange("testuser")
        viewModel.onPasswordChange("testpass")
        viewModel.saveConfig()
        drainMain()

        assertEquals("https://dav.test.com", viewModel.uiState.value.savedConfig.serverUrl)

        viewModel.clearConfig()
        drainMain()

        assertEquals("", viewModel.uiState.value.draftConfig.serverUrl)
        assertEquals("", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.webDavState)

        collectJob.cancel()
    }

    @Test
    fun errorState_strictlyIsolatedBetweenWebDavAndGoogleDrive() = runBlocking {
        mockWebDavCode = 401
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        viewModel.onServerUrlChange("https://dav.test.com")
        viewModel.onUsernameChange("testuser")
        viewModel.onPasswordChange("testpass")
        viewModel.testConnection()
        drainMain(20)

        assertTrue(viewModel.uiState.value.webDavState is SyncServiceState.Error)
        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.googleDriveState)
        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)

        viewModel.onSelectCloudService(CloudServiceType.GoogleDrive)
        drainMain()

        assertEquals(CloudServiceType.GoogleDrive, viewModel.uiState.value.selectedService)
        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.currentServiceState)
        assertTrue(viewModel.uiState.value.webDavState is SyncServiceState.Error)

        viewModel.onDriveAuthorizationResult(false)
        drainMain()

        assertTrue(viewModel.uiState.value.googleDriveState is SyncServiceState.Error)
        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)

        viewModel.onSelectCloudService(CloudServiceType.WebDAV)
        drainMain()

        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)
        val webDavErrorMsg = (viewModel.uiState.value.currentServiceState as SyncServiceState.Error).message

        viewModel.onSelectCloudService(CloudServiceType.GoogleDrive)
        drainMain()

        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)
        val googleErrorMsg = (viewModel.uiState.value.currentServiceState as SyncServiceState.Error).message

        assertFalse(webDavErrorMsg == googleErrorMsg)

        viewModel.clearConfig()
        drainMain()

        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.webDavState)
        assertTrue(viewModel.uiState.value.googleDriveState is SyncServiceState.Error)

        collectJob.cancel()
    }

    @Test
    fun clearConfig_clearsStoreAndResetsState() = runBlocking {
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        viewModel.clearConfig()
        drainMain()

        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.webDavState)
        assertFalse(viewModel.uiState.value.draftConfig.isValid)

        collectJob.cancel()
    }

    @Test
    fun signOutGoogle_clearsStoreAndResetsState() = runBlocking {
        googleAccountStore.saveProfile(
            GoogleAccountProfile(
                email = "user@gmail.com",
                displayName = "Test User",
                isConnected = true
            )
        )
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        viewModel.signOutGoogle()
        drainMain()

        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.googleDriveState)
        assertFalse(viewModel.uiState.value.googleProfile.isConfigured)

        collectJob.cancel()
    }

    @Test
    fun rapidConsecutiveSignOut_executesCleanlyWithoutCorruption() = runBlocking {
        googleAccountStore.saveProfile(
            GoogleAccountProfile(
                email = "user@gmail.com",
                displayName = "Test User",
                isConnected = true
            )
        )
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        val jobs = (1..5).map {
            launch {
                viewModel.signOutGoogle()
            }
        }
        jobs.joinAll()

        val deadline = System.nanoTime() + 3_000_000_000L
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (viewModel.uiState.value.googleDriveState == SyncServiceState.Disconnected &&
                !viewModel.uiState.value.googleProfile.isConfigured
            ) {
                break
            }
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.googleDriveState)
        assertFalse(viewModel.uiState.value.googleProfile.isConfigured)

        collectJob.cancel()
    }

    @Test
    fun updateAndClearCustomAvatar_fallsBackToGoogleAvatarInUiState() = runBlocking {
        googleAccountStore.saveProfile(
            GoogleAccountProfile(
                email = "reader@gmail.com",
                displayName = "Reader",
                profilePictureUri = "https://lh3.googleusercontent.com/a/pic=s96-c",
                isConnected = true
            )
        )
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain(20)

        assertEquals(AvatarSource.Google, viewModel.uiState.value.userProfile.avatar.source)

        viewModel.updateCustomAvatar(Uri.parse("content://media/picker/42"))
        drainMain(20)

        assertEquals(AvatarSource.Custom, viewModel.uiState.value.userProfile.avatar.source)
        assertTrue(viewModel.uiState.value.userProfile.avatar.isCustom)

        viewModel.clearCustomAvatar()
        drainMain(20)

        assertEquals(AvatarSource.Google, viewModel.uiState.value.userProfile.avatar.source)
        assertFalse(viewModel.uiState.value.userProfile.avatar.isCustom)

        collectJob.cancel()
    }

    @Test
    fun webDavProtocolSelection_syncsDraftSchemeAndAutoDetectsPastedUrl() = runBlocking {
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        drainMain()

        assertEquals(WebDavProtocol.HTTPS, viewModel.uiState.value.draftWebDavProtocol)

        viewModel.onWebDavProtocolChange(WebDavProtocol.HTTP)
        viewModel.onServerUrlChange("192.168.1.20:5244/dav")
        drainMain()

        assertEquals(WebDavProtocol.HTTP, viewModel.uiState.value.draftWebDavProtocol)
        assertEquals("http://192.168.1.20:5244/dav", viewModel.uiState.value.draftConfig.serverUrl)

        viewModel.onWebDavProtocolChange(WebDavProtocol.HTTPS)
        drainMain()

        assertEquals(WebDavProtocol.HTTPS, viewModel.uiState.value.draftWebDavProtocol)
        assertEquals("https://192.168.1.20:5244/dav", viewModel.uiState.value.draftConfig.serverUrl)

        viewModel.onServerUrlChange("http://nas.local:5005/books")
        drainMain()

        assertEquals(WebDavProtocol.HTTP, viewModel.uiState.value.draftWebDavProtocol)
        assertEquals("http://nas.local:5005/books", viewModel.uiState.value.draftConfig.serverUrl)

        collectJob.cancel()
    }
}
