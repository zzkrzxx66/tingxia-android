package com.tingxia.app.data.remote

import java.util.Base64

/**
 * Decodes TTVideoEngine's `spade_a` wrapped `encryption_key` into the raw 16-byte AES-128 key
 * used by ISO-BMFF CENC (`AES-128-CTR`) audio streams.
 */
object FqSpadeADecoder {

    fun decode(encoded: String): ByteArray {
        val raw = try {
            Base64.getDecoder().decode(encoded.trim())
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("invalid encryption_key", e)
        }
        if (raw.size < 4) {
            throw IllegalArgumentException("encryption_key wrapper is too short")
        }
        val trailerLen = ((raw[0].toInt() and 0xFF) xor (raw[1].toInt() and 0xFF) xor (raw[2].toInt() and 0xFF)) - '0'.code
        if (trailerLen < 0 || trailerLen >= raw.size - 1) {
            throw IllegalArgumentException("invalid encryption_key wrapper")
        }
        val decodedLen = raw.size - 1 - trailerLen
        if (decodedLen < 3) {
            throw IllegalArgumentException("invalid encryption_key payload length")
        }
        val decoded = ByteArray(decodedLen)
        var previousEven = 0xFA
        var previousOdd = 0x55
        for (index in 0 until decodedLen) {
            val value = raw[1 + index].toInt() and 0xFF
            val mask = if ((index and 1) == 1) previousOdd else previousEven
            decoded[index] = ((0xEB - Integer.bitCount(index) + (value xor mask)) and 0xFF).toByte()
            if ((index and 1) == 1) {
                previousOdd = value
            } else {
                previousEven = value
            }
        }
        val firstByte = decoded[0].toInt() and 0xFF
        val markerLen = when {
            firstByte in '0'.code..'9'.code -> firstByte - '0'.code
            firstByte in 'a'.code..'f'.code -> firstByte - 'a'.code + 10
            firstByte in 'A'.code..'F'.code -> firstByte - 'A'.code + 10
            else -> throw IllegalArgumentException("invalid decoded encryption_key marker")
        }
        if (markerLen <= 0 || markerLen > decodedLen - 2) {
            throw IllegalArgumentException("invalid decoded encryption_key")
        }
        val hexStart = 1
        val hexEnd = decodedLen - markerLen
        val hexLen = hexEnd - hexStart
        if (hexLen != 32) {
            throw IllegalArgumentException("decoded AES key is not 16 bytes")
        }
        val key = ByteArray(16)
        for (i in 0 until 16) {
            val hi = hexDigit(decoded[hexStart + i * 2].toInt() and 0xFF)
            val lo = hexDigit(decoded[hexStart + i * 2 + 1].toInt() and 0xFF)
            if (hi < 0 || lo < 0) {
                throw IllegalArgumentException("invalid decoded AES key")
            }
            key[i] = ((hi shl 4) or lo).toByte()
        }
        return key
    }

    private fun hexDigit(ch: Int): Int = when (ch) {
        in '0'.code..'9'.code -> ch - '0'.code
        in 'a'.code..'f'.code -> ch - 'a'.code + 10
        in 'A'.code..'F'.code -> ch - 'A'.code + 10
        else -> -1
    }
}
