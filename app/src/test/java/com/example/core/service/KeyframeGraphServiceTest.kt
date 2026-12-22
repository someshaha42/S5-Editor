package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BounceCurveData
import com.example.core.model.InterpolationMode
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeData
import com.example.core.model.LineCurveData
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
    fun interpolationService_dispatchesLineCurveWithAndWithoutCustomPoints() {
        val startLine = KeyframeData(
            id = "l1",
            objectId = "o",
            timestampUs = 0L,
            transform = TransformState(),
            interpolation = InterpolationSettings(
                mode = InterpolationMode.LINE_CURVE,
                lineCurve = LineCurveData(BezierControlPoint(0f, 0.25f), BezierControlPoint(1f, 0.75f))
            )
        )
        assertEquals(0.50, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.5, startLine), 1e-5)

        val (pts, _) = KeyframeGraphService.addOrUpdateCustomPoint(emptyList(), 0.5f, 0.9f)
        val startLineCustom = startLine.copy(
            interpolation = startLine.interpolation.copy(customPoints = pts)
        )
        assertEquals(0.90, KeyframeInterpolationService.evaluateSegmentProgressDouble(0.5, startLineCustom), 1e-3)
    }
}
