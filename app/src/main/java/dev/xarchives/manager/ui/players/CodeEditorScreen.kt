package dev.xarchives.manager.ui.players

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import dev.xarchives.manager.core.FormatUtils
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

private const val FULL_EDIT_LIMIT_BYTES = 150L * 1024L // <= 150 KB full edit
private const val CHUNK_SIZE_BYTES = 48 * 1024         // 48 KB safe chunk page for huge files!
private const val HIGHLIGHT_LIMIT_CHARS = 28_000       // keep 120 FPS smooth

private class SyntaxHighlightTransformation(val ext: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.length > HIGHLIGHT_LIMIT_CHARS) return TransformedText(text, OffsetMapping.Identity)
        val built = buildAnnotatedString {
            append(raw)
            Regex("(//[^\\n]*|#[^\\n]*)").findAll(raw).forEach { m ->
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
                "html", "htm", "xml" -> "</?[a-zA-Z0-9_-]+"
                else -> "\\b(package|import|class|object|fun|val|var|return|if|else|for|while|when|try|catch|def|const|let|function|public|private|true|false|null)\\b"
            }
            Regex(kw).findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFFFF7B9C), fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(built, OffsetMapping.Identity)
    }
}

private fun readChunkUtf8(file: File, pageIndex: Int): String {
    if (!file.exists() || !file.canRead()) return ""
    return runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val offset = pageIndex.toLong() * CHUNK_SIZE_BYTES
            if (offset >= raf.length()) return@use ""
            raf.seek(offset)
            val len = minOf(CHUNK_SIZE_BYTES.toLong(), raf.length() - offset).toInt()
            val buf = ByteArray(len)
            raf.readFully(buf)
            String(buf, Charsets.UTF_8)
        }
    }.getOrElse { "Error reading chunk: ${it.message}" }
}

private suspend fun findChunkContaining(file: File, query: String, startPage: Int, totalPages: Int): Int? =
    withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext null
        val needle = query.lowercase()
        for (p in startPage until totalPages) {
            val txt = readChunkUtf8(file, p).lowercase()
            if (txt.contains(needle)) return@withContext p
        }
        for (p in 0 until startPage.coerceAtMost(totalPages)) {
            val txt = readChunkUtf8(file, p).lowercase()
            if (txt.contains(needle)) return@withContext p
        }
        null
    }

@Composable
fun CodeEditorScreen(
    file: File,
    tokens: GlassTokens,
    onSaved: (String) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val fileLen = remember(file.absolutePath) { file.length() }
    val isLargeFile = fileLen > FULL_EDIT_LIMIT_BYTES
    val totalPages = remember(fileLen) {
        if (!isLargeFile) 1 else ((fileLen + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).toInt().coerceAtLeast(1)
    }
    var pageIndex by remember(file.absolutePath) { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    var savedText by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    var fontSizeSp by remember { mutableStateOf(13f) }
    var wordWrap by remember { mutableStateOf(true) }
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var editLargeChunk by remember { mutableStateOf(false) }
    val dirty = text != savedText

    LaunchedEffect(file.absolutePath, pageIndex) {
        loading = true
        val loaded = withContext(Dispatchers.IO) {
            if (isLargeFile) readChunkUtf8(file, pageIndex)
            else runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
        }
        text = loaded
        savedText = loaded
        undoStack.clear()
        redoStack.clear()
        loading = false
    }

    fun updateText(next: String) {
        if (next != text) {
            if (undoStack.size > 30) undoStack.removeAt(0)
            undoStack.add(text)
            redoStack.clear()
            text = next
        }
    }

    fun saveCurrent() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    if (!isLargeFile) {
                        file.writeText(text, Charsets.UTF_8)
                    } else {
                        // Safe chunk splice via temp file (never holds whole huge file in RAM!)
                        val startByte = pageIndex.toLong() * CHUNK_SIZE_BYTES
                        val oldEndByte = minOf(startByte + CHUNK_SIZE_BYTES, file.length())
                        val tmp = File(file.parentFile, ".${file.name}.xatmp")
                        RandomAccessFile(file, "r").use { raf ->
                            tmp.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                var rem = startByte
                                while (rem > 0) {
                                    val r = raf.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                                    if (r <= 0) break
                                    out.write(buf, 0, r)
                                    rem -= r
                                }
                                out.write(text.toByteArray(Charsets.UTF_8))
                                raf.seek(oldEndByte)
                                while (true) {
                                    val r = raf.read(buf)
                                    if (r <= 0) break
                                    out.write(buf, 0, r)
                                }
                            }
                        }
                        if (!tmp.renameTo(file)) {
                            tmp.copyTo(file, overwrite = true)
                            tmp.delete()
                        }
                    }
                }
            }
            res.onSuccess {
                savedText = text
                onSaved("Saved ${file.name}")
            }.onFailure { onSaved("Save failed: ${it.message}") }
        }
    }

    val lines = remember(text) { text.lines().ifEmpty { listOf("") } }
    val lineCount = lines.size
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF6070A10))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Header
        GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        file.name + (if (dirty) " •" else ""),
                        color = if (dirty) tokens.warn else tokens.textMain,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (isLargeFile) "${FormatUtils.formatBytes(fileLen)} • Safe Chunk ${pageIndex + 1}/$totalPages"
                        else "$lineCount lines • ${FormatUtils.formatBytes(fileLen)}",
                        color = if (isLargeFile) tokens.accent else tokens.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace
                    )
                }
                if (isLargeFile) {
                    IconButton(onClick = { editLargeChunk = !editLargeChunk }) {
                        Icon(if (editLargeChunk) Icons.Rounded.Visibility else Icons.Rounded.Edit, "Toggle Edit Chunk", tint = tokens.accent)
                    }
                } else {
                    IconButton(onClick = { if (undoStack.isNotEmpty()) { redoStack.add(text); text = undoStack.removeAt(undoStack.lastIndex) } }) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (undoStack.isNotEmpty()) tokens.textMain else tokens.textMuted)
                    }
                    IconButton(onClick = { if (redoStack.isNotEmpty()) { undoStack.add(text); text = redoStack.removeAt(redoStack.lastIndex) } }) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = if (redoStack.isNotEmpty()) tokens.textMain else tokens.textMuted)
                    }
                }
                if (!isLargeFile || editLargeChunk) {
                    IconButton(onClick = ::saveCurrent) {
                        Icon(Icons.Rounded.Save, "Save", tint = if (dirty) tokens.ok else tokens.accent)
                    }
                }
            }
        }

        // Large-file Paging Banner
        if (isLargeFile) {
            Row(
                modifier = Modifier.fillMaxWidth().background(tokens.accent.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Large File Safe Mode (No Crash)", color = tokens.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { pageIndex = 0 }, enabled = pageIndex > 0, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.FirstPage, "Start", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.ChevronLeft, "Prev", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    Text("${pageIndex + 1}/$totalPages", color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { if (pageIndex < totalPages - 1) pageIndex++ }, enabled = pageIndex < totalPages - 1, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.ChevronRight, "Next", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { pageIndex = totalPages - 1 }, enabled = pageIndex < totalPages - 1, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.LastPage, "End", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Find & Replace Bar
        AnimatedVisibility(visible = showFind) {
            GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = findQuery, onValueChange = { findQuery = it },
                        placeholder = { Text("Find", fontSize = 12.sp) }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                        modifier = Modifier.weight(1f)
                    )
                    if (!isLargeFile || editLargeChunk) {
                        OutlinedTextField(
                            value = replaceQuery, onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace", fontSize = 12.sp) }, singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = tokens.textMain, unfocusedTextColor = tokens.textMain, focusedBorderColor = tokens.accent),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { if (findQuery.isNotEmpty()) updateText(text.replace(findQuery, replaceQuery)) },
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent)
                        ) { Text("All", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    } else {
                        Button(
                            onClick = {
                                scope.launch {
                                    val found = findChunkContaining(file, findQuery, pageIndex + 1, totalPages)
                                    if (found != null) { pageIndex = found; onSaved("Match in chunk ${found + 1}") }
                                    else onSaved("No match found")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent)
                        ) { Text("Find Next", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        // Viewport: LazyColumn ultra-fast viewer for large files, editable BasicTextField otherwise!
        if (loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = tokens.accent)
            }
        } else if (isLargeFile && !editLargeChunk) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().let { if (!wordWrap) it.horizontalScroll(hScroll) else it }.padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                itemsIndexed(lines) { i, line ->
                    val hit = findQuery.isNotBlank() && line.contains(findQuery, ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth().background(if (hit) tokens.accent.copy(alpha = 0.22f) else Color.Transparent).padding(vertical = 1.dp)
                    ) {
                        Text(
                            "${i + 1}",
                            color = Color.White.copy(alpha = 0.32f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp,
                            modifier = Modifier.width(42.dp).padding(end = 8.dp)
                        )
                        Text(
                            line,
                            color = Color(0xFFF1F5F9),
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.42f).sp,
                            softWrap = wordWrap
                        )
                    }
                }
            }
        } else {
            val syntax = remember(file.extension) { SyntaxHighlightTransformation(file.extension.lowercase()) }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.width(38.dp).padding(end = 6.dp), horizontalAlignment = Alignment.End) {
                    for (i in 1..lineCount.coerceAtMost(2500)) {
                        Text(
                            "$i",
                            color = Color.White.copy(alpha = 0.32f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.48f).sp
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).let { if (!wordWrap) it.horizontalScroll(hScroll) else it }) {
                    BasicTextField(
                        value = text,
                        onValueChange = ::updateText,
                        textStyle = TextStyle(
                            color = Color(0xFFF1F5F9),
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.48f).sp
                        ),
                        cursorBrush = SolidColor(tokens.accent),
                        visualTransformation = syntax,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 500.dp)
                    )
                }
            }
        }

        // Bottom Toolbar
        GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showFind = !showFind }) {
                    Icon(Icons.Rounded.FindReplace, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isLargeFile && !editLargeChunk) "Search File" else "Find/Replace", color = tokens.textMain, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(10f) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Remove, "Smaller", tint = tokens.textMain) }
                    Text("${fontSizeSp.toInt()}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(24f) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Add, "Larger", tint = tokens.textMain) }
                    IconButton(onClick = { wordWrap = !wordWrap }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.WrapText, "Wrap", tint = if (wordWrap) tokens.accent else tokens.textMuted)
                    }
                }
            }
        }
    }
}
