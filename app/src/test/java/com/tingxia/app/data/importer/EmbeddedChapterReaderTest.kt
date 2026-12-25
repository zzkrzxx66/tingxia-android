package com.tingxia.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class EmbeddedChapterReaderTest {

    @Test
    fun parsesNeroChplChapters_sortsByStartTimeAndDerivesEndMsFromMvhd() {
        val mvhd = box("mvhd", mvhdV0(timescale = 1_000, duration = 180_000))
        // Deliberately supply chapters out of order to verify sorting and endMs derivation.
        val chpl = box(
            "chpl",
            chplV1(
                listOf(
                    60_000L to "第二章 风起",
                    0L to "第一章 序幕",
                    120_000L to "第三章 尾声",
                ),
            ),
        )
        val udta = box("udta", chpl)
        val moov = box("moov", concat(mvhd, udta))
        val ftyp = box("ftyp", "M4B \u0000\u0000\u0000\u0000M4B ".toByteArray(Charsets.US_ASCII))
        val mdat = box("mdat", ByteArray(64))

        val chapters = parseBytes(concat(ftyp, mdat, moov))
        assertNotNull(chapters)
        assertEquals(3, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("第一章 序幕", 0L, 60_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("第二章 风起", 60_000L, 120_000L), chapters[1])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("第三章 尾声", 120_000L, 180_000L), chapters[2])
    }

    @Test
    fun parsesQuickTimeChapterTrack_utf8AndUtf16BeWithTrefChap() {
        val sample1 = qtTextSampleUtf8("Prologue 开始")
        val sample2 = qtTextSampleUtf16Be("Chapter 2 夜晚")
        val sample3 = qtTextSampleUtf8("Epilogue 终章")

        val ftyp = box("ftyp", "M4B \u0000\u0000\u0000\u0000M4B ".toByteArray(Charsets.US_ASCII))
        val mdatPayload = concat(sample1, sample2, sample3)
        val mdat = box("mdat", mdatPayload)

        val baseOffset = ftyp.size + 8 // 8-byte standard box header for mdat
        val sampleOffsets = listOf(
            baseOffset,
            baseOffset + sample1.size,
            baseOffset + sample1.size + sample2.size,
        )

        val audioTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 1)),
                box("tref", box("chap", uint32Bytes(2))),
                box(
                    "mdia",
                    concat(
                        box("mdhd", mdhdV0(timescale = 44_100, duration = 44_100 * 90)),
                        box("hdlr", hdlrBox("soun")),
                    ),
                ),
            ),
        )
        val chapterStbl = box(
            "stbl",
            concat(
                box("stts", sttsBox(listOf(30_000, 25_000, 35_000))),
                box("stsc", stscBox(listOf(1 to 1))),
                box("stsz", stszBox(listOf(sample1.size, sample2.size, sample3.size))),
                box("stco", stcoBox(sampleOffsets)),
            ),
        )
        val chapterTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 2)),
                box(
                    "mdia",
                    concat(
                        box("mdhd", mdhdV0(timescale = 1_000, duration = 90_000)),
                        box("hdlr", hdlrBox("text")),
                        box("minf", chapterStbl),
                    ),
                ),
            ),
        )
        val moov = box("moov", concat(box("mvhd", mvhdV0(1_000, 90_000)), audioTrak, chapterTrak))

        val chapters = parseBytes(concat(ftyp, mdat, moov))
        assertNotNull(chapters)
        assertEquals(3, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Prologue 开始", 0L, 30_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Chapter 2 夜晚", 30_000L, 55_000L), chapters[1])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Epilogue 终章", 55_000L, 90_000L), chapters[2])
    }

    @Test
    fun parsesQuickTimeChapterTrack_with64BitLargeSizeMdatAndCo64() {
        val sample1 = qtTextSampleUtf8("Part 1")
        val sample2 = qtTextSampleUtf8("Part 2")

        val ftyp = box("ftyp", "M4B \u0000\u0000\u0000\u0000M4B ".toByteArray(Charsets.US_ASCII))
        val mdat = largeBox("mdat", concat(sample1, sample2))
        val chunkOffset = (ftyp.size + 16).toLong() // 16-byte 64-bit largesize box header

        val audioTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 1)),
                box("tref", box("chap", uint32Bytes(2))),
            ),
        )
        val chapterStbl = box(
            "stbl",
            concat(
                box("stts", sttsBox(listOf(10_000, 20_000))),
                // Both samples packed sequentially in one chunk
                box("stsc", stscBox(listOf(1 to 2))),
                box("stsz", stszBox(listOf(sample1.size, sample2.size))),
                box("co64", co64Box(listOf(chunkOffset))),
            ),
        )
        val chapterTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 2)),
                box(
                    "mdia",
                    concat(
                        box("mdhd", mdhdV0(timescale = 1_000, duration = 30_000)),
                        box("hdlr", hdlrBox("sbtl")),
                        box("minf", chapterStbl),
                    ),
                ),
            ),
        )
        val moov = box("moov", concat(box("mvhd", mvhdV0(1_000, 30_000)), audioTrak, chapterTrak))

        val chapters = parseBytes(concat(ftyp, mdat, moov))
        assertNotNull(chapters)
        assertEquals(2, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Part 1", 0L, 10_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Part 2", 10_000L, 30_000L), chapters[1])
    }

    @Test
    fun malformedOrSingleChapterFilesReturnNullSafely() {
        // Empty / truncated header
        assertNull(parseBytes(ByteArray(0)))
        assertNull(parseBytes(byteArrayOf(0, 0, 0, 4)))
        // Invalid box size smaller than 8 (e.g. size = 3)
        assertNull(parseBytes(byteArrayOf(0, 0, 0, 3, 'm'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'v'.code.toByte())))
        // Truncated chpl declaring 500 entries in 10 bytes
        val bogusChpl = box("chpl", byteArrayOf(1, 0, 0, 0, 0, 0, 0, 1, 0xF4.toByte(), 0))
        val bogusMoov = box("moov", box("udta", bogusChpl))
        assertNull(parseBytes(bogusMoov))
        // Single chapter has no navigation value -> null
        val singleMoov = box(
            "moov",
            concat(
                box("mvhd", mvhdV0(1_000, 60_000)),
                box("udta", box("chpl", chplV1(listOf(0L to "Only One")))),
            ),
        )
        assertNull(parseBytes(singleMoov))
    }

    @Test
    fun parsesNeroChplV1_withFourByteReservedAndFourByteCountAtOffset12() {
        val mvhd = box("mvhd", mvhdV0(timescale = 1_000, duration = 180_000))
        val chpl = box(
            "chpl",
            chplV1FourByteReservedAndCount(
                listOf(
                    0L to "序章",
                    45_000L to "第一章",
                    110_000L to "第二章",
                ),
            ),
        )
        val moov = box("moov", concat(mvhd, box("udta", chpl)))
        val chapters = parseBytes(moov)
        assertNotNull(chapters)
        assertEquals(3, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("序章", 0L, 45_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("第一章", 45_000L, 110_000L), chapters[1])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("第二章", 110_000L, 180_000L), chapters[2])
    }

    @Test
    fun parsesNeroChplV1_withNonZeroReservedAndOneByteCountAtOffset8() {
        val mvhd = box("mvhd", mvhdV0(timescale = 1_000, duration = 120_000))
        val chpl = box(
            "chpl",
            chplV1NonZeroReservedOneByteCount(
                listOf(
                    0L to "Ch 1",
                    60_000L to "Ch 2",
                ),
            ),
        )
        val moov = box("moov", concat(mvhd, box("udta", chpl)))
        val chapters = parseBytes(moov)
        assertNotNull(chapters)
        assertEquals(2, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Ch 1", 0L, 60_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Ch 2", 60_000L, 120_000L), chapters[1])
    }

    @Test
    fun parsesQuickTimeChapterTrack_withPositiveElstStartTrimSkipsAndClampsBoundaries() {
        val sample1 = qtTextSampleUtf8("Trimmed Intro")
        val sample2 = qtTextSampleUtf8("Straddling Ch1")
        val sample3 = qtTextSampleUtf8("Normal Ch2")

        val ftyp = box("ftyp", "M4B \u0000\u0000\u0000\u0000M4B ".toByteArray(Charsets.US_ASCII))
        val mdat = box("mdat", concat(sample1, sample2, sample3))
        val baseOffset = ftyp.size + 8
        val sampleOffsets = listOf(
            baseOffset,
            baseOffset + sample1.size,
            baseOffset + sample1.size + sample2.size,
        )
        val audioTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 1)),
                box("tref", box("chap", uint32Bytes(2))),
            ),
        )
        val chapterStbl = box(
            "stbl",
            concat(
                // Raw media timeline: [0, 10s), [10s, 40s), [40s, 80s)
                box("stts", sttsBox(listOf(10_000, 30_000, 40_000))),
                box("stsc", stscBox(listOf(1 to 1))),
                box("stsz", stszBox(listOf(sample1.size, sample2.size, sample3.size))),
                box("stco", stcoBox(sampleOffsets)),
            ),
        )
        // Positive media_time = 15_000ms trims first 15s:
        // sample1 [-15s, -5s) -> skipped; sample2 [-5s, 25s) -> clamped [0, 25s); sample3 [25s, 65s)
        val edts = box("edts", box("elst", elstV0(listOf(65_000 to 15_000))))
        val chapterTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 2)),
                edts,
                box(
                    "mdia",
                    concat(
                        box("mdhd", mdhdV0(timescale = 1_000, duration = 80_000)),
                        box("hdlr", hdlrBox("text")),
                        box("minf", chapterStbl),
                    ),
                ),
            ),
        )
        val moov = box("moov", concat(box("mvhd", mvhdV0(1_000, 65_000)), audioTrak, chapterTrak))

        val chapters = parseBytes(concat(ftyp, mdat, moov))
        assertNotNull(chapters)
        assertEquals(2, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Straddling Ch1", 0L, 25_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Normal Ch2", 25_000L, 65_000L), chapters[1])
    }

    @Test
    fun parsesQuickTimeChapterTrack_withElstEmptyDelayAndPositiveStartTrimDropsPhantomChapter() {
        val sample1 = qtTextSampleUtf8("Trimmed Before MediaStart")
        val sample2 = qtTextSampleUtf8("Straddling MediaStart")
        val sample3 = qtTextSampleUtf8("After MediaStart")

        val ftyp = box("ftyp", "M4B \u0000\u0000\u0000\u0000M4B ".toByteArray(Charsets.US_ASCII))
        val mdat = box("mdat", concat(sample1, sample2, sample3))
        val baseOffset = ftyp.size + 8
        val sampleOffsets = listOf(
            baseOffset,
            baseOffset + sample1.size,
            baseOffset + sample1.size + sample2.size,
        )
        val audioTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 1)),
                box("tref", box("chap", uint32Bytes(2))),
            ),
        )
        val chapterStbl = box(
            "stbl",
            concat(
                // Raw media timeline: [0, 12s), [12s, 40s), [40s, 80s)
                box("stts", sttsBox(listOf(12_000, 28_000, 40_000))),
                box("stsc", stscBox(listOf(1 to 1))),
                box("stsz", stszBox(listOf(sample1.size, sample2.size, sample3.size))),
                box("stco", stcoBox(sampleOffsets)),
            ),
        )
        // 2-entry elst: 10s empty delay (media_time = -1) + positive start trim (media_time = 15s).
        // sample1 ends at media 12s (< 15s, rawEnd=7s <= emptyDelay=10s) -> MUST be skipped (no phantom chapter).
        // sample2 [12s, 40s) -> raw [7s, 35s), clamped to [10s, 35s).
        // sample3 [40s, 80s) -> [35s, 75s).
        val edts = box("edts", box("elst", elstV0(listOf(10_000 to -1, 65_000 to 15_000))))
        val chapterTrak = box(
            "trak",
            concat(
                box("tkhd", tkhdV0(trackId = 2)),
                edts,
                box(
                    "mdia",
                    concat(
                        box("mdhd", mdhdV0(timescale = 1_000, duration = 80_000)),
                        box("hdlr", hdlrBox("text")),
                        box("minf", chapterStbl),
                    ),
                ),
            ),
        )
        val moov = box("moov", concat(box("mvhd", mvhdV0(1_000, 75_000)), audioTrak, chapterTrak))

        val chapters = parseBytes(concat(ftyp, mdat, moov))
        assertNotNull(chapters)
        assertEquals(2, chapters!!.size)
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("Straddling MediaStart", 10_000L, 35_000L), chapters[0])
        assertEquals(EmbeddedChapterReader.EmbeddedChapter("After MediaStart", 35_000L, 75_000L), chapters[1])
    }

    private fun parseBytes(bytes: ByteArray): List<EmbeddedChapterReader.EmbeddedChapter>? {
        val file = File.createTempFile("tingxia_m4b_", ".m4b")
        return try {
            file.writeBytes(bytes)
            EmbeddedChapterReader.parseChapters(file)
        } finally {
            file.delete()
        }
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(8 + payload.size)
        DataOutputStream(out).use { d ->
            d.writeInt(8 + payload.size)
            d.writeBytes(type)
            d.write(payload)
        }
        return out.toByteArray()
    }

    private fun largeBox(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(16 + payload.size)
        DataOutputStream(out).use { d ->
            d.writeInt(1)
            d.writeBytes(type)
            d.writeLong(16L + payload.size)
            d.write(payload)
        }
        return out.toByteArray()
    }

    private fun mvhdV0(timescale: Int, duration: Int): ByteArray {
        val out = ByteArrayOutputStream(100)
        DataOutputStream(out).use { d ->
            d.writeInt(0) // version 0 + flags
            d.writeInt(0) // creation_time
            d.writeInt(0) // modification_time
            d.writeInt(timescale)
            d.writeInt(duration)
            d.write(ByteArray(80))
        }
        return out.toByteArray()
    }

    private fun chplV1(entries: List<Pair<Long, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeByte(1) // version
            d.writeByte(0); d.writeByte(0); d.writeByte(0) // flags
            d.writeByte(0) // reserved
            d.writeInt(entries.size)
            for ((startMs, title) in entries) {
                d.writeLong(startMs * 10_000L) // 100ns units
                val utf8 = title.toByteArray(Charsets.UTF_8)
                d.writeByte(utf8.size)
                d.write(utf8)
            }
        }
        return out.toByteArray()
    }

    private fun chplV1FourByteReservedAndCount(entries: List<Pair<Long, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeByte(1) // version
            d.writeByte(0); d.writeByte(0); d.writeByte(0) // flags
            d.writeInt(0) // 4-byte reserved
            d.writeInt(entries.size) // 4-byte count at offset 8
            for ((startMs, title) in entries) {
                d.writeLong(startMs * 10_000L)
                val utf8 = title.toByteArray(Charsets.UTF_8)
                d.writeByte(utf8.size)
                d.write(utf8)
            }
        }
        return out.toByteArray()
    }

    private fun chplV1NonZeroReservedOneByteCount(entries: List<Pair<Long, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeByte(1) // version
            d.writeByte(0); d.writeByte(0); d.writeByte(0) // flags
            d.writeInt(0x0000_0102) // non-zero 4-byte reserved
            d.writeByte(entries.size) // 1-byte count at offset 8
            for ((startMs, title) in entries) {
                d.writeLong(startMs * 10_000L)
                val utf8 = title.toByteArray(Charsets.UTF_8)
                d.writeByte(utf8.size)
                d.write(utf8)
            }
        }
        return out.toByteArray()
    }

    private fun elstV0(entries: List<Pair<Int, Int>>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(0) // version 0 + flags
            d.writeInt(entries.size)
            for ((segDuration, mediaTime) in entries) {
                d.writeInt(segDuration)
                d.writeInt(mediaTime)
                d.writeInt(0x0001_0000) // media_rate = 1.0
            }
        }
        return out.toByteArray()
    }

    private fun tkhdV0(trackId: Int): ByteArray {
        val out = ByteArrayOutputStream(20)
        DataOutputStream(out).use { d ->
            d.writeInt(0) // version 0 + flags
            d.writeInt(0) // creation
            d.writeInt(0) // modification
            d.writeInt(trackId)
            d.writeInt(0) // reserved
        }
        return out.toByteArray()
    }

    private fun mdhdV0(timescale: Int, duration: Int): ByteArray {
        val out = ByteArrayOutputStream(20)
        DataOutputStream(out).use { d ->
            d.writeInt(0) // version 0 + flags
            d.writeInt(0)
            d.writeInt(0)
            d.writeInt(timescale)
            d.writeInt(duration)
        }
        return out.toByteArray()
    }

    private fun hdlrBox(handlerType: String): ByteArray {
        val out = ByteArrayOutputStream(24)
        DataOutputStream(out).use { d ->
            d.writeInt(0) // version + flags
            d.writeInt(0) // pre_defined
            d.writeBytes(handlerType)
            d.write(ByteArray(12))
        }
        return out.toByteArray()
    }

    private fun sttsBox(durations: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(0)
            d.writeInt(durations.size)
            for (dur in durations) {
                d.writeInt(1)
                d.writeInt(dur)
            }
        }
        return out.toByteArray()
    }

    private fun stscBox(entries: List<Pair<Int, Int>>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(0)
            d.writeInt(entries.size)
            for ((firstChunk, spc) in entries) {
                d.writeInt(firstChunk)
                d.writeInt(spc)
                d.writeInt(1)
            }
        }
        return out.toByteArray()
    }

    private fun stszBox(sizes: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(0)
            d.writeInt(0) // defaultSampleSize = 0
            d.writeInt(sizes.size)
            for (sz in sizes) d.writeInt(sz)
        }
        return out.toByteArray()
    }

    private fun stcoBox(offsets: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(0)
            d.writeInt(offsets.size)
            for (off in offsets) d.writeInt(off)
        }
        return out.toByteArray()
    }

    private fun co64Box(offsets: List<Long>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            d.writeInt(0)
            d.writeInt(offsets.size)
            for (off in offsets) d.writeLong(off)
        }
        return out.toByteArray()
    }

    private fun qtTextSampleUtf8(title: String): ByteArray {
        val bytes = title.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(2 + bytes.size)
        DataOutputStream(out).use { d ->
            d.writeShort(bytes.size)
            d.write(bytes)
        }
        return out.toByteArray()
    }

    private fun qtTextSampleUtf16Be(title: String): ByteArray {
        val text = title.toByteArray(Charsets.UTF_16BE)
        val payload = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text
        val out = ByteArrayOutputStream(2 + payload.size)
        DataOutputStream(out).use { d ->
            d.writeShort(payload.size)
            d.write(payload)
        }
        return out.toByteArray()
    }

    private fun uint32Bytes(value: Int): ByteArray {
        val out = ByteArrayOutputStream(4)
        DataOutputStream(out).use { it.writeInt(value) }
        return out.toByteArray()
    }

    private fun concat(vararg chunks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(chunks.sumOf { it.size })
        chunks.forEach(out::write)
        return out.toByteArray()
    }
}
