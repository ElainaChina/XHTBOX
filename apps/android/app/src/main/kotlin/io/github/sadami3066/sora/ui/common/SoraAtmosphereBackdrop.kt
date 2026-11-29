package io.github.sadami3066.sora.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import io.github.sadami3066.sora.design.DdThemeVisualFamily
import io.github.sadami3066.sora.design.LocalDdMotionEnabled
import io.github.sadami3066.sora.design.LocalDdThemeVisualFamily
import io.github.sadami3066.sora.design.soraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class SkyStarSpec(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val phaseOffset: Float,
    val glint: Boolean = false,
)

private val SORA_SKY_STARS = listOf(
    SkyStarSpec(0.08f, 0.09f, 1.25f, 0.05f),
    SkyStarSpec(0.16f, 0.17f, 0.95f, 0.31f),
    SkyStarSpec(0.24f, 0.07f, 1.55f, 0.62f, glint = true),
    SkyStarSpec(0.32f, 0.22f, 0.90f, 0.14f),
    SkyStarSpec(0.41f, 0.11f, 1.15f, 0.78f),
    SkyStarSpec(0.49f, 0.19f, 0.85f, 0.44f),
    SkyStarSpec(0.58f, 0.06f, 1.30f, 0.88f),
    SkyStarSpec(0.67f, 0.15f, 1.05f, 0.23f),
    SkyStarSpec(0.76f, 0.09f, 1.60f, 0.51f, glint = true),
    SkyStarSpec(0.86f, 0.18f, 1.10f, 0.72f),
    SkyStarSpec(0.93f, 0.08f, 0.90f, 0.19f),
    SkyStarSpec(0.11f, 0.31f, 1.05f, 0.57f),
    SkyStarSpec(0.21f, 0.38f, 0.85f, 0.82f),
    SkyStarSpec(0.35f, 0.34f, 1.20f, 0.39f),
    SkyStarSpec(0.46f, 0.29f, 0.95f, 0.66f),
    SkyStarSpec(0.62f, 0.28f, 1.15f, 0.12f),
    SkyStarSpec(0.73f, 0.35f, 0.85f, 0.91f),
    SkyStarSpec(0.84f, 0.30f, 1.45f, 0.27f, glint = true),
    SkyStarSpec(0.91f, 0.41f, 0.95f, 0.61f),
    SkyStarSpec(0.14f, 0.50f, 0.90f, 0.47f),
    SkyStarSpec(0.29f, 0.48f, 1.05f, 0.09f),
    SkyStarSpec(0.53f, 0.46f, 0.85f, 0.74f),
    SkyStarSpec(0.78f, 0.52f, 1.00f, 0.33f),
    SkyStarSpec(0.89f, 0.58f, 0.85f, 0.84f),
)

/**
 * Ethereal Sora sky atmosphere behind chat and Orch screens when the default Sora theme is active:
 * - Light mode (白云): soft sunlit cerulean veil + gentle drifting cloud-mist halos.
 * - Dark mode (星空): deep celestial zenith aurora + delicately twinkling starfield echoing
 *   ThinkingEffortSlider's cosmic aesthetic while keeping text contrast crisp.
 * Other themes render a clean flat `colors.paper` canvas.
 */
@Composable
internal fun SoraAtmosphereSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = soraColors()
    val family = LocalDdThemeVisualFamily.current
    val motionEnabled = LocalDdMotionEnabled.current
    val soraAtmosphereActive = family == DdThemeVisualFamily.MONO

    val driftPhase: State<Float>?
    val starPhase: State<Float>?
    if (soraAtmosphereActive && motionEnabled) {
        val transition = rememberInfiniteTransition(label = "sora-atmosphere")
        driftPhase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sora-sky-drift",
        )
        starPhase = if (colors.dark) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 6_400, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "sora-star-twinkle",
            )
        } else {
            null
        }
    } else {
        driftPhase = null
        starPhase = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        if (soraAtmosphereActive) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas
                val drift = driftPhase?.value ?: 0f
                val driftX = sin(drift * 2.0 * PI).toFloat() * w * 0.045f
                val driftY = cos(drift * 2.0 * PI).toFloat() * h * 0.015f

                if (colors.dark) {
                    // 星空 — Celestial zenith aurora veil
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFF0E1B3A).copy(alpha = 0.72f),
                                0.34f to Color(0xFF0B132B).copy(alpha = 0.36f),
                                0.72f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = h,
                        ),
                    )
                    // Aurora sky glow (top-right cerulean)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF38BDF8).copy(alpha = 0.14f),
                                Color(0xFF6366F1).copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.80f + driftX, h * 0.10f + driftY),
                            radius = w * 0.78f,
                        ),
                        center = Offset(w * 0.80f + driftX, h * 0.10f + driftY),
                        radius = w * 0.78f,
                    )
                    // Twilight iris nebula bloom (top-left)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF818CF8).copy(alpha = 0.13f),
                                Color(0xFFA78BFA).copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.18f - driftX * 0.8f, h * 0.18f - driftY),
                            radius = w * 0.68f,
                        ),
                        center = Offset(w * 0.18f - driftX * 0.8f, h * 0.18f - driftY),
                        radius = w * 0.68f,
                    )
                    // Delicate twinkling constellation starfield
                    val twinkle = starPhase?.value ?: 0.25f
                    SORA_SKY_STARS.forEach { star ->
                        val wave = (sin((twinkle + star.phaseOffset) * 2.0 * PI) * 0.5 + 0.5).toFloat()
                        val alpha = if (star.glint) {
                            0.24f + wave * 0.48f
                        } else {
                            0.12f + wave * 0.32f
                        }
                        val cx = w * star.xFraction
                        val cy = h * star.yFraction
                        val r = star.radiusDp.dp.toPx() * (0.82f + wave * 0.26f)
                        val starColor = if (star.glint) Color(0xFFE0F2FE) else Color(0xFFDCE8FF)
                        drawCircle(
                            color = starColor.copy(alpha = alpha),
                            radius = r,
                            center = Offset(cx, cy),
                        )
                        if (star.glint) {
                            val ray = r * 3.1f
                            val rayAlpha = alpha * 0.55f
                            drawLine(
                                color = starColor.copy(alpha = rayAlpha),
                                start = Offset(cx - ray, cy),
                                end = Offset(cx + ray, cy),
                                strokeWidth = 0.85.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = starColor.copy(alpha = rayAlpha),
                                start = Offset(cx, cy - ray),
                                end = Offset(cx, cy + ray),
                                strokeWidth = 0.85.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                } else {
                    // 白云 — Sunlit high-altitude sky veil & soft cumulus mist
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to Color(0xFFDCEBFF).copy(alpha = 0.62f),
                                0.36f to Color(0xFFEBF4FF).copy(alpha = 0.30f),
                                0.78f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = h,
                        ),
                    )
                    // Soft sunlit sky cerulean wash (top-right)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF7DD3FC).copy(alpha = 0.20f),
                                Color(0xFF93C5FD).copy(alpha = 0.09f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.82f + driftX, h * 0.08f + driftY),
                            radius = w * 0.76f,
                        ),
                        center = Offset(w * 0.82f + driftX, h * 0.08f + driftY),
                        radius = w * 0.76f,
                    )
                    // Cumulus cloud pillow 1 (upper-left bright mist)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.22f - driftX * 0.9f, h * 0.16f - driftY * 0.7f),
                            radius = w * 0.62f,
                        ),
                        center = Offset(w * 0.22f - driftX * 0.9f, h * 0.16f - driftY * 0.7f),
                        radius = w * 0.62f,
                    )
                    // Cumulus cloud pillow 2 (mid-right soft pearl cloud)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.58f),
                                Color(0xFFE0E7FF).copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.72f + driftX * 0.7f, h * 0.28f + driftY),
                            radius = w * 0.56f,
                        ),
                        center = Offset(w * 0.72f + driftX * 0.7f, h * 0.28f + driftY),
                        radius = w * 0.56f,
                    )
                }
            }
        }
        content()
    }
}
