package com.dollchestra.aperire.data.remote.google

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Looper
import com.dollchestra.aperire.data.preferences.FakeAndroidKeyStoreProvider
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.GoogleAuthTokens
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpec
import com.dollchestra.aperire.data.preferences.ShadowKeyGenParameterSpecBuilder
import com.dollchestra.aperire.data.remote.GoogleAuthCancelledException
import com.dollchestra.aperire.data.remote.GoogleAuthIncompleteException
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.GoogleNotConfiguredException
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.security.Security
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowKeyGenParameterSpec::class, ShadowKeyGenParameterSpecBuilder::class])
class GoogleAuthManagerTest {

    companion object {
        private const val TEST_CLIENT_ID = "1046992832918-testclient.apps.googleusercontent.com"
        private const val TEST_REDIRECT_URI = "com.googleusercontent.apps.1046992832918-testclient:/oauth2redirect"

        @BeforeClass
        @JvmStatic
        fun setUpSecurityProvider() {
            if (Security.getProvider("AndroidKeyStore") == null) {
                Security.addProvider(FakeAndroidKeyStoreProvider())
            }
        }
    }

    private lateinit var context: Context
    private lateinit var accountStore: GoogleAccountStore
    private val clock = AtomicLong(1_700_000_000_000L)

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        accountStore = GoogleAccountStore(context)
        clock.set(1_700_000_000_000L)
        runBlocking { accountStore.clearProfile() }
    }

    private fun mockHttpClient(handler: (Request, String) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val body = Buffer().apply { req.body?.writeTo(this) }.readUtf8()
                handler(req, body)
            })
            .build()

    private fun jsonResponse(request: Request, code: Int, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", "application/json")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    private fun createManager(
        clientId: String = TEST_CLIENT_ID,
        redirectUri: String = TEST_REDIRECT_URI,
        isDriveReadOnlyEnabled: Boolean = false,
        handler: (Request, String) -> Response = { req, _ -> jsonResponse(req, 500, "{}") }
    ): GoogleAuthManager = GoogleAuthManager(
        accountStore = accountStore,
        okHttpClient = mockHttpClient(handler),
        clientId = clientId,
        redirectUri = redirectUri,
        isDriveReadOnlyEnabled = isDriveReadOnlyEnabled,
        clockMillis = { clock.get() }
    )

    private fun awaitStartedAuthUri(activity: Activity): Uri {
        val shadow = Shadows.shadowOf(activity)
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val intent = shadow.nextStartedActivity
            if (intent?.data != null) return intent.data!!
            Thread.sleep(10L)
        }
        error("Timed out waiting for browser auth intent")
    }

    @Test
    fun computeCodeChallenge_matchesRfc7636Vector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            GoogleAuthManager.computeCodeChallenge(verifier)
        )
    }

    @Test
    fun buildAuthorizeUrl_includesPkceOfflineAndIncrementalParams() {
        val manager = createManager()
        val url = manager.buildAuthorizeUrl(
            scopes = GoogleAuthManager.SIGN_IN_SCOPES,
            state = "state-123",
            codeVerifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk",
            loginHint = "reader@example.com",
            prompt = "consent"
        )
        val uri = Uri.parse(url)

        assertEquals("https", uri.scheme)
        assertEquals("accounts.google.com", uri.host)
        assertEquals(TEST_CLIENT_ID, uri.getQueryParameter("client_id"))
        assertEquals(TEST_REDIRECT_URI, uri.getQueryParameter("redirect_uri"))
        assertEquals("code", uri.getQueryParameter("response_type"))
        assertEquals("S256", uri.getQueryParameter("code_challenge_method"))
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", uri.getQueryParameter("code_challenge"))
        assertEquals("offline", uri.getQueryParameter("access_type"))
        assertEquals("true", uri.getQueryParameter("include_granted_scopes"))
        assertEquals("consent", uri.getQueryParameter("prompt"))
        assertEquals("reader@example.com", uri.getQueryParameter("login_hint"))
        assertEquals(GoogleAuthManager.SIGN_IN_SCOPES.joinToString(" "), uri.getQueryParameter("scope"))
    }

    @Test
    fun signIn_whenClientUnconfigured_returnsNotConfiguredFailure() = runBlocking {
        val manager = createManager(clientId = "", redirectUri = "")
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        val result = manager.signIn(activity)

        assertTrue(result.exceptionOrNull() is GoogleNotConfiguredException)
    }

    @Test
    fun signIn_exchangesPkceCodeFetchesProfileAndPersistsEncryptedTokens() = runBlocking {
        val capturedTokenBody = CopyOnWriteArrayList<String>()
        val manager = createManager { req, body ->
            when {
                req.url.toString().contains("/token") -> {
                    capturedTokenBody.add(body)
                    jsonResponse(
                        req,
                        200,
                        """
                        {
                          "access_token": "ya29.initial",
                          "refresh_token": "1//refresh-initial",
                          "expires_in": 3600,
                          "scope": "openid email profile ${GoogleAuthManager.DRIVE_APPDATA_SCOPE}"
                        }
                        """.trimIndent()
                    )
                }
                req.url.toString().contains("/userinfo") -> {
                    assertEquals("Bearer ya29.initial", req.header("Authorization"))
                    jsonResponse(
                        req,
                        200,
                        """{"email":"madoka@example.com","name":"Madoka","picture":"https://example.com/a.png"}"""
                    )
                }
                else -> error("Unexpected request: ${req.url}")
            }
        }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        val signInDeferred = async(Dispatchers.IO) { manager.signIn(activity) }
        val authUri = awaitStartedAuthUri(activity)
        val state = requireNotNull(authUri.getQueryParameter("state"))

        // Mismatched scheme and mismatched state must be ignored without resolving signIn.
        manager.handleRedirectUri(Uri.parse("other-scheme:/oauth2redirect?code=bad&state=$state"))
        manager.handleRedirectUri(Uri.parse("$TEST_REDIRECT_URI?code=bad&state=wrong-state"))
        assertFalse(signInDeferred.isCompleted)

        manager.handleRedirectUri(Uri.parse("$TEST_REDIRECT_URI?code=auth-code-1&state=$state"))
        val profile = withTimeout(5_000L) { signInDeferred.await().getOrThrow() }

        assertEquals("madoka@example.com", profile.email)
        assertEquals("Madoka", profile.displayName)
        assertEquals("https://example.com/a.png", profile.profilePictureUri)
        assertTrue(profile.isConnected)

        val tokenBody = capturedTokenBody.single()
        assertTrue(tokenBody.contains("grant_type=authorization_code"))
        assertTrue(tokenBody.contains("code=auth-code-1"))
        assertTrue(tokenBody.contains("code_verifier="))
        assertFalse(tokenBody.contains("client_secret"))

        val storedTokens = accountStore.tokensFlow.first()
        assertEquals("ya29.initial", storedTokens.accessToken)
        assertEquals("1//refresh-initial", storedTokens.refreshToken)
        assertTrue(GoogleAuthManager.DRIVE_APPDATA_SCOPE in storedTokens.grantedScopes)
    }

    @Test
    fun signIn_whenDriveAppDataScopeUnchecked_failsWithIncompleteException() = runBlocking {
        val manager = createManager { req, _ ->
            jsonResponse(
                req,
                200,
                """
                {
                  "access_token": "ya29.partial",
                  "refresh_token": "1//refresh-partial",
                  "expires_in": 3600,
                  "scope": "openid email profile"
                }
                """.trimIndent()
            )
        }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        val signInDeferred = async(Dispatchers.IO) { manager.signIn(activity) }
        val authUri = awaitStartedAuthUri(activity)
        val state = requireNotNull(authUri.getQueryParameter("state"))

        manager.handleRedirectUri(Uri.parse("$TEST_REDIRECT_URI?code=partial-code&state=$state"))
        val result = withTimeout(5_000L) { signInDeferred.await() }

        assertTrue(result.exceptionOrNull() is GoogleAuthIncompleteException)
        assertFalse(accountStore.profileFlow.first().isConfigured)
    }

    @Test
    fun signIn_cancelledWhenHostResumesWithoutCallback() = runBlocking {
        val manager = createManager()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

        val signInDeferred = async(Dispatchers.IO) { manager.signIn(activity) }
        awaitStartedAuthUri(activity)
        manager.cancelAwaitingBrowserOnResume()

        val result = withTimeout(5_000L) { signInDeferred.await() }
        assertTrue(result.exceptionOrNull() is GoogleAuthCancelledException)
    }

    @Test
    fun incrementalScopeAuth_upgradesMissingDriveFileScopeAndPreservesRefreshToken() = runBlocking {
        accountStore.saveSession(
            profile = GoogleAccountProfile(
                email = "reader@example.com",
                displayName = "Reader",
                isConnected = true
            ),
            tokens = GoogleAuthTokens(
                accessToken = "ya29.appdata",
                refreshToken = "1//existing-refresh",
                expiresAtMillis = clock.get() + 3_600_000L,
                grantedScopes = setOf("openid", "email", GoogleAuthManager.DRIVE_APPDATA_SCOPE)
            )
        )

        val manager = createManager(isDriveReadOnlyEnabled = false) { req, _ ->
            jsonResponse(
                req,
                200,
                """
                {
                  "access_token": "ya29.upgraded",
                  "expires_in": 3600,
                  "scope": "openid email ${GoogleAuthManager.DRIVE_APPDATA_SCOPE} ${GoogleAuthManager.DRIVE_FILE_SCOPE}"
                }
                """.trimIndent()
            )
        }

        // Before incremental auth, browse token must request drive.file resolution.
        val before = manager.getDriveBrowseAccessToken()
        val resolution = before.exceptionOrNull() as? GoogleAuthResolutionRequiredException
        assertEquals(
            listOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE, GoogleAuthManager.DRIVE_FILE_SCOPE),
            resolution?.requiredScopes
        )

        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val authDeferred = async(Dispatchers.IO) {
            manager.authorizeScopes(activity, resolution!!.requiredScopes)
        }
        val authUri = awaitStartedAuthUri(activity)
        assertEquals("reader@example.com", authUri.getQueryParameter("login_hint"))
        assertEquals("true", authUri.getQueryParameter("include_granted_scopes"))
        val state = requireNotNull(authUri.getQueryParameter("state"))

        manager.handleRedirectUri(Uri.parse("$TEST_REDIRECT_URI?code=inc-code&state=$state"))
        withTimeout(5_000L) { authDeferred.await().getOrThrow() }

        val storedTokens = accountStore.tokensFlow.first()
        assertEquals("ya29.upgraded", storedTokens.accessToken)
        assertEquals("1//existing-refresh", storedTokens.refreshToken)
        assertTrue(GoogleAuthManager.DRIVE_FILE_SCOPE in storedTokens.grantedScopes)
        assertEquals("ya29.upgraded", manager.getDriveBrowseAccessToken().getOrThrow())
    }

    @Test
    fun getAccessToken_refreshesExpiredTokenAndHandlesInvalidGrant() = runBlocking {
        accountStore.saveSession(
            profile = GoogleAccountProfile(
                email = "reader@example.com",
                displayName = "Reader",
                isConnected = true
            ),
            tokens = GoogleAuthTokens(
                accessToken = "ya29.expired",
                refreshToken = "1//refresh-1",
                expiresAtMillis = clock.get() + 30_000L,
                grantedScopes = setOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE)
            )
        )

        var failWithInvalidGrant = false
        val manager = createManager { req, body ->
            assertTrue(body.contains("grant_type=refresh_token"))
            assertTrue(body.contains("refresh_token=1%2F%2Frefresh-1"))
            if (failWithInvalidGrant) {
                jsonResponse(req, 400, """{"error":"invalid_grant","error_description":"Token has been revoked."}""")
            } else {
                jsonResponse(
                    req,
                    200,
                    """{"access_token":"ya29.refreshed","expires_in":3600,"scope":"${GoogleAuthManager.DRIVE_APPDATA_SCOPE}"}"""
                )
            }
        }

        val refreshed = manager.getAccessToken().getOrThrow()
        assertEquals("ya29.refreshed", refreshed)

        failWithInvalidGrant = true
        val revoked = manager.getAccessToken(forceRefresh = true)
        val resolution = revoked.exceptionOrNull() as? GoogleAuthResolutionRequiredException
        assertEquals(listOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE), resolution?.requiredScopes)
        assertEquals("", accountStore.tokensFlow.first().refreshToken)
        assertTrue(accountStore.profileFlow.first().isConfigured)
    }

    @Test
    fun signOut_clearsLocalSessionAndAttemptsTokenRevocation() = runBlocking {
        accountStore.saveSession(
            profile = GoogleAccountProfile(
                email = "reader@example.com",
                displayName = "Reader",
                isConnected = true
            ),
            tokens = GoogleAuthTokens(
                accessToken = "ya29.active",
                refreshToken = "1//refresh-revoke",
                expiresAtMillis = clock.get() + 3_600_000L,
                grantedScopes = setOf(GoogleAuthManager.DRIVE_APPDATA_SCOPE)
            )
        )

        val revokedBodies = CopyOnWriteArrayList<String>()
        val manager = createManager { req, body ->
            if (req.url.toString().contains("/revoke")) {
                revokedBodies.add(body)
            }
            jsonResponse(req, 200, "{}")
        }

        manager.signOut()

        assertFalse(accountStore.profileFlow.first().isConfigured)
        assertEquals("", accountStore.tokensFlow.first().accessToken)
        val deadline = System.currentTimeMillis() + 3_000L
        while (revokedBodies.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
        }
        assertEquals(1, revokedBodies.size)
        assertTrue(revokedBodies.single().contains("token=1%2F%2Frefresh-revoke"))
        assertNull(accountStore.profileFlow.first().profilePictureUri)
    }
}
