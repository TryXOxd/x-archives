package dev.xarchives.manager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xarchives.manager.BuildConfig
import dev.xarchives.manager.core.RootShell
import dev.xarchives.manager.data.*

private val ACCENT_OPTIONS = listOf(
    0xFF00E5FF, 0xFF22E58B, 0xFFFFC038, 0xFFFF5C8A,
    0xFF3B82F6, 0xFFA3E635, 0xFFFB923C, 0xFFE2E8F0
)

@Composable
fun SettingsDialog(
    settings: AppSettings,
    tokens: GlassTokens,
    onUpdate: (AppSettings) -> Unit,
    onPickWallpaper: () -> Unit,
    onRefreshRateChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf(0) } // 0=Customize, 1=System & Root, 2=About
    var showPrivacy by remember { mutableStateOf(false) }
    var showRootWarn by remember { mutableStateOf(false) }
    val rootAvailable = remember { RootShell.isRootAvailable() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassCard(
            tokens = tokens,
            popup = true,
            radius = 28.dp,
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.88f)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Settings, null, tint = tokens.accent)
                    Column {
                        Text("Settings", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text("Themes, Root, AI Privacy & About", color = tokens.textMuted, fontSize = 12.sp)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, "Close", tint = tokens.textMain)
                }
            }

            // 3 Section Tabs
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(tokens.radiusSm))
                    .background(tokens.glassSoft)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Customize", "System & Root", "About").forEachIndexed { idx, label ->
                    val act = tab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(tokens.radiusSm - 3.dp))
                            .background(if (act) tokens.accent else Color.Transparent)
                            .clickable { tab = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (act) tokens.onAccent else tokens.textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Divider(color = tokens.borderSoft)

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (tab) {
                    0 -> {
                        // ONLY 2 Themes: Dark & Light
                        SectionTitle("THEME (DARK / LIGHT)", tokens)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                AppThemeMode.DARK to ("Dark" to Icons.Rounded.DarkMode),
                                AppThemeMode.LIGHT to ("Light" to Icons.Rounded.LightMode)
                            ).forEach { (mode, pair) ->
                                val act = settings.themeMode == mode
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(tokens.radiusSm))
                                        .background(if (act) tokens.accent.copy(alpha = 0.22f) else tokens.glassSoft)
                                        .border(1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                                        .clickable {
                                            val wp = if (mode == AppThemeMode.LIGHT && settings.wallpaperId in setOf("aurora", "pure")) "arctic"
                                            else if (mode == AppThemeMode.DARK && settings.wallpaperId == "arctic") "aurora"
                                            else settings.wallpaperId
                                            onUpdate(settings.copy(themeMode = mode, wallpaperId = wp))
                                        }
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(pair.second, null, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(pair.first, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }

                        // Accent Color Swatches
                        SectionTitle("APP COLOR", tokens)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            ACCENT_OPTIONS.forEach { hx ->
                                val sel = settings.accentHex == hx
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(hx))
                                        .border(if (sel) 2.5.dp else 1.dp, if (sel) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                                        .clickable { onUpdate(settings.copy(accentHex = hx)) }
                                )
                            }
                        }

                        // Glass Styles
                        SectionTitle("GLASS STYLE", tokens)
                        ChipRow(
                            items = GlassStyle.entries.map { it to it.label },
                            selected = settings.glassStyle,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(glassStyle = it)) }
                        )

                        // File Name Glass Style
                        SectionTitle("FILE NAME GLASS STYLE", tokens)
                        ChipRow(
                            items = NamePillStyle.entries.take(2).map { it to it.label },
                            selected = settings.nameStyle,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(nameStyle = it)) }
                        )
                        ChipRow(
                            items = NamePillStyle.entries.drop(2).map { it to it.label },
                            selected = settings.nameStyle,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(nameStyle = it)) }
                        )

                        // Wallpapers + Gallery Upload
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("WALLPAPER", tokens)
                            AccentPillButton(tokens = tokens, onClick = onPickWallpaper) {
                                Icon(Icons.Rounded.Image, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Gallery Photo", color = tokens.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BUILTIN_WALLPAPERS.take(4).forEach { wp ->
                                WallpaperSwatch(wp, settings.wallpaperId == wp.id, Modifier.weight(1f)) {
                                    onUpdate(settings.copy(wallpaperId = wp.id))
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BUILTIN_WALLPAPERS.drop(4).forEach { wp ->
                                WallpaperSwatch(wp, settings.wallpaperId == wp.id, Modifier.weight(1f)) {
                                    onUpdate(settings.copy(wallpaperId = wp.id))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(tokens.glassSoft)
                                    .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
                                    .clickable(onClick = onPickWallpaper),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.AddPhotoAlternate, null, tint = tokens.accent, modifier = Modifier.size(20.dp))
                            }
                        }

                        // Sliders
                        LabeledSlider("Glass Opacity", "${(settings.glassAlpha * 100).toInt()}%", settings.glassAlpha, 0.12f..0.78f, tokens) {
                            onUpdate(settings.copy(glassAlpha = it))
                        }
                        LabeledSlider("Wallpaper Blur", "${settings.wpBlurDp.toInt()} dp", settings.wpBlurDp, 0f..28f, tokens) {
                            onUpdate(settings.copy(wpBlurDp = it))
                        }
                        LabeledSlider("Wallpaper Darkness", "${(settings.wpDim * 100).toInt()}%", settings.wpDim, 0f..0.80f, tokens) {
                            onUpdate(settings.copy(wpDim = it))
                        }
                        LabeledSlider("Corner Roundness", "${settings.cornerRadiusDp.toInt()} dp", settings.cornerRadiusDp, 10f..28f, tokens) {
                            onUpdate(settings.copy(cornerRadiusDp = it))
                        }

                        // Icon Pack & Folder Tint
                        SectionTitle("ICON PACK", tokens)
                        ChipRow(
                            items = IconPackStyle.entries.map { it to it.label },
                            selected = settings.iconPack,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(iconPack = it)) }
                        )
                        SectionTitle("FOLDER COLOR", tokens)
                        ChipRow(
                            items = FolderTint.entries.take(3).map { it to it.label },
                            selected = settings.folderTint,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(folderTint = it)) }
                        )
                        ChipRow(
                            items = FolderTint.entries.drop(3).map { it to it.label },
                            selected = settings.folderTint,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(folderTint = it)) }
                        )

                        ToggleRow("Ambient Wallpaper Motion", "Gentle animated drift behind glass", settings.ambientMotion, tokens) {
                            onUpdate(settings.copy(ambientMotion = it))
                        }
                    }

                    1 -> {
                        ToggleRow("120 Hz Smooth Mode", "Lock highest display refresh rate (90/120/144Hz)", settings.highRefresh120Hz, tokens) {
                            onUpdate(settings.copy(highRefresh120Hz = it))
                            onRefreshRateChanged(it)
                        }
                        ToggleRow("Live Media Thumbnails", "Show real photo, video & album art previews", settings.showThumbnails, tokens) {
                            onUpdate(settings.copy(showThumbnails = it))
                        }
                        ToggleRow("Show Hidden .dotfiles", "Reveal files starting with '.'", settings.showHidden, tokens) {
                            onUpdate(settings.copy(showHidden = it))
                        }
                        ToggleRow("Show Unix Permissions", "Display drwxr-xr-x metadata", settings.showPermissions, tokens) {
                            onUpdate(settings.copy(showPermissions = it))
                        }
                        ToggleRow("Offline Local AI", "0 KB uploaded • On-device rules only", settings.aiEnabled, tokens) {
                            onUpdate(settings.copy(aiEnabled = it))
                        }
                        ToggleRow("Grid Layout", "Show large 3D icon cards", settings.gridView, tokens) {
                            onUpdate(settings.copy(gridView = it))
                        }

                        SectionTitle("DEFAULT ARCHIVE FORMAT", tokens)
                        ChipRow(
                            items = listOf("zip" to ".ZIP", "tar.gz" to ".TAR.GZ"),
                            selected = settings.defaultArchiveFormat,
                            tokens = tokens,
                            onSelect = { onUpdate(settings.copy(defaultArchiveFormat = it)) }
                        )

                        SectionTitle("ROOT ACCESS (SU)", tokens)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(tokens.radiusSm))
                                .background(tokens.glassSoft)
                                .border(1.dp, if (settings.rootEnabled) tokens.danger.copy(alpha = 0.5f) else tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                                .padding(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Root Explorer (su)", color = if (settings.rootEnabled) tokens.danger else tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        if (rootAvailable) "su binary detected • browse /system" else "No su binary detected (safe read-only mode)",
                                        color = tokens.textMuted, fontSize = 11.sp
                                    )
                                }
                                Switch(
                                    checked = settings.rootEnabled,
                                    onCheckedChange = { enable ->
                                        if (enable) showRootWarn = true else onUpdate(settings.copy(rootEnabled = false))
                                    }
                                )
                            }
                        }
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(tokens.radius))
                                .background(tokens.glassSoft)
                                .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radius))
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(tokens.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("X", color = tokens.onAccent, fontSize = 28.sp, fontWeight = FontWeight.Black)
                                }
                                Text("X-ARCHIVES", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 2.sp)
                                Text("Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("100% Free • Zero Ads • Zero Subscription", color = tokens.ok, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        InfoBlock("Creator Details", "TryXOxd\n120 Hz frosted-glass file manager, archive suite, inbuilt players & offline AI.", tokens)
                        InfoBlock("Built-In Engines", "Media3 Video & Music Player • Native PDF/DOCX/CSV Viewer • IDE Code Editor • ZIP / 7Z / RAR / TAR.GZ / BZ2 / XZ • APK Inspector.", tokens)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(tokens.radiusSm))
                                .background(tokens.glassSoft)
                                .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                                .clickable { showPrivacy = true }
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.VerifiedUser, null, tint = tokens.ok, modifier = Modifier.size(18.dp))
                                Text("Privacy Policy", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Text("Read →", color = tokens.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (showPrivacy) {
        Dialog(onDismissRequest = { showPrivacy = false }) {
            GlassCard(tokens = tokens, popup = true, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Privacy Policy", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Text("100% Offline • Zero Ads • Zero Telemetry", color = tokens.ok, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("• All file browsing, extraction, compression, checksums, and AI analysis run strictly on your Android device.", color = tokens.textMuted, fontSize = 12.sp)
                    Text("• X-ARCHIVES contains zero internet permission, zero ad SDKs, zero analytics, and zero subscription tracking.", color = tokens.textMuted, fontSize = 12.sp)
                    Text("• Storage permissions are used solely to manage files you select. Optional Root access (su) is off by default.", color = tokens.textMuted, fontSize = 12.sp)
                    AccentPillButton(tokens = tokens, onClick = { showPrivacy = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Got It", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showRootWarn) {
        Dialog(onDismissRequest = { showRootWarn = false }) {
            GlassCard(tokens = tokens, popup = true, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enable Root Access (su)?", color = tokens.danger, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    Text(
                        "Enabling Root mode lets X-ARCHIVES inspect /system using read-only su commands if your device is rooted (Magisk/KernelSU).",
                        color = tokens.textMuted, fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { showRootWarn = false }, modifier = Modifier.weight(1f)) {
                            Text("Cancel", color = tokens.textMuted)
                        }
                        AccentPillButton(tokens = tokens, onClick = {
                            onUpdate(settings.copy(rootEnabled = true))
                            showRootWarn = false
                        }, modifier = Modifier.weight(1f)) {
                            Text("Enable", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, tokens: GlassTokens) {
    Text(text, color = tokens.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
}

@Composable
private fun <T> ChipRow(items: List<Pair<T, String>>, selected: T, tokens: GlassTokens, onSelect: (T) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (value, label) ->
            val act = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(tokens.radiusSm))
                    .background(if (act) tokens.accent else tokens.glassSoft)
                    .border(1.dp, if (act) Color.White.copy(alpha = 0.3f) else tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                    .clickable { onSelect(value) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WallpaperSwatch(wp: WallpaperOption, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(wp.preview))
            .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun LabeledSlider(label: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, tokens: GlassTokens, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(valueLabel, color = tokens.accent, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent)
        )
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, tokens: GlassTokens, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.radiusSm))
            .background(tokens.glassSoft)
            .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
            .clickable { onToggle(!checked) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(sub, color = tokens.textMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

@Composable
private fun InfoBlock(title: String, body: String, tokens: GlassTokens) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.radiusSm))
            .background(tokens.glassSoft)
            .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = tokens.textMuted, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Text(body, color = tokens.textMain, fontSize = 12.sp)
    }
}
