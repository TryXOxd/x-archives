package dev.xarchives.manager.core

import dev.xarchives.manager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Smart Hybrid AI Engine:
 * - Instant On-Device Hindi / Hinglish / English temporal + folder + type search ("kal konsi file download ki thi?")
 * - Optional Online AI (Gemini API via user's own API key — zero hardcoded keys, sends metadata ONLY, never file contents!)
 */
class LocalAiEngine(private val fileEngine: FileEngine, private val archiveEngine: ArchiveEngine) {

    suspend fun findDuplicates(baseDir: File): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val bySize = mutableMapOf<Long, MutableList<File>>()
        fun scan(dir: File, depth: Int) {
            if (depth > 4) return
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith(".") || f.absolutePath.contains("Android/data")) return@forEach
                if (f.isDirectory) scan(f, depth + 1)
                else if (f.length() >= 32L * 1024L) {
                    bySize.getOrPut(f.length()) { mutableListOf() }.add(f)
                }
            }
        }
        scan(baseDir, 0)
        val groups = mutableListOf<DuplicateGroup>()
        for ((size, files) in bySize) {
            if (files.size < 2) continue
            val hashed = mutableMapOf<String, MutableList<File>>()
            for (f in files) {
                val h = fileEngine.computeDigest(f, "SHA-256")
                hashed.getOrPut(h) { mutableListOf() }.add(f)
            }
            for ((h, matches) in hashed) {
                if (matches.size > 1) groups.add(DuplicateGroup(h.take(16), size, matches))
            }
        }
        groups.sortedByDescending { it.sizeBytes * (it.files.size - 1) }.take(20)
    }

    suspend fun findLooseRootFiles(baseDir: File): List<File> = withContext(Dispatchers.IO) {
        baseDir.listFiles()?.filter { f ->
            f.isFile && !f.name.startsWith(".") &&
                (fileEngine.isArchiveName(f.name) || f.extension.lowercase() == "apk")
        }.orEmpty()
    }

    suspend fun findEmptyFolders(baseDir: File): List<File> = withContext(Dispatchers.IO) {
        baseDir.listFiles()?.filter { f ->
            f.isDirectory && !f.name.startsWith(".") && (f.list()?.isEmpty() == true)
        }.orEmpty()
    }

    suspend fun analyzeFile(file: File): AiFileReport = withContext(Dispatchers.IO) {
        val ext = file.extension.lowercase()
        val notes = mutableListOf<String>()
        var badge = "Safe"
        var tone = "safe"

        when {
            file.isDirectory -> {
                val kids = file.list()?.size ?: 0
                notes.add("Contains $kids direct item(s).")
                if (kids == 0) {
                    badge = "Empty"; tone = "warn"
                    notes.add("Empty folder — safe to move to Trash to stay organized.")
                }
            }
            ext in setOf("apk", "apks") -> {
                val info = fileEngine.inspectApk(file)
                if (info != null) {
                    notes.add("${info.appName} (${info.packageName}) v${info.versionName}")
                    val elevated = info.permissions.filter { p ->
                        p.contains("MANAGE_EXTERNAL_STORAGE") || p.contains("REQUEST_INSTALL_PACKAGES") ||
                            p.contains("READ_SMS") || p.contains("SYSTEM_ALERT_WINDOW") || p.contains("RECORD_AUDIO")
                    }
                    if (elevated.isNotEmpty()) {
                        badge = "Review Perms"; tone = "warn"
                        notes.add("Elevated permissions: ${elevated.joinToString { it.substringAfterLast('.') }}")
                    } else notes.add("No high-risk permissions detected (${info.permissions.size} total).")
                } else notes.add("Installer archive (${FormatUtils.formatBytes(file.length())}).")
            }
            fileEngine.isArchiveName(file.name) -> {
                archiveEngine.listEntries(file).onSuccess { entries ->
                    notes.add("Valid archive with ${entries.size} entry/entries (${FormatUtils.formatBytes(file.length())}).")
                }.onFailure {
                    badge = "Locked / Error"; tone = "warn"
                    notes.add("Could not list entries directly (may be password-encrypted or RAR5).")
                }
            }
            ext in setOf("txt", "md", "json", "kt", "xml", "sh", "prop", "env", "log", "html", "htm") -> {
                val sample = runCatching { file.readText().take(24_000) }.getOrDefault("")
                notes.add("Readable text/code file (~${sample.lines().size} lines scanned).")
                if (Regex("api[_-]?key|secret|password|token", RegexOption.IGNORE_CASE).containsMatchIn(sample)) {
                    badge = "Check Secrets"; tone = "warn"
                    notes.add("Sensitive keyword pattern detected (key/token/password). Keep private.")
                } else notes.add("No obvious secret or token patterns found.")
            }
            else -> notes.add("File type: ${ext.uppercase().ifEmpty { "Binary" }} • ${FormatUtils.formatBytes(file.length())}")
        }

        if (!file.isDirectory) {
            val sha = fileEngine.computeDigest(file, "SHA-256")
            notes.add("SHA-256: ${sha.take(24)}…")
        }
        AiFileReport(file.name, badge, tone, notes)
    }

    private fun collectFileIndex(baseDir: File, maxItems: Int = 250): List<File> {
        val out = mutableListOf<File>()
        fun walk(dir: File, depth: Int) {
            if (depth > 5 || out.size > 2500) return
            val kids = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in kids) {
                if (out.size > 2500) return
                if (f.name.startsWith(".")) continue
                val ap = f.absolutePath
                if (ap.contains("Android/data") || ap.contains("Android/obb")) continue
                if (f.isDirectory) walk(f, depth + 1)
                else out.add(f)
            }
        }
        walk(baseDir, 0)
        return out.sortedByDescending { it.lastModified() }.take(maxItems)
    }

    suspend fun answerQuery(
        query: String,
        baseDir: File,
        onlineEnabled: Boolean = false,
        geminiApiKey: String = ""
    ): AiInsight = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return@withContext AiInsight(
                "Ask in Hindi, Hinglish or English",
                "Try: \"mene kal konsi file download ki thi?\", \"aaj ki videos\", \"sabse badi files\", \"duplicates\", ya \"APK risk\".",
                "info"
            )
        }

        // If user enabled Online AI and added their own Gemini API key, call Gemini with compact metadata index!
        if (onlineEnabled && geminiApiKey.isNotBlank()) {
            val onlineRes = queryGeminiOnline(trimmed, baseDir, geminiApiKey)
            if (onlineRes != null) return@withContext onlineRes
        }

        // Smart Local Hindi / Hinglish / English Temporal + Folder + Type Search!
        val q = trimmed.lowercase(Locale.ROOT)
        when {
            q.contains("dup") || q.contains("same") || q.contains("डुप्लीकेट") -> {
                val dups = findDuplicates(baseDir)
                val wasted = dups.sumOf { it.sizeBytes * (it.files.size - 1) }
                if (dups.isEmpty()) return@withContext AiInsight("Duplicate Check", "Koi duplicate file nahi mili.", "safe")
                else return@withContext AiInsight(
                    "${dups.size} Duplicate Group(s) Mile",
                    "Extra copies ${FormatUtils.formatBytes(wasted)} space le rahi hain. Storage me jaake safely clean karo.",
                    "warn", "Open Storage", "storage"
                )
            }
            q.contains("org") || q.contains("tidy") || q.contains("vyavasthit") -> {
                val loose = findLooseRootFiles(baseDir)
                if (loose.isEmpty()) return@withContext AiInsight("Root Clean Hai ✓", "Root folder me koi loose ZIP/APK nahi mili.", "safe")
                else return@withContext AiInsight(
                    "${loose.size} Loose File(s) Mili",
                    "Root me loose archives/APKs hain. Auto-Organize se neat folders me move kar do.",
                    "info", "Auto-Organize", "organize"
                )
            }
        }

        // Natural language temporal + folder + type parser (Hindi + Hinglish + English)
        val cal = Calendar.getInstance()
        val nowMs = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val todayStart = cal.timeInMillis
        val yesterdayStart = todayStart - 86_400_000L
        val twoDaysAgoStart = todayStart - 2 * 86_400_000L
        val weekStart = todayStart - 7 * 86_400_000L
        val monthStart = todayStart - 30 * 86_400_000L

        var startFilter: Long? = null
        var endFilter: Long? = null
        var timeLabel = ""

        when {
            q.contains("kal") || q.contains("yesterday") || q.contains("कल") -> {
                startFilter = yesterdayStart; endFilter = todayStart; timeLabel = "kal (yesterday)"
            }
            q.contains("parso") || q.contains("परसों") -> {
                startFilter = twoDaysAgoStart; endFilter = yesterdayStart; timeLabel = "parso (2 days ago)"
            }
            q.contains("aaj") || q.contains("today") || q.contains("आज") -> {
                startFilter = todayStart; endFilter = nowMs + 60_000L; timeLabel = "aaj (today)"
            }
            q.contains("hafte") || q.contains("hafta") || q.contains("week") || q.contains("हफ्त") -> {
                startFilter = weekStart; endFilter = nowMs + 60_000L; timeLabel = "is hafte (last 7 days)"
            }
            q.contains("mahin") || q.contains("month") || q.contains("महीन") -> {
                startFilter = monthStart; endFilter = nowMs + 60_000L; timeLabel = "pichle 30 dino me"
            }
        }

        val onlyDownload = q.contains("download") || q.contains("डाउनलोड")
        val onlyVideo = q.contains("video") || q.contains("movie") || q.contains("वीडियो")
        val onlyAudio = q.contains("audio") || q.contains("song") || q.contains("gaana") || q.contains("music") || q.contains("गाना") || q.contains("mp3")
        val onlyPhoto = q.contains("photo") || q.contains("image") || q.contains("pic") || q.contains("screenshot") || q.contains("फोटो")
        val onlyDoc = q.contains("pdf") || q.contains("doc") || q.contains("html") || q.contains("txt") || q.contains("note")
        val onlyApk = q.contains("apk") || q.contains("app") || q.contains("एपीके")
        val onlyArchive = q.contains("zip") || q.contains("rar") || q.contains("7z") || q.contains("archive")
        val wantLargest = q.contains("badi") || q.contains("large") || q.contains("big") || q.contains("heavy") || q.contains("space") || q.contains("बड़ी")
        val wantRecent = q.contains("latest") || q.contains("recent") || q.contains("nayi") || q.contains("abhi") || q.contains("नई")

        val videoExts = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "flv", "m4v")
        val audioExts = setOf("mp3", "flac", "ogg", "wav", "m4a", "aac", "opus")
        val photoExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        val docExts = setOf("pdf", "html", "htm", "docx", "doc", "odt", "txt", "md", "csv")

        val allFiles = collectFileIndex(baseDir, maxItems = 400)
        var candidates = allFiles

        if (onlyDownload) candidates = candidates.filter { it.absolutePath.contains("/Download", ignoreCase = true) }
        if (onlyVideo) candidates = candidates.filter { it.extension.lowercase() in videoExts }
        if (onlyAudio) candidates = candidates.filter { it.extension.lowercase() in audioExts }
        if (onlyPhoto) candidates = candidates.filter { it.extension.lowercase() in photoExts }
        if (onlyDoc) candidates = candidates.filter { it.extension.lowercase() in docExts }
        if (onlyApk) candidates = candidates.filter { it.extension.lowercase() in setOf("apk", "apks", "xapk") }
        if (onlyArchive) candidates = candidates.filter { fileEngine.isArchiveName(it.name) }

        if (startFilter != null && endFilter != null) {
            candidates = candidates.filter { it.lastModified() in startFilter..endFilter }
        }

        // Also support keyword filename matching when user didn't only specify time/type
        val stopWords = setOf(
            "mene", "maine", "kal", "aaj", "parso", "ek", "file", "files", "download", "downloaded",
            "ki", "thi", "tha", "vo", "wo", "konsi", "kaunsi", "kaunsa", "hai", "kaha", "dikhao",
            "show", "find", "me", "my", "the", "a", "in", "from", "yesterday", "today", "which", "was",
            "video", "videos", "song", "songs", "gaana", "photo", "photos", "apk", "pdf", "zip",
            "sabse", "badi", "large", "big", "recent", "latest", "last", "week", "month", "is", "hafte"
        )
        val extraKeywords = q.split(Regex("[^a-zA-Z0-9\\u0900-\\u097F._-]+")).filter { it.length >= 2 && it !in stopWords }
        if (extraKeywords.isNotEmpty()) {
            val kwMatches = candidates.filter { f -> extraKeywords.any { kw -> f.name.lowercase().contains(kw) } }
            if (kwMatches.isNotEmpty()) candidates = kwMatches
        }

        candidates = if (wantLargest) candidates.sortedByDescending { it.length() }
        else candidates.sortedByDescending { it.lastModified() }

        val top = candidates.take(12)
        val df = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())

        return@withContext if (top.isEmpty()) {
            val hint = if (!onlineEnabled) "AI Online mode ON karke (apni free Gemini API key ke saath) aur deep natural search kar sakte ho." else "Kisi aur date ya keyword se try karo."
            AiInsight(
                "Koi Exact Match Nahi Mila",
                "${if (timeLabel.isNotEmpty()) "Time: $timeLabel • " else ""}${if (onlyDownload) "Folder: Download • " else ""}Match nahi mila. $hint",
                "info",
                if (onlyDownload) null else "Open Storage",
                if (onlyDownload) null else "storage"
            )
        } else {
            val header = buildString {
                if (timeLabel.isNotEmpty()) append("${timeLabel.replaceFirstChar { it.uppercase() }} ")
                if (onlyDownload) append("Download ")
                if (onlyVideo) append("Video ")
                if (onlyAudio) append("Audio ")
                if (onlyPhoto) append("Photo ")
                if (onlyApk) append("APK ")
                if (wantLargest) append("Largest ")
                if (wantRecent && timeLabel.isEmpty()) append("Recent ")
                append("Results (${top.size})")
            }.trim()
            val summary = top.take(3).joinToString("\n") { "• ${it.name} (${FormatUtils.formatBytes(it.length())} • ${df.format(Date(it.lastModified()))})" }
            AiInsight(
                title = header,
                body = if (top.size > 3) "$summary\n…aur ${top.size - 3} more niche tap karke kholo!" else summary,
                severity = "safe",
                matchedFiles = top
            )
        }
    }

    private fun queryGeminiOnline(query: String, baseDir: File, apiKey: String): AiInsight? {
        return runCatching {
            val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            val files = collectFileIndex(baseDir, maxItems = 110)
            val indexText = files.joinToString("\n") { f ->
                "${f.absolutePath} | ${FormatUtils.formatBytes(f.length())} | ${df.format(Date(f.lastModified()))}"
            }
            val today = df.format(Date())
            val prompt = """
You are the smart file-finder AI inside X-ARCHIVES Android app.
Current local date/time: $today
The user asks (in Hindi, Hinglish, or English): "$query"
Here is the user's device file metadata index (path | size | modified):
$indexText

Answer warmly and concisely in the same language (Hindi/Hinglish/English) the user used.
Then on the LAST lines, list exact matching file paths prefixed by `MATCH:` (one per line, max 8 paths, only paths that appear verbatim in the index above).
            """.trimIndent()

            val payload = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                ))
            }.toString()

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 9000
                readTimeout = 12000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader().readText()
                val rawReply = JSONObject(body)
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")

                val matched = mutableListOf<File>()
                val cleanLines = mutableListOf<String>()
                rawReply.lines().forEach { line ->
                    if (line.trim().startsWith("MATCH:")) {
                        val p = line.trim().removePrefix("MATCH:").trim()
                        val f = File(p)
                        if (f.exists()) matched.add(f)
                    } else cleanLines.add(line)
                }
                AiInsight(
                    title = "Online AI (Gemini)",
                    body = cleanLines.joinToString("\n").trim().ifBlank { "Here's what I found:" },
                    severity = "safe",
                    matchedFiles = matched.take(10)
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun autoOrganizeRoot(baseDir: File): Int = withContext(Dispatchers.IO) {
        val loose = findLooseRootFiles(baseDir)
        var moved = 0
        for (f in loose) {
            val destFolderName = if (f.extension.lowercase() == "apk") "APK_Backups" else "Archives"
            val destDir = File(baseDir, destFolderName).apply { mkdirs() }
            val target = File(destDir, f.name)
            if (!target.exists() && f.renameTo(target)) moved++
        }
        moved
    }
}
