package com.tingxia.app.data.remote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class FqMp4CencDecryptorTest {

    @Test
    fun decryptWholeAndUnalignedStreamingMatchBitForBitFaststartMp4a() {
        val key = ByteArray(16) { (it * 13 + 7).toByte() }
        val plainSamples = listOf(
            ByteArray(37) { (it + 1).toByte() },
            ByteArray(128) { (it * 3 + 5).toByte() },
            ByteArray(513) { (it * 7 + 11).toByte() },
            ByteArray(19) { (it * 17 + 23).toByte() },
            ByteArray(260) { (it * 29 + 31).toByte() },
        )
        val built = buildSyntheticEncryptedMp4(
            origFmt = "mp4a",
            key = key,
            plainSamples = plainSamples,
            faststart = true,
            ivSize = 8,
            useSubsamples = false,
            useCo64 = false,
        )

        val wholeDecrypted = FqMp4CencDecryptor.decryptWhole(built.encryptedMp4, key)
        assertEquals(built.encryptedMp4.size, wholeDecrypted.size)
        // Verify box headers were rewritten cleanly.
        val asAscii = String(wholeDecrypted, Charsets.ISO_8859_1)
        assertTrue(asAscii.contains("mp4a"))
        assertFalse(asAscii.contains("enca"))
        assertFalse(asAscii.contains("sinf"))
        assertFalse(asAscii.contains("senc"))
        assertFalse(asAscii.contains("saio"))
        assertFalse(asAscii.contains("saiz"))

        // Verify every sample payload recovered bit-for-bit.
        var cursor = built.mdatPayloadOffset
        for (expected in plainSamples) {
            val actual = wholeDecrypted.copyOfRange(cursor, cursor + expected.size)
            assertArrayEquals(expected, actual)
            cursor += expected.size
        }

        // Verify unaligned streaming decryption with prime chunk sizes matches decryptWhole bit-for-bit.
        val moovBytes = built.encryptedMp4.copyOfRange(built.moovOffset, built.moovEnd)
        val prepared = FqMp4CencDecryptor.parseMoov(
            moovBytes = moovBytes,
            moovFileOffset = built.moovOffset.toLong(),
            totalFileSize = built.encryptedMp4.size.toLong(),
            aesKey = key,
            prefixBytes = built.encryptedMp4.copyOfRange(0, built.moovEnd + 25),
        )
        assertTrue(prepared.isEncrypted)
        assertEquals(plainSamples.size, prepared.sampleCount)
        // Prefix including trailing 25 mdat bytes must already be decrypted.
        assertArrayEquals(
            wholeDecrypted.copyOfRange(0, built.moovEnd + 25),
            prepared.prefixBytes,
        )

        for (chunkSize in listOf(1, 7, 13, 16, 37, 127, 509)) {
            val streamed = built.encryptedMp4.copyOf()
            val cipher = prepared.createCipher()
            var pos = 0
            while (pos < streamed.size) {
                val len = minOf(chunkSize, streamed.size - pos)
                prepared.decryptSliceInPlace(pos.toLong(), streamed, pos, len, cipher)
                pos += len
            }
            assertArrayEquals("Mismatch for chunkSize=$chunkSize", wholeDecrypted, streamed)
        }
    }

    @Test
    fun supportsNonFaststartOpus16ByteIvCo64AndSubsamples() {
        val key = ByteArray(16) { (0xA0 + it).toByte() }
        val plainSamples = listOf(
            ByteArray(95) { (it * 5 + 3).toByte() },
            ByteArray(211) { (it * 11 + 9).toByte() },
            ByteArray(64) { (it * 19 + 2).toByte() },
        )
        val built = buildSyntheticEncryptedMp4(
            origFmt = "Opus",
            key = key,
            plainSamples = plainSamples,
            faststart = false,
            ivSize = 16,
            useSubsamples = true,
            useCo64 = true,
        )

        val wholeDecrypted = FqMp4CencDecryptor.decryptWhole(built.encryptedMp4, key)
        val asAscii = String(wholeDecrypted, Charsets.ISO_8859_1)
        assertTrue(asAscii.contains("Opus"))
        assertFalse(asAscii.contains("enca"))

        var cursor = built.mdatPayloadOffset
        for (expected in plainSamples) {
            assertArrayEquals(expected, wholeDecrypted.copyOfRange(cursor, cursor + expected.size))
            cursor += expected.size
        }

        // Verify unaligned 11-byte streaming matches wholeDecrypted.
        val moovBytes = built.encryptedMp4.copyOfRange(built.moovOffset, built.moovEnd)
        val prepared = FqMp4CencDecryptor.parseMoov(
            moovBytes = moovBytes,
            moovFileOffset = built.moovOffset.toLong(),
            totalFileSize = built.encryptedMp4.size.toLong(),
            aesKey = key,
            prefixBytes = null,
        )
        val streamed = built.encryptedMp4.copyOf()
        val cipher = prepared.createCipher()
        var pos = 0
        while (pos < streamed.size) {
            val len = minOf(11, streamed.size - pos)
            prepared.decryptSliceInPlace(pos.toLong(), streamed, pos, len, cipher)
            pos += len
        }
        assertArrayEquals(wholeDecrypted, streamed)
    }

    companion object {
        data class SyntheticMp4(
            val encryptedMp4: ByteArray,
            val moovOffset: Int,
            val moovEnd: Int,
            val mdatPayloadOffset: Int,
        )

        fun buildSyntheticEncryptedMp4(
            origFmt: String,
            key: ByteArray,
            plainSamples: List<ByteArray>,
            faststart: Boolean,
            ivSize: Int = 8,
            useSubsamples: Boolean = false,
            useCo64: Boolean = false,
        ): SyntheticMp4 {
            val ivs = plainSamples.indices.map { idx ->
                ByteArray(ivSize) { b -> ((idx + 1) * 31 + b * 7).toByte() }
            }
            val subsamplesList = plainSamples.map { sample ->
                if (!useSubsamples) null
                else {
                    val c0 = minOf(5, sample.size)
                    val e0 = minOf(21, sample.size - c0)
                    val c1 = minOf(4, sample.size - c0 - e0)
                    val e1 = sample.size - c0 - e0 - c1
                    intArrayOf(c0, e0, c1, e1)
                }
            }

            val encryptedSamples = plainSamples.mapIndexed { idx, plain ->
                val iv16 = ByteArray(16)
                System.arraycopy(ivs[idx], 0, iv16, 0, ivSize)
                val cipher = Cipher.getInstance("AES/CTR/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv16))
                val subs = subsamplesList[idx]
                if (subs == null) {
                    cipher.doFinal(plain)
                } else {
                    val out = plain.copyOf()
                    var off = 0
                    var i = 0
                    while (i + 1 < subs.size) {
                        off += subs[i]
                        val encLen = subs[i + 1]
                        if (encLen > 0) {
                            cipher.update(out, off, encLen, out, off)
                            off += encLen
                        }
                        i += 2
                    }
                    out
                }
            }

            val mdatPayload = ByteArrayOutputStream().apply {
                encryptedSamples.forEach { write(it) }
            }.toByteArray()
            val ftyp = box("ftyp", "isom\u0000\u0000\u0002\u0000isomiso2".toByteArray(Charsets.ISO_8859_1))
            val mdat = box("mdat", mdatPayload)

            fun buildMoov(chunkOffset: Long): ByteArray {
                val frma = box("frma", origFmt.toByteArray(Charsets.ISO_8859_1))
                val schm = fullBox("schm", 0, 0, "cenc\u0000\u0001\u0000\u0000".toByteArray(Charsets.ISO_8859_1))
                // fullBox prepends 4-byte version+flags, so the remaining tenc body is 20 bytes:
                // [0..1]=reserved/pattern, [2]=isProtected, [3]=ivSize, [4..19]=KID.
                val tencPayload = ByteArray(20).also {
                    it[2] = 1 // isProtected
                    it[3] = ivSize.toByte()
                }
                val tenc = fullBox("tenc", 0, 0, tencPayload)
                val schi = box("schi", tenc)
                val sinf = box("sinf", frma + schm + schi)
                val encaHeader28 = ByteArray(28)
                val enca = box("enca", encaHeader28 + sinf)
                val stsd = fullBox("stsd", 0, 0, u32(1) + enca)

                val stszBuf = ByteArrayOutputStream().apply {
                    write(u32(0)) // default sample size = 0
                    write(u32(plainSamples.size))
                    plainSamples.forEach { write(u32(it.size)) }
                }.toByteArray()
                val stsz = fullBox("stsz", 0, 0, stszBuf)

                val stscBuf = ByteArrayOutputStream().apply {
                    write(u32(1)) // entry count
                    write(u32(1)) // first chunk
                    write(u32(plainSamples.size)) // samples per chunk
                    write(u32(1)) // sample description index
                }.toByteArray()
                val stsc = fullBox("stsc", 0, 0, stscBuf)

                val chunkBox = if (useCo64) {
                    fullBox("co64", 0, 0, u32(1) + u64(chunkOffset))
                } else {
                    fullBox("stco", 0, 0, u32(1) + u32(chunkOffset.toInt()))
                }

                val sencBuf = ByteArrayOutputStream().apply {
                    write(u32(plainSamples.size))
                    for (i in plainSamples.indices) {
                        write(ivs[i])
                        val subs = subsamplesList[i]
                        if (subs != null) {
                            write(u16(subs.size / 2))
                            var j = 0
                            while (j + 1 < subs.size) {
                                write(u16(subs[j]))
                                write(u32(subs[j + 1]))
                                j += 2
                            }
                        }
                    }
                }.toByteArray()
                val senc = fullBox("senc", 0, if (useSubsamples) 2 else 0, sencBuf)
                val saio = fullBox("saio", 0, 0, u32(1) + u32(0))
                val saiz = fullBox("saiz", 0, 0, byteArrayOf(ivSize.toByte()) + u32(plainSamples.size))

                val stbl = box("stbl", stsd + stsz + stsc + chunkBox + senc + saio + saiz)
                val minf = box("minf", stbl)
                val mdia = box("mdia", minf)
                val trak = box("trak", mdia)
                return box("moov", trak)
            }

            return if (faststart) {
                val dummyMoov = buildMoov(0L)
                val mdatPayloadOffset = ftyp.size + dummyMoov.size + 8
                val moov = buildMoov(mdatPayloadOffset.toLong())
                val full = ftyp + moov + mdat
                SyntheticMp4(full, ftyp.size, ftyp.size + moov.size, mdatPayloadOffset)
            } else {
                val mdatPayloadOffset = ftyp.size + 8
                val moov = buildMoov(mdatPayloadOffset.toLong())
                val full = ftyp + mdat + moov
                SyntheticMp4(full, ftyp.size + mdat.size, full.size, mdatPayloadOffset)
            }
        }

        private fun box(type: String, payload: ByteArray): ByteArray {
            val out = ByteArray(8 + payload.size)
            ByteBuffer.wrap(out).putInt(out.size)
            System.arraycopy(type.toByteArray(Charsets.ISO_8859_1), 0, out, 4, 4)
            System.arraycopy(payload, 0, out, 8, payload.size)
            return out
        }

        private fun fullBox(type: String, version: Int, flags: Int, payload: ByteArray): ByteArray {
            val vf = u32((version shl 24) or (flags and 0x00FFFFFF))
            return box(type, vf + payload)
        }

        private fun u16(v: Int): ByteArray = byteArrayOf(((v ushr 8) and 0xFF).toByte(), (v and 0xFF).toByte())
        private fun u32(v: Int): ByteArray = ByteBuffer.allocate(4).putInt(v).array()
        private fun u64(v: Long): ByteArray = ByteBuffer.allocate(8).putLong(v).array()
    }
}
