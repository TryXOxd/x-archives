package dev.xarchives.manager.ui.players

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AspectOption(val label: String, val mode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

/**
 * Persistent video player controller!
 * Keeping ExoPlayer here prevents restart from 0:00 on Android PiP transitions
 * AND enables YouTube-style in-app floating mini video player when pressing Back!
 */
@OptIn(UnstableApi::class)
class VideoPlayerController(context: Context) {
    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()
    var queue by mutableStateOf<List<File>>(emptyList())
    var currentIndex by mutableStateOf(0)
    var isPlaying by mutableStateOf(false)
    var isExpanded by mutableStateOf(false) // true = fullscreen, false = floating mini-player
    var videoW by mutableStateOf(16)
    var videoH by mutableStateOf(9)
    var speed by mutableStateOf(1f)
    var aspectIdx by mutableStateOf(0)
    var loopOne by mutableStateOf(false)
    var nightFilter by mutableStateOf(false)
    var isMuted by mutableStateOf(false)
    var pointA by mutableStateOf<Long?>(null)
    var pointB by mutableStateOf<Long?>(null)
    var currentTracks by mutableStateOf<Tracks>(Tracks.EMPTY)

    var onPipMetaChanged: ((active: Boolean, w: Int, h: Int) -> Unit)? = null
    val currentFile: File? get() = queue.getOrNull(currentIndex)

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                onPipMetaChanged?.invoke(currentFile != null && playing, videoW, videoH)
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoW = videoSize.width; videoH = videoSize.height
                    onPipMetaChanged?.invoke(currentFile != null && isPlaying, videoW, videoH)
                }
            }
            override fun onTracksChanged(tracks: Tracks) { currentTracks = tracks }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    if (loopOne) { player.seekTo(0); player.play() }
                    else if (currentIndex < queue.lastIndex) playAt(currentIndex + 1)
                }
            }
        })
    }

    fun openVideo(file: File, playlist: List<File>) {
        val list = if (playlist.isEmpty()) listOf(file) else playlist
        val sameFile = currentFile?.absolutePath == file.absolutePath
        queue = list
        val nextIdx = list.indexOfFirst { it.absolutePath == file.absolutePath }.coerceAtLeast(0)
        currentIndex = nextIdx
        isExpanded = true
        if (!sameFile || player.mediaItemCount == 0) {
            loadCurrent()
        } else {
            player.play()
        }
    }

    fun playAt(idx: Int) {
        if (idx !in queue.indices) return
        currentIndex = idx
        loadCurrent()
    }

    private fun loadCurrent() {
        val f = currentFile ?: return
        pointA = null; pointB = null
        val matchingSub = listOf("srt", "vtt")
            .map { File(f.parentFile, "${f.nameWithoutExtension}.$it") }
            .firstOrNull { it.exists() }
        val builder = MediaItem.Builder().setUri(Uri.fromFile(f))
        if (matchingSub != null) {
            builder.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(matchingSub))
                        .setMimeType(if (matchingSub.extension.lowercase() == "vtt") MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            )
        }
        player.setMediaItem(builder.build())
        player.prepare()
        player.setPlaybackSpeed(speed)
        player.volume = if (isMuted) 0f else 1f
        player.playWhenReady = true
        onPipMetaChanged?.invoke(true, videoW, videoH)
    }

    fun loadExternalSubtitle(uri: Uri) {
        val f = currentFile ?: return
        val pos = player.currentPosition
        val subMime = if (uri.toString().lowercase().endsWith(".vtt")) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
        val subCfg = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(subMime)
            .setLanguage("en")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        player.setMediaItem(
            MediaItem.Builder().setUri(Uri.fromFile(f)).setSubtitleConfigurations(listOf(subCfg)).build()
        )
        player.prepare()
        player.seekTo(pos)
        player.playWhenReady = true
    }

    fun togglePlay() { if (player.isPlaying) player.pause() else player.play() }
    fun minimizeToInAppPip() { isExpanded = false }
    fun expand() { if (currentFile != null) isExpanded = true }
    fun stopAndClose() {
        isExpanded = false
        player.stop()
        player.clearMediaItems()
        queue = emptyList()
        onPipMetaChanged?.invoke(false, 16, 9)
    }
    fun release() {
        onPipMetaChanged?.invoke(false, 16, 9)
        player.release()
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    controller: VideoPlayerController,
    tokens: GlassTokens,
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    onMinimize: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity
    val audioMgr = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    val currentFile = controller.currentFile ?: run { onClose(); return }
    val exoPlayer = controller.player

    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(1L) }
    var showControls by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }
    var showSpeedDlg by remember { mutableStateOf(false) }
    var showTracksDlg by remember { mutableStateOf(false) }
    var showPlaylistDlg by remember { mutableStateOf(false) }

    // MX gesture states
    var containerSize by remember { mutableStateOf(IntSize(1, 1)) }
    var hudMode by remember { mutableStateOf<String?>(null) }
    var hudText by remember { mutableStateOf("") }
    var hudFraction by remember { mutableStateOf(0f) }
    var brightness by remember { mutableStateOf(0.6f) }
    var volumeFrac by remember { mutableStateOf(audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    var dragAxis by remember { mutableStateOf(0) }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) controller.loadExternalSubtitle(uri)
    }

    // Hide phone Status Bar & Navigation Bar cleanly during fullscreen video playback!
    DisposableEffect(isInPipMode) {
        val win = activity?.window
        win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsCtrl = if (win != null) WindowCompat.getInsetsController(win, view) else null
        insetsCtrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsCtrl?.hide(WindowInsetsCompat.Type.systemBars())
        val initB = win?.attributes?.screenBrightness ?: -1f
        if (initB in 0f..1f) brightness = initB
        onDispose {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsCtrl?.show(WindowInsetsCompat.Type.systemBars())
            if (!isInPipMode) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(exoPlayer, controller.isPlaying, controller.pointA, controller.pointB) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(1L)
            val a = controller.pointA; val b = controller.pointB
            if (a != null && b != null && b > a && positionMs >= b) exoPlayer.seekTo(a)
            delay(200)
        }
    }

    LaunchedEffect(showControls, controller.isPlaying, controlsLocked) {
        if (showControls && controller.isPlaying && !controlsLocked) {
            delay(3600)
            showControls = false
        }
    }
    LaunchedEffect(hudMode, hudText) {
        if (hudMode == "tap") {
            delay(700)
            hudMode = null
        }
    }

    val resizeMode = AspectOption.entries[controller.aspectIdx].mode

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .pointerInput(controlsLocked, isInPipMode) {
                if (isInPipMode) return@pointerInput
                detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { offset ->
                        if (controlsLocked) { showControls = true; return@detectTapGestures }
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        when {
                            offset.x < w * 0.35f -> {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                hudMode = "tap"; hudText = "« -10s"
                            }
                            offset.x > w * 0.65f -> {
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs))
                                hudMode = "tap"; hudText = "+10s »"
                            }
                            else -> {
                                controller.togglePlay()
                                hudMode = "tap"; hudText = if (exoPlayer.isPlaying) "Playing" else "Paused"
                            }
                        }
                    }
                )
            }
            .pointerInput(controlsLocked, isInPipMode, durationMs) {
                if (controlsLocked || isInPipMode) return@pointerInput
                var startSeekMs = 0L
                var accumX = 0f
                detectDragGestures(
                    onDragStart = { startOffset ->
                        dragAxis = 0
                        startSeekMs = exoPlayer.currentPosition
                        accumX = 0f
                        if (startOffset.x < containerSize.width * 0.5f) {
                            val cur = activity?.window?.attributes?.screenBrightness ?: brightness
                            if (cur in 0f..1f) brightness = cur
                        } else {
                            volumeFrac = audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                        }
                    },
                    onDragEnd = {
                        seekPreviewMs?.let { exoPlayer.seekTo(it) }
                        seekPreviewMs = null
                        if (hudMode != "tap") hudMode = null
                        dragAxis = 0
                    },
                    onDragCancel = { seekPreviewMs = null; hudMode = null; dragAxis = 0 },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (dragAxis == 0) {
                            dragAxis = if (abs(dragAmount.x) > abs(dragAmount.y) * 1.15f) 1
                            else if (change.position.x < containerSize.width * 0.5f) 2 else 3
                        }
                        when (dragAxis) {
                            1 -> {
                                accumX += dragAmount.x
                                val deltaMs = ((accumX / containerSize.width.coerceAtLeast(1)) * 90_000f).toLong()
                                val target = (startSeekMs + deltaMs).coerceIn(0L, durationMs)
                                seekPreviewMs = target
                                hudMode = "seek"
                                val sign = if (deltaMs >= 0) "+" else "-"
                                hudText = "$sign${fmtTime(abs(deltaMs))} • ${fmtTime(target)}"
                            }
                            2 -> {
                                val h = containerSize.height.coerceAtLeast(1).toFloat()
                                brightness = (brightness - dragAmount.y / (h * 0.75f)).coerceIn(0.02f, 1f)
                                activity?.window?.let { win ->
                                    val lp = win.attributes; lp.screenBrightness = brightness; win.attributes = lp
                                }
                                hudMode = "bright"; hudFraction = brightness; hudText = "${(brightness * 100).toInt()}%"
                            }
                            3 -> {
                                val h = containerSize.height.coerceAtLeast(1).toFloat()
                                volumeFrac = (volumeFrac - dragAmount.y / (h * 0.75f)).coerceIn(0f, 1f)
                                val tv = (volumeFrac * maxVol).toInt().coerceIn(0, maxVol)
                                audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, tv, 0)
                                hudMode = "vol"; hudFraction = volumeFrac; hudText = "${(volumeFrac * 100).toInt()}%"
                            }
                        }
                    }
                )
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    this.resizeMode = resizeMode
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) view.player = exoPlayer
                view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        if (controller.nightFilter && !isInPipMode) {
            Box(Modifier.fillMaxSize().background(Color(0x38FF8C00)))
        }

        // Gesture HUD
        if (!isInPipMode && hudMode != null) {
            when (hudMode) {
                "bright", "vol" -> {
                    GlassCard(tokens = tokens, popup = true, radius = 18.dp, modifier = Modifier.align(if (hudMode == "bright") Alignment.CenterStart else Alignment.CenterEnd).padding(22.dp)) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (hudMode == "bright") Icons.Rounded.BrightnessHigh else Icons.AutoMirrored.Rounded.VolumeUp, null, tint = tokens.accent, modifier = Modifier.size(20.dp))
                            Box(modifier = Modifier.width(5.dp).height(96.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.BottomCenter) {
                                Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(hudFraction.coerceIn(0f, 1f)).clip(CircleShape).background(tokens.accent))
                            }
                            Text(hudText, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 10.sp)
                        }
                    }
                }
                else -> {
                    GlassCard(tokens = tokens, popup = true, radius = 999.dp, modifier = Modifier.align(Alignment.Center)) {
                        Text(hudText, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                    }
                }
            }
        }

        // Ultra-Compact Frosted Glass Controls (leaves ~85%+ of video completely open!)
        AnimatedVisibility(visible = showControls && !isInPipMode, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0x88000000), Color.Transparent, Color.Transparent, Color(0x99000000))))
            ) {
                // Slim Top Glass Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x660B101D))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = onMinimize, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    if (!controlsLocked) {
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(currentFile.nameWithoutExtension, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${controller.videoW}×${controller.videoH}", color = tokens.accent, fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                        TopGlassIcon(Icons.Rounded.PictureInPictureAlt, "PiP", Color.White, onEnterPip)
                        TopGlassIcon(Icons.Rounded.Subtitles, "Tracks", Color.White) { showTracksDlg = true }
                        if (controller.queue.size > 1) TopGlassIcon(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", Color.White) { showPlaylistDlg = true }
                        TopGlassIcon(if (controller.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, "Mute", if (controller.isMuted) tokens.warn else Color.White) {
                            controller.isMuted = !controller.isMuted; exoPlayer.volume = if (controller.isMuted) 0f else 1f
                        }
                        TopGlassIcon(Icons.Rounded.ScreenRotation, "Rotate", Color.White) {
                            isLandscape = !isLandscape
                            activity?.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                        TopGlassIcon(Icons.Rounded.Close, "Close", Color.White.copy(alpha = 0.85f), onClose)
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    IconButton(
                        onClick = { controlsLocked = !controlsLocked },
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(if (controlsLocked) tokens.accent else Color.Transparent)
                    ) {
                        Icon(if (controlsLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Lock", tint = if (controlsLocked) tokens.onAccent else Color.White, modifier = Modifier.size(17.dp))
                    }
                }

                // Compact Center Play/Seek Buttons
                if (!controlsLocked) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (controller.queue.size > 1) {
                            IconButton(
                                onClick = { if (controller.currentIndex > 0) controller.playAt(controller.currentIndex - 1) },
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x660B101D)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            ) { Icon(Icons.Rounded.SkipPrevious, "Prev", tint = Color.White, modifier = Modifier.size(22.dp)) }
                        }
                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0x660B101D)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        ) { Icon(Icons.Rounded.Replay10, "-10s", tint = Color.White, modifier = Modifier.size(24.dp)) }

                        IconButton(
                            onClick = { controller.togglePlay() },
                            modifier = Modifier.size(58.dp).clip(CircleShape).background(tokens.accent).border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        ) {
                            Icon(if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = tokens.onAccent, modifier = Modifier.size(32.dp))
                        }

                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)) },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0x660B101D)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        ) { Icon(Icons.Rounded.Forward10, "+10s", tint = Color.White, modifier = Modifier.size(24.dp)) }

                        if (controller.queue.size > 1) {
                            IconButton(
                                onClick = { if (controller.currentIndex < controller.queue.lastIndex) controller.playAt(controller.currentIndex + 1) },
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x660B101D)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            ) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(22.dp)) }
                        }
                    }

                    // Slim Bottom Frosted-Glass Capsule with ICON-ONLY action buttons!
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0x700B101D))
                            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Slider(
                            value = ((seekPreviewMs ?: positionMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { f -> exoPlayer.seekTo((f * durationMs).toLong()) },
                            colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier.height(26.dp)
                        )
                        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${fmtTime(positionMs)} / ${fmtTime(durationMs)}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                BottomVideoIcon(Icons.Rounded.RepeatOn, "A-B Loop", controller.pointA != null, tokens) {
                                    when {
                                        controller.pointA == null -> controller.pointA = exoPlayer.currentPosition
                                        controller.pointB == null -> { val b = exoPlayer.currentPosition; if (b > (controller.pointA ?: 0L)) controller.pointB = b else controller.pointA = null }
                                        else -> { controller.pointA = null; controller.pointB = null }
                                    }
                                }
                                BottomVideoIcon(if (controller.loopOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Loop", controller.loopOne, tokens) {
                                    controller.loopOne = !controller.loopOne
                                }
                                BottomVideoIcon(Icons.Rounded.Bedtime, "Night Filter", controller.nightFilter, tokens) {
                                    controller.nightFilter = !controller.nightFilter
                                }
                                BottomVideoIcon(Icons.Rounded.Speed, "Speed", controller.speed != 1f, tokens) { showSpeedDlg = true }
                                BottomVideoIcon(Icons.Rounded.AspectRatio, "Aspect", controller.aspectIdx != 0, tokens) {
                                    controller.aspectIdx = (controller.aspectIdx + 1) % AspectOption.entries.size
                                }
                            }
                        }
                    }
                }
            }
        }

        // Speed Picker Dialog
        if (showSpeedDlg) {
            Dialog(onDismissRequest = { showSpeedDlg = false }) {
                GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Playback Speed", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        listOf(listOf(0.25f, 0.5f, 0.75f, 1f), listOf(1.25f, 1.5f, 1.75f, 2f), listOf(2.5f, 3f)).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { spVal ->
                                    val act = controller.speed == spVal
                                    Box(
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (act) tokens.accent else tokens.glassSoft).clickable {
                                            controller.speed = spVal; exoPlayer.setPlaybackSpeed(spVal); showSpeedDlg = false
                                        }.padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${spVal}x", color = if (act) tokens.onAccent else tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Audio & Subtitles Dialog
        if (showTracksDlg) {
            Dialog(onDismissRequest = { showTracksDlg = false }) {
                GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Audio & Subtitles", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.accent).clickable {
                                showTracksDlg = false; subtitlePicker.launch("*/*")
                            }.padding(12.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.AddCircleOutline, null, tint = tokens.onAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Load External Subtitle (.srt / .vtt)", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        val audioGroups = controller.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        if (audioGroups.isNotEmpty()) {
                            Text("Audio Tracks", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            audioGroups.forEachIndexed { gi, g ->
                                val fmt = g.getTrackFormat(0)
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tokens.glassSoft).clickable {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                                        showTracksDlg = false
                                    }.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${fmt.language ?: "Track ${gi + 1}"} • ${fmt.channelCount}ch", color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    if (g.isSelected) Icon(Icons.Rounded.Check, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        val textGroups = controller.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                        if (textGroups.isNotEmpty()) {
                            Text("Subtitles", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tokens.glassSoft).clickable {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                                    showTracksDlg = false
                                }.padding(10.dp)
                            ) { Text("Off", color = tokens.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            textGroups.forEachIndexed { gi, g ->
                                val fmt = g.getTrackFormat(0)
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tokens.glassSoft).clickable {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                                        showTracksDlg = false
                                    }.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(fmt.label ?: fmt.language ?: "Subtitle ${gi + 1}", color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    if (g.isSelected) Icon(Icons.Rounded.Check, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Playlist Drawer
        if (showPlaylistDlg) {
            Dialog(onDismissRequest = { showPlaylistDlg = false }) {
                GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp, modifier = Modifier.fillMaxWidth().fillMaxHeight(0.65f)) {
                    Text("Playlist (${controller.queue.size})", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp, modifier = Modifier.padding(16.dp))
                    HorizontalDivider(color = tokens.borderSoft)
                    LazyColumn(modifier = Modifier.weight(1f).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(controller.queue) { idx, vf ->
                            val act = idx == controller.currentIndex
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (act) tokens.accent.copy(alpha = 0.22f) else Color.Transparent).clickable { controller.playAt(idx); showPlaylistDlg = false }.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(if (act) Icons.Rounded.PlayArrow else Icons.Rounded.Movie, null, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(18.dp))
                                Text(vf.name, color = if (act) tokens.accent else tokens.textMain, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * YouTube-style draggable floating In-App Mini Video Player!
 * Plays smoothly over Files / Storage / Media when you press Back inside the Video Player.
 */
@OptIn(UnstableApi::class)
@Composable
fun FloatingMiniVideoPlayer(
    controller: VideoPlayerController,
    tokens: GlassTokens,
    onExpand: () -> Unit,
    onEnterPip: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (controller.currentFile == null) return
    var offX by remember { mutableStateOf(0f) }
    var offY by remember { mutableStateOf(0f) }

    Box(
        modifier = modifier
            .offset { IntOffset(offX.roundToInt(), offY.roundToInt()) }
            .size(width = 216.dp, height = 126.dp)
            .shadow(16.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
            .border(1.5.dp, tokens.accent.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offX += dragAmount.x
                    offY += dragAmount.y
                }
            }
            .clickable(onClick = onExpand)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = controller.player
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            update = { view ->
                if (view.player !== controller.player) view.player = controller.player
            },
            modifier = Modifier.fillMaxSize()
        )
        // Subtle overlay mini controls
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.56f))
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onEnterPip, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.PictureInPictureAlt, "System PiP", tint = Color.White, modifier = Modifier.size(14.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Rounded.Close, "Close", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                controller.currentFile?.nameWithoutExtension ?: "",
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { controller.togglePlay() }, modifier = Modifier.size(26.dp)) {
                Icon(if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = tokens.accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TopGlassIcon(icon: ImageVector, desc: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BottomVideoIcon(icon: ImageVector, desc: String, active: Boolean, tokens: GlassTokens, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (active) tokens.accent.copy(alpha = 0.28f) else Color.Transparent)
            .border(if (active) 1.dp else 0.dp, if (active) tokens.accent else Color.Transparent, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = if (active) tokens.accent else Color.White.copy(alpha = 0.88f), modifier = Modifier.size(17.dp))
    }
}

fun fmtTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
