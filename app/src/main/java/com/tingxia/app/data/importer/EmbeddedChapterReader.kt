package com.tingxia.app.data.importer

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin zero-copy ISO-BMFF / MP4 / M4B embedded chapter reader.
 *
 * Seeks directly over [FileChannel] (supporting 64-bit `largesize` boxes and `co64` chunk offsets)
 * without copying the file or invoking external binaries. Supports:
 * 1. QuickTime Chapter Track (`moov/trak` referenced by `tref/chap`)
 * 2. Nero Chapters (`moov/udta/chpl`)
 */
@Singleton
class EmbeddedChapterReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class EmbeddedChapter(
        val title: String?,
        val startMs: Long,
        val endMs: Long,
    )

    /**
     * @return parsed chapters (at least two), or null when chapters are absent or
     *         cannot be read. Callers must treat null as "treat the whole file as
     *         one chapter".
     */
    suspend fun readChapters(uri: Uri, mimeType: String?, fileName: String): List<EmbeddedChapter>? =
        withContext(Dispatchers.IO) {
            if (!isCandidate(fileName, mimeType)) return@withContext null
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    FileInputStream(pfd.fileDescriptor).use { fis ->
                        parseChapters(fis.channel)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "embedded chapter parse failed for $fileName", e)
                null
            }
        }

    fun isCandidate(name: String, mime: String?): Boolean {
        if (mime == "audio/mp4" || mime == "audio/x-m4b" || mime == "audio/mp4a-latm") return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext == "m4b" || ext == "m4a" || ext == "mp4"
    }

    companion object {
        private const val TAG = "EmbeddedChapterReader"
        private const val MIN_CHAPTER_MS = 1_000L
        private const val MAX_BOX_DEPTH = 16
        private const val MAX_BOXES_PER_CONTAINER = 4_096
        private const val MAX_CHAPTERS = 2_000
        private const val MAX_TITLE_CHARS = 512
        private const val MAX_ATOM_READ_BYTES = 2 * 1024 * 1024
        private const val MAX_TEXT_SAMPLE_BYTES = 4_096

        private val BOX_MOOV = fourCc("moov")
        private val BOX_MVHD = fourCc("mvhd")
        private val BOX_UDTA = fourCc("udta")
        private val BOX_CHPL = fourCc("chpl")
        private val BOX_TRAK = fourCc("trak")
        private val BOX_TKHD = fourCc("tkhd")
        private val BOX_TREF = fourCc("tref")
        private val BOX_CHAP = fourCc("chap")
        private val BOX_EDTS = fourCc("edts")
        private val BOX_ELST = fourCc("elst")
        private val BOX_MDIA = fourCc("mdia")
        private val BOX_MDHD = fourCc("mdhd")
        private val BOX_HDLR = fourCc("hdlr")
        private val BOX_MINF = fourCc("minf")
        private val BOX_STBL = fourCc("stbl")
        private val BOX_STTS = fourCc("stts")
        private val BOX_STSC = fourCc("stsc")
        private val BOX_STSZ = fourCc("stsz")
        private val BOX_STCO = fourCc("stco")
        private val BOX_CO64 = fourCc("co64")

        private val HANDLER_TEXT = fourCc("text")
        private val HANDLER_SBTL = fourCc("sbtl")
        private val HANDLER_SUBT = fourCc("subt")

        /** Pure JVM-testable entry point accepting a local [File]. */
        fun parseChapters(file: File): List<EmbeddedChapter>? {
            if (!file.isFile) return null
            return try {
                RandomAccessFile(file, "r").use { raf ->
                    parseChapters(raf.channel)
                }
            } catch (_: Exception) {
                null
            }
        }

        /** Pure JVM-testable zero-copy entry point accepting a seekable [FileChannel]. */
        fun parseChapters(channel: FileChannel): List<EmbeddedChapter>? {
            return try {
                val fileSize = channel.size()
                if (fileSize < 8L) return null
                var moovBox: BoxHeader? = null
                forEachChildBox(channel, 0L, fileSize, depth = 0) { box ->
                    if (box.type == BOX_MOOV && moovBox == null) {
                        moovBox = box
                    }
                }
                val moov = moovBox ?: return null
                parseMoov(channel, fileSize, moov)
            } catch (_: Exception) {
                null
            }
        }

        private data class BoxHeader(
            val type: Int,
            val boxStart: Long,
            val payloadStart: Long,
            val boxEnd: Long,
        ) {
            val payloadSize: Long get() = boxEnd - payloadStart
        }

        private data class RawNeroChapter(
            val startMs: Long,
            val title: String?,
        )

        private data class TrackStub(
            val trackId: Long,
            val handlerType: Int,
            val mdhdTimescale: Long,
            val edtsBox: BoxHeader?,
            val stblBox: BoxHeader?,
        )

        private data class StscEntry(
            val firstChunk: Long,
            val samplesPerChunk: Long,
        )

        private data class ElstTimeline(
            val emptyDelayMs: Long = 0L,
            val startTrimMs: Long = 0L,
        ) {
            val offsetMs: Long get() = emptyDelayMs - startTrimMs
        }

        private fun parseMoov(channel: FileChannel, fileSize: Long, moov: BoxHeader): List<EmbeddedChapter>? {
            var movieTimescale = 0L
            var movieDurationMs = 0L
            var neroRaw: List<RawNeroChapter>? = null
            val chapTrackIds = linkedSetOf<Long>()
            val tracks = mutableListOf<TrackStub>()

            forEachChildBox(channel, moov.payloadStart, moov.boxEnd, depth = 1) { box ->
                when (box.type) {
                    BOX_MVHD -> {
                        val mvhd = parseMvhd(channel, box)
                        if (mvhd != null) {
                            movieTimescale = mvhd.first
                            movieDurationMs = mvhd.second
                        }
                    }
                    BOX_UDTA -> {
                        if (neroRaw == null) {
                            forEachChildBox(channel, box.payloadStart, box.boxEnd, depth = 2) { child ->
                                if (child.type == BOX_CHPL && neroRaw == null) {
                                    neroRaw = parseChpl(channel, child)
                                }
                            }
                        }
                    }
                    BOX_TRAK -> {
                        val stub = parseTrackStub(channel, box, chapTrackIds)
                        if (stub != null) tracks += stub
                    }
                }
            }

            val qtChapters = parseQuickTimeChapterTrack(
                channel = channel,
                fileSize = fileSize,
                tracks = tracks,
                chapTrackIds = chapTrackIds,
                movieTimescale = movieTimescale,
                movieDurationMs = movieDurationMs,
            )

            val neroChapters = neroRaw?.let { buildNeroChapters(it, movieDurationMs) }

            return when {
                qtChapters != null && neroChapters != null ->
                    if (neroChapters.size > qtChapters.size) neroChapters else qtChapters
                qtChapters != null -> qtChapters
                neroChapters != null -> neroChapters
                else -> null
            }
        }

        private fun parseMvhd(channel: FileChannel, box: BoxHeader): Pair<Long, Long>? {
            val size = box.payloadSize
            if (size < 20L || size > MAX_ATOM_READ_BYTES) return null
            val headerLen = minOf(size, 32L).toInt()
            val buf = ByteArray(headerLen)
            if (!readFully(channel, box.payloadStart, buf)) return null
            val version = buf[0].toInt() and 0xFF
            return when (version) {
                0 -> {
                    if (buf.size < 20) return null
                    val timescale = readUInt32(buf, 12)
                    val duration = readUInt32(buf, 16)
                    if (timescale <= 0L) null else timescale to scaleToMs(duration, timescale)
                }
                1 -> {
                    if (buf.size < 32) return null
                    val timescale = readUInt32(buf, 20)
                    val duration = readInt64(buf, 24)
                    if (timescale <= 0L || duration < 0L) null else timescale to scaleToMs(duration, timescale)
                }
                else -> null
            }
        }

        private fun parseChpl(channel: FileChannel, box: BoxHeader): List<RawNeroChapter>? {
            val size = box.payloadSize
            if (size < 8L || size > MAX_ATOM_READ_BYTES) return null
            val data = ByteArray(size.toInt())
            if (!readFully(channel, box.payloadStart, data)) return null
            val version = data[0].toInt() and 0xFF
            val candidates: List<Pair<Int, Long>> = when (version) {
                1 -> {
                    if (data.size < 9) return null
                    buildList<Pair<Int, Long>> {
                        // 1) 1-byte reserved + 4-byte count (also matches 4-byte zero reserved + 1-byte count for <=255)
                        add(9 to readUInt32(data, 5))
                        // 2) Standard Nero/FFmpeg v1: 4-byte reserved (possibly non-zero) + 1-byte count at offset 8
                        add(9 to (data[8].toInt() and 0xFF).toLong())
                        // 3) 4-byte reserved + 4-byte count at offset 8, entries starting at offset 12
                        if (data.size >= 12) add(12 to readUInt32(data, 8))
                        // 4) Fallback: no reserved byte, 4-byte count at offset 4, entries at offset 8
                        add(8 to readUInt32(data, 4))
                    }
                }
                0 -> {
                    buildList<Pair<Int, Long>> {
                        add(5 to (data[4].toInt() and 0xFF).toLong())
                        add(8 to readUInt32(data, 4))
                    }
                }
                else -> return null
            }
            // Prefer a layout whose entries consume the box cleanly to the end (exact match).
            for ((startOffset, count) in candidates) {
                parseChplEntries(data, startOffset, count, requireExactEnd = true)?.let { return it }
            }
            // Allow trailing zero padding if no exact-end layout matched.
            for ((startOffset, count) in candidates) {
                parseChplEntries(data, startOffset, count, requireExactEnd = false)?.let { return it }
            }
            return null
        }

        private fun parseChplEntries(
            data: ByteArray,
            startOffset: Int,
            count: Long,
            requireExactEnd: Boolean,
        ): List<RawNeroChapter>? {
            if (count <= 0L || count > MAX_CHAPTERS) return null
            val n = count.toInt()
            var offset = startOffset
            if (offset > data.size || (data.size - offset) < n * 9) return null
            val result = ArrayList<RawNeroChapter>(n)
            for (i in 0 until n) {
                if (offset + 9 > data.size) return null
                val ts100ns = readInt64(data, offset)
                offset += 8
                if (ts100ns < 0L) return null
                val titleLen = data[offset].toInt() and 0xFF
                offset += 1
                if (offset + titleLen > data.size) return null
                val title = decodeTitleBytes(data, offset, titleLen, Charsets.UTF_8)
                offset += titleLen
                result += RawNeroChapter(startMs = ts100ns / 10_000L, title = title)
            }
            if (requireExactEnd && offset != data.size) return null
            if (!requireExactEnd && offset < data.size) {
                for (i in offset until data.size) {
                    if (data[i].toInt() != 0) return null
                }
            }
            return result
        }

        private fun buildNeroChapters(raw: List<RawNeroChapter>, movieDurationMs: Long): List<EmbeddedChapter>? {
            if (raw.size < 2) return null
            val sorted = raw.sortedBy { it.startMs }
            val chapters = ArrayList<EmbeddedChapter>(sorted.size)
            for (i in sorted.indices) {
                val startMs = sorted[i].startMs
                val endMs = if (i + 1 < sorted.size) {
                    sorted[i + 1].startMs
                } else {
                    movieDurationMs
                }
                if (endMs - startMs < MIN_CHAPTER_MS) continue
                chapters += EmbeddedChapter(
                    title = sorted[i].title,
                    startMs = startMs,
                    endMs = endMs,
                )
            }
            return chapters.takeIf { it.size >= 2 }
        }

        private fun parseTrackStub(
            channel: FileChannel,
            trakBox: BoxHeader,
            chapTrackIds: MutableSet<Long>,
        ): TrackStub? {
            var trackId = -1L
            var handlerType = 0
            var mdhdTimescale = 0L
            var edtsBox: BoxHeader? = null
            var stblBox: BoxHeader? = null

            forEachChildBox(channel, trakBox.payloadStart, trakBox.boxEnd, depth = 2) { box ->
                when (box.type) {
                    BOX_TKHD -> trackId = parseTkhdTrackId(channel, box)
                    BOX_TREF -> {
                        forEachChildBox(channel, box.payloadStart, box.boxEnd, depth = 3) { refBox ->
                            if (refBox.type == BOX_CHAP) {
                                readChapReferences(channel, refBox, chapTrackIds)
                            }
                        }
                    }
                    BOX_EDTS -> edtsBox = box
                    BOX_MDIA -> {
                        var minfBox: BoxHeader? = null
                        forEachChildBox(channel, box.payloadStart, box.boxEnd, depth = 3) { mdiaChild ->
                            when (mdiaChild.type) {
                                BOX_MDHD -> mdhdTimescale = parseMdhdTimescale(channel, mdiaChild)
                                BOX_HDLR -> handlerType = parseHdlrType(channel, mdiaChild)
                                BOX_MINF -> minfBox = mdiaChild
                            }
                        }
                        minfBox?.let { minf ->
                            forEachChildBox(channel, minf.payloadStart, minf.boxEnd, depth = 4) { minfChild ->
                                if (minfChild.type == BOX_STBL && stblBox == null) {
                                    stblBox = minfChild
                                }
                            }
                        }
                    }
                }
            }

            if (trackId <= 0L) return null
            return TrackStub(
                trackId = trackId,
                handlerType = handlerType,
                mdhdTimescale = mdhdTimescale,
                edtsBox = edtsBox,
                stblBox = stblBox,
            )
        }

        private fun parseTkhdTrackId(channel: FileChannel, box: BoxHeader): Long {
            val size = box.payloadSize
            if (size < 16L) return -1L
            val buf = ByteArray(minOf(size, 24L).toInt())
            if (!readFully(channel, box.payloadStart, buf)) return -1L
            val version = buf[0].toInt() and 0xFF
            return when (version) {
                0 -> if (buf.size >= 16) readUInt32(buf, 12) else -1L
                1 -> if (buf.size >= 24) readUInt32(buf, 20) else -1L
                else -> -1L
            }
        }

        private fun readChapReferences(channel: FileChannel, box: BoxHeader, out: MutableSet<Long>) {
            val size = box.payloadSize
            if (size < 4L || size > 4_096L) return
            val count = (size / 4L).toInt()
            val buf = ByteArray(count * 4)
            if (!readFully(channel, box.payloadStart, buf)) return
            for (i in 0 until count) {
                val id = readUInt32(buf, i * 4)
                if (id > 0L) out += id
            }
        }

        private fun parseMdhdTimescale(channel: FileChannel, box: BoxHeader): Long {
            val size = box.payloadSize
            if (size < 16L) return 0L
            val buf = ByteArray(minOf(size, 24L).toInt())
            if (!readFully(channel, box.payloadStart, buf)) return 0L
            val version = buf[0].toInt() and 0xFF
            return when (version) {
                0 -> if (buf.size >= 16) readUInt32(buf, 12) else 0L
                1 -> if (buf.size >= 24) readUInt32(buf, 20) else 0L
                else -> 0L
            }
        }

        private fun parseHdlrType(channel: FileChannel, box: BoxHeader): Int {
            if (box.payloadSize < 12L) return 0
            val buf = ByteArray(12)
            if (!readFully(channel, box.payloadStart, buf)) return 0
            return readInt32(buf, 8)
        }

        /**
         * Parses the net timeline shift from `edts/elst` in milliseconds:
         * - Leading empty edits (`media_time == -1`) shift presentation forward (`+delayMs`).
         * - The first active edit with positive `media_time > 0` trims the start of the track (`-trimMs`).
         */
        private fun parseElstTimeline(
            channel: FileChannel,
            edtsBox: BoxHeader?,
            movieTimescale: Long,
            trackTimescale: Long,
        ): ElstTimeline {
            if (edtsBox == null) return ElstTimeline()
            var timeline = ElstTimeline()
            forEachChildBox(channel, edtsBox.payloadStart, edtsBox.boxEnd, depth = 3) { child ->
                if (child.type != BOX_ELST) return@forEachChildBox
                val size = child.payloadSize
                if (size < 8L || size > MAX_ATOM_READ_BYTES) return@forEachChildBox
                val hdr = ByteArray(8)
                if (!readFully(channel, child.payloadStart, hdr)) return@forEachChildBox
                val version = hdr[0].toInt() and 0xFF
                val entryCount = readUInt32(hdr, 4)
                if (entryCount <= 0L) return@forEachChildBox
                val entrySize = when (version) {
                    0 -> 12
                    1 -> 20
                    else -> return@forEachChildBox
                }
                val maxEntries = minOf(entryCount, 64L, (size - 8L) / entrySize).toInt()
                if (maxEntries <= 0) return@forEachChildBox
                val buf = ByteArray(maxEntries * entrySize)
                if (!readFully(channel, child.payloadStart + 8L, buf)) return@forEachChildBox
                var emptyDelayMs = 0L
                var startTrimMs = 0L
                for (i in 0 until maxEntries) {
                    val pos = i * entrySize
                    val segDuration = if (version == 0) readUInt32(buf, pos) else readInt64(buf, pos)
                    val mediaTime = if (version == 0) readInt32(buf, pos + 4).toLong() else readInt64(buf, pos + 8)
                    if (mediaTime == -1L) {
                        if (segDuration > 0L && movieTimescale > 0L) {
                            emptyDelayMs += scaleToMs(segDuration, movieTimescale)
                        }
                    } else {
                        if (mediaTime > 0L && trackTimescale > 0L) {
                            startTrimMs = scaleToMs(mediaTime, trackTimescale)
                        }
                        break
                    }
                }
                timeline = ElstTimeline(emptyDelayMs = emptyDelayMs, startTrimMs = startTrimMs)
            }
            return timeline
        }

        private fun parseQuickTimeChapterTrack(
            channel: FileChannel,
            fileSize: Long,
            tracks: List<TrackStub>,
            chapTrackIds: Set<Long>,
            movieTimescale: Long,
            movieDurationMs: Long,
        ): List<EmbeddedChapter>? {
            if (chapTrackIds.isEmpty()) return null
            val referenced = tracks.filter { it.trackId in chapTrackIds && it.mdhdTimescale > 0L && it.stblBox != null }
            if (referenced.isEmpty()) return null
            val ordered = referenced.sortedByDescending {
                it.handlerType == HANDLER_TEXT || it.handlerType == HANDLER_SBTL || it.handlerType == HANDLER_SUBT
            }
            for (track in ordered) {
                val stbl = track.stblBox ?: continue
                val chapters = readQuickTimeTrackChapters(
                    channel = channel,
                    fileSize = fileSize,
                    track = track,
                    stbl = stbl,
                    movieTimescale = movieTimescale,
                    movieDurationMs = movieDurationMs,
                )
                if (chapters != null) return chapters
            }
            return null
        }

        private fun readQuickTimeTrackChapters(
            channel: FileChannel,
            fileSize: Long,
            track: TrackStub,
            stbl: BoxHeader,
            movieTimescale: Long,
            movieDurationMs: Long,
        ): List<EmbeddedChapter>? {
            var sttsBox: BoxHeader? = null
            var stscBox: BoxHeader? = null
            var stszBox: BoxHeader? = null
            var stcoBox: BoxHeader? = null
            var co64Box: BoxHeader? = null

            forEachChildBox(channel, stbl.payloadStart, stbl.boxEnd, depth = 5) { child ->
                when (child.type) {
                    BOX_STTS -> if (sttsBox == null) sttsBox = child
                    BOX_STSC -> if (stscBox == null) stscBox = child
                    BOX_STSZ -> if (stszBox == null) stszBox = child
                    BOX_STCO -> if (stcoBox == null) stcoBox = child
                    BOX_CO64 -> if (co64Box == null) co64Box = child
                }
            }

            val sttsDurations = sttsBox?.let { parseStts(channel, it) } ?: return null
            val stszSizes = stszBox?.let { parseStsz(channel, it) } ?: return null
            val stscEntries = stscBox?.let { parseStsc(channel, it) } ?: return null
            val chunkOffsets = when {
                co64Box != null -> parseCo64(channel, co64Box!!)
                stcoBox != null -> parseStco(channel, stcoBox!!)
                else -> null
            } ?: return null

            val totalSamples = minOf(sttsDurations.size, stszSizes.size, MAX_CHAPTERS)
            if (totalSamples < 2 || chunkOffsets.isEmpty() || stscEntries.isEmpty()) return null

            val sampleOffsets = LongArray(totalSamples) { -1L }
            var sampleIdx = 0
            var stscIdx = 0
            for (chunkIndex1Based in 1..chunkOffsets.size) {
                if (sampleIdx >= totalSamples) break
                while (stscIdx + 1 < stscEntries.size && stscEntries[stscIdx + 1].firstChunk <= chunkIndex1Based) {
                    stscIdx++
                }
                if (stscEntries[stscIdx].firstChunk > chunkIndex1Based) continue
                val samplesInChunk = stscEntries[stscIdx].samplesPerChunk
                if (samplesInChunk <= 0L) continue
                var offset = chunkOffsets[chunkIndex1Based - 1]
                if (offset < 0L) return null
                var k = 0L
                while (k < samplesInChunk && sampleIdx < totalSamples) {
                    val sampleSize = stszSizes[sampleIdx]
                    if (sampleSize < 0L || offset > fileSize || sampleSize > fileSize - offset) {
                        sampleOffsets[sampleIdx] = -1L
                        offset = fileSize
                    } else {
                        sampleOffsets[sampleIdx] = offset
                        offset += sampleSize
                    }
                    sampleIdx++
                    k++
                }
            }

            val elst = parseElstTimeline(
                channel = channel,
                edtsBox = track.edtsBox,
                movieTimescale = movieTimescale,
                trackTimescale = track.mdhdTimescale,
            )
            val timelineOffsetMs = elst.offsetMs
            val presentationFloorMs = elst.emptyDelayMs
            val chapters = ArrayList<EmbeddedChapter>(totalSamples)
            var currentTicks = 0L
            for (i in 0 until totalSamples) {
                val durTicks = sttsDurations[i]
                val rawStartMs = timelineOffsetMs + scaleToMs(currentTicks, track.mdhdTimescale)
                currentTicks += durTicks
                var rawEndMs = timelineOffsetMs + scaleToMs(currentTicks, track.mdhdTimescale)
                val clampedStartMs = rawStartMs.coerceAtLeast(presentationFloorMs)
                if (i == totalSamples - 1 && durTicks == 0L && movieDurationMs > clampedStartMs) {
                    rawEndMs = movieDurationMs
                }
                // Chapters ending at or before elst.emptyDelayMs were trimmed away by startTrimMs;
                // chapters straddling the edit start clamp to elst.emptyDelayMs (never leaking into the empty delay).
                if (rawEndMs <= presentationFloorMs) continue
                val startMs = clampedStartMs
                val endMs = rawEndMs
                if (endMs - startMs < MIN_CHAPTER_MS) continue
                val offset = sampleOffsets[i]
                val size = stszSizes[i]
                val title = if (offset >= 0L && size >= 2L) {
                    readQuickTimeTextSample(channel, fileSize, offset, size)
                } else {
                    null
                }
                chapters += EmbeddedChapter(
                    title = title,
                    startMs = startMs,
                    endMs = endMs,
                )
            }
            return chapters.takeIf { it.size >= 2 }
        }

        private fun parseStts(channel: FileChannel, box: BoxHeader): List<Long>? {
            val size = box.payloadSize
            if (size < 8L || size > MAX_ATOM_READ_BYTES) return null
            val data = ByteArray(size.toInt())
            if (!readFully(channel, box.payloadStart, data)) return null
            val entryCount = readUInt32(data, 4)
            if (entryCount <= 0L || entryCount > (data.size - 8) / 8) return null
            val durations = ArrayList<Long>()
            var pos = 8
            for (i in 0 until entryCount.toInt()) {
                val count = readUInt32(data, pos)
                val delta = readUInt32(data, pos + 4)
                pos += 8
                val toAdd = minOf(count, (MAX_CHAPTERS - durations.size).toLong())
                for (j in 0 until toAdd.toInt()) {
                    durations += delta
                }
                if (durations.size >= MAX_CHAPTERS) break
            }
            return durations
        }

        private fun parseStsc(channel: FileChannel, box: BoxHeader): List<StscEntry>? {
            val size = box.payloadSize
            if (size < 8L || size > MAX_ATOM_READ_BYTES) return null
            val data = ByteArray(size.toInt())
            if (!readFully(channel, box.payloadStart, data)) return null
            val entryCount = readUInt32(data, 4)
            if (entryCount <= 0L || entryCount > (data.size - 8) / 12) return null
            val capped = minOf(entryCount, MAX_CHAPTERS.toLong()).toInt()
            val entries = ArrayList<StscEntry>(capped)
            var pos = 8
            for (i in 0 until capped) {
                val firstChunk = readUInt32(data, pos)
                val samplesPerChunk = readUInt32(data, pos + 4)
                pos += 12
                if (firstChunk <= 0L) continue
                entries += StscEntry(firstChunk, samplesPerChunk)
            }
            return entries.takeIf { it.isNotEmpty() }?.sortedBy { it.firstChunk }
        }

        private fun parseStsz(channel: FileChannel, box: BoxHeader): LongArray? {
            val size = box.payloadSize
            if (size < 12L || size > MAX_ATOM_READ_BYTES) return null
            val data = ByteArray(size.toInt())
            if (!readFully(channel, box.payloadStart, data)) return null
            val defaultSize = readUInt32(data, 4)
            val sampleCount = readUInt32(data, 8)
            if (sampleCount <= 0L) return null
            val capped = minOf(sampleCount, MAX_CHAPTERS.toLong()).toInt()
            if (defaultSize > 0L) {
                return LongArray(capped) { defaultSize }
            }
            if ((data.size - 12) / 4 < capped) return null
            return LongArray(capped) { i -> readUInt32(data, 12 + i * 4) }
        }

        private fun parseStco(channel: FileChannel, box: BoxHeader): LongArray? {
            val size = box.payloadSize
            if (size < 8L || size > MAX_ATOM_READ_BYTES) return null
            val data = ByteArray(size.toInt())
            if (!readFully(channel, box.payloadStart, data)) return null
            val entryCount = readUInt32(data, 4)
            if (entryCount <= 0L || entryCount > (data.size - 8) / 4) return null
            val capped = minOf(entryCount, MAX_CHAPTERS.toLong()).toInt()
            return LongArray(capped) { i -> readUInt32(data, 8 + i * 4) }
        }

        private fun parseCo64(channel: FileChannel, box: BoxHeader): LongArray? {
            val size = box.payloadSize
            if (size < 8L || size > MAX_ATOM_READ_BYTES) return null
            val data = ByteArray(size.toInt())
            if (!readFully(channel, box.payloadStart, data)) return null
            val entryCount = readUInt32(data, 4)
            if (entryCount <= 0L || entryCount > (data.size - 8) / 8) return null
            val capped = minOf(entryCount, MAX_CHAPTERS.toLong()).toInt()
            return LongArray(capped) { i -> readInt64(data, 8 + i * 8) }
        }

        private fun readQuickTimeTextSample(
            channel: FileChannel,
            fileSize: Long,
            offset: Long,
            sampleSize: Long,
        ): String? {
            if (offset < 0L || sampleSize < 2L || offset > fileSize) return null
            val readLen = minOf(sampleSize, fileSize - offset, MAX_TEXT_SAMPLE_BYTES.toLong()).toInt()
            if (readLen < 2) return null
            val buf = ByteArray(readLen)
            if (!readFully(channel, offset, buf)) return null
            val textLen = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
            val avail = minOf(textLen, readLen - 2)
            if (avail <= 0) return null
            return decodeQuickTimeText(buf, 2, avail)
        }

        private fun decodeQuickTimeText(buf: ByteArray, offset: Int, length: Int): String? {
            return when {
                length >= 2 && buf[offset] == 0xFE.toByte() && buf[offset + 1] == 0xFF.toByte() ->
                    decodeTitleBytes(buf, offset + 2, length - 2, Charsets.UTF_16BE)
                length >= 2 && buf[offset] == 0xFF.toByte() && buf[offset + 1] == 0xFE.toByte() ->
                    decodeTitleBytes(buf, offset + 2, length - 2, Charsets.UTF_16LE)
                length >= 3 &&
                    buf[offset] == 0xEF.toByte() &&
                    buf[offset + 1] == 0xBB.toByte() &&
                    buf[offset + 2] == 0xBF.toByte() ->
                    decodeTitleBytes(buf, offset + 3, length - 3, Charsets.UTF_8)
                else ->
                    decodeTitleBytes(buf, offset, length, Charsets.UTF_8)
            }
        }

        private fun decodeTitleBytes(buf: ByteArray, offset: Int, length: Int, charset: Charset): String? {
            if (length <= 0) return null
            val raw = String(buf, offset, length, charset)
            val cleaned = raw.trimEnd('\u0000').trim()
            if (cleaned.isEmpty()) return null
            return if (cleaned.length > MAX_TITLE_CHARS) cleaned.substring(0, MAX_TITLE_CHARS) else cleaned
        }

        private inline fun forEachChildBox(
            channel: FileChannel,
            start: Long,
            end: Long,
            depth: Int,
            block: (BoxHeader) -> Unit,
        ) {
            if (depth > MAX_BOX_DEPTH || start < 0L || start >= end) return
            var pos = start
            var count = 0
            while (pos < end && count < MAX_BOXES_PER_CONTAINER) {
                val box = readBoxHeader(channel, pos, end) ?: break
                count++
                block(box)
                if (box.boxEnd <= pos) break
                pos = box.boxEnd
            }
        }

        private fun readBoxHeader(channel: FileChannel, pos: Long, parentEnd: Long): BoxHeader? {
            if (pos < 0L || parentEnd - pos < 8L) return null
            val hdr = ByteArray(8)
            if (!readFully(channel, pos, hdr)) return null
            val size32 = readUInt32(hdr, 0)
            val type = readInt32(hdr, 4)
            val headerLen: Long
            val boxSize: Long
            when (size32) {
                0L -> {
                    headerLen = 8L
                    boxSize = parentEnd - pos
                }
                1L -> {
                    if (parentEnd - pos < 16L) return null
                    val ext = ByteArray(8)
                    if (!readFully(channel, pos + 8L, ext)) return null
                    val size64 = readInt64(ext, 0)
                    if (size64 < 16L) return null
                    headerLen = 16L
                    boxSize = size64
                }
                in 2L..7L -> return null
                else -> {
                    headerLen = 8L
                    boxSize = size32
                }
            }
            if (boxSize < headerLen || boxSize > parentEnd - pos) return null
            return BoxHeader(
                type = type,
                boxStart = pos,
                payloadStart = pos + headerLen,
                boxEnd = pos + boxSize,
            )
        }

        private fun readFully(channel: FileChannel, position: Long, target: ByteArray): Boolean {
            if (position < 0L) return false
            val bb = ByteBuffer.wrap(target)
            var pos = position
            while (bb.hasRemaining()) {
                val read = channel.read(bb, pos)
                if (read <= 0) return false
                pos += read
            }
            return true
        }

        private fun scaleToMs(ticks: Long, timescale: Long): Long {
            if (ticks <= 0L || timescale <= 0L) return 0L
            val seconds = ticks / timescale
            val remainder = ticks % timescale
            return seconds * 1_000L + (remainder * 1_000L) / timescale
        }

        private fun readInt32(b: ByteArray, offset: Int): Int =
            ((b[offset].toInt() and 0xFF) shl 24) or
                ((b[offset + 1].toInt() and 0xFF) shl 16) or
                ((b[offset + 2].toInt() and 0xFF) shl 8) or
                (b[offset + 3].toInt() and 0xFF)

        private fun readUInt32(b: ByteArray, offset: Int): Long =
            readInt32(b, offset).toLong() and 0xFFFF_FFFFL

        private fun readInt64(b: ByteArray, offset: Int): Long =
            ((b[offset].toLong() and 0xFFL) shl 56) or
                ((b[offset + 1].toLong() and 0xFFL) shl 48) or
                ((b[offset + 2].toLong() and 0xFFL) shl 40) or
                ((b[offset + 3].toLong() and 0xFFL) shl 32) or
                ((b[offset + 4].toLong() and 0xFFL) shl 24) or
                ((b[offset + 5].toLong() and 0xFFL) shl 16) or
                ((b[offset + 6].toLong() and 0xFFL) shl 8) or
                (b[offset + 7].toLong() and 0xFFL)

        private fun fourCc(code: String): Int {
            require(code.length == 4)
            return ((code[0].code and 0xFF) shl 24) or
                ((code[1].code and 0xFF) shl 16) or
                ((code[2].code and 0xFF) shl 8) or
                (code[3].code and 0xFF)
        }
    }
}
