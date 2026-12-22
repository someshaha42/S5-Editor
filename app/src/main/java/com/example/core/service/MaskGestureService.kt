package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-Kotlin geometry and strictly mutually-exclusive multi-touch gesture math for masks:
 *  - Zoom, Rotation, and Position NEVER execute simultaneously.
 *  - Once a two-finger gesture locks to an active intent (ZOOM_ONLY, ROTATE_ONLY, PAN_ONLY),
 *    it stays strictly locked until the user either lifts their fingers OR intentionally
 *    pauses motion (dwell timeout), after which a new gesture intent can be started.
 */
object MaskGestureService {

    enum class TwoFingerIntent {
        UNDECIDED,
        ZOOM_ONLY,
        ROTATE_ONLY,
        PAN_ONLY
    }

    data class PointF(val x: Float, val y: Float)

    data class TwoFingerSnapshot(
        val mask: LayerMaskData,
        val midX: Float,
        val midY: Float,
        val distance: Float,
        val angleDeg: Float
    )

    fun captureTwoFingerSnapshot(
        mask: LayerMaskData,
        p1: PointF,
        p2: PointF
    ): TwoFingerSnapshot {
        val midX = (p1.x + p2.x) * 0.5f
        val midY = (p1.y + p2.y) * 0.5f
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val dist = hypot(dx, dy).coerceAtLeast(12f)
        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return TwoFingerSnapshot(
            mask = mask,
            midX = midX,
            midY = midY,
            distance = dist,
            angleDeg = angle
        )
    }

    /**
     * Determines the single dominant two-finger gesture intent once movement crosses threshold.
     * Uses equivalent pixel metrics (zoom span change, rotation arc-length, midpoint pan distance)
     * so Zoom vs Rotation vs Position are compared fairly.
     */
    fun detectTwoFingerIntent(
        start: TwoFingerSnapshot,
        p1: PointF,
        p2: PointF,
        thresholdPx: Float = 16f,
        minRotateDeg: Float = 6f
    ): TwoFingerIntent {
        val curMidX = (p1.x + p2.x) * 0.5f
        val curMidY = (p1.y + p2.y) * 0.5f
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val curDist = hypot(dx, dy).coerceAtLeast(12f)
        val curAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

        val zoomScore = abs(curDist - start.distance)
        val angleDeltaDeg = abs(shortestAngleDeltaDeg(start.angleDeg, curAngle))
        val rotateArcScore = Math.toRadians(angleDeltaDeg.toDouble()).toFloat() * (start.distance * 0.5f) * 2f
        val panScore = hypot(curMidX - start.midX, curMidY - start.midY)

        val zoomEligible = zoomScore >= thresholdPx
        val rotateEligible = angleDeltaDeg >= minRotateDeg && rotateArcScore >= thresholdPx * 0.85f
        val panEligible = panScore >= thresholdPx

        if (!zoomEligible && !rotateEligible && !panEligible) {
            return TwoFingerIntent.UNDECIDED
        }

        // Choose strictly the single highest-scoring eligible intent
        return when {
            zoomEligible && zoomScore >= rotateArcScore && zoomScore >= panScore ->
                TwoFingerIntent.ZOOM_ONLY
            rotateEligible && rotateArcScore >= zoomScore && rotateArcScore >= panScore ->
                TwoFingerIntent.ROTATE_ONLY
            panEligible ->
                TwoFingerIntent.PAN_ONLY
            zoomEligible ->
                TwoFingerIntent.ZOOM_ONLY
            else ->
                TwoFingerIntent.ROTATE_ONLY
        }
    }

    /**
     * Checks whether either finger moved enough since the previous sample to count as active motion.
     * Used to detect when the user intentionally pauses/stops a locked gesture before switching.
     */
    fun hasSignificantMotion(
        prevP1: PointF,
        prevP2: PointF,
        curP1: PointF,
        curP2: PointF,
        epsilonPx: Float = 3.5f
    ): Boolean {
        val d1 = hypot(curP1.x - prevP1.x, curP1.y - prevP1.y)
        val d2 = hypot(curP2.x - prevP2.x, curP2.y - prevP2.y)
        return d1 > epsilonPx || d2 > epsilonPx
    }

    /**
     * Applies STRICTLY ONE transform axis matching [intent] — never mixes Zoom, Rotate, and Position.
     */
    fun applyTwoFingerTransformLocked(
        start: TwoFingerSnapshot,
        intent: TwoFingerIntent,
        p1: PointF,
        p2: PointF,
        layerWidth: Float,
        layerHeight: Float
    ): LayerMaskData {
        val base = start.mask
        if (base.shape == LayerMaskShape.NONE || intent == TwoFingerIntent.UNDECIDED) {
            return base
        }

        val w = layerWidth.coerceAtLeast(1f)
        val h = layerHeight.coerceAtLeast(1f)

        return when (intent) {
            TwoFingerIntent.UNDECIDED -> base

            TwoFingerIntent.ZOOM_ONLY -> {
                val curDist = hypot(p2.x - p1.x, p2.y - p1.y).coerceAtLeast(12f)
                val scaleRatio = (curDist / start.distance.coerceAtLeast(12f)).coerceIn(0.15f, 8.0f)
                when (base.shape) {
                    LayerMaskShape.SPLIT -> base // Half-plane has no thickness to zoom
                    LayerMaskShape.MIRROR -> base.copy(
                        heightFrac = (base.heightFrac * scaleRatio).coerceIn(0.04f, 1.8f)
                    )
                    LayerMaskShape.CIRCLE -> {
                        val nextDiam = (base.widthFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                        base.copy(widthFrac = nextDiam, heightFrac = nextDiam)
                    }
                    LayerMaskShape.ROUND_SQUARE,
                    LayerMaskShape.OVAL -> base.copy(
                        widthFrac = (base.widthFrac * scaleRatio).coerceIn(0.06f, 2.4f),
                        heightFrac = (base.heightFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                    )
                    LayerMaskShape.NONE -> base
                }
            }

            TwoFingerIntent.ROTATE_ONLY -> {
                val curAngle = Math.toDegrees(
                    atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble())
                ).toFloat()
                val angleDelta = shortestAngleDeltaDeg(start.angleDeg, curAngle)
                base.copy(rotationDeg = normalizeDegrees(base.rotationDeg + angleDelta))
            }

            TwoFingerIntent.PAN_ONLY -> {
                val curMidX = (p1.x + p2.x) * 0.5f
                val curMidY = (p1.y + p2.y) * 0.5f
                val panDx = curMidX - start.midX
                val panDy = curMidY - start.midY
                base.copy(
                    centerX = (base.centerX + panDx / w).coerceIn(-0.45f, 1.45f),
                    centerY = (base.centerY + panDy / h).coerceIn(-0.45f, 1.45f)
                )
            }
        }
    }

    fun applySingleFingerMove(
        startMask: LayerMaskData,
        dxLocal: Float,
        dyLocal: Float,
        layerWidth: Float,
        layerHeight: Float
    ): LayerMaskData = startMask.copy(
        centerX = (startMask.centerX + dxLocal / layerWidth.coerceAtLeast(1f)).coerceIn(-0.45f, 1.45f),
        centerY = (startMask.centerY + dyLocal / layerHeight.coerceAtLeast(1f)).coerceIn(-0.45f, 1.45f)
    )

    fun applyResizeAxis(
        startMask: LayerMaskData,
        maskLocalX: Float,
        maskLocalY: Float,
        layerWidth: Float,
        layerHeight: Float,
        isTopHandle: Boolean
    ): LayerMaskData {
        val w = layerWidth.coerceAtLeast(1f)
        val h = layerHeight.coerceAtLeast(1f)
        val minDim = min(w, h)
        return if (isTopHandle) {
            val newHalfH = abs(maskLocalY).coerceAtLeast(14f)
            if (startMask.shape == LayerMaskShape.CIRCLE) {
                val diam = (newHalfH * 2f / minDim).coerceIn(0.06f, 2.4f)
                startMask.copy(widthFrac = diam, heightFrac = diam)
            } else {
                startMask.copy(heightFrac = (newHalfH * 2f / h).coerceIn(0.06f, 2.2f))
            }
        } else {
            val newHalfW = abs(maskLocalX).coerceAtLeast(14f)
            if (startMask.shape == LayerMaskShape.CIRCLE) {
                val diam = (newHalfW * 2f / minDim).coerceIn(0.06f, 2.4f)
                startMask.copy(widthFrac = diam, heightFrac = diam)
            } else {
                startMask.copy(widthFrac = (newHalfW * 2f / w).coerceIn(0.06f, 2.2f))
            }
        }
    }

    fun applyCornerRadiusDelta(
        startMask: LayerMaskData,
        startLocalMaskPos: PointF,
        currentLocalMaskPos: PointF,
        layerWidth: Float,
        layerHeight: Float
    ): LayerMaskData {
        val rx = layerWidth.coerceAtLeast(1f) * startMask.widthFrac * 0.5f
        val ry = layerHeight.coerceAtLeast(1f) * startMask.heightFrac * 0.5f
        val maxR = min(rx, ry).coerceAtLeast(1f)
        val inwardDelta = ((currentLocalMaskPos.x - startLocalMaskPos.x) -
            (currentLocalMaskPos.y - startLocalMaskPos.y)) * 0.5f
        val nextCorner = (startMask.cornerRadiusFrac + inwardDelta / maxR).coerceIn(0f, 1f)
        return startMask.copy(cornerRadiusFrac = nextCorner)
    }

    fun applyFeatherDelta(
        startMask: LayerMaskData,
        startLocalMaskY: Float,
        currentLocalMaskY: Float,
        featherRangePx: Float
    ): LayerMaskData {
        val range = featherRangePx.coerceAtLeast(1f)
        val nextFeather = (startMask.feather + (currentLocalMaskY - startLocalMaskY) / range).coerceIn(0f, 1f)
        return startMask.copy(feather = nextFeather)
    }

    fun toMaskLocal(
        pointX: Float,
        pointY: Float,
        centerX: Float,
        centerY: Float,
        rotationDeg: Float
    ): PointF {
        val dx = pointX - centerX
        val dy = pointY - centerY
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        return PointF(
            x = dx * cosR + dy * sinR,
            y = -dx * sinR + dy * cosR
        )
    }

    fun shortestAngleDeltaDeg(fromDeg: Float, toDeg: Float): Float {
        return normalizeDegrees(toDeg - fromDeg)
    }

    fun normalizeDegrees(deg: Float): Float {
        var d = deg % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }
}
