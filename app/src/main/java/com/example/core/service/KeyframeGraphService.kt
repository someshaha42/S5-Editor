package com.example.core.service

import com.example.core.model.BounceCurveData
import com.example.core.model.StepCurveData
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Pure Kotlin evaluation engines for the Bounce/Oscillate and Step/Staircase
 * keyframe easing graphs matching the Alight Motion style curve editor.
 */
object KeyframeGraphService {

    const val MIN_BOUNCE_X = 0.02f
    const val MAX_BOUNCE_X = 0.98f
    const val MIN_STEP_COUNT = 1
    const val MAX_STEP_COUNT = 20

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
     * Evaluates a damped parabolic bounce wave whose:
     * - Starts at (0, 0) with rounded valley
     * - Reaches a sharp peak at y = 1.0 halfway to [BounceCurveData.handleX]
     * - Passes right through the first rounded valley at (handleX, handleY)
     * - Subsequent bounces decay in amplitude by (1 - handleY) and shorten naturally,
     *   plateauing flat at y = 1.0 once energy dissipates.
     * - Ends cleanly at (1, 1).
     */
    fun evaluateBounce(normalizedTime: Float, rawData: BounceCurveData): Float {
        if (!normalizedTime.isFinite() || normalizedTime <= 0f) return 0f
        if (normalizedTime >= 1f) return 1f

        val data = sanitizeBounce(rawData)
        val hx = data.handleX
        val hy = data.handleY
        val restitution = (1f - hy).coerceIn(0f, 1f)

        // When handleY is practically 1.0, shoot straight to 1.0 and hold flat.
        if (restitution < 0.005f) {
            val riseEnd = (hx * 0.5f).coerceAtLeast(0.01f)
            return if (normalizedTime >= riseEnd) {
                1f
            } else {
                val u = (normalizedTime / riseEnd).coerceIn(0f, 1f)
                u * u
            }
        }

        val maxBounces = 72
        var tStart = 0f
        var depthStart = 1f

        for (k in 0 until maxBounces) {
            val depthEnd = if (restitution >= 0.995f) 1f else depthStart * restitution
            val period = if (restitution >= 0.995f) {
                hx
            } else {
                (hx * restitution.pow(k * 0.42f)).coerceAtLeast(0.018f)
            }
            val tEnd = tStart + period
            val tPeak = tStart + period * 0.5f

            if (normalizedTime <= tEnd || k == maxBounces - 1) {
                val half = (period * 0.5f).coerceAtLeast(1e-5f)
                val value = if (normalizedTime <= tPeak) {
                    // Rising parabolic arch: smooth U-valley -> sharp ∧-peak at 1.0
                    val u = ((normalizedTime - tStart) / half).coerceIn(0f, 1f)
                    (1f - depthStart) + depthStart * (u * u)
                } else {
                    // Falling parabolic arch: sharp ∧-peak at 1.0 -> smooth U-valley at (1 - depthEnd)
                    val u = ((normalizedTime - tPeak) / half).coerceIn(0f, 1f)
                    val inv = 1f - u
                    (1f - depthEnd) + depthEnd * (inv * inv)
                }
                return value.coerceIn(0f, 1f)
            }

            // Plateau flat at 1.0 once bounce energy is negligible.
            if (depthEnd < 0.008f) return 1f

            tStart = tEnd
            depthStart = depthEnd
            if (tStart >= 1f) return 1f
        }
        return 1f
    }

    /**
     * Evaluates a customizable staircase/step easing curve:
     * - [StepCurveData.stepCount]: number of steps across [0, 1]
     * - [StepCurveData.rampSmoothness]: 0f = sharp vertical 90° steps, 1f = continuous wavy ramp
     * - [StepCurveData.strength]: blends between linear progress (0f) and step curve (1f)
     */
    fun evaluateStep(normalizedTime: Float, rawData: StepCurveData): Float {
        if (!normalizedTime.isFinite() || normalizedTime <= 0f) return 0f
        if (normalizedTime >= 1f) return 1f

        val data = sanitizeStep(rawData)
        val n = data.stepCount
        val scaled = normalizedTime * n
        val idx = floor(scaled).toInt().coerceIn(0, n - 1)
        val local = (scaled - idx).coerceIn(0f, 1f)

        val baseY = idx.toFloat() / n.toFloat()
        val stepH = 1f / n.toFloat()

        val steppedLocal = when {
            data.rampSmoothness <= 0.005f -> 0f
            data.rampSmoothness >= 0.995f -> {
                // Gentle wavy diagonal matching video when white handle is dragged all the way right
                val wave = local - (sin(2.0 * PI * local) / (2.0 * PI)).toFloat() * 0.45f
                wave.coerceIn(0f, 1f)
            }
            else -> {
                val rampStart = 1f - data.rampSmoothness
                if (local <= rampStart) {
                    0f
                } else {
                    val u = ((local - rampStart) / data.rampSmoothness).coerceIn(0f, 1f)
                    // Smooth S-blend across the riser width
                    u * u * (3f - 2f * u)
                }
            }
        }

        val pureStep = (baseY + stepH * steppedLocal).coerceIn(0f, 1f)
        val blended = normalizedTime + (pureStep - normalizedTime) * data.strength
        return blended.coerceIn(0f, 1f)
    }
}
