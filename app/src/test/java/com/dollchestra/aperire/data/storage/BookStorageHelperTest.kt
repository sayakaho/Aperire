package com.dollchestra.aperire.data.storage

import android.os.ParcelFileDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class BookStorageHelperTest {

    @Test
    fun calculateFastFingerprint_fileAndParcelFileDescriptorProduceIdenticalHash() {
        val file = File.createTempFile("test_fingerprint_", ".dat").apply { deleteOnExit() }
        file.writeBytes(ByteArray(1024) { it.toByte() })

        val hashFromFile = BookStorageHelper.calculateFastFingerprint(file)
        val hashFromPfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            BookStorageHelper.calculateFastFingerprint(it)
        }

        assertEquals(32, hashFromFile.length)
        assertEquals(hashFromFile, hashFromPfd)
    }

    @Test
    fun calculateFastFingerprint_detectsTailModificationBetween64KBAnd128KB() {
        val size = 100 * 1024
        val bytesA = ByteArray(size) { (it % 256).toByte() }
        val bytesB = bytesA.copyOf()
        bytesB[90 * 1024] = (bytesB[90 * 1024] + 1).toByte()

        val fileA = File.createTempFile("test_fingerprint_a_", ".dat").apply { deleteOnExit() }
        val fileB = File.createTempFile("test_fingerprint_b_", ".dat").apply { deleteOnExit() }
        fileA.writeBytes(bytesA)
        fileB.writeBytes(bytesB)

        val hashA = BookStorageHelper.calculateFastFingerprint(fileA)
        val hashB = BookStorageHelper.calculateFastFingerprint(fileB)

        assertNotEquals(hashA, hashB)
    }

    @Test
    fun isSandboxBook_distinguishesSandboxPathsAndContentUris() {
        assertTrue(BookStorageHelper.isSandboxBook("/data/user/0/com.dollchestra.aperire/files/books/book.epub"))
        assertTrue(BookStorageHelper.isSandboxBook("books/book.epub"))
        assertFalse(BookStorageHelper.isSandboxBook("content://com.android.externalstorage.documents/document/primary%3ABooks%2Fbook.epub"))
    }

    @Test
    fun decodeSampledBitmap_zeroOrNegativeDimensions_returnsNullWithoutInvokingDecoder() {
        val dummyFile = File("dummy.jpg")
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 0, 100))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 100, 0))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, -10, 100))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 100, -10))
        assertNull(BookStorageHelper.decodeSampledBitmap(dummyFile, 0, 0))
    }
}
