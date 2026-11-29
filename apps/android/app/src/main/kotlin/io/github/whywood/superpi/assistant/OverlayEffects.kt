package io.github.whywood.superpi.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.whywood.superpi.design.DdThemeVisualFamily
import io.github.whywood.superpi.design.LocalDdMotionEnabled
import io.github.whywood.superpi.design.LocalDdThemeVisualFamily
import io.github.whywood.superpi.design.SuperPIColors
import io.github.whywood.superpi.design.superPiColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

private const val GLOW_ENTRY_BOOST = 0.78f
private const val GLOW_PULSE_BOOST = 0.85f
private const val GLOW_ALPHA_SWING = 0.20f
private const val GLOW_SCALE_SWING = 0.11f
private const val GLOW_DRIFT_X = 0.045f
private const val GLOW_DRIFT_Y = 0.060f
private const val GLOW_ANGLE_SWING = 10f
private const val GLOW_AMBIENT_DARK = 0.42f
private const val GLOW_AMBIENT_LIGHT = 0.72f
private const val HALO_INTENSITY_DARK = 0.62f
private const val HALO_INTENSITY_LIGHT = 0.48f
private const val HALO_CARD_ALPHA_DARK = 0.92f
private const val HALO_CARD_ALPHA_LIGHT = 0.97f

private const val UPWELL_LAYERS = 3
private const val UPWELL_BASE_Y = 1.06f
private const val UPWELL_STEP_Y = 0.055f
private const val UPWELL_TRAVEL_Y = 0.46f
private const val UPWELL_FADE_POWER = 1.40f
private const val WASH_ALPHA_DARK = 0.10f
private const val WASH_ALPHA_LIGHT = 0.14f

private const val NEBULA_AMBIENT_DARK = 0.08f
private const val NEBULA_AMBIENT_LIGHT = 0.06f
private const val NEBULA_ACTIVITY_DARK = 0.56f
private const val NEBULA_ACTIVITY_LIGHT = 0.48f
private const val NEBULA_REPLY_DARK = 0.28f
private const val NEBULA_REPLY_LIGHT = 0.24f
private const val NEBULA_START_DARK = 0.24f
private const val NEBULA_START_LIGHT = 0.22f
private const val NEBULA_ENTRY_DARK = 0.36f
private const val NEBULA_ENTRY_LIGHT = 0.34f
private const val NEBULA_DRIFT_X = 0.032f
private const val NEBULA_DRIFT_Y = 0.028f

private const val HOTSPOT_FROM_Y = 1.06f
private const val HOTSPOT_TO_Y = -0.06f
private const val HOTSPOT_HALF_HEIGHT = 0.16f
private const val HOTSPOT_CORNER_HALF_WIDTH = 0.42f
private const val HOTSPOT_CORNER_HALF_HEIGHT = 0.13f
private const val HOTSPOT_BOTTOM_POWER = 1.6f
private const val HOTSPOT_TOP_POWER = 1.6f
private const val HOTSPOT_PEAK_DARK = 0.46f
private const val HOTSPOT_PEAK_LIGHT = 0.40f

private const val MIN_ALPHA = 0.002f

private val TwoPi = (2.0 * PI).toFloat()
private val HaloBleed = 44.dp
private val HaloShape = RoundedCornerShape(28.dp)
private val HotspotWidth = 96.dp

private val UpwellX = floatArrayOf(0f, -0.22f, 0.22f)
private val UpwellHalfWidth = floatArrayOf(0.95f, 0.72f, 0.72f)
private val UpwellHalfHeight = floatArrayOf(0.34f, 0.26f, 0.26f)
private val UpwellAlphaDark = floatArrayOf(0.42f, 0.30f, 0.28f)
private val UpwellAlphaLight = floatArrayOf(0.34f, 0.24f, 0.22f)

@Immutable
internal data class OverlayGlowPalette(
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
    val rimTop: Color,
    val rimMid: Color,
    val rimBottom: Color,
    val shadowAmbient: Color,
    val shadowSpot: Color,
    val scrimTint: Color,
)

internal fun resolveOverlayGlowPalette(
    family: DdThemeVisualFamily,
    colors: SuperPIColors,
): OverlayGlowPalette {
    val dark = colors.dark
    return when (family) {
        DdThemeVisualFamily.MONO -> if (dark) {
            OverlayGlowPalette(
                primary = Color(0xFF60A5FA),
                secondary = Color(0xFF818CF8),
                highlight = Color(0xFFC4B5FD),
                rimTop = Color(0xFFE0F2FE),
                rimMid = Color(0xFF818CF8),
                rimBottom = Color(0xFF38BDF8),
                shadowAmbient = Color(0xFF070C1A),
                shadowSpot = Color(0x524F7CF7),
                scrimTint = Color(0xFF060913),
            )
        } else {
            OverlayGlowPalette(
                primary = Color(0xFF2563EB),
                secondary = Color(0xFF6366F1),
                highlight = Color(0xFF38BDF8),
                rimTop = Color(0xFF93C5FD),
                rimMid = Color(0xFF6366F1),
                rimBottom = Color(0xFF2563EB),
                shadowAmbient = Color(0x241D4ED8),
                shadowSpot = Color(0x3D38BDF8),
                scrimTint = Color(0xFF0C1426),
            )
        }

        DdThemeVisualFamily.VIOLET -> if (dark) {
            OverlayGlowPalette(
                primary = Color(0xFF7AA2F7),
                secondary = Color(0xFFA855F7),
                highlight = Color(0xFFE879F9),
                rimTop = Color(0xFFF5D0FE),
                rimMid = Color(0xFFA855F7),
                rimBottom = Color(0xFF7AA2F7),
                shadowAmbient = Color(0xFF0B0718),
                shadowSpot = Color(0x52A855F7),
                scrimTint = Color(0xFF090714),
            )
        } else {
            OverlayGlowPalette(
                primary = Color(0xFF4F46E5),
                secondary = Color(0xFF7C3AED),
                highlight = Color(0xFFC084FC),
                rimTop = Color(0xFFC4B5FD),
                rimMid = Color(0xFF7C3AED),
                rimBottom = Color(0xFF4F46E5),
                shadowAmbient = Color(0x244C1D95),
                shadowSpot = Color(0x3D8B5CF6),
                scrimTint = Color(0xFF140D24),
            )
        }

        DdThemeVisualFamily.OCEAN -> if (dark) {
            OverlayGlowPalette(
                primary = Color(0xFF38BDF8),
                secondary = Color(0xFF2DD4BF),
                highlight = Color(0xFF99F6E4),
                rimTop = Color(0xFFCCFBF1),
                rimMid = Color(0xFF2DD4BF),
                rimBottom = Color(0xFF0284C7),
                shadowAmbient = Color(0xFF04131E),
                shadowSpot = Color(0x520D9488),
                scrimTint = Color(0xFF04101A),
            )
        } else {
            OverlayGlowPalette(
                primary = Color(0xFF0284C7),
                secondary = Color(0xFF0D9488),
                highlight = Color(0xFF38BDF8),
                rimTop = Color(0xFF7DD3FC),
                rimMid = Color(0xFF0D9488),
                rimBottom = Color(0xFF0284C7),
                shadowAmbient = Color(0x240C4A6E),
                shadowSpot = Color(0x3D14B8A6),
                scrimTint = Color(0xFF081B26),
            )
        }

        DdThemeVisualFamily.WARM -> if (dark) {
            OverlayGlowPalette(
                primary = Color(0xFFF59E0B),
                secondary = Color(0xFFE8798E),
                highlight = Color(0xFFFDE68A),
                rimTop = Color(0xFFFEF3C7),
                rimMid = Color(0xFFE8798E),
                rimBottom = Color(0xFFF59E0B),
                shadowAmbient = Color(0xFF1A0E08),
                shadowSpot = Color(0x52D97706),
                scrimTint = Color(0xFF160D09),
            )
        } else {
            OverlayGlowPalette(
                primary = Color(0xFFD97706),
                secondary = Color(0xFFC25970),
                highlight = Color(0xFFF59E0B),
                rimTop = Color(0xFFFCD34D),
                rimMid = Color(0xFFC25970),
                rimBottom = Color(0xFFD97706),
                shadowAmbient = Color(0x2478350F),
                shadowSpot = Color(0x3DF59E0B),
                scrimTint = Color(0xFF1F140E),
            )
        }

        DdThemeVisualFamily.CUSTOM -> {
            val primary = colors.accent
            val secondary = lerp(primary, if (dark) Color(0xFF818CF8) else Color(0xFF3B82F6), 0.35f)
            val highlight = lerp(primary, Color.White, if (dark) 0.58f else 0.36f)
            OverlayGlowPalette(
                primary = primary,
                secondary = secondary,
                highlight = highlight,
                rimTop = highlight,
                rimMid = secondary,
                rimBottom = primary,
                shadowAmbient = lerp(primary, Color.Black, if (dark) 0.85f else 0.70f)
                    .copy(alpha = if (dark) 1f else 0.24f),
                shadowSpot = primary.copy(alpha = if (dark) 0.32f else 0.24f),
                scrimTint = lerp(primary, Color.Black, 0.90f),
            )
        }
    }
}

private class HotspotBrushes(
    val bottom: Brush,
    val top: Brush,
    val halfWidth: Float,
)

internal fun replyHotspotCenterFraction(sweep: Float): Float =
    HOTSPOT_FROM_Y + (HOTSPOT_TO_Y - HOTSPOT_FROM_Y) * sweep.coerceIn(0f, 1f)

internal fun replyBottomHotspotWeight(sweep: Float): Float =
    (1f - sweep.coerceIn(0f, 1f)).pow(HOTSPOT_BOTTOM_POWER)

internal fun replyTopHotspotWeight(sweep: Float): Float =
    sweep.coerceIn(0f, 1f).pow(HOTSPOT_TOP_POWER)

private class AuroraLobe(
    val colorSelector: (OverlayGlowPalette) -> Color,
    val centerX: Float,
    val centerY: Float,
    val halfWidth: Float,
    val halfHeight: Float,
    val angle: Float,
    val alpha: Float,
    val phase: Float,
    val periodX: Float,
    val periodY: Float,
    val periodScale: Float,
    val periodAngle: Float,
    val idleBias: Float = 1f,
)

private val PerimeterNebulaOrbs = listOf(
    // Bottom cradle pair
    AuroraLobe(
        colorSelector = { it.primary },
        centerX = 0.34f,
        centerY = 1.00f,
        halfWidth = 0.56f,
        halfHeight = 0.16f,
        angle = -8f,
        alpha = 0.58f,
        phase = 0.00f,
        periodX = 6.4f,
        periodY = 5.2f,
        periodScale = 7.0f,
        periodAngle = 6.8f,
        idleBias = 1.35f,
    ),
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = 0.68f,
        centerY = 1.01f,
        halfWidth = 0.54f,
        halfHeight = 0.15f,
        angle = 9f,
        alpha = 0.54f,
        phase = 0.32f,
        periodX = 5.9f,
        periodY = 6.5f,
        periodScale = 6.4f,
        periodAngle = 7.2f,
        idleBias = 1.35f,
    ),
    // Bottom-left & bottom-right soft corner wings
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 0.02f,
        centerY = 0.86f,
        halfWidth = 0.28f,
        halfHeight = 0.24f,
        angle = 22f,
        alpha = 0.42f,
        phase = 0.15f,
        periodX = 7.1f,
        periodY = 5.7f,
        periodScale = 6.8f,
        periodAngle = 6.0f,
        idleBias = 0.85f,
    ),
    AuroraLobe(
        colorSelector = { it.primary },
        centerX = 0.98f,
        centerY = 0.84f,
        halfWidth = 0.28f,
        halfHeight = 0.24f,
        angle = -22f,
        alpha = 0.42f,
        phase = 0.55f,
        periodX = 6.7f,
        periodY = 6.1f,
        periodScale = 7.3f,
        periodAngle = 5.8f,
        idleBias = 0.85f,
    ),
    // Mid-left & mid-right organic aurora ribbons (active/entry glow)
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = -0.02f,
        centerY = 0.44f,
        halfWidth = 0.18f,
        halfHeight = 0.30f,
        angle = 8f,
        alpha = 0.36f,
        phase = 0.42f,
        periodX = 5.4f,
        periodY = 7.2f,
        periodScale = 6.1f,
        periodAngle = 6.5f,
        idleBias = 0.25f,
    ),
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 1.02f,
        centerY = 0.40f,
        halfWidth = 0.18f,
        halfHeight = 0.30f,
        angle = -8f,
        alpha = 0.36f,
        phase = 0.78f,
        periodX = 5.8f,
        periodY = 6.9f,
        periodScale = 6.5f,
        periodAngle = 6.3f,
        idleBias = 0.25f,
    ),
    // Top-left & top-right subtle crown mist
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 0.18f,
        centerY = -0.01f,
        halfWidth = 0.42f,
        halfHeight = 0.11f,
        angle = -10f,
        alpha = 0.30f,
        phase = 0.63f,
        periodX = 7.4f,
        periodY = 5.8f,
        periodScale = 7.1f,
        periodAngle = 6.6f,
        idleBias = 0.20f,
    ),
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = 0.82f,
        centerY = -0.01f,
        halfWidth = 0.42f,
        halfHeight = 0.11f,
        angle = 10f,
        alpha = 0.30f,
        phase = 0.91f,
        periodX = 6.9f,
        periodY = 6.2f,
        periodScale = 6.7f,
        periodAngle = 7.0f,
        idleBias = 0.20f,
    ),
)

private val ComposerAuroraLobes = listOf(
    AuroraLobe(
        colorSelector = { it.primary },
        centerX = 0.50f,
        centerY = 0.68f,
        halfWidth = 0.54f,
        halfHeight = 0.38f,
        angle = 0f,
        alpha = 0.52f,
        phase = 0.00f,
        periodX = 5.4f,
        periodY = 6.0f,
        periodScale = 6.8f,
        periodAngle = 5.8f,
    ),
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = 0.26f,
        centerY = 0.56f,
        halfWidth = 0.44f,
        halfHeight = 0.36f,
        angle = -14f,
        alpha = 0.48f,
        phase = 0.28f,
        periodX = 4.9f,
        periodY = 5.5f,
        periodScale = 6.1f,
        periodAngle = 5.3f,
    ),
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 0.74f,
        centerY = 0.54f,
        halfWidth = 0.44f,
        halfHeight = 0.36f,
        angle = 14f,
        alpha = 0.46f,
        phase = 0.61f,
        periodX = 5.7f,
        periodY = 4.8f,
        periodScale = 5.9f,
        periodAngle = 6.2f,
    ),
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 0.50f,
        centerY = 0.32f,
        halfWidth = 0.48f,
        halfHeight = 0.28f,
        angle = 0f,
        alpha = 0.34f,
        phase = 0.84f,
        periodX = 6.5f,
        periodY = 5.2f,
        periodScale = 6.4f,
        periodAngle = 4.9f,
    ),
)

@Composable
internal fun OverlayComposerCard(
    glow: OverlayGlow,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = superPiColors()
    val family = LocalDdThemeVisualFamily.current
    val motionEnabled = LocalDdMotionEnabled.current
    val dark = colors.dark
    val palette = remember(family, colors) { resolveOverlayGlowPalette(family, colors) }
    val sheenBrush = remember(palette, dark) {
        Brush.verticalGradient(
            colors = listOf(
                if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.32f),
                Color.Transparent,
                palette.primary.copy(alpha = if (dark) 0.06f else 0.04f),
            ),
        )
    }
    val cardColor = colors.composer.copy(
        alpha = if (dark) HALO_CARD_ALPHA_DARK else HALO_CARD_ALPHA_LIGHT,
    )

    Layout(
        modifier = modifier,
        content = {
            HaloLayer(
                palette = palette,
                dark = dark,
                motionEnabled = motionEnabled,
                glow = glow,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = if (dark) 14.dp else 16.dp,
                        shape = HaloShape,
                        clip = false,
                        ambientColor = palette.shadowAmbient,
                        spotColor = palette.shadowSpot,
                    )
                    .clip(HaloShape)
                    .background(cardColor)
                    .drawBehind { drawRect(brush = sheenBrush) },
                content = content,
            )
        },
    ) { measurables, constraints ->
        val card = measurables[1].measure(constraints)
        val bleed = HaloBleed.roundToPx()
        val halo = measurables[0].measure(
            Constraints.fixed(card.width + bleed * 2, card.height + bleed * 2),
        )
        layout(card.width, card.height) {
            halo.placeRelative(-bleed, -bleed)
            card.placeRelative(0, 0)
        }
    }
}

@Composable
internal fun OverlayScreenGlow(
    glow: OverlayGlow,
    modifier: Modifier = Modifier,
) {
    val colors = superPiColors()
    val family = LocalDdThemeVisualFamily.current
    val motionEnabled = LocalDdMotionEnabled.current
    val dark = colors.dark
    val palette = remember(family, colors) { resolveOverlayGlowPalette(family, colors) }
    Box(
        modifier.fillMaxSize().drawWithCache {
            if (size.width <= 0f || size.height <= 0f) {
                onDrawBehind { }
            } else {
                val height = size.height
                val radius = max(size.width, height)
                val upwellBrushes = listOf(
                    nebulaBrush(palette.primary, radius),
                    nebulaBrush(palette.secondary, radius),
                    nebulaBrush(palette.highlight, radius),
                )
                val washBrush = screenWashBrush(palette.primary, height)
                val orbBrushes = PerimeterNebulaOrbs.map { orb ->
                    nebulaBrush(orb.colorSelector(palette), radius)
                }
                val hotspots = HotspotBrushes(
                    bottom = nebulaBrush(palette.primary, radius),
                    top = nebulaBrush(palette.highlight, radius),
                    halfWidth = HotspotWidth.toPx() * 0.5f,
                )
                onDrawBehind {
                    drawScreenGlow(
                        upwellBrushes = upwellBrushes,
                        washBrush = washBrush,
                        orbBrushes = orbBrushes,
                        hotspots = hotspots,
                        radius = radius,
                        dark = dark,
                        motionEnabled = motionEnabled,
                        time = glow.time.value,
                        rise = glow.rise.value,
                        entry = glow.entry.value,
                        activity = glow.activity.value,
                        startPulse = glow.startPulse.value,
                        replyPulse = glow.replyPulse.value,
                        replySweep = glow.replySweep.value,
                    )
                }
            }
        },
    )
}

@Composable
private fun HaloLayer(
    palette: OverlayGlowPalette,
    dark: Boolean,
    motionEnabled: Boolean,
    glow: OverlayGlow,
) {
    Box(
        Modifier.drawWithCache {
            if (size.width <= 0f || size.height <= 0f) {
                onDrawBehind { }
            } else {
                val radius = max(size.width, size.height)
                val lobeBrushes = ComposerAuroraLobes.map { lobe ->
                    nebulaBrush(lobe.colorSelector(palette), radius)
                }
                onDrawBehind {
                    drawHalo(
                        lobeBrushes = lobeBrushes,
                        dark = dark,
                        motionEnabled = motionEnabled,
                        time = glow.time.value,
                        activity = glow.activity.value,
                        entry = glow.entry.value,
                        pulse = glow.startPulse.value,
                    )
                }
            }
        },
    )
}

private fun DrawScope.drawScreenGlow(
    upwellBrushes: List<Brush>,
    washBrush: Brush,
    orbBrushes: List<Brush>,
    hotspots: HotspotBrushes,
    radius: Float,
    dark: Boolean,
    motionEnabled: Boolean,
    time: Float,
    rise: Float,
    entry: Float,
    activity: Float,
    startPulse: Float,
    replyPulse: Float,
    replySweep: Float,
) {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return
    val effectiveTime = if (motionEnabled) time else 0f

    // Layer 1: Awakening horizon bloom (pure soft feathered nebula waves)
    val fade = (1f - rise).coerceIn(0f, 1f)
    val upwell = fade.pow(UPWELL_FADE_POWER)
    if (upwell > MIN_ALPHA) {
        val wash = fade.pow(1.3f) * (if (dark) WASH_ALPHA_DARK else WASH_ALPHA_LIGHT)
        if (wash > MIN_ALPHA) {
            drawRect(brush = washBrush, alpha = wash)
        }
        val alphas = if (dark) UpwellAlphaDark else UpwellAlphaLight
        for (index in 0 until UPWELL_LAYERS) {
            drawBlob(
                brush = upwellBrushes[index],
                radius = radius,
                centerX = width * (0.5f + UpwellX[index]),
                centerY = height * (UPWELL_BASE_Y + UPWELL_STEP_Y * index - UPWELL_TRAVEL_Y * rise),
                halfWidth = width * UpwellHalfWidth[index],
                halfHeight = height * UpwellHalfHeight[index],
                angle = 0f,
                alpha = upwell * alphas[index],
            )
        }
    }

    // Layer 2: Fluid perimeter nebula orbs (100% pure glow, zero hard strokes or rigid edge bands)
    val activeBoost = (
        activity * (if (dark) NEBULA_ACTIVITY_DARK else NEBULA_ACTIVITY_LIGHT) +
            replyPulse * (if (dark) NEBULA_REPLY_DARK else NEBULA_REPLY_LIGHT) +
            startPulse * (if (dark) NEBULA_START_DARK else NEBULA_START_LIGHT) +
            entry * (if (dark) NEBULA_ENTRY_DARK else NEBULA_ENTRY_LIGHT)
        ).coerceIn(0f, 1f)
    val ambientBase = if (dark) NEBULA_AMBIENT_DARK else NEBULA_AMBIENT_LIGHT

    PerimeterNebulaOrbs.forEachIndexed { index, orb ->
        val orbIntensity = (ambientBase * orb.idleBias + activeBoost).coerceIn(0f, 1f)
        if (orbIntensity > MIN_ALPHA) {
            val phase = orb.phase * TwoPi
            val wave = if (motionEnabled) sin(effectiveTime * TwoPi / orb.periodScale + phase) else 0f
            val driftX = if (motionEnabled) sin(effectiveTime * TwoPi / orb.periodX + phase) * width * NEBULA_DRIFT_X else 0f
            val driftY = if (motionEnabled) cos(effectiveTime * TwoPi / orb.periodY + phase + 0.9f * index) * height * NEBULA_DRIFT_Y else 0f
            val angleDelta = if (motionEnabled) GLOW_ANGLE_SWING * sin(effectiveTime * TwoPi / orb.periodAngle + phase) else 0f
            drawBlob(
                brush = orbBrushes[index],
                radius = radius,
                centerX = width * orb.centerX + driftX,
                centerY = height * orb.centerY + driftY,
                halfWidth = width * orb.halfWidth * (1f + GLOW_SCALE_SWING * wave),
                halfHeight = height * orb.halfHeight * (1f - 0.55f * GLOW_SCALE_SWING * wave),
                angle = orb.angle + angleDelta,
                alpha = orb.alpha * orbIntensity * (1f + GLOW_ALPHA_SWING * wave),
            )
        }
    }

    // Reply arrival twin starlight wings gliding upward along the side edges
    if (replyPulse > MIN_ALPHA) {
        val peak = if (dark) HOTSPOT_PEAK_DARK else HOTSPOT_PEAK_LIGHT
        val sideAlpha = replyPulse * peak
        val sweep = replySweep.coerceIn(0f, 1f)
        val centerY = height * replyHotspotCenterFraction(sweep)
        val halfHeight = height * HOTSPOT_HALF_HEIGHT
        val bottomTintAlpha = sideAlpha * (1f - sweep)
        val topTintAlpha = sideAlpha * sweep
        if (bottomTintAlpha > MIN_ALPHA) {
            drawBlob(hotspots.bottom, radius, 0f, centerY, hotspots.halfWidth, halfHeight, 0f, bottomTintAlpha)
            drawBlob(hotspots.bottom, radius, width, centerY, hotspots.halfWidth, halfHeight, 0f, bottomTintAlpha)
        }
        if (topTintAlpha > MIN_ALPHA) {
            drawBlob(hotspots.top, radius, 0f, centerY, hotspots.halfWidth, halfHeight, 0f, topTintAlpha)
            drawBlob(hotspots.top, radius, width, centerY, hotspots.halfWidth, halfHeight, 0f, topTintAlpha)
        }
        val bottomWeight = replyBottomHotspotWeight(sweep)
        if (bottomWeight > MIN_ALPHA) {
            drawBlob(
                brush = hotspots.bottom,
                radius = radius,
                centerX = width * 0.5f,
                centerY = height,
                halfWidth = width * HOTSPOT_CORNER_HALF_WIDTH,
                halfHeight = height * HOTSPOT_CORNER_HALF_HEIGHT,
                angle = 0f,
                alpha = sideAlpha * bottomWeight,
            )
        }
        val topWeight = replyTopHotspotWeight(sweep)
        if (topWeight > MIN_ALPHA) {
            drawBlob(
                brush = hotspots.top,
                radius = radius,
                centerX = width * 0.5f,
                centerY = 0f,
                halfWidth = width * HOTSPOT_CORNER_HALF_WIDTH,
                halfHeight = height * HOTSPOT_CORNER_HALF_HEIGHT,
                angle = 0f,
                alpha = sideAlpha * topWeight,
            )
        }
    }
}

private fun DrawScope.drawHalo(
    lobeBrushes: List<Brush>,
    dark: Boolean,
    motionEnabled: Boolean,
    time: Float,
    activity: Float,
    entry: Float,
    pulse: Float,
) {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return
    val ambient = if (dark) GLOW_AMBIENT_DARK else GLOW_AMBIENT_LIGHT
    val intensity = if (dark) HALO_INTENSITY_DARK else HALO_INTENSITY_LIGHT
    val level = intensity * (ambient + (1f - ambient) * activity) *
        (1f + GLOW_ENTRY_BOOST * entry) *
        (1f + GLOW_PULSE_BOOST * pulse)
    val radius = max(width, height)
    val effectiveTime = if (motionEnabled) time else 0f

    ComposerAuroraLobes.forEachIndexed { index, lobe ->
        val phase = lobe.phase * TwoPi
        val wave = if (motionEnabled) sin(effectiveTime * TwoPi / lobe.periodScale + phase) else 0f
        drawBlob(
            brush = lobeBrushes[index],
            radius = radius,
            centerX = width * lobe.centerX +
                sin(effectiveTime * TwoPi / lobe.periodX + phase) * width * GLOW_DRIFT_X,
            centerY = height * lobe.centerY +
                cos(effectiveTime * TwoPi / lobe.periodY + phase + 1.1f * index) * height * GLOW_DRIFT_Y,
            halfWidth = width * lobe.halfWidth * (1f + GLOW_SCALE_SWING * wave),
            halfHeight = height * lobe.halfHeight * (1f - GLOW_SCALE_SWING * 0.6f * wave),
            angle = lobe.angle + GLOW_ANGLE_SWING * sin(effectiveTime * TwoPi / lobe.periodAngle + phase),
            alpha = lobe.alpha * level * (1f + GLOW_ALPHA_SWING * wave),
        )
    }
}

private fun DrawScope.drawBlob(
    brush: Brush,
    radius: Float,
    centerX: Float,
    centerY: Float,
    halfWidth: Float,
    halfHeight: Float,
    angle: Float,
    alpha: Float,
) {
    if (alpha <= MIN_ALPHA || halfWidth <= 0f || halfHeight <= 0f) return
    withTransform({
        translate(centerX, centerY)
        rotate(angle, Offset.Zero)
        scale(halfWidth / radius, halfHeight / radius, Offset.Zero)
    }) {
        drawCircle(
            brush = brush,
            radius = radius,
            center = Offset.Zero,
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
}

private fun nebulaBrush(color: Color, radius: Float): Brush = Brush.radialGradient(
    *arrayOf(
        0f to color,
        0.25f to color.copy(alpha = 0.58f),
        0.52f to color.copy(alpha = 0.22f),
        0.78f to color.copy(alpha = 0.05f),
        1f to Color.Transparent,
    ),
    center = Offset.Zero,
    radius = radius,
)

private fun screenWashBrush(color: Color, height: Float): Brush = Brush.verticalGradient(
    *arrayOf(
        0f to Color.Transparent,
        0.58f to color.copy(alpha = 0.06f),
        0.86f to color.copy(alpha = 0.34f),
        1f to color,
    ),
    startY = 0f,
    endY = height,
)
