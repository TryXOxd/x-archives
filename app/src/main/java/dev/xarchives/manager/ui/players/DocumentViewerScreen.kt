package dev.xarchives.manager.ui.players

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xarchives.manager.ui.GlassCard
import dev.xarchives.manager.ui.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

@Composable
fun DocumentViewerScreen(
    file: File,
    tokens: GlassTokens,
    onOpenInEditor: (File) -> Unit,
    onClose: () -> Unit
) {
    val ext = file.extension.lowercase()
    when (ext) {
        "pdf" -> PdfViewerBody(file, tokens, onClose)
        "html", "htm" -> HtmlViewerBody(file, tokens, onOpenInEditor, onClose)
        "csv" -> CsvViewerBody(file, tokens, onOpenInEditor, onClose)
        "docx", "odt" -> OfficeTextViewerBody(file, tokens, onClose)
        else -> MarkdownOrFormattedViewer(file, tokens, onOpenInEditor, onClose)
    }
}

@Composable
private fun HtmlViewerBody(file: File, tokens: GlassTokens, onEdit: (File) -> Unit, onClose: () -> Unit) {
    var progress by remember { mutableStateOf(0) }
    val sizeBytes = remember(file.absolutePath) { file.length() }
    val isHuge = sizeBytes > 4L * 1024L * 1024L
    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1320)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        DocTopBar(file.name, "HTML Viewer • ${dev.xarchives.manager.core.FormatUtils.formatBytes(sizeBytes)}", tokens, onEdit = { onEdit(file) }, onClose = onClose)
        if (isHuge) {
            Row(modifier = Modifier.fillMaxWidth().background(tokens.warn.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Large HTML (>4MB) — tap Edit for ultra-fast chunk view", color = tokens.warn, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { onEdit(file) }) { Text("Chunks", color = tokens.accent, fontWeight = FontWeight.Black, fontSize = 11.sp) }
            }
        }
        if (progress in 1..99) {
            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = tokens.accent)
        }
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                android.webkit.WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webChromeClient = object : android.webkit.WebChromeClient() {
                        override fun onProgressChanged(view: android.webkit.WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    loadUrl(android.net.Uri.fromFile(file).toString())
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

@Composable
private fun PdfViewerBody(file: File, tokens: GlassTokens, onClose: () -> Unit) {
    var pageIndex by remember { mutableStateOf(0) }
    var pageCount by remember { mutableStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var nightInvert by remember { mutableStateOf(false) }
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }

    val rendererHolder = remember(file.absolutePath) {
        runCatching {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = PdfRenderer(fd)
            pageCount = r.pageCount
            fd to r
        }.onFailure { errorMsg = it.message ?: "Cannot open PDF" }.getOrNull()
    }

    DisposableEffect(rendererHolder) {
        onDispose {
            runCatching { rendererHolder?.second?.close() }
            runCatching { rendererHolder?.first?.close() }
        }
    }

    LaunchedEffect(rendererHolder, pageIndex) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        pageBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val page = renderer.openPage(pageIndex.coerceIn(0, renderer.pageCount - 1))
                val w = (page.width * 2).coerceAtMost(1800)
                val h = (page.height * 2).coerceAtMost(2400)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(AColor.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                bmp
            }.getOrNull()
        }
        scale = 1f; offsetX = 0f; offsetY = 0f
    }

    val invertMatrix = remember {
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(if (nightInvert) Color(0xFF0A0C10) else Color(0xFF151922)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        // Top Glass Header
        GlassCard(tokens = tokens, popup = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(file.name, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("PDF Viewer • Pinch to zoom", color = tokens.textMuted, fontSize = 11.sp)
                }
                IconButton(onClick = { nightInvert = !nightInvert }) {
                    Icon(if (nightInvert) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, "Invert", tint = tokens.accent)
                }
            }
        }

        // Page Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 4f)
                        scale = next
                        if (next > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else { offsetX = 0f; offsetY = 0f }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = pageBitmap
            if (errorMsg != null) {
                Text("PDF Error: $errorMsg", color = tokens.danger, modifier = Modifier.padding(20.dp))
            } else if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    colorFilter = if (nightInvert) ColorFilter.colorMatrix(invertMatrix) else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .graphicsLayer {
                            scaleX = scale; scaleY = scale
                            translationX = offsetX; translationY = offsetY
                        }
                )
            } else {
                CircularProgressIndicator(color = tokens.accent)
            }
        }

        // Bottom Page Controls
        GlassCard(tokens = tokens, popup = true, radius = 22.dp, modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) {
                    Icon(Icons.Rounded.ChevronLeft, "Prev", tint = if (pageIndex > 0) tokens.textMain else tokens.textMuted)
                }
                Text("Page ${if (pageCount == 0) 0 else pageIndex + 1} / $pageCount", color = tokens.textMain, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                IconButton(onClick = { if (pageIndex < pageCount - 1) pageIndex++ }, enabled = pageIndex < pageCount - 1) {
                    Icon(Icons.Rounded.ChevronRight, "Next", tint = if (pageIndex < pageCount - 1) tokens.textMain else tokens.textMuted)
                }
            }
        }
    }
}

@Composable
private fun CsvViewerBody(file: File, tokens: GlassTokens, onEdit: (File) -> Unit, onClose: () -> Unit) {
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var truncated by remember { mutableStateOf(false) }
    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            runCatching {
                val out = mutableListOf<List<String>>()
                file.bufferedReader(Charsets.UTF_8).use { br ->
                    var line = br.readLine()
                    while (line != null && out.size < 300) {
                        out.add(line.split(",").take(24))
                        line = br.readLine()
                    }
                    truncated = line != null
                }
                rows = out
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize().background(Color(0xE8080B12)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        DocTopBar(file.name, "CSV Table (${rows.size}${if (truncated) "+" else ""} rows)", tokens, onEdit = { onEdit(file) }, onClose = onClose)
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(rows.size) { rIdx ->
                val cols = rows[rIdx]
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (rIdx == 0) tokens.accent.copy(alpha = 0.25f) else tokens.glassSoft).padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    cols.forEach { cell ->
                        Text(cell.trim(), color = if (rIdx == 0) tokens.accent else tokens.textMain, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.widthIn(min = 90.dp, max = 200.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun OfficeTextViewerBody(file: File, tokens: GlassTokens, onClose: () -> Unit) {
    var text by remember { mutableStateOf("Extracting document text…") }
    LaunchedEffect(file.absolutePath) {
        text = withContext(Dispatchers.IO) {
            runCatching {
                ZipFile(file).use { zf ->
                    val entryName = if (file.extension.lowercase() == "docx") "word/document.xml" else "content.xml"
                    val entry = zf.getEntry(entryName) ?: return@withContext "No readable document body found."
                    val maxBytes = 1_500_000
                    val buf = ByteArray(minOf(maxBytes, entry.size.coerceAtLeast(1L).toInt()))
                    val inp = zf.getInputStream(entry)
                    var readTotal = 0
                    while (readTotal < buf.size) {
                        val n = inp.read(buf, readTotal, buf.size - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    val xml = String(buf, 0, readTotal, Charsets.UTF_8)
                    val parsed = xml.replace(Regex("</w:p>|</text:p>"), "\n\n")
                        .replace(Regex("<[^>]+>"), "")
                        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                        .trim().ifEmpty { "(Empty document)" }
                    if (entry.size > maxBytes) "$parsed\n\n… (Truncated preview for memory safety)" else parsed
                }
            }.getOrElse { "Could not read document: ${it.message}" }
        }
    }
    Column(modifier = Modifier.fillMaxSize().background(Color(0xE8080B12)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        DocTopBar(file.name, "Document Reader", tokens, onEdit = null, onClose = onClose)
        val paras = remember(text) { text.split("\n") }
        androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(paras.size) { i ->
                Text(paras[i], color = tokens.textMain, fontSize = 14.sp, lineHeight = 22.sp)
            }
        }
    }
}

@Composable
private fun MarkdownOrFormattedViewer(file: File, tokens: GlassTokens, onEdit: (File) -> Unit, onClose: () -> Unit) {
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var truncated by remember { mutableStateOf(false) }
    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            runCatching {
                val out = mutableListOf<String>()
                var chars = 0
                file.bufferedReader(Charsets.UTF_8).use { br ->
                    var line = br.readLine()
                    while (line != null && out.size < 1200 && chars < 140_000) {
                        out.add(line)
                        chars += line.length
                        line = br.readLine()
                    }
                    truncated = line != null
                }
                lines = out
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize().background(Color(0xE8080B12)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        DocTopBar(file.name, if (truncated) "Preview (tap Edit for full chunks)" else "Document Viewer", tokens, onEdit = { onEdit(file) }, onClose = onClose)
        androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(lines.size) { i ->
                val line = lines[i]
                when {
                    line.startsWith("# ") -> Text(line.removePrefix("# "), color = tokens.accent, fontWeight = FontWeight.Black, fontSize = 20.sp)
                    line.startsWith("## ") -> Text(line.removePrefix("## "), color = tokens.textMain, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    line.startsWith("- ") -> Text("• " + line.removePrefix("- "), color = tokens.textMain, fontSize = 13.sp)
                    else -> Text(line, color = tokens.textMain.copy(alpha = 0.9f), fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun DocTopBar(title: String, sub: String, tokens: GlassTokens, onEdit: (() -> Unit)?, onClose: () -> Unit) {
    GlassCard(tokens = tokens, forceSolid = true, radius = 0.dp, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = tokens.textMain) }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = tokens.textMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, color = tokens.textMuted, fontSize = 11.sp)
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, "Edit", tint = tokens.accent) }
            }
        }
    }
}
