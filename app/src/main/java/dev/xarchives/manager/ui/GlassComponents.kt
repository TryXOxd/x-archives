package dev.xarchives.manager.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.xarchives.manager.R
import dev.xarchives.manager.data.AppSettings
import dev.xarchives.manager.data.AppThemeMode
import dev.xarchives.manager.data.FontChoice
import dev.xarchives.manager.data.GlassEffect
import dev.xarchives.manager.data.GlassStyle
import dev.xarchives.manager.data.NamePillStyle
import dev.xarchives.manager.data.PlasticFinish
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class GlassTokens(
    val isLight: Boolean,
    val accent: Color,
    val onAccent: Color,
    val glassBg: Color,
    val glassPopup: Color,
    val solidBg: Color,
    val glassSoft: Color,
    val glassStyle: GlassStyle,
    val plasticFinish: PlasticFinish,
    val glassEffect: GlassEffect,
    val glassTint: Color?,
    val glassAlpha: Float,
    val borderGlowAlpha: Float,
    val frostGrain: Boolean,
    val edgeFlares: Boolean,
    val innerShadow: Boolean,
    val shimmerSweep: Boolean,
    val pressBounce: Boolean,
    val animIntensity: Int,
    val border: Color,
    val borderSoft: Color,
    val nameBg: Color,
    val nameBorder: Color,
    val nameRadius: Dp,
    val textMain: Color,
    val textMuted: Color,
    val radius: Dp,
    val radiusSm: Dp,
    val fontFamily: FontFamily,
    val fontScale: Float,
    val cardShadow: Dp,
    val ok: Color = Color(0xFF16C97E),
    val warn: Color = Color(0xFFF5A623),
    val danger: Color = Color(0xFFEF476F)
)

/** Real cached per-screen blurred wallpaper bitmaps for true iPhone Clear / Frosted / Blur glass! */
data class WallpaperOptics(
    val sharp: ImageBitmap?,
    val frosted: ImageBitmap?,
    val deepBlur: ImageBitmap?,
    val rootPos: () -> Offset,
    val rootSize: () -> IntSize
)

val LocalWallpaperOptics = staticCompositionLocalOf<WallpaperOptics?> { null }

fun buildGlassTokens(s: AppSettings): GlassTokens {
    val light = s.themeMode == AppThemeMode.LIGHT
    val isPlastic = s.glassStyle == GlassStyle.PLASTIC
    val isSolid = s.glassStyle == GlassStyle.SOLID
    val plastic = s.plasticFinish

    val accent = Color(s.accentHex)
    val lum = 0.299f * accent.red + 0.587f * accent.green + 0.114f * accent.blue
    val onAccent = if (lum > 0.62f) Color(0xFF0A141C) else Color.White

    val hasCustomTint = (s.glassTintHex and 0x00FFFFFFL) != 0L && (s.glassTintHex ushr 24) != 0L
    val customTint = if (hasCustomTint) Color(s.glassTintHex) else null

    val textDark = when {
        isPlastic -> plastic.isLight
        else -> light
    }

    val chosenSolid = Color(s.solidColorHex)
    val chosenLum = 0.299f * chosenSolid.red + 0.587f * chosenSolid.green + 0.114f * chosenSolid.blue
    val solidBg = when {
        isPlastic -> Color(plastic.baseHex)
        textDark && chosenLum < 0.50f -> Color(0xFFF7F8FA)
        !textDark && chosenLum > 0.65f -> Color(0xFF121620)
        else -> chosenSolid.copy(alpha = 0.99f)
    }

    // Pure luminous glass base colors (ZERO black gradients!)
    val glassVeilBase = when {
        customTint != null -> customTint
        s.glassEffect == GlassEffect.TINTED_AIR -> accent
        else -> Color.White
    }
    val glassBaseAlpha = when {
        isSolid -> 0.99f
        isPlastic -> 1.0f
        s.glassEffect == GlassEffect.CLEAR_IOS -> (s.glassAlpha * 0.26f).coerceIn(0.03f, 0.14f)
        s.glassEffect == GlassEffect.FROSTED_CONCEPT -> (s.glassAlpha * 0.80f).coerceIn(0.10f, 0.34f)
        s.glassEffect == GlassEffect.BLUR_ONEUI -> (s.glassAlpha * 0.96f).coerceIn(0.14f, 0.42f)
        else -> (s.glassAlpha * 0.92f).coerceIn(0.14f, 0.36f)
    }

    val glassBg = when {
        isSolid -> solidBg
        isPlastic -> Color(plastic.baseHex)
        else -> glassVeilBase.copy(alpha = glassBaseAlpha)
    }
    val glassPopup = when {
        isSolid -> solidBg
        isPlastic -> Color(plastic.baseHex)
        s.glassEffect == GlassEffect.CLEAR_IOS -> glassVeilBase.copy(alpha = (glassBaseAlpha + 0.06f).coerceAtMost(0.22f))
        else -> glassVeilBase.copy(alpha = (glassBaseAlpha + 0.10f).coerceAtMost(0.46f))
    }
    val glassSoft = when {
        isPlastic -> Color(plastic.sheetHex)
        textDark -> Color(0xFF121826).copy(alpha = 0.065f)
        else -> Color.White.copy(alpha = 0.11f)
    }

    val border = when {
        isPlastic -> Color(plastic.shadowHex).copy(alpha = if (plastic.isLight) 0.55f else 0.72f)
        isSolid -> if (textDark) Color(0xFF0F172A).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.14f)
        s.glassEffect == GlassEffect.BLUR_ONEUI -> Color.White.copy(alpha = (s.borderGlowAlpha * 0.65f).coerceIn(0.14f, 0.34f))
        else -> Color.White.copy(alpha = (s.borderGlowAlpha + 0.32f).coerceIn(0.36f, 0.92f))
    }
    val borderSoft = when {
        isPlastic -> Color(plastic.shadowHex).copy(alpha = if (plastic.isLight) 0.38f else 0.55f)
        textDark -> Color(0xFF0F172A).copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = (s.borderGlowAlpha * 0.60f).coerceIn(0.10f, 0.42f))
    }

    val (nameBg, nameBorder) = when (s.nameStyle) {
        NamePillStyle.PILL -> when {
            isPlastic -> Color(plastic.sheetHex) to Color(plastic.highlightHex).copy(alpha = 0.85f)
            textDark -> Color.White.copy(alpha = (s.namePillAlpha + 0.44f).coerceIn(0.34f, 0.88f)) to Color.White.copy(alpha = 0.85f)
            else -> Color.White.copy(alpha = s.namePillAlpha.coerceIn(0.10f, 0.36f)) to Color.White.copy(alpha = (s.namePillAlpha + 0.16f).coerceIn(0.20f, 0.55f))
        }
        NamePillStyle.TINTED -> accent.copy(alpha = s.namePillAlpha.coerceIn(0.10f, 0.38f)) to accent.copy(alpha = 0.45f)
        NamePillStyle.BORDERED -> Color.Transparent to border
        NamePillStyle.MINIMAL -> Color.Transparent to Color.Transparent
    }

    val fam = when (s.fontChoice) {
        FontChoice.SANS -> FontFamily.SansSerif
        FontChoice.MONO -> FontFamily.Monospace
        FontChoice.SERIF -> FontFamily.Serif
    }

    val textMain = when {
        isPlastic && plastic.isLight -> Color(0xFF1A1E24)
        isPlastic -> Color(0xFFF3F5F8)
        textDark -> Color(0xFF0E1525)
        else -> Color(0xFFFFFFFF)
    }
    val textMuted = when {
        isPlastic && plastic.isLight -> Color(0xFF565E6B)
        isPlastic -> Color(0xFFB4BDCB)
        textDark -> Color(0xFF0E1525).copy(alpha = 0.68f)
        else -> Color(0xFFF2F6FC).copy(alpha = 0.78f)
    }

    return GlassTokens(
        isLight = textDark,
        accent = accent,
        onAccent = onAccent,
        glassBg = glassBg,
        glassPopup = glassPopup,
        solidBg = solidBg,
        glassSoft = glassSoft,
        glassStyle = s.glassStyle,
        plasticFinish = plastic,
        glassEffect = s.glassEffect,
        glassTint = customTint,
        glassAlpha = s.glassAlpha,
        borderGlowAlpha = s.borderGlowAlpha,
        frostGrain = s.frostGrain,
        edgeFlares = s.edgeFlares,
        innerShadow = s.innerShadow,
        shimmerSweep = s.shimmerSweep,
        pressBounce = s.pressBounce,
        animIntensity = s.animIntensity,
        border = border,
        borderSoft = borderSoft,
        nameBg = nameBg,
        nameBorder = nameBorder,
        nameRadius = s.namePillRadiusDp.dp,
        textMain = textMain,
        textMuted = textMuted,
        radius = s.cornerRadiusDp.dp,
        radiusSm = (s.cornerRadiusDp - 7f).coerceAtLeast(10f).dp,
        fontFamily = fam,
        fontScale = s.fontScale.coerceIn(0.85f, 1.25f),
        cardShadow = if (s.cardShadow) 10.dp else 0.dp
    )
}

/** Tactile spring press-bounce modifier for buttons, rows & cards. */
fun Modifier.liquidPress(enabled: Boolean = true, scaleDown: Float = 0.96f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 520f),
        label = "liquidPressScale"
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .then(
            if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                    }
                }
            }
        )
}

/**
 * Provides real screen-aligned wallpaper optics (Sharp, Frosted, Deep Blur) to every GlassCard & xSurface
 * inside this root window (MainScreen, TrashWindow, StorageDetailWindow, CustomizationStudioWindow).
 */
@Composable
fun ProvideWallpaperOptics(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var sharpBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var frostBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var deepBmp by remember { mutableStateOf<ImageBitmap?>(null) }

    val needOptics = settings.glassStyle == GlassStyle.GLASS
    val aspectKey = if (rootSize.width > 0 && rootSize.height > 0) {
        ((rootSize.width.toFloat() / rootSize.height.toFloat()) * 100f).roundToInt()
    } else 46

    LaunchedEffect(settings.wallpaperId, settings.customWallpaperPath, needOptics, aspectKey) {
        if (!needOptics) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val targetW = 720
                val ratio = if (rootSize.width > 0 && rootSize.height > 0) {
                    (rootSize.height.toFloat() / rootSize.width.toFloat()).coerceIn(0.6f, 2.6f)
                } else 2.15f
                val targetH = (targetW * ratio).roundToInt().coerceIn(480, 1800)
                val sharp = renderWallpaperBitmap(context, settings, targetW, targetH)
                val fW = (targetW / 5).coerceAtLeast(100)
                val fH = (targetH / 5).coerceAtLeast(180)
                val frostedRaw = Bitmap.createScaledBitmap(sharp, fW, fH, true)
                val frosted = fastBoxBlur(frostedRaw, radius = 6, passes = 3)
                if (frostedRaw !== frosted) frostedRaw.recycle()

                val dW = (targetW / 8).coerceAtLeast(64)
                val dH = (targetH / 8).coerceAtLeast(120)
                val deepRaw = Bitmap.createScaledBitmap(sharp, dW, dH, true)
                val deep = fastBoxBlur(deepRaw, radius = 8, passes = 4)
                if (deepRaw !== deep) deepRaw.recycle()

                Triple(sharp.asImageBitmap(), frosted.asImageBitmap(), deep.asImageBitmap())
            }.getOrNull()
        }
        if (result != null) {
            sharpBmp = result.first
            frostBmp = result.second
            deepBmp = result.third
        }
    }

    val optics = remember(sharpBmp, frostBmp, deepBmp) {
        WallpaperOptics(
            sharp = sharpBmp,
            frosted = frostBmp,
            deepBlur = deepBmp,
            rootPos = { rootPos },
            rootSize = { rootSize }
        )
    }

    CompositionLocalProvider(LocalWallpaperOptics provides optics) {
        Box(
            modifier = modifier.onGloballyPositioned { coords ->
                rootPos = coords.positionInWindow()
                rootSize = coords.size
            }
        ) {
            content()
        }
    }
}

/** Loads a clean preview bitmap of the user's wallpaper for Customization Studio live cards. */
@Composable
fun rememberWallpaperPreviewOptics(settings: AppSettings): Triple<ImageBitmap?, ImageBitmap?, ImageBitmap?> {
    val context = LocalContext.current
    var trio by remember { mutableStateOf<Triple<ImageBitmap?, ImageBitmap?, ImageBitmap?>>(Triple(null, null, null)) }
    LaunchedEffect(settings.wallpaperId, settings.customWallpaperPath) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val sharp = renderWallpaperBitmap(context, settings, 420, 260)
                val fRaw = Bitmap.createScaledBitmap(sharp, 120, 74, true)
                val frosted = fastBoxBlur(fRaw, radius = 5, passes = 3)
                if (fRaw !== frosted) fRaw.recycle()
                val dRaw = Bitmap.createScaledBitmap(sharp, 80, 50, true)
                val deep = fastBoxBlur(dRaw, radius = 7, passes = 4)
                if (dRaw !== deep) dRaw.recycle()
                Triple(sharp.asImageBitmap() as ImageBitmap?, frosted.asImageBitmap() as ImageBitmap?, deep.asImageBitmap() as ImageBitmap?)
            }.getOrNull()
        }
        if (loaded != null) trio = loaded
    }
    return trio
}

/**
 * Draws a real screen-aligned optical slice of the cached wallpaper bitmap behind a card.
 * - `CLEAR_IOS`: sharp crop with subtle center-zoom magnification (1.045x) + outer edge refraction ring (1.14x)!
 * - `FROSTED_CONCEPT`: silky milky 3-pass blurred slice (like Reference 1 top pill)!
 * - `BLUR_ONEUI`: creamy deep 4-pass blurred slice (like Reference 1 bottom-right pill)!
 * - `TINTED_AIR`: silky frosted slice with subtle translucent color tint!
 */
private fun DrawScope.drawAlignedOpticsSlice(
    bmp: ImageBitmap,
    localX: Float,
    localY: Float,
    rootW: Float,
    rootH: Float,
    radiusPx: Float,
    zoom: Float = 1f,
    edgeRefraction: Boolean = false
) {
    if (rootW <= 1f || rootH <= 1f || size.width <= 1f || size.height <= 1f) return
    val bw = bmp.width.toFloat()
    val bh = bmp.height.toFloat()
    val scaleX = bw / rootW
    val scaleY = bh / rootH

    fun drawCropped(z: Float) {
        val rawW = size.width * scaleX
        val rawH = size.height * scaleY
        val cx = (localX + size.width * 0.5f) * scaleX
        val cy = (localY + size.height * 0.5f) * scaleY
        val sw = (rawW / z).coerceAtLeast(1f)
        val sh = (rawH / z).coerceAtLeast(1f)
        val sx = (cx - sw * 0.5f).coerceIn(0f, (bw - sw).coerceAtLeast(0f))
        val sy = (cy - sh * 0.5f).coerceIn(0f, (bh - sh).coerceAtLeast(0f))
        drawImage(
            image = bmp,
            srcOffset = IntOffset(sx.roundToInt(), sy.roundToInt()),
            srcSize = IntSize(sw.roundToInt().coerceAtLeast(1), sh.roundToInt().coerceAtLeast(1)),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.High
        )
    }

    val outerPath = Path().apply {
        addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radiusPx, radiusPx)))
    }
    clipPath(outerPath) {
        drawCropped(zoom)
        if (edgeRefraction && size.width > 36f && size.height > 28f) {
            val inset = (minOf(size.width, size.height) * 0.11f).coerceIn(6f, 18f)
            val innerR = (radiusPx - inset * 0.7f).coerceAtLeast(4f)
            val innerPath = Path().apply {
                addRoundRect(RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius(innerR, innerR)))
            }
            // Genuine edge-lens bending meniscus ring — ZERO fake waves or bubbles!
            clipPath(innerPath, clipOp = ClipOp.Difference) {
                drawCropped(zoom * 1.13f)
                drawRect(Color.White.copy(alpha = 0.10f))
            }
        }
    }
}

/**
 * Pure zero-black surface underlay renderer.
 * - `GLASS`: real optical wallpaper slice + ultra-clean luminous haze (ZERO black gradients!)
 * - `PLASTIC`: uniform seamless molded matte polymer (ZERO lines, ZERO seams, ZERO gradients!)
 * - `SOLID`: clean flat matte panel
 */
private fun DrawScope.drawSurfaceUnderlay(
    tokens: GlassTokens,
    radiusPx: Float,
    forceSolid: Boolean,
    inset: Boolean,
    selected: Boolean,
    optics: WallpaperOptics?,
    cardWindowPos: Offset,
    shimmerPhase: Float
) {
    if (forceSolid) return
    val w = size.width
    val h = size.height
    val cr = CornerRadius(radiusPx, radiusPx)

    // 1. SEAMLESS MOLDED MATTE PLASTIC (exact Reference 2!)
    if (tokens.glassStyle == GlassStyle.PLASTIC) {
        val pf = tokens.plasticFinish
        val fill = when {
            selected -> tokens.accent.copy(alpha = if (pf.isLight) 0.22f else 0.30f)
            inset -> Color(pf.sheetHex)
            else -> Color(pf.baseHex)
        }
        if (selected) {
            drawRoundRect(Color(pf.baseHex), cornerRadius = cr)
        }
        drawRoundRect(fill, cornerRadius = cr)
        return
    }

    if (tokens.glassStyle == GlassStyle.SOLID) {
        drawRoundRect(if (selected) tokens.accent.copy(alpha = 0.20f) else tokens.solidBg, cornerRadius = cr)
        return
    }

    // 2. PURE IPHONE OPTICAL GLASS (exact Reference 1 — ZERO black gradients!)
    val eff = tokens.glassEffect
    val rPos = optics?.rootPos?.invoke() ?: Offset.Zero
    val rSize = optics?.rootSize?.invoke() ?: IntSize.Zero
    val localX = cardWindowPos.x - rPos.x
    val localY = cardWindowPos.y - rPos.y

    val sliceBmp = when (eff) {
        GlassEffect.CLEAR_IOS -> optics?.sharp
        GlassEffect.BLUR_ONEUI -> optics?.deepBlur
        GlassEffect.FROSTED_CONCEPT, GlassEffect.TINTED_AIR -> optics?.frosted
    }

    if (sliceBmp != null && rSize.width > 0 && rSize.height > 0) {
        drawAlignedOpticsSlice(
            bmp = sliceBmp,
            localX = localX,
            localY = localY,
            rootW = rSize.width.toFloat(),
            rootH = rSize.height.toFloat(),
            radiusPx = radiusPx,
            zoom = if (eff == GlassEffect.CLEAR_IOS) 1.045f else 1.0f,
            edgeRefraction = eff == GlassEffect.CLEAR_IOS && !inset
        )
    }

    // Ultra-clean luminous veil (pure white or user tint — NEVER black!)
    val veilColor = when {
        selected -> tokens.accent
        tokens.glassTint != null -> tokens.glassTint
        eff == GlassEffect.TINTED_AIR -> tokens.accent
        else -> Color.White
    }
    val veilAlpha = when {
        selected -> if (eff == GlassEffect.CLEAR_IOS) 0.22f else 0.28f
        inset -> when (eff) {
            GlassEffect.CLEAR_IOS -> 0.08f
            GlassEffect.BLUR_ONEUI -> 0.16f
            else -> 0.14f
        }
        eff == GlassEffect.CLEAR_IOS -> (tokens.glassAlpha * 0.22f).coerceIn(0.02f, 0.11f)
        eff == GlassEffect.FROSTED_CONCEPT -> (tokens.glassAlpha * 0.70f).coerceIn(0.10f, 0.30f)
        eff == GlassEffect.BLUR_ONEUI -> (tokens.glassAlpha * 0.85f).coerceIn(0.13f, 0.36f)
        else -> (tokens.glassAlpha * 0.90f).coerceIn(0.14f, 0.34f)
    }
    drawRoundRect(veilColor.copy(alpha = veilAlpha), cornerRadius = cr)

    // Subtle light sheen for Frosted / Clear (pure white fade to transparent — zero black!)
    if (!inset && (eff == GlassEffect.FROSTED_CONCEPT || eff == GlassEffect.TINTED_AIR)) {
        drawRoundRect(
            brush = Brush.linearGradient(
                0.0f to Color.White.copy(alpha = 0.14f),
                0.45f to Color.White.copy(alpha = 0.02f),
                1.0f to Color.White.copy(alpha = 0.07f),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            cornerRadius = cr
        )
    }

    // Optional delicate etched micro-grain only when user enables it
    if (tokens.frostGrain && !inset) {
        val step = 10f
        var x = 4f
        while (x < w) {
            var y = 4f
            while (y < h) {
                val hash = (((x.toInt() * 73856093) xor (y.toInt() * 19349663)) and 255) / 255f
                if (hash > 0.56f) drawRect(Color.White.copy(alpha = 0.045f), Offset(x, y), Size(1.6f, 1.6f))
                y += step
            }
            x += step
        }
    }

    if (shimmerPhase > 0f) {
        val sx = -w * 0.4f + shimmerPhase * (w * 1.8f)
        drawRect(
            brush = Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.11f), Color.Transparent),
                start = Offset(sx, 0f),
                end = Offset(sx + w * 0.32f, h * 0.65f)
            )
        )
    }
}

/**
 * Draws crisp delicate specular hairline rims (Glass) or soft molded chamfers / recessed wells (Plastic).
 * ZERO black gradients!
 */
private fun DrawScope.drawSurfaceRimOverlay(
    tokens: GlassTokens,
    radiusPx: Float,
    forceSolid: Boolean,
    inset: Boolean,
    selected: Boolean
) {
    if (forceSolid) return
    val w = size.width
    val h = size.height
    val cr = CornerRadius(radiusPx, radiusPx)

    // 1. MOLDED MATTE PLASTIC RIM / RECESSED INSET BEVEL (exact Reference 2!)
    if (tokens.glassStyle == GlassStyle.PLASTIC) {
        val pf = tokens.plasticFinish
        val hi = Color(pf.highlightHex)
        val sh = Color(pf.shadowHex)
        if (inset) {
            // Soft pressed-in tray well: subtle cool top-left inner shadow + bright bottom-right lip!
            drawRoundRect(
                brush = Brush.linearGradient(
                    0.0f to sh.copy(alpha = if (pf.isLight) 0.68f else 0.85f),
                    0.45f to Color.Transparent,
                    0.70f to Color.Transparent,
                    1.0f to hi.copy(alpha = if (pf.isLight) 0.96f else 0.52f),
                    start = Offset.Zero,
                    end = Offset(w, h)
                ),
                topLeft = Offset(1.5f, 1.5f),
                size = Size((w - 3f).coerceAtLeast(1f), (h - 3f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((radiusPx - 1.5f).coerceAtLeast(2f)),
                style = Stroke(width = 3.2f)
            )
            drawRoundRect(
                color = sh.copy(alpha = 0.25f),
                cornerRadius = cr,
                style = Stroke(width = 1.0f)
            )
        } else if (selected) {
            drawRoundRect(
                color = tokens.accent.copy(alpha = 0.85f),
                cornerRadius = cr,
                style = Stroke(width = 2.0f)
            )
        } else {
            // Smooth raised matte shell bevel — delicate white top-left catch + soft cool bottom-right edge
            drawRoundRect(
                brush = Brush.linearGradient(
                    0.0f to hi.copy(alpha = if (pf.isLight) 0.98f else 0.60f),
                    0.48f to Color.Transparent,
                    1.0f to sh.copy(alpha = if (pf.isLight) 0.55f else 0.82f),
                    start = Offset.Zero,
                    end = Offset(w, h)
                ),
                cornerRadius = cr,
                style = Stroke(width = 2.0f)
            )
        }
        return
    }

    if (tokens.glassStyle == GlassStyle.SOLID) {
        drawRoundRect(
            color = if (selected) tokens.accent else tokens.borderSoft,
            cornerRadius = cr,
            style = Stroke(width = if (selected) 1.8f else 1.1f)
        )
        return
    }

    // 2. PURE IPHONE GLASS DIAGONAL CORNER SPECULAR RIM (exact Reference 1!)
    val eff = tokens.glassEffect
    val rimBoost = (tokens.borderGlowAlpha + 0.34f).coerceIn(0.32f, 0.96f)
    val rimBrush = when {
        selected -> Brush.linearGradient(
            0.0f to Color.White.copy(alpha = 0.90f),
            0.5f to tokens.accent.copy(alpha = 0.68f),
            1.0f to Color.White.copy(alpha = 0.72f),
            start = Offset.Zero, end = Offset(w, h)
        )
        eff == GlassEffect.BLUR_ONEUI -> Brush.linearGradient(
            0.0f to Color.White.copy(alpha = 0.24f),
            0.5f to Color.White.copy(alpha = 0.05f),
            1.0f to Color.White.copy(alpha = 0.16f),
            start = Offset.Zero, end = Offset(w, h)
        )
        eff == GlassEffect.CLEAR_IOS -> Brush.linearGradient(
            0.0f to Color.White.copy(alpha = rimBoost.coerceAtLeast(0.76f)),
            0.22f to Color.White.copy(alpha = 0.22f),
            0.50f to Color.White.copy(alpha = 0.06f),
            0.78f to Color.White.copy(alpha = 0.24f),
            1.0f to Color.White.copy(alpha = (rimBoost * 0.88f).coerceAtLeast(0.62f)),
            start = Offset.Zero, end = Offset(w, h)
        )
        else -> Brush.linearGradient(
            0.0f to Color.White.copy(alpha = (rimBoost * 0.92f).coerceAtLeast(0.56f)),
            0.26f to Color.White.copy(alpha = 0.18f),
            0.50f to Color.White.copy(alpha = 0.04f),
            0.74f to Color.White.copy(alpha = 0.18f),
            1.0f to Color.White.copy(alpha = (rimBoost * 0.72f).coerceAtLeast(0.42f)),
            start = Offset.Zero, end = Offset(w, h)
        )
    }

    val strokeW = when {
        selected -> 2.2f
        eff == GlassEffect.BLUR_ONEUI -> 0.9f
        eff == GlassEffect.CLEAR_IOS -> 2.0f
        else -> 1.5f
    }
    drawRoundRect(brush = rimBrush, cornerRadius = cr, style = Stroke(width = strokeW))

    // Delicate inner white sheen edge only for Clear iOS & raised cards
    if (eff == GlassEffect.CLEAR_IOS && !inset && tokens.edgeFlares) {
        val fTop = Offset(w * 0.16f, 0f)
        val fr = (minOf(w, h) * 0.26f).coerceIn(10f, 34f)
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Transparent), fTop, fr),
            fr, fTop
        )
    }

    if (tokens.innerShadow && !inset) {
        drawRoundRect(
            brush = Brush.linearGradient(
                0.0f to Color.White.copy(alpha = 0.18f),
                0.5f to Color.Transparent,
                1.0f to Color.White.copy(alpha = 0.08f)
            ),
            topLeft = Offset(2f, 2f),
            size = Size((w - 4f).coerceAtLeast(1f), (h - 4f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((radiusPx - 2f).coerceAtLeast(2f)),
            style = Stroke(width = 3.2f)
        )
    }
}

/**
 * Universal A-to-Z Surface Modifier!
 * Apply to ANY pill, chip, tab, top-bar cluster, search field, or row card so changing Glass / Plastic / Solid
 * transforms literally every surface across the entire app simultaneously!
 */
fun Modifier.xSurface(
    tokens: GlassTokens,
    radius: Dp = tokens.radiusSm,
    inset: Boolean = false,
    selected: Boolean = false,
    popup: Boolean = false,
    forceSolid: Boolean = false
): Modifier = composed {
    val optics = LocalWallpaperOptics.current
    var winPos by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(radius)
    val shadowElev = when {
        inset || tokens.cardShadow <= 0.dp -> 0.dp
        forceSolid || popup -> tokens.cardShadow
        tokens.glassStyle == GlassStyle.PLASTIC -> (tokens.cardShadow * 0.65f)
        else -> 0.dp
    }
    val shColor = when {
        tokens.glassStyle == GlassStyle.PLASTIC -> Color(tokens.plasticFinish.shadowHex)
        tokens.isLight -> Color(0xFF9AA5B8)
        else -> Color(0xFF0A0F1A)
    }
    this
        .onGloballyPositioned { coords ->
            winPos = coords.positionInWindow()
        }
        .then(
            if (shadowElev > 0.dp) Modifier.shadow(shadowElev, shape, ambientColor = shColor, spotColor = shColor)
            else Modifier
        )
        .clip(shape)
        .then(if (forceSolid) Modifier.background(tokens.solidBg) else Modifier)
        .drawWithContent {
            val rpx = radius.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
            drawSurfaceUnderlay(tokens, rpx, forceSolid, inset, selected, optics, winPos, 0f)
            drawContent()
            drawSurfaceRimOverlay(tokens, rpx, forceSolid, inset, selected)
        }
        .then(
            if (forceSolid) Modifier.border(
                1.dp,
                if (tokens.isLight) Color(0xFF0F172A).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.14f),
                shape
            ) else Modifier
        )
}

/** Public mini-swatch renderer used by the Slide-by-Slide Customization Studio! */
@Composable
fun SurfacePreviewCanvas(
    style: GlassStyle,
    effect: GlassEffect,
    plastic: PlasticFinish,
    accent: Color,
    isLight: Boolean,
    sharpBackdrop: ImageBitmap? = null,
    frostedBackdrop: ImageBitmap? = null,
    deepBlurBackdrop: ImageBitmap? = null,
    radius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val previewTokens = remember(style, effect, plastic, accent, isLight) {
        buildGlassTokens(
            AppSettings(
                themeMode = if (isLight) AppThemeMode.LIGHT else AppThemeMode.DARK,
                accentHex = ((accent.alpha * 255).toInt().toLong() shl 24) or
                    ((accent.red * 255).toInt().toLong() shl 16) or
                    ((accent.green * 255).toInt().toLong() shl 8) or
                    (accent.blue * 255).toInt().toLong(),
                glassStyle = style,
                plasticFinish = plastic,
                glassEffect = effect,
                glassAlpha = 0.22f,
                borderGlowAlpha = 0.36f,
                edgeFlares = true
            )
        )
    }
    Canvas(modifier = modifier.clip(RoundedCornerShape(radius))) {
        val rpx = radius.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
        val bmp = when {
            style != GlassStyle.GLASS -> null
            effect == GlassEffect.CLEAR_IOS -> sharpBackdrop
            effect == GlassEffect.BLUR_ONEUI -> deepBlurBackdrop
            else -> frostedBackdrop
        }
        if (bmp != null) {
            val z = if (effect == GlassEffect.CLEAR_IOS) 1.06f else 1.0f
            val bw = bmp.width.toFloat()
            val bh = bmp.height.toFloat()
            val sw = bw / z
            val sh = bh / z
            val sx = (bw - sw) * 0.5f
            val sy = (bh - sh) * 0.5f
            drawImage(
                image = bmp,
                srcOffset = IntOffset(sx.roundToInt(), sy.roundToInt()),
                srcSize = IntSize(sw.roundToInt().coerceAtLeast(1), sh.roundToInt().coerceAtLeast(1)),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.High
            )
            if (effect == GlassEffect.CLEAR_IOS && size.width > 30f && size.height > 20f) {
                val inset = (minOf(size.width, size.height) * 0.14f).coerceIn(4f, 12f)
                val outerPath = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(rpx, rpx))) }
                val innerPath = Path().apply { addRoundRect(RoundRect(inset, inset, size.width - inset, size.height - inset, CornerRadius((rpx - inset * 0.6f).coerceAtLeast(2f)))) }
                clipPath(outerPath) {
                    clipPath(innerPath, clipOp = ClipOp.Difference) {
                        val sz = z * 1.16f
                        val esw = bw / sz; val esh = bh / sz
                        drawImage(
                            image = bmp,
                            srcOffset = IntOffset(((bw - esw) * 0.5f).roundToInt(), ((bh - esh) * 0.5f).roundToInt()),
                            srcSize = IntSize(esw.roundToInt().coerceAtLeast(1), esh.roundToInt().coerceAtLeast(1)),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.High
                        )
                        drawRect(Color.White.copy(alpha = 0.10f))
                    }
                }
            }
        }
        drawSurfaceUnderlay(previewTokens, rpx, false, false, false, null, Offset.Zero, 0f)
        drawSurfaceRimOverlay(previewTokens, rpx, false, false, false)
    }
}

@Composable
fun GlassCard(
    tokens: GlassTokens,
    modifier: Modifier = Modifier,
    popup: Boolean = false,
    forceSolid: Boolean = false,
    inset: Boolean = false,
    radius: Dp = tokens.radius,
    content: @Composable ColumnScope.() -> Unit
) {
    val optics = LocalWallpaperOptics.current
    var winPos by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(radius)
    val shadowElev = when {
        inset || tokens.cardShadow <= 0.dp -> 0.dp
        popup || forceSolid -> tokens.cardShadow
        tokens.glassStyle == GlassStyle.PLASTIC -> (tokens.cardShadow * 0.85f)
        else -> 0.dp
    }
    val shColor = when {
        tokens.glassStyle == GlassStyle.PLASTIC -> Color(tokens.plasticFinish.shadowHex)
        tokens.isLight -> Color(0xFF8E9BB0)
        else -> Color(0xFF0A0F1A)
    }
    val shimmer = if (!forceSolid && !inset && popup && tokens.shimmerSweep && tokens.animIntensity > 0 && tokens.glassStyle == GlassStyle.GLASS) {
        val inf = rememberInfiniteTransition(label = "cardShimmer")
        val v by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "sx")
        v
    } else 0f

    Column(
        modifier = modifier
            .onGloballyPositioned { coords -> winPos = coords.positionInWindow() }
            .then(
                if (shadowElev > 0.dp) Modifier.shadow(shadowElev, shape, ambientColor = shColor, spotColor = shColor)
                else Modifier
            )
            .clip(shape)
            .then(if (forceSolid) Modifier.background(tokens.solidBg) else Modifier)
            .drawWithContent {
                val rpx = radius.toPx().coerceAtMost(minOf(size.width, size.height) * 0.5f)
                drawSurfaceUnderlay(tokens, rpx, forceSolid, inset, false, optics, winPos, shimmer)
                drawContent()
                drawSurfaceRimOverlay(tokens, rpx, forceSolid, inset, false)
            }
            .then(
                if (forceSolid) Modifier.border(
                    1.dp,
                    if (tokens.isLight) Color(0xFF0F172A).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.14f),
                    shape
                ) else Modifier
            ),
        content = content
    )
}

@Composable
fun NameGlassPill(
    tokens: GlassTokens,
    style: NamePillStyle,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val padH = if (style == NamePillStyle.MINIMAL) 0.dp else 9.dp
    val padV = if (style == NamePillStyle.MINIMAL) 0.dp else 3.dp
    val shape = RoundedCornerShape(tokens.nameRadius)
    if (tokens.glassStyle == GlassStyle.PLASTIC && style == NamePillStyle.PILL) {
        // Recessed pressed-in tray pill matching Reference 2 ("Inputs Clear Focsig")!
        Row(
            modifier = modifier
                .xSurface(tokens, radius = tokens.nameRadius, inset = true)
                .padding(horizontal = padH, vertical = padV),
            content = content
        )
    } else {
        Row(
            modifier = modifier
                .clip(shape)
                .background(tokens.nameBg)
                .border(if (style == NamePillStyle.MINIMAL) 0.dp else 1.dp, tokens.nameBorder, shape)
                .padding(horizontal = padH, vertical = padV),
            content = content
        )
    }
}

@Composable
fun AccentPillButton(
    tokens: GlassTokens,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    radius: Dp = tokens.radiusSm,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    val shadowCol = if (tokens.glassStyle == GlassStyle.PLASTIC) Color(tokens.plasticFinish.shadowHex) else tokens.accent
    Row(
        modifier = modifier
            .liquidPress(enabled = tokens.pressBounce, scaleDown = 0.94f)
            .shadow(if (tokens.cardShadow > 0.dp) 5.dp else 0.dp, shape, ambientColor = shadowCol, spotColor = shadowCol)
            .clip(shape)
            .background(tokens.accent)
            .border(1.dp, Color.White.copy(alpha = 0.42f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        content = content
    )
}

data class WallpaperOption(val id: String, val name: String, val preview: List<Color>)

val BUILTIN_WALLPAPERS = listOf(
    WallpaperOption("default_photo", "Sky Duo", listOf(Color(0xFF74C2F6), Color(0xFFC1E7FB), Color(0xFF3A4468))),
    WallpaperOption("aurora", "Aurora", listOf(Color(0xFF04131C), Color(0xFF0C4F59), Color(0xFF17D4A8))),
    WallpaperOption("tokyo", "Bokeh", listOf(Color(0xFF10091C), Color(0xFF192B4A), Color(0xFFFF4D7D))),
    WallpaperOption("obsidian", "Silk", listOf(Color(0xFF020408), Color(0xFF101C2C), Color(0xFF27E3F5))),
    WallpaperOption("sunset", "Dusk", listOf(Color(0xFF140A16), Color(0xFF6B2434), Color(0xFFF59E0B))),
    WallpaperOption("ocean", "Ocean", listOf(Color(0xFF020C1B), Color(0xFF073B66), Color(0xFF0EA5E9))),
    WallpaperOption("crimson", "Crimson", listOf(Color(0xFF14040A), Color(0xFF5A0F28), Color(0xFFFF3366))),
    WallpaperOption("emerald", "Mist", listOf(Color(0xFF03140E), Color(0xFF0A4735), Color(0xFF22E58B))),
    WallpaperOption("arctic", "Frost", listOf(Color(0xFFDBEAFE), Color(0xFFEDE9FE), Color(0xFFCFFAFE))),
    WallpaperOption("pure", "AMOLED", listOf(Color(0xFF000000), Color(0xFF05070B), Color(0xFF000000)))
)

@Composable
fun WallpaperBackdrop(settings: AppSettings, modifier: Modifier = Modifier) {
    // Seamless uniform molded matte polymer table surface in Plastic mode (exact Reference 2!)
    if (settings.glassStyle == GlassStyle.PLASTIC) {
        Box(modifier = modifier.fillMaxSize().background(Color(settings.plasticFinish.sheetHex)))
        return
    }

    val durMs = (24000f / settings.motionSpeed.coerceIn(0.3f, 2.5f)).toInt()
    val inf = rememberInfiniteTransition(label = "wpDrift")
    val phase by inf.animateFloat(
        initialValue = 0f, targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(durMs, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val drift = if (settings.ambientMotion) phase else 0f

    var customBitmap by remember(settings.customWallpaperPath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(settings.customWallpaperPath, settings.wallpaperId) {
        if (settings.wallpaperId == "custom" && !settings.customWallpaperPath.isNullOrBlank()) {
            customBitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(settings.customWallpaperPath)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
                }.getOrNull()
            }
        } else customBitmap = null
    }

    Box(modifier = modifier.fillMaxSize()) {
        val blurMod = if (settings.wpBlurDp > 0f) Modifier.blur(settings.wpBlurDp.dp) else Modifier
        val bmp = customBitmap
        if (settings.wallpaperId == "default_photo") {
            Image(
                painter = painterResource(id = R.drawable.default_wallpaper),
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(blurMod)
            )
        } else if (settings.wallpaperId == "custom" && bmp != null) {
            Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().then(blurMod))
        } else {
            Canvas(modifier = Modifier.fillMaxSize().then(blurMod)) {
                val w = size.width; val h = size.height
                val dx = sin(drift) * w * 0.06f; val dy = cos(drift) * h * 0.04f
                when (settings.wallpaperId) {
                    "pure" -> drawRect(Color.Black)
                    "aurora" -> {
                        drawRect(Brush.linearGradient(listOf(Color(0xFF02060F), Color(0xFF061D29), Color(0xFF040B18))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x8000E5FF), Color.Transparent), Offset(w * 0.25f + dx, h * 0.28f + dy), w * 0.72f), w * 0.72f, Offset(w * 0.25f + dx, h * 0.28f + dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x7522E58B), Color.Transparent), Offset(w * 0.78f - dx, h * 0.24f - dy), w * 0.68f), w * 0.68f, Offset(w * 0.78f - dx, h * 0.24f - dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x603B82F6), Color.Transparent), Offset(w * 0.50f + dx * 0.5f, h * 0.78f), w * 0.75f), w * 0.75f, Offset(w * 0.50f + dx * 0.5f, h * 0.78f))
                    }
                    "tokyo" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF080614), Color(0xFF11172F), Color(0xFF1F0A21))))
                        listOf(Triple(0.2f, 0.22f, Color(0x6600E5FF)), Triple(0.76f, 0.34f, Color(0x66FF4D7D)), Triple(0.32f, 0.68f, Color(0x55FFC038)), Triple(0.82f, 0.76f, Color(0x556366F1)), Triple(0.54f, 0.45f, Color(0x4822E58B))).forEachIndexed { idx, (px, py, c) ->
                            val cx = w * px + (if (idx % 2 == 0) dx else -dx); val cy = h * py + dy * 0.7f
                            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(cx, cy), w * 0.45f), w * 0.45f, Offset(cx, cy))
                        }
                    }
                    "obsidian" -> {
                        drawRect(Brush.linearGradient(listOf(Color(0xFF020408), Color(0xFF0B1626), Color(0xFF03060C))))
                        for (i in 0..4) {
                            val yBase = h * (0.22f + i * 0.16f) + sin(drift + i) * 18f
                            val p = Path().apply { moveTo(0f, yBase); cubicTo(w * 0.32f, yBase - 140f, w * 0.68f, yBase + 160f, w, yBase - 40f); lineTo(w, h); lineTo(0f, h); close() }
                            drawPath(p, Brush.verticalGradient(listOf(Color(0x2800E5FF), Color(0x9003060C)), yBase - 100f, h))
                            drawPath(p, Color(0x36BCEEFF), style = Stroke(width = 2f))
                        }
                    }
                    "crimson" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0206), Color(0xFF2B0915), Color(0xFF0F0409))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x88FF2D65), Color.Transparent), Offset(w * 0.3f + dx, h * 0.32f + dy), w * 0.7f), w * 0.7f, Offset(w * 0.3f + dx, h * 0.32f + dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x66FF9500), Color.Transparent), Offset(w * 0.78f - dx, h * 0.72f - dy), w * 0.62f), w * 0.62f, Offset(w * 0.78f - dx, h * 0.72f - dy))
                    }
                    "emerald" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF020D09), Color(0xFF062C20), Color(0xFF020907))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x8022E58B), Color.Transparent), Offset(w * 0.26f + dx, h * 0.3f + dy), w * 0.7f), w * 0.7f, Offset(w * 0.26f + dx, h * 0.3f + dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x5500D4FF), Color.Transparent), Offset(w * 0.78f - dx, h * 0.7f - dy), w * 0.65f), w * 0.65f, Offset(w * 0.78f - dx, h * 0.7f - dy))
                    }
                    "sunset" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF0E0717), Color(0xFF4F1D38), Color(0xFFBC4D2B), Color(0xFF1A0C10))))
                        val sun = Offset(w * 0.66f + dx * 0.4f, h * 0.36f + dy * 0.4f)
                        drawCircle(Brush.radialGradient(listOf(Color(0xE8FFD878), Color(0x66FF783C), Color.Transparent), sun, w * 0.56f), w * 0.56f, sun)
                        listOf(0.62f to Color(0xFF2C1122), 0.74f to Color(0xFF1C0B16), 0.86f to Color(0xFF0C060C)).forEach { (yf, col) ->
                            val p = Path().apply { moveTo(0f, h * yf); cubicTo(w * 0.3f, h * yf - 60f, w * 0.65f, h * yf + 60f, w, h * (yf - 0.04f)); lineTo(w, h); lineTo(0f, h); close() }
                            drawPath(p, col)
                        }
                    }
                    "ocean" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF076895), Color(0xFF032F57), Color(0xFF020B1A))))
                        for (i in 0..5) {
                            val x = w * (0.08f + i * 0.17f) + dx * 0.6f
                            drawRect(Brush.verticalGradient(listOf(Color(0x387DE8FF), Color.Transparent)), Offset(x, 0f), Size(w * 0.08f, h * 0.9f))
                        }
                    }
                    else -> {
                        drawRect(Brush.linearGradient(listOf(Color(0xFFDBEAFE), Color(0xFFF0F9FF), Color(0xFFE0E7FF))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x7538BDF8), Color.Transparent), Offset(w * 0.2f + dx, h * 0.24f), w * 0.68f), w * 0.68f, Offset(w * 0.2f + dx, h * 0.24f))
                        drawCircle(Brush.radialGradient(listOf(Color(0x60A78BFA), Color.Transparent), Offset(w * 0.82f - dx, h * 0.36f), w * 0.65f), w * 0.65f, Offset(w * 0.82f - dx, h * 0.36f))
                        drawCircle(Brush.radialGradient(listOf(Color(0x552DD4BF), Color.Transparent), Offset(w * 0.48f, h * 0.84f), w * 0.68f), w * 0.68f, Offset(w * 0.48f, h * 0.84f))
                    }
                }
            }
        }
        val scrimAlpha = settings.wpDim.coerceIn(0f, 0.78f)
        if (scrimAlpha > 0.005f) {
            val scrim = if (settings.themeMode == AppThemeMode.LIGHT) Color(0xFFF2F6FC).copy(alpha = scrimAlpha * 0.52f)
            else Color(0xFF0A0E18).copy(alpha = scrimAlpha)
            Box(modifier = Modifier.fillMaxSize().background(scrim))
        }
    }
}

/** Renders active wallpaper (photo, custom, or procedural) center-cropped to (outW, outH). */
private fun renderWallpaperBitmap(context: Context, settings: AppSettings, outW: Int, outH: Int): Bitmap {
    val srcPhoto: Bitmap? = when (settings.wallpaperId) {
        "default_photo" -> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, R.drawable.default_wallpaper, bounds)
            val opts = BitmapFactory.Options().apply { inSampleSize = calcSampleSize(bounds.outWidth, bounds.outHeight, outW, outH) }
            BitmapFactory.decodeResource(context.resources, R.drawable.default_wallpaper, opts)
        }
        "custom" -> settings.customWallpaperPath?.let { p ->
            val f = File(p)
            if (f.exists()) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                val opts = BitmapFactory.Options().apply { inSampleSize = calcSampleSize(bounds.outWidth, bounds.outHeight, outW, outH) }
                BitmapFactory.decodeFile(f.absolutePath, opts)
            } else null
        }
        else -> null
    }
    if (srcPhoto != null) {
        val cropped = centerCropScale(srcPhoto, outW, outH)
        if (cropped !== srcPhoto) srcPhoto.recycle()
        return cropped
    }

    // Procedural wallpaper fallback so Clear / Frosted / Blur optics stay accurate on built-in presets too!
    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val w = outW.toFloat()
    val h = outH.toFloat()
    when (settings.wallpaperId) {
        "pure" -> c.drawColor(0xFF020408.toInt())
        "aurora" -> {
            p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF02060F.toInt(), 0xFF061D29.toInt(), 0xFF040B18.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.25f, h * 0.28f, w * 0.72f, 0x9000E5FF.toInt())
            drawRadialGlow(c, p, w * 0.78f, h * 0.24f, w * 0.68f, 0x8522E58B.toInt())
            drawRadialGlow(c, p, w * 0.50f, h * 0.78f, w * 0.75f, 0x703B82F6.toInt())
        }
        "tokyo" -> {
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF080614.toInt(), 0xFF11172F.toInt(), 0xFF1F0A21.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.20f, h * 0.22f, w * 0.48f, 0x7700E5FF.toInt())
            drawRadialGlow(c, p, w * 0.76f, h * 0.34f, w * 0.48f, 0x77FF4D7D.toInt())
            drawRadialGlow(c, p, w * 0.32f, h * 0.68f, w * 0.45f, 0x66FFC038.toInt())
            drawRadialGlow(c, p, w * 0.82f, h * 0.76f, w * 0.45f, 0x666366F1.toInt())
        }
        "obsidian" -> {
            p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFF020408.toInt(), 0xFF0B1626.toInt(), 0xFF03060C.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.5f, h * 0.4f, w * 0.75f, 0x4527E3F5.toInt())
        }
        "crimson" -> {
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF0B0206.toInt(), 0xFF2B0915.toInt(), 0xFF0F0409.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.30f, h * 0.32f, w * 0.70f, 0x99FF2D65.toInt())
            drawRadialGlow(c, p, w * 0.78f, h * 0.72f, w * 0.62f, 0x77FF9500.toInt())
        }
        "emerald" -> {
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF020D09.toInt(), 0xFF062C20.toInt(), 0xFF020907.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.26f, h * 0.30f, w * 0.70f, 0x9022E58B.toInt())
            drawRadialGlow(c, p, w * 0.78f, h * 0.70f, w * 0.65f, 0x6600D4FF.toInt())
        }
        "sunset" -> {
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF0E0717.toInt(), 0xFF4F1D38.toInt(), 0xFFBC4D2B.toInt(), 0xFF1A0C10.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.66f, h * 0.36f, w * 0.56f, 0xE8FFD878.toInt())
            val ridge = AndroidPath().apply { moveTo(0f, h * 0.64f); cubicTo(w * 0.3f, h * 0.58f, w * 0.65f, h * 0.70f, w, h * 0.60f); lineTo(w, h); lineTo(0f, h); close() }
            p.shader = null; p.color = 0xFF2C1122.toInt()
            c.drawPath(ridge, p)
        }
        "ocean" -> {
            p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF076895.toInt(), 0xFF032F57.toInt(), 0xFF020B1A.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.5f, h * 0.15f, w * 0.7f, 0x667DE8FF.toInt())
        }
        else -> {
            p.shader = LinearGradient(0f, 0f, w, h, intArrayOf(0xFFDBEAFE.toInt(), 0xFFF0F9FF.toInt(), 0xFFE0E7FF.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            drawRadialGlow(c, p, w * 0.20f, h * 0.24f, w * 0.68f, 0x8538BDF8.toInt())
            drawRadialGlow(c, p, w * 0.82f, h * 0.36f, w * 0.65f, 0x70A78BFA.toInt())
            drawRadialGlow(c, p, w * 0.48f, h * 0.84f, w * 0.68f, 0x652DD4BF.toInt())
        }
    }
    return bmp
}

private fun drawRadialGlow(c: android.graphics.Canvas, p: Paint, cx: Float, cy: Float, r: Float, color: Int) {
    p.shader = RadialGradient(cx, cy, r, intArrayOf(color, 0x00000000), null, Shader.TileMode.CLAMP)
    c.drawCircle(cx, cy, r, p)
}

private fun calcSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
    var sample = 1
    while (srcW / (sample * 2) >= reqW && srcH / (sample * 2) >= reqH) sample *= 2
    return sample.coerceAtLeast(1)
}

private fun centerCropScale(src: Bitmap, outW: Int, outH: Int): Bitmap {
    val srcRatio = src.width.toFloat() / src.height.coerceAtLeast(1).toFloat()
    val dstRatio = outW.toFloat() / outH.coerceAtLeast(1).toFloat()
    val cropW: Int; val cropH: Int; val left: Int; val top: Int
    if (srcRatio > dstRatio) {
        cropH = src.height
        cropW = (cropH * dstRatio).roundToInt().coerceIn(1, src.width)
        left = (src.width - cropW) / 2
        top = 0
    } else {
        cropW = src.width
        cropH = (cropW / dstRatio).roundToInt().coerceIn(1, src.height)
        left = 0
        top = (src.height - cropH) / 2
    }
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    c.drawBitmap(src, Rect(left, top, left + cropW, top + cropH), Rect(0, 0, outW, outH), paint)
    return out
}

/**
 * Fast, creamy, multi-pass separable sliding-window box blur (approximates true Gaussian blur on Android 8–15!).
 * Zero allocations inside pixel loop, zero darkening artifacts.
 */
private fun fastBoxBlur(src: Bitmap, radius: Int, passes: Int): Bitmap {
    val w = src.width
    val h = src.height
    if (w < 4 || h < 4 || radius < 1) return src
    val px = IntArray(w * h)
    val tmp = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    val div = radius * 2 + 1

    repeat(passes) {
        // Horizontal sliding-window pass
        for (y in 0 until h) {
            val row = y * w
            var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -radius..radius) {
                val c = px[row + k.coerceIn(0, w - 1)]
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outC = px[row + (x - radius).coerceIn(0, w - 1)]
                val inC = px[row + (x + radius + 1).coerceIn(0, w - 1)]
                rSum += ((inC ushr 16) and 0xFF) - ((outC ushr 16) and 0xFF)
                gSum += ((inC ushr 8) and 0xFF) - ((outC ushr 8) and 0xFF)
                bSum += (inC and 0xFF) - (outC and 0xFF)
            }
        }
        // Vertical sliding-window pass
        for (x in 0 until w) {
            var rSum = 0; var gSum = 0; var bSum = 0
            for (k in -radius..radius) {
                val c = tmp[k.coerceIn(0, h - 1) * w + x]
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (y in 0 until h) {
                px[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outC = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                val inC = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((inC ushr 16) and 0xFF) - ((outC ushr 16) and 0xFF)
                gSum += ((inC ushr 8) and 0xFF) - ((outC ushr 8) and 0xFF)
                bSum += (inC and 0xFF) - (outC and 0xFF)
            }
        }
    }

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out
}
