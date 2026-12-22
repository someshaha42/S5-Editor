package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BounceCurveData
import com.example.core.model.GraphEditorState
import com.example.core.model.GraphKeyframePoint
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LineCurveData
import com.example.core.model.PresetStyleCurveData
import com.example.core.model.StepCurveData
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin evaluation engines for the Line (perimeter-constrained), Bounce/Oscillate,
 * Step/Staircase, and custom control-point keyframe easing graphs with Double-precision
 * internal math to eliminate cumulative timing/amplitude drift and quantization jitter.
 */
object KeyframeGraphService {

    const val MIN_BOUNCE_X = 0.02f
    const val MAX_BOUNCE_X = 0.98f
    const val MIN_STEP_COUNT = 1
    const val MAX_STEP_COUNT = 20
    const val MIN_POINT_GAP = 0.04f
    const val DEFAULT_CORNER_RX = 0.055f
    const val DEFAULT_CORNER_RY = 0.085f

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
     * Projects any normalized point `(x, y)` in `[0, 1] x [0, 1]` strictly onto the outer
     * rounded-rectangle border with radii `(cornerRx, cornerRy)`.
     * Endpoints can rotate smoothly around all 4 edges & rounded corners, and can NEVER
     * enter the interior/center of the graph.
     */
    fun projectToRoundedRectPerimeter(
        x: Float,
        y: Float,
        cornerRx: Float = DEFAULT_CORNER_RX,
        cornerRy: Float = DEFAULT_CORNER_RY
    ): BezierControlPoint {
        val rx = (if (cornerRx.isFinite()) cornerRx else DEFAULT_CORNER_RX).toDouble().coerceIn(0.0, 0.45)
        val ry = (if (cornerRy.isFinite()) cornerRy else DEFAULT_CORNER_RY).toDouble().coerceIn(0.0, 0.45)
        val px = (if (x.isFinite()) x else 0f).toDouble().coerceIn(0.0, 1.0)
        val py = (if (y.isFinite()) y else 0.5f).toDouble().coerceIn(0.0, 1.0)

        val inCornerX = px < rx || px > 1.0 - rx
        val inCornerY = py < ry || py > 1.0 - ry
        if (rx > 1e-4 && ry > 1e-4 && inCornerX && inCornerY) {
            val isLeft = px < 0.5
            val isBottom = py < 0.5
            val cx = if (isLeft) rx else 1.0 - rx
            val cy = if (isBottom) ry else 1.0 - ry
            val signX = if (isLeft) -1.0 else 1.0
            val signY = if (isBottom) -1.0 else 1.0

            val ux = abs((px - cx) / rx)
            val uy = abs((py - cy) / ry)
            val len = sqrt(ux * ux + uy * uy)
            val (nx, ny) = if (len < 1e-6) {
                val diag = sqrt(0.5)
                diag to diag
            } else {
                (ux / len) to (uy / len)
            }
            val outX = (cx + signX * nx * rx).coerceIn(0.0, 1.0)
            val outY = (cy + signY * ny * ry).coerceIn(0.0, 1.0)
            return BezierControlPoint(outX.toFloat(), outY.toFloat())
        }

        // Straight-edge region or center: project strictly to the nearest border edge
        val dLeft = abs(px)
        val dRight = abs(1.0 - px)
        val dBottom = abs(py)
        val dTop = abs(1.0 - py)
        val minDist = minOf(dLeft, dRight, dBottom, dTop)

        return when (minDist) {
            dLeft -> BezierControlPoint(0f, py.coerceIn(ry, 1.0 - ry).toFloat())
            dRight -> BezierControlPoint(1f, py.coerceIn(ry, 1.0 - ry).toFloat())
            dBottom -> BezierControlPoint(px.coerceIn(rx, 1.0 - rx).toFloat(), 0f)
            else -> BezierControlPoint(px.coerceIn(rx, 1.0 - rx).toFloat(), 1f)
        }
    }

    fun sanitizeLine(
        data: LineCurveData,
        cornerRx: Float = DEFAULT_CORNER_RX,
        cornerRy: Float = DEFAULT_CORNER_RY
    ): LineCurveData = LineCurveData(
        point1 = projectToRoundedRectPerimeter(data.point1.x, data.point1.y, cornerRx, cornerRy),
        point2 = projectToRoundedRectPerimeter(data.point2.x, data.point2.y, cornerRx, cornerRy)
    )

    fun evaluateLineDouble(normalizedTime: Double, rawData: LineCurveData): Double {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        val p1x = rawData.point1.x.toDouble().coerceIn(0.0, 1.0)
        val p1y = rawData.point1.y.toDouble().coerceIn(0.0, 1.0)
        val p2x = rawData.point2.x.toDouble().coerceIn(0.0, 1.0)
        val p2y = rawData.point2.y.toDouble().coerceIn(0.0, 1.0)

        val (ax, ay, bx, by) = if (p1x <= p2x) {
            arrayOf(p1x, p1y, p2x, p2y)
        } else {
            arrayOf(p2x, p2y, p1x, p1y)
        }
        val span = bx - ax
        if (span < 1e-4) {
            return if (t < ax) ay else by
        }
        if (t <= ax) return ay
        if (t >= bx) return by
        val u = ((t - ax) / span).coerceIn(0.0, 1.0)
        val y = ay + (by - ay) * u
        return if (y.isFinite()) y.coerceIn(0.0, 1.0) else ay
    }

    fun evaluateLine(normalizedTime: Float, rawData: LineCurveData): Float =
        evaluateLineDouble(normalizedTime.toDouble(), rawData).toFloat()

    // ---- Custom control-point helpers (header O+ / O- & vertical white slider) ----

    fun findCustomPointNear(
        points: List<GraphKeyframePoint>,
        x: Float,
        toleranceX: Float = 0.045f
    ): GraphKeyframePoint? = points
        .minByOrNull { abs(it.x - x) }
        ?.takeIf { abs(it.x - x) <= toleranceX }

    fun addOrUpdateCustomPoint(
        points: List<GraphKeyframePoint>,
        x: Float,
        y: Float
    ): Pair<List<GraphKeyframePoint>, String> {
        val cx = (if (x.isFinite()) x else 0.5f).coerceIn(MIN_POINT_GAP, 1f - MIN_POINT_GAP)
        val cy = (if (y.isFinite()) y else 0.5f).coerceIn(0f, 1f)
        val existing = findCustomPointNear(points, cx, toleranceX = MIN_POINT_GAP * 0.9f)
        if (existing != null) {
            val next = points.map { if (it.id == existing.id) it.copy(y = cy) else it }
            return next to existing.id
        }
        val id = "gp_${UUID.randomUUID().toString().take(8)}"
        val next = (points + GraphKeyframePoint(id = id, x = cx, y = cy)).sortedBy { it.x }
        return next to id
    }

    fun moveCustomPoint(
        points: List<GraphKeyframePoint>,
        pointId: String,
        newX: Float,
        newY: Float
    ): List<GraphKeyframePoint> {
        val sorted = points.sortedBy { it.x }.toMutableList()
        val idx = sorted.indexOfFirst { it.id == pointId }
        if (idx == -1) return points
        val minX = if (idx == 0) MIN_POINT_GAP else sorted[idx - 1].x + MIN_POINT_GAP
        val maxX = if (idx == sorted.lastIndex) 1f - MIN_POINT_GAP else sorted[idx + 1].x - MIN_POINT_GAP
        val cx = if (minX <= maxX) {
            (if (newX.isFinite()) newX else sorted[idx].x).coerceIn(minX, maxX)
        } else {
            sorted[idx].x
        }
        val cy = (if (newY.isFinite()) newY else sorted[idx].y).coerceIn(0f, 1f)
        sorted[idx] = sorted[idx].copy(x = cx, y = cy)
        return sorted
    }

    fun removeCustomPoint(
        points: List<GraphKeyframePoint>,
        pointId: String
    ): List<GraphKeyframePoint> = points.filterNot { it.id == pointId }

    /**
     * Smooth Double-precision Fritsch-Carlson Monotone Cubic Hermite spline through
     * `(startX, startY) -> customPoints -> (endX, endY)`. Zero overshoot and jitter-free.
     */
    fun evaluateCustomPointsDouble(
        normalizedTime: Double,
        startX: Double,
        startY: Double,
        endX: Double,
        endY: Double,
        customPoints: List<GraphKeyframePoint>
    ): Double {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        val (sx, sy, ex, ey) = if (startX <= endX) {
            arrayOf(startX, startY, endX, endY)
        } else {
            arrayOf(endX, endY, startX, startY)
        }
        val inner = customPoints
            .filter { it.x.isFinite() && it.y.isFinite() && it.x > sx + 1e-3 && it.x < ex - 1e-3 }
            .sortedBy { it.x }

        val n = inner.size + 2
        val xs = DoubleArray(n)
        val ys = DoubleArray(n)
        xs[0] = sx.coerceIn(0.0, 1.0)
        ys[0] = sy.coerceIn(0.0, 1.0)
        inner.forEachIndexed { i, pt ->
            xs[i + 1] = pt.x.toDouble().coerceIn(0.0, 1.0)
            ys[i + 1] = pt.y.toDouble().coerceIn(0.0, 1.0)
        }
        xs[n - 1] = ex.coerceIn(0.0, 1.0)
        ys[n - 1] = ey.coerceIn(0.0, 1.0)

        if (t <= xs[0]) return ys[0]
        if (t >= xs[n - 1]) return ys[n - 1]

        val delta = DoubleArray(n - 1)
        for (i in 0 until n - 1) {
            val h = max(xs[i + 1] - xs[i], 1e-9)
            delta[i] = (ys[i + 1] - ys[i]) / h
        }
        val m = DoubleArray(n)
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (delta[i - 1] * delta[i] <= 0.0) 0.0 else (delta[i - 1] + delta[i]) * 0.5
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
        val y = h00 * ys[seg] + h10 * h * m[seg] + h01 * ys[seg + 1] + h11 * h * m[seg + 1]
        return if (y.isFinite()) y.coerceIn(0.0, 1.0) else ys[seg]
    }

    /**
     * Evaluates an additive smooth monotone Hermite offset spline anchored at `(0, 0)` and `(1, 0)`
     * on top of any original curve (`BEZIER`, `BOUNCE`, `STEP`).
     * This preserves 100% of the original curve behavior and handle responsiveness while allowing
     * optional per-tab control points to bend the curve smoothly through their exact `(x, y)` coordinates.
     */
    fun evaluateWithOffsetPointsDouble(
        normalizedTime: Double,
        points: List<GraphKeyframePoint>,
        baseEvaluator: (Double) -> Double
    ): Double {
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        val baseVal = baseEvaluator(t).let { if (it.isFinite()) it.coerceIn(0.0, 1.0) else t }
        if (points.isEmpty() || t <= 0.0 || t >= 1.0) return baseVal

        val inner = points
            .filter { it.x.isFinite() && it.y.isFinite() && it.x > 1e-3 && it.x < 1.0 - 1e-3 }
            .sortedBy { it.x }
        if (inner.isEmpty()) return baseVal

        val n = inner.size + 2
        val xs = DoubleArray(n)
        val ys = DoubleArray(n)
        xs[0] = 0.0
        ys[0] = 0.0
        inner.forEachIndexed { i, pt ->
            val px = pt.x.toDouble().coerceIn(0.0, 1.0)
            val py = pt.y.toDouble().coerceIn(0.0, 1.0)
            val b = baseEvaluator(px).let { if (it.isFinite()) it.coerceIn(0.0, 1.0) else px }
            xs[i + 1] = px
            ys[i + 1] = py - b
        }
        xs[n - 1] = 1.0
        ys[n - 1] = 0.0

        val delta = DoubleArray(n - 1)
        for (i in 0 until n - 1) {
            val h = max(xs[i + 1] - xs[i], 1e-9)
            delta[i] = (ys[i + 1] - ys[i]) / h
        }
        val m = DoubleArray(n)
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (delta[i - 1] * delta[i] <= 0.0) 0.0 else (delta[i - 1] + delta[i]) * 0.5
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
        val offset = h00 * ys[seg] + h10 * h * m[seg] + h01 * ys[seg + 1] + h11 * h * m[seg + 1]
        val combined = baseVal + (if (offset.isFinite()) offset else 0.0)
        return if (combined.isFinite()) combined.coerceIn(0.0, 1.0) else baseVal
    }

    /**
     * Evaluates the LINE graph curve as a strictly continuous, monotonic normalized integral
     * in `[0, 1]`. This guarantees:
     * - Exact `0.0` at `t = 0.0` and `1.0` at `t = 1.0` (zero jump at keyframe boundaries!)
     * - Default horizontal flat line `(0, 0.5) -> (1, 0.5)` produces exact linear `t` progress
     * - Tilted or bent curves smoothly accelerate/decelerate WITHOUT ever snapping backward
     *   to the starting keyframe.
     */
    fun evaluateLineCurveProgressDouble(
        normalizedTime: Double,
        rawData: LineCurveData,
        customPoints: List<GraphKeyframePoint> = emptyList()
    ): Double {
        if (!normalizedTime.isFinite() || normalizedTime <= 0.0) return 0.0
        if (normalizedTime >= 1.0) return 1.0

        val samples = 64
        val floorWeight = 0.02
        val weights = DoubleArray(samples + 1)
        for (i in 0..samples) {
            val u = i.toDouble() / samples.toDouble()
            val h = if (customPoints.isNotEmpty()) {
                evaluateCustomPointsDouble(
                    normalizedTime = u,
                    startX = rawData.point1.x.toDouble(),
                    startY = rawData.point1.y.toDouble(),
                    endX = rawData.point2.x.toDouble(),
                    endY = rawData.point2.y.toDouble(),
                    customPoints = customPoints
                )
            } else {
                evaluateLineDouble(u, rawData)
            }
            weights[i] = max(floorWeight, if (h.isFinite()) h.coerceIn(0.0, 1.0) else 0.5)
        }

        val cum = DoubleArray(samples + 1)
        for (i in 1..samples) {
            cum[i] = cum[i - 1] + 0.5 * (weights[i - 1] + weights[i])
        }
        val total = cum[samples]
        if (total <= 1e-9 || !total.isFinite()) return normalizedTime

        val scaled = normalizedTime * samples.toDouble()
        val idx = floor(scaled).toInt().coerceIn(0, samples - 1)
        val frac = (scaled - idx.toDouble()).coerceIn(0.0, 1.0)
        val interpolated = cum[idx] + (cum[idx + 1] - cum[idx]) * frac
        return (interpolated / total).coerceIn(0.0, 1.0)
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

    // ---- 9 Video Curve Graph Styles (Tabs 5..13) ----

    fun defaultPresetHandle(tab: KeyframeGraphTab): BezierControlPoint =
        GraphEditorState.defaultPresetHandleForTab(tab)

    /**
     * Whether a preset style naturally overshoots outside `[0, 1]` beyond the white graph border
     * (matching the reference video where overshoot curves extend outside the rounded border).
     */
    fun isOvershootPresetStyle(tab: KeyframeGraphTab): Boolean = when (tab) {
        KeyframeGraphTab.BACK_OUT,
        KeyframeGraphTab.BACK_IN,
        KeyframeGraphTab.BACK_IN_OUT,
        KeyframeGraphTab.ELASTIC_OUT,
        KeyframeGraphTab.ELASTIC_IN,
        KeyframeGraphTab.STUTTER_2,
        KeyframeGraphTab.STUTTER_3,
        KeyframeGraphTab.DAMP_1,
        KeyframeGraphTab.DAMP_2,
        KeyframeGraphTab.DAMP_3,
        KeyframeGraphTab.DAMP_4,
        KeyframeGraphTab.DAMP_5,
        KeyframeGraphTab.DAMP_6 -> true
        else -> false
    }

    /**
     * Icon preview Y range so miniature rounded-square tab buttons always stay neatly framed.
     */
    fun visualYRange(tab: KeyframeGraphTab): Pair<Double, Double> = when (tab) {
        KeyframeGraphTab.BACK_OUT,
        KeyframeGraphTab.ELASTIC_OUT,
        KeyframeGraphTab.DAMP_1,
        KeyframeGraphTab.DAMP_2,
        KeyframeGraphTab.DAMP_3,
        KeyframeGraphTab.DAMP_4,
        KeyframeGraphTab.DAMP_5,
        KeyframeGraphTab.DAMP_6 -> 0.0 to 1.48
        KeyframeGraphTab.BACK_IN_OUT -> -0.45 to 1.45
        KeyframeGraphTab.BACK_IN,
        KeyframeGraphTab.ELASTIC_IN -> -0.48 to 1.0
        KeyframeGraphTab.STUTTER_3 -> -0.08 to 1.28
        else -> 0.0 to 1.0
    }

    // ---- Robert Penner Back helpers (exact peak tracking matching video 00:36-01:05) ----

    private fun backOutPeakY(s: Double): Double =
        1.0 + (4.0 * s * s * s) / (27.0 * (s + 1.0) * (s + 1.0))

    private fun backOutPeakX(s: Double): Double =
        (1.0 - (2.0 * s) / (3.0 * (s + 1.0))).coerceIn(0.38, 0.86)

    private fun solveBackOutOvershoot(targetPeakY: Double): Double {
        val target = targetPeakY.coerceIn(1.004, 1.62)
        var lo = 0.40
        var hi = 5.80
        repeat(28) {
            val mid = (lo + hi) * 0.5
            if (backOutPeakY(mid) < target) lo = mid else hi = mid
        }
        return (lo + hi) * 0.5
    }

    private fun backInOutPeakY(k: Double): Double =
        0.5 + 0.5 * backOutPeakY(k)

    private fun backInOutPeakX(k: Double): Double =
        (0.5 + 0.5 * backOutPeakX(k)).coerceIn(0.69, 0.90)

    private fun solveBackInOutOvershoot(targetPeakY: Double): Double {
        val target = targetPeakY.coerceIn(1.005, 1.56)
        var lo = 0.48
        var hi = 8.40
        repeat(28) {
            val mid = (lo + hi) * 0.5
            if (backInOutPeakY(mid) < target) lo = mid else hi = mid
        }
        return (lo + hi) * 0.5
    }

    fun sanitizePresetStyleCurve(data: PresetStyleCurveData): PresetStyleCurveData {
        val style = if (!data.style.supportsSliderAndKeypoints) data.style else KeyframeGraphTab.EASE_IN
        val def = defaultPresetHandle(style)
        val rawX = if (data.handleX.isFinite()) data.handleX else def.x
        val rawY = if (data.handleY.isFinite()) data.handleY else def.y

        return when (style) {
            // Video 00:00-00:08: Red dot stays at x = 0.50, moves vertically from 0.0 (sharp) to 0.50 (linear)
            KeyframeGraphTab.EASE_IN -> {
                PresetStyleCurveData(style, 0.50f, rawY.coerceIn(0.004f, 0.50f))
            }
            // Video 00:09-00:17: Red dot stays at x = 0.50, moves vertically from 0.50 (linear) to 1.0 (sharp)
            KeyframeGraphTab.EASE_OUT -> {
                PresetStyleCurveData(style, 0.50f, rawY.coerceIn(0.50f, 0.996f))
            }
            // Video 00:18-00:26: Red dot stays at x = 0.25, moves vertically from 0.0 (sharp S) to 0.25 (linear)
            KeyframeGraphTab.EASE_IN_OUT -> {
                PresetStyleCurveData(style, 0.25f, rawY.coerceIn(0.003f, 0.25f))
            }
            // Video 00:27-00:31: Red dot stays at x = 0.25, moves vertically from 0.25 (linear) to 0.50 (flat mid)
            KeyframeGraphTab.EASE_OUT_IN -> {
                PresetStyleCurveData(style, 0.25f, rawY.coerceIn(0.25f, 0.497f))
            }
            // Video 00:36-01:00: Red dot rides the exact peak of EaseOutBack (extends outside top border)
            KeyframeGraphTab.BACK_OUT -> {
                val s = solveBackOutOvershoot(rawY.toDouble())
                PresetStyleCurveData(style, backOutPeakX(s).toFloat(), backOutPeakY(s).toFloat())
            }
            // Video 01:01-01:05: Red dot rides the exact upper peak of EaseInOutBack (extends outside top & bottom borders)
            KeyframeGraphTab.BACK_IN_OUT -> {
                val k = solveBackInOutOvershoot(rawY.toDouble())
                PresetStyleCurveData(style, backInOutPeakX(k).toFloat(), backInOutPeakY(k).toFloat())
            }
            // Video 01:06-01:18: Full 2D control — X = wave period/frequency, Y = overshoot height above 1.0
            KeyframeGraphTab.ELASTIC_OUT -> {
                val hx = rawX.coerceIn(0.08f, 0.52f)
                val hy = rawY.coerceIn(1.03f, 1.62f)
                PresetStyleCurveData(style, hx, hy)
            }
            // Video 01:19-01:29: Exact mirror of ELASTIC_OUT — X = wave period/frequency, Y = dip below 0.0
            KeyframeGraphTab.ELASTIC_IN -> {
                val hx = rawX.coerceIn(0.48f, 0.92f)
                val hy = rawY.coerceIn(-0.62f, -0.03f)
                PresetStyleCurveData(style, hx, hy)
            }
            // Video 02:03-02:20: Exact mirror of BOUNCE_OUT — full 2D control inside [0, 1]
            KeyframeGraphTab.BOUNCE_IN -> {
                val hx = rawX.coerceIn(0.08f, 0.94f)
                val hy = rawY.coerceIn(0.02f, 0.96f)
                PresetStyleCurveData(style, hx, hy)
            }
            // Power-based Cubic & Quart S/In/Out curves: single vertical point adjusts sharpness gently
            KeyframeGraphTab.CUBIC,
            KeyframeGraphTab.QUART,
            KeyframeGraphTab.CIRC -> {
                PresetStyleCurveData(style, 0.25f, rawY.coerceIn(0.004f, 0.25f))
            }
            KeyframeGraphTab.CUBIC_IN,
            KeyframeGraphTab.QUART_IN,
            KeyframeGraphTab.CIRC_IN -> {
                PresetStyleCurveData(style, 0.50f, rawY.coerceIn(0.004f, 0.50f))
            }
            KeyframeGraphTab.CUBIC_OUT,
            KeyframeGraphTab.QUART_OUT,
            KeyframeGraphTab.CIRC_OUT -> {
                PresetStyleCurveData(style, 0.50f, rawY.coerceIn(0.50f, 0.996f))
            }
            // Mirror of BACK_OUT: single point rides the anticipation dip trough below 0.0
            KeyframeGraphTab.BACK_IN -> {
                val s = solveBackOutOvershoot((1.0 - rawY).toDouble())
                PresetStyleCurveData(style, (1.0 - backOutPeakX(s)).toFloat(), (1.0 - backOutPeakY(s)).toFloat())
            }
            // Stutter waves: single point sits on the first wave peak to gently adjust swing
            KeyframeGraphTab.STUTTER_1,
            KeyframeGraphTab.STUTTER_2 -> {
                PresetStyleCurveData(style, 0.25f, rawY.coerceIn(0.28f, 1.05f))
            }
            KeyframeGraphTab.STUTTER_3 -> {
                PresetStyleCurveData(style, 0.17f, rawY.coerceIn(0.25f, 1.02f))
            }
            // Damped spring waves (Damp1..Damp6): single point adjusts overshoot peak & decay subtly
            KeyframeGraphTab.DAMP_1,
            KeyframeGraphTab.DAMP_2,
            KeyframeGraphTab.DAMP_3,
            KeyframeGraphTab.DAMP_4,
            KeyframeGraphTab.DAMP_5,
            KeyframeGraphTab.DAMP_6 -> {
                PresetStyleCurveData(style, rawX.coerceIn(0.05f, 0.35f), rawY.coerceIn(1.06f, 1.56f))
            }
            else -> PresetStyleCurveData(KeyframeGraphTab.EASE_IN, def.x, def.y)
        }
    }

    fun evaluatePresetStyleDouble(normalizedTime: Double, rawData: PresetStyleCurveData): Double {
        if (!normalizedTime.isFinite() || normalizedTime <= 0.0) return 0.0
        if (normalizedTime >= 1.0) return 1.0
        val t = normalizedTime.coerceIn(0.0, 1.0)
        val data = sanitizePresetStyleCurve(rawData)
        val hx = data.handleX.toDouble()
        val hy = data.handleY.toDouble()

        val result = when (data.style) {
            KeyframeGraphTab.EASE_IN -> {
                if (hy >= 0.499) {
                    t
                } else {
                    val p = (ln(hy.coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    t.pow(p)
                }
            }
            KeyframeGraphTab.EASE_OUT -> {
                if (hy <= 0.501) {
                    t
                } else {
                    val p = (ln((1.0 - hy).coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    1.0 - (1.0 - t).pow(p)
                }
            }
            KeyframeGraphTab.EASE_IN_OUT -> {
                if (hy >= 0.249) {
                    t
                } else {
                    val p = (ln((2.0 * hy).coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    if (t <= 0.5) {
                        0.5 * (2.0 * t).pow(p)
                    } else {
                        1.0 - 0.5 * (2.0 * (1.0 - t)).pow(p)
                    }
                }
            }
            KeyframeGraphTab.EASE_OUT_IN -> {
                if (hy <= 0.251) {
                    t
                } else {
                    val p = (ln((1.0 - 2.0 * hy).coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    if (t <= 0.5) {
                        0.5 * (1.0 - (1.0 - 2.0 * t).pow(p))
                    } else {
                        0.5 + 0.5 * (2.0 * t - 1.0).pow(p)
                    }
                }
            }
            KeyframeGraphTab.BACK_OUT -> {
                val s = solveBackOutOvershoot(hy)
                val u = t - 1.0
                1.0 + (s + 1.0) * u * u * u + s * u * u
            }
            KeyframeGraphTab.BACK_IN_OUT -> {
                val k = solveBackInOutOvershoot(hy)
                if (t < 0.5) {
                    val u = 2.0 * t
                    0.5 * (u * u * ((k + 1.0) * u - k))
                } else {
                    val u = 2.0 * t - 2.0
                    0.5 * (u * u * ((k + 1.0) * u + k) + 2.0)
                }
            }
            KeyframeGraphTab.ELASTIC_OUT -> evalElasticOutDouble(t, hx, hy)
            KeyframeGraphTab.ELASTIC_IN -> {
                val mirrorHx = (1.0 - hx).coerceIn(0.08, 0.52)
                val mirrorHy = (1.0 - hy).coerceIn(1.03, 1.62)
                1.0 - evalElasticOutDouble(1.0 - t, mirrorHx, mirrorHy)
            }
            KeyframeGraphTab.BOUNCE_IN -> {
                val mirror = BounceCurveData(
                    handleX = (1.0 - hx).toFloat().coerceIn(MIN_BOUNCE_X, MAX_BOUNCE_X),
                    handleY = (1.0 - hy).toFloat().coerceIn(0f, 1f)
                )
                (1.0 - evaluateBounceDouble(1.0 - t, mirror)).coerceIn(0.0, 1.0)
            }
            KeyframeGraphTab.CUBIC,
            KeyframeGraphTab.QUART -> {
                if (hy >= 0.249) t
                else {
                    val p = (ln((2.0 * hy).coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    if (t <= 0.5) 0.5 * (2.0 * t).pow(p) else 1.0 - 0.5 * (2.0 * (1.0 - t)).pow(p)
                }
            }
            KeyframeGraphTab.CUBIC_IN,
            KeyframeGraphTab.QUART_IN -> {
                if (hy >= 0.499) t
                else {
                    val p = (ln(hy.coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    t.pow(p)
                }
            }
            KeyframeGraphTab.CUBIC_OUT,
            KeyframeGraphTab.QUART_OUT -> {
                if (hy <= 0.501) t
                else {
                    val p = (ln((1.0 - hy).coerceAtLeast(1e-4)) / ln(0.5)).coerceIn(1.0, 16.0)
                    1.0 - (1.0 - t).pow(p)
                }
            }
            KeyframeGraphTab.CIRC -> {
                val base = if (t < 0.5) {
                    (1.0 - sqrt((1.0 - (2.0 * t) * (2.0 * t)).coerceAtLeast(0.0))) * 0.5
                } else {
                    (sqrt((1.0 - (-2.0 * t + 2.0) * (-2.0 * t + 2.0)).coerceAtLeast(0.0)) + 1.0) * 0.5
                }
                val baseQuarter = (1.0 - sqrt(0.75)) * 0.5 // ~0.067
                val gamma = (ln((2.0 * hy).coerceAtLeast(1e-4)) / ln(2.0 * baseQuarter)).coerceIn(0.25, 4.0)
                if (t <= 0.5) 0.5 * (2.0 * base).pow(gamma) else 1.0 - 0.5 * (2.0 * (1.0 - base)).pow(gamma)
            }
            KeyframeGraphTab.CIRC_IN -> {
                val base = 1.0 - sqrt((1.0 - t * t).coerceAtLeast(0.0))
                val baseHalf = 1.0 - sqrt(0.75) // ~0.134
                val gamma = (ln(hy.coerceAtLeast(1e-4)) / ln(baseHalf)).coerceIn(0.25, 4.0)
                base.pow(gamma)
            }
            KeyframeGraphTab.CIRC_OUT -> {
                val u = t - 1.0
                val base = sqrt((1.0 - u * u).coerceAtLeast(0.0))
                val baseHalf = sqrt(0.75) // ~0.866
                val gamma = (ln((1.0 - hy).coerceAtLeast(1e-4)) / ln(1.0 - baseHalf)).coerceIn(0.25, 4.0)
                1.0 - (1.0 - base).pow(gamma)
            }
            KeyframeGraphTab.BACK_IN -> {
                val s = solveBackOutOvershoot(1.0 - hy)
                val u = 1.0 - t - 1.0
                1.0 - (1.0 + (s + 1.0) * u * u * u + s * u * u)
            }
            KeyframeGraphTab.STUTTER_1,
            KeyframeGraphTab.STUTTER_2 -> {
                val amp = (hy - 0.25).coerceIn(0.03, 0.80)
                t + amp * sin(2.0 * PI * t)
            }
            KeyframeGraphTab.STUTTER_3 -> {
                val amp = (hy - 0.17).coerceIn(0.08, 0.85)
                t + amp * sin(3.0 * PI * t)
            }
            KeyframeGraphTab.DAMP_1 -> evalDampDouble(t, cycles = 1.5, hx = hx, hy = hy)
            KeyframeGraphTab.DAMP_2 -> evalDampDouble(t, cycles = 2.5, hx = hx, hy = hy)
            KeyframeGraphTab.DAMP_3 -> evalDampDouble(t, cycles = 3.5, hx = hx, hy = hy)
            KeyframeGraphTab.DAMP_4 -> evalDampDouble(t, cycles = 4.5, hx = hx, hy = hy)
            KeyframeGraphTab.DAMP_5 -> evalDampDouble(t, cycles = 5.5, hx = hx, hy = hy)
            KeyframeGraphTab.DAMP_6 -> evalDampDouble(t, cycles = 6.5, hx = hx, hy = hy)
            else -> t
        }
        return if (result.isFinite()) result else t
    }

    /**
     * Exact peak-anchored damped spring oscillation:
     *  - Starts strictly at `(0, 0)` and ends strictly at `(1, 1)`
     *  - First overshoot peak hits `(hx, hy)` EXACTLY so the single red adjustment dot
     *    always sits dead-center on the actual curve peak (zero floating dot!)
     *  - Rings cleanly for [cycles] damped ripples across `[hx, 1]`
     */
    private fun evalDampDouble(t: Double, cycles: Double, hx: Double, hy: Double): Double {
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0
        val safeHx = hx.coerceIn(0.05, 0.35)
        val amp = (hy - 1.0).coerceIn(0.05, 0.56)
        return if (t <= safeHx) {
            val u = (t / safeHx).coerceIn(0.0, 1.0)
            val rise = sin(u * PI * 0.5)
            val smoothU = u * u * (3.0 - 2.0 * u)
            (rise + amp * smoothU * rise).let { if (it.isFinite()) it else t }
        } else {
            val tailU = ((t - safeHx) / (1.0 - safeHx).coerceAtLeast(1e-4)).coerceIn(0.0, 1.0)
            val phase = (PI * 0.5) + tailU * (cycles * 2.0 * PI)
            val decayRate = 1.65 + (cycles - 1.0) * 0.08
            val env = exp(-decayRate * tailU) * (1.0 - tailU * tailU)
            (1.0 + amp * env * sin(phase)).let { if (it.isFinite()) it else t }
        }
    }

    private fun evalElasticOutDouble(t: Double, hx: Double, hy: Double): Double {
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0
        val amp = (hy - 1.0).coerceIn(0.02, 0.70)
        val envAtPeak = (1.0 - hx * hx).coerceAtLeast(0.05)
        val ratio = (amp / envAtPeak).coerceIn(0.01, 0.999)
        val decay = (-ln(ratio) / hx).coerceIn(0.01, 32.0)
        val value = 1.0 - (1.0 - t * t) * exp(-decay * t) * cos(PI * t / hx)
        return if (value.isFinite()) value else t
    }

    fun evaluatePresetStyle(normalizedTime: Float, rawData: PresetStyleCurveData): Float =
        evaluatePresetStyleDouble(normalizedTime.toDouble(), rawData).toFloat()
}
