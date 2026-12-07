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
import com.dollchestra.aperire.testutil.pumpUntil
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

    @Test
    fun draftConfig_isolatedFromSavedConfig_untilExplicitlySaved() = runBlocking {
        val viewModel = createViewModel()
        val collectJob = launch(Dispatchers.Unconfined) {
            viewModel.uiState.collect {}
        }
        pumpUntil {
            viewModel.uiState.value.draftConfig.serverUrl.isEmpty() &&
                viewModel.uiState.value.savedConfig.serverUrl.isEmpty()
        }

        assertEquals("", viewModel.uiState.value.draftConfig.serverUrl)
        assertEquals("", viewModel.uiState.value.savedConfig.serverUrl)

        viewModel.onServerUrlChange("https://dav.test.com")
        viewModel.onUsernameChange("testuser")
        viewModel.onPasswordChange("testpass")
        viewModel.onRootDirChange("/library")
        pumpUntil {
            val draft = viewModel.uiState.value.draftConfig
            draft.serverUrl == "https://dav.test.com" &&
                draft.username == "testuser" &&
                draft.password == "testpass" &&
                draft.rootDirectory == "/library"
        }

        assertEquals("https://dav.test.com", viewModel.uiState.value.draftConfig.serverUrl)
        assertEquals("testuser", viewModel.uiState.value.draftConfig.username)
        assertEquals("testpass", viewModel.uiState.value.draftConfig.password)
        assertEquals("/library", viewModel.uiState.value.draftConfig.rootDirectory)

        assertEquals("", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals("", webDavConfigStore.configFlow.first().serverUrl)

        viewModel.saveConfig()
        pumpUntil { viewModel.uiState.value.savedConfig.serverUrl == "https://dav.test.com" }

        assertEquals("https://dav.test.com", viewModel.uiState.value.savedConfig.serverUrl)
        assertEquals("https://dav.test.com", webDavConfigStore.configFlow.first().serverUrl)

        viewModel.onServerUrlChange("https://uncommitted.test.com")
        pumpUntil { viewModel.uiState.value.draftConfig.serverUrl == "https://uncommitted.test.com" }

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
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.onServerUrlChange("https://failing-dav.test.com")
        viewModel.onUsernameChange("failuser")
        viewModel.onPasswordChange("wrongpass")
        pumpUntil { viewModel.uiState.value.draftConfig.serverUrl == "https://failing-dav.test.com" }

        viewModel.testConnection()
        pumpUntil { viewModel.uiState.value.webDavState is SyncServiceState.Error }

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
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.onServerUrlChange("https://dav.test.com")
        viewModel.onUsernameChange("testuser")
        viewModel.onPasswordChange("testpass")
        viewModel.saveConfig()
        pumpUntil { viewModel.uiState.value.savedConfig.serverUrl == "https://dav.test.com" }

        assertEquals("https://dav.test.com", viewModel.uiState.value.savedConfig.serverUrl)

        viewModel.clearConfig()
        pumpUntil {
            viewModel.uiState.value.draftConfig.serverUrl.isEmpty() &&
                viewModel.uiState.value.savedConfig.serverUrl.isEmpty() &&
                viewModel.uiState.value.webDavState == SyncServiceState.Disconnected
        }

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
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.onServerUrlChange("https://dav.test.com")
        viewModel.onUsernameChange("testuser")
        viewModel.onPasswordChange("testpass")
        viewModel.testConnection()
        pumpUntil { viewModel.uiState.value.webDavState is SyncServiceState.Error }

        assertTrue(viewModel.uiState.value.webDavState is SyncServiceState.Error)
        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.googleDriveState)
        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)

        viewModel.onSelectCloudService(CloudServiceType.GoogleDrive)
        pumpUntil { viewModel.uiState.value.selectedService == CloudServiceType.GoogleDrive }

        assertEquals(CloudServiceType.GoogleDrive, viewModel.uiState.value.selectedService)
        assertEquals(SyncServiceState.Disconnected, viewModel.uiState.value.currentServiceState)
        assertTrue(viewModel.uiState.value.webDavState is SyncServiceState.Error)

        viewModel.onDriveAuthorizationResult(false)
        pumpUntil { viewModel.uiState.value.googleDriveState is SyncServiceState.Error }

        assertTrue(viewModel.uiState.value.googleDriveState is SyncServiceState.Error)
        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)

        viewModel.onSelectCloudService(CloudServiceType.WebDAV)
        pumpUntil { viewModel.uiState.value.selectedService == CloudServiceType.WebDAV }

        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)
        val webDavErrorMsg = (viewModel.uiState.value.currentServiceState as SyncServiceState.Error).message

        viewModel.onSelectCloudService(CloudServiceType.GoogleDrive)
        pumpUntil { viewModel.uiState.value.selectedService == CloudServiceType.GoogleDrive }

        assertTrue(viewModel.uiState.value.currentServiceState is SyncServiceState.Error)
        val googleErrorMsg = (viewModel.uiState.value.currentServiceState as SyncServiceState.Error).message

        assertFalse(webDavErrorMsg == googleErrorMsg)

        viewModel.clearConfig()
        pumpUntil { viewModel.uiState.value.webDavState == SyncServiceState.Disconnected }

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
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.clearConfig()
        pumpUntil {
            viewModel.uiState.value.webDavState == SyncServiceState.Disconnected &&
                !viewModel.uiState.value.draftConfig.isValid
        }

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
        pumpUntil { viewModel.uiState.value.googleProfile.isConfigured }

        viewModel.signOutGoogle()
        pumpUntil {
            viewModel.uiState.value.googleDriveState == SyncServiceState.Disconnected &&
                !viewModel.uiState.value.googleProfile.isConfigured
        }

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
        pumpUntil { viewModel.uiState.value.googleProfile.isConfigured }

        val jobs = (1..5).map {
            launch {
                viewModel.signOutGoogle()
            }
        }
        jobs.joinAll()

        pumpUntil {
            viewModel.uiState.value.googleDriveState == SyncServiceState.Disconnected &&
                !viewModel.uiState.value.googleProfile.isConfigured
        }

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
        pumpUntil { viewModel.uiState.value.userProfile.avatar.source == AvatarSource.Google }

        assertEquals(AvatarSource.Google, viewModel.uiState.value.userProfile.avatar.source)

        viewModel.updateCustomAvatar(Uri.parse("content://media/picker/42"))
        pumpUntil {
            viewModel.uiState.value.userProfile.avatar.source == AvatarSource.Custom &&
                viewModel.uiState.value.userProfile.avatar.isCustom
        }

        assertEquals(AvatarSource.Custom, viewModel.uiState.value.userProfile.avatar.source)
        assertTrue(viewModel.uiState.value.userProfile.avatar.isCustom)

        viewModel.clearCustomAvatar()
        pumpUntil {
            viewModel.uiState.value.userProfile.avatar.source == AvatarSource.Google &&
                !viewModel.uiState.value.userProfile.avatar.isCustom
        }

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
        pumpUntil { viewModel.uiState.value.draftWebDavProtocol == WebDavProtocol.HTTPS }

        assertEquals(WebDavProtocol.HTTPS, viewModel.uiState.value.draftWebDavProtocol)

        viewModel.onWebDavProtocolChange(WebDavProtocol.HTTP)
        viewModel.onServerUrlChange("192.168.1.20:5244/dav")
        pumpUntil {
            viewModel.uiState.value.draftWebDavProtocol == WebDavProtocol.HTTP &&
                viewModel.uiState.value.draftConfig.serverUrl == "http://192.168.1.20:5244/dav"
        }

        assertEquals(WebDavProtocol.HTTP, viewModel.uiState.value.draftWebDavProtocol)
        assertEquals("http://192.168.1.20:5244/dav", viewModel.uiState.value.draftConfig.serverUrl)

        viewModel.onWebDavProtocolChange(WebDavProtocol.HTTPS)
        pumpUntil {
            viewModel.uiState.value.draftWebDavProtocol == WebDavProtocol.HTTPS &&
                viewModel.uiState.value.draftConfig.serverUrl == "https://192.168.1.20:5244/dav"
        }

        assertEquals(WebDavProtocol.HTTPS, viewModel.uiState.value.draftWebDavProtocol)
        assertEquals("https://192.168.1.20:5244/dav", viewModel.uiState.value.draftConfig.serverUrl)

        viewModel.onServerUrlChange("http://nas.local:5005/books")
        pumpUntil {
            viewModel.uiState.value.draftWebDavProtocol == WebDavProtocol.HTTP &&
                viewModel.uiState.value.draftConfig.serverUrl == "http://nas.local:5005/books"
        }

        assertEquals(WebDavProtocol.HTTP, viewModel.uiState.value.draftWebDavProtocol)
        assertEquals("http://nas.local:5005/books", viewModel.uiState.value.draftConfig.serverUrl)

        collectJob.cancel()
    }
}
