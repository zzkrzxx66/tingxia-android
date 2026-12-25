package com.tingxia.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateTest {

    @Test
    fun versionComparison_handlesPrefixesDebugSuffixAndSegmentLengths() {
        assertTrue(AppVersion.isNewer("v0.19.3", "0.19.2"))
        assertTrue(AppVersion.isNewer("0.20.0", "0.19.9"))
        assertTrue(AppVersion.isNewer("1.0.0", "0.99.99"))
        assertTrue(AppVersion.isNewer("0.19.3.1", "0.19.3"))
        assertFalse(AppVersion.isNewer("v0.19.3", "0.19.3-debug"))
        assertFalse(AppVersion.isNewer("0.19.2", "0.19.3"))
        assertFalse(AppVersion.isNewer("invalid", "0.19.2"))
    }

    @Test
    fun parseReleaseJson_extractsApkAndSha256AssetAndRejectsDraftOrPrerelease() {
        val validJson = """
            {
              "tag_name": "v0.19.3",
              "name": "听匣 v0.19.3",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/zzkrzxx66/tingxia-android/releases/tag/v0.19.3",
              "body": "- 新增 App 内在线更新",
              "published_at": "2026-12-25T03:00:00Z",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "size": 180,
                  "browser_download_url": "https://github.com/zzkrzxx66/tingxia-android/releases/download/v0.19.3/SHA256SUMS.txt"
                },
                {
                  "name": "tingxia-0.19.3.aab",
                  "size": 14000000,
                  "browser_download_url": "https://github.com/zzkrzxx66/tingxia-android/releases/download/v0.19.3/tingxia-0.19.3.aab"
                },
                {
                  "name": "tingxia-0.19.3.apk",
                  "size": 9400000,
                  "browser_download_url": "https://github.com/zzkrzxx66/tingxia-android/releases/download/v0.19.3/tingxia-0.19.3.apk"
                }
              ]
            }
        """.trimIndent()

        val release = AppVersion.parseReleaseJson(validJson)
        assertNotNull(release)
        assertEquals("0.19.3", release!!.versionName)
        assertEquals("tingxia-0.19.3.apk", release.apkName)
        assertEquals(9_400_000L, release.apkSizeBytes)
        assertEquals(
            "https://github.com/zzkrzxx66/tingxia-android/releases/download/v0.19.3/SHA256SUMS.txt",
            release.sha256SumsUrl,
        )

        val prereleaseJson = validJson.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(AppVersion.parseReleaseJson(prereleaseJson))

        val draftJson = validJson.replace("\"draft\": false", "\"draft\": true")
        assertNull(AppVersion.parseReleaseJson(draftJson))

        val traversalApkJson = validJson.replace("tingxia-0.19.3.apk", "../evil.apk")
        assertNull(AppVersion.parseReleaseJson(traversalApkJson))
    }

    @Test
    fun parseSha256ForAsset_matchesStandardAndBinaryModeLines() {
        val digestApk = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val digestAab = "1111222233334444555566667777888899990000aaaabbbbccccddddeeeeffff"
        val text = """
            $digestAab  tingxia-0.19.3.aab
            ${digestApk.uppercase()} *release-artifacts/tingxia-0.19.3.apk
        """.trimIndent()

        assertEquals(digestApk, AppVersion.parseSha256ForAsset(text, "tingxia-0.19.3.apk"))
        assertEquals(digestAab, AppVersion.parseSha256ForAsset(text, "tingxia-0.19.3.aab"))
        assertNull(AppVersion.parseSha256ForAsset(text, "other.apk"))
    }

    @Test
    fun mirrorPrefixAndUrlAllowlist_enforceHttpsAndTrustedHosts() {
        assertEquals("https://gh-proxy.com/", AppVersion.sanitizeMirrorPrefix("https://gh-proxy.com"))
        assertEquals("", AppVersion.sanitizeMirrorPrefix("http://insecure.example.com"))
        assertEquals("", AppVersion.sanitizeMirrorPrefix("https://user:pass@gh-proxy.com/"))

        val rawApk = "https://github.com/zzkrzxx66/tingxia-android/releases/download/v0.19.3/tingxia-0.19.3.apk"
        val mirrored = AppVersion.applyMirrorPrefix(rawApk, "https://gh-proxy.com")
        assertEquals("https://gh-proxy.com/$rawApk", mirrored)

        assertTrue(AppVersion.isAllowedUpdateUrl(rawApk, ""))
        assertTrue(AppVersion.isAllowedUpdateUrl("https://objects.githubusercontent.com/some/path", ""))
        assertFalse(AppVersion.isAllowedUpdateUrl("http://github.com/zzkrzxx66/tingxia-android", ""))
        assertFalse(AppVersion.isAllowedUpdateUrl("https://evil.example.com/tingxia.apk", ""))
        assertTrue(AppVersion.isAllowedUpdateUrl(mirrored, "https://gh-proxy.com"))
        assertFalse(AppVersion.isAllowedUpdateUrl(mirrored, ""))
    }
}
