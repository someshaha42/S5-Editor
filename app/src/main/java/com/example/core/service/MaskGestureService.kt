package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin geometry and strictly separated per-tool gesture math for every Mask tool:
 *
 *  - SPLIT:
 *      1-Finger = Position ONLY (rotation frozen)
 *      2-Finger = Rotation ONLY (position frozen, zoom disabled)
 *  - MIRROR:
 *      1-Finger = Position ONLY (spacing & rotation frozen)
 *      2-Finger = Mirror Line Spacing (heightFrac) ONLY (no zoom/rotation/position)
 *  - ROUND_SQUARE (Rectangle):
 *      1-Finger = Position ONLY
 *      2-Finger = Overall Size (proportional widthFrac & heightFrac) ONLY
 *      Horizontal Red Handle = Width ONLY
 *      Vertical Red Handle = Height ONLY
 *  - CIRCLE:
 *      1-Finger = Position ONLY
 *      2-Finger = Overall Size (proportional widthFrac & heightFrac) ONLY
 *      Horizontal Shape Handle = Area-preserving Horizontal Proportion ONLY
 *      Vertical Shape Handle = Area-preserving Vertical Proportion ONLY
 *  - OVAL (Stadium — 2 straight parallel sides + 2 independently curved ends):
 *      1-Finger = Position ONLY
 *      2-Finger = Straight-Side Spacing (heightFrac) ONLY (widthFrac & curvature frozen)
 *      Left Curvature Handle = leftEndCurvature ONLY
 *      Right Curvature Handle = rightEndCurvature ONLY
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
     * Applies the STRICT single two-finger operation designated for each mask shape.
     * Never mixes Position, Rotation, Overall Size, Spacing, or Shape.
     */
    fun applyTwoFingerGesture(
        start: TwoFingerSnapshot,
        p1: PointF,
        p2: PointF
    ): LayerMaskData {
        val base = start.mask
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val curDist = hypot(dx, dy).coerceAtLeast(12f)
        val scaleRatio = (curDist / start.distance.coerceAtLeast(12f)).coerceIn(0.15f, 8.0f)

        return when (base.shape) {
            LayerMaskShape.NONE -> base

            // SPLIT: Two-Finger = Rotation ONLY (Position frozen, Zoom disabled)
            LayerMaskShape.SPLIT -> {
                val curAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                val delta = shortestAngleDeltaDeg(start.angleDeg, curAngle)
                base.copy(rotationDeg = normalizeDegrees(base.rotationDeg + delta))
            }

            // MIRROR: Two-Finger = Parallel Mirror Line Spacing ONLY (Position & Rotation frozen)
            LayerMaskShape.MIRROR -> {
                base.copy(heightFrac = (base.heightFrac * scaleRatio).coerceIn(0.04f, 1.8f))
            }

            // ROUND_SQUARE: Two-Finger = Overall Size ONLY (proportional width & height, Position & Rotation frozen)
            LayerMaskShape.ROUND_SQUARE -> {
                val nextW = (base.widthFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                val nextH = (base.heightFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                val actualScale = if (base.widthFrac > 1e-4f && base.heightFrac > 1e-4f) {
                    min(nextW / base.widthFrac, nextH / base.heightFrac)
                } else scaleRatio
                base.copy(
                    widthFrac = (base.widthFrac * actualScale).coerceIn(0.06f, 2.4f),
                    heightFrac = (base.heightFrac * actualScale).coerceIn(0.06f, 2.4f)
                )
            }

            // CIRCLE: Two-Finger = Overall Size ONLY (preserves exact width/height shape aspect ratio!)
            LayerMaskShape.CIRCLE -> {
                val nextW = (base.widthFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                val nextH = (base.heightFrac * scaleRatio).coerceIn(0.06f, 2.4f)
                val actualScale = if (base.widthFrac > 1e-4f && base.heightFrac > 1e-4f) {
                    min(nextW / base.widthFrac, nextH / base.heightFrac)
                } else scaleRatio
                base.copy(
                    widthFrac = (base.widthFrac * actualScale).coerceIn(0.06f, 2.4f),
                    heightFrac = (base.heightFrac * actualScale).coerceIn(0.06f, 2.4f)
                )
            }

            // OVAL (Stadium): Two-Finger = Straight-Side Spacing ONLY (widthFrac, position, curvature, rotation frozen!)
            LayerMaskShape.OVAL -> {
                base.copy(heightFrac = (base.heightFrac * scaleRatio).coerceIn(0.06f, 2.0f))
            }
        }
    }

    /**
     * One-Finger = Position ONLY for ALL 5 mask shapes. Never alters size, spacing, rotation, or shape.
     */
    fun applySingleFingerPosition(
        startMask: LayerMaskData,
        dxLocal: Float,
        dyLocal: Float,
        layerWidth: Float,
        layerHeight: Float
    ): LayerMaskData = startMask.copy(
        centerX = (startMask.centerX + dxLocal / layerWidth.coerceAtLeast(1f)).coerceIn(-0.45f, 1.45f),
        centerY = (startMask.centerY + dyLocal / layerHeight.coerceAtLeast(1f)).coerceIn(-0.45f, 1.45f)
    )

    /**
     * Rectangular Mask Red Dimension Handles:
     *  - Horizontal Handle = Width ONLY (Height, Position, Rotation frozen)
     *  - Vertical Handle = Height ONLY (Width, Position, Rotation frozen)
     */
    fun applyRectangleDimensionHandle(
        startMask: LayerMaskData,
        maskLocalX: Float,
        maskLocalY: Float,
        layerWidth: Float,
        layerHeight: Float,
        isHorizontalWidth: Boolean
    ): LayerMaskData {
        return if (isHorizontalWidth) {
            val halfW = abs(maskLocalX).coerceAtLeast(12f)
            startMask.copy(widthFrac = (halfW * 2f / layerWidth.coerceAtLeast(1f)).coerceIn(0.06f, 2.4f))
        } else {
            val halfH = abs(maskLocalY).coerceAtLeast(12f)
            startMask.copy(heightFrac = (halfH * 2f / layerHeight.coerceAtLeast(1f)).coerceIn(0.06f, 2.4f))
        }
    }

    /**
     * Circular Mask Dedicated Shape Handles:
     *  - Adjusts Horizontal or Vertical Shape (width-to-height proportion) ONLY while preserving
     *    overall size/area (`area = widthFrac * heightFrac`) and keeping center & rotation frozen!
     */
    fun applyCircleShapeHandle(
        startMask: LayerMaskData,
        maskLocalX: Float,
        maskLocalY: Float,
        layerWidth: Float,
        layerHeight: Float,
        isHorizontalShape: Boolean
    ): LayerMaskData {
        val minDim = min(layerWidth, layerHeight).coerceAtLeast(1f)
        val area = (startMask.widthFrac * startMask.heightFrac).coerceAtLeast(0.01f)
        val minAxis = 0.14f
        val maxAxis = 2.4f

        return if (isHorizontalShape) {
            val desiredW = (abs(maskLocalX) * 2f / minDim).coerceIn(minAxis, maxAxis)
            val maxSafeW = (area / minAxis).coerceAtMost(maxAxis)
            val minSafeW = (area / maxAxis).coerceAtLeast(minAxis)
            val nextW = desiredW.coerceIn(minSafeW, maxSafeW)
            val nextH = (area / nextW).coerceIn(minAxis, maxAxis)
            startMask.copy(widthFrac = nextW, heightFrac = nextH)
        } else {
            val desiredH = (abs(maskLocalY) * 2f / minDim).coerceIn(minAxis, maxAxis)
            val maxSafeH = (area / minAxis).coerceAtMost(maxAxis)
            val minSafeH = (area / maxAxis).coerceAtLeast(minAxis)
            val nextH = desiredH.coerceIn(minSafeH, maxSafeH)
            val nextW = (area / nextH).coerceIn(minAxis, maxAxis)
            startMask.copy(widthFrac = nextW, heightFrac = nextH)
        }
    }

    /**
     * Oval (Stadium) Mask Dedicated End-Curvature Handles:
     *  - First (Left) handle modifies `leftEndCurvature` ONLY.
     *  - Second (Right) handle modifies `rightEndCurvature` ONLY.
     *  - Dragging inward toward mask center increases roundness (0 -> 1);
     *    dragging outward makes the end flatter/straighter (1 -> 0).
     */
    fun applyOvalEndCurvatureHandle(
        startMask: LayerMaskData,
        startLocalMaskX: Float,
        currentLocalMaskX: Float,
        layerWidth: Float,
        layerHeight: Float,
        isLeftEnd: Boolean
    ): LayerMaskData {
        val rx = layerWidth.coerceAtLeast(1f) * startMask.widthFrac * 0.5f
        val ry = layerHeight.coerceAtLeast(1f) * startMask.heightFrac * 0.5f
        val travelRange = min(rx, ry).coerceAtLeast(24f)
        val dx = currentLocalMaskX - startLocalMaskX

        // Left end: moving right (+dx, inward) rounds corner (+); moving left (-dx, outward) flattens (-)
        // Right end: moving left (-dx, inward) rounds corner (+); moving right (+dx, outward) flattens (-)
        val signedDelta = if (isLeftEnd) dx / travelRange else -dx / travelRange

        return if (isLeftEnd) {
            startMask.copy(leftEndCurvature = (startMask.leftEndCurvature + signedDelta).coerceIn(0f, 1f))
        } else {
            startMask.copy(rightEndCurvature = (startMask.rightEndCurvature + signedDelta).coerceIn(0f, 1f))
        }
    }

    /**
     * Effective overall radius indicator (`sqrt(widthFrac * heightFrac)`) for verifying
     * area-preserving Circular Mask shape changes.
     */
    fun computeEffectiveSize(mask: LayerMaskData): Float = sqrt(mask.widthFrac * mask.heightFrac)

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
