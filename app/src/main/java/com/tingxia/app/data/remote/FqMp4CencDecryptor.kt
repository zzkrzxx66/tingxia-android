package com.tingxia.app.data.remote

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Zero-FFmpeg ISO-BMFF CENC (`AES-128-CTR`) decryptor for FqNovel MP4/M4A audio (AAC & Opus).
 *
 * The upstream MP4 keeps all chunk offsets identical before and after decryption:
 * - Inside `moov`, only 4-byte box FourCC tags are rewritten in place:
 *   `enca` -> original format from `frma` (`mp4a` / `Opus`), and
 *   `sinf` / `senc` / `saio` / `saiz` -> `free`.
 * - Inside `mdat`, each sample is decrypted in place with `AES/CTR/NoPadding` using the
 *   per-sample IV from `senc` (supports both 8-byte and 16-byte IVs, as well as full-sample
 *   and subsample `senc` entries).
 *
 * Because byte offsets never shift, the decrypted stream supports true progressive streaming
 * and arbitrary byte-range seeking once `moov` has been parsed.
 */
object FqMp4CencDecryptor {

    data class BoxHeader(
        val type: String,
        val fileOffset: Long,
        val headerSize: Int,
        val totalSize: Long,
    ) {
        val endOffset: Long get() = fileOffset + totalSize
    }

    /**
     * Parsed encryption layout and patched `moov` bytes for one MP4 chapter.
     *
     * [prefixBytes] optionally holds the original `0..<prefixBytes.size` bytes (with `moov`
     * already patched when `moov` lies inside the prefix) so initial playback reads can be
     * served immediately from memory without extra network round-trips.
     */
    class PreparedMp4(
        val totalFileSize: Long,
        val isEncrypted: Boolean,
        val moovFileOffset: Long,
        val patchedMoov: ByteArray,
        val prefixBytes: ByteArray?,
        private val aesKey: SecretKeySpec?,
        private val sampleOffsets: LongArray,
        private val sampleSizes: IntArray,
        private val ivSize: Int,
        private val sampleIvs: ByteArray,
        private val sampleSubsamples: Array<IntArray?>?,
    ) {
        val sampleCount: Int get() = sampleOffsets.size

        fun createCipher(): Cipher? =
            if (isEncrypted) Cipher.getInstance("AES/CTR/NoPadding") else null

        /**
         * Transforms a contiguous slice `[fileOffset, fileOffset + length)` of raw encrypted
         * MP4 bytes in-place into valid unencrypted MP4 bytes.
         */
        fun decryptSliceInPlace(
            fileOffset: Long,
            buffer: ByteArray,
            bufferOffset: Int,
            length: Int,
            cipher: Cipher? = createCipher(),
        ) {
            if (!isEncrypted || length <= 0) return
            val sliceEnd = fileOffset + length

            // 1. Overlay patched `moov` bytes if the slice intersects `moov`.
            val moovEnd = moovFileOffset + patchedMoov.size
            if (fileOffset < moovEnd && sliceEnd > moovFileOffset) {
                val overlapStart = maxOf(fileOffset, moovFileOffset)
                val overlapEnd = minOf(sliceEnd, moovEnd)
                val copyLen = (overlapEnd - overlapStart).toInt()
                System.arraycopy(
                    patchedMoov,
                    (overlapStart - moovFileOffset).toInt(),
                    buffer,
                    bufferOffset + (overlapStart - fileOffset).toInt(),
                    copyLen,
                )
            }

            // 2. Decrypt any audio samples intersecting `[fileOffset, sliceEnd)`.
            if (sampleOffsets.isEmpty()) return
            val keySpec = aesKey ?: return
            val activeCipher = cipher ?: Cipher.getInstance("AES/CTR/NoPadding")

            var sampleIndex = findFirstSampleIndex(fileOffset)
            val ivBuf = ByteArray(16)
            val discard = ByteArray(16)

            while (sampleIndex < sampleOffsets.size) {
                val sStart = sampleOffsets[sampleIndex]
                if (sStart >= sliceEnd) break
                val sSize = sampleSizes[sampleIndex]
                val sEnd = sStart + sSize
                if (sEnd > fileOffset && sSize > 0) {
                    val subsamples = sampleSubsamples?.get(sampleIndex)
                    if (subsamples == null) {
                        val overlapStart = maxOf(fileOffset, sStart)
                        val overlapEnd = minOf(sliceEnd, sEnd)
                        val relStart = (overlapStart - sStart).toInt()
                        val relLen = (overlapEnd - overlapStart).toInt()
                        decryptCtrRange(
                            cipher = activeCipher,
                            keySpec = keySpec,
                            sampleIndex = sampleIndex,
                            encryptedByteOffset = relStart,
                            buffer = buffer,
                            bufferOffset = bufferOffset + (overlapStart - fileOffset).toInt(),
                            length = relLen,
                            ivBuf = ivBuf,
                            discard = discard,
                        )
                    } else {
                        decryptSubsamples(
                            cipher = activeCipher,
                            keySpec = keySpec,
                            sampleIndex = sampleIndex,
                            sampleStart = sStart,
                            subsamples = subsamples,
                            fileOffset = fileOffset,
                            sliceEnd = sliceEnd,
                            buffer = buffer,
                            bufferOffset = bufferOffset,
                            ivBuf = ivBuf,
                            discard = discard,
                        )
                    }
                }
                sampleIndex++
            }
        }

        private fun decryptSubsamples(
            cipher: Cipher,
            keySpec: SecretKeySpec,
            sampleIndex: Int,
            sampleStart: Long,
            subsamples: IntArray,
            fileOffset: Long,
            sliceEnd: Long,
            buffer: ByteArray,
            bufferOffset: Int,
            ivBuf: ByteArray,
            discard: ByteArray,
        ) {
            var posInSample = 0L
            var encryptedCounterOffset = 0
            var i = 0
            while (i + 1 < subsamples.size) {
                val clearBytes = subsamples[i]
                val encBytes = subsamples[i + 1]
                posInSample += clearBytes
                if (encBytes > 0) {
                    val encStart = sampleStart + posInSample
                    val encEnd = encStart + encBytes
                    if (encEnd > fileOffset && encStart < sliceEnd) {
                        val overlapStart = maxOf(fileOffset, encStart)
                        val overlapEnd = minOf(sliceEnd, encEnd)
                        val relInEnc = (overlapStart - encStart).toInt()
                        val relLen = (overlapEnd - overlapStart).toInt()
                        decryptCtrRange(
                            cipher = cipher,
                            keySpec = keySpec,
                            sampleIndex = sampleIndex,
                            encryptedByteOffset = encryptedCounterOffset + relInEnc,
                            buffer = buffer,
                            bufferOffset = bufferOffset + (overlapStart - fileOffset).toInt(),
                            length = relLen,
                            ivBuf = ivBuf,
                            discard = discard,
                        )
                    }
                    posInSample += encBytes
                    encryptedCounterOffset += encBytes
                }
                i += 2
            }
        }

        private fun decryptCtrRange(
            cipher: Cipher,
            keySpec: SecretKeySpec,
            sampleIndex: Int,
            encryptedByteOffset: Int,
            buffer: ByteArray,
            bufferOffset: Int,
            length: Int,
            ivBuf: ByteArray,
            discard: ByteArray,
        ) {
            if (length <= 0) return
            val ivBase = sampleIndex * ivSize
            if (ivSize == 8) {
                System.arraycopy(sampleIvs, ivBase, ivBuf, 0, 8)
                val blockIndex = (encryptedByteOffset ushr 4).toLong()
                writeBeLong(ivBuf, 8, blockIndex)
            } else {
                System.arraycopy(sampleIvs, ivBase, ivBuf, 0, 16)
                val blockIndex = (encryptedByteOffset ushr 4).toLong()
                if (blockIndex != 0L) {
                    addToBe128(ivBuf, blockIndex)
                }
            }
            cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(ivBuf))
            val intraBlockOffset = encryptedByteOffset and 0x0F
            if (intraBlockOffset != 0) {
                cipher.update(ZERO_BLOCK, 0, intraBlockOffset, discard, 0)
            }
            cipher.update(buffer, bufferOffset, length, buffer, bufferOffset)
        }

        private fun findFirstSampleIndex(fileOffset: Long): Int {
            var lo = 0
            var hi = sampleOffsets.size - 1
            var result = sampleOffsets.size
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val end = sampleOffsets[mid] + sampleSizes[mid]
                if (end > fileOffset) {
                    result = mid
                    hi = mid - 1
                } else {
                    lo = mid + 1
                }
            }
            return result
        }
    }

    /**
     * Reads one MP4 box header at [offset] in [data]. Returns null if fewer than 8 bytes remain
     * or if a 64-bit extended size header is incomplete.
     */
    fun readBoxHeader(data: ByteArray, offset: Int, fileOffset: Long, totalFileSize: Long): BoxHeader? {
        if (offset + 8 > data.size) return null
        val rawSize = readUInt32(data, offset)
        val type = fourCC(data, offset + 4)
        return when (rawSize) {
            1L -> {
                if (offset + 16 > data.size) return null
                val extSize = readInt64(data, offset + 8)
                if (extSize < 16L) throw IllegalArgumentException("Invalid 64-bit MP4 box size for $type")
                BoxHeader(type, fileOffset, 16, extSize)
            }
            0L -> {
                val remaining = (totalFileSize - fileOffset).coerceAtLeast(8L)
                BoxHeader(type, fileOffset, 8, remaining)
            }
            else -> {
                if (rawSize < 8L) throw IllegalArgumentException("Invalid MP4 box size $rawSize for $type")
                BoxHeader(type, fileOffset, 8, rawSize)
            }
        }
    }

    /**
     * Parses a complete `moov` box (raw bytes starting at [moovFileOffset]) and returns a
     * [PreparedMp4] ready for streaming or random-access decryption.
     */
    fun parseMoov(
        moovBytes: ByteArray,
        moovFileOffset: Long,
        totalFileSize: Long,
        aesKey: ByteArray,
        prefixBytes: ByteArray? = null,
    ): PreparedMp4 {
        require(aesKey.size == 16) { "AES key must be 16 bytes" }
        val patched = moovBytes.copyOf()

        val boxPositions = mutableMapOf<String, MutableList<BoxSlice>>()
        scanBoxes(patched, 0, patched.size, boxPositions)

        val encaBox = boxPositions["enca"]?.firstOrNull()
        val frmaBox = boxPositions["frma"]?.firstOrNull()
        val tencBox = boxPositions["tenc"]?.firstOrNull()
        val sencBox = boxPositions["senc"]?.firstOrNull()

        // Unencrypted or unsupported non-CENC stream: serve raw bytes unmodified.
        if (encaBox == null || frmaBox == null || sencBox == null) {
            return PreparedMp4(
                totalFileSize = totalFileSize,
                isEncrypted = false,
                moovFileOffset = moovFileOffset,
                patchedMoov = patched,
                prefixBytes = prefixBytes,
                aesKey = null,
                sampleOffsets = LongArray(0),
                sampleSizes = IntArray(0),
                ivSize = 0,
                sampleIvs = ByteArray(0),
                sampleSubsamples = null,
            )
        }

        val ivSize = if (tencBox != null && tencBox.payloadSize >= 24) {
            val isProtected = patched[tencBox.payloadStart + 6].toInt() and 0xFF
            if (isProtected == 0) {
                return PreparedMp4(
                    totalFileSize = totalFileSize,
                    isEncrypted = false,
                    moovFileOffset = moovFileOffset,
                    patchedMoov = patched,
                    prefixBytes = prefixBytes,
                    aesKey = null,
                    sampleOffsets = LongArray(0),
                    sampleSizes = IntArray(0),
                    ivSize = 0,
                    sampleIvs = ByteArray(0),
                    sampleSubsamples = null,
                )
            }
            patched[tencBox.payloadStart + 7].toInt() and 0xFF
        } else {
            8
        }
        require(ivSize == 8 || ivSize == 16) { "Unsupported CENC IV size: $ivSize" }

        // 1. Sample sizes (`stsz`)
        val stszBox = boxPositions["stsz"]?.firstOrNull()
            ?: throw IllegalArgumentException("MP4 missing stsz box")
        val stszOff = stszBox.payloadStart + 4 // skip version + flags
        val defaultSampleSize = readUInt32(patched, stszOff).toInt()
        val sampleCount = readUInt32(patched, stszOff + 4).toInt()
        require(sampleCount >= 0) { "Invalid stsz sampleCount" }
        val sampleSizes = IntArray(sampleCount)
        if (defaultSampleSize == 0) {
            var pos = stszOff + 8
            for (i in 0 until sampleCount) {
                sampleSizes[i] = readUInt32(patched, pos).toInt()
                pos += 4
            }
        } else {
            sampleSizes.fill(defaultSampleSize)
        }

        // 2. Chunk offsets (`stco` or `co64`)
        val chunkOffsets: LongArray = when {
            boxPositions.containsKey("stco") -> {
                val box = boxPositions.getValue("stco").first()
                val count = readUInt32(patched, box.payloadStart + 4).toInt()
                LongArray(count) { i -> readUInt32(patched, box.payloadStart + 8 + i * 4) }
            }
            boxPositions.containsKey("co64") -> {
                val box = boxPositions.getValue("co64").first()
                val count = readUInt32(patched, box.payloadStart + 4).toInt()
                LongArray(count) { i -> readInt64(patched, box.payloadStart + 8 + i * 8) }
            }
            else -> throw IllegalArgumentException("MP4 missing stco/co64 box")
        }

        // 3. Sample-to-chunk (`stsc`)
        val stscBox = boxPositions["stsc"]?.firstOrNull()
            ?: throw IllegalArgumentException("MP4 missing stsc box")
        val stscCount = readUInt32(patched, stscBox.payloadStart + 4).toInt()
        require(stscCount > 0) { "MP4 stsc table is empty" }
        val firstChunks = IntArray(stscCount)
        val samplesPerChunk = IntArray(stscCount)
        for (i in 0 until stscCount) {
            val base = stscBox.payloadStart + 8 + i * 12
            firstChunks[i] = readUInt32(patched, base).toInt()
            samplesPerChunk[i] = readUInt32(patched, base + 4).toInt()
        }

        val sampleOffsets = LongArray(sampleCount)
        var sampleIdx = 0
        var stscIdx = 0
        for (chunkIdx in chunkOffsets.indices) {
            val chunkNumber = chunkIdx + 1
            while (stscIdx + 1 < stscCount && chunkNumber >= firstChunks[stscIdx + 1]) {
                stscIdx++
            }
            var curOffset = chunkOffsets[chunkIdx]
            val spc = samplesPerChunk[stscIdx]
            for (k in 0 until spc) {
                if (sampleIdx >= sampleCount) break
                sampleOffsets[sampleIdx] = curOffset
                curOffset += sampleSizes[sampleIdx]
                sampleIdx++
            }
        }
        require(sampleIdx == sampleCount) { "MP4 sample count mismatch: mapped=$sampleIdx expected=$sampleCount" }

        // 4. Sample encryption (`senc`)
        val sencFlags = readUInt32(patched, sencBox.payloadStart).toInt() and 0x00FFFFFF
        val sencCount = readUInt32(patched, sencBox.payloadStart + 4).toInt()
        require(sencCount == sampleCount) { "MP4 senc count ($sencCount) != stsz count ($sampleCount)" }
        val useSubsamples = (sencFlags and 0x02) != 0
        val sampleIvs = ByteArray(sampleCount * ivSize)
        val sampleSubsamples: Array<IntArray?>? = if (useSubsamples) arrayOfNulls(sampleCount) else null
        var sencPos = sencBox.payloadStart + 8
        for (i in 0 until sampleCount) {
            System.arraycopy(patched, sencPos, sampleIvs, i * ivSize, ivSize)
            sencPos += ivSize
            if (useSubsamples) {
                val subCount = readUInt16(patched, sencPos)
                sencPos += 2
                val pairs = IntArray(subCount * 2)
                for (s in 0 until subCount) {
                    pairs[s * 2] = readUInt16(patched, sencPos)
                    pairs[s * 2 + 1] = readUInt32(patched, sencPos + 2).toInt()
                    sencPos += 6
                }
                sampleSubsamples!![i] = pairs
            }
        }

        // 5. Patch box types in-place: `enca` -> original format (`frma`), encryption boxes -> `free`.
        val origFmtOffset = frmaBox.payloadStart
        System.arraycopy(patched, origFmtOffset, patched, encaBox.start + 4, 4)
        for (tag in STRIP_TO_FREE_BOXES) {
            boxPositions[tag]?.forEach { box ->
                patched[box.start + 4] = 'f'.code.toByte()
                patched[box.start + 5] = 'r'.code.toByte()
                patched[box.start + 6] = 'e'.code.toByte()
                patched[box.start + 7] = 'e'.code.toByte()
            }
        }

        // Decrypt any moov and trailing mdat bytes that fall inside prefixBytes so reads
        // served straight from prefixBytes are always fully decrypted plain MP4.
        val patchedPrefix = prefixBytes?.copyOf()

        val prepared = PreparedMp4(
            totalFileSize = totalFileSize,
            isEncrypted = true,
            moovFileOffset = moovFileOffset,
            patchedMoov = patched,
            prefixBytes = patchedPrefix,
            aesKey = SecretKeySpec(aesKey, "AES"),
            sampleOffsets = sampleOffsets,
            sampleSizes = sampleSizes,
            ivSize = ivSize,
            sampleIvs = sampleIvs,
            sampleSubsamples = sampleSubsamples,
        )
        if (patchedPrefix != null) {
            prepared.decryptSliceInPlace(0L, patchedPrefix, 0, patchedPrefix.size)
        }
        return prepared
    }

    /**
     * Convenience one-shot decryption of an entire MP4 buffer (used in unit tests and non-Range fallback).
     */
    fun decryptWhole(encrypted: ByteArray, aesKey: ByteArray): ByteArray {
        val total = encrypted.size.toLong()
        var pos = 0
        var moovHeader: BoxHeader? = null
        while (pos + 8 <= encrypted.size) {
            val header = readBoxHeader(encrypted, pos, pos.toLong(), total) ?: break
            if (header.type == "moov") {
                moovHeader = header
                break
            }
            if (header.totalSize <= 0 || header.endOffset > total) break
            pos = header.endOffset.toInt()
        }
        val moov = moovHeader ?: return encrypted.copyOf()
        val moovBytes = encrypted.copyOfRange(moov.fileOffset.toInt(), moov.endOffset.toInt())
        val prepared = parseMoov(moovBytes, moov.fileOffset, total, aesKey)
        if (!prepared.isEncrypted) return encrypted.copyOf()
        val output = encrypted.copyOf()
        prepared.decryptSliceInPlace(0L, output, 0, output.size)
        return output
    }

    private data class BoxSlice(
        val start: Int,
        val headerSize: Int,
        val end: Int,
    ) {
        val payloadStart: Int get() = start + headerSize
        val payloadSize: Int get() = end - payloadStart
    }

    private fun scanBoxes(
        data: ByteArray,
        start: Int,
        end: Int,
        out: MutableMap<String, MutableList<BoxSlice>>,
    ) {
        var pos = start
        while (pos + 8 <= end) {
            val rawSize = readUInt32(data, pos)
            val type = fourCC(data, pos + 4)
            val headerSize: Int
            val boxSize: Long
            when (rawSize) {
                1L -> {
                    if (pos + 16 > end) return
                    headerSize = 16
                    boxSize = readInt64(data, pos + 8)
                }
                0L -> {
                    headerSize = 8
                    boxSize = (end - pos).toLong()
                }
                else -> {
                    headerSize = 8
                    boxSize = rawSize
                }
            }
            if (boxSize < headerSize || pos + boxSize > end) return
            val boxEnd = pos + boxSize.toInt()
            out.getOrPut(type) { mutableListOf() }.add(BoxSlice(pos, headerSize, boxEnd))

            val childStart = when (type) {
                "moov", "trak", "mdia", "minf", "stbl", "sinf", "schi" -> pos + headerSize
                "stsd" -> pos + headerSize + 8
                "enca", "mp4a" -> pos + headerSize + 28
                else -> -1
            }
            if (childStart in (pos + headerSize)..boxEnd) {
                scanBoxes(data, childStart, boxEnd, out)
            }
            pos = boxEnd
        }
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readUInt32(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)

    private fun readInt64(data: ByteArray, offset: Int): Long =
        (readUInt32(data, offset) shl 32) or readUInt32(data, offset + 4)

    private fun writeBeLong(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = (value ushr 56).toByte()
        buf[offset + 1] = (value ushr 48).toByte()
        buf[offset + 2] = (value ushr 40).toByte()
        buf[offset + 3] = (value ushr 32).toByte()
        buf[offset + 4] = (value ushr 24).toByte()
        buf[offset + 5] = (value ushr 16).toByte()
        buf[offset + 6] = (value ushr 8).toByte()
        buf[offset + 7] = value.toByte()
    }

    private fun addToBe128(iv: ByteArray, addend: Long) {
        var carry = addend
        var idx = 15
        while (idx >= 0 && carry != 0L) {
            val sum = (iv[idx].toLong() and 0xFFL) + (carry and 0xFFL)
            iv[idx] = sum.toByte()
            carry = (carry ushr 8) + (sum ushr 8)
            idx--
        }
    }

    private fun fourCC(data: ByteArray, offset: Int): String =
        String(
            charArrayOf(
                (data[offset].toInt() and 0xFF).toChar(),
                (data[offset + 1].toInt() and 0xFF).toChar(),
                (data[offset + 2].toInt() and 0xFF).toChar(),
                (data[offset + 3].toInt() and 0xFF).toChar(),
            ),
        )

    private val STRIP_TO_FREE_BOXES = arrayOf("sinf", "senc", "saio", "saiz")
    private val ZERO_BLOCK = ByteArray(16)
}
