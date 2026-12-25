package com.tingxia.app.download

import android.content.Context
import android.util.AtomicFile
import com.tingxia.app.data.remote.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

object OfflineTimelineCodec {
    private val VERSION_PATTERN = Regex("\"version\"\\s*:\\s*(\\d+)")
    private val SYNCED_PATTERN = Regex("\"synced\"\\s*:\\s*(true|false)")

    data class HeaderMeta(
        val synced: Boolean,
    )

    fun encode(value: FqChapterTimeline): String {
        val body = JSONObject().apply {
            put("title", value.title)
            put("paragraphs", JSONArray().apply { value.paragraphs.forEach { p -> put(JSONObject().apply {
                put("order", p.order); put("index", p.index); put("title", p.isTitle); put("text", p.text)
            }) } })
            put("sentences", JSONArray().apply { value.sentences.forEach { s -> put(JSONObject().apply {
                put("start", s.startMs); put("end", s.endMs); put("text", s.text)
                put("spans", JSONArray().apply { s.spans.forEach { put(JSONArray(listOf(it.paragraph, it.start, it.end))) } })
            }) } })
        }.toString()
        // Emit version & synced at the very beginning regardless of JSONObject map iteration order
        // so probeHeader() only needs a tiny leading prefix even for multi-megabyte files.
        return """{"version":1,"synced":${value.synced},${body.removePrefix("{")}"""
    }

    /**
     * Lightweight header probe over the leading bytes of an encoded timeline file.
     * Returns non-null when the prefix clearly declares version=1 and synced=true/false,
     * avoiding loading multi-megabyte JSON bodies just to check offline text metadata.
     */
    fun probeHeader(prefix: String): HeaderMeta? {
        val trimmed = prefix.trimStart()
        if (!trimmed.startsWith("{")) return null
        val versionMatch = VERSION_PATTERN.find(trimmed)
        if (versionMatch != null && versionMatch.groupValues[1] != "1") return null
        val syncedMatch = SYNCED_PATTERN.find(trimmed) ?: return null
        if (versionMatch == null) return null
        return HeaderMeta(synced = syncedMatch.groupValues[1] == "true")
    }

    /** Basic end-of-file completeness check so truncated JSON files fail fast instead of passing header probes. */
    fun isPlausibleJsonTail(tail: String): Boolean = tail.trimEnd().endsWith("}")

    fun decode(encoded: String): FqChapterTimeline {
        val json = JSONObject(encoded)
        require(json.getInt("version") == 1)
        val paragraphs = json.getJSONArray("paragraphs")
        val sentences = json.getJSONArray("sentences")
        return FqChapterTimeline(json.getString("title"), json.getBoolean("synced"),
            (0 until paragraphs.length()).map { paragraphs.getJSONObject(it).let { p ->
                FqTimelineParagraph(p.getInt("order"), p.getInt("index"), p.getBoolean("title"), p.getString("text"))
            } },
            (0 until sentences.length()).map { sentences.getJSONObject(it).let { s ->
                val spans = s.getJSONArray("spans")
                FqTimelineSentence(s.getLong("start"), s.getLong("end"), s.getString("text"),
                    (0 until spans.length()).map { spans.getJSONArray(it).let { p -> FqTimelineSpan(p.getInt(0), p.getInt(1), p.getInt(2)) } })
            } })
    }
}

@Singleton
class OfflineTextStore @Inject constructor(@ApplicationContext context: Context) {
    private val directory = File(context.filesDir, "offline_text")
    private val lock = Any()
    private fun file(key: String) = AtomicFile(File(directory,
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".json"))

    /** Fast existence check without reading file contents. */
    suspend fun exists(key: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val f = file(key)
            val base = f.baseFile
            if (!base.isFile) {
                val restored = runCatching { f.openRead().use { it.read() >= 0 } }.getOrDefault(false)
                if (!restored) return@synchronized false
            }
            if (!base.isFile || base.length() !in 2L..MAX_BYTES) return@synchronized false
            val tail = runCatching { readTail(base) }.getOrNull() ?: return@synchronized false
            OfflineTimelineCodec.isPlausibleJsonTail(tail)
        }
    }

    /**
     * Lightweight metadata probe for refresh/download checks. Reads only the first [HEADER_PROBE_BYTES]
     * in the common case instead of allocating and parsing up to 8 MB of JSON.
     */
    suspend fun inspect(key: String): OfflineTimelineCodec.HeaderMeta? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            runCatching {
                val f = file(key)
                val base = f.baseFile
                if (base.isFile && (base.length() < 2L || base.length() > MAX_BYTES)) {
                    return@runCatching null
                }
                var prefixBytes = 0
                val prefix = f.openRead().use { input ->
                    val buf = ByteArray(HEADER_PROBE_BYTES)
                    var total = 0
                    while (total < buf.size) {
                        val read = input.read(buf, total, buf.size - total)
                        if (read <= 0) break
                        total += read
                    }
                    if (total < 2) return@runCatching null
                    prefixBytes = total
                    String(buf, 0, total, Charsets.UTF_8)
                }
                // Re-check file size after AtomicFile.openRead() may have restored a .bak file.
                val length = base.length()
                if (!base.isFile || length !in 2L..MAX_BYTES) {
                    return@runCatching null
                }
                val tail = if (length <= prefixBytes) prefix else (readTail(base) ?: return@runCatching null)
                if (!OfflineTimelineCodec.isPlausibleJsonTail(tail)) {
                    return@runCatching null
                }
                OfflineTimelineCodec.probeHeader(prefix)?.let { return@runCatching it }
                // Fallback for legacy files whose "synced" key appears after HEADER_PROBE_BYTES.
                val full = OfflineTimelineCodec.decode(String(f.readFully(), Charsets.UTF_8))
                OfflineTimelineCodec.HeaderMeta(synced = full.synced)
            }.getOrNull()
        }
    }

    private fun readTail(file: File, maxBytes: Int = TAIL_PROBE_BYTES): String? {
        val len = file.length()
        if (len < 2L) return null
        val toRead = minOf(len, maxBytes.toLong()).toInt()
        val buf = ByteArray(toRead)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(len - toRead)
            raf.readFully(buf)
        }
        return String(buf, Charsets.UTF_8)
    }

    suspend fun read(key: String): FqChapterTimeline? = withContext(Dispatchers.IO) {
        synchronized(lock) { runCatching {
            val f = file(key)
            if (f.baseFile.length() > MAX_BYTES) return@runCatching null
            OfflineTimelineCodec.decode(String(f.readFully(), Charsets.UTF_8))
        }.getOrNull() }
    }

    suspend fun write(key: String, value: FqChapterTimeline) = withContext(Dispatchers.IO) {
        val bytes = OfflineTimelineCodec.encode(value).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES) { "本章正文过大，音频下载不受影响" }
        synchronized(lock) {
            check(directory.exists() || directory.mkdirs()) { "无法创建离线正文目录" }
            val target = file(key)
            val output = target.startWrite()
            try { output.write(bytes); target.finishWrite(output) }
            catch (error: Exception) { target.failWrite(output); throw error }
        }
    }

    suspend fun remove(key: String) = withContext(Dispatchers.IO) { synchronized(lock) { file(key).delete() } }
    companion object {
        private const val MAX_BYTES = 8 * 1024 * 1024
        private const val HEADER_PROBE_BYTES = 4 * 1024
        private const val TAIL_PROBE_BYTES = 64
    }
}
