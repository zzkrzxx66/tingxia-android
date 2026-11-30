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
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

object OfflineTimelineCodec {
    fun encode(value: FqChapterTimeline): String = JSONObject().apply {
        put("version", 1); put("title", value.title); put("synced", value.synced)
        put("paragraphs", JSONArray().apply { value.paragraphs.forEach { p -> put(JSONObject().apply {
            put("order", p.order); put("index", p.index); put("title", p.isTitle); put("text", p.text)
        }) } })
        put("sentences", JSONArray().apply { value.sentences.forEach { s -> put(JSONObject().apply {
            put("start", s.startMs); put("end", s.endMs); put("text", s.text)
            put("spans", JSONArray().apply { s.spans.forEach { put(JSONArray(listOf(it.paragraph, it.start, it.end))) } })
        }) } })
    }.toString()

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
    companion object { private const val MAX_BYTES = 8 * 1024 * 1024 }
}
