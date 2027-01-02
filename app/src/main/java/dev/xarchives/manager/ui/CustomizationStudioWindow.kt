package dev.xarchives.manager.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import dev.xarchives.manager.R
import dev.xarchives.manager.data.*
import kotlinx.coroutines.launch
import java.io.File

private val STUDIO_ACCENTS = listOf(
    0xFF00E5FF, 0xFF22E58B, 0xFFFFC038, 0xFFFF5C8A,
    0xFF3B82F6, 0xFF8B5CF6, 0xFFA3E635, 0xFFFB923C,
    0xFF14B8A6, 0xFFEC4899, 0xFFEF4444, 0xFFE2E8F0
)

private val STUDIO_GLASS_TINTS = listOf(
    0x00000000L to "Auto",
    0xFF0C2238L to "Ice",
    0xFF1C1030L to "Violet",
    0xFF2C1020L to "Rose",
    0xFF0A2820L to "Mint",
    0xFF2B200AL to "Amber",
    0xFF072B33L to "Cyan",
    0xFF2A0C16L to "Ruby"
)

private val STUDIO_SOLID_COLORS = listOf(
    0xFF101522L to "Slate",
    0xFF050608L to "OLED",
    0xFF0A192FL to "Navy",
    0xFF0C2018L to "Forest",
    0xFF1D1029L to "Plum",
    0xFF221612L to "Mocha",
    0xFFF6F8FCL to "Snow",
    0xFFEBF4FFL to "Sky"
)

private data class StudioSlide(val short: String, val title: String, val desc: String)

private val STUDIO_SLIDES = listOf(
    StudioSlide("Surface", "Surface & Finish", "Switch between Clear, Frosted Glass, Matte Solid, or Solid Brushed Metal."),
    StudioSlide("Texture", "Optical Textures", "Compare real Liquid Water vs Frost, Mirror, Satin Waves, Clay, 3D & more."),
    StudioSlide("Colors", "Presets & Palette", "Pick a curated flagship look or tune exact accent RGB values."),
    StudioSlide("Layout", "Layout & Nav Bar", "Shape bottom navigation, spacing, columns & corner roundness."),
    StudioSlide("Icons", "Icons & Text", "Style folder icons, filename glass pills & typography."),
    StudioSlide("Theme", "Wallpaper & Share", "Set gallery wallpaper, drift motion, or export/import theme codes.")
)

private data class LookPreset(
    val name: String,
    val badge: String,
    val previewStyle: GlassStyle,
    val previewEffect: GlassEffect,
    val previewMetal: MetalFinish,
    val previewAccent: Long,
    val apply: (AppSettings) -> AppSettings
)

private val LOOK_PRESETS = listOf(
    LookPreset("Liquid Ocean", "WATER", GlassStyle.ULTRA, GlassEffect.LIQUID_CLEAR, MetalFinish.TITANIUM, 0xFF00E5FF) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.ULTRA, glassEffect = GlassEffect.LIQUID_CLEAR, accentHex = 0xFF00E5FF, glassAlpha = 0.24f, glassTintHex = 0L, edgeFlares = true, frostGrain = false, cornerRadiusDp = 24f)
    },
    LookPreset("Brushed Titanium", "METAL", GlassStyle.METAL, GlassEffect.BEVEL_3D, MetalFinish.TITANIUM, 0xFF60C4FF) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.METAL, metalFinish = MetalFinish.TITANIUM, accentHex = 0xFF60C4FF, cornerRadiusDp = 16f, nameStyle = NamePillStyle.BORDERED)
    },
    LookPreset("Brushed Silver", "METAL", GlassStyle.METAL, GlassEffect.BEVEL_3D, MetalFinish.SILVER, 0xFF2563EB) {
        it.copy(themeMode = AppThemeMode.LIGHT, glassStyle = GlassStyle.METAL, metalFinish = MetalFinish.SILVER, accentHex = 0xFF2563EB, cornerRadiusDp = 16f, nameStyle = NamePillStyle.MINIMAL)
    },
    LookPreset("Obsidian Mirror", "MIRROR", GlassStyle.FROSTED, GlassEffect.SMOKED_MIRROR, MetalFinish.MATTE_BLACK, 0xFFE2E8F0) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.FROSTED, glassEffect = GlassEffect.SMOKED_MIRROR, accentHex = 0xFFE2E8F0, glassAlpha = 0.34f, edgeFlares = true, cornerRadiusDp = 22f)
    },
    LookPreset("Etched Frost", "GLASS", GlassStyle.FROSTED, GlassEffect.FROSTED_BLOOM, MetalFinish.TITANIUM, 0xFF38BDF8) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.FROSTED, glassEffect = GlassEffect.FROSTED_BLOOM, accentHex = 0xFF38BDF8, glassAlpha = 0.30f, frostGrain = true, cornerRadiusDp = 22f)
    },
    LookPreset("Rose Bronze", "METAL", GlassStyle.METAL, GlassEffect.SATIN_SILK, MetalFinish.ROSE_BRONZE, 0xFFFFB4A2) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.METAL, metalFinish = MetalFinish.ROSE_BRONZE, accentHex = 0xFFFFB4A2, cornerRadiusDp = 18f, folderTint = FolderTint.CRIMSON)
    },
    LookPreset("Cyber Neon", "GLOW", GlassStyle.FROSTED, GlassEffect.GLOW_AURA, MetalFinish.MATTE_BLACK, 0xFF22E58B) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.FROSTED, glassEffect = GlassEffect.GLOW_AURA, accentHex = 0xFF22E58B, borderGlowAlpha = 0.45f, cornerRadiusDp = 20f)
    },
    LookPreset("Holo Aurora", "PRISM", GlassStyle.FROSTED, GlassEffect.GRADIENT_PRISM, MetalFinish.TITANIUM, 0xFFFF5C8A) {
        it.copy(themeMode = AppThemeMode.DARK, glassStyle = GlassStyle.FROSTED, glassEffect = GlassEffect.GRADIENT_PRISM, accentHex = 0xFFFF5C8A, shimmerSweep = true, cornerRadiusDp = 24f)
    }
)

/**
 * Ultra-aesthetic Slide-by-Slide Customization Studio with Pinned Live Preview Stage!
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomizationStudioWindow(
    settings: AppSettings,
    tokens: GlassTokens,
    onUpdate: (AppSettings) -> Unit,
    onPickWallpaper: () -> Unit,
    onReset: () -> Unit,
    onToast: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { STUDIO_SLIDES.size })
    val curSlide = STUDIO_SLIDES[pagerState.currentPage]
    val sampleFolder = remember { FileEntry(File("/"), "Projects", "/Projects", true, 0L, System.currentTimeMillis(), "", 12) }

    Box(modifier = Modifier.fillMaxSize()) {
        WallpaperBackdrop(settings = settings)

        Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // 1. Clean Top Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(tokens.solidBg.copy(alpha = 0.85f))) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Customization Studio", color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp, fontFamily = tokens.fontFamily)
                        Text("Slide ${pagerState.currentPage + 1} / ${STUDIO_SLIDES.size} • ${curSlide.title}", color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp)
                    }
                }
                Text(
                    "Reset",
                    color = tokens.warn, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onReset).padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // 2. PINNED LIVE INTERACTIVE PREVIEW STAGE (Updates instantaneously!)
            val activeDesc = if (settings.glassStyle == GlassStyle.METAL) {
                "Metal • ${settings.metalFinish.label}"
            } else if (settings.glassStyle == GlassStyle.SOLID) {
                "Solid Matte • No Glass"
            } else {
                "${settings.glassStyle.label} • ${settings.glassEffect.label}"
            }
            GlassCard(
                tokens = tokens,
                popup = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RealisticFileIcon(sampleFolder, settings.iconPack, settings.folderTint, tokens.accent, settings.iconSizeDp.coerceIn(36f, 50f).dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            NameGlassPill(tokens, settings.nameStyle) {
                                Text("X-ARCHIVES.7z", color = tokens.textMain, fontWeight = FontWeight.Bold, fontFamily = tokens.fontFamily, fontSize = (13f * tokens.fontScale).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(activeDesc, color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }
                        AccentPillButton(tokens = tokens, onClick = {}) {
                            Text("LIVE", color = tokens.onAccent, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(curSlide.desc, color = tokens.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("  120 Hz", color = tokens.ok, fontFamily = FontFamily.Monospace, fontSize = 9.sp, fontWeight = FontWeight.Black)
                    }
                }
            }

            // 3. Slide Jump Pill Tabs
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                itemsIndexed(STUDIO_SLIDES) { idx, slide ->
                    val act = pagerState.currentPage == idx
                    val bg by animateColorAsState(if (act) tokens.accent else Color.Black.copy(alpha = 0.42f), label = "pillBg")
                    Box(
                        modifier = Modifier
                            .liquidPress(tokens.pressBounce, 0.92f)
                            .clip(CircleShape)
                            .background(bg)
                            .border(1.dp, if (act) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.2f), CircleShape)
                            .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("${idx + 1}. ${slide.short}", color = if (act) tokens.onAccent else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 4. Swipeable Slide-by-Slide Content Pager (each slide is clean, focused & uncluttered!)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { pageIdx ->
                GlassCard(
                    tokens = tokens,
                    forceSolid = true,
                    radius = 26.dp,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(STUDIO_SLIDES[pageIdx].title.uppercase(), color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                            Text("Swipe →", color = tokens.textMuted, fontSize = 10.sp)
                        }
                        when (pageIdx) {
                            0 -> SlideSurfaceFinish(settings, tokens, onUpdate)
                            1 -> SlideOpticalTextures(settings, tokens, onUpdate)
                            2 -> SlidePresetsColors(settings, tokens, onUpdate)
                            3 -> SlideLayoutNav(settings, tokens, onUpdate)
                            4 -> SlideIconsTypography(settings, tokens, onUpdate)
                            5 -> SlideWallpaperShare(settings, tokens, onUpdate, onPickWallpaper, onToast)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            // 5. Bottom Slide Controls + Animated Progress Dots
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = { if (pagerState.currentPage > 0) scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } else onBack() }
                ) {
                    Text(if (pagerState.currentPage > 0) "‹ Prev" else "Exit", color = Color.White, fontWeight = FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(STUDIO_SLIDES.size) { idx ->
                        val act = pagerState.currentPage == idx
                        val w by animateDpAsState(if (act) 22.dp else 7.dp, spring(dampingRatio = 0.65f), label = "dotW")
                        Box(
                            Modifier.height(7.dp).width(w).clip(CircleShape)
                                .background(if (act) tokens.accent else Color.White.copy(alpha = 0.35f))
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                        )
                    }
                }

                AccentPillButton(
                    tokens = tokens,
                    onClick = {
                        if (pagerState.currentPage < STUDIO_SLIDES.lastIndex) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        } else {
                            onToast("Look saved!")
                            onBack()
                        }
                    }
                ) {
                    Text(if (pagerState.currentPage < STUDIO_SLIDES.lastIndex) "Next ›" else "Done ✓", color = tokens.onAccent, fontWeight = FontWeight.Black, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SlideSurfaceFinish(settings: AppSettings, tokens: GlassTokens, onUpdate: (AppSettings) -> Unit) {
    val light = settings.themeMode == AppThemeMode.LIGHT
    StudioLbl("BASE THEME (LIGHT / DARK)", tokens)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        listOf(AppThemeMode.DARK to ("Dark" to Icons.Rounded.DarkMode), AppThemeMode.LIGHT to ("Light" to Icons.Rounded.LightMode)).forEach { (mode, p) ->
            val act = settings.themeMode == mode
            Row(
                modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (act) tokens.accent.copy(alpha = 0.22f) else tokens.glassSoft)
                    .border(if (act) 1.5.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(14.dp))
                    .clickable { onUpdate(settings.copy(themeMode = mode)) }
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(p.second, null, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(p.first, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }

    StudioLbl("MATERIAL SURFACE (TAP TO SEE REAL TEXTURE)", tokens)
    val surfaceDesc = listOf(
        Triple(GlassStyle.ULTRA, "Clear", "Ultra see-through lens"),
        Triple(GlassStyle.FROSTED, "Glass", "Classic balanced glass"),
        Triple(GlassStyle.SOLID, "Solid", "Simple matte, zero glare"),
        Triple(GlassStyle.METAL, "Metal", "Brushed titanium/alloy")
    )
    surfaceDesc.chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { (st, lbl, sub) ->
                val act = settings.glassStyle == st
                Column(
                    modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (act) tokens.accent.copy(alpha = 0.14f) else tokens.glassSoft)
                        .border(if (act) 2.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(16.dp))
                        .clickable { onUpdate(settings.copy(glassStyle = st)) }
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SurfacePreviewCanvas(
                        style = st, effect = settings.glassEffect, metal = settings.metalFinish,
                        accent = tokens.accent, isLight = light, radius = 11.dp,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(lbl, color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 12.sp)
                            Text(sub, color = tokens.textMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (act) Icon(Icons.Rounded.CheckCircle, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    // Contextual Finish Picker — clean, zero clutter!
    when (settings.glassStyle) {
        GlassStyle.METAL -> {
            StudioLbl("BRUSHED METAL FINISH (8 ALLOYS)", tokens)
            MetalFinish.entries.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { fin ->
                        val act = settings.metalFinish == fin
                        Row(
                            modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(tokens.glassSoft)
                                .border(if (act) 2.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(12.dp))
                                .clickable { onUpdate(settings.copy(metalFinish = fin)) }
                                .padding(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SurfacePreviewCanvas(
                                style = GlassStyle.METAL, effect = settings.glassEffect, metal = fin,
                                accent = tokens.accent, isLight = fin.isLight, radius = 8.dp,
                                modifier = Modifier.size(34.dp, 26.dp)
                            )
                            Text(fin.label, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        GlassStyle.SOLID -> {
            StudioLbl("SOLID PANEL COLOR", tokens)
            SwatchRow(STUDIO_SOLID_COLORS, settings.solidColorHex, tokens) { onUpdate(settings.copy(solidColorHex = it)) }
        }
        else -> {
            StudioLbl("GLASS TINT COLOR", tokens)
            SwatchRow(STUDIO_GLASS_TINTS, settings.glassTintHex, tokens, isGlassTint = true) { onUpdate(settings.copy(glassTintHex = it)) }
        }
    }
}

@Composable
private fun SlideOpticalTextures(settings: AppSettings, tokens: GlassTokens, onUpdate: (AppSettings) -> Unit) {
    val light = settings.themeMode == AppThemeMode.LIGHT
    if (settings.glassStyle == GlassStyle.METAL || settings.glassStyle == GlassStyle.SOLID) {
        InfoBanner("You're using ${settings.glassStyle.label} mode! Tap any texture below to switch back to Glass and preview it live.", tokens)
    }

    StudioLbl("8 DISTINCT TEXTURES (LIQUID ≠ FROST ≠ MIRROR)", tokens)
    GlassEffect.entries.chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            pair.forEach { eff ->
                val act = settings.glassEffect == eff && settings.glassStyle != GlassStyle.METAL && settings.glassStyle != GlassStyle.SOLID
                Column(
                    modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (act) tokens.accent.copy(alpha = 0.14f) else tokens.glassSoft)
                        .border(if (act) 2.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(15.dp))
                        .clickable {
                            val nextStyle = if (settings.glassStyle == GlassStyle.METAL || settings.glassStyle == GlassStyle.SOLID) GlassStyle.FROSTED else settings.glassStyle
                            onUpdate(settings.copy(glassStyle = nextStyle, glassEffect = eff))
                        }
                        .padding(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Live mini wallpaper + real shader preview!
                    Box(modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp))) {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF6366F1), Color(0xFFEC4899)))
                            )
                        )
                        SurfacePreviewCanvas(
                            style = GlassStyle.FROSTED, effect = eff, metal = settings.metalFinish,
                            accent = tokens.accent, isLight = light, radius = 10.dp,
                            modifier = Modifier.fillMaxSize().padding(3.dp)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(eff.label, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(eff.tag, color = tokens.textMuted, fontSize = 9.sp, maxLines = 1)
                        }
                        if (act) Icon(Icons.Rounded.CheckCircle, null, tint = tokens.accent, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }

    StudioLbl("OPTICAL SLIDERS & EFFECTS", tokens)
    StudioSlider("Glass Opacity", "${(settings.glassAlpha * 100).toInt()}%", settings.glassAlpha, 0.10f..0.78f, tokens) { onUpdate(settings.copy(glassAlpha = it)) }
    StudioSlider("Border Rim Glow", "${(settings.borderGlowAlpha * 100).toInt()}%", settings.borderGlowAlpha, 0.05f..0.60f, tokens) { onUpdate(settings.copy(borderGlowAlpha = it)) }
    StudioToggle("Edge Specular Flares", "Bright pinpoint light reflections", settings.edgeFlares, tokens) { onUpdate(settings.copy(edgeFlares = it)) }
    StudioToggle("Extra Micro-Frost Grain", "Stippled glass texture noise", settings.frostGrain, tokens) { onUpdate(settings.copy(frostGrain = it)) }
    StudioToggle("Inner Shadow Depth", "Sculpted inset card edge", settings.innerShadow, tokens) { onUpdate(settings.copy(innerShadow = it)) }
    StudioToggle("Living Shimmer Sweep", "Soft diagonal gleam across popups", settings.shimmerSweep, tokens) { onUpdate(settings.copy(shimmerSweep = it)) }
    StudioToggle("Liquid Press Bounce", "Spring bounce when tapping cards", settings.pressBounce, tokens) { onUpdate(settings.copy(pressBounce = it)) }
    StudioToggle("Card Elevation Shadow", "Depth shadow underneath panels", settings.cardShadow, tokens) { onUpdate(settings.copy(cardShadow = it)) }
    StudioLbl("ANIMATION INTENSITY", tokens)
    StudioChipRow(listOf(0 to "Calm", 1 to "Smooth", 2 to "Liquid Max"), settings.animIntensity, tokens) { onUpdate(settings.copy(animIntensity = it)) }
}

@Composable
private fun SlidePresetsColors(settings: AppSettings, tokens: GlassTokens, onUpdate: (AppSettings) -> Unit) {
    val curColor = Color(settings.accentHex)
    var rVal by remember(settings.accentHex) { mutableStateOf(curColor.red) }
    var gVal by remember(settings.accentHex) { mutableStateOf(curColor.green) }
    var bVal by remember(settings.accentHex) { mutableStateOf(curColor.blue) }

    fun applyRgb(r: Float, g: Float, b: Float) {
        rVal = r; gVal = g; bVal = b
        val packed = (0xFFL shl 24) or ((r * 255).toInt().coerceIn(0, 255).toLong() shl 16) or
            ((g * 255).toInt().coerceIn(0, 255).toLong() shl 8) or (b * 255).toInt().coerceIn(0, 255).toLong()
        onUpdate(settings.copy(accentHex = packed))
    }

    StudioLbl("ONE-TAP SIGNATURE PRESETS", tokens)
    LOOK_PRESETS.chunked(2).forEach { pair ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { preset ->
                Column(
                    modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.glassSoft)
                        .border(1.dp, tokens.borderSoft, RoundedCornerShape(14.dp))
                        .clickable { onUpdate(preset.apply(settings)) }
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(9.dp))) {
                        SurfacePreviewCanvas(
                            style = preset.previewStyle, effect = preset.previewEffect, metal = preset.previewMetal,
                            accent = Color(preset.previewAccent), isLight = preset.previewMetal.isLight && preset.previewStyle == GlassStyle.METAL,
                            radius = 9.dp, modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).size(12.dp).clip(CircleShape)
                                .background(Color(preset.previewAccent)).border(1.dp, Color.White, CircleShape)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(preset.name, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(preset.badge, color = Color(preset.previewAccent), fontSize = 8.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }

    val hexLabel = "#%06X".format(settings.accentHex and 0xFFFFFFL)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        StudioLbl("ACCENT COLOR", tokens)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(Color(settings.accentHex)).border(1.dp, Color.White, CircleShape))
            Text(hexLabel, color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 12.sp)
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        STUDIO_ACCENTS.take(6).forEach { hx ->
            Box(Modifier.weight(1f).height(30.dp).clip(CircleShape).background(Color(hx)).border(if (settings.accentHex == hx) 2.5.dp else 1.dp, if (settings.accentHex == hx) Color.White else Color.White.copy(alpha = 0.25f), CircleShape).clickable { onUpdate(settings.copy(accentHex = hx)) })
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        STUDIO_ACCENTS.drop(6).forEach { hx ->
            Box(Modifier.weight(1f).height(30.dp).clip(CircleShape).background(Color(hx)).border(if (settings.accentHex == hx) 2.5.dp else 1.dp, if (settings.accentHex == hx) Color.White else Color.White.copy(alpha = 0.25f), CircleShape).clickable { onUpdate(settings.copy(accentHex = hx)) })
        }
    }
    StudioSlider("Red (R)", "${(rVal * 255).toInt()}", rVal, 0f..1f, tokens) { applyRgb(it, gVal, bVal) }
    StudioSlider("Green (G)", "${(gVal * 255).toInt()}", gVal, 0f..1f, tokens) { applyRgb(rVal, it, bVal) }
    StudioSlider("Blue (B)", "${(bVal * 255).toInt()}", bVal, 0f..1f, tokens) { applyRgb(rVal, gVal, it) }

    StudioLbl("SOLID PANEL COLOR (Settings & Solid Mode)", tokens)
    SwatchRow(STUDIO_SOLID_COLORS, settings.solidColorHex, tokens) { onUpdate(settings.copy(solidColorHex = it)) }
}

@Composable
private fun SlideLayoutNav(settings: AppSettings, tokens: GlassTokens, onUpdate: (AppSettings) -> Unit) {
    StudioLbl("DEFAULT START TAB", tokens)
    StudioChipRow(listOf(MainNavTab.FILES to "Files", MainNavTab.STORAGE to "Storage", MainNavTab.MEDIA to "Media"), settings.defaultStartTab, tokens) { onUpdate(settings.copy(defaultStartTab = it)) }

    StudioLbl("BOTTOM NAV BAR SHAPE", tokens)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NavBarStyle.entries.forEach { st ->
            val act = settings.navBarStyle == st
            Column(
                modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (act) tokens.accent.copy(alpha = 0.16f) else tokens.glassSoft)
                    .border(if (act) 1.5.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(14.dp))
                    .clickable { onUpdate(settings.copy(navBarStyle = st)) }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Visual mini nav diagram
                Box(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.28f)), contentAlignment = Alignment.BottomCenter) {
                    val padH = if (st == NavBarStyle.COMPACT) 10.dp else if (st == NavBarStyle.FLOATING_PILL) 4.dp else 0.dp
                    val r = if (st == NavBarStyle.DOCKED) RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp) else RoundedCornerShape(999.dp)
                    Box(Modifier.fillMaxWidth().padding(horizontal = padH, vertical = if (st == NavBarStyle.DOCKED) 0.dp else 3.dp).height(if (st == NavBarStyle.COMPACT) 8.dp else 11.dp).clip(r).background(if (act) tokens.accent else Color.White.copy(alpha = 0.35f)))
                }
                Text(st.label, color = tokens.textMain, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    StudioLbl("FILES VIEW & GRID", tokens)
    StudioChipRow(listOf(false to "List View", true to "Grid View"), settings.gridView, tokens) { onUpdate(settings.copy(gridView = it)) }
    StudioLbl("GRID COLUMNS", tokens)
    StudioChipRow(listOf(0 to "Auto", 2 to "2 Col", 3 to "3 Col", 4 to "4 Col"), settings.gridColumns, tokens) { onUpdate(settings.copy(gridColumns = it)) }
    StudioLbl("ROW DENSITY", tokens)
    StudioChipRow(RowDensity.entries.map { it to it.label }, settings.rowDensity, tokens) { onUpdate(settings.copy(rowDensity = it)) }
    StudioSlider("Card Spacing (Gap)", "${settings.itemGapDp.toInt()} dp", settings.itemGapDp, 2f..14f, tokens) { onUpdate(settings.copy(itemGapDp = it)) }
    StudioSlider("Corner Roundness", "${settings.cornerRadiusDp.toInt()} dp", settings.cornerRadiusDp, 8f..30f, tokens) { onUpdate(settings.copy(cornerRadiusDp = it)) }
    StudioToggle("Compact Top Bar", "Slimmer header for extra file space", settings.compactTopBar, tokens) { onUpdate(settings.copy(compactTopBar = it)) }
}

@Composable
private fun SlideIconsTypography(settings: AppSettings, tokens: GlassTokens, onUpdate: (AppSettings) -> Unit) {
    val sampleFolder = remember { FileEntry(File("/"), "Music", "/Music", true, 0L, System.currentTimeMillis(), "", 5) }
    StudioLbl("ICON PACK STYLE", tokens)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconPackStyle.entries.forEach { pack ->
            val act = settings.iconPack == pack
            Column(
                modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (act) tokens.accent.copy(alpha = 0.16f) else tokens.glassSoft)
                    .border(if (act) 1.5.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(14.dp))
                    .clickable { onUpdate(settings.copy(iconPack = pack)) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RealisticFileIcon(sampleFolder, pack, settings.folderTint, tokens.accent, 36.dp)
                Text(pack.label, color = tokens.textMain, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    StudioLbl("FOLDER COLOR TINT", tokens)
    StudioChipRow(FolderTint.entries.take(4).map { it to it.label }, settings.folderTint, tokens) { onUpdate(settings.copy(folderTint = it)) }
    StudioChipRow(FolderTint.entries.drop(4).map { it to it.label }, settings.folderTint, tokens) { onUpdate(settings.copy(folderTint = it)) }
    StudioSlider("Icon Size", "${settings.iconSizeDp.toInt()} dp", settings.iconSizeDp, 36f..56f, tokens) { onUpdate(settings.copy(iconSizeDp = it)) }

    StudioLbl("FILENAME GLASS PILL STYLE", tokens)
    StudioChipRow(NamePillStyle.entries.take(2).map { it to it.label }, settings.nameStyle, tokens) { onUpdate(settings.copy(nameStyle = it)) }
    StudioChipRow(NamePillStyle.entries.drop(2).map { it to it.label }, settings.nameStyle, tokens) { onUpdate(settings.copy(nameStyle = it)) }
    StudioSlider("Pill Opacity", "${(settings.namePillAlpha * 100).toInt()}%", settings.namePillAlpha, 0.04f..0.45f, tokens) { onUpdate(settings.copy(namePillAlpha = it)) }
    StudioSlider("Pill Radius", "${settings.namePillRadiusDp.toInt()} dp", settings.namePillRadiusDp, 4f..18f, tokens) { onUpdate(settings.copy(namePillRadiusDp = it)) }

    StudioLbl("TYPOGRAPHY", tokens)
    StudioChipRow(FontChoice.entries.map { it to it.label }, settings.fontChoice, tokens) { onUpdate(settings.copy(fontChoice = it)) }
    StudioSlider("Font Scale", "${"%.2f".format(settings.fontScale)}x", settings.fontScale, 0.85f..1.20f, tokens) { onUpdate(settings.copy(fontScale = it)) }
}

@Composable
private fun SlideWallpaperShare(
    settings: AppSettings,
    tokens: GlassTokens,
    onUpdate: (AppSettings) -> Unit,
    onPickWallpaper: () -> Unit,
    onToast: (String) -> Unit
) {
    val ctx = LocalContext.current
    val clipboardMgr = LocalClipboardManager.current
    val themeStore = remember { SettingsStore(ctx) }
    var showPasteDlg by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                themeStore.importTheme(text, settings).onSuccess { applied ->
                    onUpdate(applied); onToast("Theme imported!")
                }.onFailure { onToast("Import failed: ${it.message}") }
            }.onFailure { onToast("Cannot read file") }
        }
    }

    StudioLbl("WALLPAPER & GALLERY", tokens)
    AccentPillButton(tokens = tokens, onClick = onPickWallpaper, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.AddPhotoAlternate, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Pick Wallpaper from Gallery", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BUILTIN_WALLPAPERS.take(5).forEach { wp -> StudioWpTile(wp, settings.wallpaperId == wp.id, Modifier.weight(1f)) { onUpdate(settings.copy(wallpaperId = wp.id)) } }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BUILTIN_WALLPAPERS.drop(5).forEach { wp -> StudioWpTile(wp, settings.wallpaperId == wp.id, Modifier.weight(1f)) { onUpdate(settings.copy(wallpaperId = wp.id)) } }
    }
    StudioSlider("Wallpaper Blur", "${settings.wpBlurDp.toInt()} dp", settings.wpBlurDp, 0f..30f, tokens) { onUpdate(settings.copy(wpBlurDp = it)) }
    StudioSlider("Wallpaper Darkness", "${(settings.wpDim * 100).toInt()}%", settings.wpDim, 0f..0.80f, tokens) { onUpdate(settings.copy(wpDim = it)) }
    StudioToggle("Ambient Wallpaper Motion", "Smooth living drift behind glass", settings.ambientMotion, tokens) { onUpdate(settings.copy(ambientMotion = it)) }
    if (settings.ambientMotion) {
        StudioSlider("Drift Speed", "${"%.1f".format(settings.motionSpeed)}x", settings.motionSpeed, 0.3f..2.2f, tokens) { onUpdate(settings.copy(motionSpeed = it)) }
    }

    StudioLbl("EXPORT & IMPORT THEME", tokens)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        AccentPillButton(
            tokens = tokens,
            onClick = {
                val code = themeStore.exportThemeShareCode(settings)
                clipboardMgr.setText(AnnotatedString(code))
                runCatching {
                    val shareFile = File(ctx.cacheDir, "x-archives-theme.json").apply { writeText(themeStore.exportThemeJson(settings)) }
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", shareFile)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, code)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ctx.startActivity(Intent.createChooser(send, "Share X-ARCHIVES Theme"))
                }
                onToast("Theme exported & code copied!")
            },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Share, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("Export", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Row(
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).clickable { importLauncher.launch("*/*") }.padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.FileOpen, null, tint = tokens.textMain, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("Import File", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).clickable { pasteText = ""; showPasteDlg = true }.padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.ContentPaste, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Paste Theme Code (XARCH:...)", color = tokens.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }

    if (showPasteDlg) {
        Dialog(onDismissRequest = { showPasteDlg = false }) {
            GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Import Theme Code", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    OutlinedTextField(
                        value = pasteText, onValueChange = { pasteText = it },
                        placeholder = { Text("Paste XARCH:... or JSON", color = tokens.textMuted, fontSize = 12.sp) },
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { showPasteDlg = false }, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                        AccentPillButton(tokens = tokens, onClick = {
                            themeStore.importTheme(pasteText, settings).onSuccess { applied ->
                                onUpdate(applied); showPasteDlg = false; onToast("Theme applied!")
                            }.onFailure { onToast("Invalid code: ${it.message}") }
                        }, modifier = Modifier.weight(1f)) { Text("Apply", color = tokens.onAccent, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoBanner(text: String, tokens: GlassTokens) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.accent.copy(alpha = 0.14f)).border(1.dp, tokens.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Info, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
        Text(text, color = tokens.textMain, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun SwatchRow(swatches: List<Pair<Long, String>>, selected: Long, tokens: GlassTokens, isGlassTint: Boolean = false, onSelect: (Long) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        swatches.forEach { (hx, lbl) ->
            val act = selected == hx
            val bg = if (isGlassTint && hx == 0L) Color.White.copy(alpha = 0.18f) else Color(hx)
            val isLightSw = hx == 0xFFF6F8FCL || hx == 0xFFEBF4FFL
            Box(
                Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(9.dp)).background(bg).border(if (act) 2.dp else 1.dp, if (act) tokens.accent else Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(9.dp)).clickable { onSelect(hx) },
                contentAlignment = Alignment.Center
            ) {
                if (isGlassTint && hx == 0L) Text("A", color = tokens.textMain, fontSize = 10.sp, fontWeight = FontWeight.Black)
                else if (act) Icon(Icons.Rounded.Check, lbl, tint = if (isLightSw) Color.Black else Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@Composable
private fun StudioLbl(text: String, tokens: GlassTokens) {
    Text(text, color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.9.sp)
}

@Composable
private fun <T> StudioChipRow(items: List<Pair<T, String>>, selected: T, tokens: GlassTokens, onSelect: (T) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items.forEach { (value, label) ->
            val act = value == selected
            Box(
                modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (act) tokens.accent else tokens.glassSoft)
                    .border(1.dp, if (act) Color.White.copy(alpha = 0.35f) else tokens.borderSoft, RoundedCornerShape(12.dp))
                    .clickable { onSelect(value) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StudioSlider(label: String, valText: String, value: Float, range: ClosedFloatingPointRange<Float>, tokens: GlassTokens, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(valText, color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent))
    }
}

@Composable
private fun StudioToggle(title: String, sub: String, checked: Boolean, tokens: GlassTokens, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(12.dp)).clickable { onToggle(!checked) }.padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(sub, color = tokens.textMuted, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

@Composable
private fun StudioWpTile(wp: WallpaperOption, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(wp.preview)).border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (wp.id == "default_photo") {
            Image(
                painter = painterResource(id = R.drawable.default_wallpaper),
                contentDescription = wp.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (selected) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}
