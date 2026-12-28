package dev.xarchives.manager.core

import dev.xarchives.manager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Lightweight 100% offline, on-device AI heuristic analyzer.
 * Zero network calls, zero telemetry, zero data leaves the device.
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
                    badge = "Empty"
                    tone = "warn"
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
                        badge = "Review Perms"
                        tone = "warn"
                        notes.add("Elevated permissions: ${elevated.joinToString { it.substringAfterLast('.') }}")
                    } else {
                        notes.add("No high-risk permissions detected (${info.permissions.size} total).")
                    }
                } else {
                    notes.add("Installer archive (${FormatUtils.formatBytes(file.length())}).")
                }
            }
            fileEngine.isArchiveName(file.name) -> {
                val res = archiveEngine.listEntries(file)
                res.onSuccess { entries ->
                    notes.add("Valid archive with ${entries.size} entry/entries (${FormatUtils.formatBytes(file.length())}).")
                }.onFailure {
                    badge = "Locked / Error"
                    tone = "warn"
                    notes.add("Could not list entries directly (may be password-encrypted or RAR5).")
                }
            }
            ext in setOf("txt", "md", "json", "kt", "xml", "sh", "prop", "env", "log") -> {
                val sample = runCatching { file.readText().take(24_000) }.getOrDefault("")
                val lines = sample.lines().size
                notes.add("Readable text/code file (~$lines lines analyzed locally).")
                if (Regex("api[_-]?key|secret|password|token", RegexOption.IGNORE_CASE).containsMatchIn(sample)) {
                    badge = "Check Secrets"
                    tone = "warn"
                    notes.add("Sensitive keyword pattern detected (key/token/password). Keep this file private.")
                } else {
                    notes.add("No obvious secret or token patterns found.")
                }
            }
            else -> {
                notes.add("File type: ${ext.uppercase().ifEmpty { "Binary" }} • ${FormatUtils.formatBytes(file.length())}")
            }
        }

        if (!file.isDirectory) {
            val sha = fileEngine.computeDigest(file, "SHA-256")
            notes.add("SHA-256: ${sha.take(24)}…")
        }
        AiFileReport(file.name, badge, tone, notes)
    }

    suspend fun answerQuery(query: String, baseDir: File): AiInsight = withContext(Dispatchers.IO) {
        val q = query.lowercase()
        when {
            q.contains("dup") || q.contains("same") || q.contains("copy") -> {
                val dups = findDuplicates(baseDir)
                val wasted = dups.sumOf { it.sizeBytes * (it.files.size - 1) }
                if (dups.isEmpty()) AiInsight("Duplicate Check", "Zero duplicate files found locally.", "safe")
                else AiInsight("Found ${dups.size} Duplicate Group(s)", "Extra copies occupy ${FormatUtils.formatBytes(wasted)}. Review or clean them safely.", "warn", "Open Storage", "storage")
            }
            q.contains("apk") || q.contains("risk") || q.contains("sec") -> {
                val apks = baseDir.listFiles()?.filter { it.extension.lowercase() == "apk" }.orEmpty()
                AiInsight("APK Security Audit", "Found ${apks.size} APK(s) in root. Long-press any APK → AI Analyze to inspect its exact Android permissions offline.", "info")
            }
            q.contains("org") || q.contains("root") || q.contains("tidy") || q.contains("clean") -> {
                val loose = findLooseRootFiles(baseDir)
                if (loose.isEmpty()) AiInsight("Root Is Clean", "No loose ZIP or APK files in /storage/emulated/0.", "safe")
                else AiInsight("Organize ${loose.size} File(s)", "Found loose archives/APKs in root. Tap Auto-Organize to move them into Archives/ and APK_Backups/.", "info", "Auto-Organize", "organize")
            }
            q.contains("big") || q.contains("large") || q.contains("space") -> {
                val stats = fileEngine.computeStorageStats(baseDir)
                val top = stats.largeFiles.firstOrNull()
                AiInsight(
                    "Storage Insight",
                    "Free: ${FormatUtils.formatBytes(stats.freeBytes)} of ${FormatUtils.formatBytes(stats.totalBytes)}. Largest scanned file: ${top?.let { "${it.name} (${FormatUtils.formatBytes(it.sizeBytes)})" } ?: "none"}.",
                    "info",
                    "Analyze Storage",
                    "storage"
                )
            }
            else -> {
                val count = baseDir.list()?.size ?: 0
                AiInsight(
                    "On-Device Summary",
                    "Root has $count entries. 100% offline analysis (0 KB uploaded). Try: \"duplicates\", \"APK risk\", \"organize root\", or \"large files\".",
                    "safe"
                )
            }
        }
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
