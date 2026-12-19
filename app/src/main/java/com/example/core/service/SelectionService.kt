package com.example.core.service

import com.example.core.model.TransformState
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure Canvas-space geometry, hit detection, baseline gesture math,
 * and boundary protection for Canvas objects.
 *
 * Single source of truth for:
 * - Forward transform (Local -> Canvas), matching Compose graphicsLayer(TransformOrigin.Center)
 * - Inverse transform (Canvas -> Local), for exact rotated/scaled/flipped hit detection
 * - Immutable baseline-relative Two-Finger Move + Pinch Zoom + Twist Rotation
 * - Smooth AABB boundary clamping so objects never vanish outside the Canvas
 * - Separate Selection Overlay corner geometry (never alters or duplicates the object itself)
 */
object SelectionService {

    const val MIN_SCALE = 0.2f
    const val MAX_SCALE = 5.0f
    const val MIN_TWO_FINGER_DISTANCE_PX = 8f
    const val MIN_VISIBLE_RATIO = 0.25f

    data class Point2D(val x: Float, val y: Float)

    data class Size2D(val width: Float, val height: Float) {
        val isValid: Boolean get() = width.isFinite() && height.isFinite() && width > 0f && height > 0f
    }

    data class AxisAlignedBounds(
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    ) {
        val width: Float get() = maxX - minX
        val height: Float get() = maxY - minY
    }

    data class ObjectCorners(
        val topLeft: Point2D,
        val topRight: Point2D,
        val bottomRight: Point2D,
        val bottomLeft: Point2D
    )

    data class TwoFingerMetrics(
        val centroidX: Float,
        val centroidY: Float,
        val distance: Float,
        val angleDeg: Float
    )

    /**
     * Immutable snapshot taken when a single-finger drag begins (or cleanly re-anchored on 2 -> 1 transition).
     */
    data class SingleFingerBaseline(
        val objectId: String,
        val pointerId: Long,
        val baselineTransform: TransformState,
        val startFingerX: Float,
        val startFingerY: Float
    )

    /**
     * Immutable snapshot taken once at the moment a two-finger gesture begins
     * (or cleanly re-anchored if pointer IDs / pointer count change).
     * Stores exact baseline positions of both fingers plus metrics so the
     * 2-point similarity transform keeps any stationary finger locked as a true anchor/pivot.
     */
    data class TwoFingerBaseline(
        val objectId: String,
        val pointerId1: Long,
        val pointerId2: Long,
        val baselineTransform: TransformState,
        val metrics: TwoFingerMetrics,
        val baselineP1X: Float = metrics.centroidX - (cos(Math.toRadians(metrics.angleDeg.toDouble())).toFloat() * metrics.distance * 0.5f),
        val baselineP1Y: Float = metrics.centroidY - (sin(Math.toRadians(metrics.angleDeg.toDouble())).toFloat() * metrics.distance * 0.5f),
        val baselineP2X: Float = metrics.centroidX + (cos(Math.toRadians(metrics.angleDeg.toDouble())).toFloat() * metrics.distance * 0.5f),
        val baselineP2Y: Float = metrics.centroidY + (sin(Math.toRadians(metrics.angleDeg.toDouble())).toFloat() * metrics.distance * 0.5f)
    )

    /**
     * Immutable snapshot for baseline-relative corner resize handle dragging.
     */
    data class CornerResizeBaseline(
        val objectId: String,
        val baselineTransform: TransformState,
        val baselineDistance: Float
    )

    data class LayerHitTarget(
        val id: String,
        val trackIndex: Int,
        val baseSize: Size2D,
        val transform: TransformState,
        val isLocked: Boolean = false
    )

    /**
     * Guards against NaN / Infinity / invalid scale or opacity values.
     */
    fun sanitizeTransform(transform: TransformState): TransformState {
        val safeX = if (transform.positionX.isFinite()) transform.positionX else 0f
        val safeY = if (transform.positionY.isFinite()) transform.positionY else 0f
        val safeScaleX = if (transform.scaleX.isFinite()) transform.scaleX.coerceIn(MIN_SCALE, MAX_SCALE) else 1f
        val safeScaleY = if (transform.scaleY.isFinite()) transform.scaleY.coerceIn(MIN_SCALE, MAX_SCALE) else 1f
        val safeRot = if (transform.rotationDeg.isFinite()) transform.rotationDeg else 0f
        val safeOpacity = if (transform.opacity.isFinite()) transform.opacity.coerceIn(0f, 1f) else 1f
        return transform.copy(
            positionX = safeX,
            positionY = safeY,
            scaleX = safeScaleX,
            scaleY = safeScaleY,
            rotationDeg = safeRot,
            opacity = safeOpacity
        )
    }

    /**
     * Toggle semantics for object tap:
     * - Tap unselected object -> selects it.
     * - Tap currently selected object -> deselects it (null).
     * Never mutates position, scale, or rotation.
     */
    fun toggleSelection(currentSelectedId: String?, tappedLayerId: String?): String? {
        if (tappedLayerId == null) return null
        return if (tappedLayerId == currentSelectedId) null else tappedLayerId
    }

    /**
     * Computes two-finger centroid, separation distance, and angle in Canvas coordinates.
     */
    fun computeTwoFingerMetrics(x1: Float, y1: Float, x2: Float, y2: Float): TwoFingerMetrics {
        val cx = (x1 + x2) * 0.5f
        val cy = (y1 + y2) * 0.5f
        val dx = x2 - x1
        val dy = y2 - y1
        val dist = hypot(dx, dy).coerceAtLeast(MIN_TWO_FINGER_DISTANCE_PX)
        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return TwoFingerMetrics(
            centroidX = if (cx.isFinite()) cx else 0f,
            centroidY = if (cy.isFinite()) cy else 0f,
            distance = if (dist.isFinite()) dist else MIN_TWO_FINGER_DISTANCE_PX,
            angleDeg = if (angle.isFinite()) angle else 0f
        )
    }

    /**
     * Shortest signed angular delta in [-180, 180] so crossing the ±180° seam never jumps.
     */
    fun unwrapAngleDeltaDeg(fromDeg: Float, toDeg: Float): Float {
        var delta = (toDeg - fromDeg) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return if (delta.isFinite()) delta else 0f
    }

    /**
     * Forward transform matching Compose graphicsLayer(TransformOrigin.Center):
     * Scale/Flip -> Rotate around Center -> Translate in Canvas space.
     */
    fun objectLocalToCanvas(
        localOffset: Point2D,
        canvasSize: Size2D,
        transform: TransformState
    ): Point2D {
        val safe = sanitizeTransform(transform)
        val sx = safe.scaleX * (if (safe.flipX) -1f else 1f)
        val sy = safe.scaleY * (if (safe.flipY) -1f else 1f)
        val rad = Math.toRadians(safe.rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()

        val scaledX = localOffset.x * sx
        val scaledY = localOffset.y * sy
        val rotatedX = scaledX * c - scaledY * s
        val rotatedY = scaledX * s + scaledY * c

        return Point2D(
            x = canvasSize.width * 0.5f + safe.positionX + rotatedX,
            y = canvasSize.height * 0.5f + safe.positionY + rotatedY
        )
    }

    /**
     * Exact inverse transform (Canvas -> Object Local offset relative to object center).
     * Guarantees accurate hit detection even after arbitrary rotation, zoom, pan, or flip.
     */
    fun canvasToObjectLocal(
        canvasPoint: Point2D,
        canvasSize: Size2D,
        transform: TransformState
    ): Point2D {
        val safe = sanitizeTransform(transform)
        val px = canvasPoint.x - (canvasSize.width * 0.5f + safe.positionX)
        val py = canvasPoint.y - (canvasSize.height * 0.5f + safe.positionY)

        val rad = Math.toRadians(-safe.rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()

        val unrotX = px * c - py * s
        val unrotY = px * s + py * c

        val sx = safe.scaleX * (if (safe.flipX) -1f else 1f)
        val sy = safe.scaleY * (if (safe.flipY) -1f else 1f)

        return Point2D(
            x = unrotX / sx,
            y = unrotY / sy
        )
    }

    /**
     * Accurate oriented hit test against a layer's original un-transformed bounds.
     */
    fun hitTestLayer(
        canvasPoint: Point2D,
        canvasSize: Size2D,
        baseSize: Size2D,
        transform: TransformState,
        extraHitPaddingPx: Float = 0f
    ): Boolean {
        if (!canvasSize.isValid || !baseSize.isValid) return false
        val safe = sanitizeTransform(transform)
        val local = canvasToObjectLocal(canvasPoint, canvasSize, safe)
        val halfW = baseSize.width * 0.5f + (extraHitPaddingPx / safe.scaleX)
        val halfH = baseSize.height * 0.5f + (extraHitPaddingPx / safe.scaleY)
        return abs(local.x) <= halfW && abs(local.y) <= halfH
    }

    /**
     * Returns the frontmost (highest trackIndex) layer hit by a Canvas-space point.
     */
    fun findTopHitLayerId(
        canvasPoint: Point2D,
        canvasSize: Size2D,
        targets: List<LayerHitTarget>,
        extraHitPaddingPx: Float = 6f
    ): String? {
        if (!canvasSize.isValid) return null
        return targets
            .sortedByDescending { it.trackIndex }
            .firstOrNull { target ->
                hitTestLayer(
                    canvasPoint = canvasPoint,
                    canvasSize = canvasSize,
                    baseSize = target.baseSize,
                    transform = target.transform,
                    extraHitPaddingPx = extraHitPaddingPx
                )
            }?.id
    }

    /**
     * Computes the 4 exact geometric corners of the selection boundary in Canvas coordinates.
     *
     * Mirror flips (`flipX` / `flipY`) apply ONLY to the visual content inside the object —
     * NEVER to the selection corners or control icons. Keeping flips excluded here guarantees
     * Top-Left stays Top-Left (Close), Top-Right stays Top-Right (Edit), Bottom-Left stays
     * Bottom-Left (Flip), and Bottom-Right stays Bottom-Right (Zoom/Resize).
     *
     * [screenGapPx] expands the corners outward along the un-flipped rotated unit axes in Canvas
     * pixels so the Selection Outline keeps a crisp, constant visual gap at any zoom/angle.
     */
    fun objectCornersInCanvas(
        canvasSize: Size2D,
        baseSize: Size2D,
        transform: TransformState,
        screenGapPx: Float = 0f
    ): ObjectCorners {
        val safe = sanitizeTransform(transform).copy(flipX = false, flipY = false)
        val halfW = baseSize.width * 0.5f
        val halfH = baseSize.height * 0.5f

        val rawTL = objectLocalToCanvas(Point2D(-halfW, -halfH), canvasSize, safe)
        val rawTR = objectLocalToCanvas(Point2D(halfW, -halfH), canvasSize, safe)
        val rawBR = objectLocalToCanvas(Point2D(halfW, halfH), canvasSize, safe)
        val rawBL = objectLocalToCanvas(Point2D(-halfW, halfH), canvasSize, safe)

        if (screenGapPx == 0f) {
            return ObjectCorners(rawTL, rawTR, rawBR, rawBL)
        }

        // Unit vectors along the un-flipped rotated top edge and left edge
        val rightDx = rawTR.x - rawTL.x
        val rightDy = rawTR.y - rawTL.y
        val rightLen = hypot(rightDx, rightDy).coerceAtLeast(1e-4f)
        val uRightX = (rightDx / rightLen) * screenGapPx
        val uRightY = (rightDy / rightLen) * screenGapPx

        val downDx = rawBL.x - rawTL.x
        val downDy = rawBL.y - rawTL.y
        val downLen = hypot(downDx, downDy).coerceAtLeast(1e-4f)
        val uDownX = (downDx / downLen) * screenGapPx
        val uDownY = (downDy / downLen) * screenGapPx

        return ObjectCorners(
            topLeft = Point2D(rawTL.x - uRightX - uDownX, rawTL.y - uRightY - uDownY),
            topRight = Point2D(rawTR.x + uRightX - uDownX, rawTR.y + uRightY - uDownY),
            bottomRight = Point2D(rawBR.x + uRightX + uDownX, rawBR.y + uRightY + uDownY),
            bottomLeft = Point2D(rawBL.x - uRightX + uDownX, rawBL.y - uRightY + uDownY)
        )
    }

    /**
     * Exact axis-aligned bounding box (AABB) of the rotated + scaled object in Canvas space.
     */
    fun computeTransformedAabb(
        canvasSize: Size2D,
        baseSize: Size2D,
        transform: TransformState
    ): AxisAlignedBounds {
        val corners = objectCornersInCanvas(canvasSize, baseSize, transform, screenGapPx = 0f)
        val xs = floatArrayOf(corners.topLeft.x, corners.topRight.x, corners.bottomRight.x, corners.bottomLeft.x)
        val ys = floatArrayOf(corners.topLeft.y, corners.topRight.y, corners.bottomRight.y, corners.bottomLeft.y)
        return AxisAlignedBounds(
            minX = xs.min(),
            minY = ys.min(),
            maxX = xs.max(),
            maxY = ys.max()
        )
    }

    /**
     * Smooth boundary clamp keeping a guaranteed visible portion of the transformed object
     * inside the Canvas frame across arbitrary pan, zoom, and rotation.
     */
    fun clampPositionToCanvas(
        transform: TransformState,
        canvasSize: Size2D,
        baseSize: Size2D
    ): TransformState {
        val safe = sanitizeTransform(transform)
        if (!canvasSize.isValid || !baseSize.isValid) return safe

        val halfW = baseSize.width * 0.5f
        val halfH = baseSize.height * 0.5f
        val rad = Math.toRadians(safe.rotationDeg.toDouble())
        val absCos = abs(cos(rad)).toFloat()
        val absSin = abs(sin(rad)).toFloat()

        val aabbHalfW = abs(halfW * safe.scaleX) * absCos + abs(halfH * safe.scaleY) * absSin
        val aabbHalfH = abs(halfW * safe.scaleX) * absSin + abs(halfH * safe.scaleY) * absCos

        val canvasHalfW = canvasSize.width * 0.5f
        val canvasHalfH = canvasSize.height * 0.5f

        val minVisibleW = (min(canvasSize.width, aabbHalfW * 2f) * MIN_VISIBLE_RATIO).coerceAtLeast(1f)
        val minVisibleH = (min(canvasSize.height, aabbHalfH * 2f) * MIN_VISIBLE_RATIO).coerceAtLeast(1f)

        val maxOffsetX = (canvasHalfW + aabbHalfW - minVisibleW).coerceAtLeast(0f)
        val maxOffsetY = (canvasHalfH + aabbHalfH - minVisibleH).coerceAtLeast(0f)

        return safe.copy(
            positionX = safe.positionX.coerceIn(-maxOffsetX, maxOffsetX),
            positionY = safe.positionY.coerceIn(-maxOffsetY, maxOffsetY)
        )
    }

    /**
     * Single-finger direct manipulation: 1:1 synchronized movement from immutable baseline
     * with smooth AABB boundary protection. Never alters scale or rotation.
     */
    fun computeSingleFingerTransform(
        baseline: SingleFingerBaseline,
        currentFingerX: Float,
        currentFingerY: Float,
        canvasSize: Size2D,
        baseSize: Size2D
    ): TransformState {
        val baseT = sanitizeTransform(baseline.baselineTransform)
        val dx = if (currentFingerX.isFinite()) currentFingerX - baseline.startFingerX else 0f
        val dy = if (currentFingerY.isFinite()) currentFingerY - baseline.startFingerY else 0f
        val next = baseT.copy(
            positionX = baseT.positionX + dx,
            positionY = baseT.positionY + dy
        )
        return clampPositionToCanvas(next, canvasSize, baseSize)
    }

    /**
     * Strictly TWO-FINGER Zoom + Rotation ONLY — ZERO Position Translation!
     *
     * Computes scale (from inter-finger distance ratio) and rotation (from Finger 1 -> Finger 2
     * angular difference) directly from the immutable [baseline].
     * Centroid translation is completely disabled: [positionX] and [positionY] remain strictly
     * locked to [baseline.baselineTransform] with zero drift, jump, or unwanted movement.
     */
    fun computeTwoFingerAnchoredTransform(
        baseline: TwoFingerBaseline,
        currP1X: Float,
        currP1Y: Float,
        currP2X: Float,
        currP2Y: Float,
        canvasSize: Size2D,
        baseSize: Size2D
    ): TransformState {
        val latest = computeTwoFingerMetrics(currP1X, currP1Y, currP2X, currP2Y)
        val baseDist = baseline.metrics.distance.coerceAtLeast(MIN_TWO_FINGER_DISTANCE_PX)
        val latestDist = latest.distance.coerceAtLeast(MIN_TWO_FINGER_DISTANCE_PX)
        val rawZoom = (latestDist / baseDist).coerceIn(0.05f, 20f)
        val angleDeltaDeg = unwrapAngleDeltaDeg(baseline.metrics.angleDeg, latest.angleDeg)

        val baseT = sanitizeTransform(baseline.baselineTransform)
        val nextScaleX = (baseT.scaleX * rawZoom).coerceIn(MIN_SCALE, MAX_SCALE)
        val nextScaleY = (baseT.scaleY * rawZoom).coerceIn(MIN_SCALE, MAX_SCALE)

        // STRICT POSITION LOCK: Two-finger gestures MUST NEVER translate positionX or positionY!
        return sanitizeTransform(
            baseT.copy(
                positionX = baseT.positionX,
                positionY = baseT.positionY,
                scaleX = nextScaleX,
                scaleY = nextScaleY,
                rotationDeg = baseT.rotationDeg + angleDeltaDeg
            )
        )
    }

    /**
     * Convenience wrapper computing the exact 2-point similarity transform from [TwoFingerMetrics].
     */
    fun computeBaselineTransform(
        baseline: TwoFingerBaseline,
        latest: TwoFingerMetrics,
        canvasSize: Size2D,
        baseSize: Size2D
    ): TransformState {
        val rad = Math.toRadians(latest.angleDeg.toDouble())
        val halfDx = cos(rad).toFloat() * latest.distance * 0.5f
        val halfDy = sin(rad).toFloat() * latest.distance * 0.5f
        return computeTwoFingerAnchoredTransform(
            baseline = baseline,
            currP1X = latest.centroidX - halfDx,
            currP1Y = latest.centroidY - halfDy,
            currP2X = latest.centroidX + halfDx,
            currP2Y = latest.centroidY + halfDy,
            canvasSize = canvasSize,
            baseSize = baseSize
        )
    }

    /**
     * Baseline-relative uniform scaling for the bottom-right Zoom/Resize corner icon.
     * STRICTLY modifies scaleX and scaleY ONLY from the immutable [baseline].
     * Position, rotation, and flip flags remain strictly locked with zero boundary shift,
     * zero oscillation, and zero drift.
     */
    fun computeCornerResizeTransform(
        baseline: CornerResizeBaseline,
        currentDistance: Float,
        canvasSize: Size2D,
        baseSize: Size2D
    ): TransformState {
        val baseDist = baseline.baselineDistance.coerceAtLeast(MIN_TWO_FINGER_DISTANCE_PX)
        val safeCurrDist = if (currentDistance.isFinite()) currentDistance.coerceAtLeast(MIN_TWO_FINGER_DISTANCE_PX) else baseDist
        val ratio = (safeCurrDist / baseDist).coerceIn(0.05f, 20f)
        val baseT = sanitizeTransform(baseline.baselineTransform)
        return sanitizeTransform(
            baseT.copy(
                positionX = baseT.positionX,
                positionY = baseT.positionY,
                scaleX = (baseT.scaleX * ratio).coerceIn(MIN_SCALE, MAX_SCALE),
                scaleY = (baseT.scaleY * ratio).coerceIn(MIN_SCALE, MAX_SCALE),
                rotationDeg = baseT.rotationDeg,
                flipX = baseT.flipX,
                flipY = baseT.flipY
            )
        )
    }

    /**
     * Clamps a corner icon center strictly inside the visible bounds with minimal margin
     * so corner controls stay attached cleanly to the Selection Boundary without getting clipped.
     */
    fun clampCornerBadgeCenter(
        corner: Point2D,
        canvasSize: Size2D,
        edgeMarginPx: Float
    ): Point2D {
        return clampCornerBadgeCenterInBounds(
            corner = corner,
            minX = edgeMarginPx,
            minY = edgeMarginPx,
            maxX = (canvasSize.width - edgeMarginPx).coerceAtLeast(edgeMarginPx),
            maxY = (canvasSize.height - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        )
    }

    /**
     * Clamps a corner icon center within explicit Canvas-relative viewport bounds.
     * Leaves the corner completely untouched whenever it lies inside the visible viewport.
     */
    fun clampCornerBadgeCenterInBounds(
        corner: Point2D,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float
    ): Point2D {
        val safeMaxX = maxX.coerceAtLeast(minX)
        val safeMaxY = maxY.coerceAtLeast(minY)
        return Point2D(
            x = corner.x.coerceIn(minX, safeMaxX),
            y = corner.y.coerceIn(minY, safeMaxY)
        )
    }
}
