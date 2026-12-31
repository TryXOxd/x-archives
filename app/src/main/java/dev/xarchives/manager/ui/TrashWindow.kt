package dev.xarchives.manager.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.data.*
import java.io.File

/**
 * Dedicated full-screen Recycle Bin window (moved out of bottom navigation!).
 * Supports: Tap to preview/open file directly from Trash, Multi-Select,
 * Select All, Restore Selected, Delete Selected Permanently, Restore All & Empty Trash!
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrashWindow(
    items: List<TrashEntry>,
    settings: AppSettings,
    tokens: GlassTokens,
    onPreviewItem: (TrashEntry) -> Unit,
    onRestoreItems: (List<TrashEntry>) -> Unit,
    onDeletePermanently: (List<TrashEntry>) -> Unit,
    onClose: () -> Unit
) {
    var selectedIds by remember(items) { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDeleteList by remember { mutableStateOf<List<TrashEntry>?>(null) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize()) {
            WallpaperBackdrop(settings = settings)
            Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.clip(CircleShape).background(tokens.glassBg)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Recycle Bin", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 19.sp)
                        Text(
                            "${items.size} item(s) • ${FormatUtils.formatBytes(items.sumOf { it.sizeBytes })} • Tap to preview",
                            color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp
                        )
                    }
                    if (items.isNotEmpty()) {
                        val allSelected = selectedIds.size == items.size
                        Text(
                            if (allSelected) "Clear" else "Select All",
                            color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(tokens.glassBg).border(1.dp, tokens.borderSoft, CircleShape).clickable {
                                selectedIds = if (allSelected) emptySet() else items.map { it.id }.toSet()
                            }.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                // Quick Bulk Action Card (when nothing selected & Trash has items)
                AnimatedVisibility(visible = items.isNotEmpty() && selectedIds.isEmpty()) {
                    GlassCard(tokens = tokens, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Long-press or tap circle to pick items", color = tokens.textMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { onRestoreItems(items) }) { Text("Restore All", color = tokens.ok, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                                TextButton(onClick = { confirmDeleteList = items }) { Text("Empty", color = tokens.danger, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                            }
                        }
                    }
                }

                if (items.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(72.dp).clip(CircleShape).background(tokens.ok.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = tokens.ok, modifier = Modifier.size(34.dp))
                            }
                            Text("Recycle Bin is spotless", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Deleted files stay safe here until emptied", color = tokens.textMuted, fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(settings.itemGapDp.dp),
                        contentPadding = PaddingValues(bottom = 100.dp)
                    ) {
                        items(items, key = { it.id }) { t ->
                            val sel = selectedIds.contains(t.id)
                            val fake = FileEntry(File(t.trashedFilePath), t.originalName, t.originalPath, t.isDirectory, t.sizeBytes, t.deletedAt, File(t.originalName).extension.lowercase())
                            GlassCard(
                                tokens = tokens,
                                radius = tokens.radiusSm,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidPress(enabled = tokens.pressBounce, scaleDown = 0.98f)
                                    .border(if (sel) 1.5.dp else 0.dp, if (sel) tokens.accent else Color.Transparent, RoundedCornerShape(tokens.radiusSm))
                                    .combinedClickable(
                                        onClick = {
                                            if (selectedIds.isNotEmpty()) {
                                                selectedIds = if (sel) selectedIds - t.id else selectedIds + t.id
                                            } else {
                                                onPreviewItem(t) // Open & preview directly from Trash!
                                            }
                                        },
                                        onLongClick = { selectedIds = if (sel) selectedIds - t.id else selectedIds + t.id }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Select checkbox circle
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(if (sel) tokens.accent else tokens.glassSoft)
                                            .border(1.5.dp, if (sel) Color.White else tokens.border, CircleShape)
                                            .clickable { selectedIds = if (sel) selectedIds - t.id else selectedIds + t.id },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sel) Icon(Icons.Rounded.Check, "Selected", tint = tokens.onAccent, modifier = Modifier.size(14.dp))
                                    }
                                    ThumbnailOrIcon(fake, settings.iconPack, settings.folderTint, tokens.accent, settings.showThumbnails, 40.dp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        NameGlassPill(tokens, settings.nameStyle) {
                                            Text(t.originalName, color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("${FormatUtils.formatBytes(t.sizeBytes)} • ${FormatUtils.timeAgo(t.deletedAt)}", color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                    }
                                    IconButton(onClick = { onPreviewItem(t) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.Visibility, "Preview", tint = tokens.accent, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Multi-Select Floating Action Bar
                AnimatedVisibility(visible = selectedIds.isNotEmpty(), enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
                    val chosen = items.filter { selectedIds.contains(it.id) }
                    GlassCard(tokens = tokens, popup = true, radius = 24.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${chosen.size} selected", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AccentPillButton(tokens = tokens, onClick = {
                                    onRestoreItems(chosen)
                                    selectedIds = emptySet()
                                }) {
                                    Icon(Icons.Rounded.RestoreFromTrash, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Restore", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(tokens.radiusSm))
                                        .background(tokens.danger.copy(alpha = 0.22f))
                                        .border(1.dp, tokens.danger, RoundedCornerShape(tokens.radiusSm))
                                        .clickable { confirmDeleteList = chosen }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteForever, null, tint = tokens.danger, modifier = Modifier.size(15.dp))
                                    Text("Delete", color = tokens.danger, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDeleteList?.let { targets ->
        Dialog(onDismissRequest = { confirmDeleteList = null }) {
            GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Delete Permanently?", color = tokens.danger, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text("This will permanently remove ${targets.size} item(s) (${FormatUtils.formatBytes(targets.sumOf { it.sizeBytes })}). This cannot be undone.", color = tokens.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { confirmDeleteList = null }, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                        Row(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.danger).clickable {
                                onDeletePermanently(targets)
                                selectedIds = selectedIds - targets.map { it.id }.toSet()
                                confirmDeleteList = null
                            }.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center
                        ) { Text("Delete Forever", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}
