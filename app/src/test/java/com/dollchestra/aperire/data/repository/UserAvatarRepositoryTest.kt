package com.dollchestra.aperire.data.repository

import android.content.Context
import android.net.Uri
import com.dollchestra.aperire.data.preferences.FakeAndroidKeyStoreProvider
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpec
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpecBuilder
import com.dollchestra.aperire.domain.system.AvatarSource
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.Security

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowKeyGenParameterSpec::class, ShadowKeyGenParameterSpecBuilder::class])
class UserAvatarRepositoryTest {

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
    private lateinit var googleAccountStore: GoogleAccountStore
    private var downloadRequests = mutableListOf<String>()
    private var mockHttpCode = 200
    private var currentTimestamp = 1_000L

    private val fakeEncoder = object : AvatarImageEncoder {
        override fun encodeUriToSquareWebp(sourceUri: Uri, outputFile: File, targetSizePx: Int) {
            outputFile.writeBytes("custom:$sourceUri:$targetSizePx".toByteArray())
        }

        override fun encodeBytesToSquareWebp(bytes: ByteArray, outputFile: File, targetSizePx: Int) {
            outputFile.writeBytes(bytes)
        }
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        googleAccountStore = GoogleAccountStore(context)
        downloadRequests.clear()
        mockHttpCode = 200
        currentTimestamp = 1_000L
        File(context.filesDir, UserAvatarRepository.AVATARS_DIR).deleteRecursively()
        runBlocking {
            googleAccountStore.clearProfile()
            createRepository().clearCustomAvatar()
        }
    }

    private fun createRepository(): UserAvatarRepository {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                downloadRequests.add(chain.request().url.toString())
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(mockHttpCode)
                    .message(if (mockHttpCode == 200) "OK" else "Error")
                    .body("fake-google-webp".toResponseBody("image/webp".toMediaType()))
                    .build()
            }
            .build()

        return UserAvatarRepository(
            context = context,
            googleAccountStore = googleAccountStore,
            httpClient = client,
            imageEncoder = fakeEncoder,
            nowMs = { ++currentTimestamp },
            autoSyncGoogleAvatar = false
        )
    }

    @Test
    fun normalizeGoogleAvatarUrl_rewritesGoogleUserContentSizeSuffix() {
        assertEquals(
            "https://lh3.googleusercontent.com/a/abc=s512-c",
            UserAvatarRepository.normalizeGoogleAvatarUrl("https://lh3.googleusercontent.com/a/abc=s96-c", 512)
        )
        assertEquals(
            "https://lh3.googleusercontent.com/a/abc=s512-c",
            UserAvatarRepository.normalizeGoogleAvatarUrl("https://lh3.googleusercontent.com/a/abc=s120-c-rp-mo", 512)
        )
        assertEquals(
            "https://lh3.googleusercontent.com/a/abc=s512-c",
            UserAvatarRepository.normalizeGoogleAvatarUrl("https://lh3.googleusercontent.com/a/abc", 512)
        )
        assertEquals(
            "https://example.com/avatar.png",
            UserAvatarRepository.normalizeGoogleAvatarUrl("https://example.com/avatar.png", 512)
        )
    }

    @Test
    fun customAvatar_overridesGoogleAvatar_andClearingFallsBackToGoogle() = runBlocking {
        val repository = createRepository()
        googleAccountStore.saveProfile(
            GoogleAccountProfile(
                email = "reader@gmail.com",
                displayName = "Reader",
                profilePictureUri = "https://lh3.googleusercontent.com/a/avatar=s96-c",
                isConnected = true
            )
        )

        repository.syncGoogleAvatarIfNeeded()
        val googleAvatar = repository.avatarFlow.first()
        assertEquals(AvatarSource.Google, googleAvatar.source)
        assertNotNull(googleAvatar.localPath)
        assertTrue(File(context.filesDir, googleAvatar.localPath!!).isFile)
        assertEquals(listOf("https://lh3.googleusercontent.com/a/avatar=s512-c"), downloadRequests)

        val customResult = repository.setCustomAvatar(Uri.parse("content://media/picker/1"))
        assertTrue(customResult.isSuccess)
        val customAvatar = repository.avatarFlow.first()
        assertEquals(AvatarSource.Custom, customAvatar.source)
        assertTrue(customAvatar.isCustom)
        assertNotEquals(googleAvatar.localPath, customAvatar.localPath)

        val clearResult = repository.clearCustomAvatar()
        assertTrue(clearResult.isSuccess)
        val revertedAvatar = repository.avatarFlow.first()
        assertEquals(AvatarSource.Google, revertedAvatar.source)
        assertEquals(googleAvatar.localPath, revertedAvatar.localPath)
        assertFalse(File(context.filesDir, customAvatar.localPath!!).exists())
    }

    @Test
    fun updatingCustomAvatar_deletesPreviousCustomFileAtomically() = runBlocking {
        val repository = createRepository()
        val first = repository.setCustomAvatar(Uri.parse("content://media/picker/1")).getOrThrow()
        val second = repository.setCustomAvatar(Uri.parse("content://media/picker/2")).getOrThrow()

        assertNotEquals(first.localPath, second.localPath)
        assertFalse(File(context.filesDir, first.localPath!!).exists())
        assertTrue(File(context.filesDir, second.localPath!!).exists())
        assertEquals(second, repository.avatarFlow.first())
    }

    @Test
    fun signingOutGoogle_clearsGoogleCache_butPreservesCustomAvatar() = runBlocking {
        val repository = createRepository()
        googleAccountStore.saveProfile(
            GoogleAccountProfile(
                email = "reader@gmail.com",
                displayName = "Reader",
                profilePictureUri = "https://lh3.googleusercontent.com/a/avatar=s96-c",
                isConnected = true
            )
        )
        repository.syncGoogleAvatarIfNeeded()
        val googleAvatar = repository.avatarFlow.first()
        val customAvatar = repository.setCustomAvatar(Uri.parse("content://media/picker/7")).getOrThrow()

        googleAccountStore.clearProfile()
        repository.syncGoogleAvatarIfNeeded()

        assertFalse(File(context.filesDir, googleAvatar.localPath!!).exists())
        assertTrue(File(context.filesDir, customAvatar.localPath!!).exists())
        assertEquals(customAvatar, repository.avatarFlow.first())

        repository.clearCustomAvatar()
        assertEquals(UserAvatar.DEFAULT, repository.avatarFlow.first())
    }

    @Test
    fun missingPhysicalFile_gracefullyFallsBackWithoutBrokenPath() = runBlocking {
        val repository = createRepository()
        val customAvatar = repository.setCustomAvatar(Uri.parse("content://media/picker/9")).getOrThrow()
        assertTrue(File(context.filesDir, customAvatar.localPath!!).delete())

        assertEquals(UserAvatar.DEFAULT, repository.avatarFlow.first())
    }
}
