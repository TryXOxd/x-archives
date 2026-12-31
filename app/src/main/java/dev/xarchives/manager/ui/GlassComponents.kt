package dev.xarchives.manager.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.xarchives.manager.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

data class GlassTokens(
    val isLight: Boolean,
    val accent: Color,
    val onAccent: Color,
    val glassBg: Color,
    val glassPopup: Color,
    val solidBg: Color,
    val glassSoft: Color,
    val glassEffect: GlassEffect,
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
    val ok: Color = Color(0xFF22E58B),
    val warn: Color = Color(0xFFFFC038),
    val danger: Color = Color(0xFFFF5470)
)

fun buildGlassTokens(s: AppSettings): GlassTokens {
    val light = s.themeMode == AppThemeMode.LIGHT
    val accent = Color(s.accentHex)
    val lum = 0.299f * accent.red + 0.587f * accent.green + 0.114f * accent.blue
    val onAccent = if (lum > 0.62f) Color(0xFF041217) else Color.White

    val hasCustomTint = (s.glassTintHex and 0x00FFFFFFL) != 0L && (s.glassTintHex ushr 24) != 0L
    val baseGlassColor = when {
        hasCustomTint -> Color(s.glassTintHex)
        s.glassEffect == GlassEffect.SMOKED_MIRROR -> if (light) Color(0xFF1F2430) else Color(0xFF090B10)
        s.glassEffect == GlassEffect.LIQUID_CLEAR -> if (light) Color(0xFFF6FBFF) else Color(0xFFD9ECFF)
        s.glassEffect == GlassEffect.FROSTED_BLOOM -> if (light) Color.White else Color(0xFF13222A)
        s.glassEffect == GlassEffect.NEUMORPHIC -> if (light) Color(0xFFE9EEF5) else Color(0xFF171C28)
        light -> Color.White
        else -> Color(0xFF0D1322)
    }

    val chosenSolid = Color(s.solidColorHex)
    val chosenLum = 0.299f * chosenSolid.red + 0.587f * chosenSolid.green + 0.114f * chosenSolid.blue
    val solidBg = when {
        light && chosenLum < 0.45f -> Color(0xFFF6F8FC)
        !light && chosenLum > 0.65f -> Color(0xFF0E1320)
        else -> chosenSolid.copy(alpha = 0.98f)
    }

    val effectAlphaScale = when (s.glassEffect) {
        GlassEffect.LIQUID_CLEAR -> if (light) 0.42f else 0.24f
        GlassEffect.SMOKED_MIRROR -> 1.18f
        GlassEffect.FROSTED_BLOOM -> 1.05f
        GlassEffect.NEUMORPHIC -> 1.38f
        else -> 0.92f
    }
    val rawA = when (s.glassStyle) {
        GlassStyle.ULTRA -> (s.glassAlpha * 0.58f * effectAlphaScale).coerceIn(0.06f, 0.56f)
        GlassStyle.FROSTED -> ((if (light) s.glassAlpha + 0.18f else s.glassAlpha) * effectAlphaScale).coerceIn(0.08f, 0.86f)
        GlassStyle.SOLID -> 0.98f
    }

    val glassBg = if (s.glassStyle == GlassStyle.SOLID) solidBg else baseGlassColor.copy(alpha = rawA)
    val popupA = if (s.glassStyle == GlassStyle.SOLID) 0.98f else (rawA + 0.30f).coerceAtMost(0.92f)
    val glassPopup = if (s.glassStyle == GlassStyle.SOLID) solidBg else baseGlassColor.copy(alpha = popupA)
    val glassSoft = if (light) Color(0xFF0F172A).copy(alpha = 0.065f) else Color.White.copy(alpha = 0.075f)
    val border = when (s.glassEffect) {
        GlassEffect.GLOW_AURA -> accent.copy(alpha = (s.borderGlowAlpha + 0.45f).coerceIn(0.45f, 0.95f))
        GlassEffect.LIQUID_CLEAR -> Color.White.copy(alpha = (s.borderGlowAlpha + 0.40f).coerceIn(0.42f, 0.92f))
        GlassEffect.SMOKED_MIRROR -> Color.White.copy(alpha = (s.borderGlowAlpha + 0.24f).coerceIn(0.32f, 0.78f))
        else -> if (light) Color.White.copy(alpha = (s.borderGlowAlpha + 0.50f).coerceIn(0.30f, 0.95f))
            else Color.White.copy(alpha = s.borderGlowAlpha.coerceIn(0.08f, 0.70f))
    }
    val borderSoft = if (light) Color(0xFF0F172A).copy(alpha = 0.12f) else Color.White.copy(alpha = (s.borderGlowAlpha * 0.58f).coerceIn(0.06f, 0.44f))
    val (nameBg, nameBorder) = when (s.nameStyle) {
        NamePillStyle.PILL -> if (light) Color.White.copy(alpha = (s.namePillAlpha + 0.46f).coerceIn(0.25f, 0.92f)) to Color.White.copy(alpha = 0.92f)
            else Color.White.copy(alpha = s.namePillAlpha.coerceIn(0.05f, 0.45f)) to Color.White.copy(alpha = (s.namePillAlpha + 0.10f).coerceIn(0.12f, 0.58f))
        NamePillStyle.TINTED -> accent.copy(alpha = s.namePillAlpha.coerceIn(0.08f, 0.45f)) to accent.copy(alpha = 0.46f)
        NamePillStyle.BORDERED -> Color.Transparent to border
        NamePillStyle.MINIMAL -> Color.Transparent to Color.Transparent
    }
    val fam = when (s.fontChoice) {
        FontChoice.SANS -> FontFamily.SansSerif
        FontChoice.MONO -> FontFamily.Monospace
        FontChoice.SERIF -> FontFamily.Serif
    }
    return GlassTokens(
        isLight = light,
        accent = accent,
        onAccent = onAccent,
        glassBg = glassBg,
        glassPopup = glassPopup,
        solidBg = solidBg,
        glassSoft = glassSoft,
        glassEffect = s.glassEffect,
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
        textMain = if (light) Color(0xFF0F172A) else Color(0xFFF6F9FE),
        textMuted = if (light) Color(0xFF0F172A).copy(alpha = 0.68f) else Color(0xFFE2EBF8).copy(alpha = 0.74f),
        radius = s.cornerRadiusDp.dp,
        radiusSm = (s.cornerRadiusDp - 7f).coerceAtLeast(10f).dp,
        fontFamily = fam,
        fontScale = s.fontScale.coerceIn(0.85f, 1.25f),
        cardShadow = if (s.cardShadow) 12.dp else 0.dp
    )
}

/** Tactile Liquid Press-Bounce modifier for buttons, rows & cards! */
fun Modifier.liquidPress(enabled: Boolean = true, scaleDown: Float = 0.96f): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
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

/** Draws unmistakable Liquid Glass shaders inspired by the user's 4 reference images! */
private fun DrawScope.drawLiquidGlassEffect(
    tokens: GlassTokens,
    radiusPx: Float,
    forceSolid: Boolean,
    shimmerPhase: Float
) {
    if (forceSolid) return
    val w = size.width
    val h = size.height
    val cr = CornerRadius(radiusPx, radiusPx)
    val r = radiusPx

    when (tokens.glassEffect) {
        // Photo 3 & 4: Apple Liquid Clear Gel Lens with double refractive rim & caustic bottom bounce
        GlassEffect.LIQUID_CLEAR -> {
            // Top glossy crescent sheen
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.06f), Color.Transparent),
                    startY = 0f, endY = h * 0.45f
                ),
                cornerRadius = cr
            )
            // Bottom refractive caustic glow
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, tokens.accent.copy(alpha = 0.14f), Color.White.copy(alpha = 0.22f)),
                    startY = h * 0.62f, endY = h
                ),
                cornerRadius = cr
            )
            // Double refractive inner bezel
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.58f))),
                cornerRadius = cr, style = Stroke(width = 2.4f)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(3.5f, 3.5f),
                size = Size((w - 7f).coerceAtLeast(1f), (h - 7f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((r - 3.5f).coerceAtLeast(2f)),
                style = Stroke(width = 1.4f)
            )
        }

        // Photo 1: Smoked Obsidian Mirror with sharp diagonal reflection split & 4 white edge flares!
        GlassEffect.SMOKED_MIRROR -> {
            val diag = Path().apply {
                moveTo(0f, 0f)
                lineTo(w * 0.72f, 0f)
                lineTo(w * 0.18f, h)
                lineTo(0f, h)
                close()
            }
            drawPath(diag, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f))))
            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(w * 0.72f, 0f),
                end = Offset(w * 0.18f, h),
                strokeWidth = 1.5f
            )
            drawRoundRect(color = Color.White.copy(alpha = 0.34f), cornerRadius = cr, style = Stroke(width = 1.8f))
            // 4 signature specular edge hotspots (top, bottom, left, right)
            val flareR = (minOf(w, h) * 0.26f).coerceIn(18f, 64f)
            listOf(Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), Offset(0f, h * 0.5f), Offset(w, h * 0.5f)).forEach { pt ->
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent), pt, flareR), flareR, pt)
            }
        }

        // Photo 4: Frosted Concept — milky horizontal top bloom
        GlassEffect.FROSTED_BLOOM -> {
            val bloomPt = Offset(w * 0.5f, 0f)
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), bloomPt, w * 0.72f),
                w * 0.72f, bloomPt
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent, Color.Black.copy(alpha = 0.14f))),
                cornerRadius = cr
            )
            drawRoundRect(color = Color.White.copy(alpha = 0.36f), cornerRadius = cr, style = Stroke(width = 1.6f))
        }

        // Photo 2 #09: Satin Waves — silky flowing diagonal light ribbons
        GlassEffect.SATIN_SILK -> {
            drawRoundRect(
                brush = Brush.linearGradient(
                    0.0f to Color.White.copy(alpha = 0.04f),
                    0.22f to Color.White.copy(alpha = 0.26f),
                    0.40f to Color.Black.copy(alpha = 0.14f),
                    0.62f to Color.White.copy(alpha = 0.22f),
                    0.82f to Color.Black.copy(alpha = 0.12f),
                    1.0f to Color.White.copy(alpha = 0.10f),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                ),
                cornerRadius = cr
            )
            drawRoundRect(color = Color.White.copy(alpha = 0.28f), cornerRadius = cr, style = Stroke(width = 1.6f))
        }

        // Photo 2 #02: Neumorphism — tactile top-left bright + bottom-right dark cushion
        GlassEffect.NEUMORPHIC -> {
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = if (tokens.isLight) 0.85f else 0.24f), Color.Transparent, Color.Black.copy(alpha = if (tokens.isLight) 0.18f else 0.48f)),
                    start = Offset(0f, 0f), end = Offset(w, h)
                ),
                cornerRadius = cr,
                style = Stroke(width = 4.2f)
            )
        }

        // Photo 2 #08: Bevel & Emboss 3D sculpted glass slab
        GlassEffect.BEVEL_3D -> {
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.55f)),
                    start = Offset(0f, 0f), end = Offset(w, h)
                ),
                cornerRadius = cr,
                style = Stroke(width = 3.6f)
            )
            drawLine(Color.White.copy(alpha = 0.55f), Offset(r * 0.5f, 2f), Offset(w - r * 0.5f, 2f), strokeWidth = 2.2f)
        }

        // Photo 2 #04 & #06: Luminous Outer + Inner Glow Aura
        GlassEffect.GLOW_AURA -> {
            drawRoundRect(
                brush = Brush.linearGradient(listOf(tokens.accent.copy(alpha = 0.24f), Color.Transparent, Color(0xFF8B5CF6).copy(alpha = 0.18f))),
                cornerRadius = cr
            )
            drawRoundRect(color = tokens.accent.copy(alpha = 0.34f), cornerRadius = cr, style = Stroke(width = 7f))
            drawRoundRect(color = tokens.accent.copy(alpha = 0.92f), cornerRadius = cr, style = Stroke(width = 2.2f))
            drawRoundRect(color = Color.White.copy(alpha = 0.65f), cornerRadius = cr, style = Stroke(width = 0.9f))
        }

        // Photo 2 #05: Gradient Aurora Blend
        GlassEffect.GRADIENT_PRISM -> {
            val comp = Color(red = (1f - tokens.accent.red * 0.4f).coerceIn(0f, 1f), green = (tokens.accent.green * 0.45f + 0.25f).coerceIn(0f, 1f), blue = 0.95f)
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(tokens.accent.copy(alpha = 0.34f), Color(0xFF7C3AED).copy(alpha = 0.26f), comp.copy(alpha = 0.28f)),
                    start = Offset(0f, 0f), end = Offset(w, h)
                ),
                cornerRadius = cr
            )
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), tokens.accent.copy(alpha = 0.45f))),
                cornerRadius = cr, style = Stroke(width = 1.8f)
            )
        }
    }

    // Optional Photo 2 #07 Inner Shadow well
    if (tokens.innerShadow) {
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.32f), Color.Transparent, Color.White.copy(alpha = 0.12f))),
            topLeft = Offset(2f, 2f),
            size = Size((w - 4f).coerceAtLeast(1f), (h - 4f).coerceAtLeast(1f)),
            cornerRadius = cr,
            style = Stroke(width = 5.5f)
        )
    }

    // Optional Photo 2 #10 Micro-Frost Texture Grain stipple
    if (tokens.frostGrain) {
        val step = 18f
        var x = 9f
        while (x < w) {
            var y = 9f
            while (y < h) {
                val hash = (((x.toInt() * 73856093) xor (y.toInt() * 19349663)) and 255) / 255f
                if (hash > 0.52f) {
                    drawCircle(Color.White.copy(alpha = 0.045f + (hash - 0.52f) * 0.09f), 1.0f, Offset(x, y))
                }
                y += step
            }
            x += step
        }
    }

    // Optional edge specular flare dots (subtle on non-mirror modes too!)
    if (tokens.edgeFlares && tokens.glassEffect != GlassEffect.SMOKED_MIRROR) {
        val fPt = Offset(w * 0.24f, 0f)
        val fr = (minOf(w, h) * 0.22f).coerceIn(14f, 44f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.48f), Color.Transparent), fPt, fr), fr, fPt)
    }

    // Subtle living shimmer sweep across hero/popup glass cards!
    if (tokens.shimmerSweep && shimmerPhase > 0f) {
        val sx = -w * 0.4f + shimmerPhase * (w * 1.8f)
        drawRect(
            brush = Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.085f), Color.Transparent),
                start = Offset(sx, 0f),
                end = Offset(sx + w * 0.35f, h * 0.7f)
            )
        )
    }
}

@Composable
fun GlassCard(
    tokens: GlassTokens,
    modifier: Modifier = Modifier,
    popup: Boolean = false,
    forceSolid: Boolean = false,
    radius: Dp = tokens.radius,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    val bgColor = when {
        forceSolid -> tokens.solidBg
        popup -> tokens.glassPopup
        else -> tokens.glassBg
    }
    val glowShadowColor = if (!forceSolid && tokens.glassEffect == GlassEffect.GLOW_AURA) tokens.accent else Color.Black
    val shimmer = if (!forceSolid && popup && tokens.shimmerSweep && tokens.animIntensity > 0) {
        val inf = rememberInfiniteTransition(label = "cardShimmer")
        val v by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "sx")
        v
    } else 0f

    Column(
        modifier = modifier
            .then(
                if ((popup || forceSolid || tokens.glassEffect == GlassEffect.NEUMORPHIC || tokens.glassEffect == GlassEffect.GLOW_AURA) && tokens.cardShadow > 0.dp) {
                    Modifier.shadow(tokens.cardShadow, shape, ambientColor = glowShadowColor, spotColor = glowShadowColor)
                } else Modifier
            )
            .clip(shape)
            .background(bgColor)
            .drawWithContent {
                drawContent()
                drawLiquidGlassEffect(tokens, radius.toPx(), forceSolid, shimmer)
            }
            .then(
                if (forceSolid) Modifier.border(1.dp, if (tokens.isLight) Color(0xFF0F172A).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.16f), shape)
                else Modifier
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
    val padH = if (style == NamePillStyle.MINIMAL) 0.dp else 8.dp
    val padV = if (style == NamePillStyle.MINIMAL) 0.dp else 2.5.dp
    val shape = RoundedCornerShape(tokens.nameRadius)
    Row(
        modifier = modifier
            .clip(shape)
            .background(tokens.nameBg)
            .border(if (style == NamePillStyle.MINIMAL) 0.dp else 1.dp, tokens.nameBorder, shape)
            .padding(horizontal = padH, vertical = padV),
        content = content
    )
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
    Row(
        modifier = modifier
            .liquidPress(enabled = tokens.pressBounce, scaleDown = 0.94f)
            .shadow(if (tokens.cardShadow > 0.dp) 6.dp else 0.dp, shape, ambientColor = tokens.accent, spotColor = tokens.accent)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(tokens.accent.copy(alpha = 1f), tokens.accent.copy(alpha = 0.85f))))
            .border(1.dp, Color.White.copy(alpha = 0.45f), shape)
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
                painter = androidx.compose.ui.res.painterResource(id = dev.xarchives.manager.R.drawable.default_wallpaper),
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
                        drawCircle(Brush.radialGradient(listOf(Color(0x8000E5FF), Color.Transparent), Offset(w*0.25f+dx, h*0.28f+dy), w*0.72f), w*0.72f, Offset(w*0.25f+dx, h*0.28f+dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x7522E58B), Color.Transparent), Offset(w*0.78f-dx, h*0.24f-dy), w*0.68f), w*0.68f, Offset(w*0.78f-dx, h*0.24f-dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x603B82F6), Color.Transparent), Offset(w*0.50f+dx*0.5f, h*0.78f), w*0.75f), w*0.75f, Offset(w*0.50f+dx*0.5f, h*0.78f))
                    }
                    "tokyo" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF080614), Color(0xFF11172F), Color(0xFF1F0A21))))
                        listOf(Triple(0.2f,0.22f,Color(0x6600E5FF)), Triple(0.76f,0.34f,Color(0x66FF4D7D)), Triple(0.32f,0.68f,Color(0x55FFC038)), Triple(0.82f,0.76f,Color(0x556366F1)), Triple(0.54f,0.45f,Color(0x4822E58B))).forEachIndexed { idx, (px,py,c) ->
                            val cx = w*px + (if (idx%2==0) dx else -dx); val cy = h*py + dy*0.7f
                            drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(cx,cy), w*0.45f), w*0.45f, Offset(cx,cy))
                        }
                    }
                    "obsidian" -> {
                        drawRect(Brush.linearGradient(listOf(Color(0xFF020408), Color(0xFF0B1626), Color(0xFF03060C))))
                        for (i in 0..4) {
                            val yBase = h*(0.22f+i*0.16f) + sin(drift+i)*18f
                            val p = Path().apply { moveTo(0f,yBase); cubicTo(w*0.32f,yBase-140f,w*0.68f,yBase+160f,w,yBase-40f); lineTo(w,h); lineTo(0f,h); close() }
                            drawPath(p, Brush.verticalGradient(listOf(Color(0x2800E5FF), Color(0x9003060C)), yBase-100f, h))
                            drawPath(p, Color(0x36BCEEFF), style = Stroke(width = 2f))
                        }
                    }
                    "crimson" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B0206), Color(0xFF2B0915), Color(0xFF0F0409))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x88FF2D65), Color.Transparent), Offset(w*0.3f+dx, h*0.32f+dy), w*0.7f), w*0.7f, Offset(w*0.3f+dx, h*0.32f+dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x66FF9500), Color.Transparent), Offset(w*0.78f-dx, h*0.72f-dy), w*0.62f), w*0.62f, Offset(w*0.78f-dx, h*0.72f-dy))
                    }
                    "emerald" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF020D09), Color(0xFF062C20), Color(0xFF020907))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x8022E58B), Color.Transparent), Offset(w*0.26f+dx, h*0.3f+dy), w*0.7f), w*0.7f, Offset(w*0.26f+dx, h*0.3f+dy))
                        drawCircle(Brush.radialGradient(listOf(Color(0x5500D4FF), Color.Transparent), Offset(w*0.78f-dx, h*0.7f-dy), w*0.65f), w*0.65f, Offset(w*0.78f-dx, h*0.7f-dy))
                    }
                    "sunset" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF0E0717), Color(0xFF4F1D38), Color(0xFFBC4D2B), Color(0xFF1A0C10))))
                        val sun = Offset(w*0.66f+dx*0.4f, h*0.36f+dy*0.4f)
                        drawCircle(Brush.radialGradient(listOf(Color(0xE8FFD878), Color(0x66FF783C), Color.Transparent), sun, w*0.56f), w*0.56f, sun)
                        listOf(0.62f to Color(0xFF2C1122), 0.74f to Color(0xFF1C0B16), 0.86f to Color(0xFF0C060C)).forEach { (yf,col) ->
                            val p = Path().apply { moveTo(0f,h*yf); cubicTo(w*0.3f,h*yf-60f,w*0.65f,h*yf+60f,w,h*(yf-0.04f)); lineTo(w,h); lineTo(0f,h); close() }
                            drawPath(p, col)
                        }
                    }
                    "ocean" -> {
                        drawRect(Brush.verticalGradient(listOf(Color(0xFF076895), Color(0xFF032F57), Color(0xFF020B1A))))
                        for (i in 0..5) {
                            val x = w*(0.08f+i*0.17f)+dx*0.6f
                            drawRect(Brush.verticalGradient(listOf(Color(0x387DE8FF), Color.Transparent)), Offset(x,0f), Size(w*0.08f, h*0.9f))
                        }
                    }
                    else -> {
                        drawRect(Brush.linearGradient(listOf(Color(0xFFDBEAFE), Color(0xFFF0F9FF), Color(0xFFE0E7FF))))
                        drawCircle(Brush.radialGradient(listOf(Color(0x7538BDF8), Color.Transparent), Offset(w*0.2f+dx,h*0.24f), w*0.68f), w*0.68f, Offset(w*0.2f+dx,h*0.24f))
                        drawCircle(Brush.radialGradient(listOf(Color(0x60A78BFA), Color.Transparent), Offset(w*0.82f-dx,h*0.36f), w*0.65f), w*0.65f, Offset(w*0.82f-dx,h*0.36f))
                        drawCircle(Brush.radialGradient(listOf(Color(0x552DD4BF), Color.Transparent), Offset(w*0.48f,h*0.84f), w*0.68f), w*0.68f, Offset(w*0.48f,h*0.84f))
                    }
                }
            }
        }
        val scrim = if (settings.themeMode == AppThemeMode.LIGHT) Color(0xFFEEF5FF).copy(alpha = (settings.wpDim*0.56f).coerceIn(0f,0.7f))
            else Color.Black.copy(alpha = settings.wpDim.coerceIn(0f,0.82f))
        Box(modifier = Modifier.fillMaxSize().background(scrim))
    }
}
