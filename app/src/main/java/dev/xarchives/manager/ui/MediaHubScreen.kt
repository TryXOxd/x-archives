package dev.xarchives.manager.ui

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.core.ThumbnailCache
import dev.xarchives.manager.data.*
import dev.xarchives.manager.ui.players.fmtTime
import java.io.File
import java.util.UUID

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MediaHubScreen(
    section: MediaSection,
    onSectionChange: (MediaSection) -> Unit,
    audioTracks: List<AudioTrackItem>,
    videos: List<VideoLibraryItem>,
    documents: List<File>,
    likedSongs: Set<String>,
    playlists: List<UserPlaylist>,
    settings: AppSettings,
    tokens: GlassTokens,
    currentPlayingPath: String?,
    onPlayAudio: (File, List<File>) -> Unit,
    onToggleLike: (String) -> Unit,
    onSavePlaylists: (List<UserPlaylist>) -> Unit,
    onPlayVideo: (File, List<File>) -> Unit,
    onOpenDocument: (File) -> Unit,
    onFileAction: (File) -> Unit,
    onToast: (String) -> Unit
) {
    var mediaSearch by remember { mutableStateOf("") }
    var audioSub by remember { mutableStateOf(0) } // 0=All Songs, 1=Liked, 2=Playlists
    var activePlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var addToPlaylistTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var docFilter by remember { mutableStateOf("All") }
    var videoSort by remember { mutableStateOf(0) } // 0=Newest, 1=Name, 2=Size, 3=Duration

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        // Primary Section Switcher: Audio | Videos | Docs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(tokens.radiusSm))
                .background(tokens.glassBg)
                .border(1.dp, tokens.border, RoundedCornerShape(tokens.radiusSm))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                MediaSection.AUDIO to Icons.Rounded.MusicNote,
                MediaSection.VIDEOS to Icons.Rounded.VideoLibrary,
                MediaSection.DOCS to Icons.Rounded.Description
            ).forEach { (sec, ico) ->
                val act = sec == section
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(tokens.radiusSm - 3.dp))
                        .background(if (act) tokens.accent else Color.Transparent)
                        .clickable { onSectionChange(sec); mediaSearch = "" }
                        .padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(ico, sec.label, tint = if (act) tokens.onAccent else tokens.textMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(sec.label, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Compact Search inside active Media section
        OutlinedTextField(
            value = mediaSearch,
            onValueChange = { mediaSearch = it },
            placeholder = {
                Text(
                    when (section) {
                        MediaSection.AUDIO -> "Search songs (>40s)..."
                        MediaSection.VIDEOS -> "Search all videos..."
                        MediaSection.DOCS -> "Search PDF, HTML, DOCX, TXT..."
                    },
                    color = tokens.textMuted, fontSize = 12.sp
                )
            },
            singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = tokens.accent, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (mediaSearch.isNotEmpty()) IconButton(onClick = { mediaSearch = "" }) {
                    Icon(Icons.Rounded.Close, null, tint = tokens.textMuted, modifier = Modifier.size(16.dp))
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = tokens.textMain,
                unfocusedTextColor = tokens.textMain,
                focusedBorderColor = tokens.accent,
                unfocusedBorderColor = tokens.borderSoft
            ),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        )

        androidx.compose.animation.AnimatedContent(
            targetState = section,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(210)) +
                    androidx.compose.animation.scaleIn(initialScale = 0.97f, animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.85f))) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(130))
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "mediaSectionAnim"
        ) { activeSec ->
            Column(modifier = Modifier.fillMaxSize()) {
        when (activeSec) {
            MediaSection.AUDIO -> {
                val activePl = playlists.firstOrNull { it.id == activePlaylistId }
                // Sub-tabs: All Songs | Liked | Playlists
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("All (${audioTracks.size})", "Liked (${likedSongs.size})", "Playlists (${playlists.size})").forEachIndexed { idx, lbl ->
                        val act = audioSub == idx
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (act) tokens.accent.copy(alpha = 0.24f) else tokens.glassBg)
                                .border(1.dp, if (act) tokens.accent else tokens.borderSoft, CircleShape)
                                .clickable { audioSub = idx; if (idx != 2) activePlaylistId = null }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(lbl, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (audioSub == 2 && activePl == null) {
                    // Playlists list
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Your Playlists", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        AccentPillButton(tokens = tokens, onClick = { showCreatePlaylist = true }) {
                            Icon(Icons.Rounded.Add, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Playlist", color = tokens.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (playlists.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("No playlists yet — tap + New Playlist!", color = tokens.textMuted, fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
                            items(playlists, key = { it.id }) { pl ->
                                GlassCard(tokens = tokens, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth().clickable { activePlaylistId = pl.id }) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tokens.accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = tokens.accent, modifier = Modifier.size(26.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.name, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text("${pl.trackPaths.size} song(s)", color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                        }
                                        IconButton(onClick = {
                                            onSavePlaylists(playlists.filterNot { it.id == pl.id })
                                            onToast("Deleted ${pl.name}")
                                        }) { Icon(Icons.Rounded.DeleteOutline, "Delete", tint = tokens.danger) }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val baseList = when {
                        audioSub == 1 -> audioTracks.filter { likedSongs.contains(it.path) }
                        activePl != null -> audioTracks.filter { activePl.trackPaths.contains(it.path) }
                        else -> audioTracks
                    }
                    val filtered = if (mediaSearch.isBlank()) baseList else baseList.filter {
                        it.title.contains(mediaSearch, true) || it.artist.contains(mediaSearch, true)
                    }

                    // Header bar with Back (if playlist) + Play All / Shuffle
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        if (activePl != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { activePlaylistId = null }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(activePl.name, color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            }
                        } else {
                            Text("${filtered.size} songs (>40s)", color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        if (filtered.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Play All",
                                    color = tokens.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(tokens.accent).clickable {
                                        onPlayAudio(filtered.first().file, filtered.map { it.file })
                                    }.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                                Text(
                                    "Shuffle",
                                    color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, CircleShape).clickable {
                                        val sh = filtered.shuffled()
                                        onPlayAudio(sh.first().file, sh.map { it.file })
                                    }.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(if (audioSub == 1) "Tap ♥ on any song to like it" else "No songs longer than 40s found", color = tokens.textMuted, fontSize = 13.sp)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
                            items(filtered, key = { it.path }) { track ->
                                val isPlaying = currentPlayingPath == track.path
                                val liked = likedSongs.contains(track.path)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(tokens.radiusSm))
                                        .background(if (isPlaying) tokens.accent.copy(alpha = 0.22f) else tokens.glassBg)
                                        .border(1.dp, if (isPlaying) tokens.accent else tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                                        .combinedClickable(
                                            onClick = { onPlayAudio(track.file, filtered.map { it.file }) },
                                            onLongClick = { onFileAction(track.file) }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MediaThumb(track.file, isVideo = false, tokens = tokens, sizeDp = 44)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        NameGlassPill(tokens, settings.nameStyle) {
                                            Text(track.title, color = if (isPlaying) tokens.accent else tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("${track.artist} • ${fmtTime(track.durationMs)}", color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { onToggleLike(track.path) }, modifier = Modifier.size(30.dp)) {
                                        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", tint = if (liked) Color(0xFFFF4D6D) else tokens.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { addToPlaylistTrack = track }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist", tint = tokens.textMuted, modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = { onFileAction(track.file) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.MoreVert, "More", tint = tokens.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            MediaSection.VIDEOS -> {
                val filtered = videos.filter { mediaSearch.isBlank() || it.title.contains(mediaSearch, true) || it.folderName.contains(mediaSearch, true) }
                val sorted = when (videoSort) {
                    1 -> filtered.sortedBy { it.title.lowercase() }
                    2 -> filtered.sortedByDescending { it.sizeBytes }
                    3 -> filtered.sortedByDescending { it.durationMs }
                    else -> filtered.sortedByDescending { it.dateAddedSec }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${sorted.size} video(s) on device", color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    val sortLbl = listOf("Newest", "Name", "Size", "Duration")[videoSort]
                    Text(
                        "Sort: $sortLbl",
                        color = tokens.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(tokens.glassSoft).clickable { videoSort = (videoSort + 1) % 4 }.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (sorted.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("No videos found on device", color = tokens.textMuted) }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
                        items(sorted, key = { it.path }) { vid ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(tokens.radiusSm))
                                    .background(tokens.glassBg)
                                    .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                                    .combinedClickable(
                                        onClick = { onPlayVideo(vid.file, sorted.map { it.file }) },
                                        onLongClick = { onFileAction(vid.file) }
                                    )
                                    .padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box {
                                    MediaThumb(vid.file, isVideo = true, tokens = tokens, sizeDp = 64)
                                    Box(
                                        Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(fmtTime(vid.durationMs), color = Color.White, fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    NameGlassPill(tokens, settings.nameStyle) {
                                        Text(vid.title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    val res = if (vid.height > 0) "${vid.width}×${vid.height}" else "Video"
                                    Text("${vid.folderName} • $res • ${FormatUtils.formatBytes(vid.sizeBytes)}", color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onFileAction(vid.file) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.MoreVert, "More", tint = tokens.textMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            MediaSection.DOCS -> {
                val docChips = listOf("All", "PDF", "HTML", "Word", "CSV", "Text")
                LazyRow(modifier = Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(docChips) { ch ->
                        val act = docFilter == ch
                        Box(
                            modifier = Modifier.clip(CircleShape).background(if (act) tokens.accent else tokens.glassBg).border(1.dp, if (act) Color.White.copy(alpha = 0.3f) else tokens.borderSoft, CircleShape).clickable { docFilter = ch }.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(ch, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                val filteredDocs = documents.filter { f ->
                    val ext = f.extension.lowercase()
                    val catOk = when (docFilter) {
                        "PDF" -> ext == "pdf"
                        "HTML" -> ext == "html" || ext == "htm"
                        "Word" -> ext in setOf("docx", "doc", "odt", "rtf")
                        "CSV" -> ext == "csv" || ext == "xlsx"
                        "Text" -> ext in setOf("txt", "md", "json", "xml", "log", "yaml", "yml")
                        else -> true
                    }
                    catOk && (mediaSearch.isBlank() || f.name.contains(mediaSearch, true))
                }
                if (filteredDocs.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("No documents found", color = tokens.textMuted) }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(bottom = 100.dp)) {
                        items(filteredDocs, key = { it.absolutePath }) { f ->
                            val fake = FileEntry(f, f.name, f.absolutePath, false, f.length(), f.lastModified(), f.extension.lowercase())
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(tokens.radiusSm))
                                    .background(tokens.glassBg)
                                    .border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm))
                                    .combinedClickable(
                                        onClick = { onOpenDocument(f) },
                                        onLongClick = { onFileAction(f) }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RealisticFileIcon(fake, settings.iconPack, settings.folderTint, tokens.accent, 40.dp)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    NameGlassPill(tokens, settings.nameStyle) {
                                        Text(f.name, color = tokens.textMain, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("${f.extension.uppercase()} • ${FormatUtils.formatBytes(f.length())} • ${FormatUtils.timeAgo(f.lastModified())}", color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                }
                                IconButton(onClick = { onFileAction(f) }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.MoreVert, "More", tint = tokens.textMuted, modifier = Modifier.size(18.dp))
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

    if (showCreatePlaylist) {
        InputNameDialog("New Playlist", "", "e.g. Gym Beats", "Create", tokens, onConfirm = { nm ->
            val updated = playlists + UserPlaylist(UUID.randomUUID().toString(), nm, emptyList())
            onSavePlaylists(updated)
            showCreatePlaylist = false
            onToast("Created playlist \"$nm\"")
        }) { showCreatePlaylist = false }
    }

    addToPlaylistTrack?.let { tr ->
        Dialog(onDismissRequest = { addToPlaylistTrack = null }) {
            GlassCard(tokens = tokens, popup = true, radius = 24.dp) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add to Playlist", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(tr.title, color = tokens.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (playlists.isEmpty()) {
                        AccentPillButton(tokens = tokens, onClick = { addToPlaylistTrack = null; showCreatePlaylist = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Create First Playlist", color = tokens.onAccent, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        playlists.forEach { pl ->
                            val has = pl.trackPaths.contains(tr.path)
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable {
                                    val newTracks = if (has) pl.trackPaths - tr.path else pl.trackPaths + tr.path
                                    onSavePlaylists(playlists.map { if (it.id == pl.id) it.copy(trackPaths = newTracks) else it })
                                    onToast(if (has) "Removed from ${pl.name}" else "Added to ${pl.name}")
                                    addToPlaylistTrack = null
                                }.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pl.name, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Icon(if (has) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline, null, tint = if (has) tokens.ok else tokens.accent)
                            }
                        }
                    }
                    TextButton(onClick = { addToPlaylistTrack = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Close", color = tokens.textMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaThumb(file: File, isVideo: Boolean, tokens: GlassTokens, sizeDp: Int) {
    var bmp by remember(file.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.absolutePath) { bmp = ThumbnailCache.getThumbnail(file, 160)?.asImageBitmap() }
    Box(
        modifier = Modifier
            .size(width = if (isVideo) (sizeDp * 1.38f).dp else sizeDp.dp, height = sizeDp.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.accent.copy(alpha = 0.20f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        val loaded = bmp
        if (loaded != null) {
            Image(loaded, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(if (isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote, null, tint = tokens.accent, modifier = Modifier.size(22.dp))
        }
    }
}
