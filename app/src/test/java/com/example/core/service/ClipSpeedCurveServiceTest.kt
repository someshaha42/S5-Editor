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

    @Test
    fun videoTimeRemapPresets_allFifteenMatchVideoWithParametricControllers() {
        val baseDur = 2.0
        val expectedPresets = listOf(
            ClipSpeedPreset.DIRECT,
            ClipSpeedPreset.REVERSE,
            ClipSpeedPreset.SMOOTH_REVERSE,
            ClipSpeedPreset.BOOMERANG,
            ClipSpeedPreset.PING_PONG,
            ClipSpeedPreset.REWIND,
            ClipSpeedPreset.SPEED_RAMP,
            ClipSpeedPreset.SLOW_DOWN,
            ClipSpeedPreset.SPEED_UP,
            ClipSpeedPreset.PULSE,
            ClipSpeedPreset.TIME_BULLET_TIME,
            ClipSpeedPreset.IMPACT,
            ClipSpeedPreset.REPLAY,
            ClipSpeedPreset.FREEZE_FRAME,
            ClipSpeedPreset.STUTTER
        )
        assertEquals(expectedPresets, ClipSpeedCurveService.timeRemapPresets)
        for (preset in expectedPresets) {
            assertTrue("Preset missing from visiblePresets: $preset", preset in ClipSpeedCurveService.visiblePresets)
            val curve = ClipSpeedCurveService.presetCurve(preset)
            assertTrue("Expected time-remap mode for $preset", curve.isTimeRemap)
            assertEquals(preset, curve.sourceTimePreset)
            val controls = ClipSpeedCurveService.controlsForTimePreset(preset)
            assertTrue("Every time preset must include Duration", com.example.core.model.TimeRemapControl.DURATION in controls)
            val eff = ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, curve)
            assertTrue("Invalid duration for $preset: $eff", eff.isFinite() && eff > 0.05)
        }

        // Exact video badges / duration factors
        assertEquals(1.0f, ClipSpeedCurveService.badgeFactorFor(ClipSpeedPreset.DIRECT), 1e-4f)
        assertEquals(1.0f, ClipSpeedCurveService.badgeFactorFor(ClipSpeedPreset.REVERSE), 1e-4f)
        assertEquals(2.0f, ClipSpeedCurveService.badgeFactorFor(ClipSpeedPreset.SMOOTH_REVERSE), 1e-4f)
        assertEquals(2.0f, ClipSpeedCurveService.badgeFactorFor(ClipSpeedPreset.BOOMERANG), 1e-4f)
        assertEquals(6.0f, ClipSpeedCurveService.badgeFactorFor(ClipSpeedPreset.PING_PONG, repeats = 3), 1e-4f)
        assertEquals(1.5f, ClipSpeedCurveService.badgeFactorFor(ClipSpeedPreset.TIME_BULLET_TIME), 1e-4f)

        // Exact per-preset controller matrix
        assertEquals(
            listOf(com.example.core.model.TimeRemapControl.DURATION),
            ClipSpeedCurveService.controlsForTimePreset(ClipSpeedPreset.DIRECT)
        )
        assertEquals(
            listOf(
                com.example.core.model.TimeRemapControl.DURATION,
                com.example.core.model.TimeRemapControl.REPEATS,
                com.example.core.model.TimeRemapControl.SMOOTHNESS
            ),
            ClipSpeedCurveService.controlsForTimePreset(ClipSpeedPreset.PING_PONG)
        )
        assertEquals(
            listOf(
                com.example.core.model.TimeRemapControl.DURATION,
                com.example.core.model.TimeRemapControl.REPEATS,
                com.example.core.model.TimeRemapControl.TURN_POINT
            ),
            ClipSpeedCurveService.controlsForTimePreset(ClipSpeedPreset.STUTTER)
        )

        // Parametric Repeats rebuilds Ping-pong waves & duration (3 repeats -> 6 legs, 2 repeats -> 4 legs)
        val pp3 = ClipSpeedCurveService.buildTimeRemapCurve(ClipSpeedPreset.PING_PONG, repeats = 3)
        val pp2 = ClipSpeedCurveService.buildTimeRemapCurve(ClipSpeedPreset.PING_PONG, repeats = 2)
        assertEquals(7, pp3.points.size)
        assertEquals(5, pp2.points.size)
        assertTrue(
            "Reducing repeats must shorten Ping-pong duration",
            ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, pp2) <
                ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, pp3)
        )

        // Parametric Turn point shortens Smooth reverse duration like reference video (100% -> ~4.0s, 57% -> ~2.6s)
        val sr100 = ClipSpeedCurveService.buildTimeRemapCurve(ClipSpeedPreset.SMOOTH_REVERSE, turnPoint = 1.0f)
        val sr57 = ClipSpeedCurveService.buildTimeRemapCurve(ClipSpeedPreset.SMOOTH_REVERSE, turnPoint = 0.57f)
        assertTrue(
            "Lowering turn point must shorten Smooth reverse duration",
            ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, sr57) <
                ClipSpeedCurveService.computeEffectiveDurationSec(baseDur, sr100)
        )

        // Reverse slope must be strictly negative from 1.0 -> 0.0
        val revCurve = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.REVERSE)
        assertTrue("Reverse slope must be negative", ClipSpeedCurveService.evaluateFrameSlope(revCurve, 0.5) < -0.5)
        assertEquals(1.0, ClipSpeedCurveService.evaluateFrameProgress(revCurve, 0.0), 1e-4)
        assertEquals(0.0, ClipSpeedCurveService.evaluateFrameProgress(revCurve, 1.0), 1e-4)
    }

    @Test
    fun tangentEditingAndRemapPointMove_updatesCurveAndDuration() {
        val direct = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.DIRECT)
        val (withMid, midId) = ClipSpeedCurveService.addOrUpdatePoint(direct, 0.5f, 1.0f)
        assertEquals(3, withMid.points.size)
        val bent = ClipSpeedCurveService.updateTangent(withMid, midId, isInHandle = true, newDx = -0.15f, newDy = 0.25f)
        val bentPt = bent.points.first { it.id == midId }
        assertTrue(bentPt.inTangentDy > 0.1f)
        assertTrue("Expected linked out-handle to mirror opposite sign, got ${bentPt.outTangentDy}", bentPt.outTangentDy < 0f)
        val inSlope = bentPt.inTangentDy / bentPt.inTangentDx
        val outSlope = bentPt.outTangentDy / bentPt.outTangentDx
        assertEquals("Linked tangent handles must share the same slope", inSlope, outSlope, 1e-2f)

        val peaked = ClipSpeedCurveService.moveRemapPoint(withMid, midId, 0.5f, 1.0f)
        val peakedDur = ClipSpeedCurveService.computeEffectiveDurationSec(4.0, peaked)
        assertTrue("Moving mid node to peak increases total travel & duration: $peakedDur", peakedDur > 4.0)
    }

    @Test
    fun speedAndTimeCategories_areDisjointAndCoverAllVisiblePresets() {
        val speedSet = ClipSpeedCurveService.speedRatePresets.toSet()
        val timeSet = ClipSpeedCurveService.timeRemapPresets.toSet()
        assertTrue("Speed and Time preset sets must not overlap", speedSet.intersect(timeSet).isEmpty())

        for (p in speedSet) {
            assertEquals(false, ClipSpeedCurveService.presetCurve(p).isTimeRemap)
        }
        for (p in timeSet) {
            assertEquals(true, ClipSpeedCurveService.presetCurve(p).isTimeRemap)
        }

        // Sanitizing an incompatible preset falls back to the category default cleanly
        assertEquals(
            ClipSpeedPreset.NONE,
            ClipSpeedCurveService.sanitizePresetForCategory(
                ClipSpeedPreset.BOOMERANG,
                com.example.core.model.SpeedCurveCategory.SPEED
            )
        )
        assertEquals(
            ClipSpeedPreset.DIRECT,
            ClipSpeedCurveService.sanitizePresetForCategory(
                ClipSpeedPreset.MONTAGE,
                com.example.core.model.SpeedCurveCategory.TIME_REMAP
            )
        )
    }

    @Test
    fun freezeFrameAndReverseSegments_holdExactFrameAndClampCleanly() {
        val freeze = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.FREEZE_FRAME)
        // Inside frozen range [0.35, 0.60], progress stays locked at 0.50 with zero slope
        val samples = listOf(0.36, 0.42, 0.48, 0.54, 0.59)
        for (t in samples) {
            assertEquals(0.50, ClipSpeedCurveService.evaluateFrameProgress(freeze, t), 1e-4)
            assertEquals(0.0, ClipSpeedCurveService.evaluateFrameSlope(freeze, t), 1e-4)
        }

        // Reverse curve stays monotonically decreasing and strictly within [0, 1]
        val rev = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.REVERSE)
        var prev = 1.01
        for (i in 0..50) {
            val t = i.toDouble() / 50.0
            val p = ClipSpeedCurveService.evaluateFrameProgress(rev, t)
            assertTrue("Frame progress must be inside [0, 1]: $p", p in 0.0..1.0)
            assertTrue("Reverse must monotonically decrease: prev=$prev cur=$p", p <= prev + 1e-6)
            prev = p
        }

        // Adding intermediate point on Direct curve preserves straight slope smoothly
        val direct = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.DIRECT)
        val (withPoint, _) = ClipSpeedCurveService.addOrUpdatePoint(direct, 0.5f, 1.0f)
        assertEquals(0.25, ClipSpeedCurveService.evaluateFrameProgress(withPoint, 0.25), 0.02)
        assertEquals(0.75, ClipSpeedCurveService.evaluateFrameProgress(withPoint, 0.75), 0.02)
    }
}
