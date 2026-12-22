package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BounceCurveData
import com.example.core.model.InterpolationMode
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LineCurveData
import com.example.core.model.PresetStyleCurveData
import com.example.core.model.StepCurveData
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class KeyframeGraphServiceTest {

    @Test
    fun bounceCurve_startsAtZeroEndsAtOneAndHitsFirstValley() {
        val bounce = BounceCurveData(handleX = 0.25f, handleY = 0.35f)
        assertEquals(0f, KeyframeGraphService.evaluateBounce(0f, bounce), 0.001f)
        assertEquals(1f, KeyframeGraphService.evaluateBounce(1f, bounce), 0.001f)
        // Sharp peak near half of handleX reaches 1.0
        assertEquals(1f, KeyframeGraphService.evaluateBounce(0.125f, bounce), 0.02f)
        // First valley passes directly through (handleX, handleY)
        assertEquals(0.35f, KeyframeGraphService.evaluateBounce(0.25f, bounce), 0.02f)
    }

    @Test
    fun bounceCurve_plateausAtOneWhenDampingMaxed() {
        val bounce = BounceCurveData(handleX = 0.25f, handleY = 1.0f)
        assertEquals(0f, KeyframeGraphService.evaluateBounce(0f, bounce), 0.001f)
        assertEquals(1f, KeyframeGraphService.evaluateBounce(0.5f, bounce), 0.001f)
        assertEquals(1f, KeyframeGraphService.evaluateBounce(0.9f, bounce), 0.001f)
    }

    @Test
    fun stepCurve_createsDiscreteLevelsWhenSharp() {
        val step = StepCurveData(stepCount = 4, rampSmoothness = 0f, strength = 1f)
        assertEquals(0f, KeyframeGraphService.evaluateStep(0.10f, step), 0.001f)
        assertEquals(0.25f, KeyframeGraphService.evaluateStep(0.30f, step), 0.001f)
        assertEquals(0.50f, KeyframeGraphService.evaluateStep(0.55f, step), 0.001f)
        assertEquals(0.75f, KeyframeGraphService.evaluateStep(0.80f, step), 0.001f)
        assertEquals(1f, KeyframeGraphService.evaluateStep(1f, step), 0.001f)
    }

    @Test
    fun stepCurve_smoothRampInterpolatesBetweenLevels() {
        val sharp = StepCurveData(stepCount = 2, rampSmoothness = 0f, strength = 1f)
        val smooth = StepCurveData(stepCount = 2, rampSmoothness = 1f, strength = 1f)
        assertEquals(0f, KeyframeGraphService.evaluateStep(0.25f, sharp), 0.001f)
        val smoothMid = KeyframeGraphService.evaluateStep(0.25f, smooth)
        assertTrue("Expected smooth step at 0.25 to rise above 0, got $smoothMid", smoothMid > 0.1f)
    }

    @Test
    fun interpolationService_dispatchesBounceAndStepModes() {
        val startBounce = KeyframeData(
            id = "a",
            objectId = "o",
            timestampUs = 0L,
            transform = TransformState(),
            interpolation = InterpolationSettings(
                mode = InterpolationMode.BOUNCE_CURVE,
                bounceCurve = BounceCurveData(0.25f, 0.35f)
            )
        )
        assertEquals(0.35f, KeyframeInterpolationService.evaluateSegmentProgress(0.25f, startBounce), 0.02f)

        val startStep = startBounce.copy(
            interpolation = InterpolationSettings(
                mode = InterpolationMode.STEP_CURVE,
                stepCurve = StepCurveData(stepCount = 4, rampSmoothness = 0f, strength = 1f)
            )
        )
        assertEquals(0.50f, KeyframeInterpolationService.evaluateSegmentProgress(0.60f, startStep), 0.001f)
    }

    @Test
    fun projectToRoundedRectPerimeter_neverLeavesInteriorPointsInside() {
        val rx = 0.08f
        val ry = 0.12f
        val samples = listOf(
            0.5f to 0.5f,
            0.25f to 0.5f,
            0.75f to 0.5f,
            0.5f to 0.25f,
            0.5f to 0.75f,
            0.02f to 0.02f,
            0.98f to 0.02f,
            0.02f to 0.98f,
            0.98f to 0.98f,
            -0.2f to 0.4f,
            1.3f to 0.6f
        )
        samples.forEach { (sx, sy) ->
            val p = KeyframeGraphService.projectToRoundedRectPerimeter(sx, sy, rx, ry)
            assertTrue("X finite", p.x.isFinite())
            assertTrue("Y finite", p.y.isFinite())
            assertTrue("X in [0,1]", p.x in 0f..1f)
            assertTrue("Y in [0,1]", p.y in 0f..1f)

            val onLeftOrRight = abs(p.x) < 1e-4f || abs(1f - p.x) < 1e-4f
            val onBottomOrTop = abs(p.y) < 1e-4f || abs(1f - p.y) < 1e-4f
            val onCornerArc = run {
                val cx = if (p.x < 0.5f) rx else 1f - rx
                val cy = if (p.y < 0.5f) ry else 1f - ry
                val d = hypot((p.x - cx) / rx, (p.y - cy) / ry)
                abs(d - 1.0) < 0.02
            }
            assertTrue(
                "Point ($sx, $sy) projected to (${p.x}, ${p.y}) which is not on rounded perimeter",
                onLeftOrRight || onBottomOrTop || onCornerArc
            )
        }
    }

    @Test
    fun lineCurve_evaluatesHorizontalDiagonalReversedAndVerticalLines() {
        val horizontal = LineCurveData(BezierControlPoint(0f, 0.5f), BezierControlPoint(1f, 0.5f))
        assertEquals(0.5, KeyframeGraphService.evaluateLineDouble(0.25, horizontal), 1e-6)
        assertEquals(0.5, KeyframeGraphService.evaluateLineDouble(0.9, horizontal), 1e-6)

        val diagonal = LineCurveData(BezierControlPoint(0f, 0f), BezierControlPoint(1f, 1f))
        assertEquals(0.3, KeyframeGraphService.evaluateLineDouble(0.3, diagonal), 1e-6)

        val reversed = LineCurveData(BezierControlPoint(1f, 0.8f), BezierControlPoint(0f, 0.2f))
        assertEquals(0.5, KeyframeGraphService.evaluateLineDouble(0.5, reversed), 1e-6)

        val vertical = LineCurveData(BezierControlPoint(0.5f, 0f), BezierControlPoint(0.5f, 1f))
        assertEquals(0.0, KeyframeGraphService.evaluateLineDouble(0.2, vertical), 1e-6)
        assertEquals(1.0, KeyframeGraphService.evaluateLineDouble(0.8, vertical), 1e-6)
    }

    @Test
    fun customPoints_addMoveFindRemoveAndEvaluateSmoothSpline() {
        val (withP1, id1) = KeyframeGraphService.addOrUpdateCustomPoint(emptyList(), 0.30f, 0.80f)
        val (withP2, id2) = KeyframeGraphService.addOrUpdateCustomPoint(withP1, 0.70f, 0.20f)
        assertEquals(2, withP2.size)
        assertNotNull(KeyframeGraphService.findCustomPointNear(withP2, 0.31f, 0.045f))
        assertNull(KeyframeGraphService.findCustomPointNear(withP2, 0.50f, 0.045f))

        // Dragging point 1 past point 2 clamps safely behind point 2 - MIN_POINT_GAP
        val moved = KeyframeGraphService.moveCustomPoint(withP2, id1, 0.90f, 0.90f)
        val m1 = moved.first { it.id == id1 }
        val m2 = moved.first { it.id == id2 }
        assertTrue("Expected m1.x < m2.x", m1.x <= m2.x - KeyframeGraphService.MIN_POINT_GAP + 1e-4f)
        assertEquals(0.90f, m1.y, 1e-4f)

        // Spline hits custom points accurately and stays bounded in [0, 1]
        val yAtM1 = KeyframeGraphService.evaluateCustomPointsDouble(
            normalizedTime = m1.x.toDouble(),
            startX = 0.0,
            startY = 0.5,
            endX = 1.0,
            endY = 0.5,
            customPoints = moved
        )
        assertEquals(m1.y.toDouble(), yAtM1, 1e-3)
        for (i in 0..100) {
            val y = KeyframeGraphService.evaluateCustomPointsDouble(
                normalizedTime = i / 100.0,
                startX = 0.0,
                startY = 0.5,
                endX = 1.0,
                endY = 0.5,
                customPoints = moved
            )
            assertTrue("y must be finite and in [0,1], got $y", y.isFinite() && y in 0.0..1.0)
        }

        val removed = KeyframeGraphService.removeCustomPoint(moved, id1)
        assertEquals(1, removed.size)
        assertNull(KeyframeGraphService.findCustomPointNear(removed, m1.x, 0.01f))
    }

    @Test
    fun interpolationService_lineCurveIsSmoothMonotonicAndNeverSnapsBack() {
        val horizontal = KeyframeData(
            id = "l1",
            objectId = "o",
            timestampUs = 0L,
            transform = TransformState(),
            interpolation = InterpolationSettings(
                mode = InterpolationMode.LINE_CURVE,
                lineCurve = LineCurveData(BezierControlPoint(0f, 0.5f), BezierControlPoint(1f, 0.5f))
            )
        )
        assertEquals(0.0, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.0, horizontal), 1e-6)
        assertEquals(0.50, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.5, horizontal), 1e-3)
        assertEquals(1.0, KeyframeInterpolationService.evaluateSegmentProgressDouble(1.0, horizontal), 1e-6)

        // Reverse tilted line (0, 1) -> (1, 0) must still be monotonic (ease-out, zero snap-back)
        val reverseTilted = horizontal.copy(
            interpolation = horizontal.interpolation.copy(
                lineCurve = LineCurveData(BezierControlPoint(0f, 1f), BezierControlPoint(1f, 0f))
            )
        )
        var prev = 0.0
        for (i in 0..100) {
            val t = i / 100.0
            val p = KeyframeInterpolationService.evaluateSegmentProgressDouble(t, reverseTilted)
            assertTrue("Expected monotonic non-decreasing progress at t=$t: $p >= $prev", p >= prev - 1e-9)
            prev = p
        }
        assertTrue("Ease-out tilted line should be ahead of linear at t=0.25",
            KeyframeInterpolationService.evaluateSegmentProgressDouble(0.25, reverseTilted) > 0.30)

        // With linePoints, LINE bends smoothly and remains strictly monotonic
        val (pts, _) = KeyframeGraphService.addOrUpdateCustomPoint(emptyList(), 0.25f, 0.95f)
        val withPeak = horizontal.copy(
            interpolation = horizontal.interpolation.copy(linePoints = pts)
        )
        var prevPeak = 0.0
        for (i in 0..100) {
            val p = KeyframeInterpolationService.evaluateSegmentProgressDouble(i / 100.0, withPeak)
            assertTrue("Expected monotonic progress with peak point: $p >= $prevPeak", p >= prevPeak - 1e-9)
            prevPeak = p
        }
    }

    @Test
    fun perTabPoints_areStrictlyIsolatedAcrossAllModes() {
        val (linePts, _) = KeyframeGraphService.addOrUpdateCustomPoint(emptyList(), 0.3f, 0.9f)
        val (bezierPts, _) = KeyframeGraphService.addOrUpdateCustomPoint(emptyList(), 0.5f, 0.85f)

        val settings = InterpolationSettings(
            mode = InterpolationMode.BEZIER_CURVE,
            linePoints = linePts,
            bezierPoints = emptyList()
        )
        val kfBezier = KeyframeData("k1", "o", 0L, TransformState(), settings)
        // linePoints must NEVER affect BEZIER evaluation
        assertEquals(0.5, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.5, kfBezier), 0.01)

        // bezierPoints affects BEZIER smoothly via additive offset
        val kfBezierCustom = kfBezier.copy(
            interpolation = settings.copy(bezierPoints = bezierPts)
        )
        assertEquals(0.85, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.5, kfBezierCustom), 0.02)

        // bezierPoints must NEVER leak into BOUNCE or STEP
        val kfBounceWithBezierPts = kfBezierCustom.copy(
            interpolation = kfBezierCustom.interpolation.copy(
                mode = InterpolationMode.BOUNCE_CURVE,
                bounceCurve = BounceCurveData(0.25f, 0.35f)
            )
        )
        assertEquals(0.35, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.25, kfBounceWithBezierPts), 0.02)

        // GraphEditorState keeps independent playheadX and points per tab
        val editor = com.example.core.model.GraphEditorState()
            .withPointsForTab(com.example.core.model.KeyframeGraphTab.LINE, linePts)
            .withPlayheadForTab(com.example.core.model.KeyframeGraphTab.LINE, 0.8f)
            .withPlayheadForTab(com.example.core.model.KeyframeGraphTab.BEZIER, 0.15f)
        assertEquals(1, editor.pointsForTab(com.example.core.model.KeyframeGraphTab.LINE).size)
        assertEquals(0, editor.pointsForTab(com.example.core.model.KeyframeGraphTab.BEZIER).size)
        assertEquals(0, editor.pointsForTab(com.example.core.model.KeyframeGraphTab.BOUNCE).size)
        assertEquals(0, editor.pointsForTab(com.example.core.model.KeyframeGraphTab.STEP).size)
        assertEquals(0.8f, editor.playheadForTab(com.example.core.model.KeyframeGraphTab.LINE), 1e-6f)
        assertEquals(0.15f, editor.playheadForTab(com.example.core.model.KeyframeGraphTab.BEZIER), 1e-6f)
        assertEquals(0.25f, editor.playheadForTab(com.example.core.model.KeyframeGraphTab.BOUNCE), 1e-6f)
    }

    @Test
    fun offsetPoints_zeroOffsetPreservesExactBaseCurve() {
        val base = { t: Double -> t * t }
        val (pts, _) = KeyframeGraphService.addOrUpdateCustomPoint(emptyList(), 0.5f, 0.25f)
        for (i in 0..50) {
            val t = i / 50.0
            val y = KeyframeGraphService.evaluateWithOffsetPointsDouble(t, pts, base)
            assertEquals(base(t), y, 1e-6)
        }
    }

    @Test
    fun presetVideoStyles_allNineEvaluateSmoothlyHitHandlesAndDisableSliderKeypoints() {
        val originalTabs = listOf(
            KeyframeGraphTab.LINE,
            KeyframeGraphTab.BEZIER,
            KeyframeGraphTab.BOUNCE,
            KeyframeGraphTab.STEP
        )
        val videoTabs = listOf(
            KeyframeGraphTab.EASE_IN,
            KeyframeGraphTab.EASE_OUT,
            KeyframeGraphTab.EASE_IN_OUT,
            KeyframeGraphTab.EASE_OUT_IN,
            KeyframeGraphTab.BACK_OUT,
            KeyframeGraphTab.BACK_IN_OUT,
            KeyframeGraphTab.ELASTIC_OUT,
            KeyframeGraphTab.ELASTIC_IN,
            KeyframeGraphTab.BOUNCE_IN
        )
        val extraVideoTabs = listOf(
            KeyframeGraphTab.CUBIC,
            KeyframeGraphTab.CUBIC_IN,
            KeyframeGraphTab.CUBIC_OUT,
            KeyframeGraphTab.QUART,
            KeyframeGraphTab.QUART_IN,
            KeyframeGraphTab.QUART_OUT,
            KeyframeGraphTab.CIRC,
            KeyframeGraphTab.CIRC_IN,
            KeyframeGraphTab.CIRC_OUT,
            KeyframeGraphTab.BACK_IN,
            KeyframeGraphTab.STUTTER_1,
            KeyframeGraphTab.STUTTER_2,
            KeyframeGraphTab.STUTTER_3,
            KeyframeGraphTab.DAMP_1,
            KeyframeGraphTab.DAMP_2,
            KeyframeGraphTab.DAMP_3,
            KeyframeGraphTab.DAMP_4,
            KeyframeGraphTab.DAMP_5,
            KeyframeGraphTab.DAMP_6
        )
        assertEquals(originalTabs + videoTabs + extraVideoTabs, KeyframeGraphTab.entries)
        originalTabs.forEach { assertTrue("${it.name} must support slider/keypoints", it.supportsSliderAndKeypoints) }
        (videoTabs + extraVideoTabs).forEach { assertTrue("${it.name} must disable slider/keypoints", !it.supportsSliderAndKeypoints) }

        videoTabs.forEach { tab ->
            val h = KeyframeGraphService.defaultPresetHandle(tab)
            val data = PresetStyleCurveData(tab, h.x, h.y)
            assertEquals("${tab.name} start", 0.0, KeyframeGraphService.evaluatePresetStyleDouble(0.0, data), 1e-6)
            assertEquals("${tab.name} end", 1.0, KeyframeGraphService.evaluatePresetStyleDouble(1.0, data), 1e-6)
            assertEquals("${tab.name} handle hit", h.y.toDouble(), KeyframeGraphService.evaluatePresetStyleDouble(h.x.toDouble(), data), 0.015)

            for (i in 0..100) {
                val y = KeyframeGraphService.evaluatePresetStyleDouble(i / 100.0, data)
                assertTrue("${tab.name} finite at $i", y.isFinite())
            }
        }

        // Ease styles remain monotonically non-decreasing in [0, 1]
        listOf(
            KeyframeGraphTab.EASE_IN,
            KeyframeGraphTab.EASE_OUT,
            KeyframeGraphTab.EASE_IN_OUT,
            KeyframeGraphTab.EASE_OUT_IN
        ).forEach { tab ->
            val h = KeyframeGraphService.defaultPresetHandle(tab)
            val data = PresetStyleCurveData(tab, h.x, h.y)
            var prev = 0.0
            for (i in 0..100) {
                val y = KeyframeGraphService.evaluatePresetStyleDouble(i / 100.0, data)
                assertTrue("${tab.name} monotonic at $i: $y >= $prev", y >= prev - 1e-9)
                assertTrue("${tab.name} bounded [0,1]", y in 0.0..1.0)
                prev = y
            }
        }

        // Overshoot & anticipation characteristics
        val backOutMax = (0..100).maxOf {
            val h = KeyframeGraphService.defaultPresetHandle(KeyframeGraphTab.BACK_OUT)
            KeyframeGraphService.evaluatePresetStyleDouble(it / 100.0, PresetStyleCurveData(KeyframeGraphTab.BACK_OUT, h.x, h.y))
        }
        assertTrue("BACK_OUT overshoots > 1.0: $backOutMax", backOutMax > 1.1)

        val backInOutVals = (0..100).map {
            val h = KeyframeGraphService.defaultPresetHandle(KeyframeGraphTab.BACK_IN_OUT)
            KeyframeGraphService.evaluatePresetStyleDouble(it / 100.0, PresetStyleCurveData(KeyframeGraphTab.BACK_IN_OUT, h.x, h.y))
        }
        assertTrue("BACK_IN_OUT dips < 0.0", backInOutVals.min() < -0.05)
        assertTrue("BACK_IN_OUT overshoots > 1.0", backInOutVals.max() > 1.05)

        val elasticInMin = (0..100).minOf {
            val h = KeyframeGraphService.defaultPresetHandle(KeyframeGraphTab.ELASTIC_IN)
            KeyframeGraphService.evaluatePresetStyleDouble(it / 100.0, PresetStyleCurveData(KeyframeGraphTab.ELASTIC_IN, h.x, h.y))
        }
        assertTrue("ELASTIC_IN dips < 0.0: $elasticInMin", elasticInMin < -0.05)

        // InterpolationService preserves overshoot progress cleanly without clamping transform below 1.0 or crashing
        val hElastic = KeyframeGraphService.defaultPresetHandle(KeyframeGraphTab.ELASTIC_OUT)
        val kfElastic = KeyframeData(
            id = "e1",
            objectId = "o",
            timestampUs = 0L,
            transform = TransformState(),
            interpolation = InterpolationSettings(
                mode = InterpolationMode.PRESET_STYLE_CURVE,
                presetCurve = PresetStyleCurveData(KeyframeGraphTab.ELASTIC_OUT, hElastic.x, hElastic.y)
            )
        )
        val prog = KeyframeInterpolationService.evaluateSegmentProgressDouble(hElastic.x.toDouble(), kfElastic)
        assertTrue("InterpolationService retains elastic overshoot > 1.1, got $prog", prog > 1.1)

        // Verify exact video-matched control bounds & behaviors for all 9 preset styles:
        // 1) EASE_IN / EASE_OUT stay at x=0.50; EASE_IN <= 0.50 (diagonal), EASE_OUT >= 0.50 (diagonal)
        val easeInClamped = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.EASE_IN, 0.20f, 0.85f)
        )
        assertEquals(0.50f, easeInClamped.handleX, 1e-6f)
        assertEquals(0.50f, easeInClamped.handleY, 1e-6f)
        assertEquals(0.5, KeyframeGraphService.evaluatePresetStyleDouble(0.5, easeInClamped), 1e-4)

        val easeOutClamped = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.EASE_OUT, 0.80f, 0.15f)
        )
        assertEquals(0.50f, easeOutClamped.handleX, 1e-6f)
        assertEquals(0.50f, easeOutClamped.handleY, 1e-6f)
        assertEquals(0.5, KeyframeGraphService.evaluatePresetStyleDouble(0.5, easeOutClamped), 1e-4)

        // 2) EASE_IN_OUT / EASE_OUT_IN stay at x=0.25 with diagonal limit y=0.25
        val eioClamped = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.EASE_IN_OUT, 0.70f, 0.90f)
        )
        assertEquals(0.25f, eioClamped.handleX, 1e-6f)
        assertEquals(0.25f, eioClamped.handleY, 1e-6f)

        val eoiClamped = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.EASE_OUT_IN, 0.70f, 0.05f)
        )
        assertEquals(0.25f, eoiClamped.handleX, 1e-6f)
        assertEquals(0.25f, eoiClamped.handleY, 1e-6f)

        // 3) BACK_OUT and BACK_IN_OUT snap red dot strictly to the true overshoot peak outside [0, 1]
        listOf(KeyframeGraphTab.BACK_OUT, KeyframeGraphTab.BACK_IN_OUT).forEach { tab ->
            val low = KeyframeGraphService.sanitizePresetStyleCurve(PresetStyleCurveData(tab, 0.5f, 1.02f))
            val high = KeyframeGraphService.sanitizePresetStyleCurve(PresetStyleCurveData(tab, 0.5f, 1.48f))
            assertTrue("${tab.name} high peak > low peak", high.handleY > low.handleY)
            assertTrue("${tab.name} peak shifts left when higher", high.handleX < low.handleX)
            assertEquals("${tab.name} dot hits exact curve peak", high.handleY.toDouble(),
                KeyframeGraphService.evaluatePresetStyleDouble(high.handleX.toDouble(), high), 0.01)
        }

        // 4) ELASTIC_OUT, ELASTIC_IN, BOUNCE_IN support full 2D (X = frequency/period, Y = height/restitution)
        val elOutFast = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.ELASTIC_OUT, 0.12f, 1.50f)
        )
        val elOutSlow = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.ELASTIC_OUT, 0.48f, 1.50f)
        )
        assertEquals(0.12f, elOutFast.handleX, 1e-6f)
        assertEquals(0.48f, elOutSlow.handleX, 1e-6f)
        assertEquals(1.50, KeyframeGraphService.evaluatePresetStyleDouble(0.12, elOutFast), 0.01)
        assertEquals(1.50, KeyframeGraphService.evaluatePresetStyleDouble(0.48, elOutSlow), 0.01)

        val elIn = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.ELASTIC_IN, 0.85f, -0.45f)
        )
        assertEquals(0.85f, elIn.handleX, 1e-6f)
        assertEquals(-0.45f, elIn.handleY, 1e-6f)
        assertEquals(-0.45, KeyframeGraphService.evaluatePresetStyleDouble(0.85, elIn), 0.015)

        val bounceIn = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(KeyframeGraphTab.BOUNCE_IN, 0.80f, 0.60f)
        )
        assertEquals(0.80f, bounceIn.handleX, 1e-6f)
        assertEquals(0.60f, bounceIn.handleY, 1e-6f)
        assertEquals(0.60, KeyframeGraphService.evaluatePresetStyleDouble(0.80, bounceIn), 0.02)
    }

    @Test
    fun extraVideoStyles_singlePointAndEndpointsValid() {
        val tabs = listOf(
            KeyframeGraphTab.CUBIC,
            KeyframeGraphTab.CUBIC_IN,
            KeyframeGraphTab.CUBIC_OUT,
            KeyframeGraphTab.QUART,
            KeyframeGraphTab.QUART_IN,
            KeyframeGraphTab.QUART_OUT,
            KeyframeGraphTab.CIRC,
            KeyframeGraphTab.CIRC_IN,
            KeyframeGraphTab.CIRC_OUT,
            KeyframeGraphTab.BACK_IN,
            KeyframeGraphTab.STUTTER_1,
            KeyframeGraphTab.STUTTER_2,
            KeyframeGraphTab.STUTTER_3,
            KeyframeGraphTab.DAMP_1,
            KeyframeGraphTab.DAMP_2,
            KeyframeGraphTab.DAMP_3,
            KeyframeGraphTab.DAMP_4,
            KeyframeGraphTab.DAMP_5,
            KeyframeGraphTab.DAMP_6
        )

        for (tab in tabs) {
            assertTrue("${tab.name} must use single adjustment point only", !tab.supportsSliderAndKeypoints)
            val h = KeyframeGraphService.defaultPresetHandle(tab)
            val data = PresetStyleCurveData(tab, h.x, h.y)
            assertEquals("${tab.name} start", 0.0, KeyframeGraphService.evaluatePresetStyleDouble(0.0, data), 1e-6)
            assertEquals("${tab.name} end", 1.0, KeyframeGraphService.evaluatePresetStyleDouble(1.0, data), 1e-6)
            assertEquals(
                "${tab.name} curve must pass directly through its adjustment dot",
                h.y.toDouble(),
                KeyframeGraphService.evaluatePresetStyleDouble(h.x.toDouble(), data),
                0.02
            )
            for (i in 0..100) {
                val y = KeyframeGraphService.evaluatePresetStyleDouble(i / 100.0, data)
                assertTrue("${tab.name} finite at $i", y.isFinite())
            }
        }

        // BACK_IN dips below 0.0 (mirror of BACK_OUT)
        val backInHandle = KeyframeGraphService.defaultPresetHandle(KeyframeGraphTab.BACK_IN)
        val backInMin = (0..100).minOf {
            KeyframeGraphService.evaluatePresetStyleDouble(
                it / 100.0,
                PresetStyleCurveData(KeyframeGraphTab.BACK_IN, backInHandle.x, backInHandle.y)
            )
        }
        assertTrue("BACK_IN must dip below 0.0, got $backInMin", backInMin < -0.1)

        // All DAMP_1..6 overshoot above 1.0
        listOf(
            KeyframeGraphTab.DAMP_1,
            KeyframeGraphTab.DAMP_2,
            KeyframeGraphTab.DAMP_3,
            KeyframeGraphTab.DAMP_4,
            KeyframeGraphTab.DAMP_5,
            KeyframeGraphTab.DAMP_6
        ).forEach { tab ->
            val h = KeyframeGraphService.defaultPresetHandle(tab)
            val maxY = (0..200).maxOf {
                KeyframeGraphService.evaluatePresetStyleDouble(it / 200.0, PresetStyleCurveData(tab, h.x, h.y))
            }
            assertTrue("${tab.name} must overshoot above 1.0, got $maxY", maxY > 1.05)
        }
    }
}
