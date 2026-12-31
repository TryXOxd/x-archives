package dev.xarchives.manager.ui.players

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.ui.AccentPillButton
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

private const val FULL_EDIT_LIMIT_BYTES = 200L * 1024L // <= 200 KB single-buffer edit
private const val STREAM_CHUNK_BYTES = 64 * 1024       // 64 KB sliding window for 1 GB+ files!
private const val STREAM_IO_BUF = 256 * 1024           // 256 KB buffered splice copy
private const val HIGHLIGHT_LIMIT_CHARS = 32_000

private class SyntaxHighlightTransformation(val ext: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.length > HIGHLIGHT_LIMIT_CHARS) return TransformedText(text, OffsetMapping.Identity)
        val built = buildAnnotatedString {
            append(raw)
            Regex("(//[^\\n]*|#[^\\n]*|<!--[\\s\\S]*?-->)").findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFF7D8FA8)), m.range.first, m.range.last + 1)
            }
            Regex("\"[^\"\\n]*\"").findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFF22E58B)), m.range.first, m.range.last + 1)
            }
            Regex("\\b\\d+(\\.\\d+)?\\b").findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFFFFC038)), m.range.first, m.range.last + 1)
            }
            val kw = when (ext) {
                "json" -> "\\b(true|false|null)\\b"
                "html", "htm", "xml", "svg" -> "</?[a-zA-Z0-9_-]+"
                "sql" -> "\\b(SELECT|FROM|WHERE|INSERT|UPDATE|DELETE|JOIN|CREATE|TABLE|VALUES|AND|OR|LIMIT|ORDER|BY)\\b"
                else -> "\\b(package|import|class|object|fun|val|var|return|if|else|for|while|when|try|catch|def|const|let|function|public|private|true|false|null|async|await)\\b"
            }
            Regex(kw, RegexOption.IGNORE_CASE).findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFFFF7B9C), fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(built, OffsetMapping.Identity)
    }
}

private data class ChunkWindow(val startByte: Long, val endByte: Long, val text: String)

/** UTF-8 boundary-safe 64 KB reader — never splits Hindi/emoji chars or OOMs on 1 GB+ files! */
private fun readUtf8Chunk(file: File, pageIndex: Int): ChunkWindow {
    if (!file.exists() || !file.canRead()) return ChunkWindow(0L, 0L, "")
    return runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val totalLen = raf.length()
            if (totalLen == 0L) return@use ChunkWindow(0L, 0L, "")
            var start = pageIndex.toLong() * STREAM_CHUNK_BYTES
            if (start >= totalLen) start = ((totalLen - 1) / STREAM_CHUNK_BYTES) * STREAM_CHUNK_BYTES

            // Back up to UTF-8 leading byte if mid-character (max 3 bytes)
            if (start > 0) {
                var back = 0
                while (back < 3 && start > 0) {
                    raf.seek(start)
                    val b = raf.readUnsignedByte()
                    if ((b and 0xC0) == 0x80) { start--; back++ } else break
                }
            }
            var end = minOf(totalLen, start + STREAM_CHUNK_BYTES)
            if (end < totalLen) {
                var back = 0
                while (back < 3 && end > start) {
                    raf.seek(end)
                    val b = raf.readUnsignedByte()
                    if ((b and 0xC0) == 0x80) { end--; back++ } else break
                }
            }
            val len = (end - start).coerceAtLeast(0L).toInt()
            val buf = ByteArray(len)
            raf.seek(start)
            raf.readFully(buf)
            ChunkWindow(start, end, String(buf, Charsets.UTF_8))
        }
    }.getOrElse { ChunkWindow(0L, 0L, "Error reading file chunk: ${it.message}") }
}

/** Streaming byte-range splice save — edits ANY chunk inside a 1 GB+ file using ~256 KB RAM! */
private suspend fun spliceChunkToFile(
    file: File,
    oldStart: Long,
    oldEnd: Long,
    newChunkText: String,
    onProgress: (Float) -> Unit
): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
        val total = file.length().coerceAtLeast(1L)
        val tmp = File(file.parentFile, ".${file.name}.xarchives_edit_${System.currentTimeMillis()}")
        var copied = 0L
        val buf = ByteArray(STREAM_IO_BUF)
        RandomAccessFile(file, "r").use { raf ->
            tmp.outputStream().buffered(STREAM_IO_BUF).use { out ->
                var rem = oldStart
                raf.seek(0L)
                while (rem > 0L) {
                    coroutineContext.ensureActive()
                    val r = raf.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    rem -= r
                    copied += r
                    if ((copied and 0x3FFFFFL) == 0L) onProgress((copied.toFloat() / total).coerceIn(0f, 0.99f))
                }
                val newBytes = newChunkText.toByteArray(Charsets.UTF_8)
                out.write(newBytes)
                copied += (oldEnd - oldStart)
                raf.seek(oldEnd)
                while (true) {
                    coroutineContext.ensureActive()
                    val r = raf.read(buf)
                    if (r <= 0) break
                    out.write(buf, 0, r)
                    copied += r
                    if ((copied and 0x3FFFFFL) == 0L) onProgress((copied.toFloat() / total).coerceIn(0f, 0.99f))
                }
                out.flush()
            }
        }
        val finalLen = tmp.length()
        if (!tmp.renameTo(file)) {
            tmp.inputStream().buffered(STREAM_IO_BUF).use { inp ->
                file.outputStream().buffered(STREAM_IO_BUF).use { out -> inp.copyTo(out, STREAM_IO_BUF) }
            }
            tmp.delete()
        }
        onProgress(1f)
        finalLen
    }
}

/** Streaming search across entire 1 GB+ file with live progress & cancel support! */
private suspend fun streamingFindChunk(
    file: File,
    query: String,
    startPage: Int,
    totalPages: Int,
    onProgress: (Float) -> Unit
): Int? = withContext(Dispatchers.IO) {
    if (query.isBlank()) return@withContext null
    val needle = query.lowercase()
    for (offset in 0 until totalPages) {
        coroutineContext.ensureActive()
        val p = (startPage + offset) % totalPages
        val chunk = readUtf8Chunk(file, p)
        if (chunk.text.lowercase().contains(needle)) return@withContext p
        if (offset % 4 == 0) onProgress((offset + 1).toFloat() / totalPages.coerceAtLeast(1))
    }
    null
}

@Composable
fun CodeEditorScreen(
    file: File,
    tokens: GlassTokens,
    onOpenHtmlPreview: ((File) -> Unit)? = null,
    onSaved: (String) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboardMgr = LocalClipboardManager.current
    var fileLen by remember(file.absolutePath) { mutableStateOf(file.length()) }
    val isLargeFile = fileLen > FULL_EDIT_LIMIT_BYTES
    val totalPages = remember(fileLen) {
        if (fileLen <= FULL_EDIT_LIMIT_BYTES) 1 else ((fileLen + STREAM_CHUNK_BYTES - 1) / STREAM_CHUNK_BYTES).toInt().coerceAtLeast(1)
    }

    var pageIndex by remember(file.absolutePath) { mutableStateOf(0) }
    var windowRange by remember { mutableStateOf(0L to 0L) }
    var text by remember { mutableStateOf("") }
    var savedText by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var savingProgress by remember { mutableStateOf<Float?>(null) }
    var searchProgress by remember { mutableStateOf<Float?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    var fontSizeSp by remember { mutableStateOf(13f) }
    var wordWrap by remember { mutableStateOf(true) }
    var readOnly by remember { mutableStateOf(false) }
    var showFind by remember { mutableStateOf(false) }
    var showJumpDlg by remember { mutableStateOf(false) }
    var showSnippets by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var jumpInput by remember { mutableStateOf("") }

    val dirty = text != savedText
    val ext = remember(file.name) { file.extension.lowercase() }
    val isHtml = ext == "html" || ext == "htm"

    LaunchedEffect(file.absolutePath, pageIndex) {
        loading = true
        val res = withContext(Dispatchers.IO) {
            if (file.length() > FULL_EDIT_LIMIT_BYTES) {
                val win = readUtf8Chunk(file, pageIndex)
                Triple(win.startByte, win.endByte, win.text)
            } else {
                val t = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                Triple(0L, file.length(), t)
            }
        }
        windowRange = res.first to res.second
        text = res.third
        savedText = res.third
        undoStack.clear()
        redoStack.clear()
        loading = false
    }

    fun updateText(next: String) {
        if (next != text && !readOnly) {
            if (undoStack.size > 30) undoStack.removeAt(0)
            undoStack.add(text)
            redoStack.clear()
            text = next
        }
    }

    fun saveCurrent() {
        if (savingProgress != null) return
        scope.launch {
            savingProgress = 0.02f
            val res = if (!isLargeFile) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        file.writeText(text, Charsets.UTF_8)
                        file.length()
                    }
                }
            } else {
                spliceChunkToFile(file, windowRange.first, windowRange.second, text) { p ->
                    savingProgress = p
                }
            }
            savingProgress = null
            res.onSuccess { newLen ->
                fileLen = newLen
                savedText = text
                windowRange = windowRange.first to (windowRange.first + text.toByteArray(Charsets.UTF_8).size)
                onSaved("Saved ${file.name} (${FormatUtils.formatBytes(newLen)})")
            }.onFailure { onSaved("Save failed: ${it.message}") }
        }
    }

    val lineCount = remember(text) { text.count { it == '\n' } + 1 }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF6070A10))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Solid Top IDE Header
        GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        file.name + (if (dirty) " •" else ""),
                        color = if (dirty) tokens.warn else tokens.textMain,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isLargeFile) "1GB+ Safe Editor • ${FormatUtils.formatBytes(fileLen)} • Page ${pageIndex + 1}/$totalPages"
                        else "$lineCount lines • ${FormatUtils.formatBytes(fileLen)}",
                        color = if (isLargeFile) tokens.accent else tokens.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1
                    )
                }
                if (isHtml && onOpenHtmlPreview != null) {
                    IconButton(onClick = { onOpenHtmlPreview(file) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Visibility, "Preview HTML", tint = tokens.ok, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = { if (undoStack.isNotEmpty()) { redoStack.add(text); text = undoStack.removeAt(undoStack.lastIndex) } }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (undoStack.isNotEmpty()) tokens.textMain else tokens.textMuted, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { if (redoStack.isNotEmpty()) { undoStack.add(text); text = redoStack.removeAt(redoStack.lastIndex) } }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = if (redoStack.isNotEmpty()) tokens.textMain else tokens.textMuted, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { readOnly = !readOnly }, modifier = Modifier.size(34.dp)) {
                    Icon(if (readOnly) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Lock Edit", tint = if (readOnly) tokens.warn else tokens.textMuted, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = ::saveCurrent, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Save, "Save", tint = if (dirty) tokens.ok else tokens.accent, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Save Progress Bar (for 1 GB+ chunk splice writes!)
        savingProgress?.let { p ->
            Column(modifier = Modifier.fillMaxWidth().background(tokens.ok.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text("Streaming save to disk… ${(p * 100).toInt()}%", color = tokens.ok, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(3.dp))
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(3.dp), color = tokens.ok)
            }
        }

        // Streaming Paging Strip for Large Files (> 200 KB up to multi-GB!)
        if (isLargeFile) {
            Row(
                modifier = Modifier.fillMaxWidth().background(tokens.accent.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${FormatUtils.formatBytes(windowRange.first)} → ${FormatUtils.formatBytes(windowRange.second)}",
                    color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { jumpInput = "${pageIndex + 1}"; showJumpDlg = true }.padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = { pageIndex = 0 }, enabled = pageIndex > 0, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.FirstPage, "Start", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    IconButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.ChevronLeft, "Prev", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    Text(
                        "${pageIndex + 1}/$totalPages",
                        color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.12f)).clickable { jumpInput = "${pageIndex + 1}"; showJumpDlg = true }.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                    IconButton(onClick = { if (pageIndex < totalPages - 1) pageIndex++ }, enabled = pageIndex < totalPages - 1, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.ChevronRight, "Next", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    IconButton(onClick = { pageIndex = totalPages - 1 }, enabled = pageIndex < totalPages - 1, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.LastPage, "End", tint = Color.White, modifier = Modifier.size(16.dp)) }
                }
            }
        }

        // Find & Replace Bar (with streaming search across entire 1 GB+ file!)
        AnimatedVisibility(visible = showFind) {
            GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = findQuery, onValueChange = { findQuery = it },
                            placeholder = { Text("Find", fontSize = 12.sp) }, singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceQuery, onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace", fontSize = 12.sp) }, singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (isLargeFile) {
                            AccentPillButton(tokens = tokens, onClick = {
                                if (searchProgress != null) { searchJob?.cancel(); searchProgress = null; return@AccentPillButton }
                                searchJob = scope.launch {
                                    searchProgress = 0.01f
                                    val hit = streamingFindChunk(file, findQuery, (pageIndex + 1) % totalPages, totalPages) { p -> searchProgress = p }
                                    searchProgress = null
                                    if (hit != null) { pageIndex = hit; onSaved("Match found on page ${hit + 1}") }
                                    else onSaved("No match found in file")
                                }
                            }, modifier = Modifier.weight(1f)) {
                                Text(if (searchProgress != null) "Cancel (${(searchProgress!! * 100).toInt()}%)" else "Search All GB", color = tokens.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        AccentPillButton(tokens = tokens, onClick = {
                            if (findQuery.isNotEmpty() && !readOnly) {
                                val count = text.split(findQuery).size - 1
                                updateText(text.replace(findQuery, replaceQuery))
                                onSaved("Replaced $count hit(s) in chunk")
                            }
                        }, modifier = Modifier.weight(1f)) {
                            Text("Replace Chunk", color = tokens.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    searchProgress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().height(2.dp), color = tokens.accent) }
                }
            }
        }

        // Quick Coding Snippet Bar
        AnimatedVisibility(visible = showSnippets) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).background(Color(0xFF0E1320)).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("  " to "Tab", "<div></div>" to "<div>", "class=\"\"" to "class", "{ }" to "{}", "( )" to "()", "\"\"" to "\"\"", "</>" to "</>", "=>" to "=>", "fun " to "fun", "const " to "const").forEach { (ins, lbl) ->
                    Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape).clickable { updateText(text + ins) }.padding(horizontal = 11.dp, vertical = 5.dp)) {
                        Text(lbl, color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Editor Surface (Editable for BOTH tiny AND 1 GB+ files!)
        if (loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = tokens.accent) }
        } else {
            val syntax = remember(ext) { SyntaxHighlightTransformation(ext) }
            Row(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll).padding(horizontal = 8.dp, vertical = 10.dp)) {
                Column(modifier = Modifier.width(40.dp).padding(end = 6.dp), horizontalAlignment = Alignment.End) {
                    for (i in 1..lineCount.coerceAtMost(2000)) {
                        Text("$i", color = Color.White.copy(alpha = 0.3f), fontFamily = FontFamily.Monospace, fontSize = fontSizeSp.sp, lineHeight = (fontSizeSp * 1.48f).sp)
                    }
                }
                Box(modifier = Modifier.weight(1f).let { if (!wordWrap) it.horizontalScroll(hScroll) else it }) {
                    BasicTextField(
                        value = text,
                        onValueChange = ::updateText,
                        readOnly = readOnly,
                        textStyle = TextStyle(color = Color(0xFFF1F5F9), fontFamily = FontFamily.Monospace, fontSize = fontSizeSp.sp, lineHeight = (fontSizeSp * 1.48f).sp),
                        cursorBrush = SolidColor(tokens.accent),
                        visualTransformation = syntax,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 520.dp)
                    )
                }
            }
        }

        // Bottom Solid Toolbar
        GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showFind = !showFind }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.FindReplace, "Find", tint = if (showFind) tokens.accent else tokens.textMain, modifier = Modifier.size(19.dp)) }
                    IconButton(onClick = { showSnippets = !showSnippets }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Code, "Snippets", tint = if (showSnippets) tokens.accent else tokens.textMain, modifier = Modifier.size(19.dp)) }
                    if (isLargeFile) IconButton(onClick = { jumpInput = "${pageIndex + 1}"; showJumpDlg = true }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.MyLocation, "Jump", tint = tokens.accent, modifier = Modifier.size(19.dp)) }
                    IconButton(onClick = { clipboardMgr.setText(AnnotatedString(text)); onSaved("Copied chunk") }, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.ContentCopy, "Copy", tint = tokens.textMain, modifier = Modifier.size(18.dp)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(10f) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Remove, "Smaller", tint = tokens.textMain, modifier = Modifier.size(18.dp)) }
                    Text("${fontSizeSp.toInt()}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(24f) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Add, "Larger", tint = tokens.textMain, modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = { wordWrap = !wordWrap }, modifier = Modifier.size(34.dp)) { Icon(Icons.AutoMirrored.Rounded.WrapText, "Wrap", tint = if (wordWrap) tokens.accent else tokens.textMuted, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }

    // Jump to Page / Offset Dialog
    if (showJumpDlg) {
        Dialog(onDismissRequest = { showJumpDlg = false }) {
            GlassCard(tokens = tokens, forceSolid = true, radius = 24.dp) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Jump in File (${FormatUtils.formatBytes(fileLen)})", color = tokens.textMain, fontWeight = FontWeight.Black, fontSize = 15.sp)
                    OutlinedTextField(
                        value = jumpInput, onValueChange = { jumpInput = it },
                        label = { Text("Page (1–$totalPages) or 0%–100%", fontSize = 11.sp) }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 25, 50, 75, 100).forEach { pct ->
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(tokens.glassSoft).clickable {
                                pageIndex = ((totalPages - 1) * pct / 100).coerceIn(0, totalPages - 1)
                                showJumpDlg = false
                            }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                Text("$pct%", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { showJumpDlg = false }, modifier = Modifier.weight(1f)) { Text("Cancel", color = tokens.textMuted) }
                        AccentPillButton(tokens = tokens, onClick = {
                            val raw = jumpInput.trim()
                            val target = if (raw.endsWith("%")) {
                                val pct = raw.removeSuffix("%").toIntOrNull() ?: 0
                                ((totalPages - 1) * pct / 100)
                            } else (raw.toIntOrNull() ?: 1) - 1
                            pageIndex = target.coerceIn(0, totalPages - 1)
                            showJumpDlg = false
                        }, modifier = Modifier.weight(1f)) { Text("Jump", color = tokens.onAccent, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}
