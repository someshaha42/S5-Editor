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
 * Pure-Kotlin geometry and multi-touch gesture math for interactive masks:
 *  - Two-finger pinch zoom (scales Circle diameter, Oval/Rectangle width & height, Mirror band width)
 *  - Two-finger twist rotation (rotates ANY mask direction smoothly with ±180° wraparound safety)
 *  - Two-finger midpoint pan & single-finger move (repositions centerX, centerY)
 *  - Single-finger handles (Top/Right resize, Feather inward/outward, Corner radius dial)
 */
object MaskGestureService {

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
     * Applies simultaneous two-finger pan (midpoint delta), pinch zoom (distance ratio),
     * and twist rotation (shortest angular delta) to [LayerMaskData].
     */
    fun applyTwoFingerTransform(
        start: TwoFingerSnapshot,
        p1: PointF,
        p2: PointF,
        layerWidth: Float,
        layerHeight: Float
    ): LayerMaskData {
        val w = layerWidth.coerceAtLeast(1f)
        val h = layerHeight.coerceAtLeast(1f)

        val curMidX = (p1.x + p2.x) * 0.5f
        val curMidY = (p1.y + p2.y) * 0.5f
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val curDist = hypot(dx, dy).coerceAtLeast(12f)
        val curAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

        val panDx = curMidX - start.midX
        val panDy = curMidY - start.midY
        val scaleRatio = (curDist / start.distance.coerceAtLeast(12f)).coerceIn(0.15f, 8.0f)
        val angleDelta = shortestAngleDeltaDeg(start.angleDeg, curAngle)

        val base = start.mask
        val nextCx = (base.centerX + panDx / w).coerceIn(-0.45f, 1.45f)
        val nextCy = (base.centerY + panDy / h).coerceIn(-0.45f, 1.45f)
        val nextRot = normalizeDegrees(base.rotationDeg + angleDelta)

        return when (base.shape) {
            LayerMaskShape.NONE -> base

            LayerMaskShape.SPLIT -> base.copy(
                centerX = nextCx,
                centerY = nextCy,
                rotationDeg = nextRot
            )

            LayerMaskShape.MIRROR -> base.copy(
                centerX = nextCx,
                centerY = nextCy,
                heightFrac = (base.heightFrac * scaleRatio).coerceIn(0.04f, 1.8f),
                rotationDeg = nextRot
            )

            LayerMaskShape.CIRCLE -> {
                val nextDiam = (base.widthFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                base.copy(
                    centerX = nextCx,
                    centerY = nextCy,
                    widthFrac = nextDiam,
                    heightFrac = nextDiam,
                    rotationDeg = nextRot
                )
            }

            LayerMaskShape.ROUND_SQUARE,
            LayerMaskShape.OVAL -> base.copy(
                centerX = nextCx,
                centerY = nextCy,
                widthFrac = (base.widthFrac * scaleRatio).coerceIn(0.06f, 2.4f),
                heightFrac = (base.heightFrac * scaleRatio).coerceIn(0.06f, 2.4f),
                rotationDeg = nextRot
            )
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
        // Dragging inward (right & up from bottom-left corner) increases roundness smoothly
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
