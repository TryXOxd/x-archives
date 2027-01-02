package dev.xarchives.manager.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("xarchives_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        if (!prefs.getBoolean("v42_default_wp_applied", false)) {
            val curWp = prefs.getString("wallpaperId", null)
            val ed = prefs.edit().putBoolean("v42_default_wp_applied", true)
            if (curWp == null || curWp != "custom") {
                ed.putString("wallpaperId", "default_photo")
                ed.putFloat("wpBlurDp", 4f)
                ed.putFloat("wpDim", 0.28f)
            }
            ed.apply()
        }
        // One-time pure optics upgrade so sharp wallpaper reveals Clear / Frosted / Blur contrast
        if (!prefs.getBoolean("v53_pure_optics_applied", false)) {
            prefs.edit()
                .putBoolean("v53_pure_optics_applied", true)
                .putFloat("wpBlurDp", 0f)
                .putFloat("wpDim", 0.10f)
                .putBoolean("shimmerSweep", false)
                .apply()
        }

        val rawStyle = prefs.getString("glassStyle", "GLASS") ?: "GLASS"
        val rawEffect = prefs.getString("glassEffect", "FROSTED_CONCEPT") ?: "FROSTED_CONCEPT"
        val rawMetal = prefs.getString("metalFinish", null)
        val rawPlastic = prefs.getString("plasticFinish", null)

        val (safeStyle, migratedEffect) = migrateSurface(rawStyle, rawEffect)
        val safePlastic = migratePlastic(rawPlastic, rawMetal)
        val rawTab = prefs.getString("defaultStartTab", "FILES") ?: "FILES"
        val safeTab = runCatching { MainNavTab.valueOf(rawTab) }.getOrDefault(MainNavTab.FILES)

        return AppSettings(
            themeMode = runCatching { AppThemeMode.valueOf(prefs.getString("themeMode", "DARK")!!) }.getOrDefault(AppThemeMode.DARK),
            accentHex = prefs.getLong("accentHex", 0xFF00E5FF),
            glassStyle = safeStyle,
            plasticFinish = safePlastic,
            glassEffect = migratedEffect,
            glassTintHex = prefs.getLong("glassTintHex", 0x00000000L),
            solidColorHex = prefs.getLong("solidColorHex", 0xFF101522),
            nameStyle = runCatching { NamePillStyle.valueOf(prefs.getString("nameStyle", "PILL")!!) }.getOrDefault(NamePillStyle.PILL),
            namePillAlpha = prefs.getFloat("namePillAlpha", 0.14f),
            namePillRadiusDp = prefs.getFloat("namePillRadiusDp", 10f),
            glassAlpha = prefs.getFloat("glassAlpha", 0.20f),
            borderGlowAlpha = prefs.getFloat("borderGlowAlpha", 0.34f),
            cardShadow = prefs.getBoolean("cardShadow", true),
            frostGrain = prefs.getBoolean("frostGrain", false),
            edgeFlares = prefs.getBoolean("edgeFlares", true),
            innerShadow = prefs.getBoolean("innerShadow", false),
            shimmerSweep = prefs.getBoolean("shimmerSweep", false),
            pressBounce = prefs.getBoolean("pressBounce", true),
            animIntensity = prefs.getInt("animIntensity", 2).coerceIn(0, 2),
            wallpaperId = prefs.getString("wallpaperId", "default_photo") ?: "default_photo",
            customWallpaperPath = prefs.getString("customWallpaperPath", null),
            wpBlurDp = prefs.getFloat("wpBlurDp", 0f),
            wpDim = prefs.getFloat("wpDim", 0.10f),
            ambientMotion = prefs.getBoolean("ambientMotion", true),
            motionSpeed = prefs.getFloat("motionSpeed", 1.0f),
            iconPack = runCatching { IconPackStyle.valueOf(prefs.getString("iconPack", "REALISTIC_3D")!!) }.getOrDefault(IconPackStyle.REALISTIC_3D),
            iconSizeDp = prefs.getFloat("iconSizeDp", 44f),
            folderTint = runCatching { FolderTint.valueOf(prefs.getString("folderTint", "AMBER")!!) }.getOrDefault(FolderTint.AMBER),
            cornerRadiusDp = prefs.getFloat("cornerRadiusDp", 24f),
            fontChoice = runCatching { FontChoice.valueOf(prefs.getString("fontChoice", "SANS")!!) }.getOrDefault(FontChoice.SANS),
            fontScale = prefs.getFloat("fontScale", 1.0f),
            rowDensity = runCatching { RowDensity.valueOf(prefs.getString("rowDensity", "BALANCED")!!) }.getOrDefault(RowDensity.BALANCED),
            itemGapDp = prefs.getFloat("itemGapDp", 6f),
            gridColumns = prefs.getInt("gridColumns", 0),
            showStorageCard = false,
            compactTopBar = prefs.getBoolean("compactTopBar", false),
            defaultStartTab = safeTab,
            navBarStyle = runCatching { NavBarStyle.valueOf(prefs.getString("navBarStyle", "FLOATING_PILL")!!) }.getOrDefault(NavBarStyle.FLOATING_PILL),
            highRefresh120Hz = prefs.getBoolean("highRefresh120Hz", true),
            showThumbnails = prefs.getBoolean("showThumbnails", true),
            showHidden = prefs.getBoolean("showHidden", false),
            showPermissions = prefs.getBoolean("showPermissions", false),
            rootEnabled = prefs.getBoolean("rootEnabled", false),
            aiEnabled = prefs.getBoolean("aiEnabled", true),
            onlineAiEnabled = prefs.getBoolean("onlineAiEnabled", false),
            autoCheckUpdates = prefs.getBoolean("autoCheckUpdates", true),
            defaultArchiveFormat = prefs.getString("defaultArchiveFormat", "zip") ?: "zip",
            gridView = prefs.getBoolean("gridView", false),
            sortField = runCatching { SortField.valueOf(prefs.getString("sortField", "NAME")!!) }.getOrDefault(SortField.NAME),
            sortAscending = prefs.getBoolean("sortAscending", true),
            foldersFirst = prefs.getBoolean("foldersFirst", true),
            sortCategories = prefs.getBoolean("sortCategories", true)
        )
    }

    private fun migrateSurface(rawStyle: String, rawEffect: String): Pair<GlassStyle, GlassEffect> {
        val style = when (rawStyle) {
            "METAL" -> GlassStyle.PLASTIC
            "ULTRA", "FROSTED" -> GlassStyle.GLASS
            else -> runCatching { GlassStyle.valueOf(rawStyle) }.getOrDefault(GlassStyle.GLASS)
        }
        val eff = when (rawEffect) {
            "LIQUID_CLEAR", "CLEAR" -> GlassEffect.CLEAR_IOS
            "FROSTED_BLOOM", "SATIN", "SATIN_SILK" -> GlassEffect.FROSTED_CONCEPT
            "NEUMORPHIC", "SMOKED_MIRROR", "MIRROR" -> GlassEffect.BLUR_ONEUI
            "GLOW_AURA", "NEBULA", "GRADIENT_PRISM", "PRISM", "BEVEL_3D" -> GlassEffect.TINTED_AIR
            else -> runCatching { GlassEffect.valueOf(rawEffect) }.getOrDefault(
                if (rawStyle == "ULTRA") GlassEffect.CLEAR_IOS else GlassEffect.FROSTED_CONCEPT
            )
        }
        return style to eff
    }

    private fun migratePlastic(rawPlastic: String?, rawMetal: String?): PlasticFinish {
        if (!rawPlastic.isNullOrBlank()) {
            return runCatching { PlasticFinish.valueOf(rawPlastic) }.getOrDefault(PlasticFinish.PEARL)
        }
        return when (rawMetal) {
            "GRAPHITE", "MATTE_BLACK" -> PlasticFinish.CHARCOAL
            "TITANIUM", "GUNMETAL", "NAVY_STEEL", "EMERALD_ALLOY" -> PlasticFinish.SLATE
            "ROSE_BRONZE" -> PlasticFinish.BLUSH
            "SILVER" -> PlasticFinish.PEBBLE
            else -> PlasticFinish.PEARL
        }
    }

    fun save(s: AppSettings) {
        prefs.edit()
            .putString("themeMode", s.themeMode.name)
            .putLong("accentHex", s.accentHex)
            .putString("glassStyle", s.glassStyle.name)
            .putString("plasticFinish", s.plasticFinish.name)
            .putString("glassEffect", s.glassEffect.name)
            .putLong("glassTintHex", s.glassTintHex)
            .putLong("solidColorHex", s.solidColorHex)
            .putString("nameStyle", s.nameStyle.name)
            .putFloat("namePillAlpha", s.namePillAlpha)
            .putFloat("namePillRadiusDp", s.namePillRadiusDp)
            .putFloat("glassAlpha", s.glassAlpha)
            .putFloat("borderGlowAlpha", s.borderGlowAlpha)
            .putBoolean("cardShadow", s.cardShadow)
            .putBoolean("frostGrain", s.frostGrain)
            .putBoolean("edgeFlares", s.edgeFlares)
            .putBoolean("innerShadow", s.innerShadow)
            .putBoolean("shimmerSweep", s.shimmerSweep)
            .putBoolean("pressBounce", s.pressBounce)
            .putInt("animIntensity", s.animIntensity)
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
            .putFloat("itemGapDp", s.itemGapDp)
            .putInt("gridColumns", s.gridColumns)
            .putBoolean("showStorageCard", false)
            .putBoolean("compactTopBar", s.compactTopBar)
            .putString("defaultStartTab", s.defaultStartTab.name)
            .putString("navBarStyle", s.navBarStyle.name)
            .putBoolean("highRefresh120Hz", s.highRefresh120Hz)
            .putBoolean("showThumbnails", s.showThumbnails)
            .putBoolean("showHidden", s.showHidden)
            .putBoolean("showPermissions", s.showPermissions)
            .putBoolean("rootEnabled", s.rootEnabled)
            .putBoolean("aiEnabled", s.aiEnabled)
            .putBoolean("onlineAiEnabled", s.onlineAiEnabled)
            .putBoolean("autoCheckUpdates", s.autoCheckUpdates)
            .putString("defaultArchiveFormat", s.defaultArchiveFormat)
            .putBoolean("gridView", s.gridView)
            .putString("sortField", s.sortField.name)
            .putBoolean("sortAscending", s.sortAscending)
            .putBoolean("foldersFirst", s.foldersFirst)
            .putBoolean("sortCategories", s.sortCategories)
            .apply()
    }

    /** Export only visual customization settings (no paths/root/API keys) for safe sharing! */
    fun exportThemeJson(s: AppSettings): String {
        return JSONObject().apply {
            put("format", "x-archives-theme")
            put("version", 5)
            put("themeMode", s.themeMode.name)
            put("accentHex", s.accentHex)
            put("glassStyle", s.glassStyle.name)
            put("plasticFinish", s.plasticFinish.name)
            put("glassEffect", s.glassEffect.name)
            put("glassTintHex", s.glassTintHex)
            put("solidColorHex", s.solidColorHex)
            put("nameStyle", s.nameStyle.name)
            put("namePillAlpha", s.namePillAlpha.toDouble())
            put("namePillRadiusDp", s.namePillRadiusDp.toDouble())
            put("glassAlpha", s.glassAlpha.toDouble())
            put("borderGlowAlpha", s.borderGlowAlpha.toDouble())
            put("cardShadow", s.cardShadow)
            put("frostGrain", s.frostGrain)
            put("edgeFlares", s.edgeFlares)
            put("innerShadow", s.innerShadow)
            put("shimmerSweep", s.shimmerSweep)
            put("pressBounce", s.pressBounce)
            put("animIntensity", s.animIntensity)
            put("wallpaperId", if (s.wallpaperId == "custom") "default_photo" else s.wallpaperId)
            put("wpBlurDp", s.wpBlurDp.toDouble())
            put("wpDim", s.wpDim.toDouble())
            put("ambientMotion", s.ambientMotion)
            put("motionSpeed", s.motionSpeed.toDouble())
            put("iconPack", s.iconPack.name)
            put("iconSizeDp", s.iconSizeDp.toDouble())
            put("folderTint", s.folderTint.name)
            put("cornerRadiusDp", s.cornerRadiusDp.toDouble())
            put("fontChoice", s.fontChoice.name)
            put("fontScale", s.fontScale.toDouble())
            put("rowDensity", s.rowDensity.name)
            put("itemGapDp", s.itemGapDp.toDouble())
            put("gridColumns", s.gridColumns)
            put("compactTopBar", s.compactTopBar)
            put("defaultStartTab", s.defaultStartTab.name)
            put("navBarStyle", s.navBarStyle.name)
        }.toString(2)
    }

    fun exportThemeShareCode(s: AppSettings): String {
        val compact = exportThemeJson(s).toByteArray(Charsets.UTF_8)
        return "XARCH:" + Base64.encodeToString(compact, Base64.NO_WRAP)
    }

    fun importTheme(rawInput: String, current: AppSettings): Result<AppSettings> = runCatching {
        val trimmed = rawInput.trim()
        val jsonStr = if (trimmed.startsWith("XARCH:")) {
            String(Base64.decode(trimmed.removePrefix("XARCH:").trim(), Base64.DEFAULT), Charsets.UTF_8)
        } else trimmed
        val o = JSONObject(jsonStr)
        if (o.has("format") && o.optString("format") != "x-archives-theme") {
            error("Not an X-ARCHIVES theme file")
        }
        val safeWp = o.optString("wallpaperId", current.wallpaperId).let { if (it == "custom") current.wallpaperId else it }
        val (style, eff) = migrateSurface(
            o.optString("glassStyle", current.glassStyle.name),
            o.optString("glassEffect", current.glassEffect.name)
        )
        val plastic = migratePlastic(
            o.optString("plasticFinish", "").takeIf { it.isNotEmpty() },
            o.optString("metalFinish", "").takeIf { it.isNotEmpty() }
        )
        current.copy(
            themeMode = runCatching { AppThemeMode.valueOf(o.optString("themeMode", current.themeMode.name)) }.getOrDefault(current.themeMode),
            accentHex = o.optLong("accentHex", current.accentHex),
            glassStyle = style,
            plasticFinish = plastic,
            glassEffect = eff,
            glassTintHex = o.optLong("glassTintHex", current.glassTintHex),
            solidColorHex = o.optLong("solidColorHex", current.solidColorHex),
            nameStyle = runCatching { NamePillStyle.valueOf(o.optString("nameStyle", current.nameStyle.name)) }.getOrDefault(current.nameStyle),
            namePillAlpha = o.optDouble("namePillAlpha", current.namePillAlpha.toDouble()).toFloat().coerceIn(0.04f, 0.45f),
            namePillRadiusDp = o.optDouble("namePillRadiusDp", current.namePillRadiusDp.toDouble()).toFloat().coerceIn(4f, 18f),
            glassAlpha = o.optDouble("glassAlpha", current.glassAlpha.toDouble()).toFloat().coerceIn(0.06f, 0.78f),
            borderGlowAlpha = o.optDouble("borderGlowAlpha", current.borderGlowAlpha.toDouble()).toFloat().coerceIn(0.05f, 0.65f),
            cardShadow = o.optBoolean("cardShadow", current.cardShadow),
            frostGrain = o.optBoolean("frostGrain", current.frostGrain),
            edgeFlares = o.optBoolean("edgeFlares", current.edgeFlares),
            innerShadow = o.optBoolean("innerShadow", current.innerShadow),
            shimmerSweep = o.optBoolean("shimmerSweep", current.shimmerSweep),
            pressBounce = o.optBoolean("pressBounce", current.pressBounce),
            animIntensity = o.optInt("animIntensity", current.animIntensity).coerceIn(0, 2),
            wallpaperId = safeWp,
            wpBlurDp = o.optDouble("wpBlurDp", current.wpBlurDp.toDouble()).toFloat().coerceIn(0f, 30f),
            wpDim = o.optDouble("wpDim", current.wpDim.toDouble()).toFloat().coerceIn(0f, 0.80f),
            ambientMotion = o.optBoolean("ambientMotion", current.ambientMotion),
            motionSpeed = o.optDouble("motionSpeed", current.motionSpeed.toDouble()).toFloat().coerceIn(0.3f, 2.2f),
            iconPack = runCatching { IconPackStyle.valueOf(o.optString("iconPack", current.iconPack.name)) }.getOrDefault(current.iconPack),
            iconSizeDp = o.optDouble("iconSizeDp", current.iconSizeDp.toDouble()).toFloat().coerceIn(36f, 56f),
            folderTint = runCatching { FolderTint.valueOf(o.optString("folderTint", current.folderTint.name)) }.getOrDefault(current.folderTint),
            cornerRadiusDp = o.optDouble("cornerRadiusDp", current.cornerRadiusDp.toDouble()).toFloat().coerceIn(8f, 32f),
            fontChoice = runCatching { FontChoice.valueOf(o.optString("fontChoice", current.fontChoice.name)) }.getOrDefault(current.fontChoice),
            fontScale = o.optDouble("fontScale", current.fontScale.toDouble()).toFloat().coerceIn(0.85f, 1.20f),
            rowDensity = runCatching { RowDensity.valueOf(o.optString("rowDensity", current.rowDensity.name)) }.getOrDefault(current.rowDensity),
            itemGapDp = o.optDouble("itemGapDp", current.itemGapDp.toDouble()).toFloat().coerceIn(2f, 14f),
            gridColumns = o.optInt("gridColumns", current.gridColumns).coerceIn(0, 4),
            compactTopBar = o.optBoolean("compactTopBar", current.compactTopBar),
            defaultStartTab = runCatching { MainNavTab.valueOf(o.optString("defaultStartTab", current.defaultStartTab.name)) }.getOrDefault(current.defaultStartTab),
            navBarStyle = runCatching { NavBarStyle.valueOf(o.optString("navBarStyle", current.navBarStyle.name)) }.getOrDefault(current.navBarStyle)
        )
    }

    fun getGeminiApiKey(): String = prefs.getString("gemini_api_key", "") ?: ""
    fun setGeminiApiKey(key: String) { prefs.edit().putString("gemini_api_key", key.trim()).apply() }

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
