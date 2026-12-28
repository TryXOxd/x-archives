package dev.xarchives.manager.data

import android.content.Context
import android.content.SharedPreferences

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xarchives_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        themeMode = runCatching { AppThemeMode.valueOf(prefs.getString("themeMode", "DARK")!!) }.getOrDefault(AppThemeMode.DARK),
        accentHex = prefs.getLong("accentHex", 0xFF00E5FF),
        glassStyle = runCatching { GlassStyle.valueOf(prefs.getString("glassStyle", "FROSTED")!!) }.getOrDefault(GlassStyle.FROSTED),
        nameStyle = runCatching { NamePillStyle.valueOf(prefs.getString("nameStyle", "PILL")!!) }.getOrDefault(NamePillStyle.PILL),
        wallpaperId = prefs.getString("wallpaperId", "aurora") ?: "aurora",
        customWallpaperPath = prefs.getString("customWallpaperPath", null),
        wpBlurDp = prefs.getFloat("wpBlurDp", 14f),
        wpDim = prefs.getFloat("wpDim", 0.34f),
        glassAlpha = prefs.getFloat("glassAlpha", 0.28f),
        iconPack = runCatching { IconPackStyle.valueOf(prefs.getString("iconPack", "REALISTIC_3D")!!) }.getOrDefault(IconPackStyle.REALISTIC_3D),
        folderTint = runCatching { FolderTint.valueOf(prefs.getString("folderTint", "AMBER")!!) }.getOrDefault(FolderTint.AMBER),
        cornerRadiusDp = prefs.getFloat("cornerRadiusDp", 20f),
        ambientMotion = prefs.getBoolean("ambientMotion", true),
        highRefresh120Hz = prefs.getBoolean("highRefresh120Hz", true),
        showThumbnails = prefs.getBoolean("showThumbnails", true),
        showHidden = prefs.getBoolean("showHidden", false),
        showPermissions = prefs.getBoolean("showPermissions", false),
        rootEnabled = prefs.getBoolean("rootEnabled", false),
        aiEnabled = prefs.getBoolean("aiEnabled", true),
        defaultArchiveFormat = prefs.getString("defaultArchiveFormat", "zip") ?: "zip",
        gridView = prefs.getBoolean("gridView", false),
        sortField = runCatching { SortField.valueOf(prefs.getString("sortField", "NAME")!!) }.getOrDefault(SortField.NAME)
    )

    fun save(s: AppSettings) {
        prefs.edit()
            .putString("themeMode", s.themeMode.name)
            .putLong("accentHex", s.accentHex)
            .putString("glassStyle", s.glassStyle.name)
            .putString("nameStyle", s.nameStyle.name)
            .putString("wallpaperId", s.wallpaperId)
            .putString("customWallpaperPath", s.customWallpaperPath)
            .putFloat("wpBlurDp", s.wpBlurDp)
            .putFloat("wpDim", s.wpDim)
            .putFloat("glassAlpha", s.glassAlpha)
            .putString("iconPack", s.iconPack.name)
            .putString("folderTint", s.folderTint.name)
            .putFloat("cornerRadiusDp", s.cornerRadiusDp)
            .putBoolean("ambientMotion", s.ambientMotion)
            .putBoolean("highRefresh120Hz", s.highRefresh120Hz)
            .putBoolean("showThumbnails", s.showThumbnails)
            .putBoolean("showHidden", s.showHidden)
            .putBoolean("showPermissions", s.showPermissions)
            .putBoolean("rootEnabled", s.rootEnabled)
            .putBoolean("aiEnabled", s.aiEnabled)
            .putString("defaultArchiveFormat", s.defaultArchiveFormat)
            .putBoolean("gridView", s.gridView)
            .putString("sortField", s.sortField.name)
            .apply()
    }

    fun getFavorites(): Set<String> = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
    fun setFavorites(set: Set<String>) { prefs.edit().putStringSet("favorites", set).apply() }

    fun getTags(): Map<String, Long> {
        val raw = prefs.getString("tags_map", "") ?: ""
        if (raw.isBlank()) return emptyMap()
        return raw.split("\n").mapNotNull { line ->
            val p = line.split("\t")
            if (p.size == 2) p[1].toLongOrNull()?.let { p[0] to it } else null
        }.toMap()
    }
    fun setTags(map: Map<String, Long>) {
        val raw = map.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        prefs.edit().putString("tags_map", raw).apply()
    }

    fun getTrashJson(): String = prefs.getString("trash_meta", "[]") ?: "[]"
    fun setTrashJson(json: String) { prefs.edit().putString("trash_meta", json).apply() }
}
