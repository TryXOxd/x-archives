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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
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

private enum class AspectOption(val label: String, val mode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    initialFile: File,
    playlist: List<File>,
    tokens: GlassTokens,
    isInPipMode: Boolean = false,
    onPipStateChanged: (playing: Boolean, width: Int, height: Int) -> Unit = { _, _, _ -> },
    onEnterPip: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val audioMgr = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audioMgr.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    val queue = remember(initialFile, playlist) {
        if (playlist.isEmpty()) listOf(initialFile) else playlist
    }
    var currentIndex by remember(initialFile) {
        mutableStateOf(queue.indexOfFirst { it.absolutePath == initialFile.absolutePath }.coerceAtLeast(0))
    }
    val currentFile = queue[currentIndex]

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    }

    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(1L) }
    var videoW by remember { mutableStateOf(16) }
    var videoH by remember { mutableStateOf(9) }
    var showControls by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    var aspectIdx by remember { mutableStateOf(0) }
    var isLandscape by remember { mutableStateOf(false) }
    var isMuted by remember { mutableStateOf(false) }
    var loopOne by remember { mutableStateOf(false) }
    var nightFilter by remember { mutableStateOf(false) }

    // A-B Repeat Loop
    var pointA by remember { mutableStateOf<Long?>(null) }
    var pointB by remember { mutableStateOf<Long?>(null) }

    // Dialogs & Drawers
    var showSpeedDlg by remember { mutableStateOf(false) }
    var showTracksDlg by remember { mutableStateOf(false) }
    var showPlaylistDlg by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf<Tracks>(Tracks.EMPTY) }
    var externalSubUri by remember { mutableStateOf<Uri?>(null) }

    // MX Player-style gesture HUD states
    var containerSize by remember { mutableStateOf(IntSize(1, 1)) }
    var hudMode by remember { mutableStateOf<String?>(null) } // "bright", "vol", "seek", "tap"
    var hudText by remember { mutableStateOf("") }
    var hudFraction by remember { mutableStateOf(0f) }
    var brightness by remember { mutableStateOf(0.6f) }
    var volumeFrac by remember { mutableStateOf(audioMgr.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    var dragAxis by remember { mutableStateOf(0) } // 0=none, 1=horiz, 2=vert-left, 3=vert-right

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            externalSubUri = uri
            val pos = exoPlayer.currentPosition
            val subMime = if (uri.toString().lowercase().endsWith(".vtt")) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
            val subCfg = MediaItem.SubtitleConfiguration.Builder(uri)
                .setMimeType(subMime)
                .setLanguage("en")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            exoPlayer.setMediaItem(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(currentFile))
                    .setSubtitleConfigurations(listOf(subCfg))
                    .build()
            )
            exoPlayer.prepare()
            exoPlayer.seekTo(pos)
            exoPlayer.playWhenReady = true
        }
    }

    // Keep screen awake during video playback & restore orientation/brightness on exit
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val initB = activity?.window?.attributes?.screenBrightness ?: -1f
        if (initB in 0f..1f) brightness = initB
        onDispose {
            onPipStateChanged(false, 16, 9)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            exoPlayer.release()
        }
    }

    LaunchedEffect(currentFile.absolutePath) {
        pointA = null; pointB = null; externalSubUri = null
        // Auto-load matching .srt/.vtt file next to the video if present
        val matchingSub = listOf("srt", "vtt").map { File(currentFile.parentFile, "${currentFile.nameWithoutExtension}.$it") }.firstOrNull { it.exists() }
        val builder = MediaItem.Builder().setUri(Uri.fromFile(currentFile))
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
        exoPlayer.setMediaItem(builder.build())
        exoPlayer.prepare()
        exoPlayer.setPlaybackSpeed(speed)
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                onPipStateChanged(playing, videoW, videoH)
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoW = videoSize.width; videoH = videoSize.height
                    onPipStateChanged(isPlaying, videoW, videoH)
                }
            }
            override fun onTracksChanged(tracks: Tracks) { currentTracks = tracks }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(1L)
                    onPipStateChanged(isPlaying, videoW, videoH)
                }
                if (state == Player.STATE_ENDED) {
                    if (loopOne) { exoPlayer.seekTo(0); exoPlayer.play() }
                    else if (currentIndex < queue.lastIndex) currentIndex++
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    // Smooth ticker + A-B loop check
    LaunchedEffect(exoPlayer, isPlaying, pointA, pointB) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(1L)
            val a = pointA; val b = pointB
            if (a != null && b != null && b > a && positionMs >= b) {
                exoPlayer.seekTo(a)
            }
            delay(200)
        }
    }

    // Auto-hide controls & transient tap badge
    LaunchedEffect(showControls, isPlaying, controlsLocked) {
        if (showControls && isPlaying && !controlsLocked) {
            delay(3800)
            showControls = false
        }
    }
    LaunchedEffect(hudMode, hudText) {
        if (hudMode == "tap") {
            delay(750)
            hudMode = null
        }
    }

    val resizeMode = AspectOption.entries[aspectIdx].mode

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
                                if (exoPlayer.isPlaying) { exoPlayer.pause(); hudText = "Paused" }
                                else { exoPlayer.play(); hudText = "Playing" }
                                hudMode = "tap"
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
                    onDragCancel = {
                        seekPreviewMs = null
                        hudMode = null
                        dragAxis = 0
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        if (dragAxis == 0) {
                            dragAxis = if (abs(dragAmount.x) > abs(dragAmount.y) * 1.15f) {
                                1
                            } else if (change.position.x < containerSize.width * 0.5f) 2 else 3
                        }
                        when (dragAxis) {
                            1 -> {
                                accumX += dragAmount.x
                                val deltaMs = ((accumX / containerSize.width.coerceAtLeast(1)) * 90_000f).toLong()
                                val target = (startSeekMs + deltaMs).coerceIn(0L, durationMs)
                                seekPreviewMs = target
                                hudMode = "seek"
                                val sign = if (deltaMs >= 0) "+" else "-"
                                hudText = "$sign${fmtTime(abs(deltaMs))}  •  ${fmtTime(target)}"
                            }
                            2 -> {
                                val h = containerSize.height.coerceAtLeast(1).toFloat()
                                brightness = (brightness - dragAmount.y / (h * 0.75f)).coerceIn(0.02f, 1f)
                                activity?.window?.let { win ->
                                    val lp = win.attributes
                                    lp.screenBrightness = brightness
                                    win.attributes = lp
                                }
                                hudMode = "bright"
                                hudFraction = brightness
                                hudText = "${(brightness * 100).toInt()}%"
                            }
                            3 -> {
                                val h = containerSize.height.coerceAtLeast(1).toFloat()
                                volumeFrac = (volumeFrac - dragAmount.y / (h * 0.75f)).coerceIn(0f, 1f)
                                val targetVol = (volumeFrac * maxVol).toInt().coerceIn(0, maxVol)
                                audioMgr.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                hudMode = "vol"
                                hudFraction = volumeFrac
                                hudText = "${(volumeFrac * 100).toInt()}%"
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
            update = { view -> view.resizeMode = resizeMode },
            modifier = Modifier.fillMaxSize()
        )

        // Eye-comfort night warm tint overlay
        if (nightFilter && !isInPipMode) {
            Box(Modifier.fillMaxSize().background(Color(0x38FF8C00)))
        }

        // MX-style Floating Gesture HUD (Brightness / Volume / Seek / Double-Tap)
        if (!isInPipMode && hudMode != null) {
            when (hudMode) {
                "bright", "vol" -> {
                    GlassCard(tokens = tokens, popup = true, radius = 20.dp, modifier = Modifier.align(if (hudMode == "bright") Alignment.CenterStart else Alignment.CenterEnd).padding(28.dp)) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(if (hudMode == "bright") Icons.Rounded.BrightnessHigh else Icons.AutoMirrored.Rounded.VolumeUp, null, tint = tokens.accent, modifier = Modifier.size(22.dp))
                            Box(modifier = Modifier.width(6.dp).height(110.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.BottomCenter) {
                                Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(hudFraction.coerceIn(0f, 1f)).clip(CircleShape).background(tokens.accent))
                            }
                            Text(hudText, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 11.sp)
                        }
                    }
                }
                else -> {
                    GlassCard(tokens = tokens, popup = true, radius = 999.dp, modifier = Modifier.align(Alignment.Center)) {
                        Text(hudText, color = Color.White, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                    }
                }
            }
        }

        // Glass Overlay Controls (hidden cleanly when in Picture-in-Picture mode!)
        AnimatedVisibility(visible = showControls && !isInPipMode, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xC2000000), Color.Transparent, Color.Transparent, Color(0xD2000000))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                // Top Pro Toolbar (Back, Title/Res, PiP, Audio/Sub, Playlist, Mute, Rotate, Lock)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp).align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0x66000000))) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    if (!controlsLocked) {
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                            Text(currentFile.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${videoW}×${videoH} • ${currentIndex + 1}/${queue.size}", color = tokens.accent, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onEnterPip, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0x55000000))) {
                            Icon(Icons.Rounded.PictureInPictureAlt, "PiP Mode", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { showTracksDlg = true }, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0x55000000))) {
                            Icon(Icons.Rounded.Subtitles, "Audio & Subtitles", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        if (queue.size > 1) {
                            IconButton(onClick = { showPlaylistDlg = true }, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0x55000000))) {
                                Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Playlist", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                        IconButton(onClick = { isMuted = !isMuted; exoPlayer.volume = if (isMuted) 0f else 1f }, modifier = Modifier.size(36.dp)) {
                            Icon(if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, "Mute", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = {
                            isLandscape = !isLandscape
                            activity?.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ScreenRotation, "Rotate", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    IconButton(
                        onClick = { controlsLocked = !controlsLocked },
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(if (controlsLocked) tokens.accent else Color(0x66000000))
                    ) {
                        Icon(if (controlsLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Lock", tint = if (controlsLocked) tokens.onAccent else Color.White, modifier = Modifier.size(19.dp))
                    }
                }

                // Center Play/Seek Controls
                if (!controlsLocked) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (queue.size > 1) {
                            IconButton(
                                onClick = { if (currentIndex > 0) currentIndex-- },
                                modifier = Modifier.size(46.dp).clip(CircleShape).background(Color(0x66000000))
                            ) { Icon(Icons.Rounded.SkipPrevious, "Prev", tint = Color.White, modifier = Modifier.size(28.dp)) }
                        }
                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                            modifier = Modifier.size(52.dp).clip(CircleShape).background(Color(0x66000000))
                        ) { Icon(Icons.Rounded.Replay10, "-10s", tint = Color.White, modifier = Modifier.size(28.dp)) }

                        IconButton(
                            onClick = { if (isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            modifier = Modifier.size(72.dp).clip(CircleShape).background(tokens.accent)
                        ) {
                            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = tokens.onAccent, modifier = Modifier.size(40.dp))
                        }

                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs)) },
                            modifier = Modifier.size(52.dp).clip(CircleShape).background(Color(0x66000000))
                        ) { Icon(Icons.Rounded.Forward10, "+10s", tint = Color.White, modifier = Modifier.size(28.dp)) }

                        if (queue.size > 1) {
                            IconButton(
                                onClick = { if (currentIndex < queue.lastIndex) currentIndex++ },
                                modifier = Modifier.size(46.dp).clip(CircleShape).background(Color(0x66000000))
                            ) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(28.dp)) }
                        }
                    }

                    // Bottom MX-Pro Control Bar
                    GlassCard(
                        tokens = tokens, popup = true, radius = 22.dp,
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Slider(
                                value = ((seekPreviewMs ?: positionMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { f -> exoPlayer.seekTo((f * durationMs).toLong()) },
                                colors = SliderDefaults.colors(thumbColor = tokens.accent, activeTrackColor = tokens.accent, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${fmtTime(positionMs)} / ${fmtTime(durationMs)}", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SmallVideoChip(if (pointA == null) "A-B" else if (pointB == null) "A→?" else "A-B ✓", pointA != null, tokens) {
                                        when {
                                            pointA == null -> pointA = exoPlayer.currentPosition
                                            pointB == null -> { val b = exoPlayer.currentPosition; if (b > (pointA ?: 0L)) pointB = b else pointA = null }
                                            else -> { pointA = null; pointB = null }
                                        }
                                    }
                                    SmallVideoChip("Loop", loopOne, tokens) { loopOne = !loopOne }
                                    SmallVideoChip("Night", nightFilter, tokens) { nightFilter = !nightFilter }
                                    SmallVideoChip("${speed}x", speed != 1f, tokens) { showSpeedDlg = true }
                                    SmallVideoChip(AspectOption.entries[aspectIdx].label, aspectIdx != 0, tokens) {
                                        aspectIdx = (aspectIdx + 1) % AspectOption.entries.size
                                    }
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
                GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Playback Speed", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        listOf(listOf(0.25f, 0.5f, 0.75f, 1f), listOf(1.25f, 1.5f, 1.75f, 2f), listOf(2.5f, 3f)).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { spVal ->
                                    val act = speed == spVal
                                    Box(
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (act) tokens.accent else tokens.glassSoft).clickable {
                                            speed = spVal; exoPlayer.setPlaybackSpeed(spVal); showSpeedDlg = false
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

        // Audio & Subtitle Tracks Dialog
        if (showTracksDlg) {
            Dialog(onDismissRequest = { showTracksDlg = false }) {
                GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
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
                        val audioGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        if (audioGroups.isNotEmpty()) {
                            Text("Audio Tracks", color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Black)
                            audioGroups.forEachIndexed { gi, g ->
                                val fmt = g.getTrackFormat(0)
                                val label = "${fmt.language ?: "Track ${gi + 1}"} • ${fmt.channelCount}ch"
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tokens.glassSoft).clickable {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0)).build()
                                        showTracksDlg = false
                                    }.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(label, color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    if (g.isSelected) Icon(Icons.Rounded.Check, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        val textGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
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

        // Video Playlist Drawer
        if (showPlaylistDlg) {
            Dialog(onDismissRequest = { showPlaylistDlg = false }) {
                GlassCard(tokens = tokens, popup = true, radius = 24.dp, modifier = Modifier.fillMaxWidth().fillMaxHeight(0.65f)) {
                    Text("Playlist (${queue.size})", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp, modifier = Modifier.padding(16.dp))
                    HorizontalDivider(color = tokens.borderSoft)
                    LazyColumn(modifier = Modifier.weight(1f).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(queue) { idx, vf ->
                            val act = idx == currentIndex
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (act) tokens.accent.copy(alpha = 0.22f) else Color.Transparent).clickable { currentIndex = idx; showPlaylistDlg = false }.padding(12.dp),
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

@Composable
private fun SmallVideoChip(label: String, active: Boolean, tokens: GlassTokens, onClick: () -> Unit) {
    Text(
        label,
        color = if (active) tokens.onAccent else Color.White,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) tokens.accent else Color.White.copy(alpha = 0.14f))
            .border(1.dp, if (active) Color.White.copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

fun fmtTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
