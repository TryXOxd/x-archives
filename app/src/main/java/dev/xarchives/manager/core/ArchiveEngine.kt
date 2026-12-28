package dev.xarchives.manager.core

import dev.xarchives.manager.data.ArchiveEntryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ArchiveEngine {

    private fun safeChild(destDir: File, entryName: String): File {
        val out = File(destDir, entryName)
        val destCanon = destDir.canonicalPath
        val outCanon = out.canonicalPath
        if (!outCanon.startsWith(destCanon + File.separator) && outCanon != destCanon) {
            throw SecurityException("Blocked unsafe archive path: $entryName")
        }
        return out
    }

    suspend fun listEntries(archive: File): Result<List<ArchiveEntryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val lower = archive.name.lowercase()
            when {
                lower.endsWith(".zip") || lower.endsWith(".apks") || lower.endsWith(".xapk") || lower.endsWith(".apk") -> {
                    ZipFile(archive).use { zf ->
                        zf.entries().asSequence().map { e ->
                            ArchiveEntryItem(e.name, e.size.coerceAtLeast(0L), e.compressedSize.coerceAtLeast(0L), e.isDirectory)
                        }.take(400).toList()
                    }
                }
                lower.endsWith(".7z") -> {
                    SevenZFile.Builder().setFile(archive).get().use { sz ->
                        val items = mutableListOf<ArchiveEntryItem>()
                        var entry = sz.nextEntry
                        while (entry != null && items.size < 400) {
                            items.add(ArchiveEntryItem(entry.name, entry.size.coerceAtLeast(0L), 0L, entry.isDirectory))
                            entry = sz.nextEntry
                        }
                        items
                    }
                }
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                    TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive)))).use { tis ->
                        val items = mutableListOf<ArchiveEntryItem>()
                        var entry = tis.nextEntry
                        while (entry != null && items.size < 400) {
                            items.add(ArchiveEntryItem(entry.name, entry.size.coerceAtLeast(0L), 0L, entry.isDirectory))
                            entry = tis.nextEntry
                        }
                        items
                    }
                }
                lower.endsWith(".tar") -> {
                    TarArchiveInputStream(BufferedInputStream(FileInputStream(archive))).use { tis ->
                        val items = mutableListOf<ArchiveEntryItem>()
                        var entry = tis.nextEntry
                        while (entry != null && items.size < 400) {
                            items.add(ArchiveEntryItem(entry.name, entry.size.coerceAtLeast(0L), 0L, entry.isDirectory))
                            entry = tis.nextEntry
                        }
                        items
                    }
                }
                lower.endsWith(".gz") -> {
                    listOf(ArchiveEntryItem(archive.name.removeSuffix(".gz"), archive.length(), archive.length(), false))
                }
                else -> error("Unsupported archive format")
            }
        }
    }

    suspend fun testIntegrity(archive: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val lower = archive.name.lowercase()
            if (lower.endsWith(".zip") || lower.endsWith(".apks")) {
                var count = 0
                ZipFile(archive).use { zf ->
                    val crc = CRC32()
                    val buf = ByteArray(16 * 1024)
                    zf.entries().asSequence().forEach { e ->
                        if (!e.isDirectory) {
                            crc.reset()
                            zf.getInputStream(e).use { inp ->
                                var r = inp.read(buf)
                                while (r > 0) { crc.update(buf, 0, r); r = inp.read(buf) }
                            }
                            if (e.crc != -1L && crc.value != e.crc) error("CRC mismatch: ${e.name}")
                        }
                        count++
                    }
                }
                "Verified $count entries • CRC32 OK (0 errors)"
            } else {
                val entries = listEntries(archive).getOrThrow()
                "Header & listing OK (${entries.size} entries)"
            }
        }
    }

    suspend fun extract(
        archive: File,
        destDir: File,
        password: String? = null,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destDir.mkdirs()
            val lower = archive.name.lowercase()
            when {
                lower.endsWith(".zip") || lower.endsWith(".apks") || lower.endsWith(".xapk") -> {
                    ZipFile(archive).use { zf ->
                        val all = zf.entries().toList()
                        all.forEachIndexed { idx, e ->
                            val out = safeChild(destDir, e.name)
                            if (e.isDirectory) out.mkdirs() else {
                                out.parentFile?.mkdirs()
                                zf.getInputStream(e).use { inp -> FileOutputStream(out).use { inp.copyTo(it) } }
                            }
                            onProgress((idx + 1).toFloat() / all.size.coerceAtLeast(1), e.name)
                        }
                    }
                }
                lower.endsWith(".7z") -> {
                    val builder = SevenZFile.Builder().setFile(archive)
                    if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
                    builder.get().use { sz ->
                        val buf = ByteArray(32 * 1024)
                        var entry = sz.nextEntry
                        var count = 0
                        while (entry != null) {
                            val out = safeChild(destDir, entry.name)
                            if (entry.isDirectory) out.mkdirs() else {
                                out.parentFile?.mkdirs()
                                FileOutputStream(out).use { fos ->
                                    var r = sz.read(buf)
                                    while (r > 0) { fos.write(buf, 0, r); r = sz.read(buf) }
                                }
                            }
                            count++
                            onProgress((count % 90 + 10) / 100f, entry.name)
                            entry = sz.nextEntry
                        }
                    }
                }
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> {
                    TarArchiveInputStream(GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive)))).use { tis ->
                        extractTarStream(tis, destDir, onProgress)
                    }
                }
                lower.endsWith(".tar") -> {
                    TarArchiveInputStream(BufferedInputStream(FileInputStream(archive))).use { tis ->
                        extractTarStream(tis, destDir, onProgress)
                    }
                }
                lower.endsWith(".gz") -> {
                    val out = safeChild(destDir, archive.name.removeSuffix(".gz"))
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive))).use { inp ->
                        FileOutputStream(out).use { inp.copyTo(it) }
                    }
                    onProgress(1f, out.name)
                }
                else -> error("Unsupported archive format")
            }
            onProgress(1f, "Done")
            destDir
        }
    }

    private fun extractTarStream(tis: TarArchiveInputStream, destDir: File, onProgress: (Float, String) -> Unit) {
        var entry = tis.nextEntry
        var count = 0
        while (entry != null) {
            val out = safeChild(destDir, entry.name)
            if (entry.isDirectory) out.mkdirs() else {
                out.parentFile?.mkdirs()
                FileOutputStream(out).use { tis.copyTo(it) }
            }
            count++
            onProgress((count % 85 + 10) / 100f, entry.name)
            entry = tis.nextEntry
        }
    }

    suspend fun compress(
        sources: List<File>,
        destFile: File,
        format: String,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val allFiles = mutableListOf<Pair<File, String>>()
            fun collect(f: File, rel: String) {
                if (f.isDirectory) {
                    f.listFiles()?.forEach { child -> collect(child, "$rel/${child.name}") }
                } else {
                    allFiles.add(f to rel)
                }
            }
            sources.forEach { src -> collect(src, src.name) }
            val total = allFiles.size.coerceAtLeast(1)

            when (format.lowercase()) {
                "tar.gz", "tgz" -> {
                    TarArchiveOutputStream(GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(destFile)))).use { tos ->
                        tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        allFiles.forEachIndexed { idx, (file, rel) ->
                            val entry = TarArchiveEntry(file, rel)
                            tos.putArchiveEntry(entry)
                            FileInputStream(file).use { it.copyTo(tos) }
                            tos.closeArchiveEntry()
                            onProgress((idx + 1).toFloat() / total, rel)
                        }
                    }
                }
                else -> {
                    ZipOutputStream(BufferedOutputStream(FileOutputStream(destFile))).use { zos ->
                        zos.setLevel(6)
                        allFiles.forEachIndexed { idx, (file, rel) ->
                            zos.putNextEntry(ZipEntry(rel))
                            FileInputStream(file).use { it.copyTo(zos) }
                            zos.closeEntry()
                            onProgress((idx + 1).toFloat() / total, rel)
                        }
                    }
                }
            }
            onProgress(1f, destFile.name)
            destFile
        }
    }
}
