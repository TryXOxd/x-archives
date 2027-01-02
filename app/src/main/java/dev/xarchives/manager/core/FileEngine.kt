package dev.xarchives.manager.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import dev.xarchives.manager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.DecimalFormat
import java.util.UUID

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val df = DecimalFormat("#,##0.#")
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < (1024L * 1024L) -> "${df.format(bytes / kb)} KB"
            bytes < (1024L * 1024L * 1024L) -> "${df.format(bytes / mb)} MB"
            else -> "${DecimalFormat("#,##0.00").format(bytes / gb)} GB"
        }
    }

    fun timeAgo(ts: Long): String {
        val diff = ((System.currentTimeMillis() - ts) / 1000L).coerceAtLeast(0L)
        return when {
            diff < 60L -> "just now"
            diff < 3600L -> "${diff / 60L}m ago"
            diff < 86400L -> "${diff / 3600L}h ago"
            diff < 86400L * 30L -> "${diff / 86400L}d ago"
            else -> "${diff / (86400L * 30L)}mo ago"
        }
    }
}

class FileEngine(private val context: Context, private val store: SettingsStore) {

    val rootStorageDir: File
        get() = Environment.getExternalStorageDirectory()

    val trashDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, ".xarchives_trash").apply { mkdirs() }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isArchiveName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".rar") ||
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") ||
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") || lower.endsWith(".tar.xz") ||
            lower.endsWith(".txz") || lower.endsWith(".gz") || lower.endsWith(".bz2") ||
            lower.endsWith(".xz") || lower.endsWith(".jar") || lower.endsWith(".apks") ||
            lower.endsWith(".xapk")
    }

    private fun permsOf(file: File): String {
        val d = if (file.isDirectory) "d" else "-"
        val r = if (file.canRead()) "r" else "-"
        val w = if (file.canWrite()) "w" else "-"
        val x = if (file.canExecute()) "x" else "-"
        return "$d$r$w$x------"
    }

    fun toEntry(file: File, favs: Set<String>, tags: Map<String, Long>, isRoot: Boolean = false): FileEntry {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.extension.lowercase()
        val count = if (isDir) runCatching { file.list()?.size ?: 0 }.getOrDefault(0) else 0
        return FileEntry(
            file = file,
            name = file.name.ifEmpty { file.absolutePath },
            path = file.absolutePath,
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else runCatching { file.length() }.getOrDefault(0L),
            lastModified = runCatching { file.lastModified() }.getOrDefault(0L),
            ext = ext,
            childCount = count,
            isHidden = file.name.startsWith("."),
            isArchive = !isDir && isArchiveName(file.name),
            isRootEntry = isRoot,
            permissions = permsOf(file),
            isFavorite = favs.contains(file.absolutePath),
            tagColorHex = tags[file.absolutePath]
        )
    }

    fun sortEntries(
        entries: List<FileEntry>,
        sortField: SortField,
        sortAscending: Boolean,
        foldersFirst: Boolean
    ): List<FileEntry> {
        val baseComparator: Comparator<FileEntry> = when (sortField) {
            SortField.NAME -> compareBy<FileEntry> { it.name.lowercase() }
            SortField.SIZE -> compareBy<FileEntry> { it.sizeBytes }.thenBy { it.name.lowercase() }
            SortField.DATE -> compareBy<FileEntry> { it.lastModified }.thenBy { it.name.lowercase() }
            SortField.TYPE -> compareBy<FileEntry> { it.ext.lowercase() }.thenBy { it.name.lowercase() }
        }
        val ordered = if (sortAscending) baseComparator else baseComparator.reversed()
        return if (foldersFirst) {
            entries.sortedWith(compareBy<FileEntry> { !it.isDirectory }.then(ordered))
        } else {
            entries.sortedWith(ordered)
        }
    }

    suspend fun listDirectory(
        dirPath: String,
        showHidden: Boolean,
        sortField: SortField,
        rootEnabled: Boolean,
        sortAscending: Boolean = true,
        foldersFirst: Boolean = true
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val favs = store.getFavorites()
        val tags = store.getTags()
        val dir = File(dirPath)

        // Safe Root /system listing if user enabled Root mode
        if (rootEnabled && (dirPath == "/system" || dirPath.startsWith("/system/"))) {
            return@withContext sortEntries(RootShell.listDir(dirPath, favs, tags), sortField, sortAscending, foldersFirst)
        }

        val list = runCatching { dir.listFiles()?.toList() }.getOrNull().orEmpty()
        val filtered = list.filter { f ->
            (showHidden || !f.name.startsWith("."))
        }.map { toEntry(it, favs, tags) }

        val sorted = sortEntries(filtered, sortField, sortAscending, foldersFirst)

        // Surface /system shortcut inside root storage when Root Mode is ON
        if (rootEnabled && dirPath == rootStorageDir.absolutePath) {
            val sysEntry = FileEntry(
                file = File("/system"),
                name = "system (Root)",
                path = "/system",
                isDirectory = true,
                sizeBytes = 0L,
                lastModified = System.currentTimeMillis(),
                ext = "",
                childCount = 0,
                isRootEntry = true,
                permissions = "drwxr-xr-x"
            )
            listOf(sysEntry) + sorted
        } else sorted
    }

    suspend fun listByCategory(
        baseDir: File,
        category: FileCategory,
        showHidden: Boolean,
        sortField: SortField = SortField.NAME,
        sortAscending: Boolean = true,
        foldersFirst: Boolean = true,
        applySort: Boolean = true
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val favs = store.getFavorites()
        val tags = store.getTags()
        val media = MediaLibrary(context)
        val raw = when (category) {
            FileCategory.SAVED -> favs.mapNotNull { path ->
                val f = File(path)
                if (f.exists()) toEntry(f, favs, tags) else null
            }
            FileCategory.VIDEOS -> media.loadAllVideos().map { toEntry(it.file, favs, tags) }
            FileCategory.PHOTOS -> media.loadAllImages().map { toEntry(it, favs, tags) }
            FileCategory.AUDIO -> media.loadAudioLongerThan40s().map { toEntry(it.file, favs, tags) }
            FileCategory.DOCS -> media.loadAllDocuments(baseDir, showHidden).map { toEntry(it, favs, tags) }
            else -> {
                val out = mutableListOf<FileEntry>()
                walkLimited(baseDir, showHidden, maxDepth = 8, maxFiles = 5000) { f ->
                    if (f.isFile) {
                        val e = f.extension.lowercase()
                        val match = when (category) {
                            FileCategory.ARCHIVES -> isArchiveName(f.name)
                            FileCategory.APK -> e == "apk" || e == "apks" || e == "xapk"
                            else -> true
                        }
                        if (match) out.add(toEntry(f, favs, tags))
                    }
                }
                out
            }
        }
        if (applySort) sortEntries(raw, sortField, sortAscending, foldersFirst)
        else raw.sortedByDescending { it.lastModified }
    }

    suspend fun searchFiles(baseDir: File, query: String, showHidden: Boolean): List<FileEntry> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return@withContext emptyList()
            val favs = store.getFavorites()
            val tags = store.getTags()
            val out = mutableListOf<FileEntry>()
            walkLimited(baseDir, showHidden, maxDepth = 4, maxFiles = 200) { f ->
                if (f.name.lowercase().contains(q)) out.add(toEntry(f, favs, tags))
            }
            out.sortedWith(compareBy<FileEntry>({ !it.isDirectory }, { it.name.lowercase() }))
        }

    private fun walkLimited(
        dir: File,
        showHidden: Boolean,
        maxDepth: Int,
        maxFiles: Int,
        curDepth: Int = 0,
        counter: IntArray = intArrayOf(0),
        onVisit: (File) -> Unit
    ) {
        if (curDepth > maxDepth || counter[0] >= maxFiles) return
        val kids = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (f in kids) {
            if (counter[0] >= maxFiles) return
            if (!showHidden && f.name.startsWith(".")) continue
            if (f.absolutePath.contains("Android/data") || f.absolutePath.contains("Android/obb")) continue
            counter[0]++
            onVisit(f)
            if (f.isDirectory) walkLimited(f, showHidden, maxDepth, maxFiles, curDepth + 1, counter, onVisit)
        }
    }

    fun createFolder(parentPath: String, name: String): Result<File> = runCatching {
        val target = File(parentPath, name.trim())
        if (target.exists()) error("Already exists")
        if (!target.mkdirs()) error("Could not create folder")
        target
    }

    fun createFile(parentPath: String, name: String, content: String = ""): Result<File> = runCatching {
        val target = File(parentPath, name.trim())
        if (target.exists()) error("Already exists")
        target.writeText(content)
        target
    }

    fun rename(file: File, newName: String): Result<File> = runCatching {
        val target = File(file.parentFile, newName.trim())
        if (target.exists()) error("Name already exists")
        if (!file.renameTo(target)) error("Rename failed")
        target
    }

    suspend fun copyOrMove(paths: List<String>, destDirPath: String, isCut: Boolean): Int =
        withContext(Dispatchers.IO) {
            val destDir = File(destDirPath)
            var done = 0
            for (p in paths) {
                val src = File(p)
                if (!src.exists()) continue
                var target = File(destDir, src.name)
                if (target.absolutePath == src.absolutePath) continue
                if (target.exists()) {
                    val base = src.nameWithoutExtension
                    val ext = if (src.extension.isNotEmpty() && !src.isDirectory) ".${src.extension}" else ""
                    target = File(destDir, "${base}_copy_${System.currentTimeMillis() % 10000}$ext")
                }
                val ok = if (isCut) {
                    if (src.renameTo(target)) true else {
                        copyRec(src, target) && src.deleteRecursively()
                    }
                } else {
                    copyRec(src, target)
                }
                if (ok) done++
            }
            done
        }

    private fun copyRec(src: File, dst: File): Boolean = runCatching {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child -> copyRec(child, File(dst, child.name)) }
            true
        } else {
            src.inputStream().use { inp -> dst.outputStream().use { out -> inp.copyTo(out) } }
            true
        }
    }.getOrDefault(false)

    // Real Recycle Bin!
    fun loadTrash(): List<TrashEntry> {
        val arr = runCatching { JSONArray(store.getTrashJson()) }.getOrDefault(JSONArray())
        val out = mutableListOf<TrashEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val tf = File(o.getString("trashedFilePath"))
            if (!tf.exists()) continue
            out.add(
                TrashEntry(
                    id = o.getString("id"),
                    originalPath = o.getString("originalPath"),
                    originalName = o.getString("originalName"),
                    trashedFilePath = tf.absolutePath,
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    deletedAt = o.optLong("deletedAt", System.currentTimeMillis()),
                    isDirectory = o.optBoolean("isDirectory", false)
                )
            )
        }
        return out.sortedByDescending { it.deletedAt }
    }

    private fun saveTrash(list: List<TrashEntry>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("originalPath", t.originalPath)
                    put("originalName", t.originalName)
                    put("trashedFilePath", t.trashedFilePath)
                    put("sizeBytes", t.sizeBytes)
                    put("deletedAt", t.deletedAt)
                    put("isDirectory", t.isDirectory)
                }
            )
        }
        store.setTrashJson(arr.toString())
    }

    suspend fun moveToTrash(files: List<File>): List<TrashEntry> = withContext(Dispatchers.IO) {
        val current = loadTrash().toMutableList()
        val added = mutableListOf<TrashEntry>()
        for (src in files) {
            if (!src.exists()) continue
            val id = UUID.randomUUID().toString()
            val dst = File(trashDir, "${id}_${src.name}")
            val size = if (src.isDirectory) folderSize(src) else src.length()
            val moved = src.renameTo(dst) || (copyRec(src, dst) && src.deleteRecursively())
            if (moved) {
                val entry = TrashEntry(id, src.absolutePath, src.name, dst.absolutePath, size, System.currentTimeMillis(), src.isDirectory)
                current.add(entry)
                added.add(entry)
            }
        }
        saveTrash(current)
        added
    }

    suspend fun restoreFromTrash(entries: List<TrashEntry>): Int = withContext(Dispatchers.IO) {
        val remaining = loadTrash().toMutableList()
        var restored = 0
        for (t in entries) {
            val tf = File(t.trashedFilePath)
            val dst = File(t.originalPath)
            dst.parentFile?.mkdirs()
            val ok = tf.renameTo(dst) || (copyRec(tf, dst) && tf.deleteRecursively())
            if (ok) {
                remaining.removeAll { it.id == t.id }
                restored++
            }
        }
        saveTrash(remaining)
        restored
    }

    suspend fun deleteTrashPermanently(entries: List<TrashEntry>) = withContext(Dispatchers.IO) {
        val remaining = loadTrash().toMutableList()
        for (t in entries) {
            runCatching { File(t.trashedFilePath).deleteRecursively() }
            remaining.removeAll { it.id == t.id }
        }
        saveTrash(remaining)
    }

    suspend fun listStorageCategory(
        baseDir: File,
        category: StorageCategoryType,
        showHidden: Boolean = false
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val favs = store.getFavorites()
        val tags = store.getTags()
        val media = MediaLibrary(context)
        val mediaExts = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "flv", "m4v", "mp3", "flac", "ogg", "wav", "m4a", "aac", "opus", "jpg", "jpeg", "png", "webp", "gif", "bmp")
        val docExts = setOf("pdf", "html", "htm", "txt", "md", "json", "kt", "doc", "docx", "odt", "rtf", "csv", "xml", "xlsx", "pptx", "log", "yaml", "yml")
        val apkExts = setOf("apk", "apks", "xapk")
        val list = when (category) {
            StorageCategoryType.VIDEOS -> media.loadAllVideos().map { toEntry(it.file, favs, tags) }
            StorageCategoryType.PHOTOS -> media.loadAllImages().map { toEntry(it, favs, tags) }
            StorageCategoryType.AUDIO -> media.loadAllAudioFiles().map { toEntry(it.file, favs, tags) }
            StorageCategoryType.DOCS -> media.loadAllDocuments(baseDir, showHidden).map { toEntry(it, favs, tags) }
            StorageCategoryType.ARCHIVES -> {
                val out = mutableListOf<FileEntry>()
                walkLimited(baseDir, showHidden, maxDepth = 8, maxFiles = 6000) { f ->
                    if (f.isFile && isArchiveName(f.name)) out.add(toEntry(f, favs, tags))
                }
                out
            }
            StorageCategoryType.APKS -> {
                val out = mutableListOf<FileEntry>()
                walkLimited(baseDir, showHidden, maxDepth = 8, maxFiles = 6000) { f ->
                    if (f.isFile && f.extension.lowercase() in apkExts) out.add(toEntry(f, favs, tags))
                }
                out
            }
            StorageCategoryType.OTHER -> {
                val out = mutableListOf<FileEntry>()
                walkLimited(baseDir, showHidden, maxDepth = 8, maxFiles = 6000) { f ->
                    if (f.isFile) {
                        val e = f.extension.lowercase()
                        if (e !in mediaExts && !isArchiveName(f.name) && e !in apkExts && e !in docExts) {
                            out.add(toEntry(f, favs, tags))
                        }
                    }
                }
                out
            }
            StorageCategoryType.ALL_LARGEST -> {
                val map = LinkedHashMap<String, FileEntry>()
                media.loadAllVideos().forEach { map[it.path] = toEntry(it.file, favs, tags) }
                media.loadAllImages().forEach { map[it.absolutePath] = toEntry(it, favs, tags) }
                media.loadAllAudioFiles().forEach { map[it.path] = toEntry(it.file, favs, tags) }
                walkLimited(baseDir, showHidden, maxDepth = 8, maxFiles = 6000) { f ->
                    if (f.isFile && !map.containsKey(f.absolutePath)) {
                        map[f.absolutePath] = toEntry(f, favs, tags)
                    }
                }
                map.values.toList()
            }
        }
        list.sortedByDescending { it.sizeBytes }
    }

    suspend fun computeStorageStats(baseDir: File): StorageStats = withContext(Dispatchers.IO) {
        val stat = runCatching { StatFs(baseDir.absolutePath) }.getOrNull()
        val total = stat?.totalBytes ?: 1L
        val free = stat?.availableBytes ?: 0L
        val used = (total - free).coerceAtLeast(0L)
        val media = MediaLibrary(context)
        val allVideos = media.loadAllVideos()
        val allImages = media.loadAllImages()
        val allAudio = media.loadAllAudioFiles()
        val vid = allVideos.sumOf { it.sizeBytes }
        val img = allImages.sumOf { it.length() }
        val aud = allAudio.sumOf { it.sizeBytes }

        var arc = 0L; var arcCnt = 0
        var apk = 0L; var apkCnt = 0
        var doc = 0L; var docCnt = 0
        var oth = 0L; var othCnt = 0
        val largeMap = LinkedHashMap<String, FileEntry>()
        val favs = store.getFavorites()
        val tags = store.getTags()

        allVideos.filter { it.sizeBytes >= 30L * 1024L * 1024L }.forEach { largeMap[it.path] = toEntry(it.file, favs, tags) }
        allAudio.filter { it.sizeBytes >= 20L * 1024L * 1024L }.forEach { largeMap[it.path] = toEntry(it.file, favs, tags) }

        val mediaExts = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "flv", "m4v", "mp3", "flac", "ogg", "wav", "m4a", "aac", "opus", "jpg", "jpeg", "png", "webp", "gif", "bmp")
        val docExts = setOf("pdf", "html", "htm", "txt", "md", "json", "kt", "doc", "docx", "odt", "rtf", "csv", "xml", "xlsx", "pptx", "log", "yaml", "yml")
        val apkExts = setOf("apk", "apks", "xapk")

        walkLimited(baseDir, showHidden = false, maxDepth = 7, maxFiles = 5000) { f ->
            if (f.isFile) {
                val sz = f.length()
                val e = f.extension.lowercase()
                when {
                    e in mediaExts -> Unit // counted exactly via MediaStore
                    isArchiveName(f.name) -> { arc += sz; arcCnt++ }
                    e in apkExts -> { apk += sz; apkCnt++ }
                    e in docExts -> { doc += sz; docCnt++ }
                    else -> { oth += sz; othCnt++ }
                }
                if (sz >= 30L * 1024L * 1024L && !largeMap.containsKey(f.absolutePath)) {
                    largeMap[f.absolutePath] = toEntry(f, favs, tags)
                }
            }
        }
        val appCache = runCatching { folderSize(context.cacheDir) }.getOrDefault(0L)
        StorageStats(
            totalBytes = total,
            freeBytes = free,
            usedBytes = used,
            videosBytes = vid,
            videosCount = allVideos.size,
            archivesBytes = arc,
            archivesCount = arcCnt,
            apksBytes = apk,
            apksCount = apkCnt,
            imagesBytes = img,
            imagesCount = allImages.size,
            audioBytes = aud,
            audioCount = allAudio.size,
            docsBytes = doc,
            docsCount = docCnt,
            otherBytes = oth,
            otherCount = othCnt,
            cacheBytes = appCache,
            largeFiles = largeMap.values.sortedByDescending { it.sizeBytes }.take(30)
        )
    }

    fun folderSize(dir: File): Long {
        var sum = 0L
        dir.listFiles()?.forEach { f -> sum += if (f.isDirectory) folderSize(f) else f.length() }
        return sum
    }

    suspend fun computeDigest(file: File, algo: String = "SHA-256"): String = withContext(Dispatchers.IO) {
        if (!file.exists() || file.isDirectory) return@withContext "N/A"
        runCatching {
            val md = MessageDigest.getInstance(algo)
            FileInputStream(file).use { inp ->
                val buf = ByteArray(16 * 1024)
                var read = inp.read(buf)
                var hashed = 0L
                val maxHash = 24L * 1024L * 1024L // cap at 24 MB for crisp speed on large videos
                while (read > 0 && hashed < maxHash) {
                    md.update(buf, 0, read)
                    hashed += read
                    read = inp.read(buf)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("Error")
    }

    fun inspectApk(apkFile: File): ApkInfo? = runCatching {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS
        val pi = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return@runCatching null
        pi.applicationInfo?.sourceDir = apkFile.absolutePath
        pi.applicationInfo?.publicSourceDir = apkFile.absolutePath
        val label = pi.applicationInfo?.let { pm.getApplicationLabel(it).toString() } ?: apkFile.nameWithoutExtension
        val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
        ApkInfo(
            appName = label,
            packageName = pi.packageName ?: "unknown",
            versionName = pi.versionName ?: "1.0",
            versionCode = verCode,
            minSdk = pi.applicationInfo?.minSdkVersion ?: 21,
            targetSdk = pi.applicationInfo?.targetSdkVersion ?: 34,
            permissions = pi.requestedPermissions?.toList().orEmpty()
        )
    }.getOrNull()
}
