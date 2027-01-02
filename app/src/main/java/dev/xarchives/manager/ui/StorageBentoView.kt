package dev.xarchives.manager.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.data.*
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class BentoSeg(
    val type: StorageCategoryType,
    val label: String,
    val bytes: Long,
    val count: Int,
    val color: Color,
    val icon: ImageVector
)

data class CleanCelebrationState(
    val title: String,
    val subtitle: String,
    val bytesFreed: Long,
    val itemsCleaned: Int,
    val accent: Color
)

/**
 * Flagship Bento Liquid-Glass Storage Cockpit for X-ARCHIVES v5.0.0-liquid!
 */
@Composable
fun StorageBentoView(
    settings: AppSettings,
    tokens: GlassTokens,
    stats: StorageStats?,
    dupGroups: List<DuplicateGroup>,
    onOpenCategoryWindow: (StorageCategoryType) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    onCleanCache: () -> Unit,
    onCleanDuplicates: () -> Unit,
    onTrashLarge: (FileEntry) -> Unit
) {
    if (stats == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = tokens.accent, strokeWidth = 3.dp)
                Text("Analyzing storage rings…", color = tokens.textMuted, fontFamily = tokens.fontFamily, fontSize = 12.sp)
            }
        }
        return
    }

    val segs = remember(stats) {
        listOf(
            BentoSeg(StorageCategoryType.VIDEOS, "Videos", stats.videosBytes, stats.videosCount, Color(0xFFFF5C8A), Icons.Rounded.Movie),
            BentoSeg(StorageCategoryType.PHOTOS, "Photos", stats.imagesBytes, stats.imagesCount, Color(0xFF38BDF8), Icons.Rounded.PhotoLibrary),
            BentoSeg(StorageCategoryType.AUDIO, "Audio", stats.audioBytes, stats.audioCount, Color(0xFF00E5FF), Icons.Rounded.GraphicEq),
            BentoSeg(StorageCategoryType.ARCHIVES, "Archives", stats.archivesBytes, stats.archivesCount, Color(0xFFFFC038), Icons.Rounded.FolderZip),
            BentoSeg(StorageCategoryType.APKS, "APKs", stats.apksBytes, stats.apksCount, Color(0xFF22E58B), Icons.Rounded.Android),
            BentoSeg(StorageCategoryType.DOCS, "Documents", stats.docsBytes, stats.docsCount, Color(0xFFA78BFA), Icons.Rounded.Description),
            BentoSeg(StorageCategoryType.OTHER, "Other Files", stats.otherBytes, stats.otherCount, Color(0xFF94A3B8), Icons.Rounded.Category)
        )
    }
    val totalCatBytes = segs.sumOf { it.bytes }.coerceAtLeast(1L)
    val targetUsedFrac = (stats.usedBytes.toFloat() / stats.totalBytes.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val dupWasted = dupGroups.sumOf { it.sizeBytes * (it.files.size - 1) }

    // Smooth entry sweep animation for concentric ring + percentage counter
    var entered by remember(stats.usedBytes) { mutableStateOf(false) }
    LaunchedEffect(stats.usedBytes) { entered = true }
    val ringProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
        label = "storageRingSweep"
    )
    val usedPctAnimated = (targetUsedFrac * ringProgress * 100f).toInt()

    // Subtle breathing aura inside the gauge core
    val inf = rememberInfiniteTransition(label = "gaugePulse")
    val pulse by inf.animateFloat(
        initialValue = 0.88f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseScale"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. HERO COCKPIT CARD — Multi-Ring Concentric Gauge + Total/Used/Free Pills + Segmented Bar
        item {
            GlassCard(tokens = tokens, popup = true, radius = tokens.radius + 4.dp) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("STORAGE COCKPIT", color = tokens.accent, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                            Text("Liquid Breakdown", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 19.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(tokens.ok.copy(alpha = 0.16f))
                                .border(1.dp, tokens.ok.copy(alpha = 0.45f), CircleShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("${FormatUtils.formatBytes(stats.freeBytes)} Free", color = tokens.ok, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Concentric Dual-Ring Animated Gauge
                        Box(modifier = Modifier.size(146.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val padOuter = 12f
                                val outerStroke = 18f
                                val innerInset = 36f
                                val innerStroke = 12f
                                val outerSize = Size(size.width - padOuter * 2, size.height - padOuter * 2)
                                val innerSize = Size(size.width - innerInset * 2, size.height - innerInset * 2)

                                // Soft ambient core halo
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        listOf(tokens.accent.copy(alpha = 0.24f), Color.Transparent),
                                        center = center,
                                        radius = (size.minDimension * 0.40f) * pulse
                                    ),
                                    radius = (size.minDimension * 0.40f) * pulse,
                                    center = center
                                )

                                val trackColor = if (tokens.glassStyle == GlassStyle.PLASTIC) Color(tokens.plasticFinish.shadowHex).copy(alpha = if (tokens.plasticFinish.isLight) 0.30f else 0.45f)
                                    else Color.White.copy(alpha = if (tokens.isLight) 0.32f else 0.14f)
                                // Outer track
                                drawArc(
                                    trackColor,
                                    0f, 360f, false,
                                    topLeft = Offset(padOuter, padOuter), size = outerSize,
                                    style = Stroke(outerStroke, cap = StrokeCap.Round)
                                )
                                // Outer multi-category segmented ring
                                var start = -90f
                                segs.filter { it.bytes > 0L }.forEach { seg ->
                                    val fullSweep = (seg.bytes.toFloat() / totalCatBytes) * 360f
                                    val drawSweep = (fullSweep * ringProgress - 3f).coerceAtLeast(0f)
                                    if (drawSweep > 0.6f) {
                                        drawArc(
                                            color = seg.color,
                                            startAngle = start,
                                            sweepAngle = drawSweep,
                                            useCenter = false,
                                            topLeft = Offset(padOuter, padOuter),
                                            size = outerSize,
                                            style = Stroke(outerStroke, cap = StrokeCap.Round)
                                        )
                                    }
                                    start += fullSweep
                                }

                                // Inner total-usage track
                                drawArc(
                                    trackColor.copy(alpha = trackColor.alpha * 0.8f),
                                    0f, 360f, false,
                                    topLeft = Offset(innerInset, innerInset), size = innerSize,
                                    style = Stroke(innerStroke, cap = StrokeCap.Round)
                                )
                                // Inner glowing gradient sweep
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        listOf(tokens.accent, Color(0xFF8B5CF6), tokens.ok, tokens.accent)
                                    ),
                                    startAngle = -90f,
                                    sweepAngle = (targetUsedFrac * 360f * ringProgress).coerceAtLeast(4f),
                                    useCenter = false,
                                    topLeft = Offset(innerInset, innerInset),
                                    size = innerSize,
                                    style = Stroke(innerStroke, cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$usedPctAnimated%", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 26.sp)
                                Text("USED", color = tokens.accent, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                            }
                        }

                        // Compact Metric Stack
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StorageStatChip("TOTAL", FormatUtils.formatBytes(stats.totalBytes), tokens.textMain, tokens)
                            StorageStatChip("USED", FormatUtils.formatBytes(stats.usedBytes), tokens.accent, tokens)
                            StorageStatChip("FREE", FormatUtils.formatBytes(stats.freeBytes), tokens.ok, tokens)
                        }
                    }

                    // Segmented Horizontal Proportion Pill Bar (recessed tray in Plastic!)
                    Row(
                        modifier = Modifier.fillMaxWidth().height(10.dp).xSurface(tokens, radius = 999.dp, inset = true).padding(1.5.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        segs.filter { it.bytes > 0L }.forEach { seg ->
                            val wt = ((seg.bytes.toFloat() / totalCatBytes) * ringProgress).coerceAtLeast(0.015f)
                            Box(modifier = Modifier.weight(wt).fillMaxHeight().clip(CircleShape).background(seg.color))
                        }
                    }
                }
            }
        }

        // 2. ANIMATED PURGE TRIGGERS — Clean Cache & Clean Duplicates side-by-side Bento Row
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassCard(
                    tokens = tokens, radius = tokens.radius,
                    modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f).clickable(onClick = onCleanCache)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(
                                Brush.linearGradient(listOf(tokens.accent.copy(alpha = 0.36f), tokens.ok.copy(alpha = 0.24f)))
                            ).border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CleaningServices, "Clean Cache", tint = tokens.accent, modifier = Modifier.size(21.dp))
                        }
                        Column {
                            Text("Clean Cache", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            Text(FormatUtils.formatBytes(stats.cacheBytes), color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        Text("Tap for purge →", color = tokens.textMuted, fontSize = 10.sp)
                    }
                }

                GlassCard(
                    tokens = tokens, radius = tokens.radius,
                    modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.94f).clickable(enabled = dupGroups.isNotEmpty(), onClick = onCleanDuplicates)
                ) {
                    val dupColor = if (dupWasted > 0L) tokens.warn else tokens.ok
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(
                                Brush.linearGradient(listOf(dupColor.copy(alpha = 0.34f), dupColor.copy(alpha = 0.14f)))
                            ).border(1.dp, dupColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(if (dupGroups.isEmpty()) Icons.Rounded.Verified else Icons.Rounded.FileCopy, "Duplicates", tint = dupColor, modifier = Modifier.size(21.dp))
                        }
                        Column {
                            Text("Duplicates", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            Text(
                                if (dupWasted > 0L) "${dupGroups.size} grp • ${FormatUtils.formatBytes(dupWasted)}" else "All spotless ✓",
                                color = dupColor, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(if (dupGroups.isNotEmpty()) "Move extras to Trash →" else "Zero dupes found", color = tokens.textMuted, fontSize = 10.sp)
                    }
                }
            }
        }

        // 3. DEDICATED LARGEST-FIRST BANNER
        item {
            GlassCard(
                tokens = tokens, radius = tokens.radius,
                modifier = Modifier.fillMaxWidth().liquidPress(tokens.pressBounce, 0.97f).clickable { onOpenCategoryWindow(StorageCategoryType.ALL_LARGEST) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(
                            Brush.linearGradient(listOf(Color(0xFFFF5C8A).copy(alpha = 0.40f), tokens.accent.copy(alpha = 0.25f)))
                        ).border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.RocketLaunch, null, tint = tokens.textMain, modifier = Modifier.size(20.dp)) }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Space Hogs • Largest First", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 14.sp)
                        Text("Open full ranked explorer (biggest → smallest)", color = tokens.textMuted, fontSize = 11.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = tokens.accent)
                }
            }
        }

        // 4. 2-COLUMN BENTO CATEGORY GRID (All 7 Exact Categories)
        item {
            Text(
                "CATEGORIES • TAP TO INSPECT",
                color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp)
            )
        }
        val rows = segs.chunked(2)
        itemsIndexed(rows) { _, rowPair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowPair.forEach { seg ->
                    val frac = (seg.bytes.toFloat() / totalCatBytes).coerceIn(0f, 1f)
                    val pctLbl = if (seg.bytes > 0L && frac < 0.01f) "<1%" else "${(frac * 100).toInt()}%"
                    GlassCard(
                        tokens = tokens, radius = tokens.radiusSm + 4.dp,
                        modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.95f).clickable { onOpenCategoryWindow(seg.type) }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                Box(
                                    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(seg.color.copy(alpha = 0.22f)).border(1.dp, seg.color.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) { Icon(seg.icon, seg.label, tint = seg.color, modifier = Modifier.size(19.dp)) }
                                Box(
                                    Modifier.clip(CircleShape).background(seg.color.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp)
                                ) { Text(pctLbl, color = seg.color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 10.sp) }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(seg.label, color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${FormatUtils.formatBytes(seg.bytes)} • ${seg.count}", color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            val catTrack = if (tokens.glassStyle == GlassStyle.PLASTIC) Color(tokens.plasticFinish.shadowHex).copy(alpha = 0.28f)
                                else Color.White.copy(alpha = if (tokens.isLight) 0.30f else 0.12f)
                            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(catTrack)) {
                                Box(Modifier.fillMaxWidth(if (seg.bytes > 0L) (frac * ringProgress).coerceAtLeast(0.04f) else 0f).fillMaxHeight().clip(CircleShape).background(seg.color))
                            }
                        }
                    }
                }
                if (rowPair.size == 1) {
                    // Fill slot neatly with "All Files Ranked" quick card
                    GlassCard(
                        tokens = tokens, radius = tokens.radiusSm + 4.dp,
                        modifier = Modifier.weight(1f).liquidPress(tokens.pressBounce, 0.95f).clickable { onOpenCategoryWindow(StorageCategoryType.ALL_LARGEST) }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Box(
                                Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(tokens.accent.copy(alpha = 0.20f)).border(1.dp, tokens.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Rounded.AutoGraph, "All Largest", tint = tokens.accent, modifier = Modifier.size(19.dp)) }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Top Space Hogs", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("View all ranked →", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(tokens.accent.copy(alpha = 0.35f)))
                        }
                    }
                }
            }
        }

        // 5. HORIZONTAL SPACE HOGS SHOWCASE STRIP
        if (stats.largeFiles.isNotEmpty()) {
            item {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("HEAVIEST FILES", color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                    Text("See All →", color = tokens.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpenCategoryWindow(StorageCategoryType.ALL_LARGEST) })
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 6.dp)) {
                    itemsIndexed(stats.largeFiles.take(10), key = { _, f -> f.path }) { idx, f ->
                        GlassCard(
                            tokens = tokens, radius = tokens.radiusSm + 4.dp,
                            modifier = Modifier.width(154.dp).liquidPress(tokens.pressBounce, 0.95f).clickable { onOpenFile(f) }
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                                    ThumbnailOrIcon(f, settings.iconPack, settings.folderTint, tokens.accent, settings.showThumbnails, 42.dp)
                                    Box(Modifier.clip(CircleShape).background(tokens.accent.copy(alpha = 0.22f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                        Text("#${idx + 1}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 9.sp)
                                    }
                                }
                                Text(f.name, color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 32.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(FormatUtils.formatBytes(f.sizeBytes), color = tokens.warn, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
                                    IconButton(onClick = { onTrashLarge(f) }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, "Trash", tint = tokens.danger, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageStatChip(label: String, value: String, color: Color, tokens: GlassTokens) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .xSurface(tokens, radius = 12.dp, inset = true)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = tokens.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp)
        Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
    }
}

/**
 * Crazy Liquid Glass Storage Clean Celebration Overlay!
 * Swirling vortex arcs • Expanding shockwave ripples • Rising bubbles • Rolling bytes counter • Checkmark burst!
 */
@Composable
fun StorageCleanCelebrationOverlay(
    state: CleanCelebrationState,
    tokens: GlassTokens,
    onDone: () -> Unit
) {
    var progress by remember(state) { mutableStateOf(0f) }
    var showCheck by remember(state) { mutableStateOf(false) }

    val animProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
        label = "cleanSweep"
    )
    val inf = rememberInfiniteTransition(label = "cleanSwirl")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "cleanSpin")
    val ripple by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "cleanRipple")

    LaunchedEffect(state) {
        progress = 1f
        delay(1220)
        showCheck = true
        delay(1350)
        onDone()
    }

    val liveBytes = (state.bytesFreed * animProgress).toLong()
    val checkScale by animateFloatAsState(
        targetValue = if (showCheck) 1f else 0.1f,
        animationSpec = spring(dampingRatio = 0.44f, stiffness = 360f),
        label = "checkBurst"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDone),
        contentAlignment = Alignment.Center
    ) {
        // Rising translucent liquid bubbles behind card
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            for (i in 0 until 20) {
                val seed = (i * 197 + 31) % 100 / 100f
                val bx = w * (0.08f + seed * 0.84f) + sin(ripple * 2f * PI.toFloat() + i) * 18f
                val travel = ((ripple + seed) % 1f)
                val by = h * (1.02f - travel * 1.1f)
                val r = 10f + (i % 5) * 9f
                val alpha = (1f - travel) * 0.42f
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color.White.copy(alpha = alpha * 1.4f), state.accent.copy(alpha = alpha), Color.Transparent), Offset(bx - r * 0.3f, by - r * 0.3f), r * 1.3f),
                    radius = r, center = Offset(bx, by)
                )
            }
        }

        GlassCard(tokens = tokens, popup = true, radius = 32.dp, modifier = Modifier.fillMaxWidth(0.84f)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.size(164.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val rMax = size.minDimension * 0.5f
                        // Expanding concentric shockwave ripples
                        listOf(0f, 0.5f).forEach { off ->
                            val rp = (ripple + off) % 1f
                            drawCircle(
                                color = state.accent.copy(alpha = (1f - rp) * 0.45f),
                                radius = rMax * (0.44f + rp * 0.56f),
                                style = Stroke(width = 3.5f * (1f - rp * 0.6f))
                            )
                        }
                        if (!showCheck) {
                            // Dual swirling liquid arcs
                            drawArc(
                                brush = Brush.sweepGradient(listOf(state.accent, tokens.ok, Color(0xFF8B5CF6), state.accent)),
                                startAngle = spin,
                                sweepAngle = 250f,
                                useCenter = false,
                                topLeft = Offset(size.width * 0.14f, size.height * 0.14f),
                                size = Size(size.width * 0.72f, size.height * 0.72f),
                                style = Stroke(width = 14f, cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = Color.White.copy(alpha = 0.72f),
                                startAngle = -spin * 1.4f,
                                sweepAngle = 92f,
                                useCenter = false,
                                topLeft = Offset(size.width * 0.24f, size.height * 0.24f),
                                size = Size(size.width * 0.52f, size.height * 0.52f),
                                style = Stroke(width = 6f, cap = StrokeCap.Round)
                            )
                            // Orbiting sparkles
                            for (k in 0 until 6) {
                                val ang = (spin * 1.2f + k * 60f) * (PI / 180.0)
                                val ox = center.x + cos(ang).toFloat() * (size.minDimension * 0.36f)
                                val oy = center.y + sin(ang).toFloat() * (size.minDimension * 0.36f)
                                drawCircle(Color.White.copy(alpha = 0.9f), 5.5f, Offset(ox, oy))
                            }
                        } else {
                            // Celebratory radial burst rays
                            for (k in 0 until 12) {
                                val ang = k * 30f * (PI / 180.0)
                                val p1 = Offset(center.x + cos(ang).toFloat() * rMax * 0.52f, center.y + sin(ang).toFloat() * rMax * 0.52f)
                                val p2 = Offset(center.x + cos(ang).toFloat() * rMax * 0.88f * checkScale, center.y + sin(ang).toFloat() * rMax * 0.88f * checkScale)
                                drawLine(state.accent.copy(alpha = 0.72f), p1, p2, strokeWidth = 5f, cap = StrokeCap.Round)
                            }
                            drawCircle(
                                brush = Brush.radialGradient(listOf(state.accent, tokens.ok)),
                                radius = rMax * 0.48f * checkScale
                            )
                        }
                    }

                    if (!showCheck) {
                        Text("${(animProgress * 100).toInt()}%", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 24.sp)
                    } else {
                        Icon(
                            Icons.Rounded.Check, "Done", tint = Color(0xFF041217),
                            modifier = Modifier.size(54.dp).graphicsLayer { scaleX = checkScale; scaleY = checkScale }
                        )
                    }
                }

                AnimatedVisibility(visible = true, enter = fadeIn() + scaleIn()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (showCheck) "Spotless!" else state.title,
                            color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Black, fontSize = 21.sp
                        )
                        Text(
                            if (state.bytesFreed > 0L) "+${FormatUtils.formatBytes(liveBytes)} Freed" else "${state.itemsCleaned} item(s) cleaned",
                            color = state.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 16.sp
                        )
                        Text(state.subtitle, color = tokens.textMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
