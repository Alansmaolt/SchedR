package com.schedule.rachelding.ui.scan

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrDecoderTest {
    private val text = "SchedR-test-123"
    private val size = 256
    private val qr = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    private val decoder = QrDecoder()

    @Test fun paddedRotatedFrameWithOffset() {
        val stride = size + 32
        val buffer = ByteBuffer.allocateDirect(7 + stride * (size - 1) + size)
        for (y in 0 until size) for (x in 0 until size) {
            buffer.put(7 + y * stride + x, if (qr[y, size - 1 - x]) 0 else -1)
        }
        buffer.position(7)
        assertEquals(text, decoder.frame(buffer, size, size, stride, 1))
        assertEquals(7, buffer.position())
    }

    @Test fun reusableFrameBufferDoesNotRepeatLastResult() {
        val data = ByteArray(size * size) { if (qr[it % size, it / size]) 0 else -1 }
        val input = ByteBuffer.wrap(data)
        assertEquals(text, decoder.frame(input, size, size, size, 1))
        data.fill(0)
        assertNull(decoder.frame(input, size, size, size, 1))
    }

    @Test fun truncatedFrameIsSkipped() {
        assertNull(decoder.frame(ByteBuffer.allocate(size * size - 1), size, size, size, 1))
    }

    @Test fun normalAndInvertedPhotos() {
        val pixels = IntArray(size * size) { if (qr[it % size, it / size]) 0xff000000.toInt() else -1 }
        assertEquals(text, decoder.photo(pixels, size, size))
        pixels.indices.forEach { pixels[it] = pixels[it] xor 0xffffff }
        assertEquals(text, decoder.photo(pixels, size, size))
        pixels.fill(-1)
        assertNull(decoder.photo(pixels, size, size))
    }

    @Test fun photoSamplingBoundsBothOrientations() {
        assertEquals(1, QrDecoder.sampleSize(2048, 1000))
        assertEquals(2, QrDecoder.sampleSize(3024, 4032))
        assertEquals(4, QrDecoder.sampleSize(8000, 6000))
    }
}
