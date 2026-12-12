package com.dollchestra.aperire.data.diagnostics

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiagnosticLogManagerTest {

    private lateinit var tempDir: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "diag_test_${System.nanoTime()}").apply { mkdirs() }
        DiagnosticLogManager.resetForTest(tempDir)
    }

    @After
    fun tearDown() {
        DiagnosticLogManager.resetForTest(null)
        tempDir.deleteRecursively()
    }

    @Test
    fun recordSync_filtersDebugUnlessVerboseEnabledAndSanitizesSecrets() {
        DiagnosticLogManager.recordSync(Log.DEBUG, "TestTag", "debug-should-skip")
        DiagnosticLogManager.recordSync(Log.WARN, "TestTag", "warn token=superSecretToken123")

        val initialPreview = DiagnosticLogManager.readPreviewContent(context)
        assertFalse(initialPreview.runtimeLogText.contains("debug-should-skip"))
        assertTrue(initialPreview.runtimeLogText.contains("warn token=[REDACTED]"))
        assertFalse(initialPreview.runtimeLogText.contains("superSecretToken123"))

        DiagnosticLogManager.verboseLoggingEnabled = true
        DiagnosticLogManager.recordSync(Log.DEBUG, "TestTag", "debug-visible-now")

        val verbosePreview = DiagnosticLogManager.readPreviewContent(context)
        assertTrue(verbosePreview.runtimeLogText.contains("debug-visible-now"))
    }

    @Test
    fun recordCrashAndBuildReport_includesSanitizedStackTraceAndClearsCleanly() {
        val crashFile = DiagnosticLogManager.recordCrashSync(
            threadName = "main",
            throwable = IllegalStateException("Sync failed for user@example.com"),
            context = context,
        )
        assertNotNull(crashFile)

        val summary = DiagnosticLogManager.readStorageSummary(context)
        assertEquals(1, summary.crashCount)
        assertTrue(summary.totalLogBytes > 0L)

        val report = DiagnosticLogManager.buildDiagnosticReport(
            context = context,
            bookCount = 12,
            verboseEnabled = false,
            webViewDebuggingEnabled = false,
            engineSummary = "poolWarmed=true, poolReady=true, renderCrashes=0",
        )
        assertTrue(report.contains("Library Books: 12"))
        assertTrue(report.contains("u***@example.com"))
        assertFalse(report.contains("user@example.com"))
        assertTrue(report.contains("IllegalStateException"))

        DiagnosticLogManager.clearAllLogs(context)
        val cleared = DiagnosticLogManager.readStorageSummary(context)
        assertEquals(0, cleared.crashCount)
        assertEquals(0L, cleared.totalLogBytes)
    }

    @Test
    fun pendingCrashReport_tracksPromptedStateAndClearsWithLogs() {
        assertNull(DiagnosticLogManager.readPendingCrashReport(context))

        val crashFile = DiagnosticLogManager.recordCrashSync(
            threadName = "main",
            throwable = IllegalStateException("Token token=secret123 failed for reader@example.com"),
            context = context,
        )
        assertNotNull(crashFile)

        val pending = DiagnosticLogManager.readPendingCrashReport(context)
        assertNotNull(pending)
        assertEquals(crashFile!!.name, pending!!.fileName)
        assertTrue(pending.headline.orEmpty().contains("IllegalStateException"))
        assertFalse(pending.headline.orEmpty().contains("secret123"))
        assertFalse(pending.headline.orEmpty().contains("reader@example.com"))

        DiagnosticLogManager.markCrashPrompted(pending.fileName, context)
        assertNull(DiagnosticLogManager.readPendingCrashReport(context))

        val newerCrash = File(File(tempDir, "crashes"), "crash_20991231_235959.txt").apply {
            writeText(
                """
                === Aperire Uncaught Exception ===
                Time: 2099-12-31 23:59:59.000
                Thread: main

                java.lang.NullPointerException: Missing chapter
                """.trimIndent(),
                Charsets.UTF_8,
            )
        }
        val newerPending = DiagnosticLogManager.readPendingCrashReport(context)
        assertNotNull(newerPending)
        assertEquals(newerCrash.name, newerPending!!.fileName)
        assertEquals("java.lang.NullPointerException: Missing chapter", newerPending.headline)

        DiagnosticLogManager.clearAllLogs(context)
        assertNull(DiagnosticLogManager.readPendingCrashReport(context))
    }

    @Test
    fun buildPrefilledCrashIssueUrl_embedsRedactedCrashAndEnvironmentSummary() {
        val env = DiagnosticEnvironmentSnapshot(
            appVersionName = "0.1.1",
            appVersionCode = 1L,
            buildType = "release",
            packageName = "com.dollchestra.aperire",
            androidVersion = "16",
            apiLevel = 36,
            deviceModel = "Google Pixel 9",
            supportedAbis = "arm64-v8a",
            localeTag = "en-US",
            webView = WebViewPackageSnapshot("com.google.android.webview", "134.0.0.0"),
        )
        val rawCrash = buildString {
            appendLine("=== Aperire Uncaught Exception ===")
            appendLine("Time: 2026-12-07 20:00:00.000")
            appendLine("Thread: main")
            appendLine()
            appendLine("java.lang.IllegalStateException: Boom for alice@example.com")
            repeat(80) { index ->
                appendLine("\tat com.dollchestra.aperire.Reader.step$index(Reader.kt:$index)")
            }
        }

        val url = AppUpdateRepository.buildPrefilledCrashIssueUrl(
            env = env,
            crashText = rawCrash,
            engineSummary = "poolWarmed=true, poolReady=true, renderCrashes=0",
        )

        assertTrue(url.startsWith("${AppUpdateRepository.GITHUB_NEW_ISSUE}?"))
        val decoded = URLDecoder.decode(url, StandardCharsets.UTF_8.name())
        assertTrue(decoded.contains("title=[Crash] java.lang.IllegalStateException:"))
        assertTrue(decoded.contains("labels=bug"))
        assertTrue(decoded.contains("Aperire 0.1.1 (1) [release]"))
        assertTrue(decoded.contains("com.google.android.webview 134.0.0.0"))
        assertTrue(decoded.contains("a***@example.com"))
        assertFalse(decoded.contains("alice@example.com"))
        assertTrue(decoded.contains("…(truncated)…"))
    }
}
