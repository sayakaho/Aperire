package com.dollchestra.aperire.data.extension

import com.dollchestra.aperire.data.extension.repo.compareExtensionVersions
import com.dollchestra.aperire.data.extension.repo.sha256Hex
import com.dollchestra.aperire.data.extension.runtime.ExtensionCookiePersistence
import com.dollchestra.aperire.data.extension.runtime.ExtensionHtmlBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionHttpBridge
import com.dollchestra.aperire.data.extension.runtime.ExtensionScopedCookieJar
import com.dollchestra.aperire.data.extension.runtime.HostHttpRequestDto
import com.dollchestra.aperire.data.extension.runtime.HostHttpResponseDto
import com.dollchestra.aperire.data.extension.runtime.HostRateLimiter
import com.dollchestra.aperire.data.extension.runtime.InMemoryExtensionKvStorage
import com.dollchestra.aperire.data.extension.runtime.hasSatisfiedSessionCookies
import com.dollchestra.aperire.data.extension.runtime.parseWebViewDomainCookies
import com.dollchestra.aperire.domain.extension.ExtensionAuthSpec
import com.dollchestra.aperire.domain.extension.ExtensionDomainBlockedException
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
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
import org.junit.Assert.fail
import org.junit.Test

class ExtensionRuntimeTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `html bridge sanitizes scripts and inline styles while preserving ruby and emphasisDots`() {
        val bridge = ExtensionHtmlBridge()
        val dirty = """
            <p style="color:red" onclick="alert(1)">彼女は<ruby><rb>星</rb><rt>ほし</rt></ruby>を見た。</p>
            <p><em class="emphasisDots">重要</em><script>evil()</script></p>
        """.trimIndent()

        val cleaned = bridge.cleanChapterHtml(dirty)
        assertTrue(cleaned.contains("<ruby><rb>星</rb><rt>ほし</rt></ruby>"))
        assertTrue(cleaned.contains("""class="emphasisDots""""))
        assertFalse(cleaned.contains("<script"))
        assertFalse(cleaned.contains("onclick"))
        assertFalse(cleaned.contains("style="))

        val firstJson = bridge.selectFirst("""<div><a href="/works/1">Title</a></div>""", "a")
        assertTrue(firstJson.contains(""""text":"Title"""") && firstJson.contains(""""href":"/works/1""""))
        val nextDataJson = bridge.selectFirst(
            """<html><body><script id="__NEXT_DATA__" type="application/json">{"props":{"ok":true}}</script></body></html>""",
            "script#__NEXT_DATA__",
        )
        assertTrue(nextDataJson.contains("""\"props\":{\"ok\":true}"""))
        assertEquals("null", bridge.selectFirst("<div></div>", ".missing"))
    }

    @Test
    fun `http bridge enforces declared domain whitelist`() = runBlocking {
        val bridge = ExtensionHttpBridge(
            extensionId = "jp.kakuyomu",
            allowedDomains = setOf("kakuyomu.jp"),
            baseClient = OkHttpClient(),
        )

        assertTrue(bridge.isHostAllowed("kakuyomu.jp"))
        assertTrue(bridge.isHostAllowed("m.kakuyomu.jp"))
        assertFalse(bridge.isHostAllowed("evil-kakuyomu.jp"))
        assertFalse(bridge.isHostAllowed("example.com"))

        try {
            bridge.fetch(HostHttpRequestDto(url = "https://example.com/steal"))
            fail("Expected ExtensionDomainBlockedException")
        } catch (_: ExtensionDomainBlockedException) {
            // Expected
        }
    }

    @Test
    fun `http bridge serializes responses preserves host user-agent and blocks cross-domain redirects`() = runBlocking {
        var observedUserAgent: String? = null
        var observedCustomHeader: String? = null

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                observedUserAgent = req.header("User-Agent")
                observedCustomHeader = req.header("X-Test")
                val finalReq = if (req.url.encodedPath == "/redirect-outside") {
                    Request.Builder().url("https://evil.example/leak").build()
                } else {
                    req
                }
                Response.Builder()
                    .request(finalReq)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("X-Server-Tag", "ok")
                    .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val bridge = ExtensionHttpBridge(
            extensionId = "jp.kakuyomu",
            allowedDomains = setOf("kakuyomu.jp"),
            baseClient = fakeClient,
            rateLimiter = HostRateLimiter(minIntervalMs = 0L),
        )

        val responseRaw = bridge.fetchJson(
            """{"url":"https://kakuyomu.jp/works/1","headers":{"User-Agent":"spoof","X-Test":"yes"}}"""
        )
        val response = json.decodeFromString<HostHttpResponseDto>(responseRaw)
        assertEquals(200, response.status)
        assertEquals("""{"ok":true}""", response.body)
        assertEquals("ok", response.headers["x-server-tag"])
        assertEquals("yes", observedCustomHeader)
        assertTrue(observedUserAgent.orEmpty().contains("Aperire/"))

        try {
            bridge.fetch(HostHttpRequestDto(url = "https://kakuyomu.jp/redirect-outside"))
            fail("Expected ExtensionDomainBlockedException on cross-domain redirect")
        } catch (_: ExtensionDomainBlockedException) {
            // Expected
        }
    }

    @Test
    fun `downloadBytes allows external https image cdns without cookies and blocks unsafe targets`() = runBlocking {
        var cookieJarReadForExternal = false
        val fakeCookieJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                if (url.host != "kakuyomu.jp") {
                    cookieJarReadForExternal = true
                }
                return listOf(
                    Cookie.Builder().name("session").value("secret").domain("kakuyomu.jp").path("/").build(),
                )
            }
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val (contentType, payload) = when (req.url.encodedPath) {
                    "/cover.webp" -> "image/webp" to byteArrayOf(0x52, 0x49, 0x46, 0x46)
                    "/not-an-image" -> "text/html; charset=utf-8" to "<html>nope</html>".toByteArray()
                    else -> "image/png" to byteArrayOf(1, 2, 3)
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", contentType)
                    .body(payload.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()

        val bridge = ExtensionHttpBridge(
            extensionId = "jp.kakuyomu",
            allowedDomains = setOf("kakuyomu.jp"),
            baseClient = fakeClient,
            cookieJar = fakeCookieJar,
            rateLimiter = HostRateLimiter(minIntervalMs = 0L),
        )

        val downloaded = bridge.downloadBytes("https://cdn.kdkw.jp/cover.webp")
        assertEquals(4, downloaded.size)
        assertFalse(cookieJarReadForExternal)

        for (blockedUrl in listOf(
            "http://cdn.kdkw.jp/cover.webp",
            "https://localhost/cover.webp",
            "https://127.0.0.1/cover.webp",
            "https://internal.local/cover.webp",
        )) {
            try {
                bridge.downloadBytes(blockedUrl)
                fail("Expected ExtensionDomainBlockedException for $blockedUrl")
            } catch (_: ExtensionDomainBlockedException) {
                // Expected
            }
        }

        try {
            bridge.downloadBytes("https://cdn.kdkw.jp/not-an-image")
            fail("Expected IOException for non-image external Content-Type")
        } catch (_: IOException) {
            // Expected
        }
    }

    @Test
    fun `in-memory kv storage reads updates and deletes keys`() {
        val storage = InMemoryExtensionKvStorage()
        assertNull(storage.get("cursor"))
        storage.set("cursor", "page-2")
        assertEquals("page-2", storage.get("cursor"))
        storage.set("cursor", null)
        assertNull(storage.get("cursor"))
    }

    @Test
    fun `scoped cookie jar isolates domains expires stale entries and reloads after invalidation`() {
        val backing = linkedMapOf<String, List<Cookie>>()
        val persistence = object : ExtensionCookiePersistence {
            override fun loadCookies(extensionId: String): List<Cookie> = backing[extensionId].orEmpty()
            override fun saveCookies(extensionId: String, cookies: List<Cookie>) {
                backing[extensionId] = cookies
            }
            override fun clearCookies(extensionId: String) {
                backing.remove(extensionId)
            }
        }

        val jar = ExtensionScopedCookieJar("jp.kakuyomu", persistence)
        val kakuyomuUrl = "https://kakuyomu.jp/my".toHttpUrl()
        val otherUrl = "https://other.example/my".toHttpUrl()
        val future = System.currentTimeMillis() + 3_600_000L
        val past = System.currentTimeMillis() - 1_000L

        jar.saveFromResponse(
            kakuyomuUrl,
            listOf(
                Cookie.Builder().name("session").value("v1").domain("kakuyomu.jp").path("/").expiresAt(future).build(),
                Cookie.Builder().name("expired").value("old").domain("kakuyomu.jp").path("/").expiresAt(past).build(),
            ),
        )

        assertEquals(listOf("session=v1"), jar.loadForRequest(kakuyomuUrl).map { "${it.name}=${it.value}" })
        assertTrue(jar.loadForRequest(otherUrl).isEmpty())

        // External sync writes a refreshed session cookie; invalidating the cache must observe it.
        persistence.saveCookies(
            "jp.kakuyomu",
            listOf(
                Cookie.Builder().name("session").value("v2").domain("kakuyomu.jp").path("/").expiresAt(future).build(),
            ),
        )
        assertEquals(listOf("session=v1"), jar.loadForRequest(kakuyomuUrl).map { "${it.name}=${it.value}" })
        jar.invalidateCache()
        assertEquals(listOf("session=v2"), jar.loadForRequest(kakuyomuUrl).map { "${it.name}=${it.value}" })
    }

    @Test
    fun `version comparison and sha256 helper handle multi-segment versions and digests`() {
        assertTrue(compareExtensionVersions("1.2.10", "1.2.2") > 0)
        assertEquals(0, compareExtensionVersions("1.0", "1.0.0"))
        assertTrue(compareExtensionVersions("1.9.9", "2.0.0") < 0)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun `session cookie precondition rejects empty expired blank or wrong-domain cookies`() {
        val now = 1_700_000_000_000L
        val authAnyCookie = ExtensionAuthSpec(
            loginUrl = "https://kakuyomu.jp/auth/login",
            cookieDomains = listOf("kakuyomu.jp"),
            requiredCookieNames = emptyList(),
        )
        val authNamedCookie = authAnyCookie.copy(requiredCookieNames = listOf("session_id"))

        assertFalse(hasSatisfiedSessionCookies(emptyList(), authAnyCookie, nowMs = now))

        val expired = listOf(
            Cookie.Builder().name("session_id").value("abc").domain("kakuyomu.jp").path("/").expiresAt(now - 1L).build(),
        )
        assertFalse(hasSatisfiedSessionCookies(expired, authAnyCookie, nowMs = now))

        val blankValue = parseWebViewDomainCookies(mapOf("kakuyomu.jp" to "session_id=; empty="), nowMs = now)
        assertFalse(hasSatisfiedSessionCookies(blankValue, authAnyCookie, nowMs = now))

        val wrongDomain = parseWebViewDomainCookies(mapOf("evil-kakuyomu.jp" to "session_id=abc"), nowMs = now)
        assertFalse(hasSatisfiedSessionCookies(wrongDomain, authAnyCookie, nowMs = now))

        val otherCookie = parseWebViewDomainCookies(mapOf("kakuyomu.jp" to "ga=123"), nowMs = now)
        assertTrue(hasSatisfiedSessionCookies(otherCookie, authAnyCookie, nowMs = now))
        assertFalse(hasSatisfiedSessionCookies(otherCookie, authNamedCookie, nowMs = now))

        val subdomainSession = parseWebViewDomainCookies(mapOf("m.kakuyomu.jp" to "session_id=tok"), nowMs = now)
        assertTrue(hasSatisfiedSessionCookies(subdomainSession, authNamedCookie, nowMs = now))
    }
}
