package com.dollchestra.aperire.data.remote.google

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class GoogleDriveDualModeTest {

    private fun mockClient(handler: (Request) -> Response): GoogleDriveClient {
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
        return GoogleDriveClient(okHttp)
    }

    private fun jsonResponse(request: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", "application/json")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    @Test
    fun buildSignInCredentialRequest_usesSignInWithGoogleOptionWithTrimmedClientId() {
        val request = GoogleAuthManager.buildSignInCredentialRequest("  test-web-client-id.apps.googleusercontent.com  ")

        assertEquals(1, request.credentialOptions.size)
        val option = request.credentialOptions.single()
        assertTrue(option is GetSignInWithGoogleOption)
        assertEquals(
            "test-web-client-id.apps.googleusercontent.com",
            (option as GetSignInWithGoogleOption).serverClientId
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildSignInCredentialRequest_rejectsBlankClientId() {
        GoogleAuthManager.buildSignInCredentialRequest("   ")
    }

    @Test
    fun publicModeScopes_excludeRestrictedDriveReadOnly() {
        val browseScopes = GoogleAuthManager.resolveDriveBrowseScopes(readOnlyEnabled = false)
        val writeScopes = GoogleAuthManager.resolveDriveWriteScopes(readOnlyEnabled = false)

        assertFalse(GoogleAuthManager.DRIVE_READONLY_SCOPE in browseScopes)
        assertFalse(GoogleAuthManager.DRIVE_READONLY_SCOPE in writeScopes)
        assertEquals(
            listOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE, GoogleAuthManager.DRIVE_FILE_SCOPE),
            browseScopes
        )
        assertEquals(
            listOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE, GoogleAuthManager.DRIVE_FILE_SCOPE),
            writeScopes
        )
    }

    @Test
    fun readOnlyModeScopes_includeDriveReadOnly() {
        val browseScopes = GoogleAuthManager.resolveDriveBrowseScopes(readOnlyEnabled = true)
        val writeScopes = GoogleAuthManager.resolveDriveWriteScopes(readOnlyEnabled = true)

        assertTrue(GoogleAuthManager.DRIVE_READONLY_SCOPE in browseScopes)
        assertTrue(GoogleAuthManager.DRIVE_READONLY_SCOPE in writeScopes)
        assertEquals(
            listOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE, GoogleAuthManager.DRIVE_READONLY_SCOPE),
            browseScopes
        )
        assertEquals(
            listOf(
                GoogleAuthManager.DRIVE_APPDATA_SCOPE,
                GoogleAuthManager.DRIVE_READONLY_SCOPE,
                GoogleAuthManager.DRIVE_FILE_SCOPE
            ),
            writeScopes
        )
    }

    @Test
    fun findAppLibraryRootFolderId_returnsNullWithoutCreatingWhenMissing() = runBlocking {
        val requests = mutableListOf<String>()
        val client = mockClient { req ->
            requests.add(req.method)
            jsonResponse(req, 200, """{"files":[]}""")
        }

        val folderId = client.findAppLibraryRootFolderId("tok", "user@example.com").getOrThrow()

        assertNull(folderId)
        assertEquals(listOf("GET"), requests)
    }

    @Test
    fun findAppLibraryRootFolderId_picksLowestIdDeterministicallyAndCaches() = runBlocking {
        val calls = AtomicInteger(0)
        val client = mockClient { req ->
            calls.incrementAndGet()
            jsonResponse(
                req,
                200,
                """{"files":[{"id":"folder_z","name":"Aperire"},{"id":"folder_a","name":"Aperire"}]}"""
            )
        }

        val first = client.findAppLibraryRootFolderId("tok", "user@example.com").getOrThrow()
        val second = client.findAppLibraryRootFolderId("tok", "user@example.com").getOrThrow()

        assertEquals("folder_a", first)
        assertEquals("folder_a", second)
        assertEquals(1, calls.get())
    }

    @Test
    fun ensureAppLibraryRootFolderId_createsAperireFolderOnceAndCaches() = runBlocking {
        val methods = mutableListOf<String>()
        val client = mockClient { req ->
            methods.add(req.method)
            when (req.method) {
                "GET" -> jsonResponse(req, 200, """{"files":[]}""")
                "POST" -> jsonResponse(req, 200, """{"id":"created_aperire_id","name":"Aperire"}""")
                else -> error("Unexpected method: ${req.method}")
            }
        }

        val createdId = client.ensureAppLibraryRootFolderId("tok", "user@example.com").getOrThrow()
        val cachedId = client.findAppLibraryRootFolderId("tok", "user@example.com").getOrThrow()

        assertEquals("created_aperire_id", createdId)
        assertEquals("created_aperire_id", cachedId)
        assertEquals(listOf("GET", "POST"), methods)
    }
}
