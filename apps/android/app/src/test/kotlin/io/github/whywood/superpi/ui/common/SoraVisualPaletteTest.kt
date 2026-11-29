package io.github.whywood.superpi.ui.common

import androidx.compose.ui.graphics.Color
import io.github.whywood.superpi.design.DdTheme
import io.github.whywood.superpi.design.DdThemeVisualFamily
import io.github.whywood.superpi.runtime.ThinkingLevel
import io.github.whywood.superpi.ui.common.chat.resolveEffortVisual
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class SoraVisualPaletteTest {
    @Test
    fun defaultSoraThinkingEffortUsesCoolCelestialSpectrumWithoutCrimson() {
        val palettes = listOf(DdTheme.lightPi(), DdTheme.darkPi())
        val levels = listOf(
            ThinkingLevel.LOW,
            ThinkingLevel.MEDIUM,
            ThinkingLevel.HIGH,
            ThinkingLevel.XHIGH,
            ThinkingLevel.MAX,
        )
        for (colors in palettes) {
            for (level in levels) {
                val visual = resolveEffortVisual(DdThemeVisualFamily.MONO, level, colors)
                assertTrue(
                    "Effort label for $level (dark=${colors.dark}) should be cool sky/indigo, not crimson",
                    visual.labelColor.blue >= visual.labelColor.red,
                )
                visual.trackColors.forEach { stop ->
                    assertTrue(
                        "Effort track stop $stop for $level should be cool sky/indigo, not crimson",
                        stop.blue >= stop.red,
                    )
                }
            }
        }
    }

    @Test
    fun defaultSoraOrchPillIsCelestialAndMeetsWcagContrast() {
        val pillText = Color(0xFFFAFAFC)
        val style = resolveSuperModePillStyle(DdThemeVisualFamily.MONO, DdTheme.lightPi())
        style.gradient.forEach { stop ->
            assertTrue("Orch pill stop $stop should be cool indigo/cobalt, not crimson", stop.blue > stop.red)
            val contrast = contrastRatio(pillText, stop)
            assertTrue("Orch pill stop $stop contrast $contrast must be >= 4.5", contrast >= 4.5f)
        }
        assertTrue("Orch pill glow should be cool sky/indigo", style.glow.blue > style.glow.red)
    }

    @Test
    fun soraThemeSignalColorIsCoolAndReadable() {
        val light = DdTheme.lightPi()
        val dark = DdTheme.darkPi()
        assertTrue(light.signal.blue > light.signal.red)
        assertTrue(dark.signal.blue > dark.signal.red)
        assertTrue(contrastRatio(light.signal, light.paper) >= 4.5f)
        assertTrue(contrastRatio(dark.signal, dark.paper) >= 4.5f)
    }

    private fun contrastRatio(a: Color, b: Color): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    private fun luminance(color: Color): Float =
        0.2126f * channel(color.red) + 0.7152f * channel(color.green) + 0.0722f * channel(color.blue)

    private fun channel(value: Float): Float =
        if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)
}
