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
    val glassStyle: GlassStyle,
    val metalFinish: MetalFinish,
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
    val isMetal = s.glassStyle == GlassStyle.METAL
    val effectiveLight = if (isMetal) s.metalFinish.isLight else light
    val accent = Color(s.accentHex)
    val lum = 0.299f * accent.red + 0.587f * accent.green + 0.114f * accent.blue
    val onAccent = if (lum > 0.62f) Color(0xFF041217) else Color.White

    val hasCustomTint = (s.glassTintHex and 0x00FFFFFFL) != 0L && (s.glassTintHex ushr 24) != 0L
    val baseGlassColor = when {
        isMetal -> Color(s.metalFinish.baseHex)
        hasCustomTint -> Color(s.glassTintHex)
        s.glassEffect == GlassEffect.SMOKED_MIRROR -> if (light) Color(0xFF1A1F2B) else Color(0xFF06080D)
        s.glassEffect == GlassEffect.LIQUID_CLEAR -> if (light) Color(0xFFEAF7FF) else Color(0xFF0D2840)
        s.glassEffect == GlassEffect.FROSTED_BLOOM -> if (light) Color(0xFFF6FAFF) else Color(0xFF263544)
        s.glassEffect == GlassEffect.NEUMORPHIC -> if (light) Color(0xFFE4E9F1) else Color(0xFF1E2433)
        s.glassEffect == GlassEffect.BEVEL_3D -> if (light) Color(0xFFE9F0FA) else Color(0xFF141C2B)
        s.glassEffect == GlassEffect.GLOW_AURA -> if (light) Color(0xFF141B29) else Color(0xFF0A0E18)
        light -> Color.White
        else -> Color(0xFF0D1322)
    }

    val textDark = (isMetal && s.metalFinish.isLight) || (!isMetal && light && s.glassEffect != GlassEffect.SMOKED_MIRROR && s.glassEffect != GlassEffect.GLOW_AURA)
    val chosenSolid = Color(s.solidColorHex)
    val chosenLum = 0.299f * chosenSolid.red + 0.587f * chosenSolid.green + 0.114f * chosenSolid.blue
    val solidBg = when {
        textDark && chosenLum < 0.45f -> Color(0xFFF6F8FC)
        !textDark && chosenLum > 0.65f -> Color(0xFF0E1320)
        else -> chosenSolid.copy(alpha = 0.99f)
    }

    val effectAlphaScale = when (s.glassEffect) {
        GlassEffect.LIQUID_CLEAR -> if (light) 0.42f else 0.48f
        GlassEffect.SMOKED_MIRROR -> 1.48f
        GlassEffect.FROSTED_BLOOM -> 1.65f
        GlassEffect.NEUMORPHIC -> 2.1f
        GlassEffect.BEVEL_3D -> 1.35f
        GlassEffect.GLOW_AURA -> 1.45f
        else -> 1.05f
    }
    val rawA = when (s.glassStyle) {
        GlassStyle.ULTRA -> (s.glassAlpha * 0.68f * effectAlphaScale).coerceIn(0.10f, 0.66f)
        GlassStyle.FROSTED -> ((if (light) s.glassAlpha + 0.22f else s.glassAlpha + 0.10f) * effectAlphaScale).coerceIn(0.18f, 0.94f)
        GlassStyle.SOLID -> 0.99f
        GlassStyle.METAL -> 1.0f
    }

    val glassBg = when (s.glassStyle) {
        GlassStyle.SOLID -> solidBg
        GlassStyle.METAL -> Color(s.metalFinish.baseHex)
        else -> baseGlassColor.copy(alpha = rawA)
    }
    val popupA = if (s.glassStyle == GlassStyle.SOLID || isMetal) 1.0f else (rawA + 0.24f).coerceAtMost(0.95f)
    val glassPopup = when (s.glassStyle) {
        GlassStyle.SOLID -> solidBg
        GlassStyle.METAL -> Color(s.metalFinish.baseHex)
        else -> baseGlassColor.copy(alpha = popupA)
    }
    val glassSoft = if (effectiveLight) Color(0xFF0F172A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.085f)
    val border = when {
        isMetal -> Color(s.metalFinish.highlightHex).copy(alpha = 0.72f)
        s.glassEffect == GlassEffect.GLOW_AURA -> accent.copy(alpha = (s.borderGlowAlpha + 0.55f).coerceIn(0.60f, 1.0f))
        s.glassEffect == GlassEffect.LIQUID_CLEAR -> Color.White.copy(alpha = (s.borderGlowAlpha + 0.48f).coerceIn(0.50f, 0.95f))
        s.glassEffect == GlassEffect.SMOKED_MIRROR -> Color.White.copy(alpha = (s.borderGlowAlpha + 0.34f).coerceIn(0.42f, 0.85f))
        else -> if (effectiveLight) Color.White.copy(alpha = (s.borderGlowAlpha + 0.50f).coerceIn(0.35f, 0.95f))
            else Color.White.copy(alpha = s.borderGlowAlpha.coerceIn(0.14f, 0.78f))
    }
    val borderSoft = if (effectiveLight) Color(0xFF0F172A).copy(alpha = 0.14f) else Color.White.copy(alpha = (s.borderGlowAlpha * 0.65f).coerceIn(0.09f, 0.48f))
    val (nameBg, nameBorder) = when (s.nameStyle) {
        NamePillStyle.PILL -> if (effectiveLight) Color.White.copy(alpha = (s.namePillAlpha + 0.50f).coerceIn(0.30f, 0.94f)) to Color.White.copy(alpha = 0.92f)
            else Color.White.copy(alpha = s.namePillAlpha.coerceIn(0.07f, 0.45f)) to Color.White.copy(alpha = (s.namePillAlpha + 0.14f).coerceIn(0.16f, 0.60f))
        NamePillStyle.TINTED -> accent.copy(alpha = s.namePillAlpha.coerceIn(0.10f, 0.45f)) to accent.copy(alpha = 0.52f)
        NamePillStyle.BORDERED -> Color.Transparent to border
        NamePillStyle.MINIMAL -> Color.Transparent to Color.Transparent
    }
    val fam = when (s.fontChoice) {
        FontChoice.SANS -> FontFamily.SansSerif
        FontChoice.MONO -> FontFamily.Monospace
        FontChoice.SERIF -> FontFamily.Serif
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
        metalFinish = s.metalFinish,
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
        textMain = if (textDark) Color(0xFF0B1220) else Color(0xFFF6F9FE),
        textMuted = if (textDark) Color(0xFF0B1220).copy(alpha = 0.70f) else Color(0xFFE2EBF8).copy(alpha = 0.76f),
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

/**
 * Draws the UNDERLAY surface material (Brushed Metal grain, Liquid caustic waves,
 * Frosted etched haze, Satin silk ribbons, Mirror diagonal split, Holo foil) BEHIND text!
 */
private fun DrawScope.drawSurfaceUnderlay(
    style: GlassStyle,
    effect: GlassEffect,
    metal: MetalFinish,
    accent: Color,
    isLight: Boolean,
    radiusPx: Float,
    forceSolid: Boolean,
    frostGrain: Boolean,
    shimmerPhase: Float
) {
    if (forceSolid) return
    val w = size.width
    val h = size.height
    val cr = CornerRadius(radiusPx, radiusPx)

    // TRUE SOLID BRUSHED METAL TEXTURE (zero glass!)
    if (style == GlassStyle.METAL) {
        val base = Color(metal.baseHex)
        val hi = Color(metal.highlightHex)
        val sh = Color(metal.shadowHex)
        // Rich anodized metallic body gradient
        drawRoundRect(
            brush = Brush.verticalGradient(
                0.0f to hi,
                0.18f to base,
                0.50f to hi.copy(alpha = 0.92f),
                0.52f to sh.copy(alpha = 0.95f),
                0.85f to base,
                1.0f to sh
            ),
            cornerRadius = cr
        )
        // Fine horizontal brushed titanium hairlines
        val lineStep = 3.2f
        var y = 2f
        var row = 0
        while (y < h - 2f) {
            val hash = ((row * 2654435761L).toInt() and 0xFF) / 255f
            if (hash > 0.35f) {
                val col = if (hash > 0.68f) Color.White.copy(alpha = if (metal.isLight) 0.24f else 0.085f)
                else Color.Black.copy(alpha = if (metal.isLight) 0.08f else 0.16f)
                drawLine(col, Offset(0f, y), Offset(w, y), strokeWidth = 1.1f)
            }
            y += lineStep
            row++
        }
        // Subtle diagonal anodized light band
        drawRoundRect(
            brush = Brush.linearGradient(
                0.0f to Color.Transparent,
                0.38f to Color.White.copy(alpha = if (metal.isLight) 0.28f else 0.10f),
                0.55f to Color.Transparent,
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            cornerRadius = cr
        )
        return
    }

    if (style == GlassStyle.SOLID) return

    when (effect) {
        // TRUE FLUID LIQUID WATER — curved meniscus lens, wavy caustics & glossy droplet bubbles!
        GlassEffect.LIQUID_CLEAR -> {
            val wave1 = Path().apply {
                moveTo(0f, h * 0.42f)
                cubicTo(w * 0.26f, h * 0.14f, w * 0.56f, h * 0.72f, w, h * 0.30f)
                lineTo(w, 0f); lineTo(0f, 0f); close()
            }
            drawPath(
                wave1,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.36f), accent.copy(alpha = 0.16f), Color.Transparent))
            )
            // Curved liquid caustic wave sweeping across lower half
            val caustic = Path().apply {
                moveTo(0f, h * 0.78f)
                cubicTo(w * 0.28f, h * 0.52f, w * 0.72f, h * 0.96f, w, h * 0.62f)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(
                caustic,
                Brush.linearGradient(listOf(accent.copy(alpha = 0.28f), Color.White.copy(alpha = 0.24f), accent.copy(alpha = 0.12f)))
            )
            // Crisp curved specular meniscus ribbon
            val meniscus = Path().apply {
                moveTo(w * 0.04f, h * 0.26f)
                cubicTo(w * 0.30f, h * 0.03f, w * 0.70f, h * 0.34f, w * 0.96f, h * 0.12f)
            }
            drawPath(meniscus, Color.White.copy(alpha = 0.42f), style = Stroke(width = 3.2f, cap = StrokeCap.Round))
            // Glossy translucent water droplet orbs
            listOf(Triple(w * 0.14f, h * 0.22f, (h * 0.12f).coerceIn(5f, 14f)), Triple(w * 0.86f, h * 0.72f, (h * 0.14f).coerceIn(6f, 16f))).forEach { (cx, cy, rr) ->
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.62f), accent.copy(alpha = 0.16f), Color.Transparent), Offset(cx - rr * 0.25f, cy - rr * 0.25f), rr), rr, Offset(cx, cy))
                drawCircle(Color.White.copy(alpha = 0.45f), rr * 0.72f, Offset(cx, cy), style = Stroke(width = 1.0f))
            }
        }

        // TRUE SMOKED OBSIDIAN MIRROR — razor-sharp diagonal glass reflection split
        GlassEffect.SMOKED_MIRROR -> {
            drawRoundRect(Color(0xFF04060A).copy(alpha = 0.62f), cornerRadius = cr)
            val mirrorLeft = Path().apply {
                moveTo(0f, 0f); lineTo(w * 0.66f, 0f); lineTo(w * 0.24f, h); lineTo(0f, h); close()
            }
            drawPath(mirrorLeft, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.07f))))
            drawLine(Color.White.copy(alpha = 0.42f), Offset(w * 0.66f, 0f), Offset(w * 0.24f, h), strokeWidth = 2.0f)
        }

        // TRUE ETCHED FROSTED GLASS — dense milky matte crystal haze across entire pane
        GlassEffect.FROSTED_BLOOM -> {
            val bloomPt = Offset(w * 0.5f, 0f)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.06f))),
                cornerRadius = cr
            )
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.44f), Color.Transparent), bloomPt, w * 0.8f), w * 0.8f, bloomPt)
            // Always draw visible fine etched frost grain in Frosted Glass mode!
            val step = 7f
            var gx = 3f
            while (gx < w) {
                var gy = 3f
                while (gy < h) {
                    val hash = (((gx.toInt() * 73856093) xor (gy.toInt() * 19349663)) and 255) / 255f
                    if (hash > 0.42f) {
                        drawRect(Color.White.copy(alpha = 0.06f + (hash - 0.42f) * 0.14f), Offset(gx, gy), Size(2.1f, 2.1f))
                    }
                    gy += step
                }
                gx += step
            }
        }

        // TRUE SATIN SILK WAVES — sculpted curved S-ribbons with dark valleys & glossy crests
        GlassEffect.SATIN_SILK -> {
            for (i in 0..3) {
                val yo = h * (i * 0.28f - 0.06f)
                val band = Path().apply {
                    moveTo(0f, yo)
                    cubicTo(w * 0.30f, yo + h * 0.30f, w * 0.70f, yo - h * 0.24f, w, yo + h * 0.18f)
                    lineTo(w, yo + h * 0.40f)
                    cubicTo(w * 0.70f, yo - h * 0.02f, w * 0.30f, yo + h * 0.50f, 0f, yo + h * 0.22f)
                    close()
                }
                drawPath(
                    band,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = if (i % 2 == 0) 0.24f else 0.14f), Color.Black.copy(alpha = 0.20f)))
                )
            }
        }

        // TRUE SOFT CLAY NEUMORPHISM — solid opaque tactile cushion
        GlassEffect.NEUMORPHIC -> {
            drawRoundRect(
                Brush.linearGradient(
                    listOf(
                        if (isLight) Color(0xFFF3F6FB) else Color(0xFF283044),
                        if (isLight) Color(0xFFD5DDE9) else Color(0xFF141824)
                    ),
                    start = Offset(0f, 0f), end = Offset(w, h)
                ),
                cornerRadius = cr
            )
        }

        // TRUE CHISELED 3D PRISM — 4-plane trapezoid faceted slab
        GlassEffect.BEVEL_3D -> {
            val bevel = (minOf(w, h) * 0.14f).coerceIn(8f, 18f)
            // Top facet (brightest)
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w - bevel, bevel); lineTo(bevel, bevel); close() }, Color.White.copy(alpha = 0.36f))
            // Left facet (medium bright)
            drawPath(Path().apply { moveTo(0f, 0f); lineTo(bevel, bevel); lineTo(bevel, h - bevel); lineTo(0f, h); close() }, Color.White.copy(alpha = 0.18f))
            // Right facet (shaded)
            drawPath(Path().apply { moveTo(w, 0f); lineTo(w, h); lineTo(w - bevel, h - bevel); lineTo(w - bevel, bevel); close() }, Color.Black.copy(alpha = 0.28f))
            // Bottom facet (darkest)
            drawPath(Path().apply { moveTo(0f, h); lineTo(bevel, h - bevel); lineTo(w - bevel, h - bevel); lineTo(w, h); close() }, Color.Black.copy(alpha = 0.44f))
        }

        // TRUE NEON LED TUBE
        GlassEffect.GLOW_AURA -> {
            drawRoundRect(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), Color(0xFF070A12).copy(alpha = 0.85f)), Offset(w * 0.5f, h * 0.5f), maxOf(w, h) * 0.72f),
                cornerRadius = cr
            )
        }

        // TRUE HOLOGRAPHIC IRIDESCENT FOIL
        GlassEffect.GRADIENT_PRISM -> {
            drawRoundRect(
                Brush.linearGradient(
                    0.0f to accent.copy(alpha = 0.44f),
                    0.35f to Color(0xFF7C3AED).copy(alpha = 0.40f),
                    0.68f to Color(0xFFFF4D8D).copy(alpha = 0.36f),
                    1.0f to Color(0xFF38BDF8).copy(alpha = 0.42f),
                    start = Offset(0f, 0f), end = Offset(w, h)
                ),
                cornerRadius = cr
            )
            // Fine diagonal holographic stripes
            var sx = -h
            while (sx < w + h) {
                drawLine(Color.White.copy(alpha = 0.10f), Offset(sx, 0f), Offset(sx + h * 0.55f, h), strokeWidth = 3f)
                sx += 22f
            }
        }
    }

    // Optional extra micro-grain when user toggles Frost Grain
    if (frostGrain && effect != GlassEffect.FROSTED_BLOOM) {
        val step = 12f
        var x = 5f
        while (x < w) {
            var y = 5f
            while (y < h) {
                val hash = (((x.toInt() * 73856093) xor (y.toInt() * 19349663)) and 255) / 255f
                if (hash > 0.5f) drawCircle(Color.White.copy(alpha = 0.08f), 1.1f, Offset(x, y))
                y += step
            }
            x += step
        }
    }

    if (shimmerPhase > 0f) {
        val sx = -w * 0.4f + shimmerPhase * (w * 1.8f)
        drawRect(
            brush = Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.13f), Color.Transparent),
                start = Offset(sx, 0f),
                end = Offset(sx + w * 0.32f, h * 0.65f)
            )
        )
    }
}

/** Draws crisp outer RIM, specular bevels & edge flares OVER content! */
private fun DrawScope.drawSurfaceRimOverlay(
    style: GlassStyle,
    effect: GlassEffect,
    metal: MetalFinish,
    accent: Color,
    isLight: Boolean,
    radiusPx: Float,
    forceSolid: Boolean,
    edgeFlares: Boolean,
    innerShadow: Boolean
) {
    if (forceSolid) return
    val w = size.width
    val h = size.height
    val cr = CornerRadius(radiusPx, radiusPx)

    if (style == GlassStyle.METAL) {
        val hi = Color(metal.highlightHex)
        val sh = Color(metal.shadowHex)
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (metal.isLight) 0.90f else 0.42f), hi.copy(alpha = 0.25f), sh)),
            cornerRadius = cr, style = Stroke(width = 2.6f)
        )
        drawRoundRect(
            color = Color.Black.copy(alpha = if (metal.isLight) 0.18f else 0.45f),
            topLeft = Offset(2.5f, 2.5f),
            size = Size((w - 5f).coerceAtLeast(1f), (h - 5f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((radiusPx - 2.5f).coerceAtLeast(2f)),
            style = Stroke(width = 1.0f)
        )
        return
    }

    if (style == GlassStyle.SOLID) {
        drawRoundRect(color = if (isLight) Color(0xFF0F172A).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.14f), cornerRadius = cr, style = Stroke(width = 1.5f))
        return
    }

    when (effect) {
        GlassEffect.LIQUID_CLEAR -> {
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.92f), accent.copy(alpha = 0.45f), Color.White.copy(alpha = 0.80f))),
                cornerRadius = cr, style = Stroke(width = 2.8f)
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.30f),
                topLeft = Offset(4f, 4f),
                size = Size((w - 8f).coerceAtLeast(1f), (h - 8f).coerceAtLeast(1f)),
                cornerRadius = CornerRadius((radiusPx - 4f).coerceAtLeast(2f)),
                style = Stroke(width = 1.4f)
            )
        }
        GlassEffect.SMOKED_MIRROR -> {
            drawRoundRect(color = Color.White.copy(alpha = 0.48f), cornerRadius = cr, style = Stroke(width = 2.0f))
            val flareR = (minOf(w, h) * 0.28f).coerceIn(16f, 62f)
            listOf(Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), Offset(0f, h * 0.5f), Offset(w, h * 0.5f)).forEach { pt ->
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), Color.Transparent), pt, flareR), flareR, pt)
            }
        }
        GlassEffect.FROSTED_BLOOM -> {
            drawRoundRect(color = Color.White.copy(alpha = 0.52f), cornerRadius = cr, style = Stroke(width = 1.8f))
        }
        GlassEffect.SATIN_SILK -> {
            drawRoundRect(color = Color.White.copy(alpha = 0.34f), cornerRadius = cr, style = Stroke(width = 1.8f))
        }
        GlassEffect.NEUMORPHIC -> {
            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(alpha = if (isLight) 0.95f else 0.32f), Color.Transparent, Color.Black.copy(alpha = if (isLight) 0.24f else 0.62f)),
                    start = Offset(0f, 0f), end = Offset(w, h)
                ),
                cornerRadius = cr, style = Stroke(width = 4.6f)
            )
        }
        GlassEffect.BEVEL_3D -> {
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent, Color.Black.copy(alpha = 0.72f))),
                cornerRadius = cr, style = Stroke(width = 3.2f)
            )
        }
        GlassEffect.GLOW_AURA -> {
            drawRoundRect(color = accent.copy(alpha = 0.42f), cornerRadius = cr, style = Stroke(width = 8.5f))
            drawRoundRect(color = accent, cornerRadius = cr, style = Stroke(width = 2.6f))
            drawRoundRect(color = Color.White.copy(alpha = 0.85f), cornerRadius = cr, style = Stroke(width = 1.0f))
        }
        GlassEffect.GRADIENT_PRISM -> {
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.72f), accent, Color(0xFFFF4D8D))),
                cornerRadius = cr, style = Stroke(width = 2.2f)
            )
        }
    }

    if (innerShadow) {
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent, Color.White.copy(alpha = 0.14f))),
            topLeft = Offset(2f, 2f),
            size = Size((w - 4f).coerceAtLeast(1f), (h - 4f).coerceAtLeast(1f)),
            cornerRadius = cr,
            style = Stroke(width = 6.5f)
        )
    }

    if (edgeFlares && effect != GlassEffect.SMOKED_MIRROR && style != GlassStyle.SOLID) {
        val fPt = Offset(w * 0.22f, 0f)
        val fr = (minOf(w, h) * 0.24f).coerceIn(14f, 44f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.62f), Color.Transparent), fPt, fr), fr, fPt)
    }
}

/** Public mini-swatch renderer used by the Slide-by-Slide Customization Studio! */
@Composable
fun SurfacePreviewCanvas(
    style: GlassStyle,
    effect: GlassEffect,
    metal: MetalFinish,
    accent: Color,
    isLight: Boolean,
    radius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val bgBase = when (style) {
        GlassStyle.METAL -> Color(metal.baseHex)
        GlassStyle.SOLID -> if (isLight) Color(0xFFF6F8FC) else Color(0xFF0E1320)
        GlassStyle.ULTRA -> if (isLight) Color.White.copy(alpha = 0.26f) else Color(0xFF0C1D30).copy(alpha = 0.34f)
        GlassStyle.FROSTED -> if (isLight) Color.White.copy(alpha = 0.62f) else Color(0xFF182436).copy(alpha = 0.72f)
    }
    Canvas(modifier = modifier.clip(RoundedCornerShape(radius)).background(bgBase)) {
        val rpx = radius.toPx()
        drawSurfaceUnderlay(style, effect, metal, accent, isLight, rpx, false, effect == GlassEffect.FROSTED_BLOOM, 0f)
        drawSurfaceRimOverlay(style, effect, metal, accent, isLight, rpx, false, true, false)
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
    val glowShadowColor = if (!forceSolid && tokens.glassStyle != GlassStyle.METAL && tokens.glassEffect == GlassEffect.GLOW_AURA) tokens.accent else Color.Black
    val shimmer = if (!forceSolid && popup && tokens.shimmerSweep && tokens.animIntensity > 0 && tokens.glassStyle != GlassStyle.SOLID) {
        val inf = rememberInfiniteTransition(label = "cardShimmer")
        val v by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "sx")
        v
    } else 0f

    Column(
        modifier = modifier
            .then(
                if ((popup || forceSolid || tokens.glassStyle == GlassStyle.METAL || tokens.glassEffect == GlassEffect.NEUMORPHIC || tokens.glassEffect == GlassEffect.GLOW_AURA) && tokens.cardShadow > 0.dp) {
                    Modifier.shadow(tokens.cardShadow, shape, ambientColor = glowShadowColor, spotColor = glowShadowColor)
                } else Modifier
            )
            .clip(shape)
            .background(bgColor)
            .drawWithContent {
                val rpx = radius.toPx()
                drawSurfaceUnderlay(
                    tokens.glassStyle, tokens.glassEffect, tokens.metalFinish, tokens.accent,
                    tokens.isLight, rpx, forceSolid, tokens.frostGrain, shimmer
                )
                drawContent()
                drawSurfaceRimOverlay(
                    tokens.glassStyle, tokens.glassEffect, tokens.metalFinish, tokens.accent,
                    tokens.isLight, rpx, forceSolid, tokens.edgeFlares, tokens.innerShadow
                )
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
