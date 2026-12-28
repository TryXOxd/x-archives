package dev.xarchives.manager.ui.players

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.ui.AccentPillButton
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ImageViewerScreen(
    initialFile: File,
    playlist: List<File>,
    tokens: GlassTokens,
    onSetWallpaper: (File) -> Unit,
    onDelete: (File) -> Unit,
    onClose: () -> Unit
) {
    val queue = remember(initialFile, playlist) { if (playlist.isEmpty()) listOf(initialFile) else playlist }
    var idx by remember(initialFile) { mutableStateOf(queue.indexOfFirst { it.absolutePath == initialFile.absolutePath }.coerceAtLeast(0)) }
    val file = queue[idx]

    var bmp by remember(file.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    var dimensions by remember(file.absolutePath) { mutableStateOf("") }
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var rotation by remember { mutableStateOf(0f) }

    LaunchedEffect(file.absolutePath) {
        scale = 1f; offsetX = 0f; offsetY = 0f; rotation = 0f
        withContext(Dispatchers.IO) {
            runCatching {
                val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, b)
                dimensions = "${b.outWidth}×${b.outHeight}"
                var sample = 1
                while (b.outWidth / sample > 2048 || b.outHeight / sample > 2048) sample *= 2
                val loaded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                bmp = loaded?.asImageBitmap()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val loaded = bmp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1.2f) { scale = 1f; offsetX = 0f; offsetY = 0f } else scale = 2.4f
                    })
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        if (scale > 1f) { offsetX += pan.x; offsetY += pan.y } else { offsetX = 0f; offsetY = 0f }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (loaded != null) {
                Image(
                    bitmap = loaded,
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offsetX; translationY = offsetY
                        rotationZ = rotation
                    }
                )
            } else {
                CircularProgressIndicator(color = tokens.accent)
            }
        }

        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onClose, modifier = Modifier.clip(CircleShape).background(Color(0x70000000))) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(file.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$dimensions • ${FormatUtils.formatBytes(file.length())} • ${idx + 1}/${queue.size}", color = Color.White.copy(alpha = 0.72f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
            IconButton(onClick = { rotation = (rotation + 90f) % 360f }, modifier = Modifier.clip(CircleShape).background(Color(0x70000000))) {
                Icon(Icons.Rounded.RotateRight, "Rotate", tint = Color.White)
            }
        }

        // Bottom Glass Bar
        GlassCard(tokens = tokens, popup = true, radius = 22.dp, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (queue.size > 1) {
                    IconButton(onClick = { if (idx > 0) idx-- }) { Icon(Icons.Rounded.ChevronLeft, "Prev", tint = tokens.textMain) }
                }
                AccentPillButton(tokens = tokens, onClick = { onSetWallpaper(file) }) {
                    Icon(Icons.Rounded.Wallpaper, null, tint = tokens.onAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Set Wallpaper", color = tokens.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { onDelete(file); onClose() }) { Icon(Icons.Rounded.DeleteOutline, "Trash", tint = tokens.danger) }
                if (queue.size > 1) {
                    IconButton(onClick = { if (idx < queue.lastIndex) idx++ }) { Icon(Icons.Rounded.ChevronRight, "Next", tint = tokens.textMain) }
                }
            }
        }
    }
}
