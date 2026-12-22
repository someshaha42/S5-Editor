package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.TransformState
import com.example.core.service.MaskGestureService
import com.example.core.service.MaskGestureService.PointF
import com.example.core.service.SelectionService
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val MaskGuideGreen = Color(0xFF47E3B5)
private val MaskHandleRed = Color(0xFFFF3B30)
private val MaskIconInk = Color(0xFF1A1D24)

enum class MaskActiveHandle {
    NONE,
    POSITION_ONE_FINGER,
    RECT_WIDTH_RED,
    RECT_HEIGHT_RED,
    CIRCLE_SHAPE_HORIZONTAL,
    CIRCLE_SHAPE_VERTICAL,
    OVAL_END_CURVATURE_LEFT,
    OVAL_END_CURVATURE_RIGHT,
    TWO_FINGER_ACTIVE
}

private data class MaskHandleGeometry(
    val layerW: Float,
    val layerH: Float,
    val frameLeft: Float,
    val frameTop: Float,
    val safeTr: TransformState,
    val rectHalfW: Float,
    val rectHalfH: Float,
    val circleRx: Float,
    val circleRy: Float,
    val ovalRx: Float,
    val ovalRy: Float
) {
    fun maskLocalToRoot(mx: Float, my: Float, mask: LayerMaskData): Offset {
        val rotRad = Math.toRadians(mask.rotationDeg.toDouble())
        val cosR = cos(rotRad).toFloat()
        val sinR = sin(rotRad).toFloat()
        val lx = mask.centerX * layerW + mx * cosR - my * sinR
        val ly = mask.centerY * layerH + mx * sinR + my * cosR
        return layerLocalToRoot(Offset(lx, ly), frameLeft, frameTop, layerW, layerH, safeTr)
    }

    fun rootToLayerLocal(rootPos: Offset): PointF {
        val inFrame = Offset(rootPos.x - frameLeft, rootPos.y - frameTop)
        val local = canvasToLayerLocal(inFrame, layerW, layerH, safeTr)
        return PointF(local.x, local.y)
    }
}

private fun computeMaskGeometry(
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameBoundsInRoot: Rect,
    rootOriginInRoot: Offset
): MaskHandleGeometry {
    val w = frameBoundsInRoot.width.coerceAtLeast(1f)
    val h = frameBoundsInRoot.height.coerceAtLeast(1f)
    val minDim = min(w, h)
    return MaskHandleGeometry(
        layerW = w,
        layerH = h,
        frameLeft = frameBoundsInRoot.left - rootOriginInRoot.x,
        frameTop = frameBoundsInRoot.top - rootOriginInRoot.y,
        safeTr = SelectionService.sanitizeTransform(layerTransform),
        rectHalfW = mask.widthFrac.coerceIn(0.06f, 2.4f) * w * 0.5f,
        rectHalfH = mask.heightFrac.coerceIn(0.06f, 2.4f) * h * 0.5f,
        circleRx = mask.widthFrac.coerceIn(0.06f, 2.4f) * minDim * 0.5f,
        circleRy = mask.heightFrac.coerceIn(0.06f, 2.4f) * minDim * 0.5f,
        ovalRx = mask.widthFrac.coerceIn(0.08f, 2.4f) * w * 0.5f,
        ovalRy = mask.heightFrac.coerceIn(0.05f, 2.0f) * h * 0.5f
    )
}

/**
 * Pure visual Floating Mask Overlay rendered at root EditorScreen level (zIndex 10f),
 * strictly above normal editor UI layers (bars, canvas, splitter, timeline) and below
 * the active Mask Option Panel (zIndex 20f).
 *
 * ZERO on-canvas Fade/Feather icons are drawn on any mask tool — Fade is controlled
 * exclusively by the single universal Fade slider inside the Mask Option Panel.
 */
@Composable
fun FloatingMaskOverlay(
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameBoundsInRoot: Rect,
    rootOriginInRoot: Offset,
    activeHandle: MaskActiveHandle,
    modifier: Modifier = Modifier
) {
    if (mask.shape == LayerMaskShape.NONE || frameBoundsInRoot.width <= 1f || frameBoundsInRoot.height <= 1f) {
        return
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("floating_mask_overlay")
    ) {
        val geom = computeMaskGeometry(mask, layerTransform, frameBoundsInRoot, rootOriginInRoot)
        val w = geom.layerW
        val h = geom.layerH
        val safeTr = geom.safeTr
        val zScale = (1f + safeTr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
        val diag = hypot(size.width, size.height) + hypot(w, h)

        withTransform({
            translate(left = geom.frameLeft + safeTr.positionX, top = geom.frameTop + safeTr.positionY)
            rotate(degrees = safeTr.rotationDeg, pivot = Offset(w * 0.5f, h * 0.5f))
            scale(
                scaleX = safeTr.scaleX * zScale * (if (safeTr.flipX) -1f else 1f),
                scaleY = safeTr.scaleY * zScale * (if (safeTr.flipY) -1f else 1f),
                pivot = Offset(w * 0.5f, h * 0.5f)
            )
            translate(left = mask.centerX * w, top = mask.centerY * h)
            rotate(degrees = mask.rotationDeg, pivot = Offset.Zero)
        }) {
            // Keep stroke & handle visuals crisp and uniform regardless of layer scale
            val invScale = (1f / ((abs(safeTr.scaleX) + abs(safeTr.scaleY)) * 0.5f * zScale).coerceAtLeast(0.2f))
                .coerceIn(0.25f, 4f)
            val outlineWidth = 2.dp.toPx() * invScale

            when (mask.shape) {
                LayerMaskShape.SPLIT -> {
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, 0f),
                        end = Offset(diag, 0f),
                        strokeWidth = outlineWidth
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.MIRROR -> {
                    val halfBand = mask.heightFrac.coerceIn(0.04f, 1.8f) * h * 0.5f
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, -halfBand),
                        end = Offset(diag, -halfBand),
                        strokeWidth = outlineWidth
                    )
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, halfBand),
                        end = Offset(diag, halfBand),
                        strokeWidth = outlineWidth
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.ROUND_SQUARE -> {
                    val shapePath = LayerMaskRenderer.buildShapePath(w, h, mask).asComposePath()
                    drawPath(
                        path = shapePath,
                        color = MaskGuideGreen,
                        style = Stroke(width = outlineWidth)
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.CIRCLE -> {
                    val shapePath = LayerMaskRenderer.buildShapePath(w, h, mask).asComposePath()
                    drawPath(
                        path = shapePath,
                        color = MaskGuideGreen,
                        style = Stroke(width = outlineWidth)
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.OVAL -> {
                    val shapePath = LayerMaskRenderer.buildShapePath(w, h, mask).asComposePath()
                    drawPath(
                        path = shapePath,
                        color = MaskGuideGreen,
                        style = Stroke(width = outlineWidth)
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.NONE -> Unit
            }
        }

        // Draw dedicated control handles in root screen space so they stay exact, un-distorted,
        // and crisp above the outline regardless of layer flip/scale/rotation!
        when (mask.shape) {
            LayerMaskShape.ROUND_SQUARE -> {
                val widthHandlePos = geom.maskLocalToRoot(geom.rectHalfW, 0f, mask)
                val heightHandlePos = geom.maskLocalToRoot(0f, -geom.rectHalfH, mask)
                drawRedDimensionHandle(
                    center = widthHandlePos,
                    isHorizontal = true,
                    rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                    isActive = activeHandle == MaskActiveHandle.RECT_WIDTH_RED
                )
                drawRedDimensionHandle(
                    center = heightHandlePos,
                    isHorizontal = false,
                    rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                    isActive = activeHandle == MaskActiveHandle.RECT_HEIGHT_RED
                )
            }

            LayerMaskShape.CIRCLE -> {
                val horizPos = geom.maskLocalToRoot(geom.circleRx, 0f, mask)
                val vertPos = geom.maskLocalToRoot(0f, -geom.circleRy, mask)
                drawCircleShapeHandle(
                    center = horizPos,
                    isHorizontal = true,
                    rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                    isActive = activeHandle == MaskActiveHandle.CIRCLE_SHAPE_HORIZONTAL
                )
                drawCircleShapeHandle(
                    center = vertPos,
                    isHorizontal = false,
                    rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                    isActive = activeHandle == MaskActiveHandle.CIRCLE_SHAPE_VERTICAL
                )
            }

            LayerMaskShape.OVAL -> {
                val leftPos = geom.maskLocalToRoot(-geom.ovalRx, 0f, mask)
                val rightPos = geom.maskLocalToRoot(geom.ovalRx, 0f, mask)
                drawOvalCurvatureHandle(
                    center = leftPos,
                    isLeftEnd = true,
                    curvature = mask.leftEndCurvature,
                    rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                    isActive = activeHandle == MaskActiveHandle.OVAL_END_CURVATURE_LEFT
                )
                drawOvalCurvatureHandle(
                    center = rightPos,
                    isLeftEnd = false,
                    curvature = mask.rightEndCurvature,
                    rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                    isActive = activeHandle == MaskActiveHandle.OVAL_END_CURVATURE_RIGHT
                )
            }

            else -> Unit
        }
    }
}

/**
 * Root-level continuous gesture tracker for Masking Mode using [PointerEventPass.Initial].
 *
 * Guarantees:
 *  - Touches starting inside [optionPanelBoundsInRoot] are completely ignored so the Mask Option Panel
 *    (Fade slider, Cancel, Apply, Invert, Auto-Fit, 6 shape icons) stays 100% responsive.
 *  - Touches starting anywhere inside [previewBoundsInRoot] OR directly on any floating handle
 *    are claimed immediately and tracked CONTINUOUSLY across the ENTIRE screen — even when fingers
 *    move outside canvas boundaries — until all fingers are lifted.
 *  - Enforces strict per-tool gesture separation via [MaskGestureService]:
 *      * SPLIT:        1F = Position ONLY, 2F = Rotation ONLY
 *      * MIRROR:       1F = Position ONLY, 2F = Mirror Line Spacing ONLY
 *      * ROUND_SQUARE: 1F = Position ONLY, 2F = Overall Size ONLY, Red handles = Width/Height ONLY
 *      * CIRCLE:       1F = Position ONLY, 2F = Overall Size ONLY, Shape handles = area-preserving proportion ONLY
 *      * OVAL:         1F = Position ONLY, 2F = Straight-Side Spacing ONLY, End handles = Left/Right curvature ONLY
 */
@Composable
fun Modifier.continuousMaskGestureTracking(
    enabled: Boolean,
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameBoundsInRoot: Rect,
    previewBoundsInRoot: Rect,
    optionPanelBoundsInRoot: Rect,
    rootCoordinatesProvider: () -> LayoutCoordinates?,
    onActiveHandleChange: (MaskActiveHandle) -> Unit,
    onUpdateMask: (LayerMaskData) -> Unit
): Modifier {
    val latestMask by rememberUpdatedState(mask)
    val latestTransform by rememberUpdatedState(layerTransform)
    val latestFrameBounds by rememberUpdatedState(frameBoundsInRoot)
    val latestPreviewBounds by rememberUpdatedState(previewBoundsInRoot)
    val latestOptionBounds by rememberUpdatedState(optionPanelBoundsInRoot)
    val latestRootCoords by rememberUpdatedState(rootCoordinatesProvider)
    val latestOnHandleChange by rememberUpdatedState(onActiveHandleChange)
    val latestOnUpdate by rememberUpdatedState(onUpdateMask)

    if (!enabled || mask.shape == LayerMaskShape.NONE) return this

    return this.pointerInput(enabled, mask.shape) {
        val handleHitRadiusPx = 30.dp.toPx()

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val rootCoords = latestRootCoords()
            val rootOrigin = rootCoords?.positionInRoot() ?: Offset.Zero
            val downInRoot = Offset(down.position.x + rootOrigin.x, down.position.y + rootOrigin.y)

            // Never intercept touches that begin inside the Mask Option Panel (zIndex 20f)
            val optBounds = latestOptionBounds
            if (optBounds.width > 0f && optBounds.height > 0f && optBounds.contains(downInRoot)) {
                return@awaitEachGesture
            }

            val curMask = latestMask
            val frameBounds = latestFrameBounds
            if (curMask.shape == LayerMaskShape.NONE || frameBounds.width <= 1f || frameBounds.height <= 1f) {
                return@awaitEachGesture
            }

            val geom0 = computeMaskGeometry(curMask, latestTransform, frameBounds, rootOrigin)

            // Hit-test floating dedicated handles in root screen space first
            val claimedHandle = hitTestMaskHandle(
                downRootLocal = down.position,
                mask = curMask,
                geom = geom0,
                hitRadiusPx = handleHitRadiusPx
            )

            // If not on a floating handle, claim only if the initial touch starts inside the preview area
            val previewBounds = latestPreviewBounds
            val insidePreview = previewBounds.width > 0f && previewBounds.height > 0f && previewBounds.contains(downInRoot)
            if (claimedHandle == MaskActiveHandle.NONE && !insidePreview) {
                return@awaitEachGesture
            }

            var mode = if (claimedHandle != MaskActiveHandle.NONE) {
                claimedHandle
            } else {
                MaskActiveHandle.POSITION_ONE_FINGER
            }
            val isDedicatedHandleSession = claimedHandle != MaskActiveHandle.NONE

            latestOnHandleChange(mode)
            down.consume()

            var singleId: PointerId = down.id
            var startMask = curMask
            var startLocal = geom0.rootToLayerLocal(down.position)
            var startMaskLocal = MaskGestureService.toMaskLocal(
                startLocal.x,
                startLocal.y,
                startMask.centerX * geom0.layerW,
                startMask.centerY * geom0.layerH,
                startMask.rotationDeg
            )
            var twoFingerSnapshot: MaskGestureService.TwoFingerSnapshot? = null
            var twoFingerIds: Pair<PointerId, PointerId>? = null

            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) {
                        break
                    }

                    val rOriginNow = latestRootCoords()?.positionInRoot() ?: Offset.Zero
                    val geomNow = computeMaskGeometry(latestMask, latestTransform, latestFrameBounds, rOriginNow)

                    // Consume all pointer events during an active continuous mask gesture so nothing else steals it
                    pressed.forEach { it.consume() }

                    // If user began on a dedicated single-finger handle (Red width/height, Circle shape, Oval curvature),
                    // lock strictly to that handle until release so nothing else accidentally mixes in.
                    if (isDedicatedHandleSession) {
                        val c = pressed.firstOrNull { it.id == singleId } ?: pressed[0]
                        singleId = c.id
                        val curLocal = geomNow.rootToLayerLocal(c.position)
                        val curInStartMask = MaskGestureService.toMaskLocal(
                            curLocal.x,
                            curLocal.y,
                            startMask.centerX * geomNow.layerW,
                            startMask.centerY * geomNow.layerH,
                            startMask.rotationDeg
                        )
                        val nextMask = when (mode) {
                            MaskActiveHandle.RECT_WIDTH_RED -> MaskGestureService.applyRectangleDimensionHandle(
                                startMask = startMask,
                                maskLocalX = curInStartMask.x,
                                maskLocalY = curInStartMask.y,
                                layerWidth = geomNow.layerW,
                                layerHeight = geomNow.layerH,
                                isHorizontalWidth = true
                            )
                            MaskActiveHandle.RECT_HEIGHT_RED -> MaskGestureService.applyRectangleDimensionHandle(
                                startMask = startMask,
                                maskLocalX = curInStartMask.x,
                                maskLocalY = curInStartMask.y,
                                layerWidth = geomNow.layerW,
                                layerHeight = geomNow.layerH,
                                isHorizontalWidth = false
                            )
                            MaskActiveHandle.CIRCLE_SHAPE_HORIZONTAL -> MaskGestureService.applyCircleShapeHandle(
                                startMask = startMask,
                                maskLocalX = curInStartMask.x,
                                maskLocalY = curInStartMask.y,
                                layerWidth = geomNow.layerW,
                                layerHeight = geomNow.layerH,
                                isHorizontalShape = true
                            )
                            MaskActiveHandle.CIRCLE_SHAPE_VERTICAL -> MaskGestureService.applyCircleShapeHandle(
                                startMask = startMask,
                                maskLocalX = curInStartMask.x,
                                maskLocalY = curInStartMask.y,
                                layerWidth = geomNow.layerW,
                                layerHeight = geomNow.layerH,
                                isHorizontalShape = false
                            )
                            MaskActiveHandle.OVAL_END_CURVATURE_LEFT -> MaskGestureService.applyOvalEndCurvatureHandle(
                                startMask = startMask,
                                startLocalMaskX = startMaskLocal.x,
                                currentLocalMaskX = curInStartMask.x,
                                layerWidth = geomNow.layerW,
                                layerHeight = geomNow.layerH,
                                isLeftEnd = true
                            )
                            MaskActiveHandle.OVAL_END_CURVATURE_RIGHT -> MaskGestureService.applyOvalEndCurvatureHandle(
                                startMask = startMask,
                                startLocalMaskX = startMaskLocal.x,
                                currentLocalMaskX = curInStartMask.x,
                                layerWidth = geomNow.layerW,
                                layerHeight = geomNow.layerH,
                                isLeftEnd = false
                            )
                            else -> startMask
                        }
                        if (nextMask != latestMask) {
                            latestOnUpdate(nextMask)
                        }
                        continue
                    }

                    // Canvas-level continuous gesture: 1-Finger = Position ONLY, 2-Finger = Tool's STRICT 2F action ONLY
                    if (pressed.size >= 2) {
                        val c1 = pressed[0]
                        val c2 = pressed[1]
                        val lp1 = geomNow.rootToLayerLocal(c1.position)
                        val lp2 = geomNow.rootToLayerLocal(c2.position)
                        val curPair = Pair(c1.id, c2.id)

                        if (mode != MaskActiveHandle.TWO_FINGER_ACTIVE || twoFingerSnapshot == null || twoFingerIds != curPair) {
                            mode = MaskActiveHandle.TWO_FINGER_ACTIVE
                            twoFingerIds = curPair
                            twoFingerSnapshot = MaskGestureService.captureTwoFingerSnapshot(
                                mask = latestMask,
                                p1 = lp1,
                                p2 = lp2
                            )
                            latestOnHandleChange(mode)
                        } else {
                            val nextMask = MaskGestureService.applyTwoFingerGesture(
                                start = twoFingerSnapshot!!,
                                p1 = lp1,
                                p2 = lp2
                            )
                            if (nextMask != latestMask) {
                                latestOnUpdate(nextMask)
                            }
                        }
                    } else {
                        val c = pressed[0]
                        val curLocal = geomNow.rootToLayerLocal(c.position)

                        // Seamless 2 -> 1 handoff back to 1-Finger Position ONLY (zero jump!)
                        if (mode != MaskActiveHandle.POSITION_ONE_FINGER || c.id != singleId) {
                            mode = MaskActiveHandle.POSITION_ONE_FINGER
                            singleId = c.id
                            startMask = latestMask
                            startLocal = curLocal
                            startMaskLocal = MaskGestureService.toMaskLocal(
                                startLocal.x,
                                startLocal.y,
                                startMask.centerX * geomNow.layerW,
                                startMask.centerY * geomNow.layerH,
                                startMask.rotationDeg
                            )
                            twoFingerSnapshot = null
                            twoFingerIds = null
                            latestOnHandleChange(mode)
                        }

                        val nextMask = MaskGestureService.applySingleFingerPosition(
                            startMask = startMask,
                            dxLocal = curLocal.x - startLocal.x,
                            dyLocal = curLocal.y - startLocal.y,
                            layerWidth = geomNow.layerW,
                            layerHeight = geomNow.layerH
                        )
                        if (nextMask != latestMask) {
                            latestOnUpdate(nextMask)
                        }
                    }
                }
            } finally {
                latestOnHandleChange(MaskActiveHandle.NONE)
            }
        }
    }
}

private fun hitTestMaskHandle(
    downRootLocal: Offset,
    mask: LayerMaskData,
    geom: MaskHandleGeometry,
    hitRadiusPx: Float
): MaskActiveHandle {
    fun near(target: Offset): Boolean =
        hypot(downRootLocal.x - target.x, downRootLocal.y - target.y) <= hitRadiusPx

    return when (mask.shape) {
        LayerMaskShape.ROUND_SQUARE -> {
            val wPos = geom.maskLocalToRoot(geom.rectHalfW, 0f, mask)
            val hPos = geom.maskLocalToRoot(0f, -geom.rectHalfH, mask)
            when {
                near(wPos) -> MaskActiveHandle.RECT_WIDTH_RED
                near(hPos) -> MaskActiveHandle.RECT_HEIGHT_RED
                else -> MaskActiveHandle.NONE
            }
        }
        LayerMaskShape.CIRCLE -> {
            val hPos = geom.maskLocalToRoot(geom.circleRx, 0f, mask)
            val vPos = geom.maskLocalToRoot(0f, -geom.circleRy, mask)
            when {
                near(hPos) -> MaskActiveHandle.CIRCLE_SHAPE_HORIZONTAL
                near(vPos) -> MaskActiveHandle.CIRCLE_SHAPE_VERTICAL
                else -> MaskActiveHandle.NONE
            }
        }
        LayerMaskShape.OVAL -> {
            val leftPos = geom.maskLocalToRoot(-geom.ovalRx, 0f, mask)
            val rightPos = geom.maskLocalToRoot(geom.ovalRx, 0f, mask)
            when {
                near(leftPos) -> MaskActiveHandle.OVAL_END_CURVATURE_LEFT
                near(rightPos) -> MaskActiveHandle.OVAL_END_CURVATURE_RIGHT
                else -> MaskActiveHandle.NONE
            }
        }
        else -> MaskActiveHandle.NONE
    }
}

private fun DrawScope.drawCenterAnchor(invScale: Float) {
    drawCircle(
        color = Color.Black.copy(alpha = 0.45f),
        radius = 7.dp.toPx() * invScale,
        center = Offset.Zero
    )
    drawCircle(
        color = MaskGuideGreen,
        radius = 5.8.dp.toPx() * invScale,
        center = Offset.Zero,
        style = Stroke(width = 2.dp.toPx() * invScale)
    )
}

private fun DrawScope.drawRedDimensionHandle(
    center: Offset,
    isHorizontal: Boolean,
    rotationDeg: Float,
    isActive: Boolean
) {
    val r = if (isActive) 13.dp.toPx() else 11.dp.toPx()
    withTransform({
        translate(center.x, center.y)
        rotate(rotationDeg, Offset.Zero)
    }) {
        drawCircle(color = Color.Black.copy(alpha = 0.35f), radius = r + 2.dp.toPx(), center = Offset.Zero)
        drawCircle(color = MaskHandleRed, radius = r, center = Offset.Zero)
        drawCircle(color = Color.White, radius = r, center = Offset.Zero, style = Stroke(width = 1.8.dp.toPx()))
        val d = 4.6.dp.toPx()
        val p = Path().apply {
            if (isHorizontal) {
                moveTo(-d * 0.55f, 0f); lineTo(d * 0.55f, 0f)
                moveTo(-d * 0.25f, -d * 0.55f); lineTo(-d * 0.72f, 0f); lineTo(-d * 0.25f, d * 0.55f)
                moveTo(d * 0.25f, -d * 0.55f); lineTo(d * 0.72f, 0f); lineTo(d * 0.25f, d * 0.55f)
            } else {
                moveTo(0f, -d * 0.55f); lineTo(0f, d * 0.55f)
                moveTo(-d * 0.55f, -d * 0.25f); lineTo(0f, -d * 0.72f); lineTo(d * 0.55f, -d * 0.25f)
                moveTo(-d * 0.55f, d * 0.25f); lineTo(0f, d * 0.72f); lineTo(d * 0.55f, d * 0.25f)
            }
        }
        drawPath(
            path = p,
            color = Color.White,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun DrawScope.drawCircleShapeHandle(
    center: Offset,
    isHorizontal: Boolean,
    rotationDeg: Float,
    isActive: Boolean
) {
    val r = if (isActive) 13.dp.toPx() else 11.dp.toPx()
    withTransform({
        translate(center.x, center.y)
        rotate(rotationDeg, Offset.Zero)
    }) {
        drawCircle(color = Color.Black.copy(alpha = 0.30f), radius = r + 1.8.dp.toPx(), center = Offset.Zero)
        drawCircle(color = Color.White, radius = r, center = Offset.Zero)
        drawCircle(color = MaskGuideGreen, radius = r, center = Offset.Zero, style = Stroke(width = 1.6.dp.toPx()))
        val d = 4.4.dp.toPx()
        val p = Path().apply {
            if (isHorizontal) {
                moveTo(-d * 0.2f, -d * 0.75f); lineTo(-d * 0.85f, 0f); lineTo(-d * 0.2f, d * 0.75f)
                moveTo(d * 0.2f, -d * 0.75f); lineTo(d * 0.85f, 0f); lineTo(d * 0.2f, d * 0.75f)
            } else {
                moveTo(-d * 0.75f, -d * 0.2f); lineTo(0f, -d * 0.85f); lineTo(d * 0.75f, -d * 0.2f)
                moveTo(-d * 0.75f, d * 0.2f); lineTo(0f, d * 0.85f); lineTo(d * 0.75f, d * 0.2f)
            }
        }
        drawPath(
            path = p,
            color = MaskIconInk,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun DrawScope.drawOvalCurvatureHandle(
    center: Offset,
    isLeftEnd: Boolean,
    curvature: Float,
    rotationDeg: Float,
    isActive: Boolean
) {
    val r = if (isActive) 13.5.dp.toPx() else 11.5.dp.toPx()
    val c = curvature.coerceIn(0f, 1f)
    withTransform({
        translate(center.x, center.y)
        rotate(rotationDeg, Offset.Zero)
    }) {
        drawCircle(color = Color.Black.copy(alpha = 0.30f), radius = r + 1.8.dp.toPx(), center = Offset.Zero)
        drawCircle(color = Color.White, radius = r, center = Offset.Zero)
        drawCircle(color = MaskGuideGreen, radius = r, center = Offset.Zero, style = Stroke(width = 1.8.dp.toPx()))
        // Dynamic curvature bracket showing flat (0) <-> rounded semicircle (1)
        val halfH = 4.6.dp.toPx()
        val bend = c * 3.8.dp.toPx() * (if (isLeftEnd) -1f else 1f)
        val baseX = if (isLeftEnd) 1.5.dp.toPx() else -1.5.dp.toPx()
        val p = Path().apply {
            moveTo(baseX, -halfH)
            quadraticTo(baseX + bend * 1.4f, 0f, baseX, halfH)
        }
        drawPath(
            path = p,
            color = MaskIconInk,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun layerLocalToRoot(
    point: Offset,
    frameLeft: Float,
    frameTop: Float,
    canvasW: Float,
    canvasH: Float,
    tr: TransformState
): Offset {
    val zScale = (1f + tr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
    val sx = tr.scaleX * zScale * (if (tr.flipX) -1f else 1f)
    val sy = tr.scaleY * zScale * (if (tr.flipY) -1f else 1f)
    val pivotX = canvasW * 0.5f
    val pivotY = canvasH * 0.5f

    val lx = (point.x - pivotX) * sx
    val ly = (point.y - pivotY) * sy
    val rad = tr.rotationDeg * (PI / 180.0)
    val cosR = cos(rad).toFloat()
    val sinR = sin(rad).toFloat()
    val rx = lx * cosR - ly * sinR
    val ry = lx * sinR + ly * cosR

    return Offset(
        frameLeft + tr.positionX + pivotX + rx,
        frameTop + tr.positionY + pivotY + ry
    )
}

private fun canvasToLayerLocal(
    point: Offset,
    canvasW: Float,
    canvasH: Float,
    tr: TransformState
): Offset {
    val zScale = (1f + tr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
    val sx = (tr.scaleX * zScale * (if (tr.flipX) -1f else 1f)).takeIf { abs(it) > 1e-4f } ?: 1f
    val sy = (tr.scaleY * zScale * (if (tr.flipY) -1f else 1f)).takeIf { abs(it) > 1e-4f } ?: 1f
    val pivotX = canvasW * 0.5f
    val pivotY = canvasH * 0.5f

    val dx = point.x - tr.positionX - pivotX
    val dy = point.y - tr.positionY - pivotY
    val rad = -tr.rotationDeg * (PI / 180.0)
    val cosR = cos(rad).toFloat()
    val sinR = sin(rad).toFloat()
    val rx = dx * cosR - dy * sinR
    val ry = dx * sinR + dy * cosR

    return Offset(
        pivotX + rx / sx,
        pivotY + ry / sy
    )
}
