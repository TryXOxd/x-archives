package dev.xarchives.manager.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.data.ExtractMode
import java.io.File

/**
 * Single & Batch Multiple Archive Extraction Dialog!
 * Choose: Separate folder per archive | All into one custom folder | Extract right here
 */
@Composable
fun ExtractOptionsDialog(
    archives: List<File>,
    tokens: GlassTokens,
    onStartExtract: (mode: ExtractMode, singleFolderName: String, password: String?, deleteAfter: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val isBatch = archives.size > 1
    var mode by remember { mutableStateOf(if (isBatch) ExtractMode.SEPARATE_FOLDERS else ExtractMode.SEPARATE_FOLDERS) }
    var folderName by remember {
        mutableStateOf(
            if (isBatch) "Extracted_${archives.size}_Archives"
            else archives.firstOrNull()?.name
                ?.removeSuffix(".tar.gz")?.removeSuffix(".tar.bz2")?.removeSuffix(".tar.xz")
                ?.substringBeforeLast('.') ?: "Extracted"
        )
    }
    var password by remember { mutableStateOf("") }
    var deleteAfter by remember { mutableStateOf(false) }
    val totalBytes = remember(archives) { archives.sumOf { it.length() } }

    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, forceSolid = true, radius = 28.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(20.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(tokens.warn.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Rounded.Unarchive, "Extract", tint = tokens.warn, modifier = Modifier.size(22.dp)) }
                        Column {
                            Text(
                                if (isBatch) "Extract ${archives.size} Archives" else "Extract Archive",
                                color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 17.sp
                            )
                            Text(FormatUtils.formatBytes(totalBytes), color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = tokens.textMuted)
                    }
                }

                // Selected Archive Preview Box
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tokens.glassSoft).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    archives.take(4).forEach { f ->
                        Text("• ${f.name} (${FormatUtils.formatBytes(f.length())})", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (archives.size > 4) {
                        Text("+ ${archives.size - 4} more archive(s)", color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text("EXTRACTION DESTINATION", color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)

                ExtractModeCard(
                    title = if (isBatch) "Separate Folder for Each" else "Create Subfolder",
                    sub = if (isBatch) "Makes one folder per archive (archive1/, archive2/…)" else "Extracts cleanly into a folder named after archive",
                    icon = Icons.Rounded.CreateNewFolder,
                    selected = mode == ExtractMode.SEPARATE_FOLDERS,
                    tokens = tokens
                ) { mode = ExtractMode.SEPARATE_FOLDERS }

                ExtractModeCard(
                    title = "All Into One Folder",
                    sub = if (isBatch) "Merges all ${archives.size} archives' files inside one single folder" else "Extract into a custom named folder",
                    icon = Icons.Rounded.FolderCopy,
                    selected = mode == ExtractMode.SINGLE_FOLDER,
                    tokens = tokens
                ) { mode = ExtractMode.SINGLE_FOLDER }

                ExtractModeCard(
                    title = "Extract Right Here",
                    sub = "Unpack files directly inside the current folder",
                    icon = Icons.Rounded.DriveFileMove,
                    selected = mode == ExtractMode.CURRENT_DIR,
                    tokens = tokens
                ) { mode = ExtractMode.CURRENT_DIR }

                AnimatedVisibility(visible = mode == ExtractMode.SINGLE_FOLDER) {
                    OutlinedTextField(
                        value = folderName,
                        onValueChange = { folderName = it },
                        label = { Text("Folder name", color = tokens.textMuted, fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val has7z = remember(archives) { archives.any { it.name.lowercase().endsWith(".7z") } }
                if (has7z) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (optional, for .7z)", color = tokens.textMuted, fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable { deleteAfter = !deleteAfter }.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Move archives to Trash after extract", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("Only deletes archives that finish with 0 errors", color = tokens.textMuted, fontSize = 10.sp)
                    }
                    Switch(checked = deleteAfter, onCheckedChange = { deleteAfter = it })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(0.9f)) {
                        Text("Cancel", color = tokens.textMuted, fontWeight = FontWeight.Bold)
                    }
                    AccentPillButton(
                        tokens = tokens,
                        onClick = {
                            onStartExtract(mode, folderName.trim().ifBlank { "Extracted" }, password.takeIf { it.isNotBlank() }, deleteAfter)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1.6f)
                    ) {
                        Icon(Icons.Rounded.Unarchive, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isBatch) "Extract All (${archives.size})" else "Extract Now", color = tokens.onAccent, fontWeight = FontWeight.Black, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtractModeCard(
    title: String,
    sub: String,
    icon: ImageVector,
    selected: Boolean,
    tokens: GlassTokens,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidPress(tokens.pressBounce, 0.96f)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) tokens.accent.copy(alpha = 0.18f) else tokens.glassSoft)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) tokens.accent else tokens.borderSoft, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, title, tint = if (selected) tokens.accent else tokens.textMuted, modifier = Modifier.size(21.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(sub, color = tokens.textMuted, fontSize = 10.sp, lineHeight = 14.sp)
        }
        if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
    }
}
