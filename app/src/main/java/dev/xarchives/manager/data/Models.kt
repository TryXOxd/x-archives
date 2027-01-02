package dev.xarchives.manager.data

import androidx.compose.ui.graphics.Color
import java.io.File

enum class AppThemeMode { DARK, LIGHT }
enum class GlassStyle(val label: String) {
    ULTRA("Clear"),
    FROSTED("Glass"),
    SOLID("Solid"),
    METAL("Metal")
}
enum class MetalFinish(val label: String, val baseHex: Long, val highlightHex: Long, val shadowHex: Long, val isLight: Boolean = false) {
    TITANIUM("Titanium", 0xFF3A414E, 0xFF6B7484, 0xFF1D222B),
    GRAPHITE("Graphite", 0xFF23262D, 0xFF454B57, 0xFF111318),
    GUNMETAL("Gunmetal", 0xFF2C3440, 0xFF536073, 0xFF151921),
    NAVY_STEEL("Navy Steel", 0xFF1E2D42, 0xFF3E5A7E, 0xFF0E1724),
    SILVER("Brushed Silver", 0xFFD5DAE2, 0xFFF4F6FA, 0xFF9EA6B4, isLight = true),
    ROSE_BRONZE("Rose Bronze", 0xFF4A3333, 0xFF7D5856, 0xFF261819),
    MATTE_BLACK("Matte Black", 0xFF14161A, 0xFF2A2E36, 0xFF08090C),
    EMERALD_ALLOY("Emerald Alloy", 0xFF1B3530, 0xFF38645B, 0xFF0C1A17)
}
enum class GlassEffect(val label: String, val tag: String) {
    LIQUID_CLEAR("Liquid Water", "Curved caustic"),
    SMOKED_MIRROR("Obsidian Mirror", "Diagonal split"),
    FROSTED_BLOOM("Etched Frost", "Milky grain"),
    SATIN_SILK("Satin Waves", "Silk ribbons"),
    NEUMORPHIC("Soft Clay", "Raised pillow"),
    BEVEL_3D("Chiseled 3D", "4-plane prism"),
    GLOW_AURA("Neon Tube", "Double halo"),
    GRADIENT_PRISM("Holo Foil", "Iridescent")
}
enum class NamePillStyle(val label: String) { PILL("Glass Pill"), TINTED("Color Tint"), BORDERED("Bordered"), MINIMAL("Minimal") }
enum class IconPackStyle(val label: String) { REALISTIC_3D("Realistic 3D"), FROST_TILE("Frost Tile"), FLAT("Flat") }
enum class FontChoice(val label: String) { SANS("Modern"), MONO("Tech Mono"), SERIF("Editorial") }
enum class NavBarStyle(val label: String) { FLOATING_PILL("Liquid Pill"), DOCKED("Docked Bar"), COMPACT("Compact") }
enum class RowDensity(val label: String, val vPadDp: Float) {
    COMPACT("Compact", 6f), BALANCED("Balanced", 9.5f), COZY("Cozy", 13.5f)
}
enum class FolderTint(val label: String, val top: Color?, val bottom: Color?, val tab: Color?) {
    AMBER("Gold", Color(0xFFFFD166), Color(0xFFE8931A), Color(0xFFCF7A0F)),
    OCEAN("Ocean", Color(0xFF60C4FF), Color(0xFF1E7BE0), Color(0xFF155FB8)),
    EMERALD("Emerald", Color(0xFF4EF2A6), Color(0xFF0EA366), Color(0xFF097F50)),
    CRIMSON("Crimson", Color(0xFFFF8AA0), Color(0xFFDC2F55), Color(0xFFB11F40)),
    VIOLET("Iris", Color(0xFF9FB8FF), Color(0xFF4C6FFF), Color(0xFF334FC2)),
    STEEL("Steel", Color(0xFF94A3B8), Color(0xFF475569), Color(0xFF334155)),
    ACCENT("Accent", null, null, null)
}

// Bottom Navigation: Clean 3-tab Liquid Glass capsule (Trash moved to top bar + More menu!)
enum class MainNavTab(val label: String) {
    FILES("Files"), STORAGE("Storage"), MEDIA("Media")
}

enum class MediaSection(val label: String) {
    AUDIO("Audio"), VIDEOS("Videos"), DOCS("Docs")
}

// Exact dedicated categories (fixes Storage -> Videos showing generic "Media"!)
enum class FileCategory(val label: String) {
    ALL("All"), VIDEOS("Videos"), PHOTOS("Photos"), AUDIO("Audio"), ARCHIVES("Archives"), APK("APKs"), DOCS("Docs"), SAVED("Saved")
}

enum class SortField(val label: String) {
    NAME("Name"), SIZE("Size"), DATE("Date"), TYPE("Type")
}

enum class ExtractMode(val label: String) {
    SEPARATE_FOLDERS("Separate Folder Each"),
    SINGLE_FOLDER("All Into One Folder"),
    CURRENT_DIR("Extract Right Here")
}

enum class StorageCategoryType(val label: String) {
    ALL_LARGEST("All Largest Files"),
    VIDEOS("Videos"),
    PHOTOS("Photos"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
    APKS("APKs"),
    DOCS("Documents"),
    OTHER("Other Files")
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val accentHex: Long = 0xFF00E5FF,
    val glassStyle: GlassStyle = GlassStyle.FROSTED,
    val metalFinish: MetalFinish = MetalFinish.TITANIUM,
    val glassEffect: GlassEffect = GlassEffect.LIQUID_CLEAR,
    val glassTintHex: Long = 0x00000000L, // 0 = Auto Neutral
    val solidColorHex: Long = 0xFF0E1320,
    val nameStyle: NamePillStyle = NamePillStyle.PILL,
    val namePillAlpha: Float = 0.14f,
    val namePillRadiusDp: Float = 9f,
    val glassAlpha: Float = 0.24f,
    val borderGlowAlpha: Float = 0.26f,
    val cardShadow: Boolean = true,
    val frostGrain: Boolean = false,
    val edgeFlares: Boolean = true,
    val innerShadow: Boolean = false,
    val shimmerSweep: Boolean = true,
    val pressBounce: Boolean = true,
    val animIntensity: Int = 2, // 0=Calm, 1=Smooth, 2=Liquid Max
    val wallpaperId: String = "default_photo",
    val customWallpaperPath: String? = null,
    val wpBlurDp: Float = 4f,
    val wpDim: Float = 0.28f,
    val ambientMotion: Boolean = true,
    val motionSpeed: Float = 1.0f,
    val iconPack: IconPackStyle = IconPackStyle.REALISTIC_3D,
    val iconSizeDp: Float = 44f,
    val folderTint: FolderTint = FolderTint.AMBER,
    val cornerRadiusDp: Float = 22f,
    val fontChoice: FontChoice = FontChoice.SANS,
    val fontScale: Float = 1.0f,
    val rowDensity: RowDensity = RowDensity.BALANCED,
    val itemGapDp: Float = 6f,
    val gridColumns: Int = 0, // 0=Auto, 2, 3, 4
    val showStorageCard: Boolean = false,
    val compactTopBar: Boolean = false,
    val defaultStartTab: MainNavTab = MainNavTab.FILES,
    val navBarStyle: NavBarStyle = NavBarStyle.FLOATING_PILL,
    val highRefresh120Hz: Boolean = true,
    val showThumbnails: Boolean = true,
    val showHidden: Boolean = false,
    val showPermissions: Boolean = false,
    val rootEnabled: Boolean = false,
    val aiEnabled: Boolean = true,
    val onlineAiEnabled: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val defaultArchiveFormat: String = "zip",
    val gridView: Boolean = false,
    val sortField: SortField = SortField.NAME,
    val sortAscending: Boolean = true,
    val foldersFirst: Boolean = true,
    val sortCategories: Boolean = true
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

data class AudioTrackItem(
    val file: File,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long
)

data class VideoLibraryItem(
    val file: File,
    val path: String,
    val title: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAddedSec: Long
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val trackPaths: List<String>
)

data class UpdateInfo(
    val latestTag: String,
    val latestVersionName: String,
    val title: String,
    val notes: String,
    val apkDownloadUrl: String,
    val releasePageUrl: String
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
    val videosCount: Int,
    val archivesBytes: Long,
    val archivesCount: Int,
    val apksBytes: Long,
    val apksCount: Int,
    val imagesBytes: Long,
    val imagesCount: Int,
    val audioBytes: Long,
    val audioCount: Int,
    val docsBytes: Long,
    val docsCount: Int,
    val otherBytes: Long,
    val otherCount: Int,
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
    val actionType: String? = null,
    val matchedFiles: List<File> = emptyList()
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
