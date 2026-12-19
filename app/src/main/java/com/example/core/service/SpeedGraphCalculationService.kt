package com.example.core.service

import com.example.core.model.SpeedGraphData
import com.example.core.model.SpeedGraphEvaluationResult
import com.example.core.model.SpeedGraphPoint
import com.example.core.model.SpeedGraphPreset
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Point-based Speed Graph calculation engine.
 * Uses Fritsch-Carlson Monotone Cubic Hermite interpolation so curves smoothly connect
 * arbitrary intermediate points with NO unwanted oscillations and NO negative speeds.
 * Converts speed profile v(t) into normalized animation progress P(t) = ∫₀ᵗ v(x)dx / ∫₀¹ v(x)dx.
 */
object SpeedGraphCalculationService {

    private const val INTEGRATION_SAMPLES = 160
    private const val MIN_POINT_GAP = 0.02f
    private const val MIN_SPEED_FLOOR = 0.05f

    fun presetPoints(preset: SpeedGraphPreset): List<SpeedGraphPoint> = when (preset) {
        SpeedGraphPreset.CONSTANT -> emptyList()
        SpeedGraphPreset.SPEED_UP -> listOf(
            pt(0.25f, 0.55f),
            pt(0.65f, 1.45f)
        )
        SpeedGraphPreset.SLOW_DOWN -> listOf(
            pt(0.25f, 1.85f),
            pt(0.75f, 0.55f)
        )
        SpeedGraphPreset.FAST_START -> listOf(
            pt(0.18f, 2.3f),
            pt(0.55f, 0.8f)
        )
        SpeedGraphPreset.SLOW_START -> listOf(
            pt(0.22f, 0.35f),
            pt(0.65f, 1.75f)
        )
        SpeedGraphPreset.FAST_MIDDLE -> listOf(
            pt(0.22f, 0.55f),
            pt(0.50f, 2.45f),
            pt(0.78f, 0.55f)
        )
        SpeedGraphPreset.SLOW_MIDDLE -> listOf(
            pt(0.20f, 1.95f),
            pt(0.50f, 0.35f),
            pt(0.80f, 1.95f)
        )
        SpeedGraphPreset.FAST_END -> listOf(
            pt(0.35f, 0.65f),
            pt(0.78f, 2.35f)
        )
        SpeedGraphPreset.CUSTOM -> listOf(
            pt(0.30f, 2.0f),
            pt(0.55f, 0.65f),
            pt(0.78f, 2.0f)
        )
    }

    private fun pt(x: Float, speed: Float) =
        SpeedGraphPoint(id = UUID.randomUUID().toString(), x = x, speed = speed)

    fun sortedValidPoints(data: SpeedGraphData): List<SpeedGraphPoint> {
        val clamped = data.points.map {
            it.copy(
                x = if (it.x.isFinite()) it.x.coerceIn(MIN_POINT_GAP, 1f - MIN_POINT_GAP) else 0.5f,
                speed = if (it.speed.isFinite()) it.speed.coerceIn(0f, data.maxSpeed) else 1f
            )
        }.sortedBy { it.x }

        val deduped = mutableListOf<SpeedGraphPoint>()
        for (p in clamped) {
            if (deduped.isEmpty() || abs(p.x - deduped.last().x) >= MIN_POINT_GAP * 0.5f) {
                deduped.add(p)
            }
        }
        return deduped
    }

    /**
     * Builds the full knot list including fixed boundary anchor knots at x=0 and x=1.
     * For flat default graph (no points), boundary speed is 1.0 -> constant rate.
     */
    private fun buildKnots(data: SpeedGraphData): Pair<FloatArray, FloatArray> {
        val inner = sortedValidPoints(data)
        val n = inner.size + 2
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        val boundaryY = if (inner.isEmpty()) 1.0f else 1.0f
        xs[0] = 0f
        ys[0] = boundaryY
        inner.forEachIndexed { idx, p ->
            xs[idx + 1] = p.x
            ys[idx + 1] = p.speed.coerceIn(0f, data.maxSpeed)
        }
        xs[n - 1] = 1f
        ys[n - 1] = boundaryY
        return xs to ys
    }

    /**
     * Computes Fritsch-Carlson monotone cubic Hermite tangents for smooth peaks/valleys
     * with no overshoot.
     */
    private fun computeTangents(xs: FloatArray, ys: FloatArray): FloatArray {
        val n = xs.size
        val m = FloatArray(n)
        if (n < 2) return m
        val delta = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            val h = max(xs[i + 1] - xs[i], 1e-5f)
            delta[i] = (ys[i + 1] - ys[i]) / h
        }
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]
        for (i in 1 until n - 1) {
            if (delta[i - 1] * delta[i] <= 0f) {
                m[i] = 0f
            } else {
                m[i] = (delta[i - 1] + delta[i]) * 0.5f
            }
        }
        for (i in 0 until n - 1) {
            if (abs(delta[i]) < 1e-6f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val a = m[i] / delta[i]
                val b = m[i + 1] / delta[i]
                val sumSq = a * a + b * b
                if (sumSq > 9f) {
                    val tau = 3f / kotlin.math.sqrt(sumSq)
                    m[i] = tau * a * delta[i]
                    m[i + 1] = tau * b * delta[i]
                }
            }
        }
        return m
    }

    fun evaluateSpeed(normalizedTime: Float, data: SpeedGraphData): Float {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0f, 1f) else 0f
        if (data.points.isEmpty()) return 1.0f
        val (xs, ys) = buildKnots(data)
        val ms = computeTangents(xs, ys)
        return evaluateHermite(t, xs, ys, ms, data.maxSpeed)
    }

    private fun evaluateHermite(
        t: Float,
        xs: FloatArray,
        ys: FloatArray,
        ms: FloatArray,
        maxSpeed: Float
    ): Float {
        val n = xs.size
        if (t <= xs[0]) return ys[0].coerceIn(0f, maxSpeed)
        if (t >= xs[n - 1]) return ys[n - 1].coerceIn(0f, maxSpeed)

        var seg = 0
        for (i in 0 until n - 1) {
            if (t >= xs[i] && t <= xs[i + 1]) {
                seg = i
                break
            }
        }
        val h = max(xs[seg + 1] - xs[seg], 1e-5f)
        val s = ((t - xs[seg]) / h).coerceIn(0f, 1f)
        val s2 = s * s
        val s3 = s2 * s

        val h00 = 2f * s3 - 3f * s2 + 1f
        val h10 = s3 - 2f * s2 + s
        val h01 = -2f * s3 + 3f * s2
        val h11 = s3 - s2

        val y = h00 * ys[seg] + h10 * h * ms[seg] + h01 * ys[seg + 1] + h11 * h * ms[seg + 1]
        return if (y.isFinite()) y.coerceIn(0f, maxSpeed) else 1f
    }

    /**
     * Generates a precomputed cumulative area table for deterministic O(1) playback evaluation.
     */
    fun buildCumulativeProgressLut(data: SpeedGraphData, samples: Int = INTEGRATION_SAMPLES): FloatArray {
        val lut = FloatArray(samples + 1)
        if (data.points.isEmpty()) {
            for (i in 0..samples) lut[i] = i.toFloat() / samples.toFloat()
            return lut
        }
        val (xs, ys) = buildKnots(data)
        val ms = computeTangents(xs, ys)
        val dt = 1f / samples.toFloat()
        var prevV = max(evaluateHermite(0f, xs, ys, ms, data.maxSpeed), MIN_SPEED_FLOOR)
        var area = 0f
        lut[0] = 0f
        for (i in 1..samples) {
            val t = i * dt
            val v = max(evaluateHermite(t, xs, ys, ms, data.maxSpeed), MIN_SPEED_FLOOR)
            area += 0.5f * (prevV + v) * dt
            lut[i] = area
            prevV = v
        }
        val total = max(area, 1e-5f)
        for (i in 0..samples) {
            lut[i] = (lut[i] / total).coerceIn(0f, 1f)
        }
        lut[0] = 0f
        lut[samples] = 1f
        return lut
    }

    fun evaluate(normalizedTime: Float, data: SpeedGraphData): SpeedGraphEvaluationResult {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0f, 1f) else 0f
        if (data.points.isEmpty()) {
            return SpeedGraphEvaluationResult(t, 1.0f, t)
        }
        val speed = evaluateSpeed(t, data)
        val lut = buildCumulativeProgressLut(data)
        val scaled = t * (lut.size - 1)
        val idx0 = scaled.toInt().coerceIn(0, lut.lastIndex)
        val idx1 = min(idx0 + 1, lut.lastIndex)
        val frac = scaled - idx0
        val progress = lut[idx0] + (lut[idx1] - lut[idx0]) * frac
        return SpeedGraphEvaluationResult(
            normalizedTime = t,
            instantSpeed = speed,
            cumulativeProgress = progress.coerceIn(0f, 1f)
        )
    }

    fun canInsertAt(x: Float, existing: List<SpeedGraphPoint>): Boolean {
        val clampedX = x.coerceIn(MIN_POINT_GAP, 1f - MIN_POINT_GAP)
        return existing.none { abs(it.x - clampedX) < MIN_POINT_GAP }
    }
}

object SpeedGraphEvaluationService {
    fun evaluateProgress(normalizedTime: Float, data: SpeedGraphData): Float {
        return SpeedGraphCalculationService.evaluate(normalizedTime, data).cumulativeProgress
    }

    fun evaluateResult(normalizedTime: Float, data: SpeedGraphData): SpeedGraphEvaluationResult {
        return SpeedGraphCalculationService.evaluate(normalizedTime, data)
    }
}
