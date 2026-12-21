package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BezierCurveData
import com.example.core.model.CurveEvaluationResult
import com.example.core.model.CurvePreset
import kotlin.math.abs

/**
 * High-precision Double-backed evaluation result preserving both
 * exact curve progress and analytical velocity (dy/dt).
 */
data class BezierDoubleResult(
    val normalizedTime: Double,
    val solvedU: Double,
    val progress: Double,
    val velocity: Double
)

/**
 * Pure Kotlin cubic Bezier curve engine with Double-precision internal math.
 * Solves X(u) = t using safeguarded Newton-Raphson with bounded binary search
 * fallback before returning Y(u) and analytical velocity dY/dX.
 *
 * Preserves the exact curve shape defined by the user's control handles
 * without flattening, rounding, or artificial smoothing.
 */
object BezierCurveService {

    private const val NEWTON_ITERATIONS = 10
    private const val BINARY_ITERATIONS = 48
    private const val EPSILON_X = 1e-10
    private const val EPSILON_U = 1e-12
    private const val MIN_DERIVATIVE = 1e-12

    fun presetCurve(preset: CurvePreset): BezierCurveData = when (preset) {
        CurvePreset.LINEAR -> BezierCurveData(
            controlPoint1 = BezierControlPoint(0.25f, 0.25f),
            controlPoint2 = BezierControlPoint(0.75f, 0.75f)
        )
        CurvePreset.EASE_IN -> BezierCurveData(
            controlPoint1 = BezierControlPoint(0.42f, 0.0f),
            controlPoint2 = BezierControlPoint(1.0f, 1.0f)
        )
        CurvePreset.EASE_OUT -> BezierCurveData(
            controlPoint1 = BezierControlPoint(0.0f, 0.0f),
            controlPoint2 = BezierControlPoint(0.58f, 1.0f)
        )
        CurvePreset.EASE_IN_OUT -> BezierCurveData(
            controlPoint1 = BezierControlPoint(0.42f, 0.0f),
            controlPoint2 = BezierControlPoint(0.58f, 1.0f)
        )
        CurvePreset.CUSTOM -> BezierCurveData(
            controlPoint1 = BezierControlPoint(0.35f, 0.0f),
            controlPoint2 = BezierControlPoint(0.65f, 1.0f)
        )
    }

    /**
     * Constrains handles to guarantee a single-valued, non-reversing X-to-Y time mapping.
     * X and Y are strictly sanitized and clamped within [0f, 1f] to prevent NaN and
     * unintended overshooting outside the keyframe range.
     */
    fun validateCurve(curve: BezierCurveData): BezierCurveData {
        val p1x = sanitize(curve.controlPoint1.x, 0.25f).coerceIn(0f, 1f)
        val p1y = sanitize(curve.controlPoint1.y, 0.25f).coerceIn(0f, 1f)
        val p2x = sanitize(curve.controlPoint2.x, 0.75f).coerceIn(0f, 1f)
        val p2y = sanitize(curve.controlPoint2.y, 0.75f).coerceIn(0f, 1f)
        return BezierCurveData(
            controlPoint1 = BezierControlPoint(p1x, p1y),
            controlPoint2 = BezierControlPoint(p2x, p2y)
        )
    }

    private fun sanitize(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback

    private fun sanitizeDouble(value: Double, fallback: Double): Double =
        if (value.isFinite()) value else fallback

    // ---- Double-precision cubic Bezier basis ----

    fun sampleXDouble(u: Double, p1x: Double, p2x: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * u * p1x + 3.0 * inv * u * u * p2x + u * u * u
    }

    fun sampleYDouble(u: Double, p1y: Double, p2y: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * u * p1y + 3.0 * inv * u * u * p2y + u * u * u
    }

    fun sampleDerivativeXDouble(u: Double, p1x: Double, p2x: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * p1x +
            6.0 * inv * u * (p2x - p1x) +
            3.0 * u * u * (1.0 - p2x)
    }

    fun sampleDerivativeYDouble(u: Double, p1y: Double, p2y: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * p1y +
            6.0 * inv * u * (p2y - p1y) +
            3.0 * u * u * (1.0 - p2y)
    }

    fun solveUForXDouble(targetX: Double, p1x: Double, p2x: Double): Double {
        val t = sanitizeDouble(targetX, 0.0).coerceIn(0.0, 1.0)
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0

        val c1x = sanitizeDouble(p1x, 0.25).coerceIn(0.0, 1.0)
        val c2x = sanitizeDouble(p2x, 0.75).coerceIn(0.0, 1.0)

        // Safeguarded Newton-Raphson with strict [lo, hi] bracketing
        var lo = 0.0
        var hi = 1.0
        var u = t
        for (i in 0 until NEWTON_ITERATIONS) {
            val x = sampleXDouble(u, c1x, c2x)
            val err = x - t
            if (abs(err) <= EPSILON_X || (hi - lo) <= EPSILON_U) {
                return u.coerceIn(0.0, 1.0)
            }
            if (err < 0.0) lo = u else hi = u
            val dx = sampleDerivativeXDouble(u, c1x, c2x)
            if (!dx.isFinite() || abs(dx) < MIN_DERIVATIVE) {
                u = (lo + hi) * 0.5
                continue
            }
            val next = u - err / dx
            u = if (next.isFinite() && next > lo && next < hi) {
                next
            } else {
                (lo + hi) * 0.5
            }
        }

        // Guaranteed-convergence binary search fallback
        for (i in 0 until BINARY_ITERATIONS) {
            val mid = (lo + hi) * 0.5
            val x = sampleXDouble(mid, c1x, c2x)
            if (abs(x - t) <= EPSILON_X || (hi - lo) <= EPSILON_U) {
                return mid.coerceIn(0.0, 1.0)
            }
            if (x < t) lo = mid else hi = mid
        }
        return ((lo + hi) * 0.5).coerceIn(0.0, 1.0)
    }

    /**
     * Exact Double-precision evaluation returning progress and analytical velocity.
     * Used by the keyframe interpolation pipeline for subpixel, jitter-free playback & export.
     */
    fun evaluateDouble(normalizedTime: Double, curve: BezierCurveData): BezierDoubleResult {
        val valid = validateCurve(curve)
        val p1x = valid.controlPoint1.x.toDouble()
        val p1y = valid.controlPoint1.y.toDouble()
        val p2x = valid.controlPoint2.x.toDouble()
        val p2y = valid.controlPoint2.y.toDouble()

        val t = sanitizeDouble(normalizedTime, 0.0).coerceIn(0.0, 1.0)
        if (t <= 0.0) {
            val v0 = if (p1x > MIN_DERIVATIVE) (p1y / p1x).coerceIn(0.0, 1e6) else 0.0
            return BezierDoubleResult(0.0, 0.0, 0.0, v0)
        }
        if (t >= 1.0) {
            val denom = 1.0 - p2x
            val v1 = if (denom > MIN_DERIVATIVE) ((1.0 - p2y) / denom).coerceIn(0.0, 1e6) else 0.0
            return BezierDoubleResult(1.0, 1.0, 1.0, v1)
        }

        // Exact identity when both control points lie directly on the diagonal y = x
        if (abs(p1x - p1y) <= EPSILON_U && abs(p2x - p2y) <= EPSILON_U) {
            return BezierDoubleResult(t, t, t, 1.0)
        }

        val u = solveUForXDouble(t, p1x, p2x)
        val y = sampleYDouble(u, p1y, p2y)
        val safeY = if (y.isFinite()) y.coerceIn(0.0, 1.0) else t
        val dx = sampleDerivativeXDouble(u, p1x, p2x)
        val dy = sampleDerivativeYDouble(u, p1y, p2y)
        val velocity = if (dx.isFinite() && dy.isFinite() && abs(dx) > MIN_DERIVATIVE) {
            (dy / dx).coerceIn(-1e6, 1e6)
        } else {
            0.0
        }
        return BezierDoubleResult(
            normalizedTime = t,
            solvedU = u,
            progress = safeY,
            velocity = velocity
        )
    }

    // ---- Float-compatible API delegating directly to Double engine ----

    fun sampleX(u: Float, p1x: Float, p2x: Float): Float =
        sampleXDouble(u.toDouble(), p1x.toDouble(), p2x.toDouble()).toFloat()

    fun sampleY(u: Float, p1y: Float, p2y: Float): Float =
        sampleYDouble(u.toDouble(), p1y.toDouble(), p2y.toDouble()).toFloat()

    fun sampleDerivativeX(u: Float, p1x: Float, p2x: Float): Float =
        sampleDerivativeXDouble(u.toDouble(), p1x.toDouble(), p2x.toDouble()).toFloat()

    fun solveUForX(targetX: Float, curve: BezierCurveData): Float {
        val valid = validateCurve(curve)
        return solveUForXDouble(
            targetX.toDouble(),
            valid.controlPoint1.x.toDouble(),
            valid.controlPoint2.x.toDouble()
        ).toFloat()
    }

    fun evaluate(normalizedTime: Float, curve: BezierCurveData): CurveEvaluationResult {
        val result = evaluateDouble(normalizedTime.toDouble(), curve)
        return CurveEvaluationResult(
            normalizedTime = result.normalizedTime.toFloat(),
            solvedU = result.solvedU.toFloat(),
            progress = result.progress.toFloat()
        )
    }
}

object AnimationCurveEvaluationService {
    fun evaluateProgress(normalizedTime: Float, curve: BezierCurveData): Float {
        return BezierCurveService.evaluateDouble(normalizedTime.toDouble(), curve).progress.toFloat()
    }

    fun evaluateProgressDouble(normalizedTime: Double, curve: BezierCurveData): Double {
        return BezierCurveService.evaluateDouble(normalizedTime, curve).progress
    }

    fun evaluateResult(normalizedTime: Float, curve: BezierCurveData): CurveEvaluationResult {
        return BezierCurveService.evaluate(normalizedTime, curve)
    }

    fun evaluateResultDouble(normalizedTime: Double, curve: BezierCurveData): BezierDoubleResult {
        return BezierCurveService.evaluateDouble(normalizedTime, curve)
    }
}
