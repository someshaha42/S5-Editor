package com.example.core.service

import com.example.core.model.BounceCurveData
import com.example.core.model.StepCurveData
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Pure Kotlin evaluation engines for the Bounce/Oscillate and Step/Staircase
 * keyframe easing graphs with Double-precision internal math to eliminate
 * cumulative timing/amplitude drift and quantization jitter.
 */
object KeyframeGraphService {

    const val MIN_BOUNCE_X = 0.02f
    const val MAX_BOUNCE_X = 0.98f
    const val MIN_STEP_COUNT = 1
    const val MAX_STEP_COUNT = 20

    private const val MAX_BOUNCES = 96
    private const val BOUNCE_NEGLIGIBLE_DEPTH = 1e-4

    fun sanitizeBounce(data: BounceCurveData): BounceCurveData {
        val hx = if (data.handleX.isFinite()) data.handleX.coerceIn(MIN_BOUNCE_X, MAX_BOUNCE_X) else 0.25f
        val hy = if (data.handleY.isFinite()) data.handleY.coerceIn(0f, 1f) else 0.25f
        return BounceCurveData(handleX = hx, handleY = hy)
    }

    fun sanitizeStep(data: StepCurveData): StepCurveData {
        val count = data.stepCount.coerceIn(MIN_STEP_COUNT, MAX_STEP_COUNT)
        val ramp = if (data.rampSmoothness.isFinite()) data.rampSmoothness.coerceIn(0f, 1f) else 0f
        val strength = if (data.strength.isFinite()) data.strength.coerceIn(0f, 1f) else 1f
        return StepCurveData(
            stepCount = count,
            rampSmoothness = ramp,
            strength = strength
        )
    }

    /**
     * Double-precision damped parabolic bounce evaluation:
     * - Starts at (0, 0) with rounded valley
     * - Reaches a sharp peak at y = 1.0 halfway to [BounceCurveData.handleX]
     * - Passes right through the first rounded valley at (handleX, handleY)
     * - Subsequent bounces decay in amplitude by (1 - handleY) and shorten naturally,
     *   plateauing flat at y = 1.0 once energy dissipates below 1e-4.
     * - Ends cleanly at (1, 1).
     */
    fun evaluateBounceDouble(normalizedTime: Double, rawData: BounceCurveData): Double {
        if (!normalizedTime.isFinite() || normalizedTime <= 0.0) return 0.0
        if (normalizedTime >= 1.0) return 1.0

        val data = sanitizeBounce(rawData)
        val hx = data.handleX.toDouble()
        val hy = data.handleY.toDouble()
        val restitution = (1.0 - hy).coerceIn(0.0, 1.0)

        // When handleY is practically 1.0, shoot straight to 1.0 and hold flat.
        if (restitution < 0.005) {
            val riseEnd = (hx * 0.5).coerceAtLeast(0.01)
            return if (normalizedTime >= riseEnd) {
                1.0
            } else {
                val u = (normalizedTime / riseEnd).coerceIn(0.0, 1.0)
                u * u
            }
        }

        var tStart = 0.0
        var depthStart = 1.0

        for (k in 0 until MAX_BOUNCES) {
            val depthEnd = if (restitution >= 0.995) 1.0 else depthStart * restitution
            val period = if (restitution >= 0.995) {
                hx
            } else {
                (hx * restitution.pow(k * 0.42)).coerceAtLeast(0.018)
            }
            val tEnd = tStart + period
            val tPeak = tStart + period * 0.5

            if (normalizedTime <= tEnd || k == MAX_BOUNCES - 1) {
                val half = (period * 0.5).coerceAtLeast(1e-9)
                val value = if (normalizedTime <= tPeak) {
                    // Rising parabolic arch: smooth U-valley -> sharp peak at 1.0
                    val u = ((normalizedTime - tStart) / half).coerceIn(0.0, 1.0)
                    (1.0 - depthStart) + depthStart * (u * u)
                } else {
                    // Falling parabolic arch: sharp peak at 1.0 -> smooth U-valley at (1 - depthEnd)
                    val u = ((normalizedTime - tPeak) / half).coerceIn(0.0, 1.0)
                    val inv = 1.0 - u
                    (1.0 - depthEnd) + depthEnd * (inv * inv)
                }
                return if (value.isFinite()) value.coerceIn(0.0, 1.0) else 1.0
            }

            // Plateau flat at 1.0 once bounce energy is negligible.
            if (depthEnd < BOUNCE_NEGLIGIBLE_DEPTH) return 1.0

            tStart = tEnd
            depthStart = depthEnd
            if (tStart >= 1.0) return 1.0
        }
        return 1.0
    }

    fun evaluateBounce(normalizedTime: Float, rawData: BounceCurveData): Float =
        evaluateBounceDouble(normalizedTime.toDouble(), rawData).toFloat()

    /**
     * Double-precision staircase/step easing curve evaluation:
     * - [StepCurveData.stepCount]: number of steps across [0, 1]
     * - [StepCurveData.rampSmoothness]: 0f = sharp vertical 90° steps, 1f = continuous wavy ramp
     * - [StepCurveData.strength]: blends between linear progress (0f) and step curve (1f)
     */
    fun evaluateStepDouble(normalizedTime: Double, rawData: StepCurveData): Double {
        if (!normalizedTime.isFinite() || normalizedTime <= 0.0) return 0.0
        if (normalizedTime >= 1.0) return 1.0

        val data = sanitizeStep(rawData)
        val n = data.stepCount
        val nDouble = n.toDouble()
        val ramp = data.rampSmoothness.toDouble()
        val strength = data.strength.toDouble()

        val scaled = normalizedTime * nDouble
        val idx = floor(scaled).toInt().coerceIn(0, n - 1)
        val local = (scaled - idx.toDouble()).coerceIn(0.0, 1.0)

        val baseY = idx.toDouble() / nDouble
        val stepH = 1.0 / nDouble

        val steppedLocal = when {
            ramp <= 0.005 -> 0.0
            ramp >= 0.995 -> {
                val wave = local - (sin(2.0 * PI * local) / (2.0 * PI)) * 0.45
                wave.coerceIn(0.0, 1.0)
            }
            else -> {
                val rampStart = 1.0 - ramp
                if (local <= rampStart) {
                    0.0
                } else {
                    val u = ((local - rampStart) / ramp).coerceIn(0.0, 1.0)
                    u * u * (3.0 - 2.0 * u)
                }
            }
        }

        val pureStep = (baseY + stepH * steppedLocal).coerceIn(0.0, 1.0)
        val blended = normalizedTime + (pureStep - normalizedTime) * strength
        return if (blended.isFinite()) blended.coerceIn(0.0, 1.0) else normalizedTime
    }

    fun evaluateStep(normalizedTime: Float, rawData: StepCurveData): Float =
        evaluateStepDouble(normalizedTime.toDouble(), rawData).toFloat()
}
