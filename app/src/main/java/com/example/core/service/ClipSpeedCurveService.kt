package com.example.core.service

import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPoint
import com.example.core.model.ClipSpeedPreset
import java.util.UUID
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure Kotlin logarithmic clip speed curve engine (0.1x .. 10.0x, centered at 1.0x).
 * Uses Double-precision Fritsch-Carlson Monotone Cubic Hermite interpolation in log10(speed)
 * space so curves are silky smooth, overshoot-free, and strictly bounded within [0.1x, 10.0x].
 */
object ClipSpeedCurveService {

    const val MIN_SPEED = 0.1
    const val MAX_SPEED = 10.0
    const val DEFAULT_SPEED = 1.0
    const val MIN_POINT_GAP = 0.04
    const val ENDPOINT_START_ID = "speed_start"
    const val ENDPOINT_END_ID = "speed_end"

    private const val LOG_MIN = -1.0 // log10(0.1)
    private const val LOG_MAX = 1.0  // log10(10.0)
    private const val LOG_SPAN = LOG_MAX - LOG_MIN
    private const val DURATION_SAMPLES = 256

    val visiblePresets: List<ClipSpeedPreset> = listOf(
        ClipSpeedPreset.MONTAGE,
        ClipSpeedPreset.HERO_TIME,
        ClipSpeedPreset.BULLET_TIME,
        ClipSpeedPreset.JUMP_CUT,
        ClipSpeedPreset.FAST_IN,
        ClipSpeedPreset.FAST_OUT
    )

    fun speedToYNorm(speed: Double): Double {
        val safe = if (speed.isFinite()) speed.coerceIn(MIN_SPEED, MAX_SPEED) else DEFAULT_SPEED
        return ((log10(safe) - LOG_MIN) / LOG_SPAN).coerceIn(0.0, 1.0)
    }

    fun yNormToSpeed(yNorm: Double): Double {
        val safe = if (yNorm.isFinite()) yNorm.coerceIn(0.0, 1.0) else 0.5
        return 10.0.pow(LOG_MIN + safe * LOG_SPAN).coerceIn(MIN_SPEED, MAX_SPEED)
    }

    fun presetCurve(preset: ClipSpeedPreset): ClipSpeedCurveData {
        val pts = when (preset) {
            ClipSpeedPreset.NONE, ClipSpeedPreset.CUSTOM -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 1.0f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 1.0f)
            )
            ClipSpeedPreset.MONTAGE -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 1.0f),
                ClipSpeedPoint("preset_m1", 0.48f, 4.8f),
                ClipSpeedPoint("preset_m2", 0.63f, 0.32f),
                ClipSpeedPoint("preset_m3", 0.78f, 1.0f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 1.0f)
            )
            ClipSpeedPreset.HERO_TIME -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 1.0f),
                ClipSpeedPoint("preset_h1", 0.34f, 4.6f),
                ClipSpeedPoint("preset_h2", 0.50f, 0.28f),
                ClipSpeedPoint("preset_h3", 0.66f, 4.6f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 1.0f)
            )
            ClipSpeedPreset.BULLET_TIME -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 1.0f),
                ClipSpeedPoint("preset_b1", 0.36f, 1.0f),
                ClipSpeedPoint("preset_b2", 0.50f, 0.26f),
                ClipSpeedPoint("preset_b3", 0.64f, 1.0f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 1.0f)
            )
            ClipSpeedPreset.JUMP_CUT -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 1.0f),
                ClipSpeedPoint("preset_j1", 0.38f, 1.0f),
                ClipSpeedPoint("preset_j2", 0.50f, 4.8f),
                ClipSpeedPoint("preset_j3", 0.62f, 1.0f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 1.0f)
            )
            ClipSpeedPreset.FAST_IN -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 3.8f),
                ClipSpeedPoint("preset_fi1", 0.40f, 3.8f),
                ClipSpeedPoint("preset_fi2", 0.58f, 1.0f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 1.0f)
            )
            ClipSpeedPreset.FAST_OUT -> listOf(
                ClipSpeedPoint(ENDPOINT_START_ID, 0f, 1.0f),
                ClipSpeedPoint("preset_fo1", 0.42f, 1.0f),
                ClipSpeedPoint("preset_fo2", 0.60f, 3.8f),
                ClipSpeedPoint(ENDPOINT_END_ID, 1f, 3.8f)
            )
        }
        return ClipSpeedCurveData(points = pts, preset = preset)
    }

    fun normalize(curve: ClipSpeedCurveData): ClipSpeedCurveData {
        if (curve.points.size < 2) {
            return presetCurve(ClipSpeedPreset.NONE)
        }
        val sorted = curve.points
            .map { pt ->
                pt.copy(
                    x = if (pt.x.isFinite()) pt.x.coerceIn(0f, 1f) else 0.5f,
                    speed = if (pt.speed.isFinite()) pt.speed.coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat()) else 1f
                )
            }
            .sortedBy { it.x }
            .toMutableList()
        sorted[0] = sorted[0].copy(x = 0f)
        sorted[sorted.lastIndex] = sorted[sorted.lastIndex].copy(x = 1f)
        return curve.copy(points = sorted)
    }

    fun isEndpoint(curve: ClipSpeedCurveData, pointId: String): Boolean {
        val norm = normalize(curve)
        return norm.points.first().id == pointId || norm.points.last().id == pointId
    }

    fun findPointNear(curve: ClipSpeedCurveData, x: Float, toleranceX: Float = 0.045f): ClipSpeedPoint? {
        val norm = normalize(curve)
        return norm.points.minByOrNull { abs(it.x - x) }
            ?.takeIf { abs(it.x - x) <= toleranceX }
    }

    fun findIntermediatePointNear(curve: ClipSpeedCurveData, x: Float, toleranceX: Float = 0.045f): ClipSpeedPoint? {
        val norm = normalize(curve)
        if (norm.points.size <= 2) return null
        return norm.points
            .subList(1, norm.points.lastIndex)
            .minByOrNull { abs(it.x - x) }
            ?.takeIf { abs(it.x - x) <= toleranceX }
    }

    fun addOrUpdatePoint(curve: ClipSpeedCurveData, x: Float, speed: Float): Pair<ClipSpeedCurveData, String> {
        val norm = normalize(curve)
        val clampedX = x.coerceIn(MIN_POINT_GAP.toFloat(), (1.0 - MIN_POINT_GAP).toFloat())
        val clampedSpeed = speed.coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat())
        val existing = findIntermediatePointNear(norm, clampedX, toleranceX = MIN_POINT_GAP.toFloat() * 0.9f)
        if (existing != null) {
            val updated = norm.points.map {
                if (it.id == existing.id) it.copy(speed = clampedSpeed) else it
            }
            return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM) to existing.id
        }
        val id = "sp_${UUID.randomUUID().toString().take(8)}"
        val added = (norm.points + ClipSpeedPoint(id = id, x = clampedX, speed = clampedSpeed))
            .sortedBy { it.x }
        return norm.copy(points = added, preset = ClipSpeedPreset.CUSTOM) to id
    }

    fun deletePoint(curve: ClipSpeedCurveData, pointId: String): ClipSpeedCurveData {
        val norm = normalize(curve)
        if (norm.points.size <= 2 || isEndpoint(norm, pointId)) return norm
        val next = norm.points.filterNot { it.id == pointId }
        return norm.copy(
            points = next,
            preset = if (next.size == 2 && abs(next[0].speed - 1f) < 0.01f && abs(next[1].speed - 1f) < 0.01f) {
                ClipSpeedPreset.NONE
            } else {
                ClipSpeedPreset.CUSTOM
            }
        )
    }

    fun movePoint(
        curve: ClipSpeedCurveData,
        pointId: String,
        newX: Float,
        newSpeed: Float
    ): ClipSpeedCurveData {
        val norm = normalize(curve)
        val idx = norm.points.indexOfFirst { it.id == pointId }
        if (idx == -1) return norm
        val clampedSpeed = newSpeed.coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat())
        val clampedX = when (idx) {
            0 -> 0f
            norm.points.lastIndex -> 1f
            else -> {
                val minX = norm.points[idx - 1].x + MIN_POINT_GAP.toFloat()
                val maxX = norm.points[idx + 1].x - MIN_POINT_GAP.toFloat()
                if (minX <= maxX) newX.coerceIn(minX, maxX) else norm.points[idx].x
            }
        }
        val updated = norm.points.toMutableList()
        updated[idx] = updated[idx].copy(x = clampedX, speed = clampedSpeed)
        return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM)
    }

    private fun computeLogTangents(xs: DoubleArray, ys: DoubleArray): DoubleArray {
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

    /**
     * Evaluates instantaneous speed (0.1x .. 10.0x) at normalized position t in [0, 1].
     */
    fun evaluateSpeedAt(curve: ClipSpeedCurveData, normalizedTime: Double): Double {
        val norm = normalize(curve)
        val pts = norm.points
        val n = pts.size
        if (n < 2) return DEFAULT_SPEED
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0

        val xs = DoubleArray(n) { pts[it].x.toDouble() }
        val logYs = DoubleArray(n) { log10(pts[it].speed.toDouble().coerceIn(MIN_SPEED, MAX_SPEED)) }
        val ms = computeLogTangents(xs, logYs)

        if (t <= xs[0]) return 10.0.pow(logYs[0]).coerceIn(MIN_SPEED, MAX_SPEED)
        if (t >= xs[n - 1]) return 10.0.pow(logYs[n - 1]).coerceIn(MIN_SPEED, MAX_SPEED)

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

        val logY = (h00 * logYs[seg] + h10 * h * ms[seg] + h01 * logYs[seg + 1] + h11 * h * ms[seg + 1])
            .coerceIn(LOG_MIN, LOG_MAX)
        return 10.0.pow(logY).coerceIn(MIN_SPEED, MAX_SPEED)
    }

    /**
     * Integrates exact output duration: Duration_new = Duration_orig * ∫₀¹ (1 / v(t)) dt.
     */
    fun computeEffectiveDurationSec(originalDurationSec: Double, curve: ClipSpeedCurveData): Double {
        val safeOrig = if (originalDurationSec.isFinite() && originalDurationSec > 0.0) {
            originalDurationSec
        } else {
            1.0
        }
        val norm = normalize(curve)
        if (norm.points.size == 2 &&
            abs(norm.points[0].speed - 1f) < 1e-4f &&
            abs(norm.points[1].speed - 1f) < 1e-4f
        ) {
            return safeOrig
        }
        val dt = 1.0 / DURATION_SAMPLES.toDouble()
        var prevInv = 1.0 / evaluateSpeedAt(norm, 0.0)
        var area = 0.0
        for (i in 1..DURATION_SAMPLES) {
            val inv = 1.0 / evaluateSpeedAt(norm, i * dt)
            area += 0.5 * (prevInv + inv) * dt
            prevInv = inv
        }
        return (safeOrig * area).coerceAtLeast(0.05)
    }

    fun computeEffectiveDurationUs(originalDurationUs: Long, curve: ClipSpeedCurveData): Long {
        val origSec = originalDurationUs.coerceAtLeast(50_000L).toDouble() / 1_000_000.0
        return (computeEffectiveDurationSec(origSec, curve) * 1_000_000.0).toLong().coerceAtLeast(50_000L)
    }

    fun computeAverageSpeedMultiplier(curve: ClipSpeedCurveData): Float {
        val factor = computeEffectiveDurationSec(1.0, curve)
        return (1.0 / factor.coerceAtLeast(0.1)).toFloat().coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat())
    }

    /**
     * Formats duration compactly to match the speed panel readout:
     *  - >= 1h: "1h 2m 5s"
     *  - >= 1m: "4m 55s"
     *  - <  1m: "2.06s"
     */
    fun formatDuration(durationSec: Double): String {
        val safe = if (durationSec.isFinite() && durationSec > 0.0) durationSec else 0.0
        val totalSeconds = kotlin.math.round(safe).toLong()
        return when {
            totalSeconds >= 3600L -> {
                val h = totalSeconds / 3600L
                val m = (totalSeconds % 3600L) / 60L
                val s = totalSeconds % 60L
                "${h}h ${m}m ${s}s"
            }
            safe >= 60.0 -> {
                val m = totalSeconds / 60L
                val s = totalSeconds % 60L
                "${m}m ${s}s"
            }
            else -> String.format(java.util.Locale.US, "%.2fs", safe)
        }
    }
}
