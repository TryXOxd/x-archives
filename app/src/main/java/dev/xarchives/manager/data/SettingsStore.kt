package dev.xarchives.manager.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xarchives_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        themeMode = runCatching { AppThemeMode.valueOf(prefs.getString("themeMode", "DARK")!!) }.getOrDefault(AppThemeMode.DARK),
        accentHex = prefs.getLong("accentHex", 0xFF00E5FF),
        glassStyle = runCatching { GlassStyle.valueOf(prefs.getString("glassStyle", "FROSTED")!!) }.getOrDefault(GlassStyle.FROSTED),
        nameStyle = runCatching { NamePillStyle.valueOf(prefs.getString("nameStyle", "PILL")!!) }.getOrDefault(NamePillStyle.PILL),
        namePillAlpha = prefs.getFloat("namePillAlpha", 0.14f),
        namePillRadiusDp = prefs.getFloat("namePillRadiusDp", 9f),
        glassAlpha = prefs.getFloat("glassAlpha", 0.28f),
        borderGlowAlpha = prefs.getFloat("borderGlowAlpha", 0.22f),
        cardShadow = prefs.getBoolean("cardShadow", true),
        wallpaperId = prefs.getString("wallpaperId", "aurora") ?: "aurora",
        customWallpaperPath = prefs.getString("customWallpaperPath", null),
        wpBlurDp = prefs.getFloat("wpBlurDp", 14f),
        wpDim = prefs.getFloat("wpDim", 0.34f),
        ambientMotion = prefs.getBoolean("ambientMotion", true),
        motionSpeed = prefs.getFloat("motionSpeed", 1.0f),
        iconPack = runCatching { IconPackStyle.valueOf(prefs.getString("iconPack", "REALISTIC_3D")!!) }.getOrDefault(IconPackStyle.REALISTIC_3D),
        iconSizeDp = prefs.getFloat("iconSizeDp", 44f),
        folderTint = runCatching { FolderTint.valueOf(prefs.getString("folderTint", "AMBER")!!) }.getOrDefault(FolderTint.AMBER),
        cornerRadiusDp = prefs.getFloat("cornerRadiusDp", 20f),
        fontChoice = runCatching { FontChoice.valueOf(prefs.getString("fontChoice", "SANS")!!) }.getOrDefault(FontChoice.SANS),
        fontScale = prefs.getFloat("fontScale", 1.0f),
        rowDensity = runCatching { RowDensity.valueOf(prefs.getString("rowDensity", "BALANCED")!!) }.getOrDefault(RowDensity.BALANCED),
        navBarStyle = runCatching { NavBarStyle.valueOf(prefs.getString("navBarStyle", "FLOATING_PILL")!!) }.getOrDefault(NavBarStyle.FLOATING_PILL),
        highRefresh120Hz = prefs.getBoolean("highRefresh120Hz", true),
        showThumbnails = prefs.getBoolean("showThumbnails", true),
        showHidden = prefs.getBoolean("showHidden", false),
        showPermissions = prefs.getBoolean("showPermissions", false),
        rootEnabled = prefs.getBoolean("rootEnabled", false),
        aiEnabled = prefs.getBoolean("aiEnabled", true),
        autoCheckUpdates = prefs.getBoolean("autoCheckUpdates", true),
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
            .putFloat("namePillAlpha", s.namePillAlpha)
            .putFloat("namePillRadiusDp", s.namePillRadiusDp)
            .putFloat("glassAlpha", s.glassAlpha)
            .putFloat("borderGlowAlpha", s.borderGlowAlpha)
            .putBoolean("cardShadow", s.cardShadow)
            .putString("wallpaperId", s.wallpaperId)
            .putString("customWallpaperPath", s.customWallpaperPath)
            .putFloat("wpBlurDp", s.wpBlurDp)
            .putFloat("wpDim", s.wpDim)
            .putBoolean("ambientMotion", s.ambientMotion)
            .putFloat("motionSpeed", s.motionSpeed)
            .putString("iconPack", s.iconPack.name)
            .putFloat("iconSizeDp", s.iconSizeDp)
            .putString("folderTint", s.folderTint.name)
            .putFloat("cornerRadiusDp", s.cornerRadiusDp)
            .putString("fontChoice", s.fontChoice.name)
            .putFloat("fontScale", s.fontScale)
            .putString("rowDensity", s.rowDensity.name)
            .putString("navBarStyle", s.navBarStyle.name)
            .putBoolean("highRefresh120Hz", s.highRefresh120Hz)
            .putBoolean("showThumbnails", s.showThumbnails)
            .putBoolean("showHidden", s.showHidden)
            .putBoolean("showPermissions", s.showPermissions)
            .putBoolean("rootEnabled", s.rootEnabled)
            .putBoolean("aiEnabled", s.aiEnabled)
            .putBoolean("autoCheckUpdates", s.autoCheckUpdates)
            .putString("defaultArchiveFormat", s.defaultArchiveFormat)
            .putBoolean("gridView", s.gridView)
            .putString("sortField", s.sortField.name)
            .apply()
    }

    fun getFavorites(): Set<String> = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
    fun setFavorites(set: Set<String>) { prefs.edit().putStringSet("favorites", set).apply() }

    fun getLikedSongs(): Set<String> = prefs.getStringSet("liked_songs", emptySet())?.toSet() ?: emptySet()
    fun setLikedSongs(set: Set<String>) { prefs.edit().putStringSet("liked_songs", set).apply() }

    fun getPlaylists(): List<UserPlaylist> {
        val raw = prefs.getString("user_playlists_json", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val out = mutableListOf<UserPlaylist>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val tracksArr = o.optJSONArray("tracks") ?: JSONArray()
            val tracks = mutableListOf<String>()
            for (j in 0 until tracksArr.length()) tracks.add(tracksArr.getString(j))
            out.add(UserPlaylist(o.getString("id"), o.getString("name"), tracks))
        }
        return out
    }

    fun savePlaylists(list: List<UserPlaylist>) {
        val arr = JSONArray()
        list.forEach { pl ->
            arr.put(JSONObject().apply {
                put("id", pl.id)
                put("name", pl.name)
                put("tracks", JSONArray().apply { pl.trackPaths.forEach { put(it) } })
            })
        }
        prefs.edit().putString("user_playlists_json", arr.toString()).apply()
    }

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

    fun getDismissedUpdateTag(): String = prefs.getString("dismissed_update_tag", "") ?: ""
    fun setDismissedUpdateTag(tag: String) { prefs.edit().putString("dismissed_update_tag", tag).apply() }
}
