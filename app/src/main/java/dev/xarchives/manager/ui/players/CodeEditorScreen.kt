package dev.xarchives.manager.ui.players

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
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
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private class SyntaxHighlightTransformation(val ext: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val built = buildAnnotatedString {
            append(raw)
            // Comments
            Regex("(//[^\\n]*|#[^\\n]*)").findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFF7D8FA8)), m.range.first, m.range.last + 1)
            }
            // Strings
            Regex("\"[^\"\\n]*\"").findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFF22E58B)), m.range.first, m.range.last + 1)
            }
            // Numbers
            Regex("\\b\\d+(\\.\\d+)?\\b").findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFFFFC038)), m.range.first, m.range.last + 1)
            }
            // Keywords
            val kw = if (ext == "json") "\\b(true|false|null)\\b"
            else "\\b(package|import|class|object|fun|val|var|return|if|else|for|while|when|try|catch|def|const|let|function|public|private|true|false|null)\\b"
            Regex(kw).findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = Color(0xFFFF7B9C), fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(built, OffsetMapping.Identity)
    }
}

@Composable
fun CodeEditorScreen(
    file: File,
    tokens: GlassTokens,
    onSaved: (String) -> Unit,
    onClose: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    var savedText by remember { mutableStateOf("") }
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }
    var fontSizeSp by remember { mutableStateOf(13f) }
    var wordWrap by remember { mutableStateOf(true) }
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    val dirty = text != savedText

    LaunchedEffect(file.absolutePath) {
        val loaded = withContext(Dispatchers.IO) { runCatching { file.readText().take(180_000) }.getOrDefault("") }
        text = loaded
        savedText = loaded
    }

    fun updateText(next: String) {
        if (next != text) {
            if (undoStack.size > 40) undoStack.removeAt(0)
            undoStack.add(text)
            redoStack.clear()
            text = next
        }
    }

    val lineCount = remember(text) { text.lines().size.coerceAtLeast(1) }
    val wordCount = remember(text) { text.trim().split(Regex("\\s+")).count { it.isNotEmpty() } }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF0070A10))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Editor Header
        GlassCard(tokens = tokens, popup = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        file.name + (if (dirty) " •" else ""),
                        color = if (dirty) tokens.warn else Color.White,
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text("$lineCount lines • $wordCount words • ${text.length} chars", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                IconButton(onClick = { if (undoStack.isNotEmpty()) { redoStack.add(text); text = undoStack.removeAt(undoStack.lastIndex) } }) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (undoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f))
                }
                IconButton(onClick = { if (redoStack.isNotEmpty()) { undoStack.add(text); text = redoStack.removeAt(redoStack.lastIndex) } }) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = if (redoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f))
                }
                IconButton(onClick = {
                    runCatching { file.writeText(text) }.onSuccess {
                        savedText = text
                        onSaved("Saved ${file.name}")
                    }.onFailure { onSaved("Save failed: ${it.message}") }
                }) {
                    Icon(Icons.Rounded.Save, "Save", tint = if (dirty) tokens.ok else tokens.accent)
                }
            }
        }

        // Find & Replace bar
        AnimatedVisibility(visible = showFind) {
            GlassCard(tokens = tokens, popup = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = findQuery, onValueChange = { findQuery = it },
                        placeholder = { Text("Find", fontSize = 12.sp) }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = tokens.accent),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceQuery, onValueChange = { replaceQuery = it },
                        placeholder = { Text("Replace", fontSize = 12.sp) }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = tokens.accent),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { if (findQuery.isNotEmpty()) updateText(text.replace(findQuery, replaceQuery)) },
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent)
                    ) { Text("All", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }

        // Line Number Gutter + Syntax Highlighted Editor
        val syntax = remember(file.extension) { SyntaxHighlightTransformation(file.extension.lowercase()) }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(vScroll)
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.width(38.dp).padding(end = 6.dp), horizontalAlignment = Alignment.End) {
                for (i in 1..lineCount) {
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

        // Bottom Toolbar
        GlassCard(tokens = tokens, popup = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showFind = !showFind }) {
                    Icon(Icons.Rounded.FindReplace, null, tint = tokens.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Find/Replace", color = Color.White, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(10f) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Remove, "Smaller", tint = Color.White) }
                    Text("${fontSizeSp.toInt()}", color = tokens.accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { fontSizeSp = (fontSizeSp + 1f).coerceAtMost(24f) }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Add, "Larger", tint = Color.White) }
                    IconButton(onClick = { wordWrap = !wordWrap }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.WrapText, "Wrap", tint = if (wordWrap) tokens.accent else Color.White.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}
