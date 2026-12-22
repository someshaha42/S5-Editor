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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.TransformState
import com.example.core.service.SelectionService
import kotlin.math.PI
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
    BAND_HEIGHT
}

/**
 * Interactive on-canvas mask outline and draggable control handles matching the reference video:
 *  - Cyan-green mask guide outline/lines + hollow green center dot
 *  - SPLIT: Drag center to move, drag line to rotate angle, drag white feather handle perpendicular
 *  - MIRROR: Two parallel green lines — drag center to move, drag lines to resize/rotate band, white feather handle
 *  - ROUND_SQUARE: Top (^) height handle, Right (>) width handle, bottom-left corner-radius dial, bottom white feather handle
 *  - CIRCLE: Top (^) and Right (>) radius handles, bottom white feather handle
 *  - OVAL: Independent Top (^) vertical & Right (>) horizontal radius handles, bottom white feather handle
 */
@Composable
fun MaskCanvasOverlay(
    mask: LayerMaskData,
    layerTransform: TransformState,
    onUpdateMask: (LayerMaskData) -> Unit,
    modifier: Modifier = Modifier
) {
    if (mask.shape == LayerMaskShape.NONE) return

    val latestMask by rememberUpdatedState(mask)
    val latestTransform by rememberUpdatedState(layerTransform)
    val latestOnUpdate by rememberUpdatedState(onUpdateMask)
    var activeDrag by remember { mutableStateOf(MaskHandleDrag.NONE) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("mask_canvas_overlay")
            .pointerInput(mask.shape) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val curMask = latestMask
                    val safeTr = SelectionService.sanitizeTransform(latestTransform)

                    val downLocal = canvasToLayerLocal(down.position, w, h, safeTr)
                    val cx = curMask.centerX * w
                    val cy = curMask.centerY * h
                    val rotRad = Math.toRadians(curMask.rotationDeg.toDouble())
                    val cosR = cos(rotRad).toFloat()
                    val sinR = sin(rotRad).toFloat()

                    val minDim = min(w, h)
                    val featherBaseDist = 26.dp.toPx()
                    val featherRangePx = 92.dp.toPx()
                    val featherHandleDist = featherBaseDist + curMask.feather.coerceIn(0f, 1f) * featherRangePx

                    val handleHitRadius = 26.dp.toPx()

                    // Helper to convert mask-local offset (mx, my) relative to mask center -> layer-local
                    fun maskToLocal(mx: Float, my: Float): Offset = Offset(
                        cx + mx * cosR - my * sinR,
                        cy + mx * sinR + my * cosR
                    )

                    // Helper to convert layer-local point -> mask-local offset relative to mask center
                    fun localToMask(p: Offset): Offset {
                        val dx = p.x - cx
                        val dy = p.y - cy
                        return Offset(
                            dx * cosR + dy * sinR,
                            -dx * sinR + dy * cosR
                        )
                    }

                    val shapeHalfW = when (curMask.shape) {
                        LayerMaskShape.CIRCLE -> minDim * curMask.widthFrac * 0.5f
                        else -> w * curMask.widthFrac * 0.5f
                    }
                    val shapeHalfH = when (curMask.shape) {
                        LayerMaskShape.CIRCLE -> minDim * curMask.widthFrac * 0.5f
                        else -> h * curMask.heightFrac * 0.5f
                    }

                    val dragMode = when (curMask.shape) {
                        LayerMaskShape.SPLIT -> {
                            val featherPos = maskToLocal(0f, featherHandleDist)
                            val centerPos = Offset(cx, cy)
                            val downInMask = localToMask(downLocal)
                            when {
                                hypot(downLocal.x - featherPos.x, downLocal.y - featherPos.y) <= handleHitRadius ->
                                    MaskHandleDrag.FEATHER
                                hypot(downLocal.x - centerPos.x, downLocal.y - centerPos.y) <= 28.dp.toPx() ->
                                    MaskHandleDrag.MOVE
                                kotlin.math.abs(downInMask.y) <= 24.dp.toPx() ->
                                    MaskHandleDrag.ROTATE_LINE
                                else -> MaskHandleDrag.MOVE
                            }
                        }

                        LayerMaskShape.MIRROR -> {
                            val halfBand = shapeHalfH
                            val featherPos = maskToLocal(0f, halfBand + featherHandleDist)
                            val centerPos = Offset(cx, cy)
                            val downInMask = localToMask(downLocal)
                            when {
                                hypot(downLocal.x - featherPos.x, downLocal.y - featherPos.y) <= handleHitRadius ->
                                    MaskHandleDrag.FEATHER
                                hypot(downLocal.x - centerPos.x, downLocal.y - centerPos.y) <= 28.dp.toPx() ->
                                    MaskHandleDrag.MOVE
                                kotlin.math.abs(kotlin.math.abs(downInMask.y) - halfBand) <= 26.dp.toPx() ->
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
                            val centerPos = Offset(cx, cy)

                            when {
                                cornerPos != null && hypot(downLocal.x - cornerPos.x, downLocal.y - cornerPos.y) <= handleHitRadius + 4.dp.toPx() ->
                                    MaskHandleDrag.CORNER_RADIUS
                                hypot(downLocal.x - featherPos.x, downLocal.y - featherPos.y) <= handleHitRadius ->
                                    MaskHandleDrag.FEATHER
                                hypot(downLocal.x - topHandle.x, downLocal.y - topHandle.y) <= handleHitRadius ->
                                    MaskHandleDrag.RESIZE_TOP
                                hypot(downLocal.x - rightHandle.x, downLocal.y - rightHandle.y) <= handleHitRadius ->
                                    MaskHandleDrag.RESIZE_RIGHT
                                hypot(downLocal.x - centerPos.x, downLocal.y - centerPos.y) <= 28.dp.toPx() ->
                                    MaskHandleDrag.MOVE
                                else -> MaskHandleDrag.MOVE
                            }
                        }

                        LayerMaskShape.NONE -> MaskHandleDrag.NONE
                    }

                    activeDrag = dragMode
                    val startLocal = downLocal
                    val startMask = curMask
                    val startAngleDeg = Math.toDegrees(
                        atan2((downLocal.y - cy).toDouble(), (downLocal.x - cx).toDouble())
                    ).toFloat()
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            activeDrag = MaskHandleDrag.NONE
                            break
                        }
                        val posLocal = canvasToLayerLocal(change.position, w, h, SelectionService.sanitizeTransform(latestTransform))
                        val dxLocal = posLocal.x - startLocal.x
                        val dyLocal = posLocal.y - startLocal.y

                        val startCx = startMask.centerX * w
                        val startCy = startMask.centerY * h
                        val sRotRad = Math.toRadians(startMask.rotationDeg.toDouble())
                        val sCos = cos(sRotRad).toFloat()
                        val sSin = sin(sRotRad).toFloat()
                        fun toStartMaskSpace(p: Offset): Offset {
                            val ddx = p.x - startCx
                            val ddy = p.y - startCy
                            return Offset(ddx * sCos + ddy * sSin, -ddx * sSin + ddy * sCos)
                        }

                        val nextMask = when (dragMode) {
                            MaskHandleDrag.MOVE -> startMask.copy(
                                centerX = (startMask.centerX + dxLocal / w).coerceIn(-0.4f, 1.4f),
                                centerY = (startMask.centerY + dyLocal / h).coerceIn(-0.4f, 1.4f)
                            )

                            MaskHandleDrag.ROTATE_LINE -> {
                                val curAngleDeg = Math.toDegrees(
                                    atan2((posLocal.y - startCy).toDouble(), (posLocal.x - startCx).toDouble())
                                ).toFloat()
                                val deltaAngle = curAngleDeg - startAngleDeg
                                startMask.copy(rotationDeg = normalizeDeg(startMask.rotationDeg + deltaAngle))
                            }

                            MaskHandleDrag.BAND_HEIGHT -> {
                                val mPos = toStartMaskSpace(posLocal)
                                val newHalfH = kotlin.math.abs(mPos.y).coerceIn(h * 0.03f, h * 0.9f)
                                val curAngleDeg = Math.toDegrees(
                                    atan2((posLocal.y - startCy).toDouble(), (posLocal.x - startCx).toDouble())
                                ).toFloat()
                                // Allow gentle angle rotation only if finger swings notably laterally
                                val deltaAngle = curAngleDeg - startAngleDeg
                                val nextRot = if (kotlin.math.abs(deltaAngle) > 12f) {
                                    normalizeDeg(startMask.rotationDeg + (deltaAngle * 0.35f))
                                } else startMask.rotationDeg
                                startMask.copy(
                                    heightFrac = (newHalfH * 2f / h).coerceIn(0.06f, 1.8f),
                                    rotationDeg = nextRot
                                )
                            }

                            MaskHandleDrag.FEATHER -> {
                                val mPos = toStartMaskSpace(posLocal)
                                val baseRef = when (startMask.shape) {
                                    LayerMaskShape.SPLIT -> 0f
                                    LayerMaskShape.MIRROR -> h * startMask.heightFrac * 0.5f
                                    LayerMaskShape.CIRCLE -> minDim * startMask.widthFrac * 0.5f
                                    else -> h * startMask.heightFrac * 0.5f
                                }
                                val distPastEdge = (mPos.y - baseRef - featherBaseDist)
                                val nextFeather = (distPastEdge / featherRangePx).coerceIn(0f, 1f)
                                startMask.copy(feather = nextFeather)
                            }

                            MaskHandleDrag.RESIZE_TOP -> {
                                val mPos = toStartMaskSpace(posLocal)
                                val newHalfH = kotlin.math.abs(mPos.y).coerceAtLeast(16f)
                                if (startMask.shape == LayerMaskShape.CIRCLE) {
                                    val diam = (newHalfH * 2f / minDim).coerceIn(0.08f, 2.2f)
                                    startMask.copy(widthFrac = diam, heightFrac = diam)
                                } else {
                                    startMask.copy(heightFrac = (newHalfH * 2f / h).coerceIn(0.08f, 2.0f))
                                }
                            }

                            MaskHandleDrag.RESIZE_RIGHT -> {
                                val mPos = toStartMaskSpace(posLocal)
                                val newHalfW = kotlin.math.abs(mPos.x).coerceAtLeast(16f)
                                if (startMask.shape == LayerMaskShape.CIRCLE) {
                                    val diam = (newHalfW * 2f / minDim).coerceIn(0.08f, 2.2f)
                                    startMask.copy(widthFrac = diam, heightFrac = diam)
                                } else {
                                    startMask.copy(widthFrac = (newHalfW * 2f / w).coerceIn(0.08f, 2.0f))
                                }
                            }

                            MaskHandleDrag.CORNER_RADIUS -> {
                                val mPos = toStartMaskSpace(posLocal)
                                val rx = w * startMask.widthFrac * 0.5f
                                val ry = h * startMask.heightFrac * 0.5f
                                val maxR = min(rx, ry).coerceAtLeast(1f)
                                val inset = ((mPos.x + rx) + (ry - mPos.y)) * 0.5f
                                val nextCorner = (inset / maxR).coerceIn(0f, 1f)
                                startMask.copy(cornerRadiusFrac = nextCorner)
                            }

                            MaskHandleDrag.NONE -> startMask
                        }

                        if (nextMask != latestMask) {
                            latestOnUpdate(nextMask)
                        }
                        change.consume()
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        val safeTr = SelectionService.sanitizeTransform(layerTransform)
        val zScale = (1f + safeTr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
        val minDim = min(w, h)
        val featherBaseDist = 26.dp.toPx()
        val featherRangePx = 92.dp.toPx()
        val featherHandleDist = featherBaseDist + mask.feather.coerceIn(0f, 1f) * featherRangePx

        withTransform({
            translate(left = safeTr.positionX, top = safeTr.positionY)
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
                    // Long cyan/green split line
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, 0f),
                        end = Offset(diag, 0f),
                        strokeWidth = 2.dp.toPx()
                    )
                    // Center hollow green ring
                    drawCenterAnchor()
                    // Feather handle below line
                    drawFeatherHandle(
                        center = Offset(0f, featherHandleDist),
                        isActive = activeDrag == MaskHandleDrag.FEATHER
                    )
                }

                LayerMaskShape.MIRROR -> {
                    val halfBand = (mask.heightFrac.coerceIn(0.04f, 1.8f) * h * 0.5f)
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

                    // Center hollow green ring
                    drawCenterAnchor()

                    // Top (^) vertical resize handle
                    drawArrowHandle(
                        center = Offset(0f, -halfH - 12.dp.toPx()),
                        isRight = false,
                        isActive = activeDrag == MaskHandleDrag.RESIZE_TOP
                    )
                    // Right (>) horizontal resize handle
                    drawArrowHandle(
                        center = Offset(halfW + 12.dp.toPx(), 0f),
                        isRight = true,
                        isActive = activeDrag == MaskHandleDrag.RESIZE_RIGHT
                    )
                    // Bottom-left corner radius dial handle (ROUND_SQUARE only, matching video)
                    if (mask.shape == LayerMaskShape.ROUND_SQUARE) {
                        drawCornerRadiusHandle(
                            center = Offset(-halfW, halfH),
                            cornerRadiusFrac = mask.cornerRadiusFrac,
                            isActive = activeDrag == MaskHandleDrag.CORNER_RADIUS
                        )
                    }
                    // Bottom white feather handle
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
    // Corner-arc / dial icon matching video 00:47-00:56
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
    val sx = (tr.scaleX * zScale * (if (tr.flipX) -1f else 1f)).takeIf { kotlin.math.abs(it) > 1e-4f } ?: 1f
    val sy = (tr.scaleY * zScale * (if (tr.flipY) -1f else 1f)).takeIf { kotlin.math.abs(it) > 1e-4f } ?: 1f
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

private fun normalizeDeg(deg: Float): Float {
    var d = deg % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}
