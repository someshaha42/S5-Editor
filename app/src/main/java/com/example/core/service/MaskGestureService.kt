package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.TransformState
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Mask gesture math built DIRECTLY on top of [SelectionService] (the app's exact media/object
 * selection-area gesture service) so masking Position, Zoom, and continuous 360°+ Rotation
 * behave identically to photo, video, and text layers.
 *
 * Zoom rule:
 *  - CIRCLE & ROUND_SQUARE: 2-finger uniform Zoom + Rotation via [SelectionService].
 *  - MIRROR:                2-finger Gap Zoom (heightFrac down to 0.0 = shut) + Rotation via [SelectionService].
 *  - SPLIT:                 2-finger Rotation via [SelectionService]; Zoom DISABLED.
 *  - All 4 tools:           1-finger Position via [SelectionService].
 *
 * Circle handle rule (NO abs() flip!):
 *  - Right (`>`) handle lives on +X: signed `maskLocalX / baseRadius` clamped in `[MIN_CIRCLE_SQUASH, 1.0f]`.
 *    Dragging straight past center to negative X keeps it tightly CLOSED until pulled back right!
 *  - Top (`^`) handle lives on -Y: signed `-maskLocalY / baseRadius` clamped in `[MIN_CIRCLE_SQUASH, 1.0f]`.
 *    Dragging straight past center to positive Y keeps it tightly CLOSED until pulled back up!
 */
object MaskGestureService {

    const val MIN_CIRCLE_SQUASH = 0.02f
    const val MAX_CIRCLE_SQUASH = 1.0f
    const val MAX_LOCALIZED_FADE_FRAC = 0.22f

    data class PointF(val x: Float, val y: Float)

    data class MaskSingleFingerSession(
        val startMask: LayerMaskData,
        val selectionBaseline: SelectionService.SingleFingerBaseline
    )

    data class MaskTwoFingerSession(
        val startMask: LayerMaskData,
        val selectionBaseline: SelectionService.TwoFingerBaseline
    )

    /**
     * Two-finger zoom is enabled for CIRCLE, ROUND_SQUARE, and MIRROR (parallel line gap spacing).
     * Strictly disabled ONLY for SPLIT.
     */
    fun supportsTwoFingerZoom(shape: LayerMaskShape): Boolean =
        shape == LayerMaskShape.CIRCLE ||
            shape == LayerMaskShape.ROUND_SQUARE ||
            shape == LayerMaskShape.MIRROR

    fun beginSingleFingerSession(
        mask: LayerMaskData,
        pointerId: Long,
        startFingerX: Float,
        startFingerY: Float,
        layerWidth: Float,
        layerHeight: Float
    ): MaskSingleFingerSession {
        val baseTransform = TransformState(
            positionX = (mask.centerX - 0.5f) * layerWidth,
            positionY = (mask.centerY - 0.5f) * layerHeight,
            scaleX = 1f,
            scaleY = 1f,
            rotationDeg = mask.rotationDeg
        )
        return MaskSingleFingerSession(
            startMask = mask,
            selectionBaseline = SelectionService.SingleFingerBaseline(
                objectId = "mask_${mask.shape.name}",
                pointerId = pointerId,
                baselineTransform = baseTransform,
                startFingerX = startFingerX,
                startFingerY = startFingerY
            )
        )
    }

    fun applySingleFingerSession(
        session: MaskSingleFingerSession,
        currFingerX: Float,
        currFingerY: Float,
        layerWidth: Float,
        layerHeight: Float
    ): LayerMaskData {
        val w = layerWidth.coerceAtLeast(1f)
        val h = layerHeight.coerceAtLeast(1f)
        val nextT = SelectionService.computeSingleFingerTransform(
            baseline = session.selectionBaseline,
            currentFingerX = currFingerX,
            currentFingerY = currFingerY,
            canvasSize = SelectionService.Size2D(w, h),
            baseSize = SelectionService.Size2D(w, h)
        )
        return session.startMask.copy(
            centerX = (0.5f + nextT.positionX / w).coerceIn(-0.45f, 1.45f),
            centerY = (0.5f + nextT.positionY / h).coerceIn(-0.45f, 1.45f)
        )
    }

    fun beginTwoFingerSession(
        mask: LayerMaskData,
        pointerId1: Long,
        pointerId2: Long,
        p1X: Float,
        p1Y: Float,
        p2X: Float,
        p2Y: Float,
        layerWidth: Float,
        layerHeight: Float
    ): MaskTwoFingerSession {
        val metrics = SelectionService.computeTwoFingerMetrics(p1X, p1Y, p2X, p2Y)
        val baseTransform = TransformState(
            positionX = (mask.centerX - 0.5f) * layerWidth,
            positionY = (mask.centerY - 0.5f) * layerHeight,
            scaleX = 1f,
            scaleY = 1f,
            rotationDeg = mask.rotationDeg
        )
        return MaskTwoFingerSession(
            startMask = mask,
            selectionBaseline = SelectionService.TwoFingerBaseline(
                objectId = "mask_${mask.shape.name}",
                pointerId1 = pointerId1,
                pointerId2 = pointerId2,
                baselineTransform = baseTransform,
                metrics = metrics,
                baselineP1X = p1X,
                baselineP1Y = p1Y,
                baselineP2X = p2X,
                baselineP2Y = p2Y,
                prevAngleDeg = metrics.angleDeg,
                accumulatedRotationDeltaDeg = 0f
            )
        )
    }

    fun applyTwoFingerSession(
        session: MaskTwoFingerSession,
        currP1X: Float,
        currP1Y: Float,
        currP2X: Float,
        currP2Y: Float,
        layerWidth: Float,
        layerHeight: Float
    ): Pair<MaskTwoFingerSession, LayerMaskData> {
        val w = layerWidth.coerceAtLeast(1f)
        val h = layerHeight.coerceAtLeast(1f)
        val canvasSize = SelectionService.Size2D(w, h)

        val nextT = SelectionService.computeTwoFingerAnchoredTransform(
            baseline = session.selectionBaseline,
            currP1X = currP1X,
            currP1Y = currP1Y,
            currP2X = currP2X,
            currP2Y = currP2Y,
            canvasSize = canvasSize,
            baseSize = canvasSize
        )
        val nextBaseline = SelectionService.advanceTwoFingerBaseline(
            baseline = session.selectionBaseline,
            currP1X = currP1X,
            currP1Y = currP1Y,
            currP2X = currP2X,
            currP2Y = currP2Y
        )

        val base = session.startMask
        val zoomFactor = nextT.scaleX
        val nextMask = when (base.shape) {
            LayerMaskShape.CIRCLE -> {
                val nextDiam = (base.widthFrac * zoomFactor).coerceIn(0.06f, 2.4f)
                base.copy(
                    widthFrac = nextDiam,
                    heightFrac = nextDiam,
                    rotationDeg = nextT.rotationDeg
                )
            }
            LayerMaskShape.ROUND_SQUARE -> {
                base.copy(
                    widthFrac = (base.widthFrac * zoomFactor).coerceIn(0.06f, 2.4f),
                    heightFrac = (base.heightFrac * zoomFactor).coerceIn(0.06f, 2.4f),
                    rotationDeg = nextT.rotationDeg
                )
            }
            LayerMaskShape.MIRROR -> {
                // Gap zoom: closes all the way down to 0.0f (lines meet & hide layer),
                // AND smoothly re-opens when spreading two fingers apart from 0.0f!
                val rawGap = if (base.heightFrac <= 0.005f) {
                    (zoomFactor - 1f).coerceAtLeast(0f) * 0.48f
                } else {
                    // Pinching below 22% of start span shuts the mirror cleanly to zero
                    if (zoomFactor <= 0.22f) 0f else base.heightFrac * zoomFactor
                }
                base.copy(
                    heightFrac = rawGap.coerceIn(0f, 1.8f),
                    rotationDeg = nextT.rotationDeg
                )
            }
            else -> {
                // SPLIT: Rotation ONLY — Zoom strictly disabled!
                base.copy(rotationDeg = nextT.rotationDeg)
            }
        }

        return session.copy(selectionBaseline = nextBaseline) to nextMask
    }

    /**
     * Circle Horizontal (`>`) and Vertical (`^`) Squish Handles using SIGNED coordinates
     * so dragging straight past center into the opposite side stays tightly CLOSED and
     * NEVER bounces/re-opens automatically until the user drags back!
     */
    fun applyCircleSquashHandle(
        startMask: LayerMaskData,
        maskLocalX: Float,
        maskLocalY: Float,
        layerWidth: Float,
        layerHeight: Float,
        isHorizontal: Boolean
    ): LayerMaskData {
        val minDim = min(layerWidth, layerHeight).coerceAtLeast(1f)
        val baseRadius = (minDim * startMask.widthFrac.coerceIn(0.06f, 2.4f) * 0.5f).coerceAtLeast(12f)
        return if (isHorizontal) {
            // Right handle (`>`) lives at +X; negative X (past center) stays clamped shut!
            val nextSquashX = (maskLocalX / baseRadius).coerceIn(MIN_CIRCLE_SQUASH, MAX_CIRCLE_SQUASH)
            startMask.copy(circleSquashX = nextSquashX)
        } else {
            // Top handle (`^`) lives at -Y; positive Y (past center) stays clamped shut!
            val nextSquashY = (-maskLocalY / baseRadius).coerceIn(MIN_CIRCLE_SQUASH, MAX_CIRCLE_SQUASH)
            startMask.copy(circleSquashY = nextSquashY)
        }
    }

    /**
     * Rectangular Mask Red Dimension Handles using SIGNED coordinates (no opposite-side flip!).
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
            val halfW = maskLocalX.coerceAtLeast(12f)
            startMask.copy(widthFrac = (halfW * 2f / layerWidth.coerceAtLeast(1f)).coerceIn(0.06f, 2.4f))
        } else {
            val halfH = (-maskLocalY).coerceAtLeast(12f)
            startMask.copy(heightFrac = (halfH * 2f / layerHeight.coerceAtLeast(1f)).coerceIn(0.06f, 2.4f))
        }
    }

    /**
     * Attached Bottom Fade Handle:
     *  - Icon stays docked flush against the bottom green boundary of the mask.
     *  - Swiping outward increases Fade (0 -> 1); swiping inward sharpens back (1 -> 0).
     */
    fun applyAttachedFadeSwipe(
        startMask: LayerMaskData,
        outwardDeltaPx: Float,
        fullRangePx: Float
    ): LayerMaskData {
        val safeRange = fullRangePx.coerceAtLeast(24f)
        val nextFeather = (startMask.feather + outwardDeltaPx / safeRange).coerceIn(0f, 1f)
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
}
