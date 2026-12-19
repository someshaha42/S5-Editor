package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BezierCurveData
import com.example.core.model.CurveEvaluationResult
import com.example.core.model.CurvePreset
import kotlin.math.abs

/**
 * Pure Kotlin cubic Bezier curve engine.
 * Solves X(u) = t using safeguarded Newton-Raphson + bounded binary search
 * before returning Y(u) as normalized animation progress.
 */
object BezierCurveService {

    private const val NEWTON_ITERATIONS = 8
    private const val BINARY_ITERATIONS = 16
    private const val EPSILON = 1e-6f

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
     * X is strictly clamped within [0f, 1f]; Y allows slight overshoot clamping to [-0.3f, 1.3f]
     * or [0f, 1f] safely without NaN.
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

    fun sampleX(u: Float, p1x: Float, p2x: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1x + 3f * inv * u * u * p2x + u * u * u
    }

    fun sampleY(u: Float, p1y: Float, p2y: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * p1y + 3f * inv * u * u * p2y + u * u * u
    }

    fun sampleDerivativeX(u: Float, p1x: Float, p2x: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * p1x +
            6f * inv * u * (p2x - p1x) +
            3f * u * u * (1f - p2x)
    }

    fun solveUForX(targetX: Float, curve: BezierCurveData): Float {
        val valid = validateCurve(curve)
        val p1x = valid.controlPoint1.x
        val p2x = valid.controlPoint2.x
        val t = targetX.coerceIn(0f, 1f)
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        if (abs(p1x - valid.controlPoint1.y) < EPSILON &&
            abs(p2x - valid.controlPoint2.y) < EPSILON &&
            abs(p1x - 0.25f) < 0.01f && abs(p2x - 0.75f) < 0.01f
        ) {
            // Fast path when linear
        }

        // Safeguarded Newton-Raphson
        var lo = 0f
        var hi = 1f
        var u = t
        for (i in 0 until NEWTON_ITERATIONS) {
            val x = sampleX(u, p1x, p2x)
            val err = x - t
            if (abs(err) < EPSILON) return u.coerceIn(0f, 1f)
            if (err < 0f) lo = u else hi = u
            val dx = sampleDerivativeX(u, p1x, p2x)
            if (abs(dx) < 1e-5f) break
            val next = u - err / dx
            u = if (next in lo..hi && next.isFinite()) next else (lo + hi) * 0.5f
        }

        // Fallback bounded binary search for guaranteed convergence
        for (i in 0 until BINARY_ITERATIONS) {
            val mid = (lo + hi) * 0.5f
            val x = sampleX(mid, p1x, p2x)
            if (abs(x - t) < EPSILON) return mid
            if (x < t) lo = mid else hi = mid
        }
        return ((lo + hi) * 0.5f).coerceIn(0f, 1f)
    }

    fun evaluate(normalizedTime: Float, curve: BezierCurveData): CurveEvaluationResult {
        val valid = validateCurve(curve)
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0f, 1f) else 0f
        if (t <= 0f) return CurveEvaluationResult(0f, 0f, 0f)
        if (t >= 1f) return CurveEvaluationResult(1f, 1f, 1f)
        val u = solveUForX(t, valid)
        val y = sampleY(u, valid.controlPoint1.y, valid.controlPoint2.y)
        val safeY = if (y.isFinite()) y.coerceIn(0f, 1f) else t
        return CurveEvaluationResult(normalizedTime = t, solvedU = u, progress = safeY)
    }
}

object AnimationCurveEvaluationService {
    fun evaluateProgress(normalizedTime: Float, curve: BezierCurveData): Float {
        return BezierCurveService.evaluate(normalizedTime, curve).progress
    }

    fun evaluateResult(normalizedTime: Float, curve: BezierCurveData): CurveEvaluationResult {
        return BezierCurveService.evaluate(normalizedTime, curve)
    }
}
