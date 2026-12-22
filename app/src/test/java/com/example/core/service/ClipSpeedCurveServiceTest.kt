package com.example.core.service

import com.example.core.model.ClipSpeedPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipSpeedCurveServiceTest {

    @Test
    fun logScaleMapping_centersOneXAndRoundTripsExactly() {
        assertEquals(0.0, ClipSpeedCurveService.speedToYNorm(0.1), 1e-9)
        assertEquals(0.5, ClipSpeedCurveService.speedToYNorm(1.0), 1e-9)
        assertEquals(1.0, ClipSpeedCurveService.speedToYNorm(10.0), 1e-9)

        listOf(0.1, 0.25, 0.5, 1.0, 2.0, 4.51, 7.59, 10.0).forEach { speed ->
            val y = ClipSpeedCurveService.speedToYNorm(speed)
            val back = ClipSpeedCurveService.yNormToSpeed(y)
            assertEquals("Roundtrip failed for $speed", speed, back, 1e-6)
        }
    }

    @Test
    fun allSixPresets_stayBoundedAndAffectDurationCorrectly() {
        val baseDur = 2.06
        val flat = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.NONE)
        assertEquals(baseDur, ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, flat), 1e-6)

        for (preset in ClipSpeedCurveService.visiblePresets) {
            val curve = ClipSpeedCurveService.presetCurve(preset)
            for (i in 0..100) {
                val t = i.toDouble() / 100.0
                val sp = ClipSpeedCurveService.evaluateSpeedAt(curve, t)
                assertTrue("Speed out of range for $preset at $t: $sp", sp in 0.1..10.0)
            }
            val eff = ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, curve)
            assertTrue("Non-finite duration for $preset", eff.isFinite() && eff > 0.05)
        }

        val fastInDur = ClipSpeedCurveService.computeEffectiveDurationSec(
            baseDur, ClipSpeedCurveService.presetCurve(ClipSpeedPreset.FAST_IN)
        )
        val fastOutDur = ClipSpeedCurveService.computeEffectiveDurationSec(
            baseDur, ClipSpeedCurveService.presetCurve(ClipSpeedPreset.FAST_OUT)
        )
        val bulletDur = ClipSpeedCurveService.computeEffectiveDurationSec(
            baseDur, ClipSpeedCurveService.presetCurve(ClipSpeedPreset.BULLET_TIME)
        )
        assertTrue("Fast In should shorten duration: $fastInDur", fastInDur < baseDur)
        assertTrue("Fast Out should shorten duration: $fastOutDur", fastOutDur < baseDur)
        assertTrue("Bullet Time should lengthen duration: $bulletDur", bulletDur > baseDur)
    }

    @Test
    fun pointEditing_protectsEndpointsAndClampsNeighbors() {
        val flat = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.NONE)
        val (withMid, midId) = ClipSpeedCurveService.addOrUpdatePoint(flat, 0.5f, 4.0f)
        assertEquals(3, withMid.points.size)
        assertEquals(ClipSpeedPreset.CUSTOM, withMid.preset)

        // Endpoints cannot be deleted
        val afterDeleteStart = ClipSpeedCurveService.deletePoint(withMid, ClipSpeedCurveService.ENDPOINT_START_ID)
        assertEquals(3, afterDeleteStart.points.size)

        // Endpoints remain locked to x=0 and x=1 when moved
        val movedStart = ClipSpeedCurveService.movePoint(withMid, ClipSpeedCurveService.ENDPOINT_START_ID, 0.4f, 3.0f)
        assertEquals(0f, movedStart.points.first().x, 1e-6f)
        assertEquals(3.0f, movedStart.points.first().speed, 1e-5f)

        // Deleting intermediate point returns to 2-point curve
        val deletedMid = ClipSpeedCurveService.deletePoint(withMid, midId)
        assertEquals(2, deletedMid.points.size)
    }

    @Test
    fun formatDuration_handlesSecondsMinutesAndHours() {
        assertEquals("2.06s", ClipSpeedCurveService.formatDuration(2.06))
        assertEquals("4m 55s", ClipSpeedCurveService.formatDuration(295.0))
        assertEquals("1h 2m 5s", ClipSpeedCurveService.formatDuration(3725.0))
        assertEquals("0.00s", ClipSpeedCurveService.formatDuration(-5.0))
    }

    @Test
    fun clipSpeedMode_includesPinchAlongsideSpeedAndGraph() {
        val modes = com.example.core.model.ClipSpeedMode.entries.map { it.name }
        assertTrue(modes.contains("SPEED"))
        assertTrue(modes.contains("GRAPH"))
        assertTrue(modes.contains("PINCH"))
    }
}
