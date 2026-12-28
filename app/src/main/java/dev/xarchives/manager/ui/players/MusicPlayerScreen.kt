package dev.xarchives.manager.ui.players

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.xarchives.manager.core.ThumbnailCache
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.delay
import java.io.File

/**
 * Shared singleton audio controller so music keeps playing smoothly
 * inside the Floating Glass Mini-Player Bar while you browse files!
 */
class AudioPlayerController(context: Context) {
    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()
    var queue by mutableStateOf<List<File>>(emptyList())
    var currentIndex by mutableStateOf(0)
    var isPlaying by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var repeatOne by mutableStateOf(false)
    var speed by mutableStateOf(1f)
    var currentArt by mutableStateOf<Bitmap?>(null)
    val currentFile: File? get() = queue.getOrNull(currentIndex)

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    if (repeatOne) { player.seekTo(0); player.play() }
                    else next()
                }
            }
        })
    }

    fun playTrack(file: File, playlist: List<File>) {
        queue = if (playlist.isEmpty()) listOf(file) else playlist
        currentIndex = queue.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0)
        loadCurrent()
    }

    private fun loadCurrent() {
        val f = currentFile ?: return
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
        player.prepare()
        player.setPlaybackSpeed(speed)
        player.play()
    }

    fun togglePlay() { if (player.isPlaying) player.pause() else player.play() }
    fun next() {
        if (queue.isEmpty()) return
        currentIndex = if (shuffle && queue.size > 1) {
            (queue.indices.filter { it != currentIndex }).random()
        } else (currentIndex + 1) % queue.size
        loadCurrent()
    }
    fun prev() {
        if (queue.isEmpty()) return
        if (player.currentPosition > 3000L) { player.seekTo(0); return }
        currentIndex = if (currentIndex > 0) currentIndex - 1 else queue.lastIndex
        loadCurrent()
    }
    fun stopAndClear() {
        player.stop()
        player.clearMediaItems()
        queue = emptyList()
        currentArt = null
    }
    fun release() { player.release() }
}

@Composable
fun MusicPlayerScreen(
    controller: AudioPlayerController,
    tokens: GlassTokens,
    onMinimize: () -> Unit
) {
    val file = controller.currentFile ?: run { onMinimize(); return }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(1L) }
    var showQueue by remember { mutableStateOf(false) }

    LaunchedEffect(file.absolutePath) {
        controller.currentArt = ThumbnailCache.getThumbnail(file, 512)
    }

    LaunchedEffect(controller.player, controller.isPlaying) {
        while (true) {
            positionMs = controller.player.currentPosition.coerceAtLeast(0L)
            durationMs = controller.player.duration.coerceAtLeast(1L)
            delay(180)
        }
    }

    val spinInf = rememberInfiniteTransition(label = "vinyl")
    val spinDeg by spinInf.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "deg"
    )
    val eqInf = rememberInfiniteTransition(label = "eq")
    val eqPhase by eqInf.animateFloat(0f, 1f, infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "eqp")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xD905070D))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onMinimize) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NOW PLAYING", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                    Text("${controller.currentIndex + 1} of ${controller.queue.size}", color = Color.White.copy(alpha = 0.65f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                IconButton(onClick = { showQueue = !showQueue }) { Icon(Icons.Rounded.QueueMusic, "Queue", tint = if (showQueue) tokens.accent else Color.White) }
            }

            if (showQueue) {
                GlassCard(tokens = tokens, popup = true, modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp)) {
                    LazyColumn(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(controller.queue) { idx, track ->
                            val act = idx == controller.currentIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (act) tokens.accent.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { controller.currentIndex = idx; controller.playTrack(track, controller.queue) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(if (act) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote, null, tint = if (act) tokens.accent else Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                                Text(track.name, color = Color.White, fontWeight = if (act) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            } else {
                // Center Album Art / Spinning Vinyl + Equalizer Waveform
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    val art = controller.currentArt
                    Box(
                        modifier = Modifier
                            .size(230.dp)
                            .clip(if (art != null) RoundedCornerShape(32.dp) else CircleShape)
                            .rotate(if (art == null && controller.isPlaying) spinDeg else 0f)
                            .background(Brush.radialGradient(listOf(Color(0xFF262C3B), Color(0xFF0B0E16))))
                            .border(2.dp, tokens.accent.copy(alpha = 0.45f), if (art != null) RoundedCornerShape(32.dp) else CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (art != null) {
                            Image(art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Box(Modifier.size(72.dp).clip(CircleShape).background(tokens.accent), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MusicNote, null, tint = tokens.onAccent, modifier = Modifier.size(34.dp))
                            }
                        }
                    }

                    // Animated Live Equalizer Bars
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(26.dp)) {
                        listOf(0.4f, 0.9f, 0.6f, 1.0f, 0.5f, 0.85f, 0.45f, 0.75f).forEachIndexed { i, base ->
                            val h = if (controller.isPlaying) {
                                val wave = if (i % 2 == 0) eqPhase else (1f - eqPhase)
                                (8f + (base * wave * 18f)).dp
                            } else 6.dp
                            Box(Modifier.width(4.dp).height(h).clip(CircleShape).background(tokens.accent))
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(file.nameWithoutExtension, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(file.extension.uppercase() + " • Local Audio", color = Color.White.copy(alpha = 0.65f), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            }

            // Bottom Glass Controls
            GlassCard(tokens = tokens, popup = true, radius = 28.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(
                        value = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { f -> controller.player.seekTo((f * durationMs).toLong()) },
                        colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f))
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(fmtTime(positionMs), color = Color.White.copy(alpha = 0.8f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        Text("${controller.speed}x", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.clickable {
                            controller.speed = when (controller.speed) { 0.75f -> 1f; 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 0.75f }
                            controller.player.setPlaybackSpeed(controller.speed)
                        })
                        Text(fmtTime(durationMs), color = Color.White.copy(alpha = 0.8f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { controller.shuffle = !controller.shuffle }) {
                            Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (controller.shuffle) tokens.accent else Color.White.copy(alpha = 0.6f))
                        }
                        IconButton(onClick = { controller.prev() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.SkipPrevious, "Prev", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        IconButton(onClick = { controller.togglePlay() }, modifier = Modifier.size(66.dp).clip(CircleShape).background(tokens.accent)) {
                            Icon(if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = tokens.onAccent, modifier = Modifier.size(36.dp))
                        }
                        IconButton(onClick = { controller.next() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                        IconButton(onClick = { controller.repeatOne = !controller.repeatOne }) {
                            Icon(if (controller.repeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", tint = if (controller.repeatOne) tokens.accent else Color.White.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingMiniPlayer(
    controller: AudioPlayerController,
    tokens: GlassTokens,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val file = controller.currentFile ?: return
    GlassCard(tokens = tokens, popup = true, radius = 20.dp, modifier = modifier.fillMaxWidth().clickable(onClick = onExpand)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tokens.accent.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                val art = controller.currentArt
                if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.MusicNote, null, tint = tokens.accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(file.nameWithoutExtension, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (controller.isPlaying) "Playing • Tap to expand" else "Paused", color = tokens.textMuted, fontSize = 10.sp)
            }
            IconButton(onClick = { controller.togglePlay() }, modifier = Modifier.size(36.dp)) {
                Icon(if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = tokens.accent)
            }
            IconButton(onClick = { controller.next() }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = tokens.textMain)
            }
            IconButton(onClick = { controller.stopAndClear() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Close, "Close", tint = tokens.textMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}
