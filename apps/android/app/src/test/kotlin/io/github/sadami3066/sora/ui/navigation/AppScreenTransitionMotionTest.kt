package io.github.sadami3066.sora.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppScreenTransitionMotionTest {
    @Test
    fun popTargetReportsPreviousStackEntry() {
        assertNull(AppScreenTransition.popTarget(emptyList()))
        assertNull(AppScreenTransition.popTarget(listOf(AppDestination.Chat)))
        assertEquals(
            AppDestination.Chat,
            AppScreenTransition.popTarget(listOf(AppDestination.Chat, AppDestination.Settings)),
        )
        assertEquals(
            AppDestination.Settings,
            AppScreenTransition.popTarget(
                listOf(AppDestination.Chat, AppDestination.Settings, AppDestination.Providers),
            ),
        )
    }

    @Test
    fun forwardMovesNewPageInFromEndAndOldPageOutToStart() {
        val direction = 1
        assertEquals(1f, AppScreenTransition.translationFraction(0f, incoming = true, direction = direction), DELTA)
        assertEquals(0f, AppScreenTransition.translationFraction(1f, incoming = true, direction = direction), DELTA)
        assertEquals(0f, AppScreenTransition.translationFraction(0f, incoming = false, direction = direction), DELTA)
        assertEquals(-1f, AppScreenTransition.translationFraction(1f, incoming = false, direction = direction), DELTA)
    }

    @Test
    fun backReversesSharedAxisOffsets() {
        val direction = -1
        assertEquals(-1f, AppScreenTransition.translationFraction(0f, incoming = true, direction = direction), DELTA)
        assertEquals(0f, AppScreenTransition.translationFraction(1f, incoming = true, direction = direction), DELTA)
        assertEquals(0f, AppScreenTransition.translationFraction(0f, incoming = false, direction = direction), DELTA)
        assertEquals(1f, AppScreenTransition.translationFraction(1f, incoming = false, direction = direction), DELTA)
    }

    @Test
    fun sameLevelTransitionCrossfadesWithoutTranslation() {
        listOf(0f, 0.5f, 1f).forEach { settled ->
            assertEquals(0f, AppScreenTransition.translationFraction(settled, incoming = true, direction = 0), DELTA)
            assertEquals(0f, AppScreenTransition.translationFraction(settled, incoming = false, direction = 0), DELTA)
        }
    }

    @Test
    fun alphaFadesIncomingInAndOutgoingOut() {
        assertEquals(0f, AppScreenTransition.alpha(0f, incoming = true), DELTA)
        assertEquals(1f, AppScreenTransition.alpha(1f, incoming = true), DELTA)
        assertEquals(1f, AppScreenTransition.alpha(0f, incoming = false), DELTA)
        assertEquals(0f, AppScreenTransition.alpha(1f, incoming = false), DELTA)
    }

    @Test
    fun sharedAxisOffsetMatchesFraction() {
        assertEquals(0.18f, AppScreenTransition.SHARED_AXIS_FRACTION, 0f)
        val ltr = AppScreenTransition.translationFraction(0f, incoming = true, direction = 1) *
            AppScreenTransition.SHARED_AXIS_FRACTION
        assertEquals(0.18f, ltr, DELTA)
        assertEquals(-0.18f, ltr * -1f, DELTA)
    }

    @Test
    fun chatStaysHiddenDuringSubscreenToSubscreenTransitions() {
        assertFalse(
            AppScreenTransition.isChatVisible(
                settled = AppDestination.Settings,
                activeOutgoing = AppDestination.Settings,
                activeIncoming = AppDestination.Providers,
                previewTarget = null,
            ),
        )
        assertFalse(
            AppScreenTransition.isChatVisible(
                settled = AppDestination.Providers,
                activeOutgoing = AppDestination.Providers,
                activeIncoming = AppDestination.Settings,
                previewTarget = null,
            ),
        )
        assertFalse(
            AppScreenTransition.isChatVisible(
                settled = AppDestination.Providers,
                activeOutgoing = null,
                activeIncoming = null,
                previewTarget = AppDestination.Settings,
            ),
        )
        assertTrue(
            AppScreenTransition.isChatVisible(
                settled = AppDestination.Chat,
                activeOutgoing = AppDestination.Chat,
                activeIncoming = AppDestination.Settings,
                previewTarget = null,
            ),
        )
        assertTrue(
            AppScreenTransition.isChatVisible(
                settled = AppDestination.Settings,
                activeOutgoing = AppDestination.Settings,
                activeIncoming = AppDestination.Chat,
                previewTarget = null,
            ),
        )
        assertTrue(
            AppScreenTransition.isChatVisible(
                settled = AppDestination.Settings,
                activeOutgoing = null,
                activeIncoming = null,
                previewTarget = AppDestination.Chat,
            ),
        )
    }

    @Test
    fun lowerLayerStaysOpaqueToPreventMidTransitionFlash() {
        // Forward push: outgoing is bottom layer (opaque), incoming fades in on top.
        assertEquals(1f, AppScreenTransition.layerAlpha(0.5f, incoming = false, direction = 1), DELTA)
        assertEquals(0.5f, AppScreenTransition.layerAlpha(0.5f, incoming = true, direction = 1), DELTA)
        // Backward pop: incoming is bottom layer (opaque), outgoing fades out on top.
        assertEquals(1f, AppScreenTransition.layerAlpha(0.5f, incoming = true, direction = -1), DELTA)
        assertEquals(0.5f, AppScreenTransition.layerAlpha(0.5f, incoming = false, direction = -1), DELTA)
        // Same-depth replace: outgoing stays opaque under incoming crossfade.
        assertEquals(1f, AppScreenTransition.layerAlpha(0.5f, incoming = false, direction = 0), DELTA)
        assertEquals(0.5f, AppScreenTransition.layerAlpha(0.5f, incoming = true, direction = 0), DELTA)
    }

    @Test
    fun travelAndScrimMirrorMainToSettingsInBothDirections() {
        assertEquals(AppScreenTransition.SHARED_AXIS_FRACTION, AppScreenTransition.travelFraction(incoming = true, direction = 1), DELTA)
        assertEquals(AppScreenTransition.OUTGOING_PARALLAX_FRACTION, AppScreenTransition.travelFraction(incoming = false, direction = 1), DELTA)
        assertEquals(AppScreenTransition.OUTGOING_PARALLAX_FRACTION, AppScreenTransition.travelFraction(incoming = true, direction = -1), DELTA)
        assertEquals(AppScreenTransition.SHARED_AXIS_FRACTION, AppScreenTransition.travelFraction(incoming = false, direction = -1), DELTA)

        assertEquals(0.05f, AppScreenTransition.scrimAlpha(0.5f, incoming = false, direction = 1), DELTA)
        assertEquals(0f, AppScreenTransition.scrimAlpha(0.5f, incoming = true, direction = 1), DELTA)
        assertEquals(0.05f, AppScreenTransition.scrimAlpha(0.5f, incoming = true, direction = -1), DELTA)
        assertEquals(0f, AppScreenTransition.scrimAlpha(0.5f, incoming = false, direction = -1), DELTA)
    }

    private companion object {
        const val DELTA = 0.0001f
    }
}
