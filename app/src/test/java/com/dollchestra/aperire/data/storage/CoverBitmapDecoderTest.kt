package com.dollchestra.aperire.data.storage

import com.dollchestra.aperire.data.storage.CoverBitmapDecoder
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class CoverBitmapDecoderTest {

    @Test
    fun decodeSampled_zeroOrNegativeDimensions_returnsNullWithoutInvokingDecoder() {
        val dummyFile = File("dummy.jpg")
        assertNull(CoverBitmapDecoder.decodeSampled(dummyFile, 0, 100))
        assertNull(CoverBitmapDecoder.decodeSampled(dummyFile, 100, 0))
        assertNull(CoverBitmapDecoder.decodeSampled(dummyFile, -10, 100))
        assertNull(CoverBitmapDecoder.decodeSampled(dummyFile, 100, -10))
        assertNull(CoverBitmapDecoder.decodeSampled(dummyFile, 0, 0))
    }
}
