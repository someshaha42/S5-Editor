package com.example.core.service

import com.example.core.model.SpeedGraphData
import com.example.core.model.SpeedGraphEvaluationResult
import com.example.core.model.SpeedGraphPoint
import com.example.core.model.SpeedGraphPreset
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * High-precision Double-backed Speed Graph evaluation result.
 */
data class SpeedGraphDoubleResult(
    val normalizedTime: Double,
    val instantSpeed: Double,
    val cumulativeProgress: Double
)

/**
 * Point-based Speed Graph calculation engine with Double-precision
 * Fritsch-Carlson Monotone Cubic Hermite interpolation and a bounded
 * thread-safe LUT cache for deterministic O(1) playback & export evaluation.
 *
 * Converts speed profile v(t) into normalized animation progress
 * P(t) = integral(0..t, v(x)dx) / integral(0..1, v(x)dx).
 */
object SpeedGraphCalculationService {

    private const val INTEGRATION_SAMPLES = 512
    private const val MIN_POINT_GAP = 0.02
    private const val MIN_SPEED_FLOOR = 0.05
    private const val MAX_CACHE_ENTRIES = 32

    private class CompiledSpeedGraph(
        val xs: DoubleArray,
        val ys: DoubleArray,
        val ms: DoubleArray,
        val maxSpeed: Double,
        val progressLut: DoubleArray
    )

    private data class CacheKey(
        val maxSpeedBits: Int,
        val pointCoords: LongArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is CacheKey) return false
            return maxSpeedBits == other.maxSpeedBits && pointCoords.contentEquals(other.pointCoords)
        }

        override fun hashCode(): Int =
            31 * maxSpeedBits + pointCoords.contentHashCode()
    }

    private val cacheLock = Any()
    private val compiledCache = object : LinkedHashMap<CacheKey, CompiledSpeedGraph>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CompiledSpeedGraph>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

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

    private fun sanitizeMaxSpeed(raw: Float): Double =
        if (raw.isFinite() && raw > 0f) raw.toDouble() else 3.0

    fun sortedValidPoints(data: SpeedGraphData): List<SpeedGraphPoint> {
        val maxS = sanitizeMaxSpeed(data.maxSpeed).toFloat()
        val gapF = MIN_POINT_GAP.toFloat()
        val clamped = data.points.map {
            it.copy(
                x = if (it.x.isFinite()) it.x.coerceIn(gapF, 1f - gapF) else 0.5f,
                speed = if (it.speed.isFinite()) it.speed.coerceIn(0f, maxS) else 1f
            )
        }.sortedBy { it.x }

        val deduped = mutableListOf<SpeedGraphPoint>()
        for (p in clamped) {
            if (deduped.isEmpty() || abs(p.x - deduped.last().x) >= gapF * 0.5f) {
                deduped.add(p)
            }
        }
        return deduped
    }

    private fun buildCacheKey(data: SpeedGraphData): CacheKey {
        val pts = data.points
        val coords = LongArray(pts.size)
        for (i in pts.indices) {
            val xBits = pts[i].x.toRawBits().toLong() and 0xFFFFFFFFL
            val yBits = pts[i].speed.toRawBits().toLong() and 0xFFFFFFFFL
            coords[i] = (xBits shl 32) or yBits
        }
        return CacheKey(data.maxSpeed.toRawBits(), coords)
    }

    private fun getOrCompile(data: SpeedGraphData): CompiledSpeedGraph {
        val key = buildCacheKey(data)
        synchronized(cacheLock) {
            compiledCache[key]?.let { return it }
        }
        val compiled = compile(data)
        synchronized(cacheLock) {
            compiledCache[key] = compiled
        }
        return compiled
    }

    private fun compile(data: SpeedGraphData): CompiledSpeedGraph {
        val maxSpeed = sanitizeMaxSpeed(data.maxSpeed)
        val (xs, ys) = buildKnotsDouble(data, maxSpeed)
        val ms = computeTangentsDouble(xs, ys)
        val lut = buildLutFromKnots(xs, ys, ms, maxSpeed, INTEGRATION_SAMPLES)
        return CompiledSpeedGraph(xs, ys, ms, maxSpeed, lut)
    }

    private fun buildKnotsDouble(data: SpeedGraphData, maxSpeed: Double): Pair<DoubleArray, DoubleArray> {
        val inner = sortedValidPoints(data)
        val n = inner.size + 2
        val xs = DoubleArray(n)
        val ys = DoubleArray(n)
        val boundaryY = 1.0
        xs[0] = 0.0
        ys[0] = boundaryY
        inner.forEachIndexed { idx, p ->
            xs[idx + 1] = p.x.toDouble()
            ys[idx + 1] = p.speed.toDouble().coerceIn(0.0, maxSpeed)
        }
        xs[n - 1] = 1.0
        ys[n - 1] = boundaryY
        return xs to ys
    }

    private fun computeTangentsDouble(xs: DoubleArray, ys: DoubleArray): DoubleArray {
        val n = xs.size
        val m = DoubleArray(n)
        if (n < 2) return m
        val delta = DoubleArray(n - 1)
        for (i in 0 until n - 1) {
            val h = max(xs[i + 1] - xs[i], 1e-9)
            delta[i] = (ys[i + 1] - ys[i]) / h
        }
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (delta[i - 1] * delta[i] <= 0.0) {
                0.0
            } else {
                (delta[i - 1] + delta[i]) * 0.5
            }
        }
        for (i in 0 until n - 1) {
            if (abs(delta[i]) < 1e-12) {
                m[i] = 0.0
                m[i + 1] = 0.0
            } else {
                val a = m[i] / delta[i]
                val b = m[i + 1] / delta[i]
                val sumSq = a * a + b * b
                if (sumSq > 9.0) {
                    val tau = 3.0 / sqrt(sumSq)
                    m[i] = tau * a * delta[i]
                    m[i + 1] = tau * b * delta[i]
                }
            }
        }
        return m
    }

    private fun evaluateHermiteDouble(
        t: Double,
        xs: DoubleArray,
        ys: DoubleArray,
        ms: DoubleArray,
        maxSpeed: Double
    ): Double {
        val n = xs.size
        if (t <= xs[0]) return ys[0].coerceIn(0.0, maxSpeed)
        if (t >= xs[n - 1]) return ys[n - 1].coerceIn(0.0, maxSpeed)

        // Binary search segment lookup
        var lo = 0
        var hi = n - 2
        var seg = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            when {
                t < xs[mid] -> hi = mid - 1
                t > xs[mid + 1] -> lo = mid + 1
                else -> {
                    seg = mid
                    break
                }
            }
        }

        val h = max(xs[seg + 1] - xs[seg], 1e-9)
        val s = ((t - xs[seg]) / h).coerceIn(0.0, 1.0)
        val s2 = s * s
        val s3 = s2 * s

        val h00 = 2.0 * s3 - 3.0 * s2 + 1.0
        val h10 = s3 - 2.0 * s2 + s
        val h01 = -2.0 * s3 + 3.0 * s2
        val h11 = s3 - s2

        val y = h00 * ys[seg] + h10 * h * ms[seg] + h01 * ys[seg + 1] + h11 * h * ms[seg + 1]
        return if (y.isFinite()) y.coerceIn(0.0, maxSpeed) else 1.0
    }

    private fun buildLutFromKnots(
        xs: DoubleArray,
        ys: DoubleArray,
        ms: DoubleArray,
        maxSpeed: Double,
        samples: Int
    ): DoubleArray {
        val count = max(samples, 2)
        val lut = DoubleArray(count + 1)
        val dt = 1.0 / count.toDouble()
        var prevV = max(evaluateHermiteDouble(0.0, xs, ys, ms, maxSpeed), MIN_SPEED_FLOOR)
        var area = 0.0
        lut[0] = 0.0
        for (i in 1..count) {
            val t = i * dt
            val v = max(evaluateHermiteDouble(t, xs, ys, ms, maxSpeed), MIN_SPEED_FLOOR)
            area += 0.5 * (prevV + v) * dt
            lut[i] = area
            prevV = v
        }
        val total = max(area, 1e-9)
        for (i in 0..count) {
            lut[i] = (lut[i] / total).coerceIn(0.0, 1.0)
        }
        lut[0] = 0.0
        lut[count] = 1.0
        return lut
    }

    /**
     * Generates a cumulative area table in Double precision for deterministic playback/export.
     */
    fun buildCumulativeProgressLut(data: SpeedGraphData, samples: Int = INTEGRATION_SAMPLES): FloatArray {
        val safeSamples = max(samples, 2)
        if (data.points.isEmpty()) {
            return FloatArray(safeSamples + 1) { i -> (i.toDouble() / safeSamples.toDouble()).toFloat() }
        }
        val maxSpeed = sanitizeMaxSpeed(data.maxSpeed)
        val (xs, ys) = buildKnotsDouble(data, maxSpeed)
        val ms = computeTangentsDouble(xs, ys)
        val dLut = buildLutFromKnots(xs, ys, ms, maxSpeed, safeSamples)
        return FloatArray(dLut.size) { i -> dLut[i].toFloat() }
    }

    fun evaluateSpeedDouble(normalizedTime: Double, data: SpeedGraphData): Double {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        if (data.points.isEmpty()) return 1.0
        val compiled = getOrCompile(data)
        return evaluateHermiteDouble(t, compiled.xs, compiled.ys, compiled.ms, compiled.maxSpeed)
    }

    fun evaluateSpeed(normalizedTime: Float, data: SpeedGraphData): Float =
        evaluateSpeedDouble(normalizedTime.toDouble(), data).toFloat()

    /**
     * Deterministic O(1) Double-precision evaluation using the cached 512-sample LUT.
     */
    fun evaluateDouble(normalizedTime: Double, data: SpeedGraphData): SpeedGraphDoubleResult {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        if (data.points.isEmpty()) {
            return SpeedGraphDoubleResult(t, 1.0, t)
        }
        if (t <= 0.0) {
            val compiled = getOrCompile(data)
            return SpeedGraphDoubleResult(0.0, compiled.ys[0].coerceIn(0.0, compiled.maxSpeed), 0.0)
        }
        if (t >= 1.0) {
            val compiled = getOrCompile(data)
            return SpeedGraphDoubleResult(
                1.0,
                compiled.ys[compiled.ys.lastIndex].coerceIn(0.0, compiled.maxSpeed),
                1.0
            )
        }
        val compiled = getOrCompile(data)
        val speed = evaluateHermiteDouble(t, compiled.xs, compiled.ys, compiled.ms, compiled.maxSpeed)
        val lut = compiled.progressLut
        val scaled = t * (lut.size - 1).toDouble()
        val idx0 = scaled.toInt().coerceIn(0, lut.lastIndex)
        val idx1 = min(idx0 + 1, lut.lastIndex)
        val frac = scaled - idx0.toDouble()
        val progress = lut[idx0] + (lut[idx1] - lut[idx0]) * frac
        return SpeedGraphDoubleResult(
            normalizedTime = t,
            instantSpeed = speed,
            cumulativeProgress = if (progress.isFinite()) progress.coerceIn(0.0, 1.0) else t
        )
    }

    fun evaluate(normalizedTime: Float, data: SpeedGraphData): SpeedGraphEvaluationResult {
        val result = evaluateDouble(normalizedTime.toDouble(), data)
        return SpeedGraphEvaluationResult(
            normalizedTime = result.normalizedTime.toFloat(),
            instantSpeed = result.instantSpeed.toFloat(),
            cumulativeProgress = result.cumulativeProgress.toFloat()
        )
    }

    fun canInsertAt(x: Float, existing: List<SpeedGraphPoint>): Boolean {
        val gapF = MIN_POINT_GAP.toFloat()
        val clampedX = x.coerceIn(gapF, 1f - gapF)
        return existing.none { abs(it.x - clampedX) < gapF }
    }
}

object SpeedGraphEvaluationService {
    fun evaluateProgress(normalizedTime: Float, data: SpeedGraphData): Float {
        return SpeedGraphCalculationService.evaluateDouble(normalizedTime.toDouble(), data).cumulativeProgress.toFloat()
    }

    fun evaluateProgressDouble(normalizedTime: Double, data: SpeedGraphData): Double {
        return SpeedGraphCalculationService.evaluateDouble(normalizedTime, data).cumulativeProgress
    }

    fun evaluateResult(normalizedTime: Float, data: SpeedGraphData): SpeedGraphEvaluationResult {
        return SpeedGraphCalculationService.evaluate(normalizedTime, data)
    }

    fun evaluateResultDouble(normalizedTime: Double, data: SpeedGraphData): SpeedGraphDoubleResult {
        return SpeedGraphCalculationService.evaluateDouble(normalizedTime, data)
    }
}
