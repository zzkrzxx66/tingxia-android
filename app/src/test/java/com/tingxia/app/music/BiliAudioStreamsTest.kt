package com.tingxia.app.music

import com.tingxia.app.music.model.MusicException
import com.tingxia.app.music.provider.BiliAudioStreams
import com.tingxia.app.music.provider.BiliRequestHeaders
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BiliAudioStreamsTest {
    @Test fun selectsAacAndKeepsOnlyMirrorsOfTheSameEncoding() {
        val audio = BiliAudioStreams.parse(JSONObject("""{"dash":{"audio":[
            {"codecs":"ec-3","bandwidth":900000,"baseUrl":"https://other.bilivideo.com/dolby"},
            {"codecs":"mp4a.40.2","bandwidth":64000,"baseUrl":"https://other.bilivideo.com/low"},
            {"codecs":"mp4a.40.2","bandwidth":192000,"mimeType":"audio/mp4",
             "baseUrl":"https://main.bilivideo.com/audio?sign=secret",
             "backupUrl":["https://backup.bilivideo.cn/audio", "https://main.bilivideo.com/audio?sign=secret"],
             "backup_url":["https://backup.bilivideo.cn/audio", "https://edge.szbdyd.com/audio"]}
        ]}}"""))
        assertEquals("https://main.bilivideo.com/audio?sign=secret", audio.url)
        assertEquals(listOf("https://backup.bilivideo.cn/audio", "https://edge.szbdyd.com/audio"), audio.backupUrls)
        assertEquals("audio/mp4", audio.mimeType)
        assertEquals("https://www.bilibili.com/", audio.headers["Referer"])
        assertEquals(BiliRequestHeaders.USER_AGENT, audio.headers["User-Agent"])
        assertFalse(audio.toString().contains("secret"))
    }

    @Test fun acceptsSnakeCaseAndCanUseABackupWhenTheBaseIsMissing() {
        val audio = BiliAudioStreams.parse(JSONObject("""{"dash":{"audio":[{
            "codecs":"mp4a.40.2","baseUrl":"","base_url":"https://main.bilivideo.com/audio",
            "mime_type":"audio/mp4","backup_url":["https://backup.akamaized.net/audio"]
        }]}}"""))
        assertEquals("https://main.bilivideo.com/audio", audio.url)
        assertEquals(listOf("https://backup.akamaized.net/audio"), audio.backupUrls)
        val backupOnly = BiliAudioStreams.parse(JSONObject("""{"dash":{"audio":[{
            "backupUrl":["https://backup.bilivideo.cn/audio"]
        }]}}"""))
        assertEquals("https://backup.bilivideo.cn/audio", backupOnly.url)
    }

    @Test fun rejectsUnsupportedAddressesInBothPrimaryAndBackupFields() {
        val audio = BiliAudioStreams.parse(JSONObject("""{"dash":{"audio":[{
            "baseUrl":"https://evil.example/audio",
            "backupUrl":["http://edge.bilivideo.com/audio","https://edge.bilivideo.com.evil.example/audio",
                "https://user:password@edge.bilivideo.com/audio","https://edge.bilivideo.com:8443/audio",
                "https://edge.bilivideo.com/audio"]
        }]}}"""))
        assertEquals("https://edge.bilivideo.com/audio", audio.url)
        assertTrue(audio.backupUrls.isEmpty())
        assertThrows(MusicException::class.java) {
            BiliAudioStreams.parse(JSONObject("""{"dash":{"audio":[{"baseUrl":"https://evil.example/secret"}]}}"""))
        }
    }

    @Test fun retainsLegacyDurlBackupsAndRejectsMissingStreams() {
        val audio = BiliAudioStreams.parse(JSONObject("""{"durl":[{
            "url":"https://main.bilivideo.com/video","backup_url":["https://backup.bilivideo.cn/video"]
        }]}"""))
        assertEquals("https://main.bilivideo.com/video", audio.url)
        assertEquals(listOf("https://backup.bilivideo.cn/video"), audio.backupUrls)
        assertNull(audio.mimeType)
        assertThrows(MusicException::class.java) { BiliAudioStreams.parse(JSONObject()) }
    }
}
