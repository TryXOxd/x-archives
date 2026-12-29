package dev.xarchives.manager.ui.players

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.core.MusicServiceBridge
import dev.xarchives.manager.core.ThumbnailCache
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

data class EqBandUi(val index: Short, val label: String, val levelMb: Short, val minMb: Short, val maxMb: Short)

/**
 * Shared singleton-wired audio controller driving ExoPlayer, MediaStyle Notification,
 * Lockscreen/Headset controls, real hardware Equalizer + BassBoost, Sleep Timer & Metadata!
 */
@OptIn(UnstableApi::class)
class AudioPlayerController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bgScope = MainScope()

    val player: ExoPlayer = ExoPlayer.Builder(appContext).build()
    var queue by mutableStateOf<List<File>>(emptyList())
    var currentIndex by mutableStateOf(0)
    var isPlaying by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var repeatMode by mutableStateOf(1) // 0=Off, 1=All, 2=One
    var speed by mutableStateOf(1f)
    var currentArt by mutableStateOf<Bitmap?>(null)
    var currentTitle by mutableStateOf("")
    var currentArtist by mutableStateOf("Local Audio")
    var currentAlbum by mutableStateOf("X-ARCHIVES")
    var sleepRemainingSec by mutableStateOf(0)
    var sleepEndOfTrack by mutableStateOf(false)

    // Real Hardware AudioFX (Equalizer + BassBoost)
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    var eqAvailable by mutableStateOf(false)
    var eqBands by mutableStateOf<List<EqBandUi>>(emptyList())
    var eqPreset by mutableStateOf("Flat")
    var bassStrength by mutableStateOf(0) // 0..1000
    var visualMode by mutableStateOf(0) // 0=Cover, 1=Vinyl, 2=Wave

    private var sleepJob: Job? = null
    val currentFile: File? get() = queue.getOrNull(currentIndex)

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                pushNotification()
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId != 0) attachAudioFx(audioSessionId)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) pushNotification()
                if (state == Player.STATE_ENDED) {
                    if (sleepEndOfTrack) {
                        sleepEndOfTrack = false
                        player.pause()
                        player.seekTo(0)
                        pushNotification()
                        return
                    }
                    when (repeatMode) {
                        2 -> { player.seekTo(0); player.play() }
                        1 -> next()
                        else -> if (currentIndex < queue.lastIndex) next() else { player.pause(); player.seekTo(0) }
                    }
                }
            }
        })

        MusicServiceBridge.onPrev = { mainHandler.post { prev() } }
        MusicServiceBridge.onTogglePlay = { mainHandler.post { togglePlay() } }
        MusicServiceBridge.onNext = { mainHandler.post { next() } }
        MusicServiceBridge.onStop = { mainHandler.post { stopAndClear() } }
        MusicServiceBridge.onSeekTo = { pos -> mainHandler.post { player.seekTo(pos); pushNotification() } }
        MusicServiceBridge.snapshotProvider = {
            val f = currentFile
            if (f == null) null
            else MusicServiceBridge.NowPlayingSnapshot(
                title = currentTitle.ifBlank { f.nameWithoutExtension },
                artist = currentArtist,
                album = currentAlbum,
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.coerceAtLeast(1L),
                artwork = currentArt
            )
        }
    }

    private fun attachAudioFx(sessionId: Int) {
        runCatching {
            equalizer?.release()
            bassBoost?.release()
            val eq = Equalizer(0, sessionId).apply { enabled = true }
            val bb = BassBoost(0, sessionId).apply { enabled = true; setStrength(bassStrength.toShort()) }
            equalizer = eq
            bassBoost = bb
            val range = eq.bandLevelRange
            val minMb = range.getOrElse(0) { (-1500).toShort() }
            val maxMb = range.getOrElse(1) { 1500.toShort() }
            val list = (0 until eq.numberOfBands.toInt()).map { i ->
                val idx = i.toShort()
                val hz = eq.getCenterFreq(idx) / 1000
                val lbl = if (hz >= 1000) "${hz / 1000}k" else "${hz}Hz"
                EqBandUi(idx, lbl, eq.getBandLevel(idx), minMb, maxMb)
            }
            eqBands = list
            eqAvailable = list.isNotEmpty()
            applyEqPreset(eqPreset)
        }.onFailure { eqAvailable = false }
    }

    fun setBandLevel(index: Short, levelMb: Short) {
        runCatching {
            equalizer?.setBandLevel(index, levelMb)
            eqBands = eqBands.map { if (it.index == index) it.copy(levelMb = levelMb) else it }
            eqPreset = "Custom"
        }
    }

    fun setBass(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        bassStrength = clamped
        runCatching { bassBoost?.setStrength(clamped.toShort()) }
    }

    fun applyEqPreset(name: String) {
        eqPreset = name
        val eq = equalizer ?: return
        val n = eq.numberOfBands.toInt()
        if (n == 0) return
        val pattern: List<Float> = when (name) {
            "Bass Boost" -> listOf(0.75f, 0.45f, 0.05f, -0.05f, 0.1f)
            "Pop" -> listOf(-0.1f, 0.25f, 0.55f, 0.3f, 0.15f)
            "Rock" -> listOf(0.55f, 0.2f, -0.15f, 0.35f, 0.6f)
            "Vocal" -> listOf(-0.25f, 0.15f, 0.65f, 0.45f, 0.05f)
            "Electronic" -> listOf(0.65f, 0.25f, -0.1f, 0.4f, 0.7f)
            "Classical" -> listOf(0.3f, 0.1f, 0f, 0.2f, 0.45f)
            else -> listOf(0f, 0f, 0f, 0f, 0f)
        }
        val range = eq.bandLevelRange
        val maxMb = range.getOrElse(1) { 1500.toShort() }.toFloat()
        val updated = eqBands.mapIndexed { i, b ->
            val p = pattern.getOrElse(i % pattern.size) { 0f }
            val lvl = (p * maxMb * 0.72f).toInt().coerceIn(b.minMb.toInt(), b.maxMb.toInt()).toShort()
            runCatching { eq.setBandLevel(b.index, lvl) }
            b.copy(levelMb = lvl)
        }
        eqBands = updated
        if (name == "Bass Boost") setBass(750) else if (name == "Flat") setBass(0)
    }

    fun setSleepTimer(minutes: Int, endOfTrack: Boolean = false) {
        sleepJob?.cancel()
        sleepEndOfTrack = endOfTrack
        if (minutes <= 0) {
            sleepRemainingSec = 0
            return
        }
        sleepRemainingSec = minutes * 60
        sleepJob = bgScope.launch {
            while (sleepRemainingSec > 0) {
                delay(1000L)
                sleepRemainingSec--
            }
            if (player.isPlaying) player.pause()
            pushNotification()
        }
    }

    fun playTrack(file: File, playlist: List<File>) {
        queue = if (playlist.isEmpty()) listOf(file) else playlist
        currentIndex = queue.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0)
        loadCurrent()
    }

    fun removeFromQueue(index: Int) {
        if (index !in queue.indices) return
        if (queue.size == 1) { stopAndClear(); return }
        val newList = queue.toMutableList().apply { removeAt(index) }
        queue = newList
        if (index < currentIndex) currentIndex--
        else if (index == currentIndex) {
            currentIndex = currentIndex.coerceAtMost(newList.lastIndex)
            loadCurrent()
        }
    }

    private fun loadCurrent() {
        val f = currentFile ?: return
        currentTitle = f.nameWithoutExtension
        currentArtist = "Local Audio"
        currentAlbum = f.parentFile?.name ?: "X-ARCHIVES"
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
        player.prepare()
        player.setPlaybackSpeed(speed)
        player.play()
        pushNotification()
        bgScope.launch(Dispatchers.IO) {
            val art = ThumbnailCache.getThumbnail(f, 512)
            var t = f.nameWithoutExtension
            var ar = "Local Audio"
            var al = f.parentFile?.name ?: "X-ARCHIVES"
            runCatching {
                val mmr = MediaMetadataRetriever()
                mmr.setDataSource(f.absolutePath)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }?.let { t = it }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() && it != "<unknown>" }?.let { ar = it }
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() && it != "<unknown>" }?.let { al = it }
                mmr.release()
            }
            withContext(Dispatchers.Main) {
                if (currentFile?.absolutePath == f.absolutePath) {
                    currentArt = art
                    currentTitle = t
                    currentArtist = ar
                    currentAlbum = al
                    pushNotification()
                }
            }
        }
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
        pushNotification()
    }

    fun cycleRepeat() { repeatMode = (repeatMode + 1) % 3 }

    fun next() {
        if (queue.isEmpty()) return
        currentIndex = if (shuffle && queue.size > 1) {
            (queue.indices.filter { it != currentIndex }).random()
        } else (currentIndex + 1) % queue.size
        loadCurrent()
    }

    fun prev() {
        if (queue.isEmpty()) return
        if (player.currentPosition > 3000L) { player.seekTo(0); pushNotification(); return }
        currentIndex = if (currentIndex > 0) currentIndex - 1 else queue.lastIndex
        loadCurrent()
    }

    fun pushNotification() {
        MusicServiceBridge.syncNotification(appContext)
    }

    fun stopAndClear() {
        sleepJob?.cancel()
        sleepRemainingSec = 0
        sleepEndOfTrack = false
        player.stop()
        player.clearMediaItems()
        queue = emptyList()
        currentArt = null
        currentTitle = ""
        MusicServiceBridge.syncNotification(appContext)
    }

    fun release() {
        sleepJob?.cancel()
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        MusicServiceBridge.syncNotification(appContext)
        player.release()
    }
}

private fun extractAuraColors(bmp: Bitmap?, fallback: Color): Pair<Color, Color> {
    if (bmp == null) return fallback.copy(alpha = 0.72f) to Color(0xFF1A2248)
    return runCatching {
        val w = bmp.width; val h = bmp.height
        val samples = mutableListOf<Int>()
        val stepX = (w / 8).coerceAtLeast(1)
        val stepY = (h / 8).coerceAtLeast(1)
        var x = 0
        while (x < w) {
            var y = 0
            while (y < h) {
                samples.add(bmp.getPixel(x, y))
                y += stepY
            }
            x += stepX
        }
        val top = samples.sortedByDescending { px ->
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(px, hsv)
            hsv[1] * 0.75f + (if (hsv[2] in 0.25f..0.92f) 0.4f else 0f)
        }
        val c1 = Color(top.firstOrNull() ?: 0xFF00E5FF.toInt())
        val c2 = Color(top.getOrElse(top.size / 3) { 0xFF1E1B4B.toInt() })
        c1 to c2
    }.getOrDefault(fallback to Color(0xFF1A2248))
}

@Composable
fun MusicPlayerScreen(
    controller: AudioPlayerController,
    tokens: GlassTokens,
    isLiked: Boolean,
    onToggleLike: (String) -> Unit,
    onAddToPlaylist: ((File) -> Unit)? = null,
    onMinimize: () -> Unit
) {
    val context = LocalContext.current
    val file = controller.currentFile ?: run { onMinimize(); return }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(1L) }
    var innerTab by remember { mutableStateOf(0) } // 0=Player, 1=Up Next, 2=Audio FX
    var showSleepDialog by remember { mutableStateOf(false) }

    LaunchedEffect(controller.player, controller.isPlaying) {
        while (true) {
            positionMs = controller.player.currentPosition.coerceAtLeast(0L)
            durationMs = controller.player.duration.coerceAtLeast(1L)
            delay(180)
        }
    }

    val (rawAura1, rawAura2) = remember(controller.currentArt, tokens.accent) {
        extractAuraColors(controller.currentArt, tokens.accent)
    }
    val aura1 by animateColorAsState(rawAura1, tween(600), label = "aura1")
    val aura2 by animateColorAsState(rawAura2, tween(600), label = "aura2")

    val spinInf = rememberInfiniteTransition(label = "vinyl")
    val spinDeg by spinInf.animateFloat(0f, 360f, infiniteRepeatable(tween(11000, easing = LinearEasing)), label = "deg")
    val eqInf = rememberInfiniteTransition(label = "eq")
    val eqPhase by eqInf.animateFloat(0f, 1f, infiniteRepeatable(tween(580, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "eqp")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060811))
    ) {
        // Dynamic Spotify / YT-Music style Album-Art Glow Aura Backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            drawRect(Brush.verticalGradient(listOf(aura1.copy(alpha = 0.55f), aura2.copy(alpha = 0.34f), Color(0xFF05070E))))
            drawCircle(
                Brush.radialGradient(listOf(aura1.copy(alpha = 0.65f), Color.Transparent), Offset(w * 0.25f, h * 0.28f), w * 0.85f),
                w * 0.85f, Offset(w * 0.25f, h * 0.28f)
            )
            drawCircle(
                Brush.radialGradient(listOf(aura2.copy(alpha = 0.55f), Color.Transparent), Offset(w * 0.82f, h * 0.52f), w * 0.72f),
                w * 0.72f, Offset(w * 0.82f, h * 0.52f)
            )
        }

        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar with Pill Switcher: Player | Up Next | Audio FX
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onMinimize, modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Row(
                    modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.36f)).border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf("Song", "Queue", "FX").forEachIndexed { idx, lbl ->
                        val act = innerTab == idx
                        Box(
                            modifier = Modifier.clip(CircleShape).background(if (act) tokens.accent else Color.Transparent).clickable { innerTab = idx }.padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(lbl, color = if (act) tokens.onAccent else Color.White.copy(alpha = 0.82f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                IconButton(
                    onClick = { showSleepDialog = true },
                    modifier = Modifier.clip(CircleShape).background(if (controller.sleepRemainingSec > 0 || controller.sleepEndOfTrack) tokens.accent.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.12f))
                ) {
                    Icon(Icons.Rounded.Bedtime, "Sleep Timer", tint = if (controller.sleepRemainingSec > 0 || controller.sleepEndOfTrack) tokens.accent else Color.White, modifier = Modifier.size(20.dp))
                }
            }

            // Center Dynamic Stage
            AnimatedContent(
                targetState = innerTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "musicTab"
            ) { tab ->
                when (tab) {
                    1 -> {
                        // Up Next Queue
                        GlassCard(tokens = tokens, popup = true, radius = 24.dp, modifier = Modifier.fillMaxSize().padding(vertical = 12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("UP NEXT (${controller.queue.size})", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                                Text("Tap to play", color = tokens.textMuted, fontSize = 11.sp)
                            }
                            HorizontalDivider(color = tokens.borderSoft)
                            LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                itemsIndexed(controller.queue) { idx, track ->
                                    val act = idx == controller.currentIndex
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (act) tokens.accent.copy(alpha = 0.24f) else Color.Transparent)
                                            .clickable { controller.currentIndex = idx; controller.playTrack(track, controller.queue) }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("${idx + 1}", color = if (act) tokens.accent else tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(track.nameWithoutExtension, color = if (act) tokens.accent else tokens.textMain, fontWeight = if (act) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${track.extension.uppercase()} • ${FormatUtils.formatBytes(track.length())}", color = tokens.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                        }
                                        if (controller.queue.size > 1) {
                                            IconButton(onClick = { controller.removeFromQueue(idx) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Rounded.Close, "Remove", tint = tokens.textMuted, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        // Real Hardware Audio FX / Equalizer Panel
                        GlassCard(tokens = tokens, popup = true, radius = 24.dp, modifier = Modifier.fillMaxSize().padding(vertical = 12.dp)) {
                            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("EQUALIZER & BASS FX", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                                        Text(if (controller.eqAvailable) "Preset: ${controller.eqPreset}" else "Audio FX unavailable on this device", color = tokens.textMuted, fontSize = 11.sp)
                                    }
                                    Icon(Icons.Rounded.Equalizer, null, tint = tokens.accent)
                                }
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("Flat", "Bass Boost", "Pop", "Rock", "Vocal", "Electronic", "Classical").forEach { p ->
                                        val act = controller.eqPreset == p
                                        Box(
                                            modifier = Modifier.clip(CircleShape).background(if (act) tokens.accent else tokens.glassSoft).border(1.dp, if (act) Color.White.copy(alpha = 0.3f) else tokens.borderSoft, CircleShape).clickable { controller.applyEqPreset(p) }.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(p, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Column {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Bass Boost", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text("${controller.bassStrength / 10}%", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                    Slider(
                                        value = controller.bassStrength.toFloat(),
                                        onValueChange = { controller.setBass(it.toInt()) },
                                        valueRange = 0f..1000f,
                                        colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent)
                                    )
                                }
                                HorizontalDivider(color = tokens.borderSoft)
                                controller.eqBands.forEach { band ->
                                    Column {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(band.label, color = tokens.textMain, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Text("${band.levelMb / 100} dB", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                        }
                                        Slider(
                                            value = band.levelMb.toFloat(),
                                            onValueChange = { controller.setBandLevel(band.index, it.toInt().toShort()) },
                                            valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                                            colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        // Main Hero Player View (Unique Cover / Spinning Vinyl / Live Wave Visualizer)
                        Column(
                            modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // Visual Mode Pills
                            Row(
                                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf("Cover", "Vinyl", "Wave").forEachIndexed { idx, lbl ->
                                    val act = controller.visualMode == idx
                                    Box(
                                        modifier = Modifier.clip(CircleShape).background(if (act) Color.White.copy(alpha = 0.22f) else Color.Transparent).clickable { controller.visualMode = idx }.padding(horizontal = 12.dp, vertical = 4.dp)
                                    ) { Text(lbl, color = if (act) Color.White else Color.White.copy(alpha = 0.58f), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                                }
                            }

                            val art = controller.currentArt
                            when (controller.visualMode) {
                                1 -> {
                                    // Glossy Spinning Vinyl Disc with grooves
                                    Box(
                                        modifier = Modifier
                                            .size(264.dp)
                                            .shadow(24.dp, CircleShape, ambientColor = aura1, spotColor = aura1)
                                            .clip(CircleShape)
                                            .rotate(if (controller.isPlaying) spinDeg else 0f)
                                            .background(Brush.radialGradient(listOf(Color(0xFF1F2430), Color(0xFF06070B), Color(0xFF181D27), Color(0xFF050609))))
                                            .border(2.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Canvas(Modifier.fillMaxSize()) {
                                            listOf(0.42f, 0.37f, 0.32f, 0.27f).forEach { r ->
                                                drawCircle(Color.White.copy(alpha = 0.08f), size.minDimension * r, style = Stroke(1.5f))
                                            }
                                        }
                                        Box(
                                            modifier = Modifier.size(112.dp).clip(CircleShape).border(3.dp, tokens.accent.copy(alpha = 0.7f), CircleShape).background(aura1),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                            else Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(44.dp))
                                            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF060811)).border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape))
                                        }
                                    }
                                }
                                2 -> {
                                    // Live Full-Stage Spectrum Visualizer
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                                        Box(Modifier.size(118.dp).clip(RoundedCornerShape(26.dp)).border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(26.dp)).background(aura1.copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
                                            if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                            else Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(54.dp))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(110.dp)) {
                                            listOf(0.32f, 0.65f, 0.48f, 0.92f, 0.76f, 1.0f, 0.58f, 0.88f, 0.42f, 0.95f, 0.62f, 0.78f, 0.45f, 0.84f, 0.35f).forEachIndexed { i, base ->
                                                val wave = if (controller.isPlaying) {
                                                    val p = ((eqPhase + (i * 0.13f)) % 1f)
                                                    val tri = if (p < 0.5f) p * 2f else (1f - p) * 2f
                                                    (14f + base * (0.28f + tri * 0.72f) * 92f).dp
                                                } else (10f + base * 18f).dp
                                                Box(Modifier.width(9.dp).height(wave).clip(RoundedCornerShape(999.dp)).background(Brush.verticalGradient(listOf(tokens.accent, aura1.copy(alpha = 0.7f)))))
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    // Lush Spotify/YT-Music Style Glowing Cover Card
                                    Box(
                                        modifier = Modifier
                                            .size(278.dp)
                                            .shadow(30.dp, RoundedCornerShape(34.dp), ambientColor = aura1, spotColor = aura1)
                                            .clip(RoundedCornerShape(34.dp))
                                            .background(Brush.linearGradient(listOf(aura1.copy(alpha = 0.85f), Color(0xFF0D111E))))
                                            .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(34.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (art != null) {
                                            Image(art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(96.dp))
                                        }
                                        // Subtle format badge inside cover corner
                                        Box(
                                            Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.58f)).border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(file.extension.uppercase(), color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                        }
                                    }
                                }
                            }

                            // Track Title + Artist + Like + Playlist + Share
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(controller.currentTitle.ifBlank { file.nameWithoutExtension }, color = Color.White, fontWeight = FontWeight.Black, fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${controller.currentArtist} • ${controller.currentAlbum}",
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    if (controller.sleepRemainingSec > 0 || controller.sleepEndOfTrack) {
                                        val txt = if (controller.sleepEndOfTrack) "Sleep: End of track" else "Sleep: ${fmtTime(controller.sleepRemainingSec * 1000L)}"
                                        Text(txt, color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                IconButton(onClick = { onToggleLike(file.absolutePath) }) {
                                    Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", tint = if (isLiked) Color(0xFFFF4D6D) else Color.White, modifier = Modifier.size(26.dp))
                                }
                                if (onAddToPlaylist != null) {
                                    IconButton(onClick = { onAddToPlaylist(file) }) {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Playlist", tint = Color.White, modifier = Modifier.size(26.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Frosted-Glass Transport Dock
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Slider(
                    value = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                    onValueChange = { f -> controller.player.seekTo((f * durationMs).toLong()) },
                    onValueChangeFinished = { controller.pushNotification() },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = tokens.accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtTime(positionMs), color = Color.White.copy(alpha = 0.85f), fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${controller.speed}x",
                            color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp,
                            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable {
                                controller.speed = when (controller.speed) { 0.75f -> 1f; 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; else -> 0.75f }
                                controller.player.setPlaybackSpeed(controller.speed)
                            }.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                        Icon(
                            Icons.Rounded.Share, "Share", tint = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.size(18.dp).clickable {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    val i = Intent(Intent.ACTION_SEND).apply {
                                        type = "audio/*"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(i, "Share ${controller.currentTitle}"))
                                }
                            }
                        )
                    }
                    Text("-${fmtTime((durationMs - positionMs).coerceAtLeast(0L))}", color = Color.White.copy(alpha = 0.72f), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { controller.shuffle = !controller.shuffle }) {
                        Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (controller.shuffle) tokens.accent else Color.White.copy(alpha = 0.62f), modifier = Modifier.size(24.dp))
                    }
                    IconButton(onClick = { controller.prev() }, modifier = Modifier.size(54.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .shadow(18.dp, CircleShape, ambientColor = tokens.accent, spotColor = tokens.accent)
                            .clip(if (controller.isPlaying) RoundedCornerShape(26.dp) else CircleShape)
                            .background(Color.White)
                            .clickable { controller.togglePlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color(0xFF060811), modifier = Modifier.size(40.dp))
                    }
                    IconButton(onClick = { controller.next() }, modifier = Modifier.size(54.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                    }
                    IconButton(onClick = { controller.cycleRepeat() }) {
                        Icon(
                            if (controller.repeatMode == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            "Repeat",
                            tint = if (controller.repeatMode > 0) tokens.accent else Color.White.copy(alpha = 0.62f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        if (showSleepDialog) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showSleepDialog = false }) {
                GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sleep Timer", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        listOf(0 to "Off", 5 to "5 minutes", 15 to "15 minutes", 30 to "30 minutes", 60 to "60 minutes").forEach { (m, lbl) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable { controller.setSleepTimer(m, false); showSleepDialog = false }.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(lbl, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                if (m == 0 && controller.sleepRemainingSec == 0 && !controller.sleepEndOfTrack) Icon(Icons.Rounded.Check, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable { controller.setSleepTimer(0, true); showSleepDialog = false }.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("End of current track", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            if (controller.sleepEndOfTrack) Icon(Icons.Rounded.Check, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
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
    isLiked: Boolean,
    onToggleLike: (String) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val file = controller.currentFile ?: return
    var pct by remember { mutableStateOf(0f) }
    LaunchedEffect(controller.player, controller.isPlaying) {
        while (true) {
            val d = controller.player.duration.coerceAtLeast(1L)
            pct = (controller.player.currentPosition.toFloat() / d.toFloat()).coerceIn(0f, 1f)
            delay(400)
        }
    }
    GlassCard(tokens = tokens, popup = true, radius = 20.dp, modifier = modifier.fillMaxWidth().clickable(onClick = onExpand)) {
        // Slim live accent progress hairline
        Box(modifier = Modifier.fillMaxWidth().height(2.5.dp).background(Color.White.copy(alpha = 0.10f))) {
            Box(modifier = Modifier.fillMaxWidth(pct).fillMaxHeight().background(tokens.accent))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tokens.accent.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                val art = controller.currentArt
                if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.MusicNote, null, tint = tokens.accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(controller.currentTitle.ifBlank { file.nameWithoutExtension }, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(controller.currentArtist, color = tokens.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { onToggleLike(file.absolutePath) }, modifier = Modifier.size(32.dp)) {
                Icon(if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", tint = if (isLiked) Color(0xFFFF4D6D) else tokens.textMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { controller.togglePlay() }, modifier = Modifier.size(34.dp)) {
                Icon(if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = tokens.accent)
            }
            IconButton(onClick = { controller.next() }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = tokens.textMain)
            }
            IconButton(onClick = { controller.stopAndClear() }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Close, "Close", tint = tokens.textMuted, modifier = Modifier.size(17.dp))
            }
        }
    }
}
