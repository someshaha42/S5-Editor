package com.example.core.service

import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeTrack
import com.example.core.model.TransformRotationAxis
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransformDialServiceTest {

    @Test
    fun axisRatio_xyUsesHalfTurnPerWheelRevolution_zUsesFullTurn() {
        // 1 full wheel turn (360° dial) -> 180° front-to-back for X and Y
        assertEquals(180f, TransformDialService.dialToLayerDegrees(360f, TransformRotationAxis.X), 1e-4f)
        assertEquals(180f, TransformDialService.dialToLayerDegrees(360f, TransformRotationAxis.Y), 1e-4f)
        // 2 full wheel turns (720° dial) -> 360° back-to-front for X and Y
        assertEquals(360f, TransformDialService.dialToLayerDegrees(720f, TransformRotationAxis.X), 1e-4f)
        assertEquals(360f, TransformDialService.dialToLayerDegrees(720f, TransformRotationAxis.Y), 1e-4f)
        // Z remains 1:1
        assertEquals(360f, TransformDialService.dialToLayerDegrees(360f, TransformRotationAxis.Z), 1e-4f)

        // Inverse mapping keeps knob aligned with finger
        assertEquals(360f, TransformDialService.layerToDialDegrees(180f, TransformRotationAxis.X), 1e-4f)
        assertEquals(360f, TransformDialService.layerToDialDegrees(180f, TransformRotationAxis.Y), 1e-4f)
        assertEquals(360f, TransformDialService.layerToDialDegrees(360f, TransformRotationAxis.Z), 1e-4f)
    }

    @Test
    fun forceStopDetent_stopsHardEvenDuringFastSpin_resumesAfterPauseAndStopsInReverse() {
        val session = TransformDialService.DialDetentSession(startDialDeg = 0f)
        var tMs = 100L

        // Initial move must rotate freely
        val r1 = session.step(10f, tMs)
        assertFalse(r1.justLatchedDetent)
        assertEquals(10f, r1.dialAngleDeg, 1e-4f)

        // Fast spin clockwise (45° per 16ms frame!) crossing 360°
        var hitStop = false
        for (i in 0 until 10) {
            tMs += 16L
            val res = session.step(45f, tMs)
            if (res.justLatchedDetent) {
                hitStop = true
                assertEquals(360f, res.dialAngleDeg, 1e-4f)
                break
            }
        }
        assertTrue("Fast spin must still force-stop at 360°", hitStop)

        // Continuing to spin fast right through 360° (even +200° more!) MUST stay force-stopped at 360°
        repeat(5) {
            tMs += 16L
            val clamped = session.step(40f, tMs)
            assertFalse(clamped.justLatchedDetent)
            assertEquals(360f, clamped.dialAngleDeg, 1e-4f)
        }

        // User pauses finger (>= PAUSE_TO_UNLOCK_MS) and then pulls again -> resumes smoothly from 360°
        tMs += TransformDialService.PAUSE_TO_UNLOCK_MS + 40L
        val resumed = session.step(5f, tMs)
        assertFalse(resumed.justLatchedDetent)
        assertEquals(365f, resumed.dialAngleDeg, 1e-4f)

        // Move past cooldown (say to 410°), then spin backwards rapidly across 360° -> MUST force-stop again!
        tMs += 16L
        val forward = session.step(45f, tMs) // 410°
        assertEquals(410f, forward.dialAngleDeg, 1e-4f)

        tMs += 16L
        val reverseHit = session.step(-70f, tMs) // fast backward across 360°
        assertTrue("Reverse spin must also force-stop at 360°", reverseHit.justLatchedDetent)
        assertEquals(360f, reverseHit.dialAngleDeg, 1e-4f)

        // Continuing backward fast stays locked at 360° until user pauses
        tMs += 16L
        assertEquals(360f, session.step(-50f, tMs).dialAngleDeg, 1e-4f)
    }

    @Test
    fun forceStopDetent_stopsWhenReturningToStartAndWhenReturningToHomeZero() {
        // Case A: started at +45°, went out, reversed back to +45°
        val sessionA = TransformDialService.DialDetentSession(startDialDeg = 45f)
        var tMs = 0L
        repeat(5) {
            tMs += 16L
            sessionA.step(15f, tMs) // reaches +120°
        }
        var latchedAtStart = false
        repeat(5) {
            tMs += 16L
            val res = sessionA.step(-25f, tMs)
            if (res.justLatchedDetent) {
                latchedAtStart = true
                assertEquals(45f, res.dialAngleDeg, 1e-4f)
            }
        }
        assertTrue(latchedAtStart)

        // Case B: started new drag at +120° and spun backwards fast to home 0°
        val sessionB = TransformDialService.DialDetentSession(startDialDeg = 120f)
        tMs = 0L
        var latchedAtZero = false
        repeat(4) {
            tMs += 16L
            val res = sessionB.step(-45f, tMs)
            if (res.justLatchedDetent) {
                latchedAtZero = true
                assertEquals(0f, res.dialAngleDeg, 1e-4f)
            }
        }
        assertTrue("Dragging backwards from 120° to 0° must force-stop at 0°", latchedAtZero)
    }

    @Test
    fun keyframeResetFrom360To0_interpolatesSmoothlyInsteadOfZeroDelta() {
        val track = KeyframeTrack(
            objectId = "layer_1",
            keyframes = listOf(
                KeyframeData(
                    id = "k1",
                    objectId = "layer_1",
                    timestampUs = 0L,
                    transform = TransformState(rotationXDeg = 360f, rotationYDeg = 180f)
                ),
                KeyframeData(
                    id = "k2",
                    objectId = "layer_1",
                    timestampUs = 2_000_000L,
                    transform = TransformState(rotationXDeg = 0f, rotationYDeg = 0f)
                )
            )
        )
        val mid = KeyframeInterpolationService.evaluateTrackAt(track, 1_000_000L, TransformState())
        assertEquals(180f, mid.rotationXDeg, 1e-3f)
        assertEquals(90f, mid.rotationYDeg, 1e-3f)
    }
}
