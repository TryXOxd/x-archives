package dev.xarchives.manager.core

import dev.xarchives.manager.data.FileEntry
import java.io.File

object RootShell {
    fun isRootAvailable(): Boolean {
        val paths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/local/bin/su")
        return paths.any { File(it).exists() }
    }

    fun listDir(path: String, favs: Set<String>, tags: Map<String, Long>): List<FileEntry> {
        val safePath = path.replace("'", "'\\''")
        val output = runCatching {
            val proc = ProcessBuilder("su", "-c", "ls -la '$safePath'")
                .redirectErrorStream(true)
                .start()
            val text = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            text
        }.getOrNull() ?: return fallbackReadOnly(path, favs, tags)

        val entries = output.lines().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 8) null else {
                val perm = parts[0]
                val name = parts.last()
                if (name == "." || name == "..") null else {
                    val isDir = perm.startsWith("d")
                    val full = if (path == "/") "/$name" else "$path/$name"
                    val size = parts.getOrNull(4)?.toLongOrNull() ?: 0L
                    FileEntry(
                        file = File(full),
                        name = name,
                        path = full,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else size,
                        lastModified = 0L,
                        ext = if (isDir) "" else File(full).extension.lowercase(),
                        isRootEntry = true,
                        permissions = perm,
                        isFavorite = favs.contains(full),
                        tagColorHex = tags[full]
                    )
                }
            }
        }
        return if (entries.isNotEmpty()) entries else fallbackReadOnly(path, favs, tags)
    }

    private fun fallbackReadOnly(path: String, favs: Set<String>, tags: Map<String, Long>): List<FileEntry> {
        return runCatching {
            File(path).listFiles()?.map { f ->
                FileEntry(
                    file = f,
                    name = f.name,
                    path = f.absolutePath,
                    isDirectory = f.isDirectory,
                    sizeBytes = if (f.isDirectory) 0L else f.length(),
                    lastModified = f.lastModified(),
                    ext = if (f.isDirectory) "" else f.extension.lowercase(),
                    isRootEntry = true,
                    permissions = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--",
                    isFavorite = favs.contains(f.absolutePath),
                    tagColorHex = tags[f.absolutePath]
                )
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
}
