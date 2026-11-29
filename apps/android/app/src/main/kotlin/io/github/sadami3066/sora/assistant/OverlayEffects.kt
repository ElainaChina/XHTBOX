package io.github.sadami3066.sora.assistant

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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.design.DdThemeVisualFamily
import io.github.sadami3066.sora.design.LocalDdMotionEnabled
import io.github.sadami3066.sora.design.LocalDdThemeVisualFamily
import io.github.sadami3066.sora.design.SoraColors
import io.github.sadami3066.sora.design.soraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

private const val GLOW_ENTRY_BOOST = 0.85f
private const val GLOW_PULSE_BOOST = 0.92f
private const val GLOW_ALPHA_SWING = 0.22f
private const val GLOW_SCALE_SWING = 0.13f
private const val GLOW_DRIFT_X = 0.052f
private const val GLOW_DRIFT_Y = 0.068f
private const val GLOW_ANGLE_SWING = 12f
private const val GLOW_AMBIENT_DARK = 0.58f
private const val GLOW_AMBIENT_LIGHT = 0.82f
private const val HALO_INTENSITY_DARK = 0.84f
private const val HALO_INTENSITY_LIGHT = 0.72f
private const val HALO_CARD_ALPHA_DARK = 0.92f
private const val HALO_CARD_ALPHA_LIGHT = 0.96f

private const val UPWELL_LAYERS = 3
private const val UPWELL_BASE_Y = 1.06f
private const val UPWELL_STEP_Y = 0.055f
private const val UPWELL_TRAVEL_Y = 0.48f
private const val UPWELL_FADE_POWER = 1.32f
private const val WASH_ALPHA_DARK = 0.20f
private const val WASH_ALPHA_LIGHT = 0.24f

private const val NEBULA_AMBIENT_DARK = 0.26f
private const val NEBULA_AMBIENT_LIGHT = 0.24f
private const val NEBULA_ACTIVITY_DARK = 0.56f
private const val NEBULA_ACTIVITY_LIGHT = 0.48f
private const val NEBULA_REPLY_DARK = 0.32f
private const val NEBULA_REPLY_LIGHT = 0.28f
private const val NEBULA_START_DARK = 0.28f
private const val NEBULA_START_LIGHT = 0.25f
private const val NEBULA_ENTRY_DARK = 0.44f
private const val NEBULA_ENTRY_LIGHT = 0.40f
private const val NEBULA_DRIFT_X = 0.038f
private const val NEBULA_DRIFT_Y = 0.032f

private const val HOTSPOT_FROM_Y = 1.06f
private const val HOTSPOT_TO_Y = -0.06f
private const val HOTSPOT_HALF_HEIGHT = 0.17f
private const val HOTSPOT_CORNER_HALF_WIDTH = 0.44f
private const val HOTSPOT_CORNER_HALF_HEIGHT = 0.15f
private const val HOTSPOT_BOTTOM_POWER = 1.6f
private const val HOTSPOT_TOP_POWER = 1.6f
private const val HOTSPOT_PEAK_DARK = 0.54f
private const val HOTSPOT_PEAK_LIGHT = 0.48f

private const val MIN_ALPHA = 0.002f

private val TwoPi = (2.0 * PI).toFloat()
private val HaloBleed = 54.dp
private val HaloShape = RoundedCornerShape(28.dp)
private val HotspotWidth = 104.dp

private val UpwellX = floatArrayOf(0f, -0.24f, 0.24f)
private val UpwellHalfWidth = floatArrayOf(0.98f, 0.76f, 0.76f)
private val UpwellHalfHeight = floatArrayOf(0.38f, 0.29f, 0.29f)
private val UpwellAlphaDark = floatArrayOf(0.58f, 0.44f, 0.40f)
private val UpwellAlphaLight = floatArrayOf(0.50f, 0.38f, 0.34f)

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
    colors: SoraColors,
): OverlayGlowPalette {
    val dark = colors.dark
    return when (family) {
        DdThemeVisualFamily.SORA -> if (dark) {
            // 星空 — Celestial sky aurora + iris nebula + starlight
            OverlayGlowPalette(
                primary = Color(0xFF38BDF8),
                secondary = Color(0xFF818CF8),
                highlight = Color(0xFFE0F2FE),
                rimTop = Color(0xFFE0F2FE),
                rimMid = Color(0xFF818CF8),
                rimBottom = Color(0xFF38BDF8),
                shadowAmbient = Color(0xFF060B1A),
                shadowSpot = Color(0x5E38BDF8),
                scrimTint = Color(0xFF050915),
            )
        } else {
            // 白云 — Pure pearl-white cumulus cloud glow + crisp crystal sky-blue rim (ZERO yellow!)
            OverlayGlowPalette(
                primary = Color(0xFFFFFFFF),
                secondary = Color(0xFFBFDBFE),
                highlight = Color(0xFF60A5FA),
                rimTop = Color(0xFFFFFFFF),
                rimMid = Color(0xFFDBEAFE),
                rimBottom = Color(0xFF3B82F6),
                shadowAmbient = Color(0x24141A24),
                shadowSpot = Color(0x453B82F6),
                scrimTint = Color(0xFF141B29),
            )
        }

        DdThemeVisualFamily.MONO -> if (dark) {
            // Minimal Dark — Moonlit architectural silver & graphite glow
            OverlayGlowPalette(
                primary = Color(0xFFE4E4EA),
                secondary = Color(0xFFA1A1AA),
                highlight = Color(0xFFFFFFFF),
                rimTop = Color(0xFFFFFFFF),
                rimMid = Color(0xFFD4D4D8),
                rimBottom = Color(0xFFA1A1AA),
                shadowAmbient = Color(0xFF050507),
                shadowSpot = Color(0x40E4E4EA),
                scrimTint = Color(0xFF070709),
            )
        } else {
            // Minimal Light — Pure pearl & cool slate architectural light veil
            OverlayGlowPalette(
                primary = Color(0xFFFFFFFF),
                secondary = Color(0xFFD4D4DC),
                highlight = Color(0xFFF4F4F6),
                rimTop = Color(0xFFFFFFFF),
                rimMid = Color(0xFFE4E4EA),
                rimBottom = Color(0xFFA1A1AA),
                shadowAmbient = Color(0x24141416),
                shadowSpot = Color(0x3371717A),
                scrimTint = Color(0xFF141418),
            )
        }

        DdThemeVisualFamily.VIOLET -> if (dark) {
            // Tokyo Night Dark — Electric Tokyo blue + neon violet + Shinjuku magenta bloom
            OverlayGlowPalette(
                primary = Color(0xFF7AA2F7),
                secondary = Color(0xFFBB9AF7),
                highlight = Color(0xFFF7768E),
                rimTop = Color(0xFFF5D0FE),
                rimMid = Color(0xFFBB9AF7),
                rimBottom = Color(0xFF7AA2F7),
                shadowAmbient = Color(0xFF0B0718),
                shadowSpot = Color(0x5EBB9AF7),
                scrimTint = Color(0xFF0A0B17),
            )
        } else {
            // Tokyo Night Light — Cool indigo twilight + sakura blush dawn mist
            OverlayGlowPalette(
                primary = Color(0xFF818CF8),
                secondary = Color(0xFFF472B6),
                highlight = Color(0xFFC7D2FE),
                rimTop = Color(0xFFE0E7FF),
                rimMid = Color(0xFFC084FC),
                rimBottom = Color(0xFF6366F1),
                shadowAmbient = Color(0x24312E81),
                shadowSpot = Color(0x45818CF8),
                scrimTint = Color(0xFF151428),
            )
        }

        DdThemeVisualFamily.OCEAN -> if (dark) {
            // Oceanic Dark — Bioluminescent aqua + abyssal ocean cyan + seafoam
            OverlayGlowPalette(
                primary = Color(0xFF2DD4BF),
                secondary = Color(0xFF0EA5E9),
                highlight = Color(0xFFCCFBF1),
                rimTop = Color(0xFFCCFBF1),
                rimMid = Color(0xFF2DD4BF),
                rimBottom = Color(0xFF0284C7),
                shadowAmbient = Color(0xFF04131E),
                shadowSpot = Color(0x5E2DD4BF),
                scrimTint = Color(0xFF041019),
            )
        } else {
            // Oceanic Light — Sunlit coastal reef aquamarine + clear sea-glass cyan
            OverlayGlowPalette(
                primary = Color(0xFF5EEAD4),
                secondary = Color(0xFF38BDF8),
                highlight = Color(0xFFCCFBF1),
                rimTop = Color(0xFFE0F2FE),
                rimMid = Color(0xFF2DD4BF),
                rimBottom = Color(0xFF0D9488),
                shadowAmbient = Color(0x240C4A6E),
                shadowSpot = Color(0x4514B8A6),
                scrimTint = Color(0xFF081D24),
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
        alpha = 0.66f,
        phase = 0.00f,
        periodX = 6.4f,
        periodY = 5.2f,
        periodScale = 7.0f,
        periodAngle = 6.8f,
        idleBias = 1.45f,
    ),
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = 0.68f,
        centerY = 1.01f,
        halfWidth = 0.58f,
        halfHeight = 0.17f,
        angle = 9f,
        alpha = 0.62f,
        phase = 0.32f,
        periodX = 5.9f,
        periodY = 6.5f,
        periodScale = 6.4f,
        periodAngle = 7.2f,
        idleBias = 1.45f,
    ),
    // Bottom-left & bottom-right soft corner wings
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 0.02f,
        centerY = 0.85f,
        halfWidth = 0.32f,
        halfHeight = 0.27f,
        angle = 22f,
        alpha = 0.50f,
        phase = 0.15f,
        periodX = 7.1f,
        periodY = 5.7f,
        periodScale = 6.8f,
        periodAngle = 6.0f,
        idleBias = 1.05f,
    ),
    AuroraLobe(
        colorSelector = { it.primary },
        centerX = 0.98f,
        centerY = 0.83f,
        halfWidth = 0.32f,
        halfHeight = 0.27f,
        angle = -22f,
        alpha = 0.50f,
        phase = 0.55f,
        periodX = 6.7f,
        periodY = 6.1f,
        periodScale = 7.3f,
        periodAngle = 5.8f,
        idleBias = 1.05f,
    ),
    // Mid-left & mid-right organic aurora ribbons (visible on summon + rich when active)
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = -0.02f,
        centerY = 0.44f,
        halfWidth = 0.22f,
        halfHeight = 0.34f,
        angle = 8f,
        alpha = 0.44f,
        phase = 0.42f,
        periodX = 5.4f,
        periodY = 7.2f,
        periodScale = 6.1f,
        periodAngle = 6.5f,
        idleBias = 0.55f,
    ),
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 1.02f,
        centerY = 0.40f,
        halfWidth = 0.22f,
        halfHeight = 0.34f,
        angle = -8f,
        alpha = 0.44f,
        phase = 0.78f,
        periodX = 5.8f,
        periodY = 6.9f,
        periodScale = 6.5f,
        periodAngle = 6.3f,
        idleBias = 0.55f,
    ),
    // Top-left & top-right subtle crown mist
    AuroraLobe(
        colorSelector = { it.highlight },
        centerX = 0.18f,
        centerY = -0.01f,
        halfWidth = 0.46f,
        halfHeight = 0.14f,
        angle = -10f,
        alpha = 0.38f,
        phase = 0.63f,
        periodX = 7.4f,
        periodY = 5.8f,
        periodScale = 7.1f,
        periodAngle = 6.6f,
        idleBias = 0.42f,
    ),
    AuroraLobe(
        colorSelector = { it.secondary },
        centerX = 0.82f,
        centerY = -0.01f,
        halfWidth = 0.46f,
        halfHeight = 0.14f,
        angle = 10f,
        alpha = 0.38f,
        phase = 0.91f,
        periodX = 6.9f,
        periodY = 6.2f,
        periodScale = 6.7f,
        periodAngle = 7.0f,
        idleBias = 0.42f,
    ),
)

private data class OverlaySparkSpec(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val phase: Float,
    val speed: Float,
    val glint: Boolean = false,
)

private val OverlayPerimeterSparks = listOf(
    OverlaySparkSpec(0.08f, 0.10f, 1.5f, 0.05f, 0.32f, glint = true),
    OverlaySparkSpec(0.22f, 0.06f, 1.1f, 0.28f, 0.26f),
    OverlaySparkSpec(0.76f, 0.07f, 1.6f, 0.51f, 0.34f, glint = true),
    OverlaySparkSpec(0.92f, 0.13f, 1.2f, 0.74f, 0.29f),
    OverlaySparkSpec(0.06f, 0.34f, 1.1f, 0.19f, 0.27f),
    OverlaySparkSpec(0.94f, 0.38f, 1.4f, 0.62f, 0.31f, glint = true),
    OverlaySparkSpec(0.09f, 0.64f, 1.3f, 0.41f, 0.28f),
    OverlaySparkSpec(0.91f, 0.68f, 1.2f, 0.83f, 0.30f),
    OverlaySparkSpec(0.14f, 0.86f, 1.5f, 0.12f, 0.35f, glint = true),
    OverlaySparkSpec(0.32f, 0.93f, 1.1f, 0.56f, 0.25f),
    OverlaySparkSpec(0.68f, 0.92f, 1.3f, 0.37f, 0.33f),
    OverlaySparkSpec(0.87f, 0.85f, 1.6f, 0.91f, 0.36f, glint = true),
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
    val colors = soraColors()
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
    val colors = soraColors()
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
                        family = family,
                        palette = palette,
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
    family: DdThemeVisualFamily,
    palette: OverlayGlowPalette,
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

    // Layer 3: Theme-specific luminous motif layer (pure soft glow & perimeter sparkles, zero hard edges)
    drawOverlayThemeMotif(
        family = family,
        palette = palette,
        dark = dark,
        motionEnabled = motionEnabled,
        time = effectiveTime,
        intensity = (ambientBase + activeBoost * 0.85f).coerceIn(0f, 1f),
    )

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

private fun DrawScope.drawOverlayThemeMotif(
    family: DdThemeVisualFamily,
    palette: OverlayGlowPalette,
    dark: Boolean,
    motionEnabled: Boolean,
    time: Float,
    intensity: Float,
) {
    if (intensity <= MIN_ALPHA) return
    val w = size.width
    val h = size.height
    when (family) {
        DdThemeVisualFamily.SORA -> if (dark) {
            // 星空 — Delicately twinkling perimeter constellations
            drawOverlaySparks(
                w = w,
                h = h,
                time = time,
                motionEnabled = motionEnabled,
                intensity = intensity,
                baseColor = Color(0xFFDCE8FF),
                glintColor = Color(0xFFE0F2FE),
                driftUpward = false,
            )
        } else {
            // 白云 — Pure luminous pearl-white cumulus billows drifting along bottom & sky edges (ZERO yellow)
            val driftX = if (motionEnabled) sin(time * 0.42f) * w * 0.04f else 0f
            val driftY = if (motionEnabled) cos(time * 0.34f) * h * 0.015f else 0f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.54f * intensity).coerceIn(0f, 0.62f)),
                        Color(0xFFE0EEFF).copy(alpha = (0.24f * intensity).coerceIn(0f, 0.30f)),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.24f + driftX, h * 0.96f + driftY),
                    radius = w * 0.64f,
                ),
                center = Offset(w * 0.24f + driftX, h * 0.96f + driftY),
                radius = w * 0.64f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.50f * intensity).coerceIn(0f, 0.58f)),
                        Color(0xFFBFDBFE).copy(alpha = (0.20f * intensity).coerceIn(0f, 0.26f)),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.78f - driftX * 0.8f, h * 0.95f - driftY),
                    radius = w * 0.60f,
                ),
                center = Offset(w * 0.78f - driftX * 0.8f, h * 0.95f - driftY),
                radius = w * 0.60f,
            )
        }

        DdThemeVisualFamily.OCEAN -> {
            // Oceanic — Bioluminescent plankton motes (dark) or sunlit aqua glints (light)
            drawOverlaySparks(
                w = w,
                h = h,
                time = time,
                motionEnabled = motionEnabled,
                intensity = if (dark) intensity else intensity * 0.65f,
                baseColor = if (dark) Color(0xFF5EEAD4) else Color(0xFFCCFBF1),
                glintColor = if (dark) Color(0xFFCCFBF1) else Color.White,
                driftUpward = true,
            )
        }

        DdThemeVisualFamily.VIOLET -> if (dark) {
            // Tokyo Night Dark — Distant neon twilight bokeh glints
            drawOverlaySparks(
                w = w,
                h = h,
                time = time,
                motionEnabled = motionEnabled,
                intensity = intensity * 0.92f,
                baseColor = Color(0xFFBB9AF7),
                glintColor = Color(0xFFF7768E),
                driftUpward = false,
            )
        } else {
            // Tokyo Night Light — Soft sakura & lavender twilight veil at upper corners
            val sway = if (motionEnabled) sin(time * 0.38f) * w * 0.03f else 0f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.secondary.copy(alpha = (0.24f * intensity).coerceIn(0f, 0.30f)),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.86f + sway, h * 0.08f),
                    radius = w * 0.52f,
                ),
                center = Offset(w * 0.86f + sway, h * 0.08f),
                radius = w * 0.52f,
            )
        }

        // Minimal (MONO) & others stay pure architectural glow without particle noise
        DdThemeVisualFamily.MONO, DdThemeVisualFamily.WARM, DdThemeVisualFamily.CUSTOM -> Unit
    }
}

private fun DrawScope.drawOverlaySparks(
    w: Float,
    h: Float,
    time: Float,
    motionEnabled: Boolean,
    intensity: Float,
    baseColor: Color,
    glintColor: Color,
    driftUpward: Boolean,
) {
    val boost = (0.45f + intensity * 0.75f).coerceIn(0f, 1.15f)
    OverlayPerimeterSparks.forEach { spark ->
        val wave = if (motionEnabled) {
            (sin(time * spark.speed * TwoPi + spark.phase * TwoPi) * 0.5f + 0.5f)
        } else {
            0.55f
        }
        val yShift = if (driftUpward && motionEnabled) {
            -sin(time * 0.22f + spark.phase * TwoPi) * h * 0.018f
        } else {
            0f
        }
        val cx = w * spark.x
        val cy = h * spark.y + yShift
        val r = spark.radiusDp.dp.toPx() * (0.80f + 0.35f * wave)
        val alpha = ((if (spark.glint) 0.28f else 0.16f) + wave * (if (spark.glint) 0.54f else 0.34f)) * boost
        val color = if (spark.glint) glintColor else baseColor
        drawCircle(
            color = color.copy(alpha = alpha.coerceIn(0f, 0.92f)),
            radius = r,
            center = Offset(cx, cy),
        )
        if (spark.glint) {
            val ray = r * 3.2f
            val rayAlpha = (alpha * 0.56f).coerceIn(0f, 0.65f)
            drawLine(
                color = color.copy(alpha = rayAlpha),
                start = Offset(cx - ray, cy),
                end = Offset(cx + ray, cy),
                strokeWidth = 0.9.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = color.copy(alpha = rayAlpha),
                start = Offset(cx, cy - ray),
                end = Offset(cx, cy + ray),
                strokeWidth = 0.9.dp.toPx(),
                cap = StrokeCap.Round,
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
