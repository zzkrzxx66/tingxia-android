package com.tingxia.app.download

import com.tingxia.app.music.download.FlacCover
import com.tingxia.app.music.download.readBoundedBytes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class FlacCoverAndBoundedReadTest {

    @Test
    fun flacCoverJpegParser_skipsFillFFHandlesRstAndStopsAtSos() {
        // SOI + TEM(0x01) + RST0(0xD0) + fill 0xFF 0xFF + SOF0(0xC0) with width=640, height=480
        val validJpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), // SOI
            0xFF.toByte(), 0x01.toByte(), // TEM (standalone)
            0xFF.toByte(), 0xD0.toByte(), // RST0 (standalone)
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xC0.toByte(), // padded SOF0
            0x00, 0x0B, // length = 11
            0x08, // precision
            0x01, 0xE0.toByte(), // height = 480
            0x02, 0x80.toByte(), // width = 640
            0x01, 0x01, 0x11, 0x00,
        )
        assertEquals(640 to 480, FlacCover.parseImageSize(validJpeg))

        // SOI + SOS(0xDA) followed by entropy bytes mimicking a fake SOF0: must stop at SOS and return 0x0.
        val sosBeforeSof = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xDA.toByte(), // SOS
            0xFF.toByte(), 0xC0.toByte(), // fake SOF inside scan payload
            0x00, 0x0B,
            0x08,
            0x01, 0xE0.toByte(),
            0x02, 0x80.toByte(),
            0x01, 0x01, 0x11, 0x00,
        )
        assertEquals(0 to 0, FlacCover.parseImageSize(sosBeforeSof))
    }

    @Test
    fun readBoundedBytes_supportsChunkedStreamsAndEnforcesCap() {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        assertArrayEquals(payload, readBoundedBytes(ByteArrayInputStream(payload), 1024))
        assertNull(readBoundedBytes(ByteArrayInputStream(payload), 1023))
        assertNull(readBoundedBytes(ByteArrayInputStream(ByteArray(0)), 1024))
    }
}
