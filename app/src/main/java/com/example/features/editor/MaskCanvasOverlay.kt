package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.TransformState
import com.example.core.service.MaskGestureService
import com.example.core.service.MaskGestureService.PointF
import com.example.core.service.SelectionService
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val MaskGuideGreen = Color(0xFF47E3B5)

private enum class MaskHandleDrag {
    NONE,
    MOVE,
    ROTATE_LINE,
    RESIZE_TOP,
    RESIZE_RIGHT,
    FEATHER,
    CORNER_RADIUS,
    BAND_HEIGHT,
    TWO_FINGER_TRANSFORM
}

/**
 * Interactive multi-touch on-canvas mask overlay covering the full preview viewport:
 *  - 2-finger pinch: zooms/resizes the mask smoothly (Circle, Oval, Rectangle, Mirror band)
 *  - 2-finger twist: rotates direction smoothly for all mask shapes
 *  - 2-finger drag: pans mask center smoothly (seamless 1↔2↔1 finger transitions!)
 *  - 1-finger drag on canvas/center: moves mask position
 *  - 1-finger drag on Feather handle: softens/sharpens inner+outer edge with live dashed guide
 *  - 1-finger drag on Top (^) / Right (>) arrows: resizes height/width independently
 *  - 1-finger drag on bottom-left dial (Rectangle): smoothly rounds/sharpens corners
 *  - 1-finger drag on Split/Mirror green lines: rotates split or widens/narrows mirror band
 */
@Composable
fun MaskCanvasOverlay(
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameSize: IntSize,
    onUpdateMask: (LayerMaskData) -> Unit,
    modifier: Modifier = Modifier
) {
    if (mask.shape == LayerMaskShape.NONE) return

    val latestMask by rememberUpdatedState(mask)
    val latestTransform by rememberUpdatedState(layerTransform)
    val latestFrameSize by rememberUpdatedState(frameSize)
    val latestOnUpdate by rememberUpdatedState(onUpdateMask)
    var activeDrag by remember { mutableStateOf(MaskHandleDrag.NONE) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("mask_canvas_overlay")
            .pointerInput(mask.shape) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val outerW = size.width.toFloat().coerceAtLeast(1f)
                    val outerH = size.height.toFloat().coerceAtLeast(1f)
                    val fs = latestFrameSize
                    val w = (if (fs.width > 0) fs.width.toFloat() else outerW).coerceAtLeast(1f)
                    val h = (if (fs.height > 0) fs.height.toFloat() else outerH).coerceAtLeast(1f)
                    val frameLeft = (outerW - w) * 0.5f
                    val frameTop = (outerH - h) * 0.5f

                    val safeTr0 = SelectionService.sanitizeTransform(latestTransform)
                    fun toLayerLocal(outerPos: Offset, tr: TransformState = safeTr0): PointF {
                        val inFrame = Offset(outerPos.x - frameLeft, outerPos.y - frameTop)
                        val loc = canvasToLayerLocal(inFrame, w, h, tr)
                        return PointF(loc.x, loc.y)
                    }

                    val curMask = latestMask
                    val downLocal = toLayerLocal(down.position, safeTr0)
                    val cx = curMask.centerX * w
                    val cy = curMask.centerY * h
                    val minDim = min(w, h)
                    val featherBaseDist = 26.dp.toPx()
                    val featherRangePx = 92.dp.toPx()
                    val featherHandleDist = featherBaseDist + curMask.feather.coerceIn(0f, 1f) * featherRangePx
                    val handleHitRadius = 28.dp.toPx()

                    val rotRad = Math.toRadians(curMask.rotationDeg.toDouble())
                    val cosR = cos(rotRad).toFloat()
                    val sinR = sin(rotRad).toFloat()
                    fun maskToLocal(mx: Float, my: Float): Offset = Offset(
                        cx + mx * cosR - my * sinR,
                        cy + mx * sinR + my * cosR
                    )

                    val downInMask = MaskGestureService.toMaskLocal(
                        downLocal.x, downLocal.y, cx, cy, curMask.rotationDeg
                    )
                    val shapeHalfW = when (curMask.shape) {
                        LayerMaskShape.CIRCLE -> minDim * curMask.widthFrac * 0.5f
                        else -> w * curMask.widthFrac * 0.5f
                    }
                    val shapeHalfH = when (curMask.shape) {
                        LayerMaskShape.CIRCLE -> minDim * curMask.widthFrac * 0.5f
                        else -> h * curMask.heightFrac * 0.5f
                    }

                    var dragMode = when (curMask.shape) {
                        LayerMaskShape.SPLIT -> {
                            val featherPos = maskToLocal(0f, featherHandleDist)
                            when {
                                hypot(downLocal.x - featherPos.x, downLocal.y - featherPos.y) <= handleHitRadius ->
                                    MaskHandleDrag.FEATHER
                                hypot(downLocal.x - cx, downLocal.y - cy) <= 28.dp.toPx() ->
                                    MaskHandleDrag.MOVE
                                abs(downInMask.y) <= 22.dp.toPx() ->
                                    MaskHandleDrag.ROTATE_LINE
                                else -> MaskHandleDrag.MOVE
                            }
                        }

                        LayerMaskShape.MIRROR -> {
                            val halfBand = shapeHalfH
                            val featherPos = maskToLocal(0f, halfBand + featherHandleDist)
                            when {
                                hypot(downLocal.x - featherPos.x, downLocal.y - featherPos.y) <= handleHitRadius ->
                                    MaskHandleDrag.FEATHER
                                hypot(downLocal.x - cx, downLocal.y - cy) <= 28.dp.toPx() ->
                                    MaskHandleDrag.MOVE
                                abs(abs(downInMask.y) - halfBand) <= 24.dp.toPx() ->
                                    MaskHandleDrag.BAND_HEIGHT
                                else -> MaskHandleDrag.MOVE
                            }
                        }

                        LayerMaskShape.ROUND_SQUARE,
                        LayerMaskShape.CIRCLE,
                        LayerMaskShape.OVAL -> {
                            val topHandle = maskToLocal(0f, -shapeHalfH - 12.dp.toPx())
                            val rightHandle = maskToLocal(shapeHalfW + 12.dp.toPx(), 0f)
                            val featherPos = maskToLocal(0f, shapeHalfH + featherHandleDist)
                            val cornerPos = if (curMask.shape == LayerMaskShape.ROUND_SQUARE) {
                                maskToLocal(-shapeHalfW, shapeHalfH)
                            } else null

                            when {
                                cornerPos != null && hypot(downLocal.x - cornerPos.x, downLocal.y - cornerPos.y) <= handleHitRadius + 6.dp.toPx() ->
                                    MaskHandleDrag.CORNER_RADIUS
                                hypot(downLocal.x - featherPos.x, downLocal.y - featherPos.y) <= handleHitRadius ->
                                    MaskHandleDrag.FEATHER
                                hypot(downLocal.x - topHandle.x, downLocal.y - topHandle.y) <= handleHitRadius ->
                                    MaskHandleDrag.RESIZE_TOP
                                hypot(downLocal.x - rightHandle.x, downLocal.y - rightHandle.y) <= handleHitRadius ->
                                    MaskHandleDrag.RESIZE_RIGHT
                                else -> MaskHandleDrag.MOVE
                            }
                        }

                        LayerMaskShape.NONE -> MaskHandleDrag.NONE
                    }

                    activeDrag = dragMode
                    var singleId: PointerId = down.id
                    var startMask = curMask
                    var startLocal = downLocal
                    var startMaskLocal = downInMask
                    var startAngleDeg = Math.toDegrees(
                        atan2((downLocal.y - cy).toDouble(), (downLocal.x - cx).toDouble())
                    ).toFloat()
                    var twoFingerSnapshot: MaskGestureService.TwoFingerSnapshot? = null
                    var twoFingerIds: Pair<PointerId, PointerId>? = null
                    var lockedIntent = MaskGestureService.TwoFingerIntent.UNDECIDED
                    var prevP1: PointF? = null
                    var prevP2: PointF? = null
                    var lastMotionTimeMs = down.uptimeMillis
                    val lockThresholdPx = 14.dp.toPx()
                    val dwellUnlockMs = 240L
                    val motionEpsilonPx = 2.8.dp.toPx()

                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            activeDrag = MaskHandleDrag.NONE
                            break
                        }

                        val trNow = SelectionService.sanitizeTransform(latestTransform)
                        val fsNow = latestFrameSize
                        val wNow = (if (fsNow.width > 0) fsNow.width.toFloat() else size.width.toFloat()).coerceAtLeast(1f)
                        val hNow = (if (fsNow.height > 0) fsNow.height.toFloat() else size.height.toFloat()).coerceAtLeast(1f)
                        val flNow = (size.width.toFloat() - wNow) * 0.5f
                        val ftNow = (size.height.toFloat() - hNow) * 0.5f
                        fun toLocalNow(p: Offset): PointF {
                            val res = canvasToLayerLocal(Offset(p.x - flNow, p.y - ftNow), wNow, hNow, trNow)
                            return PointF(res.x, res.y)
                        }

                        if (pressed.size >= 2) {
                            val c1 = pressed[0]
                            val c2 = pressed[1]
                            val lp1 = toLocalNow(c1.position)
                            val lp2 = toLocalNow(c2.position)
                            val curPair = Pair(c1.id, c2.id)
                            val nowMs = maxOf(c1.uptimeMillis, c2.uptimeMillis)

                            if (dragMode != MaskHandleDrag.TWO_FINGER_TRANSFORM || twoFingerSnapshot == null || twoFingerIds != curPair) {
                                // Start fresh two-finger session in UNDECIDED state
                                dragMode = MaskHandleDrag.TWO_FINGER_TRANSFORM
                                activeDrag = MaskHandleDrag.TWO_FINGER_TRANSFORM
                                twoFingerIds = curPair
                                lockedIntent = MaskGestureService.TwoFingerIntent.UNDECIDED
                                twoFingerSnapshot = MaskGestureService.captureTwoFingerSnapshot(
                                    mask = latestMask,
                                    p1 = lp1,
                                    p2 = lp2
                                )
                                prevP1 = lp1
                                prevP2 = lp2
                                lastMotionTimeMs = nowMs
                            } else {
                                val p1Last = prevP1
                                val p2Last = prevP2
                                val moved = p1Last == null || p2Last == null ||
                                    MaskGestureService.hasSignificantMotion(p1Last, p2Last, lp1, lp2, motionEpsilonPx)

                                if (moved) {
                                    // If user paused motion long enough while holding locked intent,
                                    // re-anchor and allow switching to a new single intent cleanly.
                                    if (lockedIntent != MaskGestureService.TwoFingerIntent.UNDECIDED &&
                                        (nowMs - lastMotionTimeMs) >= dwellUnlockMs
                                    ) {
                                        lockedIntent = MaskGestureService.TwoFingerIntent.UNDECIDED
                                        twoFingerSnapshot = MaskGestureService.captureTwoFingerSnapshot(
                                            mask = latestMask,
                                            p1 = lp1,
                                            p2 = lp2
                                        )
                                    }
                                    prevP1 = lp1
                                    prevP2 = lp2
                                    lastMotionTimeMs = nowMs
                                }

                                val snap = twoFingerSnapshot!!
                                if (lockedIntent == MaskGestureService.TwoFingerIntent.UNDECIDED) {
                                    lockedIntent = MaskGestureService.detectTwoFingerIntent(
                                        start = snap,
                                        p1 = lp1,
                                        p2 = lp2,
                                        thresholdPx = lockThresholdPx,
                                        minRotateDeg = 6f
                                    )
                                }

                                if (lockedIntent != MaskGestureService.TwoFingerIntent.UNDECIDED) {
                                    val nextMask = MaskGestureService.applyTwoFingerTransformLocked(
                                        start = snap,
                                        intent = lockedIntent,
                                        p1 = lp1,
                                        p2 = lp2,
                                        layerWidth = wNow,
                                        layerHeight = hNow
                                    )
                                    if (nextMask != latestMask) {
                                        latestOnUpdate(nextMask)
                                    }
                                }
                            }
                            pressed.forEach { it.consume() }
                        } else {
                            val c = pressed[0]
                            val curLocal = toLocalNow(c.position)

                            // Seamless handoff from 2 fingers back to 1 finger move (zero jump!)
                            if (dragMode == MaskHandleDrag.TWO_FINGER_TRANSFORM || c.id != singleId) {
                                dragMode = MaskHandleDrag.MOVE
                                activeDrag = MaskHandleDrag.MOVE
                                singleId = c.id
                                startMask = latestMask
                                startLocal = curLocal
                                twoFingerSnapshot = null
                                twoFingerIds = null
                                lockedIntent = MaskGestureService.TwoFingerIntent.UNDECIDED
                                prevP1 = null
                                prevP2 = null
                            }

                            val startCx = startMask.centerX * wNow
                            val startCy = startMask.centerY * hNow
                            val curInStartMask = MaskGestureService.toMaskLocal(
                                curLocal.x, curLocal.y, startCx, startCy, startMask.rotationDeg
                            )

                            val nextMask = when (dragMode) {
                                MaskHandleDrag.MOVE -> MaskGestureService.applySingleFingerMove(
                                    startMask = startMask,
                                    dxLocal = curLocal.x - startLocal.x,
                                    dyLocal = curLocal.y - startLocal.y,
                                    layerWidth = wNow,
                                    layerHeight = hNow
                                )

                                MaskHandleDrag.ROTATE_LINE -> {
                                    val curAngle = Math.toDegrees(
                                        atan2((curLocal.y - startCy).toDouble(), (curLocal.x - startCx).toDouble())
                                    ).toFloat()
                                    val delta = MaskGestureService.shortestAngleDeltaDeg(startAngleDeg, curAngle)
                                    startMask.copy(rotationDeg = MaskGestureService.normalizeDegrees(startMask.rotationDeg + delta))
                                }

                                MaskHandleDrag.BAND_HEIGHT -> {
                                    val newHalfH = abs(curInStartMask.y).coerceIn(hNow * 0.02f, hNow * 0.9f)
                                    startMask.copy(heightFrac = (newHalfH * 2f / hNow).coerceIn(0.04f, 1.8f))
                                }

                                MaskHandleDrag.FEATHER -> MaskGestureService.applyFeatherDelta(
                                    startMask = startMask,
                                    startLocalMaskY = startMaskLocal.y,
                                    currentLocalMaskY = curInStartMask.y,
                                    featherRangePx = featherRangePx
                                )

                                MaskHandleDrag.RESIZE_TOP -> MaskGestureService.applyResizeAxis(
                                    startMask = startMask,
                                    maskLocalX = curInStartMask.x,
                                    maskLocalY = curInStartMask.y,
                                    layerWidth = wNow,
                                    layerHeight = hNow,
                                    isTopHandle = true
                                )

                                MaskHandleDrag.RESIZE_RIGHT -> MaskGestureService.applyResizeAxis(
                                    startMask = startMask,
                                    maskLocalX = curInStartMask.x,
                                    maskLocalY = curInStartMask.y,
                                    layerWidth = wNow,
                                    layerHeight = hNow,
                                    isTopHandle = false
                                )

                                MaskHandleDrag.CORNER_RADIUS -> MaskGestureService.applyCornerRadiusDelta(
                                    startMask = startMask,
                                    startLocalMaskPos = startMaskLocal,
                                    currentLocalMaskPos = curInStartMask,
                                    layerWidth = wNow,
                                    layerHeight = hNow
                                )

                                else -> startMask
                            }

                            if (nextMask != latestMask) {
                                latestOnUpdate(nextMask)
                            }
                            c.consume()
                        }
                    }
                }
            }
    ) {
        val outerW = size.width
        val outerH = size.height
        val w = (if (frameSize.width > 0) frameSize.width.toFloat() else outerW).coerceAtLeast(1f)
        val h = (if (frameSize.height > 0) frameSize.height.toFloat() else outerH).coerceAtLeast(1f)
        val frameLeft = (outerW - w) * 0.5f
        val frameTop = (outerH - h) * 0.5f
        val safeTr = SelectionService.sanitizeTransform(layerTransform)
        val zScale = (1f + safeTr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
        val minDim = min(w, h)
        val featherBaseDist = 26.dp.toPx()
        val featherRangePx = 92.dp.toPx()
        val featherHandleDist = featherBaseDist + mask.feather.coerceIn(0f, 1f) * featherRangePx
        val featherPx = mask.feather.coerceIn(0f, 1f) * minDim * 0.28f
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)

        withTransform({
            translate(left = frameLeft + safeTr.positionX, top = frameTop + safeTr.positionY)
            rotate(degrees = safeTr.rotationDeg, pivot = Offset(w * 0.5f, h * 0.5f))
            scale(
                scaleX = safeTr.scaleX * zScale * (if (safeTr.flipX) -1f else 1f),
                scaleY = safeTr.scaleY * zScale * (if (safeTr.flipY) -1f else 1f),
                pivot = Offset(w * 0.5f, h * 0.5f)
            )
            translate(left = mask.centerX * w, top = mask.centerY * h)
            rotate(degrees = mask.rotationDeg, pivot = Offset.Zero)
        }) {
            val diag = hypot(w, h)
            when (mask.shape) {
                LayerMaskShape.SPLIT -> {
                    // Subtle inner/outer feather zone guides while adjusting feather
                    if (activeDrag == MaskHandleDrag.FEATHER && featherPx > 2f) {
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.45f),
                            start = Offset(-diag, -featherPx),
                            end = Offset(diag, -featherPx),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.45f),
                            start = Offset(-diag, featherPx),
                            end = Offset(diag, featherPx),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, 0f),
                        end = Offset(diag, 0f),
                        strokeWidth = 2.dp.toPx()
                    )
                    drawCenterAnchor()
                    drawFeatherHandle(
                        center = Offset(0f, featherHandleDist),
                        isActive = activeDrag == MaskHandleDrag.FEATHER
                    )
                }

                LayerMaskShape.MIRROR -> {
                    val halfBand = (mask.heightFrac.coerceIn(0.04f, 1.8f) * h * 0.5f)
                    if (activeDrag == MaskHandleDrag.FEATHER && featherPx > 2f) {
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.45f),
                            start = Offset(-diag, -halfBand - featherPx),
                            end = Offset(diag, -halfBand - featherPx),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.45f),
                            start = Offset(-diag, halfBand + featherPx),
                            end = Offset(diag, halfBand + featherPx),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = dashEffect
                        )
                    }
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, -halfBand),
                        end = Offset(diag, -halfBand),
                        strokeWidth = 2.dp.toPx()
                    )
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, halfBand),
                        end = Offset(diag, halfBand),
                        strokeWidth = 2.dp.toPx()
                    )
                    drawCenterAnchor()
                    drawFeatherHandle(
                        center = Offset(0f, halfBand + featherHandleDist),
                        isActive = activeDrag == MaskHandleDrag.FEATHER
                    )
                }

                LayerMaskShape.ROUND_SQUARE,
                LayerMaskShape.CIRCLE,
                LayerMaskShape.OVAL -> {
                    val shapePath = LayerMaskRenderer.buildShapePath(w, h, mask).asComposePath()
                    drawPath(
                        path = shapePath,
                        color = MaskGuideGreen,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    val halfW = if (mask.shape == LayerMaskShape.CIRCLE) {
                        minDim * mask.widthFrac * 0.5f
                    } else {
                        w * mask.widthFrac * 0.5f
                    }
                    val halfH = if (mask.shape == LayerMaskShape.CIRCLE) {
                        minDim * mask.widthFrac * 0.5f
                    } else {
                        h * mask.heightFrac * 0.5f
                    }

                    // Show soft outer feather guide while dragging Feather handle
                    if (activeDrag == MaskHandleDrag.FEATHER && featherPx > 2f) {
                        val expandedMask = mask.copy(
                            widthFrac = mask.widthFrac + (featherPx * 2f / w),
                            heightFrac = mask.heightFrac + (featherPx * 2f / h)
                        )
                        drawPath(
                            path = LayerMaskRenderer.buildShapePath(w, h, expandedMask).asComposePath(),
                            color = MaskGuideGreen.copy(alpha = 0.45f),
                            style = Stroke(width = 1.3.dp.toPx(), pathEffect = dashEffect)
                        )
                    }

                    drawCenterAnchor()
                    drawArrowHandle(
                        center = Offset(0f, -halfH - 12.dp.toPx()),
                        isRight = false,
                        isActive = activeDrag == MaskHandleDrag.RESIZE_TOP
                    )
                    drawArrowHandle(
                        center = Offset(halfW + 12.dp.toPx(), 0f),
                        isRight = true,
                        isActive = activeDrag == MaskHandleDrag.RESIZE_RIGHT
                    )
                    if (mask.shape == LayerMaskShape.ROUND_SQUARE) {
                        drawCornerRadiusHandle(
                            center = Offset(-halfW, halfH),
                            cornerRadiusFrac = mask.cornerRadiusFrac,
                            isActive = activeDrag == MaskHandleDrag.CORNER_RADIUS
                        )
                    }
                    drawFeatherHandle(
                        center = Offset(0f, halfH + featherHandleDist),
                        isActive = activeDrag == MaskHandleDrag.FEATHER
                    )
                }

                LayerMaskShape.NONE -> Unit
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCenterAnchor() {
    drawCircle(
        color = Color.Black.copy(alpha = 0.45f),
        radius = 7.dp.toPx(),
        center = Offset.Zero
    )
    drawCircle(
        color = MaskGuideGreen,
        radius = 6.dp.toPx(),
        center = Offset.Zero,
        style = Stroke(width = 2.dp.toPx())
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFeatherHandle(
    center: Offset,
    isActive: Boolean
) {
    val r = if (isActive) 13.dp.toPx() else 11.dp.toPx()
    drawCircle(color = Color.Black.copy(alpha = 0.25f), radius = r + 1.5.dp.toPx(), center = center)
    drawCircle(color = Color.White, radius = r, center = center)
    val sq = 4.2.dp.toPx()
    drawRect(
        color = Color(0xFF1F242D),
        topLeft = Offset(center.x - sq, center.y - sq),
        size = androidx.compose.ui.geometry.Size(sq * 2f, sq * 2f)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrowHandle(
    center: Offset,
    isRight: Boolean,
    isActive: Boolean
) {
    val r = if (isActive) 12.5.dp.toPx() else 10.5.dp.toPx()
    drawCircle(color = Color.Black.copy(alpha = 0.25f), radius = r + 1.5.dp.toPx(), center = center)
    drawCircle(color = Color.White, radius = r, center = center)
    val s = 4.dp.toPx()
    val p = Path().apply {
        if (isRight) {
            moveTo(center.x - s * 0.45f, center.y - s)
            lineTo(center.x + s * 0.55f, center.y)
            lineTo(center.x - s * 0.45f, center.y + s)
        } else {
            moveTo(center.x - s, center.y + s * 0.45f)
            lineTo(center.x, center.y - s * 0.55f)
            lineTo(center.x + s, center.y + s * 0.45f)
        }
    }
    drawPath(
        path = p,
        color = Color(0xFF1F242D),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCornerRadiusHandle(
    center: Offset,
    cornerRadiusFrac: Float,
    isActive: Boolean
) {
    val r = if (isActive) 12.5.dp.toPx() else 10.5.dp.toPx()
    drawCircle(color = Color.Black.copy(alpha = 0.25f), radius = r + 1.5.dp.toPx(), center = center)
    drawCircle(color = Color.White, radius = r, center = center)
    val arcR = 4.5.dp.toPx()
    drawArc(
        color = Color(0xFF1F242D),
        startAngle = 90f,
        sweepAngle = 90f + cornerRadiusFrac.coerceIn(0f, 1f) * 180f,
        useCenter = false,
        topLeft = Offset(center.x - arcR, center.y - arcR),
        size = androidx.compose.ui.geometry.Size(arcR * 2f, arcR * 2f),
        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
    )
    drawCircle(
        color = Color(0xFF1F242D),
        radius = 1.8.dp.toPx(),
        center = center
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
