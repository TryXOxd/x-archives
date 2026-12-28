package dev.xarchives.manager.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import dev.xarchives.manager.core.*
import dev.xarchives.manager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun XArchivesRootScreen(
    store: SettingsStore,
    fileEngine: FileEngine,
    archiveEngine: ArchiveEngine,
    aiEngine: LocalAiEngine
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var settings by remember { mutableStateOf(store.load()) }
    val tokens = remember(settings) { buildGlassTokens(settings) }
    val updateSettings: (AppSettings) -> Unit = { s -> settings = s; store.save(s) }

    val baseDir = remember {
        if (fileEngine.hasAllFilesAccess()) fileEngine.rootStorageDir
        else context.getExternalFilesDir(null) ?: context.filesDir
    }
    var hasPermission by remember { mutableStateOf(fileEngine.hasAllFilesAccess()) }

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
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        dst.outputStream().use { out -> inp.copyTo(out) }
                    }
                    withContext(Dispatchers.Main) {
                        updateSettings(settings.copy(wallpaperId = "custom", customWallpaperPath = dst.absolutePath))
                    }
                }
            }
        }
    }

    var currentTab by remember { mutableStateOf(MainNavTab.FILES) }
    var category by remember { mutableStateOf(FileCategory.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }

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

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboard by remember { mutableStateOf<ClipboardState?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var snackMessage by remember { mutableStateOf<String?>(null) }

    // Dialog states
    var contextTarget by remember { mutableStateOf<FileEntry?>(null) }
    var progressState by remember { mutableStateOf<Triple<String, String, Float>?>(null) }
    var createFolderDlg by remember { mutableStateOf(false) }
    var createFileDlg by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var showBatchRename by remember { mutableStateOf(false) }
    var showCompress by remember { mutableStateOf(false) }
    var showTagFor by remember { mutableStateOf<List<String>?>(null) }
    var imagePreviewFile by remember { mutableStateOf<File?>(null) }
    var codeEditorFile by remember { mutableStateOf<File?>(null) }
    var apkInfoDlg by remember { mutableStateOf<Pair<File, ApkInfo>?>(null) }
    var fileInfoDlg by remember { mutableStateOf<Triple<FileEntry, String, String>?>(null) }
    var aiReportDlg by remember { mutableStateOf<AiFileReport?>(null) }

    fun toast(msg: String) { snackMessage = msg }
    fun reload() { refreshKey++ }

    fun updateActiveTab(transform: (FolderTab) -> FolderTab) {
        tabs = tabs.map { if (it.id == activeTab.id) transform(it) else it }
    }

    fun openDir(path: String) {
        val f = File(path)
        category = FileCategory.ALL
        searchQuery = ""
        searchOpen = false
        updateActiveTab { it.copy(dirPath = path, archivePath = null, title = if (path == initialRoot) "Internal" else f.name.ifEmpty { "/" }) }
    }

    fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            runCatching { permLauncher.launch(intent) }.onFailure {
                permLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermLauncher.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    fun openFile(entry: FileEntry) {
        when {
            entry.isDirectory -> openDir(entry.path)
            entry.isArchive -> updateActiveTab { it.copy(archivePath = entry.path, title = entry.name) }
            entry.ext in setOf("jpg", "jpeg", "png", "webp", "gif") -> imagePreviewFile = entry.file
            entry.ext in setOf("txt", "md", "json", "kt", "xml", "sh", "prop", "log", "csv", "js", "py") -> codeEditorFile = entry.file
            entry.ext == "apk" -> {
                val info = fileEngine.inspectApk(entry.file)
                if (info != null) apkInfoDlg = entry.file to info else toast("Cannot read APK")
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

    fun installApk(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { toast("Enable 'Install unknown apps' first") }
    }

    fun extractArchive(archiveFile: File) {
        scope.launch {
            val outDir = File(archiveFile.parentFile, archiveFile.nameWithoutExtension)
            progressState = Triple("Extracting", archiveFile.name, 0.05f)
            val res = archiveEngine.extract(archiveFile, outDir) { p, nm ->
                progressState = Triple("Extracting", nm, p)
            }
            progressState = null
            res.onSuccess {
                toast("Extracted to ${outDir.name}")
                openDir(outDir.absolutePath)
                reload()
            }.onFailure { toast("Extract failed: ${it.message}") }
        }
    }

    // Data loading effects
    LaunchedEffect(activeTab.dirPath, activeTab.archivePath, category, searchQuery, settings.showHidden, settings.sortField, settings.rootEnabled, refreshKey, hasPermission) {
        if (activeTab.archivePath != null) {
            val archFile = File(activeTab.archivePath)
            archiveEngine.listEntries(archFile).onSuccess { archiveEntries = it }.onFailure { toast("Cannot read archive") }
        } else {
            entries = when {
                searchQuery.isNotBlank() -> fileEngine.searchFiles(File(activeTab.dirPath), searchQuery, settings.showHidden)
                category != FileCategory.ALL -> fileEngine.listByCategory(File(initialRoot), category, settings.showHidden)
                else -> fileEngine.listDirectory(activeTab.dirPath, settings.showHidden, settings.sortField, settings.rootEnabled)
            }
        }
    }

    LaunchedEffect(currentTab, refreshKey, hasPermission) {
        trashList = fileEngine.loadTrash()
        if (currentTab == MainNavTab.STORAGE || currentTab == MainNavTab.FILES) {
            storageStats = fileEngine.computeStorageStats(File(initialRoot))
        }
        if (currentTab == MainNavTab.AI || currentTab == MainNavTab.STORAGE) {
            dupGroups = aiEngine.findDuplicates(File(initialRoot))
            looseCount = aiEngine.findLooseRootFiles(File(initialRoot)).size
        }
    }

    // Back button handling
    BackHandler(enabled = activeTab.archivePath != null || (currentTab == MainNavTab.FILES && activeTab.dirPath != initialRoot && activeTab.dirPath != "/")) {
        if (activeTab.archivePath != null) updateActiveTab { it.copy(archivePath = null, title = File(it.dirPath).name.ifEmpty { "Internal" }) }
        else File(activeTab.dirPath).parentFile?.let { openDir(it.absolutePath) }
    }

    // Auto-clear toast
    LaunchedEffect(snackMessage) {
        if (snackMessage != null) {
            kotlinx.coroutines.delay(2400)
            snackMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WallpaperBackdrop(settings = settings)

        Column(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // Permission Banner if All-Files not yet granted on Android 11+
            if (!hasPermission) {
                GlassCard(tokens = tokens, popup = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = tokens.warn)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Grant All Files Access", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Needed to browse Downloads, DCIM & archives", color = tokens.textMuted, fontSize = 11.sp)
                        }
                        AccentPillButton(tokens = tokens, onClick = ::requestStoragePermission) {
                            Text("Allow", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Clean Top Glass Bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(tokens.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("X", color = tokens.onAccent, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                when (currentTab) {
                                    MainNavTab.FILES -> if (activeTab.archivePath != null) File(activeTab.archivePath).name else activeTab.title
                                    MainNavTab.STORAGE -> "Storage"
                                    MainNavTab.AI -> "Local AI"
                                    MainNavTab.TRASH -> "Recycle Bin"
                                },
                                color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (settings.rootEnabled) {
                                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(tokens.danger.copy(alpha = 0.22f)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                    Text("ROOT", color = tokens.danger, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                        Text(
                            when (currentTab) {
                                MainNavTab.FILES -> activeTab.archivePath ?: activeTab.dirPath
                                MainNavTab.STORAGE -> "Visual analyzer & cleanup"
                                MainNavTab.AI -> "100% Offline • 0 KB uploaded"
                                MainNavTab.TRASH -> "${trashList.size} recoverable item(s)"
                            },
                            color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 3 Calm Top Buttons: Search, Settings, More
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(tokens.radiusSm)).background(tokens.glassBg).border(1.dp, tokens.border, RoundedCornerShape(tokens.radiusSm)).padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) searchQuery = "" }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Search, "Search", tint = tokens.textMain, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { showSettings = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Settings, "Settings", tint = tokens.accent, modifier = Modifier.size(20.dp))
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.MoreVert, "More", tint = tokens.textMain, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(text = { Text(if (settings.gridView) "List View" else "Grid View") }, onClick = { updateSettings(settings.copy(gridView = !settings.gridView)); showMoreMenu = false })
                            DropdownMenuItem(text = { Text("Sort: ${settings.sortField.label}") }, onClick = {
                                val next = SortField.entries[(settings.sortField.ordinal + 1) % SortField.entries.size]
                                updateSettings(settings.copy(sortField = next)); showMoreMenu = false
                            })
                            DropdownMenuItem(text = { Text("New Folder") }, onClick = { createFolderDlg = true; showMoreMenu = false })
                            DropdownMenuItem(text = { Text("New Tab") }, onClick = {
                                val id = UUID.randomUUID().toString()
                                tabs = tabs + FolderTab(id, "Internal", initialRoot)
                                activeTabId = id; showMoreMenu = false
                            })
                            DropdownMenuItem(text = { Text("Batch Rename") }, onClick = { showBatchRename = true; showMoreMenu = false })
                        }
                    }
                }
            }

            // Collapsible Search Bar
            AnimatedVisibility(visible = searchOpen) {
                GlassCard(tokens = tokens, popup = true, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it; if (currentTab != MainNavTab.FILES) currentTab = MainNavTab.FILES },
                        placeholder = { Text("Search files, .zip, .7z, .apk...", color = tokens.textMuted, fontSize = 13.sp) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = tokens.accent) },
                        trailingIcon = { IconButton(onClick = { searchQuery = ""; searchOpen = false }) { Icon(Icons.Rounded.Close, null, tint = tokens.textMuted) } },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent, focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Always-Visible Folder Tabs Strip (in Files view)
            if (currentTab == MainNavTab.FILES) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        val act = tab.id == activeTabId
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (act) tokens.accent.copy(alpha = 0.24f) else tokens.glassBg)
                                .border(1.dp, if (act) tokens.accent else tokens.border, CircleShape)
                                .clickable { activeTabId = tab.id; category = FileCategory.ALL }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(if (tab.archivePath != null) Icons.Rounded.FolderZip else Icons.Rounded.Folder, null, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(14.dp))
                            Text(tab.title, color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            if (tabs.size > 1) {
                                Icon(Icons.Rounded.Close, "Close tab", tint = tokens.textMuted, modifier = Modifier.size(14.dp).clickable {
                                    tabs = tabs.filterNot { it.id == tab.id }
                                    if (activeTabId == tab.id) activeTabId = tabs.first().id
                                })
                            }
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier.clip(CircleShape).background(tokens.glassBg).border(1.dp, tokens.border, CircleShape).clickable {
                                val id = UUID.randomUUID().toString()
                                tabs = tabs + FolderTab(id, "Internal", initialRoot)
                                activeTabId = id
                            }.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, "New tab", tint = tokens.textMain, modifier = Modifier.size(15.dp))
                            Text("Tab", color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Main Content Canvas
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (currentTab) {
                    MainNavTab.FILES -> FilesView(
                        tokens = tokens,
                        settings = settings,
                        activeTab = activeTab,
                        initialRoot = initialRoot,
                        category = category,
                        storageStats = storageStats,
                        entries = entries,
                        archiveEntries = archiveEntries,
                        selectedPaths = selectedPaths,
                        onCategory = { category = it },
                        onOpenStorage = { currentTab = MainNavTab.STORAGE },
                        onNavigateUp = { File(activeTab.dirPath).parentFile?.let { openDir(it.absolutePath) } },
                        onExitArchive = { updateActiveTab { it.copy(archivePath = null, title = File(it.dirPath).name.ifEmpty { "Internal" }) } },
                        onTestArchive = {
                            activeTab.archivePath?.let { p ->
                                scope.launch {
                                    val r = archiveEngine.testIntegrity(File(p))
                                    toast(r.getOrElse { "Error: ${it.message}" })
                                }
                            }
                        },
                        onExtractArchive = { activeTab.archivePath?.let { extractArchive(File(it)) } },
                        onTap = { entry ->
                            if (selectedPaths.isNotEmpty()) {
                                selectedPaths = if (selectedPaths.contains(entry.path)) selectedPaths - entry.path else selectedPaths + entry.path
                            } else openFile(entry)
                        },
                        onLongPress = { contextTarget = it },
                        onToggleSelect = { path ->
                            selectedPaths = if (selectedPaths.contains(path)) selectedPaths - path else selectedPaths + path
                        }
                    )

                    MainNavTab.STORAGE -> StorageView(
                        tokens = tokens,
                        stats = storageStats,
                        dupGroups = dupGroups,
                        onOpenCategory = { category = it; currentTab = MainNavTab.FILES },
                        onCleanCache = {
                            scope.launch(Dispatchers.IO) {
                                val bytes = fileEngine.folderSize(context.cacheDir)
                                context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                                withContext(Dispatchers.Main) { toast("Cleaned ${FormatUtils.formatBytes(bytes)} cache"); reload() }
                            }
                        },
                        onCleanDuplicates = {
                            scope.launch {
                                val extras = dupGroups.flatMap { it.files.drop(1) }
                                fileEngine.moveToTrash(extras)
                                toast("Moved ${extras.size} duplicate(s) to Trash")
                                reload()
                            }
                        },
                        onTrashLarge = { entry ->
                            scope.launch { fileEngine.moveToTrash(listOf(entry.file)); toast("Moved to Trash"); reload() }
                        }
                    )

                    MainNavTab.AI -> AiView(
                        tokens = tokens,
                        query = aiQuery,
                        insight = aiInsight,
                        dupCount = dupGroups.size,
                        looseCount = looseCount,
                        onQueryChange = { aiQuery = it },
                        onRunQuery = { q ->
                            scope.launch { aiInsight = aiEngine.answerQuery(q, File(initialRoot)) }
                        },
                        onOrganize = {
                            scope.launch {
                                val n = aiEngine.autoOrganizeRoot(File(initialRoot))
                                toast("Organized $n file(s)")
                                reload()
                            }
                        },
                        onOpenStorage = { currentTab = MainNavTab.STORAGE }
                    )

                    MainNavTab.TRASH -> TrashView(
                        tokens = tokens,
                        items = trashList,
                        iconPack = settings.iconPack,
                        folderTint = settings.folderTint,
                        onRestore = { entry ->
                            scope.launch { fileEngine.restoreFromTrash(listOf(entry)); toast("Restored ${entry.originalName}"); reload() }
                        },
                        onRestoreAll = {
                            scope.launch { val n = fileEngine.restoreFromTrash(trashList); toast("Restored $n item(s)"); reload() }
                        },
                        onEmpty = {
                            scope.launch { fileEngine.deleteTrashPermanently(trashList); toast("Trash emptied"); reload() }
                        }
                    )
                }

                // Floating + FAB (Files view, idle)
                if (currentTab == MainNavTab.FILES && selectedPaths.isEmpty() && clipboard == null) {
                    Column(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(visible = showFabMenu) {
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FabChoice("New Folder", Icons.Rounded.CreateNewFolder, tokens.accent, tokens) { showFabMenu = false; createFolderDlg = true }
                                FabChoice("New File", Icons.Rounded.NoteAdd, tokens.textMain, tokens) { showFabMenu = false; createFileDlg = true }
                                FabChoice("Create Archive", Icons.Rounded.FolderZip, tokens.warn, tokens) { showFabMenu = false; showCompress = true }
                                FabChoice("Batch Rename", Icons.Rounded.DriveFileRenameOutline, tokens.ok, tokens) { showFabMenu = false; showBatchRename = true }
                            }
                        }
                        FloatingActionButton(
                            onClick = { showFabMenu = !showFabMenu },
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Icon(if (showFabMenu) Icons.Rounded.Close else Icons.Rounded.Add, "Add")
                        }
                    }
                }

                // Multi-Select Bar WITH Crisp Icons on Copy, Cut, Zip/Extract, Rename, Tag, Delete!
                if (currentTab == MainNavTab.FILES && selectedPaths.isNotEmpty()) {
                    GlassCard(tokens = tokens, popup = true, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(onClick = { selectedPaths = emptySet() }, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.Close, "Clear", tint = tokens.textMain) }
                            Text("${selectedPaths.size}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, modifier = Modifier.padding(end = 6.dp))
                            ActionBarChip("Copy", Icons.Rounded.ContentCopy, tokens.textMain) { clipboard = ClipboardState(false, selectedPaths.toList()); selectedPaths = emptySet(); toast("Copied — open target & Paste") }
                            ActionBarChip("Cut", Icons.Rounded.ContentCut, tokens.textMain) { clipboard = ClipboardState(true, selectedPaths.toList()); selectedPaths = emptySet(); toast("Cut — open target & Paste") }
                            ActionBarChip("Zip", Icons.Rounded.FolderZip, tokens.warn) { showCompress = true }
                            ActionBarChip("Rename", Icons.Rounded.DriveFileRenameOutline, tokens.ok) { showBatchRename = true }
                            ActionBarChip("Tag", Icons.Rounded.Label, tokens.textMain) { showTagFor = selectedPaths.toList() }
                            ActionBarChip("Delete", Icons.Rounded.DeleteOutline, tokens.danger) {
                                scope.launch {
                                    fileEngine.moveToTrash(selectedPaths.map { File(it) })
                                    selectedPaths = emptySet()
                                    toast("Moved to Trash")
                                    reload()
                                }
                            }
                        }
                    }
                }

                // Clipboard Paste Bar WITH Crisp Icons
                val clip = clipboard
                if (currentTab == MainNavTab.FILES && clip != null && selectedPaths.isEmpty()) {
                    GlassCard(tokens = tokens, popup = true, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (clip.isCut) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy, null, tint = tokens.accent, modifier = Modifier.size(18.dp))
                            Text("${clip.paths.size} item(s)", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            TextButton(onClick = { clipboard = null }) { Text("Cancel", color = tokens.textMuted) }
                            AccentPillButton(tokens = tokens, onClick = {
                                scope.launch {
                                    val count = fileEngine.copyOrMove(clip.paths, activeTab.dirPath, clip.isCut)
                                    clipboard = null
                                    toast("${if (clip.isCut) "Moved" else "Copied"} $count item(s)")
                                    reload()
                                }
                            }) {
                                Icon(Icons.Rounded.ContentPaste, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Paste", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Floating Glass Toast
                androidx.compose.animation.AnimatedVisibility(visible = snackMessage != null, enter = fadeIn() + slideInVertically(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
                    GlassCard(tokens = tokens, popup = true, radius = 999.dp) {
                        Text(snackMessage ?: "", color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
                    }
                }
            }

            // Bottom Floating Frosted Glass Navigation Dock (4 Clean Sections: Files · Storage · AI · Trash)
            GlassCard(
                tokens = tokens,
                popup = true,
                radius = 24.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.SpaceAround) {
                    MainNavTab.entries.filter { it != MainNavTab.AI || settings.aiEnabled }.forEach { tab ->
                        val act = currentTab == tab
                        val ico = when (tab) {
                            MainNavTab.FILES -> Icons.Rounded.Folder
                            MainNavTab.STORAGE -> Icons.Rounded.PieChart
                            MainNavTab.AI -> Icons.Rounded.AutoAwesome
                            MainNavTab.TRASH -> Icons.Rounded.DeleteOutline
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (act) tokens.accent.copy(alpha = 0.22f) else Color.Transparent)
                                .border(if (act) 1.dp else 0.dp, if (act) tokens.accent.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(18.dp))
                                .clickable { currentTab = tab; selectedPaths = emptySet() }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(ico, tab.label, tint = if (act) tokens.accent else tokens.textMuted, modifier = Modifier.size(20.dp))
                            Text(tab.label, color = if (act) tokens.textMain else tokens.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ---- DIALOGS & SHEETS ----
        if (showSettings) {
            SettingsDialog(
                settings = settings,
                tokens = tokens,
                onUpdate = updateSettings,
                onPickWallpaper = { wallpaperPicker.launch("image/*") },
                onDismiss = { showSettings = false }
            )
        }

        contextTarget?.let { target ->
            ContextActionDialog(
                entry = target,
                tokens = tokens,
                iconPack = settings.iconPack,
                folderTint = settings.folderTint,
                aiEnabled = settings.aiEnabled,
                onDismiss = { contextTarget = null },
                onOpen = { openFile(target) },
                onCut = { clipboard = ClipboardState(true, listOf(target.path)); toast("Ready to move") },
                onCopy = { clipboard = ClipboardState(false, listOf(target.path)); toast("Ready to copy") },
                onExtractOrCompress = {
                    if (target.isArchive) extractArchive(target.file)
                    else { selectedPaths = setOf(target.path); showCompress = true }
                },
                onRename = { renameTarget = target },
                onTag = { showTagFor = listOf(target.path) },
                onToggleFav = {
                    val f = store.getFavorites().toMutableSet()
                    if (!f.add(target.path)) f.remove(target.path)
                    store.setFavorites(f); reload()
                },
                onAiAnalyze = {
                    scope.launch { aiReportDlg = aiEngine.analyzeFile(target.file) }
                },
                onInfo = {
                    scope.launch {
                        val sha = fileEngine.computeDigest(target.file, "SHA-256")
                        val md5 = fileEngine.computeDigest(target.file, "MD5")
                        fileInfoDlg = Triple(target, sha, md5)
                    }
                },
                onDelete = {
                    scope.launch { fileEngine.moveToTrash(listOf(target.file)); toast("Moved to Trash"); reload() }
                }
            )
        }

        progressState?.let { (t, d, p) -> ProgressOverlayDialog(t, d, p, tokens) }

        if (createFolderDlg) {
            InputNameDialog("New Folder", "", "Folder name", "Create", tokens, onConfirm = { nm ->
                fileEngine.createFolder(activeTab.dirPath, nm).onSuccess { toast("Created $nm"); reload() }.onFailure { toast("Failed: ${it.message}") }
                createFolderDlg = false
            }, onDismiss = { createFolderDlg = false })
        }

        if (createFileDlg) {
            InputNameDialog("New File", "", "e.g. notes.txt", "Create", tokens, onConfirm = { nm ->
                fileEngine.createFile(activeTab.dirPath, nm, "").onSuccess { toast("Created $nm"); reload() }.onFailure { toast("Failed: ${it.message}") }
                createFileDlg = false
            }, onDismiss = { createFileDlg = false })
        }

        renameTarget?.let { target ->
            InputNameDialog("Rename", target.name, "New name", "Save", tokens, onConfirm = { nm ->
                fileEngine.rename(target.file, nm).onSuccess { toast("Renamed to $nm"); reload() }.onFailure { toast("Failed: ${it.message}") }
                renameTarget = null
            }, onDismiss = { renameTarget = null })
        }

        if (showBatchRename) {
            val targets = if (selectedPaths.isNotEmpty()) selectedPaths.map { File(it) }
            else entries.filter { !it.isDirectory }.take(6).map { it.file }
            BatchRenameDialog(targets, tokens, onConfirm = { pre, start ->
                targets.forEachIndexed { idx, f ->
                    val ext = if (!f.isDirectory && f.extension.isNotEmpty()) ".${f.extension}" else ""
                    val newName = "${pre}${f.nameWithoutExtension}_${(start + idx).toString().padStart(2, '0')}$ext"
                    fileEngine.rename(f, newName)
                }
                showBatchRename = false; selectedPaths = emptySet(); toast("Batch renamed ${targets.size} file(s)"); reload()
            }, onDismiss = { showBatchRename = false })
        }

        if (showCompress) {
            val sources = if (selectedPaths.isNotEmpty()) selectedPaths.map { File(it) }
            else entries.take(2).map { it.file }
            CompressDialog(settings.defaultArchiveFormat, sources.size, tokens, onConfirm = { nm, fmt ->
                showCompress = false; selectedPaths = emptySet()
                scope.launch {
                    val dest = File(activeTab.dirPath, "$nm.$fmt")
                    progressState = Triple("Compressing", dest.name, 0.05f)
                    val res = archiveEngine.compress(sources, dest, fmt) { p, label -> progressState = Triple("Compressing", label, p) }
                    progressState = null
                    res.onSuccess { toast("Created ${dest.name}"); reload() }.onFailure { toast("Failed: ${it.message}") }
                }
            }, onDismiss = { showCompress = false })
        }

        showTagFor?.let { paths ->
            TagColorDialog(tokens, onPick = { color ->
                val map = store.getTags().toMutableMap()
                paths.forEach { if (color == null) map.remove(it) else map[it] = color }
                store.setTags(map); selectedPaths = emptySet(); reload()
            }, onDismiss = { showTagFor = null })
        }

        imagePreviewFile?.let { file ->
            ImagePreviewDialog(file, tokens, onSetWallpaper = {
                scope.launch(Dispatchers.IO) {
                    val dst = File(context.filesDir, "custom_wallpaper.jpg")
                    runCatching { file.copyTo(dst, overwrite = true) }
                    withContext(Dispatchers.Main) { updateSettings(settings.copy(wallpaperId = "custom", customWallpaperPath = dst.absolutePath)); toast("Wallpaper updated!") }
                }
            }, onDismiss = { imagePreviewFile = null })
        }

        codeEditorFile?.let { file ->
            CodeEditorDialog(file, tokens, onSave = { content ->
                runCatching { file.writeText(content) }.onSuccess { toast("Saved ${file.name}") }.onFailure { toast("Write failed") }
            }, onDismiss = { codeEditorFile = null })
        }

        apkInfoDlg?.let { (file, info) ->
            ApkInspectorDialog(info, tokens, onInstall = { installApk(file) }, onAiCheck = {
                scope.launch { aiReportDlg = aiEngine.analyzeFile(file) }
            }, onDismiss = { apkInfoDlg = null })
        }

        fileInfoDlg?.let { (entry, sha, md5) ->
            FileInfoDialog(entry, sha, md5, tokens) { fileInfoDlg = null }
        }

        aiReportDlg?.let { report -> AiReportDialog(report, tokens) { aiReportDlg = null } }
    }
}

@Composable
private fun FabChoice(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, tokens: GlassTokens, onClick: () -> Unit) {
    GlassCard(tokens = tokens, popup = true, radius = 16.dp, modifier = Modifier.clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ActionBarChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(17.dp))
        Text(label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilesView(
    tokens: GlassTokens,
    settings: AppSettings,
    activeTab: FolderTab,
    initialRoot: String,
    category: FileCategory,
    storageStats: StorageStats?,
    entries: List<FileEntry>,
    archiveEntries: List<ArchiveEntryItem>,
    selectedPaths: Set<String>,
    onCategory: (FileCategory) -> Unit,
    onOpenStorage: () -> Unit,
    onNavigateUp: () -> Unit,
    onExitArchive: () -> Unit,
    onTestArchive: () -> Unit,
    onExtractArchive: () -> Unit,
    onTap: (FileEntry) -> Unit,
    onLongPress: (FileEntry) -> Unit,
    onToggleSelect: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        // Archive browse mode
        if (activeTab.archivePath != null) {
            GlassCard(tokens = tokens, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onExitArchive) { Icon(Icons.Rounded.ArrowBack, "Back", tint = tokens.textMain) }
                    Text("${archiveEntries.size} entries", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onTestArchive) { Text("Test", color = tokens.ok, fontWeight = FontWeight.Bold) }
                    AccentPillButton(tokens = tokens, onClick = onExtractArchive) {
                        Icon(Icons.Rounded.Unarchive, null, tint = tokens.onAccent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Extract", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
            LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(archiveEntries) { e ->
                    GlassCard(tokens = tokens, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (e.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile, null, tint = if (e.isDirectory) tokens.warn else tokens.accent)
                            Column(modifier = Modifier.weight(1f)) {
                                NameGlassPill(tokens, settings.nameStyle) {
                                    Text(e.name, color = tokens.textMain, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(FormatUtils.formatBytes(e.sizeBytes), color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
            return
        }

        // Sleek Storage Hero Card at root
        val stats = storageStats
        if (stats != null && activeTab.dirPath == initialRoot && category == FileCategory.ALL) {
            val pct = (stats.usedBytes.toFloat() / stats.totalBytes.coerceAtLeast(1L)).coerceIn(0f, 1f)
            GlassCard(tokens = tokens, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onOpenStorage)) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("INTERNAL STORAGE", color = tokens.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                        Text("${FormatUtils.formatBytes(stats.usedBytes)} / ${FormatUtils.formatBytes(stats.totalBytes)}", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 15.sp)
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.fillMaxWidth(0.92f).height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                            Box(Modifier.fillMaxWidth(pct).fillMaxHeight().clip(CircleShape).background(tokens.accent))
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${(pct * 100).toInt()}%", color = tokens.accent, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 22.sp)
                        Text("Analyze →", color = tokens.textMuted, fontSize = 11.sp)
                    }
                }
            }
        }

        // Category Filter Pills
        LazyRow(modifier = Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FileCategory.entries) { cat ->
                val act = cat == category
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (act) tokens.accent else tokens.glassBg)
                        .border(1.dp, if (act) Color.White.copy(alpha = 0.35f) else tokens.border, CircleShape)
                        .clickable { onCategory(cat) }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(cat.label, color = if (act) tokens.onAccent else tokens.textMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Go Up shortcut
        if (activeTab.dirPath != initialRoot && category == FileCategory.ALL) {
            Row(
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onNavigateUp).padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.ArrowUpward, null, tint = tokens.accent, modifier = Modifier.size(14.dp))
                Text("Parent Folder", color = tokens.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // File List or Grid
        if (entries.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Folder is empty", color = tokens.textMuted, fontSize = 13.sp)
            }
        } else if (settings.gridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(112.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 100.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.path }) { entry ->
                    val sel = selectedPaths.contains(entry.path)
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.radiusSm))
                            .background(if (sel) tokens.accent.copy(alpha = 0.24f) else tokens.glassBg)
                            .border(1.dp, if (sel) tokens.accent else tokens.border, RoundedCornerShape(tokens.radiusSm))
                            .combinedClickable(onClick = { onTap(entry) }, onLongClick = { onLongPress(entry) })
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RealisticFileIcon(entry, settings.iconPack, settings.folderTint, tokens.accent, 50.dp)
                        NameGlassPill(tokens, settings.nameStyle) {
                            Text(entry.name, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                        Text(if (entry.isDirectory) "${entry.childCount} items" else FormatUtils.formatBytes(entry.sizeBytes), color = tokens.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 100.dp, top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(entries, key = { it.path }) { entry ->
                    val sel = selectedPaths.contains(entry.path)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(tokens.radiusSm + 2.dp))
                            .background(if (sel) tokens.accent.copy(alpha = 0.24f) else tokens.glassBg)
                            .border(1.dp, if (sel) tokens.accent else tokens.borderSoft, RoundedCornerShape(tokens.radiusSm + 2.dp))
                            .combinedClickable(onClick = { onTap(entry) }, onLongClick = { onLongPress(entry) })
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(modifier = Modifier.clickable { onToggleSelect(entry.path) }) {
                            RealisticFileIcon(entry, settings.iconPack, settings.folderTint, tokens.accent, 42.dp)
                            if (sel) {
                                Box(Modifier.size(18.dp).align(Alignment.TopEnd).clip(CircleShape).background(tokens.accent).border(1.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Check, null, tint = tokens.onAccent, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            NameGlassPill(tokens, settings.nameStyle) {
                                Text(entry.name, color = tokens.textMain, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (entry.isFavorite) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Rounded.Star, null, tint = tokens.warn, modifier = Modifier.size(12.dp))
                                }
                                entry.tagColorHex?.let { hx ->
                                    Spacer(Modifier.width(4.dp))
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(hx)))
                                }
                            }
                            Text(
                                buildString {
                                    append(if (entry.isDirectory) "${entry.childCount} items" else FormatUtils.formatBytes(entry.sizeBytes))
                                    if (entry.lastModified > 0L) append(" • ${FormatUtils.timeAgo(entry.lastModified)}")
                                    if (settings.showPermissions && entry.permissions.isNotEmpty()) append(" • ${entry.permissions}")
                                },
                                color = tokens.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 2.dp)
                            )
                        }
                        IconButton(onClick = { onLongPress(entry) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.MoreVert, "Actions", tint = tokens.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageView(
    tokens: GlassTokens,
    stats: StorageStats?,
    dupGroups: List<DuplicateGroup>,
    onOpenCategory: (FileCategory) -> Unit,
    onCleanCache: () -> Unit,
    onCleanDuplicates: () -> Unit,
    onTrashLarge: (FileEntry) -> Unit
) {
    if (stats == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = tokens.accent) }
        return
    }
    val segs = listOf(
        Triple("Videos", stats.videosBytes, Color(0xFFFF6584)) to FileCategory.MEDIA,
        Triple("Archives", stats.archivesBytes, Color(0xFFFFC038)) to FileCategory.ARCHIVES,
        Triple("APKs", stats.apksBytes, Color(0xFF22E58B)) to FileCategory.APK,
        Triple("Photos", stats.imagesBytes, Color(0xFF60C4FF)) to FileCategory.MEDIA,
        Triple("Audio", stats.audioBytes, Color(0xFF00E5FF)) to FileCategory.MEDIA,
        Triple("Docs", stats.docsBytes, Color(0xFF94A3B8)) to FileCategory.ALL
    ).filter { it.first.second > 0L }
    val sum = segs.sumOf { it.first.second }.coerceAtLeast(1L)
    val dupWasted = dupGroups.sumOf { it.sizeBytes * (it.files.size - 1) }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            GlassCard(tokens = tokens) {
                Row(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, style = Stroke(24f, cap = StrokeCap.Round))
                            var start = -90f
                            segs.forEach { (triple, _) ->
                                val sweep = (triple.second.toFloat() / sum) * 360f
                                drawArc(triple.third, start, sweep.coerceAtLeast(4f) - 2f, false, style = Stroke(24f, cap = StrokeCap.Round))
                                start += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(FormatUtils.formatBytes(stats.usedBytes), color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 14.sp)
                            Text("used", color = tokens.textMuted, fontSize = 11.sp)
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Free: ${FormatUtils.formatBytes(stats.freeBytes)}", color = tokens.ok, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Cache: ${FormatUtils.formatBytes(stats.cacheBytes)}", color = tokens.textMuted, fontSize = 12.sp)
                        AccentPillButton(tokens = tokens, onClick = onCleanCache, modifier = Modifier.fillMaxWidth()) {
                            Text("Clean Cache", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        item {
            GlassCard(tokens = tokens) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Duplicate Files (${dupGroups.size} groups)", color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(if (dupWasted > 0L) "Save ${FormatUtils.formatBytes(dupWasted)} safely" else "Zero duplicates detected", color = if (dupWasted > 0L) tokens.warn else tokens.ok, fontSize = 12.sp)
                    }
                    if (dupGroups.isNotEmpty()) {
                        AccentPillButton(tokens = tokens, onClick = onCleanDuplicates) {
                            Text("Clean", color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        items(segs) { (triple, cat) ->
            val pct = (triple.second.toFloat() / sum).coerceIn(0f, 1f)
            GlassCard(tokens = tokens, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth().clickable { onOpenCategory(cat) }) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(triple.third))
                            Text(triple.first, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Text(FormatUtils.formatBytes(triple.second), color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                        Box(Modifier.fillMaxWidth(pct).fillMaxHeight().clip(CircleShape).background(triple.third))
                    }
                }
            }
        }
        if (stats.largeFiles.isNotEmpty()) {
            item { Text("Large Files (>50 MB)", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
            items(stats.largeFiles) { f ->
                GlassCard(tokens = tokens, radius = tokens.radiusSm, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, color = tokens.textMain, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(FormatUtils.formatBytes(f.sizeBytes), color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onTrashLarge(f) }) { Icon(Icons.Rounded.DeleteOutline, "Trash", tint = tokens.danger) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiView(
    tokens: GlassTokens,
    query: String,
    insight: AiInsight?,
    dupCount: Int,
    looseCount: Int,
    onQueryChange: (String) -> Unit,
    onRunQuery: (String) -> Unit,
    onOrganize: () -> Unit,
    onOpenStorage: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(tokens = tokens) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tokens.accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = tokens.onAccent)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("X-ARCHIVES Local AI", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    Text("100% Offline • Lightweight • 0 KB Uploaded", color = tokens.ok, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        GlassCard(tokens = tokens) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("Ask: duplicates, APK risk, organize...", color = tokens.textMuted, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent, unfocusedBorderColor = tokens.borderSoft),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onRunQuery(query) }, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tokens.accent)) {
                        Icon(Icons.Rounded.Send, "Ask", tint = tokens.onAccent)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Find duplicates", "APK risk", "Organize root", "Large files")) { chip ->
                        Box(Modifier.clip(CircleShape).background(tokens.glassSoft).clickable { onQueryChange(chip); onRunQuery(chip) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            Text(chip, color = tokens.textMain, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                insight?.let { ans ->
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tokens.glassPopup).border(1.dp, tokens.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(ans.title, color = tokens.accent, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text(ans.body, color = tokens.textMain, fontSize = 12.sp)
                        if (ans.actionLabel != null) {
                            AccentPillButton(tokens = tokens, onClick = { if (ans.actionType == "organize") onOrganize() else onOpenStorage() }) {
                                Text(ans.actionLabel, color = tokens.onAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassCard(tokens = tokens, modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Duplicates", color = tokens.warn, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("$dupCount", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 24.sp)
                    Text("SHA-256 matches", color = tokens.textMuted, fontSize = 11.sp)
                }
            }
            GlassCard(tokens = tokens, modifier = Modifier.weight(1f).clickable { if (looseCount > 0) onOrganize() }) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Loose Root", color = tokens.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("$looseCount", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 24.sp)
                    Text(if (looseCount > 0) "Tap to organize" else "All tidy ✓", color = if (looseCount > 0) tokens.textMuted else tokens.ok, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TrashView(
    tokens: GlassTokens,
    items: List<TrashEntry>,
    iconPack: IconPackStyle,
    folderTint: FolderTint,
    onRestore: (TrashEntry) -> Unit,
    onRestoreAll: () -> Unit,
    onEmpty: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassCard(tokens = tokens) {
            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("${items.size} deleted item(s)", color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(FormatUtils.formatBytes(items.sumOf { it.sizeBytes }), color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                if (items.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onRestoreAll) { Text("Restore All", color = tokens.ok, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                        TextButton(onClick = onEmpty) { Text("Empty", color = tokens.danger, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    }
                }
            }
        }
        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Recycle Bin is spotless", color = tokens.textMuted) }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(items, key = { it.id }) { t ->
                    val fake = FileEntry(File(t.trashedFilePath), t.originalName, t.originalPath, t.isDirectory, t.sizeBytes, t.deletedAt, File(t.originalName).extension.lowercase())
                    GlassCard(tokens = tokens, radius = tokens.radiusSm) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            RealisticFileIcon(fake, iconPack, folderTint, tokens.accent, 38.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.originalName, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(FormatUtils.formatBytes(t.sizeBytes), color = tokens.textMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                            TextButton(onClick = { onRestore(t) }) { Text("Restore", color = tokens.ok, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}
