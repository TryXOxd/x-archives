package dev.xarchives.manager.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xarchives.manager.core.ThumbnailCache
import dev.xarchives.manager.data.*

@Composable
fun ThumbnailOrIcon(
    entry: FileEntry,
    pack: IconPackStyle,
    folderTint: FolderTint,
    accent: Color,
    showThumbnails: Boolean,
    size: Dp = 44.dp
) {
    val ext = entry.ext.lowercase()
    val supportsThumb = showThumbnails && !entry.isDirectory &&
        ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "mp4", "mkv", "mov", "webm", "3gp", "mp3", "flac", "m4a", "ogg")
    if (!supportsThumb) {
        RealisticFileIcon(entry, pack, folderTint, accent, size)
        return
    }
    var thumb by remember(entry.path, entry.lastModified) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.path, entry.lastModified) {
        thumb = ThumbnailCache.getThumbnail(entry.file, 144)?.asImageBitmap()
    }
    val bmp = thumb
    if (bmp != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.24f))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(size * 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (ext in setOf("mp4", "mkv", "mov", "webm", "3gp")) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(size * 0.44f).clip(RoundedCornerShape(99.dp)).background(Color.Black.copy(alpha = 0.55f)))
            }
        }
    } else {
        RealisticFileIcon(entry, pack, folderTint, accent, size)
    }
}

@Composable
fun RealisticFileIcon(
    entry: FileEntry,
    pack: IconPackStyle,
    folderTint: FolderTint,
    accent: Color,
    size: Dp = 44.dp
) {
    val ext = entry.ext.lowercase()
    val fTop = folderTint.top ?: accent
    val fBot = folderTint.bottom ?: accent.copy(red = accent.red * 0.65f, green = accent.green * 0.65f, blue = accent.blue * 0.65f)
    val fTab = folderTint.tab ?: accent.copy(red = accent.red * 0.45f, green = accent.green * 0.45f, blue = accent.blue * 0.45f)

    if (pack == IconPackStyle.FLAT) {
        val (bg, tint, vec) = when {
            entry.isDirectory -> Triple(fTop.copy(alpha = 0.2f), fBot, Icons.Rounded.Folder)
            entry.isArchive -> Triple(Color(0x33FFC038), Color(0xFFFFC038), Icons.Rounded.FolderZip)
            ext == "apk" || ext == "apks" -> Triple(Color(0x3322E58B), Color(0xFF22E58B), Icons.Rounded.Android)
            ext == "pdf" -> Triple(Color(0x33FF5470), Color(0xFFFF5470), Icons.Rounded.PictureAsPdf)
            ext in setOf("jpg", "jpeg", "png", "webp", "gif") -> Triple(Color(0x3360C4FF), Color(0xFF60C4FF), Icons.Rounded.Image)
            ext in setOf("mp4", "mkv", "mov") -> Triple(Color(0x33FF6584), Color(0xFFFF6584), Icons.Rounded.Movie)
            ext in setOf("mp3", "flac", "ogg", "wav") -> Triple(Color(0x3334D399), Color(0xFF34D399), Icons.Rounded.AudioFile)
            ext in setOf("kt", "json", "xml", "sh", "js", "py") -> Triple(Color(0x3300E5FF), Color(0xFF00E5FF), Icons.Rounded.Code)
            else -> Triple(Color(0x28CBD5E1), Color(0xFFCBD5E1), Icons.Rounded.InsertDriveFile)
        }
        Box(
            modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(vec, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.56f))
        }
        return
    }

    if (pack == IconPackStyle.FROST_TILE) {
        val c = when {
            entry.isDirectory -> fTop
            entry.isArchive -> Color(0xFFFFC038)
            ext == "apk" || ext == "apks" -> Color(0xFF22E58B)
            ext == "pdf" -> Color(0xFFFF5470)
            ext in setOf("jpg", "png", "webp") -> Color(0xFF60C4FF)
            ext in setOf("mp4", "mkv") -> Color(0xFFFB7185)
            ext in setOf("mp3", "flac") -> Color(0xFF34D399)
            else -> accent
        }
        val lbl = if (entry.isDirectory) "DIR" else ext.uppercase().ifEmpty { "FILE" }.take(4)
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.30f))
                .background(Brush.linearGradient(listOf(c.copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f))))
                .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(size * 0.30f)),
            contentAlignment = Alignment.Center
        ) {
            Text(lbl, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        return
    }

    // Default: REALISTIC 3D GLOSSY CANVAS ICONS!
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val s = this.size.minDimension / 48f
            fun p(v: Float) = v * s

            when {
                entry.isDirectory -> {
                    // Back tab
                    val tabPath = Path().apply {
                        moveTo(p(4f), p(14f))
                        lineTo(p(4f), p(12f))
                        quadraticBezierTo(p(4f), p(9f), p(8f), p(9f))
                        lineTo(p(18f), p(9f))
                        lineTo(p(22f), p(13f))
                        lineTo(p(40f), p(13f))
                        quadraticBezierTo(p(44f), p(13f), p(44f), p(17f))
                        lineTo(p(44f), p(38f))
                        quadraticBezierTo(p(44f), p(42f), p(40f), p(42f))
                        lineTo(p(8f), p(42f))
                        quadraticBezierTo(p(4f), p(42f), p(4f), p(38f))
                        close()
                    }
                    drawPath(tabPath, Brush.verticalGradient(listOf(fBot, fTab)))
                    // Peeking crisp papers
                    drawRoundRect(Color(0xFFF8FAFC).copy(alpha = 0.94f), Offset(p(8f), p(13.5f)), Size(p(32f), p(12f)), CornerRadius(p(2.5f)))
                    drawRoundRect(Color(0xFFE2E8F0).copy(alpha = 0.85f), Offset(p(11f), p(11.5f)), Size(p(26f), p(8f)), CornerRadius(p(2f)))
                    // Glossy angled front flap
                    val front = Path().apply {
                        moveTo(p(3f), p(18.5f))
                        quadraticBezierTo(p(3f), p(15f), p(6.5f), p(15f))
                        lineTo(p(41.5f), p(15f))
                        quadraticBezierTo(p(45f), p(15f), p(45f), p(18.5f))
                        lineTo(p(43.5f), p(38f))
                        quadraticBezierTo(p(43.5f), p(42f), p(39.5f), p(42f))
                        lineTo(p(8.5f), p(42f))
                        quadraticBezierTo(p(4.5f), p(42f), p(4.5f), p(38f))
                        close()
                    }
                    drawPath(front, Brush.verticalGradient(listOf(fTop, fBot)))
                    // Top specular highlight rim
                    drawLine(Color.White.copy(alpha = 0.58f), Offset(p(6f), p(17.2f)), Offset(p(42f), p(17.2f)), strokeWidth = p(1.4f), cap = StrokeCap.Round)
                }

                entry.isArchive -> {
                    val strap = when {
                        ext == "7z" -> Color(0xFFF59E0B)
                        ext == "rar" -> Color(0xFFE11D48)
                        ext == "gz" || ext == "tgz" || ext == "tar" -> Color(0xFF10B981)
                        else -> Color(0xFF2563EB)
                    }
                    drawRoundRect(Brush.linearGradient(listOf(Color(0xFF525866), Color(0xFF171B24))), Offset(p(6f), p(6f)), Size(p(36f), p(36f)), CornerRadius(p(8f)))
                    drawRoundRect(Color.White.copy(alpha = 0.24f), Offset(p(6f), p(6f)), Size(p(36f), p(36f)), CornerRadius(p(8f)), style = Stroke(p(1f)))
                    // Metallic zipper track
                    drawRect(Color.Black.copy(alpha = 0.36f), Offset(p(20f), p(6f)), Size(p(8f), p(36f)))
                    for (i in 0..6) {
                        val y = p(9f + i * 3f)
                        val x = if (i % 2 == 0) p(21f) else p(24f)
                        drawLine(Color(0xFFE5E7EB), Offset(x, y), Offset(x + p(3f), y), strokeWidth = p(1.6f), cap = StrokeCap.Round)
                    }
                    drawRoundRect(Color(0xFFD1D5DB), Offset(p(19.5f), p(27f)), Size(p(9f), p(10f)), CornerRadius(p(2f)))
                    drawRoundRect(Color(0xFF181C24), Offset(p(22f), p(30f)), Size(p(4f), p(4f)), CornerRadius(p(1f)))
                    drawRoundRect(strap, Offset(p(7f), p(33f)), Size(p(23f), p(10f)), CornerRadius(p(3f)))
                }

                ext == "apk" || ext == "apks" || ext == "xapk" -> {
                    drawRoundRect(Brush.linearGradient(listOf(Color(0xFF34E89E), Color(0xFF098E5B))), Offset(p(5f), p(5f)), Size(p(38f), p(38f)), CornerRadius(p(11f)))
                    drawRoundRect(Color.White.copy(alpha = 0.38f), Offset(p(5f), p(5f)), Size(p(38f), p(38f)), CornerRadius(p(11f)), style = Stroke(p(1f)))
                    // Android dome
                    drawArc(Color.White, 180f, 180f, true, Offset(p(15f), p(15f)), Size(p(18f), p(18f)))
                    drawLine(Color.White, Offset(p(19f), p(13f)), Offset(p(21.5f), p(16.8f)), p(2f), StrokeCap.Round)
                    drawLine(Color.White, Offset(p(29f), p(13f)), Offset(p(26.5f), p(16.8f)), p(2f), StrokeCap.Round)
                    drawCircle(Color(0xFF098E5B), p(1.3f), Offset(p(21f), p(20.5f)))
                    drawCircle(Color(0xFF098E5B), p(1.3f), Offset(p(27f), p(20.5f)))
                    drawRoundRect(Color.Black.copy(alpha = 0.34f), Offset(p(13f), p(28.5f)), Size(p(22f), p(9.5f)), CornerRadius(p(3f)))
                }

                ext == "pdf" -> {
                    drawRoundRect(Color(0xFFF8FAFC), Offset(p(7f), p(5f)), Size(p(33f), p(38f)), CornerRadius(p(4f)))
                    drawRoundRect(Color(0xFFCBD5E1), Offset(p(12f), p(13f)), Size(p(16f), p(2.4f)), CornerRadius(p(1.2f)))
                    drawRoundRect(Color(0xFFCBD5E1), Offset(p(12f), p(18f)), Size(p(22f), p(2.2f)), CornerRadius(p(1.1f)))
                    drawRoundRect(Color(0xFFE11D48), Offset(p(5f), p(27.5f)), Size(p(33f), p(12f)), CornerRadius(p(3f)))
                }

                ext in setOf("jpg", "jpeg", "png", "webp", "gif") -> {
                    drawRoundRect(Color(0xFFF8FAFC), Offset(p(4f), p(6f)), Size(p(40f), p(36f)), CornerRadius(p(7f)))
                    drawRoundRect(Brush.linearGradient(listOf(Color(0xFF0C4A6E), Color(0xFF22E58B))), Offset(p(7f), p(9f)), Size(p(34f), p(26f)), CornerRadius(p(4f)))
                    drawCircle(Color(0xFF7DD3FC), p(4.2f), Offset(p(32f), p(17f)))
                    val mtn = Path().apply {
                        moveTo(p(7f), p(31f)); lineTo(p(17f), p(20f)); lineTo(p(25f), p(28f)); lineTo(p(32f), p(22f)); lineTo(p(41f), p(31f)); lineTo(p(41f), p(35f)); lineTo(p(7f), p(35f)); close()
                    }
                    drawPath(mtn, Color(0xB3040B16))
                }

                ext in setOf("mp4", "mkv", "mov", "webm") -> {
                    drawRoundRect(Brush.linearGradient(listOf(Color(0xFFFF6584), Color(0xFF7C2D12))), Offset(p(5f), p(7f)), Size(p(38f), p(34f)), CornerRadius(p(8f)))
                    drawCircle(Color.White.copy(alpha = 0.25f), p(9.5f), Offset(p(24f), p(24f)))
                    val play = Path().apply {
                        moveTo(p(21.5f), p(19.5f)); lineTo(p(29.5f), p(24f)); lineTo(p(21.5f), p(28.5f)); close()
                    }
                    drawPath(play, Color.White)
                }

                ext in setOf("mp3", "flac", "ogg", "wav", "m4a") -> {
                    drawCircle(Color(0xFF12161F), p(19f), Offset(p(24f), p(24f)))
                    drawCircle(Color.White.copy(alpha = 0.16f), p(14f), Offset(p(24f), p(24f)), style = Stroke(p(1.2f)))
                    drawCircle(if (ext == "flac") Color(0xFFF59E0B) else Color(0xFF10B981), p(7f), Offset(p(24f), p(24f)))
                    drawCircle(Color(0xFF0B0E14), p(2.2f), Offset(p(24f), p(24f)))
                }

                ext in setOf("kt", "json", "lua", "sh", "js", "xml", "prop") -> {
                    drawRoundRect(Color(0xFF101827), Offset(p(5f), p(7f)), Size(p(38f), p(34f)), CornerRadius(p(8f)))
                    drawRoundRect(Color(0x6600E5FF), Offset(p(5f), p(7f)), Size(p(38f), p(34f)), CornerRadius(p(8f)), style = Stroke(p(1f)))
                    drawCircle(Color(0xFFFF5F57), p(1.7f), Offset(p(11f), p(13f)))
                    drawCircle(Color(0xFFFEBC2E), p(1.7f), Offset(p(16.5f), p(13f)))
                    drawCircle(Color(0xFF28C840), p(1.7f), Offset(p(22f), p(13f)))
                    drawLine(Color(0xFF00E5FF), Offset(p(17f), p(22f)), Offset(p(12f), p(26.5f)), p(2.2f), StrokeCap.Round)
                    drawLine(Color(0xFF00E5FF), Offset(p(12f), p(26.5f)), Offset(p(17f), p(31f)), p(2.2f), StrokeCap.Round)
                    drawLine(Color(0xFF00E5FF), Offset(p(31f), p(22f)), Offset(p(36f), p(26.5f)), p(2.2f), StrokeCap.Round)
                    drawLine(Color(0xFF00E5FF), Offset(p(36f), p(26.5f)), Offset(p(31f), p(31f)), p(2.2f), StrokeCap.Round)
                }

                else -> {
                    drawRoundRect(Color(0xFFF1F5F9), Offset(p(7f), p(5f)), Size(p(33f), p(38f)), CornerRadius(p(4f)))
                    drawRoundRect(Color(0xFF475569), Offset(p(12f), p(15f)), Size(p(16f), p(2.4f)), CornerRadius(p(1.2f)))
                    drawRoundRect(Color(0xFF94A3B8), Offset(p(12f), p(21f)), Size(p(22f), p(2.2f)), CornerRadius(p(1.1f)))
                    drawRoundRect(Color(0xFF334155), Offset(p(11f), p(32f)), Size(p(24f), p(7f)), CornerRadius(p(2f)))
                }
            }
        }
        // Crisp overlaid mini format label for Archives, APKs, PDF
        val badgeText = when {
            entry.isArchive -> ext.uppercase().take(4)
            ext == "apk" || ext == "apks" -> ext.uppercase()
            ext == "pdf" -> "PDF"
            else -> null
        }
        if (badgeText != null) {
            Text(
                badgeText,
                color = Color.White,
                fontSize = 6.5.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.BottomCenter).let {
                    if (entry.isArchive) it.clip(RoundedCornerShape(2.dp)) else it
                }
            )
        }
    }
}
