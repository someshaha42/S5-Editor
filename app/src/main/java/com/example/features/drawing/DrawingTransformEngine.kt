package com.example.features.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingStroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal enum class TransformHandle {
    NONE,
    BODY,
    TOP_LEFT,
    TOP,
    TOP_RIGHT,
    RIGHT,
    BOTTOM_RIGHT,
    BOTTOM,
    BOTTOM_LEFT,
    LEFT,
    ROTATE,
    ZOOM,
    DELETE,
    CONFIRM,
    ARROW_START,
    ARROW_END
}

internal data class StrokeBoundsPx(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val cx: Float,
    val cy: Float,
    val rotationDeg: Float,
    val isArrow: Boolean,
    val arrowStart: Offset,
    val arrowEnd: Offset
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

/**
 * Post-draw transform engine for all 7 Shapes and all freehand Drawing strokes:
 * - Straight Arrows (LINE_ARROW / DOUBLE_ARROW): 2 endpoint drag handles (aim/stretch/flip) +
 *   Move + Rotate + Zoom + Delete + Confirm.
 * - All 5 box Shapes & all freehand strokes: 8-handle transform box (widen/narrow/heighten/shorten/scale) +
 *   Move + Rotate + Zoom + Delete + Confirm.
 */
internal object DrawingTransformEngine {

    private val AccentCoral = Color(0xFFEF6C44)
    private val ActionDarkBg = Color(0xE622262E)

    fun isArrowShape(type: DrawingBrushType): Boolean {
        return type == DrawingBrushType.LINE_ARROW || type == DrawingBrushType.DOUBLE_ARROW
    }

    fun computeBounds(stroke: DrawingStroke, width: Float, height: Float, density: Float): StrokeBoundsPx {
        val isArrow = isArrowShape(stroke.brushType) && stroke.points.size >= 2
        val p0 = stroke.points.firstOrNull() ?: DrawingPoint(0.5f, 0.5f)
        val p1 = stroke.points.lastOrNull() ?: p0
        val arrowStart = Offset(p0.x * width, p0.y * height)
        val arrowEnd = Offset(p1.x * width, p1.y * height)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (pt in stroke.points) {
            val px = pt.x * width
            val py = pt.y * height
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            if (py < minY) minY = py
            if (py > maxY) maxY = py
        }
        if (!minX.isFinite()) {
            minX = width * 0.4f; maxX = width * 0.6f
            minY = height * 0.4f; maxY = height * 0.6f
        }

        // Pad freehand strokes so the selection frame cleanly surrounds stroke thickness
        val pad = if (stroke.brushType.isDragShape) {
            if (isArrow) 12f * density else (stroke.sizePx * 0.14f * density).coerceAtLeast(4f * density)
        } else {
            (stroke.sizePx * 0.28f * density).coerceAtLeast(10f * density)
        }
        val minBox = 24f * density
        val rawCx = (minX + maxX) * 0.5f
        val rawCy = (minY + maxY) * 0.5f
        val halfW = max((maxX - minX) * 0.5f + pad, minBox * 0.5f)
        val halfH = max((maxY - minY) * 0.5f + pad, minBox * 0.5f)

        return StrokeBoundsPx(
            left = rawCx - halfW,
            top = rawCy - halfH,
            right = rawCx + halfW,
            bottom = rawCy + halfH,
            cx = rawCx,
            cy = rawCy,
            rotationDeg = if (isArrow) 0f else stroke.rotationDeg,
            isArrow = isArrow,
            arrowStart = arrowStart,
            arrowEnd = arrowEnd
        )
    }

    private fun actionButtonPositions(bounds: StrokeBoundsPx, width: Float, height: Float, density: Float): Map<TransformHandle, Offset> {
        val out = 22f * density
        val edgePad = 14f * density
        val rad = Math.toRadians(bounds.rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        fun world(lx: Float, ly: Float) = Offset(
            x = (bounds.cx + lx * cosR - ly * sinR).coerceIn(edgePad, (width - edgePad).coerceAtLeast(edgePad)),
            y = (bounds.cy + lx * sinR + ly * cosR).coerceIn(edgePad, (height - edgePad).coerceAtLeast(edgePad))
        )
        val hw = bounds.width * 0.5f
        val hh = bounds.height * 0.5f
        return mapOf(
            TransformHandle.DELETE to world(-hw - out, -hh - out),
            TransformHandle.ROTATE to world(hw + out, -hh - out),
            TransformHandle.CONFIRM to world(-hw - out, hh + out),
            TransformHandle.ZOOM to world(hw + out, hh + out)
        )
    }

    fun hitTestTransformHandle(
        posPx: Offset,
        stroke: DrawingStroke,
        width: Float,
        height: Float,
        density: Float
    ): TransformHandle {
        val bounds = computeBounds(stroke, width, height, density)
        val handleHit = 22f * density

        // 1. Check the 4 outer corner action buttons first (Delete, Rotate, Confirm, Zoom)
        val buttons = actionButtonPositions(bounds, width, height, density)
        for ((handle, pt) in buttons) {
            if (hypot(posPx.x - pt.x, posPx.y - pt.y) <= handleHit) {
                return handle
            }
        }

        // 2. Arrow-specific 2 endpoint drag handles + line body
        if (bounds.isArrow) {
            if (hypot(posPx.x - bounds.arrowEnd.x, posPx.y - bounds.arrowEnd.y) <= handleHit) {
                return TransformHandle.ARROW_END
            }
            if (hypot(posPx.x - bounds.arrowStart.x, posPx.y - bounds.arrowStart.y) <= handleHit) {
                return TransformHandle.ARROW_START
            }
            val dist = pointToSegPx(posPx, bounds.arrowStart, bounds.arrowEnd)
            if (dist <= 22f * density) return TransformHandle.BODY
            return TransformHandle.NONE
        }

        // 3. Transform touch point into the stroke's local unrotated bounding frame
        val local = canvasToLocal(posPx, bounds.cx, bounds.cy, bounds.rotationDeg)
        val hw = bounds.width * 0.5f
        val hh = bounds.height * 0.5f

        val handleCoords = listOf(
            TransformHandle.TOP_LEFT to Offset(-hw, -hh),
            TransformHandle.TOP_RIGHT to Offset(hw, -hh),
            TransformHandle.BOTTOM_RIGHT to Offset(hw, hh),
            TransformHandle.BOTTOM_LEFT to Offset(-hw, hh),
            TransformHandle.TOP to Offset(0f, -hh),
            TransformHandle.BOTTOM to Offset(0f, hh),
            TransformHandle.LEFT to Offset(-hw, 0f),
            TransformHandle.RIGHT to Offset(hw, 0f)
        )
        for ((handle, pt) in handleCoords) {
            if (hypot(local.x - pt.x, local.y - pt.y) <= 20f * density) {
                return handle
            }
        }

        // 4. Inside bounding box -> move entire shape/stroke
        val bodyPad = 8f * density
        if (abs(local.x) <= hw + bodyPad && abs(local.y) <= hh + bodyPad) {
            return TransformHandle.BODY
        }
        return TransformHandle.NONE
    }

    fun hitTestAnyStroke(
        posPx: Offset,
        strokes: List<DrawingStroke>,
        width: Float,
        height: Float,
        density: Float
    ): DrawingStroke? {
        val normX = (posPx.x / width.coerceAtLeast(1f))
        val normY = (posPx.y / height.coerceAtLeast(1f))
        val hitNorm = (18f * density) / min(width, height).coerceAtLeast(1f)
        for (i in strokes.indices.reversed()) {
            val stroke = strokes[i]
            if (!stroke.isEraser && !stroke.isMaskCut &&
                DrawingCanvasEngine.doesPointHitStroke(normX, normY, stroke, hitNorm)
            ) {
                return stroke
            }
        }
        return null
    }

    fun applyHandleDrag(
        handle: TransformHandle,
        startStroke: DrawingStroke,
        startPosPx: Offset,
        currentPosPx: Offset,
        width: Float,
        height: Float,
        density: Float
    ): DrawingStroke {
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        val startBounds = computeBounds(startStroke, w, h, density)

        if (handle == TransformHandle.BODY) {
            val dxN = (currentPosPx.x - startPosPx.x) / w
            val dyN = (currentPosPx.y - startPosPx.y) / h
            return startStroke.copy(
                points = startStroke.points.map { it.copy(x = it.x + dxN, y = it.y + dyN) }
            )
        }

        // Straight arrow endpoint dragging / rotation / uniform scaling
        if (startBounds.isArrow) {
            val a = startBounds.arrowStart
            val b = startBounds.arrowEnd
            return when (handle) {
                TransformHandle.ARROW_START -> {
                    val p0 = startStroke.points.first().copy(x = currentPosPx.x / w, y = currentPosPx.y / h)
                    startStroke.copy(points = listOf(p0, startStroke.points.last()))
                }
                TransformHandle.ARROW_END -> {
                    val p1 = startStroke.points.last().copy(x = currentPosPx.x / w, y = currentPosPx.y / h)
                    startStroke.copy(points = listOf(startStroke.points.first(), p1))
                }
                TransformHandle.ROTATE -> {
                    val startAng = atan2(startPosPx.y - startBounds.cy, startPosPx.x - startBounds.cx)
                    val curAng = atan2(currentPosPx.y - startBounds.cy, currentPosPx.x - startBounds.cx)
                    val dAng = curAng - startAng
                    val cosD = cos(dAng)
                    val sinD = sin(dAng)
                    fun rotPt(pt: Offset): DrawingPoint {
                        val dx = pt.x - startBounds.cx
                        val dy = pt.y - startBounds.cy
                        return DrawingPoint(
                            x = (startBounds.cx + dx * cosD - dy * sinD) / w,
                            y = (startBounds.cy + dx * sinD + dy * cosD) / h
                        )
                    }
                    startStroke.copy(points = listOf(rotPt(a), rotPt(b)))
                }
                TransformHandle.ZOOM -> {
                    val startDist = hypot(startPosPx.x - startBounds.cx, startPosPx.y - startBounds.cy).coerceAtLeast(10f)
                    val curDist = hypot(currentPosPx.x - startBounds.cx, currentPosPx.y - startBounds.cy).coerceAtLeast(10f)
                    val rawScale = curDist / startDist
                    val scale = if (rawScale.isFinite() && rawScale > 0f) rawScale else 1f
                    fun scalePt(pt: Offset) = DrawingPoint(
                        x = (startBounds.cx + (pt.x - startBounds.cx) * scale) / w,
                        y = (startBounds.cy + (pt.y - startBounds.cy) * scale) / h
                    )
                    startStroke.copy(points = listOf(scalePt(a), scalePt(b)))
                }
                else -> startStroke
            }
        }

        // Rotate handle for box shapes & freehand strokes
        if (handle == TransformHandle.ROTATE) {
            val startAng = Math.toDegrees(atan2((startPosPx.y - startBounds.cy).toDouble(), (startPosPx.x - startBounds.cx).toDouble())).toFloat()
            val curAng = Math.toDegrees(atan2((currentPosPx.y - startBounds.cy).toDouble(), (currentPosPx.x - startBounds.cx).toDouble())).toFloat()
            return startStroke.copy(rotationDeg = startStroke.rotationDeg + (curAng - startAng))
        }

        // Uniform Zoom / Scale handle around center
        if (handle == TransformHandle.ZOOM) {
            val startDist = hypot(startPosPx.x - startBounds.cx, startPosPx.y - startBounds.cy).coerceAtLeast(10f)
            val curDist = hypot(currentPosPx.x - startBounds.cx, currentPosPx.y - startBounds.cy).coerceAtLeast(10f)
            val rawScale = curDist / startDist
            val scale = if (rawScale.isFinite() && rawScale > 0f) rawScale else 1f
            return scaleStrokeLocal(startStroke, startBounds, scaleX = scale, scaleY = scale, w = w, h = h, shiftX = 0f, shiftY = 0f)
        }

        // 8-handle local resizing (widen, narrow, heighten, shorten, corner scale)
        val localStart = canvasToLocal(startPosPx, startBounds.cx, startBounds.cy, startBounds.rotationDeg)
        val localCur = canvasToLocal(currentPosPx, startBounds.cx, startBounds.cy, startBounds.rotationDeg)
        val dx = localCur.x - localStart.x
        val dy = localCur.y - localStart.y

        var rawLeft = -startBounds.width * 0.5f
        var rawRight = startBounds.width * 0.5f
        var rawTop = -startBounds.height * 0.5f
        var rawBottom = startBounds.height * 0.5f

        when (handle) {
            TransformHandle.LEFT -> rawLeft += dx
            TransformHandle.RIGHT -> rawRight += dx
            TransformHandle.TOP -> rawTop += dy
            TransformHandle.BOTTOM -> rawBottom += dy
            TransformHandle.TOP_LEFT -> { rawLeft += dx; rawTop += dy }
            TransformHandle.TOP_RIGHT -> { rawRight += dx; rawTop += dy }
            TransformHandle.BOTTOM_RIGHT -> { rawRight += dx; rawBottom += dy }
            TransformHandle.BOTTOM_LEFT -> { rawLeft += dx; rawBottom += dy }
            else -> return startStroke
        }

        val minSizePx = 18f * density
        var newW = rawRight - rawLeft
        var newH = rawBottom - rawTop
        if (newW < minSizePx) {
            if (handle == TransformHandle.LEFT || handle == TransformHandle.TOP_LEFT || handle == TransformHandle.BOTTOM_LEFT) {
                rawLeft = rawRight - minSizePx
            } else {
                rawRight = rawLeft + minSizePx
            }
            newW = minSizePx
        }
        if (newH < minSizePx) {
            if (handle == TransformHandle.TOP || handle == TransformHandle.TOP_LEFT || handle == TransformHandle.TOP_RIGHT) {
                rawTop = rawBottom - minSizePx
            } else {
                rawBottom = rawTop + minSizePx
            }
            newH = minSizePx
        }

        val sx = (newW / startBounds.width).coerceIn(0.1f, 6f)
        val sy = (newH / startBounds.height).coerceIn(0.1f, 6f)
        val localShiftX = (rawLeft + rawRight) * 0.5f
        val localShiftY = (rawTop + rawBottom) * 0.5f

        val rad = Math.toRadians(startBounds.rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val worldShiftX = localShiftX * cosR - localShiftY * sinR
        val worldShiftY = localShiftX * sinR + localShiftY * cosR

        return scaleStrokeLocal(startStroke, startBounds, sx, sy, w, h, worldShiftX, worldShiftY)
    }

    private fun scaleStrokeLocal(
        stroke: DrawingStroke,
        bounds: StrokeBoundsPx,
        scaleX: Float,
        scaleY: Float,
        w: Float,
        h: Float,
        shiftX: Float,
        shiftY: Float
    ): DrawingStroke {
        val newCx = bounds.cx + shiftX
        val newCy = bounds.cy + shiftY
        val updatedPts = stroke.points.map { pt ->
            val px = pt.x * w
            val py = pt.y * h
            val nx = newCx + (px - bounds.cx) * scaleX
            val ny = newCy + (py - bounds.cy) * scaleY
            pt.copy(x = nx / w, y = ny / h)
        }
        return stroke.copy(points = updatedPts)
    }

    fun DrawScope.drawTransformOverlay(stroke: DrawingStroke) {
        val bounds = computeBounds(stroke, size.width, size.height, density)
        val hw = bounds.width * 0.5f
        val hh = bounds.height * 0.5f

        if (bounds.isArrow) {
            // Dashed-feel light halo line connecting arrow start & end handles
            drawLine(
                color = Color.White.copy(alpha = 0.5f),
                start = bounds.arrowStart,
                end = bounds.arrowEnd,
                strokeWidth = 1.dp.toPx()
            )
            // Crisp white endpoint handles (exact match to video 0:21–0:39)
            drawResizeKnob(bounds.arrowStart, radiusDp = 6f)
            drawResizeKnob(bounds.arrowEnd, radiusDp = 6f)
        } else {
            rotate(degrees = bounds.rotationDeg, pivot = Offset(bounds.cx, bounds.cy)) {
                drawRect(
                    color = Color.Black.copy(alpha = 0.4f),
                    topLeft = Offset(bounds.cx - hw, bounds.cy - hh),
                    size = Size(bounds.width, bounds.height),
                    style = Stroke(width = 2.6.dp.toPx())
                )
                drawRect(
                    color = Color.White,
                    topLeft = Offset(bounds.cx - hw, bounds.cy - hh),
                    size = Size(bounds.width, bounds.height),
                    style = Stroke(width = 1.3.dp.toPx())
                )
                val knobs = listOf(
                    Offset(bounds.cx - hw, bounds.cy - hh),
                    Offset(bounds.cx + hw, bounds.cy - hh),
                    Offset(bounds.cx + hw, bounds.cy + hh),
                    Offset(bounds.cx - hw, bounds.cy + hh),
                    Offset(bounds.cx, bounds.cy - hh),
                    Offset(bounds.cx, bounds.cy + hh),
                    Offset(bounds.cx - hw, bounds.cy),
                    Offset(bounds.cx + hw, bounds.cy)
                )
                knobs.forEach { drawResizeKnob(it, radiusDp = 4.8f) }
            }
        }

        // Draw the 4 corner action circles: Delete (TL), Rotate (TR), Confirm (BL), Zoom (BR)
        val buttons = actionButtonPositions(bounds, size.width, size.height, density)
        buttons[TransformHandle.DELETE]?.let { drawActionCircle(it, ActionDarkBg, Color.White, TransformHandle.DELETE) }
        buttons[TransformHandle.ROTATE]?.let { drawActionCircle(it, ActionDarkBg, Color.White, TransformHandle.ROTATE) }
        buttons[TransformHandle.CONFIRM]?.let { drawActionCircle(it, AccentCoral, Color.White, TransformHandle.CONFIRM) }
        buttons[TransformHandle.ZOOM]?.let { drawActionCircle(it, ActionDarkBg, Color.White, TransformHandle.ZOOM) }
    }

    private fun DrawScope.drawResizeKnob(center: Offset, radiusDp: Float) {
        val r = radiusDp.dp.toPx()
        drawCircle(color = Color.Black.copy(alpha = 0.55f), radius = r + 1.2.dp.toPx(), center = center)
        drawCircle(color = Color.White, radius = r, center = center)
    }

    private fun DrawScope.drawActionCircle(
        center: Offset,
        bgColor: Color,
        fgColor: Color,
        kind: TransformHandle
    ) {
        val r = 11.5.dp.toPx()
        drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = r + 1.dp.toPx(), center = center)
        drawCircle(color = bgColor, radius = r, center = center)
        drawCircle(color = Color.White.copy(alpha = 0.25f), radius = r, center = center, style = Stroke(1.dp.toPx()))
        val sw = 1.8.dp.toPx()
        val s = 4.2.dp.toPx()
        when (kind) {
            TransformHandle.DELETE -> {
                drawLine(fgColor, Offset(center.x - s, center.y - s), Offset(center.x + s, center.y + s), sw, StrokeCap.Round)
                drawLine(fgColor, Offset(center.x + s, center.y - s), Offset(center.x - s, center.y + s), sw, StrokeCap.Round)
            }
            TransformHandle.CONFIRM -> {
                val p = Path().apply {
                    moveTo(center.x - s * 1.1f, center.y + s * 0.05f)
                    lineTo(center.x - s * 0.25f, center.y + s * 0.85f)
                    lineTo(center.x + s * 1.1f, center.y - s * 0.75f)
                }
                drawPath(p, fgColor, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            TransformHandle.ROTATE -> {
                val arcR = 4.6.dp.toPx()
                drawArc(
                    color = fgColor,
                    startAngle = -55f,
                    sweepAngle = 275f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcR, center.y - arcR),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = sw * 0.9f, cap = StrokeCap.Round)
                )
                val tipX = center.x + arcR * cos(Math.toRadians(-55.0)).toFloat()
                val tipY = center.y + arcR * sin(Math.toRadians(-55.0)).toFloat()
                drawLine(fgColor, Offset(tipX, tipY), Offset(tipX - 3.dp.toPx(), tipY - 0.5.dp.toPx()), sw * 0.85f, StrokeCap.Round)
                drawLine(fgColor, Offset(tipX, tipY), Offset(tipX - 0.2.dp.toPx(), tipY - 3.dp.toPx()), sw * 0.85f, StrokeCap.Round)
            }
            TransformHandle.ZOOM -> {
                drawLine(fgColor, Offset(center.x - s, center.y + s), Offset(center.x + s, center.y - s), sw * 0.9f, StrokeCap.Round)
                // Top-right arrowhead
                drawLine(fgColor, Offset(center.x + s, center.y - s), Offset(center.x + s * 0.25f, center.y - s), sw * 0.8f, StrokeCap.Round)
                drawLine(fgColor, Offset(center.x + s, center.y - s), Offset(center.x + s, center.y - s * 0.25f), sw * 0.8f, StrokeCap.Round)
                // Bottom-left arrowhead
                drawLine(fgColor, Offset(center.x - s, center.y + s), Offset(center.x - s * 0.25f, center.y + s), sw * 0.8f, StrokeCap.Round)
                drawLine(fgColor, Offset(center.x - s, center.y + s), Offset(center.x - s, center.y + s * 0.25f), sw * 0.8f, StrokeCap.Round)
            }
            else -> Unit
        }
    }

    private fun canvasToLocal(pos: Offset, cx: Float, cy: Float, rotationDeg: Float): Offset {
        val rad = Math.toRadians((-rotationDeg).toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val dx = pos.x - cx
        val dy = pos.y - cy
        return Offset(dx * cosR - dy * sinR, dx * sinR + dy * cosR)
    }

    private fun pointToSegPx(p: Offset, a: Offset, b: Offset): Float {
        val abx = b.x - a.x
        val aby = b.y - a.y
        val lenSq = abx * abx + aby * aby
        if (lenSq <= 1e-4f) return hypot(p.x - a.x, p.y - a.y)
        val t = (((p.x - a.x) * abx + (p.y - a.y) * aby) / lenSq).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + t * abx), p.y - (a.y + t * aby))
    }
}
