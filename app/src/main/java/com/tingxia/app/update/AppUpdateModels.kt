package com.tingxia.app.update

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val sha256SumsUrl: String?,
    val publishedAt: String?,
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data class Checking(val manual: Boolean) : AppUpdateState
    data class UpToDate(
        val currentVersion: String,
        val checkedAtMs: Long,
        val manual: Boolean,
    ) : AppUpdateState
    data class Available(
        val release: AppReleaseInfo,
        val manual: Boolean,
    ) : AppUpdateState
    data class Downloading(
        val release: AppReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
    ) : AppUpdateState
    data class Verifying(val release: AppReleaseInfo) : AppUpdateState
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkPath: String,
        val sha256Verified: Boolean,
    ) : AppUpdateState
    data class Error(
        val message: String,
        val release: AppReleaseInfo? = null,
        val manual: Boolean = true,
    ) : AppUpdateState
}

internal object AppVersion {
    private val VERSION_PART_REGEX = Regex("\\d+")
    private val SHA256_LINE_REGEX = Regex("^([a-fA-F0-9]{64})\\s+\\*?(.+)$")
    private val SAFE_APK_NAME_REGEX = Regex("^[A-Za-z0-9._-]+\\.apk$")
    private val TRUSTED_GITHUB_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    fun normalizeVersion(raw: String): String {
        val trimmed = raw.trim().removePrefix("v").removePrefix("V")
        val withoutBuild = trimmed.substringBefore('+').substringBefore('-')
        return withoutBuild.trim()
    }

    fun parseNumericParts(raw: String): List<Int> {
        val normalized = normalizeVersion(raw)
        if (normalized.isEmpty()) return emptyList()
        return normalized.split('.').mapNotNull { seg ->
            VERSION_PART_REGEX.find(seg)?.value?.toIntOrNull()
        }
    }

    /** Returns >0 if [a] is newer than [b], 0 if equal, <0 if older. */
    fun compare(a: String, b: String): Int {
        val pa = parseNumericParts(a)
        val pb = parseNumericParts(b)
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseNumericParts(remoteVersion)
        val currentParts = parseNumericParts(currentVersion)
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false
        return compare(remoteVersion, currentVersion) > 0
    }

    fun sanitizeMirrorPrefix(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = trimmed.toHttpUrlOrNull() ?: return ""
        if (!parsed.isHttps) return ""
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return ""
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun applyMirrorPrefix(rawUrl: String, mirrorPrefix: String): String {
        val prefix = sanitizeMirrorPrefix(mirrorPrefix)
        if (prefix.isEmpty()) return rawUrl
        val parsed = rawUrl.toHttpUrlOrNull() ?: return rawUrl
        if (!parsed.isHttps) return rawUrl
        val host = parsed.host.lowercase()
        val eligible = host == "github.com" ||
            host == "api.github.com" ||
            host.endsWith(".githubusercontent.com")
        return if (eligible) "$prefix$rawUrl" else rawUrl
    }

    fun isAllowedUpdateUrl(url: String, mirrorPrefix: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
        val host = parsed.host.lowercase()
        if (host in TRUSTED_GITHUB_HOSTS || host.endsWith(".githubusercontent.com")) return true
        val mirrorHost = sanitizeMirrorPrefix(mirrorPrefix).toHttpUrlOrNull()?.host?.lowercase()
        return mirrorHost != null && host == mirrorHost
    }

    fun parseSha256ForAsset(sha256SumsText: String, assetName: String): String? {
        val targetName = assetName.substringAfterLast('/')
        for (rawLine in sha256SumsText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val match = SHA256_LINE_REGEX.matchEntire(line) ?: continue
            val digest = match.groupValues[1].lowercase()
            val file = match.groupValues[2].trim().substringAfterLast('/')
            if (file == targetName) return digest
        }
        return null
    }

    fun parseReleaseJson(jsonText: String): AppReleaseInfo? {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) return null
        val tagName = obj.optStringOrNull("tag_name") ?: return null
        val versionName = normalizeVersion(tagName)
        if (parseNumericParts(versionName).isEmpty()) return null
        val title = obj.optStringOrNull("name") ?: "听匣 $tagName"
        val notes = obj.optStringOrNull("body").orEmpty().trim()
        val htmlUrl = obj.optStringOrNull("html_url")
            ?: "https://github.com/zzkrzxx66/tingxia-android/releases/tag/$tagName"
        val publishedAt = obj.optStringOrNull("published_at")

        val assets = obj.optJSONArray("assets") ?: return null
        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L
        var sha256Url: String? = null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optStringOrNull("name") ?: continue
            val downloadUrl = asset.optStringOrNull("browser_download_url") ?: continue
            val lower = name.lowercase()
            when {
                lower == "sha256sums.txt" -> sha256Url = downloadUrl
                lower.endsWith(".apk") && SAFE_APK_NAME_REGEX.matches(name) -> {
                    val isPreferred = lower.startsWith("tingxia-")
                    if (apkName == null || isPreferred) {
                        apkName = name
                        apkUrl = downloadUrl
                        apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                    }
                }
            }
        }

        val finalApkName = apkName ?: return null
        val finalApkUrl = apkUrl ?: return null
        return AppReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            title = title,
            notes = notes,
            htmlUrl = htmlUrl,
            apkName = finalApkName,
            apkDownloadUrl = finalApkUrl,
            apkSizeBytes = apkSize,
            sha256SumsUrl = sha256Url,
            publishedAt = publishedAt,
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (isNull(key)) return null
        return optString(key, "").trim().takeIf { it.isNotEmpty() }
    }
}
