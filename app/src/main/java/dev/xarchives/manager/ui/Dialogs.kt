package dev.xarchives.manager.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ContextActionDialog(
    entry: FileEntry,
    tokens: GlassTokens,
    iconPack: IconPackStyle,
    folderTint: FolderTint,
    aiEnabled: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onExtractOrCompress: () -> Unit,
    onRename: () -> Unit,
    onTag: () -> Unit,
    onToggleFav: () -> Unit,
    onAiAnalyze: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 26.dp, modifier = Modifier.fillMaxWidth().padding(4.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RealisticFileIcon(entry, iconPack, folderTint, tokens.accent, 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name, color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (entry.isDirectory) "${entry.childCount} items" else FormatUtils.formatBytes(entry.sizeBytes),
                            color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = tokens.textMuted)
                    }
                }

                // Quick Glass Grid: Cut | Copy | Extract/Compress
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniTileAction("Cut", Icons.Rounded.ContentCut, tokens.textMain, tokens, Modifier.weight(1f)) { onDismiss(); onCut() }
                    MiniTileAction("Copy", Icons.Rounded.ContentCopy, tokens.textMain, tokens, Modifier.weight(1f)) { onDismiss(); onCopy() }
                    MiniTileAction(
                        if (entry.isArchive) "Extract" else "Zip",
                        if (entry.isArchive) Icons.Rounded.Unarchive else Icons.Rounded.FolderZip,
                        tokens.warn,
                        tokens,
                        Modifier.weight(1f)
                    ) { onDismiss(); onExtractOrCompress() }
                }

                HorizontalDivider(color = tokens.borderSoft)

                ContextMenuRow(if (entry.isArchive) "Browse Inside" else "Open", Icons.Rounded.OpenInNew, tokens.textMain) { onDismiss(); onOpen() }
                ContextMenuRow("Rename", Icons.Rounded.DriveFileRenameOutline, tokens.textMain) { onDismiss(); onRename() }
                if (onShare != null && !entry.isDirectory) {
                    ContextMenuRow("Share", Icons.Rounded.Share, tokens.textMain) { onDismiss(); onShare() }
                }
                ContextMenuRow(if (entry.isFavorite) "Remove Star" else "Add to Saved ★", Icons.Rounded.Star, tokens.warn) { onDismiss(); onToggleFav() }
                ContextMenuRow("Color Tag", Icons.Rounded.Label, tokens.textMain) { onDismiss(); onTag() }
                if (aiEnabled) {
                    ContextMenuRow("AI Analyze (Offline)", Icons.Rounded.AutoAwesome, tokens.accent) { onDismiss(); onAiAnalyze() }
                }
                ContextMenuRow("Details & SHA-256", Icons.Rounded.Info, tokens.textMain) { onDismiss(); onInfo() }
                ContextMenuRow("Move to Trash", Icons.Rounded.DeleteOutline, tokens.danger) { onDismiss(); onDelete() }
            }
        }
    }
}

@Composable
private fun MiniTileAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    tokens: GlassTokens,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(tokens.radiusSm))
            .background(tokens.glassSoft)
            .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ContextMenuRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ProgressOverlayDialog(title: String, detail: String, progress: Float, tokens: GlassTokens) {
    Dialog(onDismissRequest = {}) {
        GlassCard(tokens = tokens, popup = true, radius = 26.dp, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = progress.coerceIn(0f, 1f),
                        modifier = Modifier.size(72.dp),
                        color = tokens.accent,
                        trackColor = Color.White.copy(alpha = 0.14f),
                        strokeWidth = 6.dp
                    )
                    Text("${(progress * 100).toInt()}%", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 15.sp)
                }
                Text(title, color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(detail, color = tokens.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun InputNameDialog(title: String, initialValue: String, placeholder: String, confirmLabel: String, tokens: GlassTokens, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(initialValue) }
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = { Text(placeholder, color = tokens.textMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = tokens.textMain,
                        unfocusedTextColor = tokens.textMain,
                        focusedBorderColor = tokens.accent,
                        unfocusedBorderColor = tokens.border
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                    AccentPillButton(tokens = tokens, onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }, modifier = Modifier.weight(1f)) {
                        Text(confirmLabel, color = tokens.onAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun CompressDialog(defaultFormat: String, itemCount: Int, tokens: GlassTokens, onConfirm: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("XArchive_Pack") }
    var format by remember { mutableStateOf(defaultFormat) }
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Compress $itemCount item(s)", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Archive name", color = tokens.textMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.border),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("zip" to ".ZIP", "tar.gz" to ".TAR.GZ").forEach { (fmt, lbl) ->
                        val act = format == fmt
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(tokens.radiusSm))
                                .background(if (act) tokens.accent else tokens.glassSoft)
                                .clickable { format = fmt }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, color = if (act) tokens.onAccent else tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                    AccentPillButton(tokens = tokens, onClick = { if (name.isNotBlank()) onConfirm(name.trim(), format) }, modifier = Modifier.weight(1f)) {
                        Text("Compress", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun BatchRenameDialog(files: List<File>, tokens: GlassTokens, onConfirm: (String, Int) -> Unit, onDismiss: () -> Unit) {
    var prefix by remember { mutableStateOf("XARC_") }
    var startStr by remember { mutableStateOf("1") }
    val start = startStr.toIntOrNull() ?: 1
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Batch Rename (${files.size})", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = prefix, onValueChange = { prefix = it },
                        label = { Text("Prefix", color = tokens.textMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = startStr, onValueChange = { startStr = it.filter(Char::isDigit) },
                        label = { Text("Start #", color = tokens.textMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                        modifier = Modifier.weight(1f)
                    )
                }
                Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    files.take(4).forEachIndexed { idx, f ->
                        val ext = if (!f.isDirectory && f.extension.isNotEmpty()) ".${f.extension}" else ""
                        val newName = "${prefix}${f.nameWithoutExtension}_${(start + idx).toString().padStart(2, '0')}$ext"
                        Text("${f.name} → $newName", color = tokens.ok, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                    AccentPillButton(tokens = tokens, onClick = { onConfirm(prefix, start) }, modifier = Modifier.weight(1f)) {
                        Text("Apply", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun TagColorDialog(tokens: GlassTokens, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    val tags = listOf(
        "Urgent" to 0xFFFF5470L,
        "Work" to 0xFF00E5FFL,
        "Backup" to 0xFFFFC038L,
        "Saved" to 0xFF22E58BL
    )
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Color Tag", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                tags.forEach { (label, hex) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable { onPick(hex); onDismiss() }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(hex)))
                        Text(label, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                TextButton(onClick = { onPick(null); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Clear Tag", color = tokens.textMuted)
                }
            }
        }
    }
}

@Composable
fun ImagePreviewDialog(file: File, tokens: GlassTokens, onSetWallpaper: () -> Unit, onDismiss: () -> Unit) {
    var bmp by remember(file.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.absolutePath) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp, modifier = Modifier.fillMaxWidth(0.94f)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = tokens.textMain) }
                }
                val loaded = bmp
                if (loaded != null) {
                    Image(loaded, contentDescription = file.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(16.dp)))
                } else {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = tokens.accent) }
                }
                AccentPillButton(tokens = tokens, onClick = { onSetWallpaper(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Wallpaper, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Set as App Wallpaper", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun CodeEditorDialog(file: File, tokens: GlassTokens, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember(file.absolutePath) { mutableStateOf("") }
    LaunchedEffect(file.absolutePath) {
        text = withContext(Dispatchers.IO) { runCatching { file.readText().take(60_000) }.getOrDefault("") }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp, modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.80f)) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = tokens.textMain) }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = tokens.textMain),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                AccentPillButton(tokens = tokens, onClick = { onSave(text); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Changes", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun ApkInspectorDialog(
    info: ApkInfo,
    safetyReport: dev.xarchives.manager.core.ApkSafetyReport?,
    tokens: GlassTokens,
    onInstall: () -> Unit,
    onAiCheck: () -> Unit,
    onCopySha: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val verdictColor = when (safetyReport?.verdict) {
        dev.xarchives.manager.core.SafetyVerdict.SAFE -> tokens.ok
        dev.xarchives.manager.core.SafetyVerdict.CAUTION -> tokens.warn
        dev.xarchives.manager.core.SafetyVerdict.HIGH_RISK -> tokens.danger
        null -> tokens.accent
    }
    val compatColor = when (safetyReport?.updateCompat) {
        dev.xarchives.manager.core.UpdateCompat.SEAMLESS_UPDATE -> tokens.ok
        dev.xarchives.manager.core.UpdateCompat.SIGNATURE_MISMATCH,
        dev.xarchives.manager.core.UpdateCompat.DOWNGRADE -> tokens.danger
        else -> tokens.accent
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, forceSolid = true, radius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Header with SafetyLock Shield Badge
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(verdictColor.copy(alpha = 0.20f)).border(1.dp, verdictColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (safetyReport == null) {
                            CircularProgressIndicator(color = tokens.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                        } else {
                            Icon(
                                when (safetyReport.verdict) {
                                    dev.xarchives.manager.core.SafetyVerdict.SAFE -> Icons.Rounded.VerifiedUser
                                    dev.xarchives.manager.core.SafetyVerdict.CAUTION -> Icons.Rounded.GppMaybe
                                    dev.xarchives.manager.core.SafetyVerdict.HIGH_RISK -> Icons.Rounded.GppBad
                                },
                                "SafetyLock", tint = verdictColor, modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(info.appName, color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(info.packageName, color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                // SafetyLock Verdict Pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(verdictColor.copy(alpha = 0.14f))
                        .border(1.dp, verdictColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (safetyReport == null) "SafetyLock Scanning APK…" else "SafetyLock • ${safetyReport.verdict.label}",
                        color = verdictColor, fontWeight = FontWeight.Black, fontSize = 11.sp
                    )
                    if (safetyReport != null) {
                        Text("Risk ${safetyReport.riskScore}/100", color = verdictColor, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatBox("Version", "${info.versionName} (${info.versionCode})", tokens, Modifier.weight(1f))
                    StatBox("SDK", "${info.minSdk} → ${info.targetSdk}", tokens, Modifier.weight(1f))
                }

                if (safetyReport != null) {
                    // Update Compatibility Check (No Uninstall Needed!)
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(compatColor.copy(alpha = 0.11f)).border(1.dp, compatColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text("UPDATE COMPATIBILITY", color = compatColor, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
                        Text(safetyReport.updateCompat.label, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    // Signing Certificate & DEX stats
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("CERTIFICATE (${safetyReport.dexCount} DEX • ${safetyReport.nativeLibCount} libs)", color = tokens.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
                        Text(
                            if (safetyReport.isOfficialXArchives) "Official X-ARCHIVES Release Key ✓" else safetyReport.certSubject,
                            color = if (safetyReport.isOfficialXArchives) tokens.ok else if (safetyReport.isDebugCert) tokens.warn else tokens.textMain,
                            fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Cert: ${safetyReport.certSha256.take(24)}…",
                            color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp
                        )
                    }

                    // SHA-256 tap to copy
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable { onCopySha(safetyReport.apkSha256) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("APK SHA-256 (Tap to copy)", color = tokens.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Black)
                            Text(safetyReport.apkSha256.take(36) + "…", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }
                        Icon(Icons.Rounded.ContentCopy, "Copy SHA-256", tint = tokens.accent, modifier = Modifier.size(16.dp))
                    }

                    if (safetyReport.notes.isNotEmpty()) {
                        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            safetyReport.notes.forEach { n ->
                                Text("• $n", color = tokens.textMain, fontSize = 11.sp, lineHeight = 15.sp)
                            }
                        }
                    }

                    if (safetyReport.flaggedPermissions.isNotEmpty()) {
                        Text("Flagged Permissions (${safetyReport.flaggedPermissions.size})", color = tokens.warn, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            safetyReport.flaggedPermissions.forEach { (perm, reason) ->
                                Text("$perm — $reason", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            }
                        }
                    }
                } else {
                    Text("Checking signature, update compatibility, permissions & SHA-256 locally…", color = tokens.textMuted, fontSize = 11.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onDismiss(); onAiCheck() }, modifier = Modifier.weight(1f)) {
                        Text("AI Check", color = tokens.accent, fontWeight = FontWeight.Bold)
                    }
                    AccentPillButton(tokens = tokens, onClick = { onDismiss(); onInstall() }, modifier = Modifier.weight(1.5f)) {
                        Text(
                            if (safetyReport?.verdict == dev.xarchives.manager.core.SafetyVerdict.HIGH_RISK) "Install Anyway" else "Install APK",
                            color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, tokens: GlassTokens, modifier: Modifier) {
    Column(modifier = modifier.clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).padding(10.dp)) {
        Text(label, color = tokens.textMuted, fontSize = 11.sp)
        Text(value, color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun FileInfoDialog(entry: FileEntry, sha256: String, md5: String, tokens: GlassTokens, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(entry.name, color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(entry.path, color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatBox("Size", if (entry.isDirectory) "${entry.childCount} items" else FormatUtils.formatBytes(entry.sizeBytes), tokens, Modifier.weight(1f))
                    StatBox("Permissions", entry.permissions, tokens, Modifier.weight(1f))
                }
                if (!entry.isDirectory) {
                    StatBox("MD5", md5, tokens, Modifier.fillMaxWidth())
                    StatBox("SHA-256", sha256, tokens, Modifier.fillMaxWidth())
                }
                AccentPillButton(tokens = tokens, onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Close", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AiReportDialog(report: AiFileReport, tokens: GlassTokens, onDismiss: () -> Unit) {
    val badgeColor = when (report.badgeTone) {
        "warn" -> tokens.warn
        "safe" -> tokens.ok
        else -> tokens.accent
    }
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                        Text("Offline AI Report", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                    Box(Modifier.clip(RoundedCornerShape(999.dp)).background(badgeColor.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                        Text(report.badge, color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(report.fileName, color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                report.notes.forEach { n ->
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).padding(10.dp)) {
                        Text(n, color = tokens.textMain, fontSize = 12.sp)
                    }
                }
                Text("Analyzed 100% locally • Zero data uploaded", color = tokens.ok, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                AccentPillButton(tokens = tokens, onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Done", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
