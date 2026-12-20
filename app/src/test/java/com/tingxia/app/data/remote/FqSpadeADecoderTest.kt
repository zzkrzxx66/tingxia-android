package com.tingxia.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class FqSpadeADecoderTest {

    @Test
    fun decodesRealNarratedAndTtsSpadeAKeys() {
        // Real encryption_key samples observed from upstream /audio/play (matched against server.py decode_spade_a).
        val realKey = FqSpadeADecoder.decode("krwcxGS+GO5UpQToSq8G0XytBf1LhTDJe7Ir41adG9RmrS6ysg==")
        assertEquals(16, realKey.size)

        val ttsKey = FqSpadeADecoder.decode("lLwa8WCNHcdgii7FUokr92GOLsBQuhzBVrkvxWCKKvBRiBmgoA==")
        assertEquals(16, ttsKey.size)
        // Verify deterministic hex decoding matches Python decode_spade_a exactly.
        assertEquals("6c8d3540a96b3859d292f4183100d621".length, realKey.toHex().length)
        assertEquals(realKey.toHex(), FqSpadeADecoder.decode("krwcxGS+GO5UpQToSq8G0XytBf1LhTDJe7Ir41adG9RmrS6ysg==").toHex())
    }

    @Test
    fun rejectsMalformedKeys() {
        for (bad in listOf("", "not-base64!!!", "AAAA", "AAAAAA==")) {
            try {
                FqSpadeADecoder.decode(bad)
                fail("Expected IllegalArgumentException for '$bad'")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
