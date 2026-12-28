package dev.xarchives.manager.data

import androidx.compose.ui.graphics.Color
import java.io.File

enum class AppThemeMode { DARK, LIGHT }
enum class GlassStyle(val label: String) { ULTRA("Ultra"), FROSTED("Frosted"), SOLID("Solid") }
enum class NamePillStyle(val label: String) { PILL("Glass Pill"), TINTED("Color Tint"), BORDERED("Bordered"), MINIMAL("Minimal") }
enum class IconPackStyle(val label: String) { REALISTIC_3D("Realistic 3D"), FROST_TILE("Frost Tile"), FLAT("Flat") }
enum class FolderTint(val label: String, val top: Color?, val bottom: Color?, val tab: Color?) {
    AMBER("Gold", Color(0xFFFFD166), Color(0xFFE8931A), Color(0xFFCF7A0F)),
    OCEAN("Ocean", Color(0xFF60C4FF), Color(0xFF1E7BE0), Color(0xFF155FB8)),
    EMERALD("Emerald", Color(0xFF4EF2A6), Color(0xFF0EA366), Color(0xFF097F50)),
    CRIMSON("Crimson", Color(0xFFFF8AA0), Color(0xFFDC2F55), Color(0xFFB11F40)),
    STEEL("Steel", Color(0xFF94A3B8), Color(0xFF475569), Color(0xFF334155)),
    ACCENT("Accent", null, null, null)
}

enum class MainNavTab(val label: String) {
    FILES("Files"), STORAGE("Storage"), AI("AI"), TRASH("Trash")
}

enum class FileCategory(val label: String) {
    ALL("All"), ARCHIVES("Archives"), APK("APKs"), MEDIA("Media"), DOCS("Docs"), SAVED("Saved")
}

enum class SortField(val label: String) {
    NAME("Name"), SIZE("Size"), DATE("Date"), TYPE("Type")
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val accentHex: Long = 0xFF00E5FF,
    val glassStyle: GlassStyle = GlassStyle.FROSTED,
    val nameStyle: NamePillStyle = NamePillStyle.PILL,
    val wallpaperId: String = "aurora",
    val customWallpaperPath: String? = null,
    val wpBlurDp: Float = 14f,
    val wpDim: Float = 0.34f,
    val glassAlpha: Float = 0.28f,
    val iconPack: IconPackStyle = IconPackStyle.REALISTIC_3D,
    val folderTint: FolderTint = FolderTint.AMBER,
    val cornerRadiusDp: Float = 20f,
    val ambientMotion: Boolean = true,
    val highRefresh120Hz: Boolean = true,
    val showThumbnails: Boolean = true,
    val showHidden: Boolean = false,
    val showPermissions: Boolean = false,
    val rootEnabled: Boolean = false,
    val aiEnabled: Boolean = true,
    val defaultArchiveFormat: String = "zip",
    val gridView: Boolean = false,
    val sortField: SortField = SortField.NAME
)

data class FileEntry(
    val file: File,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val ext: String,
    val childCount: Int = 0,
    val isHidden: Boolean = false,
    val isArchive: Boolean = false,
    val isRootEntry: Boolean = false,
    val permissions: String = "",
    val isFavorite: Boolean = false,
    val tagColorHex: Long? = null
)

data class ArchiveEntryItem(
    val name: String,
    val sizeBytes: Long,
    val compressedSizeBytes: Long,
    val isDirectory: Boolean
)

data class TrashEntry(
    val id: String,
    val originalPath: String,
    val originalName: String,
    val trashedFilePath: String,
    val sizeBytes: Long,
    val deletedAt: Long,
    val isDirectory: Boolean
)

data class FolderTab(
    val id: String,
    val title: String,
    val dirPath: String,
    val archivePath: String? = null
)

data class ApkInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>
)

data class StorageStats(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val videosBytes: Long,
    val archivesBytes: Long,
    val apksBytes: Long,
    val imagesBytes: Long,
    val audioBytes: Long,
    val docsBytes: Long,
    val otherBytes: Long,
    val cacheBytes: Long,
    val largeFiles: List<FileEntry>
)

data class DuplicateGroup(
    val hashShort: String,
    val sizeBytes: Long,
    val files: List<File>
)

data class AiInsight(
    val title: String,
    val body: String,
    val severity: String,
    val actionLabel: String? = null,
    val actionType: String? = null
)

data class AiFileReport(
    val fileName: String,
    val badge: String,
    val badgeTone: String,
    val notes: List<String>
)

data class ClipboardState(
    val isCut: Boolean,
    val paths: List<String>
)

sealed class ActiveViewer {
    data class Video(val file: File, val playlist: List<File>) : ActiveViewer()
    data class Music(val file: File, val playlist: List<File>) : ActiveViewer()
    data class Document(val file: File) : ActiveViewer()
    data class Code(val file: File) : ActiveViewer()
    data class Images(val file: File, val playlist: List<File>) : ActiveViewer()
}
