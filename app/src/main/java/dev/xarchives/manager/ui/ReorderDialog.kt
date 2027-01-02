package dev.xarchives.manager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.xarchives.manager.data.AppSettings
import dev.xarchives.manager.data.SortField

/**
 * Dedicated aesthetic Reorder & Sort menu — permanently saved in SettingsStore!
 */
@Composable
fun ReorderDialog(
    settings: AppSettings,
    tokens: GlassTokens,
    onApply: (sortField: SortField, ascending: Boolean, foldersFirst: Boolean, sortCategories: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var field by remember { mutableStateOf(settings.sortField) }
    var asc by remember { mutableStateOf(settings.sortAscending) }
    var foldersFirst by remember { mutableStateOf(settings.foldersFirst) }
    var sortCats by remember { mutableStateOf(settings.sortCategories) }

    val ascLabel = when (field) {
        SortField.NAME -> "A → Z"
        SortField.SIZE -> "Smallest"
        SortField.DATE -> "Oldest"
        SortField.TYPE -> "A → Z"
    }
    val descLabel = when (field) {
        SortField.NAME -> "Z → A"
        SortField.SIZE -> "Largest"
        SortField.DATE -> "Newest"
        SortField.TYPE -> "Z → A"
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassCard(tokens = tokens, forceSolid = true, radius = 28.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(tokens.accent.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Rounded.SwapVert, "Reorder", tint = tokens.accent, modifier = Modifier.size(22.dp)) }
                        Column {
                            Text("Reorder Files", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 17.sp)
                            Text("Saved permanently across restarts", color = tokens.textMuted, fontSize = 11.sp)
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Close", tint = tokens.textMuted)
                    }
                }

                // 2x2 Visual Sort Field Cards
                Text("SORT BY", color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                val items = listOf(
                    Triple(SortField.NAME, "Name", Icons.Rounded.SortByAlpha),
                    Triple(SortField.DATE, "Date", Icons.Rounded.Schedule),
                    Triple(SortField.SIZE, "Size", Icons.Rounded.DataUsage),
                    Triple(SortField.TYPE, "Type", Icons.Rounded.Category)
                )
                items.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (sf, lbl, ico) ->
                            val act = field == sf
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .liquidPress(tokens.pressBounce, 0.94f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (act) tokens.accent.copy(alpha = 0.22f) else tokens.glassSoft)
                                    .border(if (act) 1.5.dp else 1.dp, if (act) tokens.accent else tokens.borderSoft, RoundedCornerShape(16.dp))
                                    .clickable { field = sf }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(ico, lbl, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(19.dp))
                                Text(lbl, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                if (act) Icon(Icons.Rounded.CheckCircle, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Direction Pill Toggle
                Text("ORDER DIRECTION", color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DirectionCard(ascLabel, Icons.Rounded.ArrowUpward, asc, tokens, Modifier.weight(1f)) { asc = true }
                    DirectionCard(descLabel, Icons.Rounded.ArrowDownward, !asc, tokens, Modifier.weight(1f)) { asc = false }
                }

                // Persistent Toggles
                ReorderToggle("Keep Folders on Top", "Always show directories before files", foldersFirst, tokens) { foldersFirst = it }
                ReorderToggle("Apply to Category Tabs", "Keep same order in Videos, Photos, Archives, etc.", sortCats, tokens) { sortCats = it }

                // Action Row
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            field = SortField.NAME; asc = true; foldersFirst = true; sortCats = true
                        },
                        modifier = Modifier.weight(0.9f)
                    ) { Text("Reset", color = tokens.textMuted, fontWeight = FontWeight.Bold) }
                    AccentPillButton(
                        tokens = tokens,
                        onClick = {
                            onApply(field, asc, foldersFirst, sortCats)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1.6f)
                    ) {
                        Icon(Icons.Rounded.Check, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save Order", color = tokens.onAccent, fontWeight = FontWeight.Black, fontSize = 13.sp)
                    }
                }

                Text(
                    "Active: ${field.label} • ${if (asc) ascLabel else descLabel}${if (foldersFirst) " • Folders First" else ""}",
                    color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DirectionCard(label: String, icon: ImageVector, selected: Boolean, tokens: GlassTokens, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .liquidPress(tokens.pressBounce, 0.94f)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) tokens.accent else tokens.glassSoft)
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.45f) else tokens.borderSoft, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = if (selected) tokens.onAccent else tokens.textMain, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = if (selected) tokens.onAccent else tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun ReorderToggle(title: String, sub: String, checked: Boolean, tokens: GlassTokens, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.glassSoft)
            .clickable { onChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(sub, color = tokens.textMuted, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
