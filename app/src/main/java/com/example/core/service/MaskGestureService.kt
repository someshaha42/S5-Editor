package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.TransformState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Mask gesture math built DIRECTLY on top of [SelectionService] (the app's exact media/object
 * selection-area gesture service) so masking Position, Zoom, and continuous 360°+ Rotation
 * behave identically to photo, video, and text layers.
 *
 * Zoom rule:
 *  - CIRCLE & ROUND_SQUARE: 2-finger Zoom + Rotation enabled via [SelectionService].
 *  - SPLIT & MIRROR:        2-finger Rotation enabled via [SelectionService]; Zoom DISABLED.
 *  - All 4 tools:           1-finger Position enabled via [SelectionService].
 *
 * Circle handle rule:
 *  - Horizontal (`>`) & Vertical (`^`) handles strictly SQUISH the circle inward
 *    (`circleSquashX/Y` in `0.04f..1.0f`) and restore back to full circle (`1.0f`).
 *  - NEVER stretches beyond the original circle size (`1.0f` hard ceiling).
 */
object MaskGestureService {

    const val MIN_CIRCLE_SQUASH = 0.04f
    const val MAX_CIRCLE_SQUASH = 1.0f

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
     * Whether 2-finger zoom/pinch scaling is allowed for this mask shape.
     * Explicitly enabled ONLY for CIRCLE and ROUND_SQUARE; disabled for SPLIT and MIRROR.
     */
    fun supportsTwoFingerZoom(shape: LayerMaskShape): Boolean =
        shape == LayerMaskShape.CIRCLE || shape == LayerMaskShape.ROUND_SQUARE

    /**
     * Starts a 1-finger Position session reusing [SelectionService.SingleFingerBaseline].
     */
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

    /**
     * Applies 1-finger Position translation directly via [SelectionService.computeSingleFingerTransform].
     * Never alters zoom, rotation, squash, or fade.
     */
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

    /**
     * Starts a 2-finger Zoom/Rotate session reusing [SelectionService.TwoFingerBaseline].
     * Uses relative scale `(1f, 1f)` so [SelectionService] computes exact zoom factor without
     * distorting thin rectangles or clamping small shapes.
     */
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

    /**
     * Applies 2-finger Zoom + continuous 360°+ Rotation directly via
     * [SelectionService.computeTwoFingerAnchoredTransform] and [SelectionService.advanceTwoFingerBaseline].
     *
     *  - Position stays strictly locked (exact [SelectionService] rule).
     *  - Zoom applies ONLY for [LayerMaskShape.CIRCLE] and [LayerMaskShape.ROUND_SQUARE].
     *  - [LayerMaskShape.SPLIT] and [LayerMaskShape.MIRROR] receive continuous Rotation ONLY (Zoom disabled).
     */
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
        val nextMask = if (supportsTwoFingerZoom(base.shape)) {
            val zoomFactor = nextT.scaleX
            when (base.shape) {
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
                else -> base.copy(rotationDeg = nextT.rotationDeg)
            }
        } else {
            // SPLIT & MIRROR: Rotation ONLY — Zoom strictly disabled!
            base.copy(rotationDeg = nextT.rotationDeg)
        }

        return session.copy(selectionBaseline = nextBaseline) to nextMask
    }

    /**
     * Circle Horizontal (`>`) and Vertical (`^`) Squish Handles:
     *  - Locks the original circle size (`widthFrac` & `heightFrac` NEVER change!).
     *  - Dragging inward compresses `circleSquashX` or `circleSquashY` toward [MIN_CIRCLE_SQUASH].
     *  - Dragging outward restores back toward [MAX_CIRCLE_SQUASH] (`1.0f` = full perfect circle)
     *    and HARD-STOPS at `1.0f` so it can NEVER stretch bigger than the original circle size!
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
            val nextSquashX = (abs(maskLocalX) / baseRadius).coerceIn(MIN_CIRCLE_SQUASH, MAX_CIRCLE_SQUASH)
            startMask.copy(circleSquashX = nextSquashX)
        } else {
            val nextSquashY = (abs(maskLocalY) / baseRadius).coerceIn(MIN_CIRCLE_SQUASH, MAX_CIRCLE_SQUASH)
            startMask.copy(circleSquashY = nextSquashY)
        }
    }

    /**
     * Rectangular Mask Red Dimension Handles:
     *  - Horizontal Handle = Width ONLY (Height, Position, Rotation, Fade frozen)
     *  - Vertical Handle = Height ONLY (Width, Position, Rotation, Fade frozen)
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
     * Attached Bottom Fade Handle:
     *  - Icon itself stays docked flush against the bottom green boundary of the mask.
     *  - Swiping outward (+outwardDeltaPx) increases Fade/Feather (0 -> 1).
     *  - Swiping inward (-outwardDeltaPx) decreases Fade/Feather (1 -> 0).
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
