package dev.xarchives.manager.core

import dev.xarchives.manager.BuildConfig
import dev.xarchives.manager.data.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val RELEASES_API = "https://api.github.com/repos/TryXOxd/x-archives/releases/latest"
    const val RELEASES_PAGE = "https://github.com/TryXOxd/x-archives/releases"
    const val REPO_PAGE = "https://github.com/TryXOxd/x-archives"

    /**
     * Compares numeric version parts (e.g. "v4.2.0-pro" > "4.1.0-pro").
     */
    fun isNewerVersion(remoteTag: String, currentVersion: String = BuildConfig.VERSION_NAME): Boolean {
        val r = extractNumbers(remoteTag)
        val c = extractNumbers(currentVersion)
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun extractNumbers(raw: String): List<Int> {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        return clean.split(".").mapNotNull { it.toIntOrNull() }
    }

    suspend fun checkLatestUpdate(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "X-ARCHIVES/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("HTTP $code")
                val body = conn.inputStream.bufferedReader().readText()
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "")
                if (tag.isBlank() || !isNewerVersion(tag)) return@runCatching null

                val title = json.optString("name", tag).ifBlank { tag }
                val notes = json.optString("body", "Bug fixes and improvements.").take(600)
                val pageUrl = json.optString("html_url", RELEASES_PAGE)
                val assets = json.optJSONArray("assets")
                var apkUrl = pageUrl
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val nm = a.optString("name", "")
                        if (nm.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", pageUrl)
                            break
                        }
                    }
                }
                UpdateInfo(
                    latestTag = tag,
                    latestVersionName = tag.removePrefix("v").removePrefix("V"),
                    title = title,
                    notes = notes,
                    apkDownloadUrl = apkUrl,
                    releasePageUrl = pageUrl
                )
            } finally {
                conn.disconnect()
            }
        }
    }
}
