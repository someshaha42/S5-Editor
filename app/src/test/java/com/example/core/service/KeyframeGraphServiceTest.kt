package com.example.core.service

import com.example.core.model.BounceCurveData
import com.example.core.model.InterpolationMode
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeData
import com.example.core.model.StepCurveData
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
