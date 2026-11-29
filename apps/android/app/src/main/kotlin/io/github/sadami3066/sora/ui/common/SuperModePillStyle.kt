package io.github.sadami3066.sora.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.design.DdThemeVisualFamily
import io.github.sadami3066.sora.design.SoraColors
import kotlin.math.PI
import kotlin.math.sin

internal data class SuperModePillStyle(
    val gradient: List<Color>,
    val glow: Color,
)

private data class SuperPillStar(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val phaseOffset: Float,
)

private val SUPER_PILL_STARS = listOf(
    SuperPillStar(0.14f, 0.24f, 1.15f, 0.00f),
    SuperPillStar(0.34f, 0.74f, 1.00f, 0.28f),
    SuperPillStar(0.68f, 0.22f, 1.25f, 0.54f),
    SuperPillStar(0.86f, 0.68f, 1.00f, 0.78f),
)

private val SUPER_SHIMMER_COLORS = listOf(
    Color.Transparent,
    Color.White.copy(alpha = 0.26f),
    Color.Transparent,
)

// Every stop maintains >= 4.5:1 WCAG AA contrast against the #FAFAFC pill text/icon.
internal fun resolveSuperModePillStyle(
    family: DdThemeVisualFamily,
    colors: SoraColors,
): SuperModePillStyle = when (family) {
    DdThemeVisualFamily.SORA -> SuperModePillStyle(
        gradient = listOf(
            Color(0xFF0F1B3D),
            Color(0xFF284699),
            Color(0xFF4748B8),
            Color(0xFF5B48C4),
        ),
        glow = Color(0x785B7CFA),
    )

    DdThemeVisualFamily.VIOLET -> SuperModePillStyle(
        gradient = listOf(
            Color(0xFF1A1B3A),
            Color(0xFF4C2A85),
            Color(0xFF6D28D9),
            Color(0xFF9D2B6B),
        ),
        glow = Color(0x80BB9AF7),
    )

    DdThemeVisualFamily.OCEAN -> SuperModePillStyle(
        gradient = listOf(
            Color(0xFF062331),
            Color(0xFF0A4D68),
            Color(0xFF0D7377),
            Color(0xFF0E7C7B),
        ),
        glow = Color(0x782DD4BF),
    )

    DdThemeVisualFamily.WARM -> SuperModePillStyle(
        gradient = listOf(
            Color(0xFF3E2014),
            Color(0xFF7C381F),
            Color(0xFF9A4424),
            Color(0xFF8D3C58),
        ),
        glow = Color(0x75A8523A),
    )

    DdThemeVisualFamily.CUSTOM -> {
        val accent = colors.accent
        SuperModePillStyle(
            gradient = listOf(
                lerp(accent, Color(0xFF0B0B12), 0.62f),
                lerp(accent, Color(0xFF0B0B12), 0.42f),
                lerp(accent, Color(0xFF141422), 0.34f),
            ),
            glow = accent.copy(alpha = 0.45f),
        )
    }

    DdThemeVisualFamily.MONO -> SuperModePillStyle(
        gradient = listOf(
            Color(0xFF18181B),
            Color(0xFF27272A),
            Color(0xFF3F3F46),
            Color(0xFF18181B),
        ),
        glow = Color(0x4871717A),
    )
}

@Composable
internal fun Modifier.superModeShimmer(
    active: Boolean,
    motionEnabled: Boolean,
): Modifier {
    if (!active || !motionEnabled) return this
    val transition = rememberInfiniteTransition(label = "super-pill-motion")
    val shimmerState = transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "super-pill-shimmer",
    )
    val starPhaseState = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "super-pill-stars",
    )
    // Read animated State<Float>.value inside drawWithContent only (zero recomposition per frame).
    return drawWithContent {
        drawContent()
        if (size.width > 12f) {
            val shimmerProgress = shimmerState.value
            val starPhase = starPhaseState.value
            val beamHalf = (size.width * 0.24f).coerceAtLeast(22f)
            val centerX = size.width * shimmerProgress
            drawRect(
                brush = Brush.linearGradient(
                    colors = SUPER_SHIMMER_COLORS,
                    start = Offset(centerX - beamHalf, 0f),
                    end = Offset(centerX + beamHalf, size.height),
                ),
            )
            SUPER_PILL_STARS.forEach { star ->
                val wave = (sin((starPhase + star.phaseOffset) * 2.0 * PI) * 0.5 + 0.5).toFloat()
                val alpha = 0.20f + wave * 0.78f
                val cx = size.width * star.xFraction
                val cy = size.height * star.yFraction
                val r = star.radiusDp.dp.toPx() * (0.75f + wave * 0.35f)
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = r,
                    center = Offset(cx, cy),
                )
            }
        }
    }
}
