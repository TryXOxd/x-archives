package dev.xarchives.manager.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xarchives.manager.BuildConfig
import dev.xarchives.manager.core.RootShell
import dev.xarchives.manager.core.UpdateChecker
import dev.xarchives.manager.data.*
import kotlinx.coroutines.launch
import java.io.File

private val ACCENT_SWATCHES = listOf(
    0xFF00E5FF, 0xFF22E58B, 0xFFFFC038, 0xFFFF5C8A,
    0xFF3B82F6, 0xFF8B5CF6, 0xFFA3E635, 0xFFFB923C,
    0xFF14B8A6, 0xFFEC4899, 0xFFEF4444, 0xFFE2E8F0
)

private val GLASS_TINT_SWATCHES = listOf(
    0x00000000L to "Auto",
    0xFF0C2238L to "Ice",
    0xFF1C1030L to "Violet",
    0xFF2C1020L to "Rose",
    0xFF0A2820L to "Mint",
    0xFF2B200AL to "Amber",
    0xFF072B33L to "Cyan",
    0xFF2A0C16L to "Ruby"
)

private val SOLID_PANEL_SWATCHES = listOf(
    0xFF101522L to "Slate",
    0xFF050608L to "OLED",
    0xFF0A192FL to "Navy",
    0xFF0C2018L to "Forest",
    0xFF1D1029L to "Plum",
    0xFF221612L to "Mocha",
    0xFFF6F8FCL to "Snow",
    0xFFEBF4FFL to "Sky"
)

private enum class SettingsSubPage {
    MENU, CUSTOMIZE, FILE_OPTIONS, ROOT, SECURITY, UPDATES, VERSION, CHANGELOG, ABOUT, PRIVACY
}

@Composable
fun SettingsDialog(
    settings: AppSettings,
    tokens: GlassTokens,
    onUpdate: (AppSettings) -> Unit,
    onPickWallpaper: () -> Unit,
    onRefreshRateChanged: (Boolean) -> Unit,
    onUpdateFound: (UpdateInfo) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(SettingsSubPage.MENU) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var showRootConfirm by remember { mutableStateOf(false) }
    val rootAvailable = remember { RootShell.isRootAvailable() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Dedicated FULL-SCREEN Live Customization Studio when user taps Customization!
        if (page == SettingsSubPage.CUSTOMIZE) {
            CustomizationStudioWindow(
                settings = settings,
                tokens = tokens,
                onUpdate = onUpdate,
                onPickWallpaper = onPickWallpaper,
                onReset = {
                    onUpdate(AppSettings())
                    onToast("Reset customization to defaults")
                },
                onToast = onToast,
                onBack = { page = SettingsSubPage.MENU }
            )
            return@Dialog
        }

        // Settings menu stays strictly SOLID for crystal-clear readability!
        GlassCard(
            tokens = tokens, forceSolid = true, radius = 28.dp,
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.86f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (page != SettingsSubPage.MENU) {
                        IconButton(onClick = { page = SettingsSubPage.MENU }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain)
                        }
                    } else {
                        Icon(Icons.Rounded.Settings, null, tint = tokens.accent, modifier = Modifier.padding(start = 6.dp))
                    }
                    Text(
                        when (page) {
                            SettingsSubPage.MENU -> "Settings"
                            SettingsSubPage.FILE_OPTIONS -> "File Manager & AI"
                            SettingsSubPage.ROOT -> "Root Access (su)"
                            SettingsSubPage.SECURITY -> "Security & Verification"
                            SettingsSubPage.UPDATES -> "Updates"
                            SettingsSubPage.VERSION -> "App Version"
                            SettingsSubPage.CHANGELOG -> "Changelog"
                            SettingsSubPage.ABOUT -> "About & Creator"
                            SettingsSubPage.PRIVACY -> "Privacy Policy"
                            else -> "Customization"
                        },
                        color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = tokens.textMain) }
            }
            HorizontalDivider(color = tokens.borderSoft)

            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (page) {
                    SettingsSubPage.MENU -> {
                        SettingsMenuRow("Customization", "Slide-by-slide • Metal • Liquid • Glass • Presets", Icons.Rounded.Palette, tokens.accent, tokens) { page = SettingsSubPage.CUSTOMIZE }
                        SettingsMenuRow("File Manager, 120 Hz & AI", "Refresh rate, thumbnails, hidden files & Online AI key", Icons.Rounded.Tune, tokens.textMain, tokens) { page = SettingsSubPage.FILE_OPTIONS }
                        SettingsMenuRow("Security & Verification", "SafetyLock • Official release key • Play Protect guide", Icons.Rounded.VerifiedUser, tokens.ok, tokens) { page = SettingsSubPage.SECURITY }
                        SettingsMenuRow("Root Access (su)", if (settings.rootEnabled) "Enabled (read-only /system)" else "Disabled — tap to configure", Icons.Rounded.Security, if (settings.rootEnabled) tokens.danger else tokens.warn, tokens) { page = SettingsSubPage.ROOT }
                        SettingsMenuRow("Updates", "Check GitHub Releases for new X-ARCHIVES APK", Icons.Rounded.SystemUpdate, tokens.ok, tokens) { page = SettingsSubPage.UPDATES }
                        SettingsMenuRow("App Version", "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", Icons.Rounded.Verified, tokens.accent, tokens) { page = SettingsSubPage.VERSION }
                        SettingsMenuRow("Changelog", "See what's new in every release", Icons.Rounded.History, tokens.textMain, tokens) { page = SettingsSubPage.CHANGELOG }
                        SettingsMenuRow("About & Creator", "TryXOxD (Aditya Burbande) • Privacy • Free Forever", Icons.Rounded.Person, tokens.textMain, tokens) { page = SettingsSubPage.ABOUT }
                    }

                    SettingsSubPage.FILE_OPTIONS -> {
                        val aiStore = remember { SettingsStore(context) }
                        var apiKeyText by remember { mutableStateOf(aiStore.getGeminiApiKey()) }
                        ToggleRow("120 Hz Smooth Mode", "Lock highest display refresh rate (90/120/144Hz)", settings.highRefresh120Hz, tokens) {
                            onUpdate(settings.copy(highRefresh120Hz = it)); onRefreshRateChanged(it)
                        }
                        ToggleRow("Live Media Thumbnails", "Real photo, video frame & album art previews", settings.showThumbnails, tokens) {
                            onUpdate(settings.copy(showThumbnails = it))
                        }
                        ToggleRow("Top-Bar AI Icon", "Smart Hindi / Hinglish / English file finder", settings.aiEnabled, tokens) {
                            onUpdate(settings.copy(aiEnabled = it))
                        }
                        ToggleRow("Online AI Mode (Gemini)", "Optional deep chat using your own free Gemini API key", settings.onlineAiEnabled, tokens) {
                            onUpdate(settings.copy(onlineAiEnabled = it))
                        }
                        if (settings.onlineAiEnabled) {
                            OutlinedTextField(
                                value = apiKeyText,
                                onValueChange = { apiKeyText = it; aiStore.setGeminiApiKey(it) },
                                label = { Text("Your Gemini API Key (local only)", fontSize = 11.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        ToggleRow("Show Hidden .dotfiles", "Reveal files starting with '.'", settings.showHidden, tokens) {
                            onUpdate(settings.copy(showHidden = it))
                        }
                        ToggleRow("Show Unix Permissions", "Display drwxr-xr-x metadata", settings.showPermissions, tokens) {
                            onUpdate(settings.copy(showPermissions = it))
                        }
                        ToggleRow("Grid Layout", "Large 3D icon cards in Files", settings.gridView, tokens) {
                            onUpdate(settings.copy(gridView = it))
                        }
                        SectionLbl("DEFAULT ARCHIVE FORMAT", tokens)
                        ChipRow(listOf("zip" to ".ZIP", "tar.gz" to ".TAR.GZ"), settings.defaultArchiveFormat, tokens) {
                            onUpdate(settings.copy(defaultArchiveFormat = it))
                        }
                    }

                    SettingsSubPage.ROOT -> {
                        InfoCard("Root Status", if (rootAvailable) "su binary detected on this device (Magisk / KernelSU)." else "No su binary detected — safe read-only fallback mode.", tokens)
                        ToggleRow("Enable Root Explorer (su)", "Unlock /system shortcut inside Files", settings.rootEnabled, tokens) { enable ->
                            if (enable) showRootConfirm = true else onUpdate(settings.copy(rootEnabled = false))
                        }
                        InfoCard("Safety Note", "X-ARCHIVES only runs read-only directory listings under /system when Root mode is enabled to help prevent accidental system damage.", tokens)
                    }

                    SettingsSubPage.SECURITY -> {
                        val selfSec = remember { dev.xarchives.manager.core.SafetyScanner.inspectSelf(context) }
                        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                        InfoCard(
                            if (selfSec.isOfficialReleaseKey) "Official Release Key Verified ✓" else if (selfSec.isDebugCert) "Debug Build Key" else "Custom / Unofficial Key",
                            "Issuer: ${selfSec.certSubject}\nCert SHA-256:\n${selfSec.certSha256}\n\n" +
                                if (selfSec.isOfficialReleaseKey) "Every future X-ARCHIVES release uses this exact permanent RSA-4096 key — updates install directly without uninstalling!"
                                else "Install the official signed release from tryxoxd.github.io/x-archives for seamless updates.",
                            tokens
                        )
                        AccentPillButton(
                            tokens = tokens,
                            onClick = {
                                clip.setText(androidx.compose.ui.text.AnnotatedString(selfSec.certSha256))
                                onToast("Certificate SHA-256 copied!")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Certificate SHA-256", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        InfoCard(
                            "SafetyLock Pre-Install Scanner",
                            "Whenever you tap an .apk file inside X-ARCHIVES, SafetyLock scans its full SHA-256 hash, signing certificate, update compatibility (prevents uninstall conflicts!), dangerous permissions risk score & embedded assets before installation.",
                            tokens
                        )
                        InfoCard(
                            "Why Chrome / Play Protect Shows Warnings",
                            "Android shows a generic \"File might be harmful\" warning for every APK downloaded outside Google Play — especially file managers needing All Files Access. No APK can bypass Play Protect directly. Always download only from tryxoxd.github.io/x-archives or GitHub Releases, verify the SHA-256, then tap Download anyway / More details → Install anyway.",
                            tokens
                        )
                    }

                    SettingsSubPage.UPDATES -> {
                        InfoCard("Current Installed Version", "X-ARCHIVES v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", tokens)
                        ToggleRow("Auto-Check Updates on Launch", "Show a popup whenever a newer APK is released on GitHub", settings.autoCheckUpdates, tokens) {
                            onUpdate(settings.copy(autoCheckUpdates = it))
                        }
                        AccentPillButton(
                            tokens = tokens,
                            onClick = {
                                if (!checkingUpdate) {
                                    checkingUpdate = true
                                    scope.launch {
                                        val res = UpdateChecker.checkLatestUpdate()
                                        checkingUpdate = false
                                        res.onSuccess { info ->
                                            if (info != null) onUpdateFound(info)
                                            else onToast("You're on the latest version (v${BuildConfig.VERSION_NAME})!")
                                        }.onFailure { onToast("Update check failed: ${it.message}") }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Refresh, null, tint = tokens.onAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (checkingUpdate) "Checking GitHub…" else "Check for Updates Now", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.RELEASES_PAGE))) } },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Open GitHub Releases Page →", color = tokens.accent, fontWeight = FontWeight.Bold) }
                    }

                    SettingsSubPage.VERSION -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(tokens.radius)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radius)).padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = dev.xarchives.manager.R.drawable.app_logo_badge),
                                contentDescription = "X-ARCHIVES Liquid Glass Logo",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                            )
                            Text("X-ARCHIVES", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 20.sp, letterSpacing = 2.sp)
                            Text("v${BuildConfig.VERSION_NAME}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Build ${BuildConfig.VERSION_CODE} • Android 8.0–15", color = tokens.textMuted, fontSize = 12.sp)
                            Text("Package: dev.xarchives.manager", color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }

                    SettingsSubPage.CHANGELOG -> {
                        InfoCard("v5.2.0-ultra (Latest)", "• New Solid Brushed Metal Surface (8 alloys: Titanium, Graphite, Gunmetal, Navy Steel, Brushed Silver, Rose Bronze, Matte Black, Emerald Alloy) — crisp hairline grain, zero glass glare!\n• Truly Distinct Optical Textures: real fluid Liquid Water (curved meniscus, wavy caustics & droplets) vs Etched Frosted Glass (dense matte grain) vs Obsidian Mirror (diagonal split + edge flares) vs Satin Waves vs Soft Clay vs Chiseled 3D vs Neon Tube vs Holo Foil\n• Redesigned Slide-by-Slide Customization Studio (6 clean swipeable slides, pinned live preview stage, live texture preview cards, 1-tap presets & layout diagrams)\n• Aesthetic Persistent Reorder Menu (Name/Size/Date/Type, Ascending/Descending, Folders First, Apply to Categories — permanently saved!)\n• Multiple Archive Batch Extract + Mode Choice (Separate Folder Each / All Into One Folder / Extract Right Here + optional .7z password & auto-trash)\n• Same permanent RSA-4096 release key — updates directly over v5.1.0-secure with zero uninstall!", tokens)
                        InfoCard("v5.1.0-secure", "• Permanent RSA-4096 release key (valid till 2051), built-in SafetyLock pre-install APK scanner, Settings → Security & Verification & HTTPS-only hardening", tokens)
                        InfoCard("v5.0.0-liquid", "• 3D glass X icon, 3-tab animated sliding Liquid-Pill nav, clean Files tab, TrashWindow with preview & multi-select, Bento Storage Cockpit + Clean celebration & 1 GB+ streaming Code/HTML editor", tokens)
                        InfoCard("v4.3.0-pro", "• Custom X App Icon, Seamless PiP (zero restart), YouTube-style In-App Mini Video Player & Hindi/English AI", tokens)
                    }

                    SettingsSubPage.ABOUT -> {
                        InfoCard("Creator", "TryXOxD (Aditya Burbande)\nDesigned & crafted as a fast, free, ad-free, subscription-free Android file manager & media suite.", tokens)
                        InfoCard("Free Forever Pledge", "No subscriptions. No ads. No tracking. Every theme, player, archive engine & tool is 100% free.", tokens)
                        SettingsMenuRow("Privacy Policy", "How X-ARCHIVES protects your files", Icons.Rounded.VerifiedUser, tokens.ok, tokens) { page = SettingsSubPage.PRIVACY }
                        TextButton(
                            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.REPO_PAGE))) } },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("View Source on GitHub (TryXOxd/x-archives) →", color = tokens.accent, fontWeight = FontWeight.Bold) }
                    }

                    SettingsSubPage.PRIVACY -> {
                        InfoCard("Local-First Privacy", "All file browsing, archive operations, players, checksums, playlists, and Smart NLU search run 100% on your device.", tokens)
                        InfoCard("Internet Usage", "Used for: (1) checking api.github.com for new X-ARCHIVES releases, and (2) optional Online AI (Gemini) only if you turn it ON and add your own API key (sends filename/size/date metadata only — never file contents).", tokens)
                        InfoCard("Zero Ads & Trackers", "No ad SDKs, no Firebase/analytics, no accounts, and no subscription paywalls.", tokens)
                    }

                    else -> Unit
                }
            }
        }
    }

    if (showRootConfirm) {
        Dialog(onDismissRequest = { showRootConfirm = false }) {
            GlassCard(tokens = tokens, forceSolid = true) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enable Root Explorer (su)?", color = tokens.danger, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text("Enables read-only /system inspection via su when your device is rooted.", color = tokens.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { showRootConfirm = false }, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                        AccentPillButton(tokens = tokens, onClick = { onUpdate(settings.copy(rootEnabled = true)); showRootConfirm = false }, modifier = Modifier.weight(1f)) {
                            Text("Enable", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}



@Composable
fun UpdateAvailableDialog(info: UpdateInfo, tokens: GlassTokens, onDownload: () -> Unit, onLater: () -> Unit) {
    Dialog(onDismissRequest = onLater) {
        GlassCard(tokens = tokens, forceSolid = true, radius = 26.dp) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(tokens.ok.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = tokens.ok, modifier = Modifier.size(26.dp))
                    }
                    Column {
                        Text("New Update Available!", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        Text("v${BuildConfig.VERSION_NAME} → ${info.latestTag}", color = tokens.ok, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(14.dp)).background(tokens.glassSoft).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text(info.notes, color = tokens.textMain, fontSize = 12.sp, lineHeight = 18.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onLater, modifier = Modifier.weight(1f)) { Text("Later", color = tokens.textMuted, fontWeight = FontWeight.Bold) }
                    AccentPillButton(tokens = tokens, onClick = onDownload, modifier = Modifier.weight(1.4f)) {
                        Icon(Icons.Rounded.Download, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Download APK", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMenuRow(title: String, sub: String, icon: ImageVector, iconTint: Color, tokens: GlassTokens, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(iconTint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, title, tint = iconTint, modifier = Modifier.size(21.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(sub, color = tokens.textMuted, fontSize = 11.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = tokens.textMuted)
    }
}

@Composable
private fun StudioSection(title: String, tokens: GlassTokens, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(tokens = tokens, forceSolid = true, radius = tokens.radius) {
        Column(modifier = Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title.uppercase(), color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            content()
        }
    }
}

@Composable
private fun SectionLbl(text: String, tokens: GlassTokens) {
    Text(text, color = tokens.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
}

@Composable
private fun <T> ChipRow(items: List<Pair<T, String>>, selected: T, tokens: GlassTokens, onSelect: (T) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (value, label) ->
            val act = value == selected
            Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(tokens.radiusSm)).background(if (act) tokens.accent else tokens.glassSoft).border(1.dp, if (act) Color.White.copy(alpha = 0.3f) else tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).clickable { onSelect(value) }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WpTile(wp: WallpaperOption, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier = modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(wp.preview)).border(if (selected) 2.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        if (wp.id == "default_photo") {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(id = dev.xarchives.manager.R.drawable.default_wallpaper),
                contentDescription = wp.name, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        if (selected) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, valText: String, value: Float, range: ClosedFloatingPointRange<Float>, tokens: GlassTokens, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(valText, color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent))
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, tokens: GlassTokens, onToggle: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).clickable { onToggle(!checked) }.padding(horizontal = 14.dp, vertical = 11.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(sub, color = tokens.textMuted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

@Composable
private fun InfoCard(title: String, body: String, tokens: GlassTokens) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = tokens.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(body, color = tokens.textMain, fontSize = 12.sp, lineHeight = 18.sp)
    }
}
