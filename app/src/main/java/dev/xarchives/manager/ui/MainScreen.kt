package dev.xarchives.manager.ui

import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import dev.xarchives.manager.R
import dev.xarchives.manager.core.*
import dev.xarchives.manager.data.*
import dev.xarchives.manager.ui.players.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "ts", "flv", "m4v")
private val AUDIO_EXTS = setOf("mp3", "flac", "ogg", "wav", "m4a", "aac", "opus")
private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
private val DOC_EXTS = setOf("pdf", "html", "htm", "docx", "odt", "csv", "md")
private val CODE_EXTS = setOf("txt", "kt", "java", "py", "js", "ts", "json", "xml", "css", "sh", "prop", "yaml", "yml", "ini", "sql", "log", "cfg", "env", "gradle")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun XArchivesRootScreen(
    store: SettingsStore,
    fileEngine: FileEngine,
    archiveEngine: ArchiveEngine,
    aiEngine: LocalAiEngine,
    onRefreshRateChanged: (Boolean) -> Unit,
    isInPipMode: Boolean = false,
    openMusicSignal: Int = 0,
    onVideoPipState: (active: Boolean, w: Int, h: Int) -> Unit = { _, _, _ -> },
    onEnterPip: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaLibrary = remember { MediaLibrary(context) }

    var settings by remember { mutableStateOf(store.load()) }
    val tokens = remember(settings) { buildGlassTokens(settings) }
    val updateSettings: (AppSettings) -> Unit = { s -> settings = s; store.save(s) }

    // Persistent Audio & Video Controllers (ZERO restart on PiP + YouTube-style in-app mini video!)
    val audioController = remember { AudioPlayerController(context) }
    val videoController = remember { VideoPlayerController(context) }
    DisposableEffect(Unit) {
        videoController.onPipMetaChanged = onVideoPipState
        onDispose {
            audioController.release()
            videoController.release()
        }
    }

    var activeViewer by remember { mutableStateOf<ActiveViewer?>(null) }
    var hasPermission by remember { mutableStateOf(fileEngine.hasAllFilesAccess()) }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        audioController.pushNotification()
    }
    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) runCatching { notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    LaunchedEffect(openMusicSignal) {
        if (openMusicSignal > 0 && audioController.currentFile != null) {
            videoController.minimizeToInAppPip()
            activeViewer = ActiveViewer.Music(audioController.currentFile!!, audioController.queue)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        hasPermission = fileEngine.hasAllFilesAccess()
    }
    val legacyPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = fileEngine.hasAllFilesAccess()
    }
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val dst = File(context.filesDir, "custom_wallpaper.jpg")
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { inp -> dst.outputStream().use { out -> inp.copyTo(out) } }
                    withContext(Dispatchers.Main) { updateSettings(settings.copy(wallpaperId = "custom", customWallpaperPath = dst.absolutePath)) }
                }
            }
        }
    }

    var currentTab by remember { mutableStateOf(settings.defaultStartTab) }
    var mediaSection by remember { mutableStateOf(MediaSection.AUDIO) }
    var category by remember { mutableStateOf(FileCategory.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showReorderDlg by remember { mutableStateOf(false) }
    var extractTargets by remember { mutableStateOf<List<File>?>(null) }
    var showTrashWindow by remember { mutableStateOf(false) }
    var returnToTrashOnViewerClose by remember { mutableStateOf(false) }
    var cleanCelebration by remember { mutableStateOf<CleanCelebrationState?>(null) }
    var showAiDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    var updateInfoDlg by remember { mutableStateOf<UpdateInfo?>(null) }

    var storageDetailCategory by remember { mutableStateOf<StorageCategoryType?>(null) }
    var storageDetailItems by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var storageDetailLoading by remember { mutableStateOf(false) }
    var playerPlaylistTarget by remember { mutableStateOf<File?>(null) }

    val initialRoot = remember(hasPermission) {
        if (hasPermission) fileEngine.rootStorageDir.absolutePath
        else (context.getExternalFilesDir(null) ?: context.filesDir).absolutePath
    }
    var tabs by remember {
        mutableStateOf(
            listOf(
                FolderTab("tab_1", "Internal", initialRoot),
                FolderTab("tab_2", "Download", File(initialRoot, "Download").let { if (it.exists()) it.absolutePath else initialRoot })
            )
        )
    }
    var activeTabId by remember { mutableStateOf("tab_1") }
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var archiveEntries by remember { mutableStateOf<List<ArchiveEntryItem>>(emptyList()) }
    var trashList by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
    var storageStats by remember { mutableStateOf<StorageStats?>(null) }
    var dupGroups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var looseCount by remember { mutableStateOf(0) }
    var aiQuery by remember { mutableStateOf("") }
    var aiInsight by remember { mutableStateOf<AiInsight?>(null) }
    var aiBusy by remember { mutableStateOf(false) }

    var audioTracks by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }
    var deviceVideos by remember { mutableStateOf<List<VideoLibraryItem>>(emptyList()) }
    var deviceDocs by remember { mutableStateOf<List<File>>(emptyList()) }
    var likedSongs by remember { mutableStateOf(store.getLikedSongs()) }
    var playlists by remember { mutableStateOf(store.getPlaylists()) }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboard by remember { mutableStateOf<ClipboardState?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var snackMessage by remember { mutableStateOf<String?>(null) }

    var contextTarget by remember { mutableStateOf<FileEntry?>(null) }
    var progressState by remember { mutableStateOf<Triple<String, String, Float>?>(null) }
    var createFolderDlg by remember { mutableStateOf(false) }
    var createFileDlg by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showCompress by remember { mutableStateOf(false) }
    var showTagFor by remember { mutableStateOf<List<String>?>(null) }
    var apkInfoDlg by remember { mutableStateOf<Pair<File, ApkInfo>?>(null) }
    var apkSafetyReport by remember { mutableStateOf<ApkSafetyReport?>(null) }
    var fileInfoDlg by remember { mutableStateOf<Triple<FileEntry, String, String>?>(null) }
    var aiReportDlg by remember { mutableStateOf<AiFileReport?>(null) }

    fun toast(msg: String) { snackMessage = msg }
    fun reload() { refreshKey++ }
    fun notifyMediaScan(vararg paths: String) {
        runCatching { MediaScannerConnection.scanFile(context, paths, null, null) }
    }
    fun updateActiveTab(fn: (FolderTab) -> FolderTab) { tabs = tabs.map { if (it.id == activeTab.id) fn(it) else it } }

    fun openDir(path: String) {
        val f = File(path)
        category = FileCategory.ALL; searchQuery = ""; searchOpen = false
        updateActiveTab { it.copy(dirPath = path, archivePath = null, title = if (path == initialRoot) "Internal" else f.name.ifEmpty { "/" }) }
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            runCatching { permLauncher.launch(intent) }.onFailure { permLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        } else {
            legacyPermLauncher.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    fun shareFile(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val ext = file.extension.lowercase()
            val mime = when {
                ext in VIDEO_EXTS -> "video/*"
                ext in AUDIO_EXTS -> "audio/*"
                ext in IMAGE_EXTS -> "image/*"
                ext == "pdf" -> "application/pdf"
                else -> context.contentResolver.getType(uri) ?: "*/*"
            }
            val i = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(i, "Share ${file.name}"))
        }.onFailure { toast("Cannot share file: ${it.message}") }
    }

    fun startVideo(file: File, queue: List<File>) {
        audioController.player.pause()
        audioController.pushNotification()
        activeViewer = null
        videoController.openVideo(file, queue)
    }

    fun startMusic(file: File, queue: List<File>) {
        ensureNotificationPermission()
        videoController.stopAndClose()
        audioController.playTrack(file, queue)
        activeViewer = ActiveViewer.Music(file, queue)
    }

    fun openFile(entry: FileEntry) {
        val ext = entry.ext.lowercase()
        when {
            entry.isDirectory -> openDir(entry.path)
            entry.isArchive -> {
                storageDetailCategory = null
                currentTab = MainNavTab.FILES
                updateActiveTab { it.copy(archivePath = entry.path, title = entry.name) }
            }
            ext in VIDEO_EXTS -> {
                val sourceList = if (storageDetailCategory != null) storageDetailItems else entries
                val queue = sourceList.filter { !it.isDirectory && it.ext.lowercase() in VIDEO_EXTS }.map { it.file }
                startVideo(entry.file, queue.ifEmpty { listOf(entry.file) })
            }
            ext in AUDIO_EXTS -> {
                val sourceList = if (storageDetailCategory != null) storageDetailItems else entries
                val queue = sourceList.filter { !it.isDirectory && it.ext.lowercase() in AUDIO_EXTS }.map { it.file }
                startMusic(entry.file, queue.ifEmpty { listOf(entry.file) })
            }
            ext in IMAGE_EXTS -> {
                val sourceList = if (storageDetailCategory != null) storageDetailItems else entries
                val queue = sourceList.filter { !it.isDirectory && it.ext.lowercase() in IMAGE_EXTS }.map { it.file }
                activeViewer = ActiveViewer.Images(entry.file, queue.ifEmpty { listOf(entry.file) })
            }
            ext in DOC_EXTS -> activeViewer = ActiveViewer.Document(entry.file)
            ext in CODE_EXTS -> activeViewer = ActiveViewer.Code(entry.file)
            ext == "apk" -> {
                val info = fileEngine.inspectApk(entry.file)
                if (info != null) {
                    apkSafetyReport = null
                    apkInfoDlg = entry.file to info
                    scope.launch {
                        apkSafetyReport = SafetyScanner.scanApk(context, entry.file, info)
                    }
                } else toast("Cannot read APK")
            }
            else -> {
                runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", entry.file)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Open ${entry.name}"))
                }.onFailure { toast("No app found to open this file") }
            }
        }
    }

    fun openDocumentFile(file: File) {
        val ext = file.extension.lowercase()
        activeViewer = if (ext in DOC_EXTS) ActiveViewer.Document(file) else ActiveViewer.Code(file)
    }

    fun installApk(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.onFailure { toast("Allow 'Install unknown apps' first") }
    }

    fun runBatchExtract(
        archives: List<File>,
        mode: ExtractMode,
        singleFolderName: String,
        password: String?,
        deleteAfter: Boolean
    ) {
        if (archives.isEmpty()) return
        scope.launch {
            val baseParent = archives.first().parentFile ?: File(activeTab.dirPath)
            val sharedOutDir = when (mode) {
                ExtractMode.SINGLE_FOLDER -> File(baseParent, singleFolderName.trim().ifBlank { "Extracted" })
                ExtractMode.CURRENT_DIR -> baseParent
                ExtractMode.SEPARATE_FOLDERS -> baseParent
            }
            val succeededFiles = mutableListOf<File>()
            val failedNames = mutableListOf<String>()
            var lastDest: File? = null

            archives.forEachIndexed { idx, arcFile ->
                val baseName = arcFile.name
                    .removeSuffix(".tar.gz").removeSuffix(".tar.bz2").removeSuffix(".tar.xz")
                    .substringBeforeLast('.')
                val outDir = if (mode == ExtractMode.SEPARATE_FOLDERS) File(arcFile.parentFile ?: baseParent, baseName) else sharedOutDir
                val label = "Extracting ${idx + 1}/${archives.size}"
                progressState = Triple(label, arcFile.name, (idx.toFloat() / archives.size).coerceIn(0.03f, 0.99f))
                val res = archiveEngine.extract(arcFile, outDir, password) { p, nm ->
                    val overall = ((idx + p) / archives.size).coerceIn(0f, 1f)
                    progressState = Triple(label, nm, overall)
                }
                res.onSuccess {
                    succeededFiles.add(arcFile)
                    lastDest = outDir
                }.onFailure {
                    failedNames.add("${arcFile.name}: ${it.message}")
                }
            }

            if (deleteAfter && succeededFiles.isNotEmpty()) {
                fileEngine.moveToTrash(succeededFiles)
                notifyMediaScan(*succeededFiles.map { it.absolutePath }.toTypedArray())
            }
            progressState = null

            if (failedNames.isEmpty()) {
                if (archives.size == 1 && lastDest != null) {
                    toast("Extracted to ${lastDest!!.name}")
                    openDir(lastDest!!.absolutePath)
                } else {
                    val where = if (mode == ExtractMode.SEPARATE_FOLDERS) "separate folders" else sharedOutDir.name
                    toast("Extracted ${succeededFiles.size}/${archives.size} archive(s) to $where!")
                    if (mode == ExtractMode.SINGLE_FOLDER) openDir(sharedOutDir.absolutePath)
                }
            } else {
                toast("Done ${succeededFiles.size}/${archives.size} (${failedNames.size} failed)")
            }
            selectedPaths = emptySet()
            reload()
        }
    }

    fun toggleLike(path: String) {
        val next = likedSongs.toMutableSet()
        if (!next.add(path)) next.remove(path)
        likedSongs = next
        store.setLikedSongs(next)
    }

    LaunchedEffect(Unit) {
        if (settings.autoCheckUpdates) {
            UpdateChecker.checkLatestUpdate().onSuccess { info ->
                if (info != null && info.latestTag != store.getDismissedUpdateTag()) updateInfoDlg = info
            }
        }
    }

    LaunchedEffect(
        activeTab.dirPath, activeTab.archivePath, category, searchQuery,
        settings.showHidden, settings.sortField, settings.sortAscending,
        settings.foldersFirst, settings.sortCategories, settings.rootEnabled, refreshKey, hasPermission
    ) {
        if (activeTab.archivePath != null) {
            archiveEngine.listEntries(File(activeTab.archivePath)).onSuccess { archiveEntries = it }.onFailure { toast("Cannot read archive: ${it.message}") }
        } else {
            entries = when {
                searchQuery.isNotBlank() -> fileEngine.sortEntries(
                    fileEngine.searchFiles(File(activeTab.dirPath), searchQuery, settings.showHidden),
                    settings.sortField, settings.sortAscending, settings.foldersFirst
                )
                category != FileCategory.ALL -> fileEngine.listByCategory(
                    File(initialRoot), category, settings.showHidden,
                    settings.sortField, settings.sortAscending, settings.foldersFirst, settings.sortCategories
                )
                else -> fileEngine.listDirectory(
                    activeTab.dirPath, settings.showHidden, settings.sortField,
                    settings.rootEnabled, settings.sortAscending, settings.foldersFirst
                )
            }
        }
    }

    LaunchedEffect(currentTab, refreshKey, hasPermission, settings.showHidden) {
        trashList = fileEngine.loadTrash()
        if (currentTab == MainNavTab.STORAGE) {
            storageStats = fileEngine.computeStorageStats(File(initialRoot))
            dupGroups = aiEngine.findDuplicates(File(initialRoot))
            looseCount = aiEngine.findLooseRootFiles(File(initialRoot)).size
        }
        if (currentTab == MainNavTab.MEDIA) {
            audioTracks = mediaLibrary.loadAudioLongerThan40s()
            deviceVideos = mediaLibrary.loadAllVideos()
            deviceDocs = mediaLibrary.loadAllDocuments(File(initialRoot), settings.showHidden)
        }
    }

    LaunchedEffect(storageDetailCategory, refreshKey, settings.showHidden) {
        val cat = storageDetailCategory
        if (cat != null) {
            storageDetailLoading = true
            storageDetailItems = fileEngine.listStorageCategory(File(initialRoot), cat, settings.showHidden)
            storageDetailLoading = false
        }
    }

    LaunchedEffect(showAiDialog) {
        if (showAiDialog) {
            dupGroups = aiEngine.findDuplicates(File(initialRoot))
            looseCount = aiEngine.findLooseRootFiles(File(initialRoot)).size
        }
    }

    fun closeViewer() {
        activeViewer = null
        if (returnToTrashOnViewerClose) {
            returnToTrashOnViewerClose = false
            showTrashWindow = true
        }
    }

    val videoFullscreenVisible = videoController.currentFile != null && (videoController.isExpanded || isInPipMode)
    BackHandler(enabled = videoFullscreenVisible || activeViewer != null || activeTab.archivePath != null || (currentTab == MainNavTab.FILES && activeTab.dirPath != initialRoot && activeTab.dirPath != "/")) {
        when {
            videoFullscreenVisible && !isInPipMode -> videoController.minimizeToInAppPip() // YouTube-style In-App PiP!
            activeViewer != null -> closeViewer()
            activeTab.archivePath != null -> updateActiveTab { it.copy(archivePath = null, title = File(it.dirPath).name.ifEmpty { "Internal" }) }
            else -> File(activeTab.dirPath).parentFile?.let { openDir(it.absolutePath) }
        }
    }

    LaunchedEffect(snackMessage) { if (snackMessage != null) { kotlinx.coroutines.delay(2400); snackMessage = null } }

    // Main Root Box — VideoPlayerScreen stays in ONE stable composition slot so PiP NEVER restarts from 0:00!
    Box(modifier = Modifier.fillMaxSize()) {
        if (!isInPipMode) {
            WallpaperBackdrop(settings = settings)

            Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (!hasPermission) {
                    GlassCard(tokens = tokens, popup = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.FolderOpen, null, tint = tokens.warn)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Grant All Files Access", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = (13f * tokens.fontScale).sp)
                                Text("Needed to browse Downloads, DCIM, Media & archives", color = tokens.textMuted, fontFamily = tokens.fontFamily, fontSize = (11f * tokens.fontScale).sp)
                            }
                            AccentPillButton(tokens = tokens, onClick = ::requestStoragePermission) {
                                Text("Allow", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Top Bar (respects Compact Top Bar layout toggle!)
                val topVPad = if (settings.compactTopBar) 4.dp else 8.dp
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = topVPad), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        val logoSz = if (settings.compactTopBar) 32.dp else 38.dp
                        Image(
                            painter = painterResource(id = R.drawable.app_logo_badge),
                            contentDescription = "X-ARCHIVES Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(logoSz)
                                .clip(RoundedCornerShape(11.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(11.dp))
                                .liquidPress(tokens.pressBounce, 0.92f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    when (currentTab) {
                                        MainNavTab.FILES -> if (activeTab.archivePath != null) File(activeTab.archivePath).name else activeTab.title
                                        MainNavTab.STORAGE -> "Storage"
                                        MainNavTab.MEDIA -> "Media Hub"
                                    },
                                    color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.ExtraBold, fontSize = ((if (settings.compactTopBar) 15f else 17f) * tokens.fontScale).sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (settings.highRefresh120Hz && !settings.compactTopBar) {
                                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(tokens.ok.copy(alpha = 0.2f)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        Text("120Hz", color = tokens.ok, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                    }
                                }
                                if (settings.rootEnabled) {
                                    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(tokens.danger.copy(alpha = 0.22f)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        Text("ROOT", color = tokens.danger, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                    }
                                }
                            }
                            if (!settings.compactTopBar) {
                                Text(
                                    when (currentTab) {
                                        MainNavTab.FILES -> activeTab.archivePath ?: activeTab.dirPath
                                        MainNavTab.STORAGE -> "Bento liquid analyzer • Tap to inspect"
                                        MainNavTab.MEDIA -> "${audioTracks.size} songs (>40s) • ${deviceVideos.size} videos • ${deviceDocs.size} docs"
                                    },
                                    color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(modifier = Modifier.clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassBg).border(1.dp, tokens.border, RoundedCornerShape(tokens.radiusSm)).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (settings.aiEnabled) {
                            IconButton(onClick = { showAiDialog = true }, modifier = Modifier.size(34.dp).liquidPress(tokens.pressBounce, 0.88f)) {
                                Icon(Icons.Rounded.AutoAwesome, "Smart AI", tint = tokens.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" }, modifier = Modifier.size(34.dp).liquidPress(tokens.pressBounce, 0.88f)) {
                            Icon(Icons.Rounded.Search, "Search", tint = tokens.textMain, modifier = Modifier.size(18.dp))
                        }
                        Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                            IconButton(onClick = { showTrashWindow = true }, modifier = Modifier.size(34.dp).liquidPress(tokens.pressBounce, 0.88f)) {
                                Icon(Icons.Rounded.DeleteOutline, "Recycle Bin", tint = if (trashList.isNotEmpty()) tokens.danger else tokens.textMain, modifier = Modifier.size(18.dp))
                            }
                            if (trashList.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 3.dp)
                                        .sizeIn(minWidth = 14.dp, minHeight = 14.dp)
                                        .clip(CircleShape)
                                        .background(tokens.danger)
                                        .border(1.dp, Color.White, CircleShape)
                                        .padding(horizontal = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (trashList.size > 9) "9+" else "${trashList.size}", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                        IconButton(onClick = { showSettings = true }, modifier = Modifier.size(34.dp).liquidPress(tokens.pressBounce, 0.88f)) {
                            Icon(Icons.Rounded.Settings, "Settings", tint = tokens.textMain, modifier = Modifier.size(18.dp))
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.size(34.dp).liquidPress(tokens.pressBounce, 0.88f)) {
                                Icon(Icons.Rounded.MoreVert, "More", tint = tokens.textMain, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(text = { Text(if (settings.gridView) "List View" else "Grid View") }, onClick = { updateSettings(settings.copy(gridView = !settings.gridView)); showMoreMenu = false })
                                DropdownMenuItem(text = { Text("Reorder: ${settings.sortField.label} ${if (settings.sortAscending) "↑" else "↓"}") }, onClick = { showReorderDlg = true; showMoreMenu = false })
                                DropdownMenuItem(text = { Text("Recycle Bin (${trashList.size})") }, onClick = { showTrashWindow = true; showMoreMenu = false })
                                DropdownMenuItem(text = { Text("New Folder") }, onClick = { createFolderDlg = true; showMoreMenu = false })
                                DropdownMenuItem(text = { Text("New File / Code") }, onClick = { createFileDlg = true; showMoreMenu = false })
                                DropdownMenuItem(text = { Text("New Tab") }, onClick = { val id = UUID.randomUUID().toString(); tabs = tabs + FolderTab(id, "Internal", initialRoot); activeTabId = id; showMoreMenu = false })
                                DropdownMenuItem(text = { Text("Batch Rename") }, onClick = { showBatchRename = true; showMoreMenu = false })
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = searchOpen) {
                    GlassCard(tokens = tokens, popup = true, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it; if (currentTab != MainNavTab.FILES) currentTab = MainNavTab.FILES },
                            placeholder = { Text("Search files, videos, music, PDFs, .zip, .rar...", color = tokens.textMuted, fontSize = 12.sp) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = tokens.accent) },
                            trailingIcon = { IconButton(onClick = { searchQuery = ""; searchOpen = false }) { Icon(Icons.Rounded.Close, null, tint = tokens.textMuted) } },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent, focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (currentTab == MainNavTab.FILES) {
                    LazyRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        items(tabs, key = { it.id }) { tab ->
                            val act = tab.id == activeTabId
                            Row(
                                modifier = Modifier.clip(CircleShape).background(if (act) tokens.accent.copy(alpha = 0.24f) else tokens.glassBg).border(1.dp, if (act) tokens.accent else tokens.border, CircleShape).clickable { activeTabId = tab.id; category = FileCategory.ALL }.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(if (tab.archivePath != null) Icons.Rounded.FolderZip else Icons.Rounded.Folder, null, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(14.dp))
                                Text(tab.title, color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                if (tabs.size > 1) Icon(Icons.Rounded.Close, "Close", tint = tokens.textMuted, modifier = Modifier.size(14.dp).clickable { tabs = tabs.filterNot { it.id == tab.id }; if (activeTabId == tab.id) activeTabId = tabs.first().id })
                            }
                        }
                        item {
                            Row(modifier = Modifier.clip(CircleShape).background(tokens.glassBg).border(1.dp, tokens.border, CircleShape).clickable { val id = UUID.randomUUID().toString(); tabs = tabs + FolderTab(id, "Internal", initialRoot); activeTabId = id }.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Add, "New tab", tint = tokens.textMain, modifier = Modifier.size(15.dp)); Text("Tab", color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Smooth 120 FPS Tab Content (respects Calm / Smooth / Liquid Max intensity)
                val tabFadeMs = when (settings.animIntensity) { 0 -> 100; 1 -> 180; else -> 240 }
                val tabScaleInit = when (settings.animIntensity) { 0 -> 1f; 1 -> 0.97f; else -> 0.93f }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            (fadeIn(tween(tabFadeMs)) + scaleIn(initialScale = tabScaleInit, animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f))) togetherWith
                                fadeOut(tween((tabFadeMs * 0.7f).toInt()))
                        },
                        label = "tabSwitch"
                    ) { tab ->
                        when (tab) {
                            MainNavTab.FILES -> FilesView(
                                tokens = tokens, settings = settings, activeTab = activeTab, initialRoot = initialRoot, category = category,
                                entries = entries, archiveEntries = archiveEntries, selectedPaths = selectedPaths,
                                onCategory = { category = it },
                                onNavigateUp = { File(activeTab.dirPath).parentFile?.let { openDir(it.absolutePath) } },
                                onExitArchive = { updateActiveTab { it.copy(archivePath = null, title = File(it.dirPath).name.ifEmpty { "Internal" }) } },
                                onTestArchive = { activeTab.archivePath?.let { p -> scope.launch { toast(archiveEngine.testIntegrity(File(p)).getOrElse { "Error: ${it.message}" }) } } },
                                onExtractArchive = { activeTab.archivePath?.let { p -> extractTargets = listOf(File(p)) } },
                                onOpenReorder = { showReorderDlg = true },
                                onTap = { entry ->
                                    if (selectedPaths.isNotEmpty()) selectedPaths = if (selectedPaths.contains(entry.path)) selectedPaths - entry.path else selectedPaths + entry.path
                                    else openFile(entry)
                                },
                                onLongPress = { contextTarget = it },
                                onToggleSelect = { path -> selectedPaths = if (selectedPaths.contains(path)) selectedPaths - path else selectedPaths + path }
                            )
                            MainNavTab.STORAGE -> StorageBentoView(
                                settings = settings, tokens = tokens, stats = storageStats, dupGroups = dupGroups,
                                onOpenCategoryWindow = { cat -> storageDetailCategory = cat },
                                onOpenFile = ::openFile,
                                onCleanCache = {
                                    scope.launch(Dispatchers.IO) {
                                        val b = fileEngine.folderSize(context.cacheDir)
                                        var removed = 0
                                        context.cacheDir.listFiles()?.forEach { if (it.deleteRecursively()) removed++ }
                                        withContext(Dispatchers.Main) {
                                            cleanCelebration = CleanCelebrationState(
                                                title = "Vaporizing Cache…",
                                                subtitle = if (removed > 0) "$removed cache item(s) purged cleanly" else "Cache is already crisp & clean!",
                                                bytesFreed = b,
                                                itemsCleaned = removed,
                                                accent = tokens.accent
                                            )
                                            reload()
                                        }
                                    }
                                },
                                onCleanDuplicates = {
                                    scope.launch {
                                        val extras = dupGroups.flatMap { it.files.drop(1) }
                                        val wasted = extras.sumOf { it.length() }
                                        fileEngine.moveToTrash(extras)
                                        notifyMediaScan(*extras.map { it.absolutePath }.toTypedArray())
                                        cleanCelebration = CleanCelebrationState(
                                            title = "Sweeping Duplicates…",
                                            subtitle = "${extras.size} duplicate(s) moved safely to Recycle Bin",
                                            bytesFreed = wasted,
                                            itemsCleaned = extras.size,
                                            accent = tokens.warn
                                        )
                                        reload()
                                    }
                                },
                                onTrashLarge = { entry -> scope.launch { fileEngine.moveToTrash(listOf(entry.file)); notifyMediaScan(entry.path); toast("Moved to Recycle Bin"); reload() } }
                            )
                            MainNavTab.MEDIA -> MediaHubScreen(
                                section = mediaSection,
                                onSectionChange = { mediaSection = it },
                                audioTracks = audioTracks,
                                videos = deviceVideos,
                                documents = deviceDocs,
                                likedSongs = likedSongs,
                                playlists = playlists,
                                settings = settings,
                                tokens = tokens,
                                currentPlayingPath = audioController.currentFile?.absolutePath,
                                onPlayAudio = ::startMusic,
                                onToggleLike = ::toggleLike,
                                onSavePlaylists = { list -> playlists = list; store.savePlaylists(list) },
                                onPlayVideo = ::startVideo,
                                onOpenDocument = ::openDocumentFile,
                                onFileAction = { f -> contextTarget = fileEngine.toEntry(f, store.getFavorites(), store.getTags()) },
                                onToast = ::toast
                            )
                        }
                    }

                    // YouTube-style Draggable In-App Mini Video Player (when minimized with Back!)
                    if (videoController.currentFile != null && !videoController.isExpanded) {
                        FloatingMiniVideoPlayer(
                            controller = videoController,
                            tokens = tokens,
                            onExpand = { videoController.expand() },
                            onEnterPip = onEnterPip,
                            onClose = { videoController.stopAndClose() },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 14.dp)
                        )
                    }

                    // FAB
                    if (currentTab == MainNavTab.FILES && selectedPaths.isEmpty() && clipboard == null && (videoController.currentFile == null || videoController.isExpanded)) {
                        Column(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.animation.AnimatedVisibility(visible = showFabMenu) {
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FabChoice("New Folder", Icons.Rounded.CreateNewFolder, tokens.accent, tokens) { showFabMenu = false; createFolderDlg = true }
                                    FabChoice("New File / Code", Icons.AutoMirrored.Rounded.NoteAdd, tokens.textMain, tokens) { showFabMenu = false; createFileDlg = true }
                                    FabChoice("Create Archive", Icons.Rounded.FolderZip, tokens.warn, tokens) { showFabMenu = false; showCompress = true }
                                    FabChoice("Batch Rename", Icons.Rounded.DriveFileRenameOutline, tokens.ok, tokens) { showFabMenu = false; showBatchRename = true }
                                }
                            }
                            FloatingActionButton(onClick = { showFabMenu = !showFabMenu }, containerColor = tokens.accent, contentColor = tokens.onAccent, shape = RoundedCornerShape(18.dp)) {
                                Icon(if (showFabMenu) Icons.Rounded.Close else Icons.Rounded.Add, "Add")
                            }
                        }
                    }

                    // Selection Bar
                    if (currentTab == MainNavTab.FILES && selectedPaths.isNotEmpty()) {
                        GlassCard(tokens = tokens, popup = true, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { selectedPaths = emptySet() }, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.Close, "Clear", tint = tokens.textMain) }
                                Text("${selectedPaths.size}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, modifier = Modifier.padding(end = 6.dp))
                                ActionBarChip("Copy", Icons.Rounded.ContentCopy, tokens.textMain) { clipboard = ClipboardState(false, selectedPaths.toList()); selectedPaths = emptySet(); toast("Copied") }
                                ActionBarChip("Cut", Icons.Rounded.ContentCut, tokens.textMain) { clipboard = ClipboardState(true, selectedPaths.toList()); selectedPaths = emptySet(); toast("Cut") }
                                val selectedArchives = selectedPaths.map { File(it) }.filter { fileEngine.isArchiveName(it.name) }
                                if (selectedArchives.isNotEmpty()) {
                                    ActionBarChip(
                                        if (selectedArchives.size > 1) "Extract (${selectedArchives.size})" else "Extract",
                                        Icons.Rounded.Unarchive,
                                        tokens.accent
                                    ) { extractTargets = selectedArchives }
                                }
                                ActionBarChip("Zip", Icons.Rounded.FolderZip, tokens.warn) { showCompress = true }
                                ActionBarChip("Rename", Icons.Rounded.DriveFileRenameOutline, tokens.ok) { showBatchRename = true }
                                ActionBarChip("Tag", Icons.Rounded.Label, tokens.textMain) { showTagFor = selectedPaths.toList() }
                                ActionBarChip("Delete", Icons.Rounded.DeleteOutline, tokens.danger) { scope.launch { val list = selectedPaths.toList(); fileEngine.moveToTrash(list.map { File(it) }); notifyMediaScan(*list.toTypedArray()); selectedPaths = emptySet(); toast("Moved to Trash"); reload() } }
                            }
                        }
                    }

                    // Clipboard Bar
                    val clip = clipboard
                    if (currentTab == MainNavTab.FILES && clip != null && selectedPaths.isEmpty()) {
                        GlassCard(tokens = tokens, popup = true, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                            Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(if (clip.isCut) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                                Text("${clip.paths.size} item(s)", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                TextButton(onClick = { clipboard = null }) { Text("Cancel", color = tokens.textMuted) }
                                AccentPillButton(tokens = tokens, onClick = { scope.launch { val n = fileEngine.copyOrMove(clip.paths, activeTab.dirPath, clip.isCut); clipboard = null; toast("${if (clip.isCut) "Moved" else "Copied"} $n item(s)"); reload() } }) {
                                    Icon(Icons.Rounded.ContentPaste, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(5.dp)); Text("Paste", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    // Toast
                    androidx.compose.animation.AnimatedVisibility(visible = snackMessage != null, enter = fadeIn() + slideInVertically(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
                        GlassCard(tokens = tokens, popup = true, radius = 999.dp) {
                            Text(snackMessage ?: "", color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
                        }
                    }
                }

                // Music Floating Mini-Player
                audioController.currentFile?.let { curTrack ->
                    AnimatedVisibility(visible = true, enter = slideInVertically { it } + fadeIn()) {
                        FloatingMiniPlayer(
                            controller = audioController,
                            tokens = tokens,
                            isLiked = likedSongs.contains(curTrack.absolutePath),
                            onToggleLike = ::toggleLike,
                            onExpand = { activeViewer = ActiveViewer.Music(curTrack, audioController.queue) },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                        )
                    }
                }

                // Animated 3-Tab Liquid Glass Sliding Capsule Navigation Bar!
                val navStyle = settings.navBarStyle
                val navTabs = MainNavTab.entries
                val navContent: @Composable () -> Unit = {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = if (navStyle == NavBarStyle.COMPACT) 5.dp else 7.dp)
                    ) {
                        val slotW = maxWidth / navTabs.size
                        val pillX by animateDpAsState(
                            targetValue = slotW * currentTab.ordinal,
                            animationSpec = spring(dampingRatio = 0.64f, stiffness = 360f),
                            label = "liquidNavPillX"
                        )
                        val pillH = if (navStyle == NavBarStyle.COMPACT) 36.dp else 50.dp
                        val pillShape = RoundedCornerShape(if (navStyle == NavBarStyle.COMPACT) 16.dp else 20.dp)

                        // Gliding Liquid Glass Indicator Capsule
                        Box(
                            modifier = Modifier
                                .offset(x = pillX)
                                .width(slotW)
                                .height(pillH)
                                .padding(horizontal = 3.dp)
                                .clip(pillShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(tokens.accent.copy(alpha = 0.34f), tokens.accent.copy(alpha = 0.14f))
                                    )
                                )
                                .border(
                                    1.2.dp,
                                    Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.68f), tokens.accent.copy(alpha = 0.55f))
                                    ),
                                    pillShape
                                )
                        )

                        Row(modifier = Modifier.fillMaxWidth().height(pillH), verticalAlignment = Alignment.CenterVertically) {
                            navTabs.forEach { tab ->
                                val act = currentTab == tab
                                val ico = when (tab) {
                                    MainNavTab.FILES -> Icons.Rounded.Folder
                                    MainNavTab.STORAGE -> Icons.Rounded.PieChart
                                    MainNavTab.MEDIA -> Icons.Rounded.PlayCircle
                                }
                                val icoScale by animateFloatAsState(
                                    targetValue = if (act) 1.15f else 0.94f,
                                    animationSpec = spring(dampingRatio = 0.50f, stiffness = 460f),
                                    label = "navIcoScale"
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(pillShape)
                                        .liquidPress(tokens.pressBounce, 0.92f)
                                        .clickable { currentTab = tab; selectedPaths = emptySet() },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        ico, tab.label,
                                        tint = if (act) tokens.accent else tokens.textMuted,
                                        modifier = Modifier
                                            .size(if (navStyle == NavBarStyle.COMPACT) 20.dp else 21.dp)
                                            .graphicsLayer { scaleX = icoScale; scaleY = icoScale }
                                    )
                                    if (navStyle != NavBarStyle.COMPACT) {
                                        Text(
                                            tab.label,
                                            color = if (act) tokens.textMain else tokens.textMuted,
                                            fontFamily = tokens.fontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = if (act) FontWeight.Black else FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (navStyle == NavBarStyle.DOCKED) {
                    Surface(color = tokens.glassPopup, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), border = BorderStroke(1.dp, tokens.border), modifier = Modifier.fillMaxWidth()) { navContent() }
                } else {
                    GlassCard(tokens = tokens, popup = true, radius = if (navStyle == NavBarStyle.COMPACT) 22.dp else 26.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = if (navStyle == NavBarStyle.COMPACT) 36.dp else 14.dp, vertical = 7.dp)) { navContent() }
                }
            }

            // Separate Storage Detail Window
            storageDetailCategory?.let { cat ->
                StorageDetailWindow(
                    category = cat, items = storageDetailItems, isLoading = storageDetailLoading,
                    settings = settings, tokens = tokens, onOpenFile = ::openFile,
                    onAction = { entry -> contextTarget = entry }, onClose = { storageDetailCategory = null }
                )
            }

            // Dedicated Full-Screen Recycle Bin Window (with direct preview + multi-select!)
            if (showTrashWindow) {
                TrashWindow(
                    items = trashList,
                    settings = settings,
                    tokens = tokens,
                    onPreviewItem = { t ->
                        val trashedFile = File(t.trashedFilePath)
                        if (!trashedFile.exists()) {
                            toast("File no longer exists in Trash")
                        } else {
                            showTrashWindow = false
                            val ext = t.originalName.substringAfterLast('.', "").lowercase()
                            if (ext !in VIDEO_EXTS) returnToTrashOnViewerClose = true
                            val previewEntry = FileEntry(
                                file = trashedFile,
                                name = t.originalName,
                                path = trashedFile.absolutePath,
                                isDirectory = t.isDirectory,
                                sizeBytes = t.sizeBytes,
                                lastModified = t.deletedAt,
                                ext = ext
                            )
                            openFile(previewEntry)
                        }
                    },
                    onRestoreItems = { list ->
                        scope.launch {
                            val n = fileEngine.restoreFromTrash(list)
                            notifyMediaScan(*list.map { it.originalPath }.toTypedArray())
                            toast("Restored $n item(s)")
                            reload()
                        }
                    },
                    onDeletePermanently = { list ->
                        scope.launch {
                            fileEngine.deleteTrashPermanently(list)
                            toast("Deleted ${list.size} item(s) permanently")
                            reload()
                        }
                    },
                    onClose = { showTrashWindow = false }
                )
            }
        }

        // Smooth Animated Full-Screen Viewers (Music / Docs / Code / Images)
        AnimatedContent(
            targetState = activeViewer,
            transitionSpec = {
                (slideInVertically(tween(280)) { it / 4 } + scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.84f)) + fadeIn(tween(220))) togetherWith
                    (slideOutVertically(tween(210)) { it / 5 } + fadeOut(tween(170)))
            },
            label = "viewerTransition"
        ) { v ->
            when (v) {
                is ActiveViewer.Music -> {
                    val curPath = audioController.currentFile?.absolutePath ?: v.file.absolutePath
                    MusicPlayerScreen(
                        controller = audioController, tokens = tokens, isLiked = likedSongs.contains(curPath),
                        onToggleLike = ::toggleLike, onAddToPlaylist = { f -> playerPlaylistTarget = f }, onMinimize = ::closeViewer
                    )
                }
                is ActiveViewer.Document -> DocumentViewerScreen(v.file, tokens, onOpenInEditor = { f -> activeViewer = ActiveViewer.Code(f) }, onClose = ::closeViewer)
                is ActiveViewer.Code -> CodeEditorScreen(
                    file = v.file,
                    tokens = tokens,
                    onOpenHtmlPreview = { f -> activeViewer = ActiveViewer.Document(f) },
                    onSaved = { msg -> toast(msg); reload() },
                    onClose = ::closeViewer
                )
                is ActiveViewer.Images -> ImageViewerScreen(
                    v.file, v.playlist, tokens,
                    onSetWallpaper = { imgFile ->
                        scope.launch(Dispatchers.IO) {
                            val dst = File(context.filesDir, "custom_wallpaper.jpg")
                            runCatching { imgFile.copyTo(dst, overwrite = true) }
                            withContext(Dispatchers.Main) { updateSettings(settings.copy(wallpaperId = "custom", customWallpaperPath = dst.absolutePath)); toast("Wallpaper updated!") }
                        }
                    },
                    onDelete = { imgFile -> scope.launch { fileEngine.moveToTrash(listOf(imgFile)); notifyMediaScan(imgFile.absolutePath); toast("Moved to Trash"); reload() } },
                    onClose = ::closeViewer
                )
                else -> Unit
            }
        }

        // SINGLE STABLE SLOT for VideoPlayerScreen (Android PiP NEVER releases ExoPlayer or restarts from 0:00!)
        AnimatedVisibility(
            visible = videoFullscreenVisible,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.85f)),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f)
        ) {
            VideoPlayerScreen(
                controller = videoController,
                tokens = tokens,
                isInPipMode = isInPipMode,
                onEnterPip = onEnterPip,
                onMinimize = { videoController.minimizeToInAppPip() },
                onClose = { videoController.stopAndClose() }
            )
        }

        // Playlist picker from inside Music Player
        playerPlaylistTarget?.let { trFile ->
            Dialog(onDismissRequest = { playerPlaylistTarget = null }) {
                GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Add to Playlist", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        Text(trFile.nameWithoutExtension, color = tokens.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (playlists.isEmpty()) Text("Create a playlist in Media → Audio → Playlists first.", color = tokens.textMuted, fontSize = 12.sp)
                        else playlists.forEach { pl ->
                            val has = pl.trackPaths.contains(trFile.absolutePath)
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(tokens.glassSoft).clickable {
                                    val nextTracks = if (has) pl.trackPaths - trFile.absolutePath else pl.trackPaths + trFile.absolutePath
                                    val updated = playlists.map { if (it.id == pl.id) it.copy(trackPaths = nextTracks) else it }
                                    playlists = updated; store.savePlaylists(updated)
                                    toast(if (has) "Removed from ${pl.name}" else "Added to ${pl.name}")
                                    playerPlaylistTarget = null
                                }.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pl.name, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Icon(if (has) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline, null, tint = if (has) tokens.ok else tokens.accent)
                            }
                        }
                        TextButton(onClick = { playerPlaylistTarget = null }, modifier = Modifier.fillMaxWidth()) { Text("Close", color = tokens.textMuted) }
                    }
                }
            }
        }

        // Settings Dialog (strictly SOLID!)
        if (showSettings) SettingsDialog(
            settings = settings, tokens = tokens, onUpdate = updateSettings,
            onPickWallpaper = { wallpaperPicker.launch("image/*") }, onRefreshRateChanged = onRefreshRateChanged,
            onUpdateFound = { info -> updateInfoDlg = info }, onToast = ::toast, onDismiss = { showSettings = false }
        )

        // Smart Hindi / Hinglish / English AI Dialog (Offline Instant NLU + Optional Online Gemini!)
        if (showAiDialog) {
            Dialog(onDismissRequest = { showAiDialog = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                GlassCard(tokens = tokens, forceSolid = true, radius = 28.dp, modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.82f)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tokens.accent), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = tokens.onAccent, modifier = Modifier.size(18.dp))
                            }
                            Column {
                                Text("X-ARCHIVES Smart AI", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                Text(
                                    if (settings.onlineAiEnabled && store.getGeminiApiKey().isNotBlank()) "Online (Gemini) • Hindi / English"
                                    else "Smart Offline NLU • Hindi / Hinglish / English",
                                    color = if (settings.onlineAiEnabled) tokens.accent else tokens.ok, fontSize = 10.sp, fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Row {
                            IconButton(onClick = { showAiDialog = false; showSettings = true }) { Icon(Icons.Rounded.Tune, "AI Settings", tint = tokens.accent, modifier = Modifier.size(20.dp)) }
                            IconButton(onClick = { showAiDialog = false }) { Icon(Icons.Rounded.Close, "Close", tint = tokens.textMain) }
                        }
                    }
                    HorizontalDivider(color = tokens.borderSoft)
                    AiView(
                        tokens = tokens, settings = settings, query = aiQuery, insight = aiInsight, busy = aiBusy,
                        dupCount = dupGroups.size, looseCount = looseCount,
                        onQueryChange = { aiQuery = it },
                        onRunQuery = { q ->
                            scope.launch {
                                aiBusy = true
                                aiInsight = aiEngine.answerQuery(q, File(initialRoot), settings.onlineAiEnabled, store.getGeminiApiKey())
                                aiBusy = false
                            }
                        },
                        onOpenMatchedFile = { f ->
                            showAiDialog = false
                            openFile(fileEngine.toEntry(f, store.getFavorites(), store.getTags()))
                        },
                        onOrganize = { scope.launch { val n = aiEngine.autoOrganizeRoot(File(initialRoot)); toast("Organized $n file(s)"); showAiDialog = false; reload() } },
                        onOpenStorage = { showAiDialog = false; currentTab = MainNavTab.STORAGE }
                    )
                }
            }
        }

        updateInfoDlg?.let { info ->
            UpdateAvailableDialog(
                info = info, tokens = tokens,
                onDownload = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkDownloadUrl))) }
                        .onFailure {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releasePageUrl))) }
                                .onFailure { toast("Cannot open browser: ${it.message}") }
                        }
                    updateInfoDlg = null
                },
                onLater = { store.setDismissedUpdateTag(info.latestTag); updateInfoDlg = null }
            )
        }

        contextTarget?.let { target ->
            ContextActionDialog(
                entry = target, tokens = tokens, iconPack = settings.iconPack, folderTint = settings.folderTint, aiEnabled = settings.aiEnabled,
                onDismiss = { contextTarget = null }, onOpen = { openFile(target) },
                onCut = { clipboard = ClipboardState(true, listOf(target.path)); toast("Ready to move") },
                onCopy = { clipboard = ClipboardState(false, listOf(target.path)); toast("Ready to copy") },
                onExtractOrCompress = { if (target.isArchive) extractTargets = listOf(target.file) else { selectedPaths = setOf(target.path); showCompress = true } },
                onRename = { renameTarget = target }, onTag = { showTagFor = listOf(target.path) },
                onToggleFav = { val f = store.getFavorites().toMutableSet(); if (!f.add(target.path)) f.remove(target.path); store.setFavorites(f); reload() },
                onAiAnalyze = { scope.launch { aiReportDlg = aiEngine.analyzeFile(target.file) } },
                onInfo = { scope.launch { fileInfoDlg = Triple(target, fileEngine.computeDigest(target.file, "SHA-256"), fileEngine.computeDigest(target.file, "MD5")) } },
                onDelete = { scope.launch { fileEngine.moveToTrash(listOf(target.file)); notifyMediaScan(target.path); toast("Moved to Trash"); reload() } },
                onShare = { shareFile(target.file) }
            )
        }

        progressState?.let { (t, d, p) -> ProgressOverlayDialog(t, d, p, tokens) }
        if (createFolderDlg) InputNameDialog("New Folder", "", "Folder name", "Create", tokens, { nm -> fileEngine.createFolder(activeTab.dirPath, nm).onSuccess { toast("Created $nm"); reload() }.onFailure { toast("Failed: ${it.message}") }; createFolderDlg = false }) { createFolderDlg = false }
        if (createFileDlg) InputNameDialog("New File", "", "e.g. script.py or notes.md", "Create", tokens, { nm -> fileEngine.createFile(activeTab.dirPath, nm, "").onSuccess { f -> toast("Created $nm"); reload(); activeViewer = ActiveViewer.Code(f) }.onFailure { toast("Failed: ${it.message}") }; createFileDlg = false }) { createFileDlg = false }
        renameTarget?.let { target ->
            InputNameDialog("Rename", target.name, "New name", "Save", tokens, { nm ->
                fileEngine.rename(target.file, nm).onSuccess { renamed ->
                    notifyMediaScan(target.path, renamed.absolutePath)
                    toast("Renamed to ${renamed.name}")
                    reload()
                }.onFailure { toast("Failed: ${it.message}") }
                renameTarget = null
            }) { renameTarget = null }
        }
        if (showBatchRename) {
            val targets = if (selectedPaths.isNotEmpty()) selectedPaths.map { File(it) } else entries.filter { !it.isDirectory }.take(6).map { it.file }
            BatchRenameDialog(targets, tokens, { pre, start ->
                targets.forEachIndexed { idx, f -> val ext = if (!f.isDirectory && f.extension.isNotEmpty()) ".${f.extension}" else ""; fileEngine.rename(f, "${pre}${f.nameWithoutExtension}_${(start + idx).toString().padStart(2, '0')}$ext") }
                showBatchRename = false; selectedPaths = emptySet(); toast("Batch renamed ${targets.size} file(s)"); reload()
            }) { showBatchRename = false }
        }
        if (showCompress) {
            val sources = if (selectedPaths.isNotEmpty()) selectedPaths.map { File(it) } else entries.take(2).map { it.file }
            CompressDialog(settings.defaultArchiveFormat, sources.size, tokens, { nm, fmt ->
                showCompress = false; selectedPaths = emptySet()
                scope.launch {
                    val dest = File(activeTab.dirPath, "$nm.$fmt")
                    progressState = Triple("Compressing", dest.name, 0.05f)
                    val res = archiveEngine.compress(sources, dest, fmt) { p, lbl -> progressState = Triple("Compressing", lbl, p) }
                    progressState = null
                    res.onSuccess { toast("Created ${dest.name}"); reload() }.onFailure { toast("Failed: ${it.message}") }
                }
            }) { showCompress = false }
        }
        showTagFor?.let { paths -> TagColorDialog(tokens, { color -> val map = store.getTags().toMutableMap(); paths.forEach { if (color == null) map.remove(it) else map[it] = color }; store.setTags(map); selectedPaths = emptySet(); reload() }) { showTagFor = null } }
        apkInfoDlg?.let { (file, info) ->
            val clipboardMgr = androidx.compose.ui.platform.LocalClipboardManager.current
            ApkInspectorDialog(
                info = info,
                safetyReport = apkSafetyReport,
                tokens = tokens,
                onInstall = { installApk(file) },
                onAiCheck = { scope.launch { aiReportDlg = aiEngine.analyzeFile(file) } },
                onCopySha = { sha ->
                    clipboardMgr.setText(androidx.compose.ui.text.AnnotatedString(sha))
                    toast("APK SHA-256 copied!")
                },
                onDismiss = { apkInfoDlg = null; apkSafetyReport = null }
            )
        }
        fileInfoDlg?.let { (entry, sha, md5) -> FileInfoDialog(entry, sha, md5, tokens) { fileInfoDlg = null } }
        aiReportDlg?.let { report -> AiReportDialog(report, tokens) { aiReportDlg = null } }

        if (showReorderDlg) {
            ReorderDialog(
                settings = settings,
                tokens = tokens,
                onApply = { sf, asc, ff, sc ->
                    updateSettings(settings.copy(sortField = sf, sortAscending = asc, foldersFirst = ff, sortCategories = sc))
                    toast("Order saved: ${sf.label} ${if (asc) "↑" else "↓"}")
                },
                onDismiss = { showReorderDlg = false }
            )
        }

        extractTargets?.let { list ->
            ExtractOptionsDialog(
                archives = list,
                tokens = tokens,
                onStartExtract = { mode, folderName, pw, delAfter ->
                    runBatchExtract(list, mode, folderName, pw, delAfter)
                },
                onDismiss = { extractTargets = null }
            )
        }

        // Crazy Liquid Glass Storage Clean Celebration Overlay!
        cleanCelebration?.let { cel ->
            StorageCleanCelebrationOverlay(
                state = cel,
                tokens = tokens,
                onDone = { cleanCelebration = null }
            )
        }
    }
}

@Composable
private fun FabChoice(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, tokens: GlassTokens, onClick: () -> Unit) {
    GlassCard(tokens = tokens, popup = true, radius = 16.dp, modifier = Modifier.liquidPress(tokens.pressBounce, 0.94f).clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ActionBarChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, onClick: () -> Unit) {
    Row(modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(17.dp))
        Text(label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilesView(
    tokens: GlassTokens, settings: AppSettings, activeTab: FolderTab, initialRoot: String, category: FileCategory,
    entries: List<FileEntry>, archiveEntries: List<ArchiveEntryItem>, selectedPaths: Set<String>,
    onCategory: (FileCategory) -> Unit, onNavigateUp: () -> Unit,
    onExitArchive: () -> Unit, onTestArchive: () -> Unit, onExtractArchive: () -> Unit, onOpenReorder: () -> Unit,
    onTap: (FileEntry) -> Unit, onLongPress: (FileEntry) -> Unit, onToggleSelect: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (activeTab.archivePath != null) {
            GlassCard(tokens = tokens, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onExitArchive) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain) }
                    Text("${archiveEntries.size} entries", color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.Bold, fontSize = (13f * tokens.fontScale).sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onTestArchive) { Text("Test", color = tokens.ok, fontWeight = FontWeight.Bold) }
                    AccentPillButton(tokens = tokens, onClick = onExtractArchive) {
                        Icon(Icons.Rounded.Unarchive, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp))
                        Text("Extract", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(settings.itemGapDp.dp)) {
                items(archiveEntries) { e ->
                    GlassCard(tokens = tokens, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (e.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = if (e.isDirectory) tokens.warn else tokens.accent)
                            Column(modifier = Modifier.weight(1f)) {
                                NameGlassPill(tokens, settings.nameStyle) { Text(e.name, color = tokens.textMain, fontFamily = FontFamily.Monospace, fontSize = (12f * tokens.fontScale).sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Text(FormatUtils.formatBytes(e.sizeBytes), color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
            return
        }

        // Liquid Glass category filter pills (clean Files tab — Internal Storage box removed!)
        LazyRow(modifier = Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FileCategory.entries) { cat ->
                val act = cat == category
                Box(
                    modifier = Modifier
                        .liquidPress(tokens.pressBounce, 0.92f)
                        .clip(CircleShape)
                        .background(
                            if (act) Brush.verticalGradient(listOf(tokens.accent, tokens.accent.copy(alpha = 0.82f)))
                            else Brush.verticalGradient(listOf(tokens.glassBg, tokens.glassBg))
                        )
                        .border(1.dp, if (act) Color.White.copy(alpha = 0.55f) else tokens.border, CircleShape)
                        .clickable { onCategory(cat) }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(cat.label, color = if (act) tokens.onAccent else tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activeTab.dirPath != initialRoot && category == FileCategory.ALL) {
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onNavigateUp).padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.ArrowUpward, null, tint = tokens.accent, modifier = Modifier.size(14.dp))
                    Text("Parent Folder", color = tokens.accent, fontFamily = tokens.fontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Text("${entries.size} item(s)", color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
            }

            Row(
                modifier = Modifier
                    .liquidPress(tokens.pressBounce, 0.92f)
                    .clip(CircleShape)
                    .background(tokens.glassBg)
                    .border(1.dp, tokens.borderSoft, CircleShape)
                    .clickable(onClick = onOpenReorder)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.SwapVert, "Reorder", tint = tokens.accent, modifier = Modifier.size(14.dp))
                Text(
                    "${settings.sortField.label} ${if (settings.sortAscending) "↑" else "↓"}",
                    color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("No files found here", color = tokens.textMuted, fontFamily = tokens.fontFamily, fontSize = 13.sp) }
        } else if (settings.gridView) {
            val gridIconSize = (settings.iconSizeDp * 1.15f).coerceIn(40f, 64f).dp
            val cols = if (settings.gridColumns in 2..4) GridCells.Fixed(settings.gridColumns) else GridCells.Adaptive(112.dp)
            LazyVerticalGrid(columns = cols, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 100.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(settings.itemGapDp.dp + 3.dp), verticalArrangement = Arrangement.spacedBy(settings.itemGapDp.dp + 3.dp)) {
                items(entries, key = { it.path }) { entry ->
                    val sel = selectedPaths.contains(entry.path)
                    GlassCard(
                        tokens = tokens,
                        radius = tokens.radiusSm + 2.dp,
                        modifier = Modifier
                            .liquidPress(tokens.pressBounce, 0.95f)
                            .border(if (sel) 1.5.dp else 0.dp, if (sel) tokens.accent else Color.Transparent, RoundedCornerShape(tokens.radiusSm + 2.dp))
                            .combinedClickable(onClick = { onTap(entry) }, onLongClick = { onLongPress(entry) })
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().background(if (sel) tokens.accent.copy(alpha = 0.16f) else Color.Transparent).padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ThumbnailOrIcon(entry, settings.iconPack, settings.folderTint, tokens.accent, settings.showThumbnails, gridIconSize)
                            NameGlassPill(tokens, settings.nameStyle) { Text(entry.name, color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = (11f * tokens.fontScale).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
                            Text(if (entry.isDirectory) "${entry.childCount} items" else FormatUtils.formatBytes(entry.sizeBytes), color = tokens.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 100.dp, top = 2.dp), verticalArrangement = Arrangement.spacedBy(settings.itemGapDp.dp)) {
                items(entries, key = { it.path }) { entry ->
                    val sel = selectedPaths.contains(entry.path)
                    GlassCard(
                        tokens = tokens,
                        radius = tokens.radiusSm + 3.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidPress(tokens.pressBounce, 0.98f)
                            .border(if (sel) 1.5.dp else 0.dp, if (sel) tokens.accent else Color.Transparent, RoundedCornerShape(tokens.radiusSm + 3.dp))
                            .combinedClickable(onClick = { onTap(entry) }, onLongClick = { onLongPress(entry) })
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().background(if (sel) tokens.accent.copy(alpha = 0.16f) else Color.Transparent).padding(horizontal = 10.dp, vertical = settings.rowDensity.vPadDp.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(modifier = Modifier.clickable { onToggleSelect(entry.path) }) {
                                ThumbnailOrIcon(entry, settings.iconPack, settings.folderTint, tokens.accent, settings.showThumbnails, settings.iconSizeDp.dp)
                                if (sel) Box(Modifier.size(18.dp).align(Alignment.TopEnd).clip(CircleShape).background(tokens.accent).border(1.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, tint = tokens.onAccent, modifier = Modifier.size(12.dp)) }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                NameGlassPill(tokens, settings.nameStyle) {
                                    Text(entry.name, color = tokens.textMain, fontFamily = tokens.fontFamily, fontWeight = FontWeight.SemiBold, fontSize = (13f * tokens.fontScale).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (entry.isFavorite) { Spacer(Modifier.width(4.dp)); Icon(Icons.Rounded.Star, null, tint = tokens.warn, modifier = Modifier.size(12.dp)) }
                                    entry.tagColorHex?.let { hx -> Spacer(Modifier.width(4.dp)); Box(Modifier.size(7.dp).clip(CircleShape).background(Color(hx))) }
                                }
                                Text(buildString { append(if (entry.isDirectory) "${entry.childCount} items" else FormatUtils.formatBytes(entry.sizeBytes)); if (entry.lastModified > 0L) append(" • ${FormatUtils.timeAgo(entry.lastModified)}"); if (settings.showPermissions && entry.permissions.isNotEmpty()) append(" • ${entry.permissions}") }, color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
                            }
                            IconButton(onClick = { onLongPress(entry) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.MoreVert, "Actions", tint = tokens.textMuted, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiView(
    tokens: GlassTokens,
    settings: AppSettings,
    query: String,
    insight: AiInsight?,
    busy: Boolean,
    dupCount: Int,
    looseCount: Int,
    onQueryChange: (String) -> Unit,
    onRunQuery: (String) -> Unit,
    onOpenMatchedFile: (File) -> Unit,
    onOrganize: () -> Unit,
    onOpenStorage: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Poochein: kal konsi file download ki thi?", color = tokens.textMuted, fontSize = 12.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onRunQuery(query) }, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tokens.accent)) {
                if (busy) CircularProgressIndicator(color = tokens.onAccent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                else Icon(Icons.AutoMirrored.Rounded.Send, "Ask", tint = tokens.onAccent)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("Kal download hui files", "Aaj ki videos", "Sabse badi files", "Find duplicates", "Organize root")) { chip ->
                Box(Modifier.clip(CircleShape).background(tokens.glassSoft).clickable { onQueryChange(chip); onRunQuery(chip) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(chip, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        insight?.let { ans ->
            Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tokens.glassSoft).border(1.dp, tokens.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ans.title, color = tokens.accent, fontFamily = tokens.fontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                Text(ans.body, color = tokens.textMain, fontFamily = tokens.fontFamily, fontSize = 12.sp, lineHeight = 18.sp)
                if (ans.matchedFiles.isNotEmpty()) {
                    HorizontalDivider(color = tokens.borderSoft)
                    ans.matchedFiles.forEach { f ->
                        val fe = FileEntry(f, f.name, f.absolutePath, f.isDirectory, f.length(), f.lastModified(), f.extension.lowercase())
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)).clickable { onOpenMatchedFile(f) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ThumbnailOrIcon(fe, settings.iconPack, settings.folderTint, tokens.accent, settings.showThumbnails, 34.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.name, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${FormatUtils.formatBytes(f.length())} • ${FormatUtils.timeAgo(f.lastModified())} • ${f.parentFile?.name ?: "/"}", color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                if (ans.actionLabel != null) AccentPillButton(tokens = tokens, onClick = { if (ans.actionType == "organize") onOrganize() else onOpenStorage() }) {
                    Text(ans.actionLabel, color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Duplicates", color = tokens.warn, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("$dupCount", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 24.sp)
                Text("SHA-256 matches", color = tokens.textMuted, fontSize = 11.sp)
            }
            Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassSoft).border(1.dp, tokens.borderSoft, RoundedCornerShape(tokens.radiusSm)).clickable { if (looseCount > 0) onOrganize() }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Loose Root", color = tokens.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("$looseCount", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 24.sp)
                Text(if (looseCount > 0) "Tap to organize" else "All tidy ✓", color = if (looseCount > 0) tokens.textMuted else tokens.ok, fontSize = 11.sp)
            }
        }
    }
}
