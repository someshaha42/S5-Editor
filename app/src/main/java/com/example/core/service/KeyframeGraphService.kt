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
     * Progress Y range `(minY, maxY)` displayed inside the Value Graph box for each curve tab.
     * Overshoot / anticipation styles reserve vertical headroom/footroom strictly inside the
     * rounded white border so red curves never clip out of the canvas.
     */
    fun visualYRange(tab: KeyframeGraphTab): Pair<Double, Double> = when (tab) {
        KeyframeGraphTab.BACK_OUT,
        KeyframeGraphTab.ELASTIC_OUT -> 0.0 to 1.42
        KeyframeGraphTab.BACK_IN_OUT -> -0.38 to 1.38
        KeyframeGraphTab.ELASTIC_IN -> -0.42 to 1.02
        else -> 0.0 to 1.0
    }

    fun sanitizePresetStyleCurve(data: PresetStyleCurveData): PresetStyleCurveData {
        val style = if (!data.style.supportsSliderAndKeypoints) data.style else KeyframeGraphTab.EASE_IN
        val def = defaultPresetHandle(style)
        val rawX = if (data.handleX.isFinite()) data.handleX else def.x
        val rawY = if (data.handleY.isFinite()) data.handleY else def.y

        val hx = rawX.coerceIn(0.08f, 0.92f)
        val hy = when (style) {
            KeyframeGraphTab.BACK_OUT -> rawY.coerceIn(0.06f, 1.34f)
            KeyframeGraphTab.BACK_IN_OUT -> rawY.coerceIn(0.06f, 1.32f)
            KeyframeGraphTab.ELASTIC_OUT -> rawY.coerceIn(0.04f, 1.34f)
            KeyframeGraphTab.ELASTIC_IN -> rawY.coerceIn(-0.34f, 0.94f)
            else -> rawY.coerceIn(0.06f, 0.94f)
        }
        return PresetStyleCurveData(style, hx, hy)
    }

    fun evaluatePresetStyleDouble(normalizedTime: Double, rawData: PresetStyleCurveData): Double {
        if (!normalizedTime.isFinite() || normalizedTime <= 0.0) return 0.0
        if (normalizedTime >= 1.0) return 1.0
        val t = normalizedTime.coerceIn(0.0, 1.0)
        val data = sanitizePresetStyleCurve(rawData)
        val def = defaultPresetHandle(data.style)
        val x0 = def.x.toDouble().coerceIn(0.08, 0.92)
        val y0 = def.y.toDouble()
        val hx = data.handleX.toDouble().coerceIn(0.08, 0.92)
        val hy = data.handleY.toDouble()

        // Global horizontal X-axis distribution transform:
        // Drag Right (hx > x0) stretches entire curve rightwards; Drag Left (hx < x0) compresses leftwards.
        val gammaX = if (abs(hx - x0) < 1e-6) 1.0 else (ln(x0) / ln(hx)).coerceIn(0.04, 24.0)
        val u = if (gammaX == 1.0) t else t.pow(gammaX).coerceIn(0.0, 1.0)

        val result = when (data.style) {
            KeyframeGraphTab.EASE_IN -> {
                val p0 = ln(y0) / ln(x0)
                val baseVal = u.pow(p0).coerceIn(0.0, 1.0)
                val gammaY = if (abs(hy - y0) < 1e-6) 1.0 else (ln(hy) / ln(y0)).coerceIn(0.02, 48.0)
                baseVal.pow(gammaY)
            }
            KeyframeGraphTab.EASE_OUT -> {
                val p0 = ln(1.0 - y0) / ln(1.0 - x0)
                val baseVal = (1.0 - (1.0 - u).pow(p0)).coerceIn(0.0, 1.0)
                val gammaY = if (abs(hy - y0) < 1e-6) 1.0 else (ln(hy) / ln(y0)).coerceIn(0.02, 48.0)
                baseVal.pow(gammaY)
            }
            KeyframeGraphTab.EASE_IN_OUT -> {
                val p0 = ln(2.0 * y0) / ln(2.0 * x0)
                val baseVal = if (u <= 0.5) {
                    0.5 * (2.0 * u).pow(p0)
                } else {
                    1.0 - 0.5 * (2.0 * (1.0 - u)).pow(p0)
                }.coerceIn(0.0, 1.0)
                val gammaY = if (abs(hy - y0) < 1e-6) 1.0 else (ln(hy) / ln(y0)).coerceIn(0.02, 48.0)
                baseVal.pow(gammaY)
            }
            KeyframeGraphTab.EASE_OUT_IN -> {
                val p0 = ln(1.0 - 2.0 * y0) / ln(1.0 - 2.0 * x0)
                val baseVal = if (u <= 0.5) {
                    0.5 * (1.0 - (1.0 - 2.0 * u).pow(p0))
                } else {
                    0.5 + 0.5 * (2.0 * u - 1.0).pow(p0)
                }.coerceIn(0.0, 1.0)
                val gammaY = if (abs(hy - y0) < 1e-6) 1.0 else (ln(hy) / ln(y0)).coerceIn(0.02, 48.0)
                baseVal.pow(gammaY)
            }
            KeyframeGraphTab.BACK_OUT -> {
                val baseAtU = evalBackOutBase(u, x0, y0)
                val anchorU = u * u * u
                val anchorAtX0 = x0 * x0 * x0
                if (hy >= anchorAtX0) {
                    val scaleY = ((hy - anchorAtX0) / (y0 - anchorAtX0).coerceAtLeast(1e-6)).coerceIn(0.0, 1.6)
                    (anchorU + scaleY * (baseAtU - anchorU)).coerceIn(-0.05, 1.42)
                } else {
                    val gammaY = (ln(hy.coerceAtLeast(1e-4)) / ln(anchorAtX0)).coerceIn(0.1, 24.0)
                    anchorU.pow(gammaY)
                }
            }
            KeyframeGraphTab.BACK_IN_OUT -> {
                val baseAtU = evalBackInOutBase(u, x0, y0)
                val anchorU = u * u * (3.0 - 2.0 * u)
                val anchorAtX0 = x0 * x0 * (3.0 - 2.0 * x0)
                if (hy >= anchorAtX0) {
                    val scaleY = ((hy - anchorAtX0) / (y0 - anchorAtX0).coerceAtLeast(1e-6)).coerceIn(0.0, 2.0)
                    (anchorU + scaleY * (baseAtU - anchorU)).coerceIn(-0.42, 1.42)
                } else {
                    val gammaY = (ln(hy.coerceAtLeast(1e-4)) / ln(anchorAtX0)).coerceIn(0.1, 24.0)
                    anchorU.pow(gammaY)
                }
            }
            KeyframeGraphTab.ELASTIC_OUT -> {
                val baseAtU = evalElasticOutDouble(u, x0, y0)
                val anchorU = u * u * u
                val anchorAtX0 = x0 * x0 * x0
                val scaleY = ((hy - anchorAtX0) / (y0 - anchorAtX0).coerceAtLeast(1e-6)).coerceIn(0.0, 1.5)
                (anchorU + scaleY * (baseAtU - anchorU)).coerceIn(-0.10, 1.42)
            }
            KeyframeGraphTab.ELASTIC_IN -> {
                val baseAtU = (1.0 - evalElasticOutDouble(1.0 - u, 1.0 - x0, 1.0 - y0))
                val invU = 1.0 - u
                val anchorU = 1.0 - invU * invU * invU
                val invX0 = 1.0 - x0
                val anchorAtX0 = 1.0 - invX0 * invX0 * invX0
                val scaleY = ((anchorAtX0 - hy) / (anchorAtX0 - y0).coerceAtLeast(1e-6)).coerceIn(0.0, 1.5)
                (anchorU - scaleY * (anchorU - baseAtU)).coerceIn(-0.42, 1.10)
            }
            KeyframeGraphTab.BOUNCE_IN -> {
                val mirror = BounceCurveData(
                    handleX = (1.0 - x0).toFloat().coerceIn(MIN_BOUNCE_X, MAX_BOUNCE_X),
                    handleY = (1.0 - y0).toFloat().coerceIn(0f, 1f)
                )
                val baseVal = (1.0 - evaluateBounceDouble(1.0 - u, mirror)).coerceIn(0.0, 1.0)
                val gammaY = if (abs(hy - y0) < 1e-6) 1.0 else (ln(hy) / ln(y0)).coerceIn(0.04, 24.0)
                baseVal.pow(gammaY)
            }
            else -> t
        }
        return if (result.isFinite()) result else t
    }

    private fun evalBackOutBase(u: Double, x0: Double, y0: Double): Double {
        val base = 1.0 - (1.0 - u).pow(2.2)
        val baseAtP = 1.0 - (1.0 - x0).pow(2.2)
        val bump = (u / x0).pow(x0 * 3.2) * ((1.0 - u) / (1.0 - x0)).pow((1.0 - x0) * 3.2)
        return (base + (y0 - baseAtP) * bump).coerceIn(-0.05, 1.42)
    }

    private fun evalBackInOutBase(u: Double, x0: Double, y0: Double): Double {
        fun asymShape(v: Double): Double =
            -sin(2.0 * PI * v) * (4.0 * v * (1.0 - v)).coerceIn(0.0, 1.0).pow(0.75)
        val base = u * u * (3.0 - 2.0 * u)
        val baseAtP = x0 * x0 * (3.0 - 2.0 * x0)
        val shapeAtP = asymShape(x0).coerceAtLeast(1e-4)
        val gain = (y0 - baseAtP) / shapeAtP
        return (base + gain * asymShape(u)).coerceIn(-0.42, 1.42)
    }

    private fun evalElasticOutDouble(t: Double, hx: Double, hy: Double): Double {
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0
        val amp = (hy - 1.0).coerceIn(0.02, 0.35)
        val ratio = (amp / (1.0 - hx).coerceAtLeast(0.05)).coerceIn(0.02, 0.99)
        val decay = (-ln(ratio) / hx).coerceIn(0.2, 25.0)
        val value = 1.0 - (1.0 - t) * exp(-decay * t) * cos(PI * t / hx)
        return if (value.isFinite()) value.coerceIn(-0.10, 1.42) else t
    }

    fun evaluatePresetStyle(normalizedTime: Float, rawData: PresetStyleCurveData): Float =
        evaluatePresetStyleDouble(normalizedTime.toDouble(), rawData).toFloat()
}
