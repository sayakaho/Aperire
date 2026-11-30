package com.dollchestra.aperire.ui.navigation

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ExternalBookImportTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun extractExternalBookRequest_actionView_consumesIntentAndMarksOpenImmediately() {
        val uri = Uri.parse("content://com.external.files/document/novel.epub")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setDataAndType(uri, "application/epub+zip")
        }

        val request = extractExternalBookRequest(intent, context, requestId = 1L)

        assertNotNull(request)
        assertEquals(1L, request!!.id)
        assertEquals(listOf(uri), request.uris)
        assertEquals("application/epub+zip", request.mimeType)
        assertTrue(request.openImmediately)

        // Intent must be consumed so configuration changes do not replay the import.
        assertNull(intent.action)
        assertNull(intent.data)
        assertNull(extractExternalBookRequest(intent, context, requestId = 2L))
    }

    @Test
    fun extractExternalBookRequest_actionSendMultiple_readsExtraStreamAndDeduplicates() {
        val uri1 = Uri.parse("content://com.external.files/book1.mobi")
        val uri2 = Uri.parse("content://com.external.files/book2.azw3")
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "application/octet-stream"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri1, uri2, uri1))
        }

        val request = extractExternalBookRequest(intent, context, requestId = 3L)

        assertNotNull(request)
        assertEquals(listOf(uri1, uri2), request!!.uris)
        assertFalse(request.openImmediately)
    }

    @Test
    fun extractExternalBookRequest_actionSend_fallsBackToClipData() {
        val uri = Uri.parse("content://com.external.files/story.txt")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            clipData = ClipData.newRawUri("book", uri)
        }

        val request = extractExternalBookRequest(intent, context, requestId = 4L)

        assertNotNull(request)
        assertEquals(listOf(uri), request!!.uris)
        assertFalse(request.openImmediately)
    }

    @Test
    fun isSafeExternalBookUri_rejectsOwnFileProviderPrivatePathsAndUnsupportedSchemes() {
        val ownProviderUri = Uri.parse("content://${context.packageName}.fileprovider/books/secret.epub")
        assertFalse(isSafeExternalBookUri(ownProviderUri, context))

        val privateFile = File(context.filesDir, "books/internal.epub")
        assertFalse(isSafeExternalBookUri(Uri.fromFile(privateFile), context))

        assertFalse(isSafeExternalBookUri(Uri.parse("https://example.com/book.epub"), context))

        val externalContent = Uri.parse("content://com.android.externalstorage.documents/document/book.epub")
        assertTrue(isSafeExternalBookUri(externalContent, context))

        val externalFile = File("/sdcard/Download/book.epub")
        assertTrue(isSafeExternalBookUri(Uri.fromFile(externalFile), context))
    }

    @Test
    fun resolveExternalDisplayName_usesExtensionOrFallsBackToMimeType() {
        assertEquals(
            "ThreeBody.epub",
            resolveExternalDisplayName("ThreeBody.epub", null, "application/octet-stream"),
        )
        assertEquals(
            "document.epub",
            resolveExternalDisplayName("document", null, "application/epub+zip"),
        )
        assertEquals(
            "12345.txt",
            resolveExternalDisplayName(null, "12345", "text/plain; charset=utf-8"),
        )
        assertEquals(
            "kindle.azw3",
            resolveExternalDisplayName("kindle", null, "application/vnd.amazon.mobi8-ebook"),
        )
        assertNull(
            resolveExternalDisplayName("photo.png", null, "image/png"),
        )
        assertNull(
            resolveExternalDisplayName("unknown_blob", null, "application/octet-stream"),
        )
    }
}
