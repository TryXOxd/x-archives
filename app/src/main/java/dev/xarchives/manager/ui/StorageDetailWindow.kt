package dev.xarchives.manager.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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

/**
 * Dedicated separate FULL-SCREEN Storage Analyzer Window!
 * Displays exact files inside any storage category (Videos, Photos, Audio, Archives, APKs, Docs, Other, or All)
 * strictly sorted Largest -> Smallest by default, with % share bars, search, open, rename, share, details & delete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StorageDetailWindow(
    category: StorageCategoryType,
    items: List<FileEntry>,
    isLoading: Boolean,
    settings: AppSettings,
    tokens: GlassTokens,
    onOpenFile: (FileEntry) -> Unit,
    onAction: (FileEntry) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(0) } // 0=Largest, 1=Smallest, 2=Name, 3=Newest

    val totalCatBytes = remember(items) { items.sumOf { it.sizeBytes }.coerceAtLeast(1L) }
    val filtered = remember(items, query, sortMode) {
        val base = if (query.isBlank()) items else items.filter {
            it.name.contains(query, ignoreCase = true) || it.path.contains(query, ignoreCase = true)
        }
        when (sortMode) {
            1 -> base.sortedBy { it.sizeBytes }
            2 -> base.sortedBy { it.name.lowercase() }
            3 -> base.sortedByDescending { it.lastModified }
            else -> base.sortedByDescending { it.sizeBytes }
        }
    }

    val accentColor = when (category) {
        StorageCategoryType.VIDEOS -> Color(0xFFFF6584)
        StorageCategoryType.PHOTOS -> Color(0xFF60C4FF)
        StorageCategoryType.AUDIO -> Color(0xFF00E5FF)
        StorageCategoryType.ARCHIVES -> Color(0xFFFFC038)
        StorageCategoryType.APKS -> Color(0xFF22E58B)
        StorageCategoryType.DOCS -> Color(0xFFA78BFA)
        StorageCategoryType.OTHER -> Color(0xFF94A3B8)
        StorageCategoryType.ALL_LARGEST -> tokens.accent
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ProvideWallpaperOptics(settings = settings, modifier = Modifier.fillMaxSize()) {
            WallpaperBackdrop(settings = settings)
            Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                // Top Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.xSurface(tokens, radius = 999.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(category.label, color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        Text(
                            "${items.size} file(s) • ${FormatUtils.formatBytes(items.sumOf { it.sizeBytes })} • Largest first",
                            color = accentColor, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    val sortLabel = listOf("Largest", "Smallest", "Name", "Newest")[sortMode]
                    Text(
                        sortLabel,
                        color = tokens.onAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(tokens.accent)
                            .clickable { sortMode = (sortMode + 1) % 4 }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                // Summary Strip + Search (recessed well in Plastic!)
                GlassCard(tokens = tokens, inset = settings.glassStyle == GlassStyle.PLASTIC, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search inside ${category.label}…", color = tokens.textMuted, fontSize = 12.sp) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = accentColor, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, null, tint = tokens.textMuted, modifier = Modifier.size(16.dp))
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedTextColor = tokens.textMain,
                            unfocusedTextColor = tokens.textMain
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (isLoading) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = accentColor)
                            Text("Scanning exact file sizes…", color = tokens.textMuted, fontSize = 12.sp)
                        }
                    }
                } else if (filtered.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No files in ${category.label}", color = tokens.textMuted, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 28.dp)
                    ) {
                        itemsIndexed(filtered, key = { _, e -> e.path }) { idx, entry ->
                            val sharePct = (entry.sizeBytes.toFloat() / totalCatBytes.toFloat()).coerceIn(0f, 1f)
                            val pctText = if (sharePct < 0.01f && entry.sizeBytes > 0L) "<1%" else "${(sharePct * 100).toInt()}%"
                            val trackColor = if (tokens.glassStyle == GlassStyle.PLASTIC) Color(tokens.plasticFinish.shadowHex).copy(alpha = 0.28f)
                                else Color.White.copy(alpha = if (tokens.isLight) 0.28f else 0.14f)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidPress(tokens.pressBounce, 0.98f)
                                    .xSurface(tokens, radius = tokens.radiusSm)
                                    .combinedClickable(
                                        onClick = { onOpenFile(entry) },
                                        onLongClick = { onAction(entry) }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Rank Pill (#1, #2...)
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (idx < 3 && sortMode == 0) accentColor.copy(alpha = 0.24f) else tokens.glassSoft)
                                        .padding(horizontal = 5.dp, vertical = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "#${idx + 1}",
                                        color = if (idx < 3 && sortMode == 0) accentColor else tokens.textMuted,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 10.sp
                                    )
                                }
                                ThumbnailOrIcon(entry, settings.iconPack, settings.folderTint, accentColor, settings.showThumbnails, 42.dp)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    NameGlassPill(tokens, settings.nameStyle) {
                                        Text(entry.name, color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            entry.file.parentFile?.name ?: "/",
                                            color = tokens.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "${FormatUtils.formatBytes(entry.sizeBytes)} • $pctText",
                                            color = accentColor, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp
                                        )
                                    }
                                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(trackColor)) {
                                        Box(Modifier.fillMaxWidth(sharePct.coerceAtLeast(0.02f)).fillMaxHeight().clip(CircleShape).background(accentColor))
                                    }
                                }
                                IconButton(onClick = { onAction(entry) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.MoreVert, "Actions", tint = tokens.textMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
