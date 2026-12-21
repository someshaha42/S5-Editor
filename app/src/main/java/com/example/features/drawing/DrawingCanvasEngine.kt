package com.example.features.drawing

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingLayerData
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingPressureMode
import com.example.core.model.DrawingStroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared high-craft Android Canvas renderer supporting all 16 visual Drawing styles
 * demonstrated in the user's reference video, plus Pixel/Whole-stroke eraser and Mask Cut.
 */
object DrawingCanvasEngine {

    fun drawDrawingLayer(
        canvas: Canvas,
        width: Float,
        height: Float,
        data: DrawingLayerData,
        activeStroke: DrawingStroke? = null,
        maskStrokes: List<DrawingStroke> = emptyList(),
        activeMaskStroke: DrawingStroke? = null,
        density: Float = 1f
    ) {
        if (width <= 1f || height <= 1f) return
        val hasContent = data.fillColorArgb != null || data.strokes.isNotEmpty() || activeStroke != null
        if (hasContent) {
            val saveCount = canvas.saveLayer(0f, 0f, width, height, null)
            data.fillColorArgb?.let { fill ->
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = fill.toInt()
                    style = Paint.Style.FILL
                }
                canvas.drawRect(0f, 0f, width, height, fillPaint)
            }
            data.strokes.forEach { stroke ->
                renderStroke(canvas, width, height, stroke, density)
            }
            if (activeStroke != null) {
                renderStroke(canvas, width, height, activeStroke, density)
            }
            canvas.restoreToCount(saveCount)
        }

        if (maskStrokes.isNotEmpty() || activeMaskStroke != null) {
            val maskSave = canvas.saveLayer(0f, 0f, width, height, null)
            maskStrokes.forEach { s -> renderMaskStroke(canvas, width, height, s, density) }
            if (activeMaskStroke != null) renderMaskStroke(canvas, width, height, activeMaskStroke, density)
            canvas.restoreToCount(maskSave)
        }
    }

    private fun renderMaskStroke(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        density: Float
    ) {
        if (stroke.points.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 239, 108, 68)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (stroke.sizePx * 0.48f * density).coerceAtLeast(4f)
        }
        drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, paint)
    }

    private fun renderStroke(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        density: Float
    ) {
        if (stroke.points.isEmpty()) return

        val baseWidth = (stroke.sizePx * 0.48f * density).coerceAtLeast(2f)
        if (stroke.isEraser) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                color = Color.BLACK
                alpha = 255
                strokeWidth = baseWidth
                if (stroke.hardness < 0.96f) {
                    val blurRadius = ((1f - stroke.hardness) * baseWidth * 0.65f).coerceAtLeast(0.8f)
                    runCatching { maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL) }
                }
            }
            if (stroke.points.size == 1) {
                val pt = stroke.points[0]
                paint.style = Paint.Style.FILL
                canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.5f, paint)
            } else {
                drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, paint)
            }
            return
        }

        val raw = stroke.colorArgb.toInt()
        val baseA = Color.alpha(raw).takeIf { it > 0 } ?: 255
        val r = Color.red(raw)
        val g = Color.green(raw)
        val b = Color.blue(raw)
        val effOpacity = (stroke.opacity * stroke.flow).coerceIn(0.04f, 1f)
        val mainAlpha = (baseA * effOpacity).toInt().coerceIn(10, 255)
        val mainColor = Color.argb(mainAlpha, r, g, b)

        val hasRotation = !stroke.isEraser && stroke.rotationDeg != 0f && stroke.points.size >= 2
        if (hasRotation) {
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
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            canvas.save()
            canvas.rotate(stroke.rotationDeg, cx, cy)
        }

        when (stroke.brushType) {
            DrawingBrushType.SOLID -> renderFreehandSolid(canvas, width, height, stroke, baseWidth, mainColor)
            DrawingBrushType.DASHED -> renderDashed(canvas, width, height, stroke, baseWidth, mainColor)
            DrawingBrushType.FREEHAND_ARROW -> renderFreehandArrow(canvas, width, height, stroke, baseWidth, mainColor)
            DrawingBrushType.NEON_GLOW -> renderNeonGlow(canvas, width, height, stroke, baseWidth, raw, effOpacity)
            DrawingBrushType.MARKER -> renderMarker(canvas, width, height, stroke, baseWidth, r, g, b, baseA, effOpacity)
            DrawingBrushType.CRAYON -> renderCrayon(canvas, width, height, stroke, baseWidth, r, g, b, mainAlpha)
            DrawingBrushType.LINE_ARROW -> renderLineArrow(canvas, width, height, stroke.points, baseWidth, mainColor, doubleEnded = false)
            DrawingBrushType.DOUBLE_ARROW -> renderLineArrow(canvas, width, height, stroke.points, baseWidth, mainColor, doubleEnded = true)
            DrawingBrushType.CROSS_X -> renderCrossX(canvas, width, height, stroke.points, baseWidth, mainColor)
            DrawingBrushType.RECT_FILLED -> renderRect(canvas, width, height, stroke.points, baseWidth, mainColor, filled = true)
            DrawingBrushType.OVAL_FILLED -> renderOval(canvas, width, height, stroke.points, baseWidth, mainColor, filled = true)
            DrawingBrushType.RECT_OUTLINE -> renderRect(canvas, width, height, stroke.points, baseWidth, mainColor, filled = false)
            DrawingBrushType.OVAL_OUTLINE -> renderOval(canvas, width, height, stroke.points, baseWidth, mainColor, filled = false)
            DrawingBrushType.MOSAIC -> renderMosaic(canvas, width, height, stroke, baseWidth, r, g, b, mainAlpha)
            DrawingBrushType.BLUR -> renderFrostedBlur(canvas, width, height, stroke, baseWidth, r, g, b, baseA, effOpacity)
            DrawingBrushType.DIP_PEN -> renderDipPen(canvas, width, height, stroke, baseWidth, mainColor)
        }

        if (hasRotation) {
            canvas.restore()
        }
    }

    private fun makeStrokePaint(widthPx: Float, colorInt: Int, hardness: Float = 1f): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = widthPx
            if (hardness < 0.96f) {
                val blur = ((1f - hardness) * widthPx * 0.65f).coerceAtLeast(0.8f)
                runCatching { maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) }
            }
        }
    }

    private fun renderFreehandSolid(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        colorInt: Int
    ) {
        val paint = makeStrokePaint(baseWidth, colorInt, stroke.hardness)
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.5f, paint)
            return
        }
        if (stroke.pressureMode != DrawingPressureMode.OFF) {
            drawVariableWidth(canvas, width, height, stroke, baseWidth, paint)
        } else {
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, paint)
        }
    }

    private fun renderDashed(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        colorInt: Int
    ) {
        val dash = (baseWidth * 2.2f).coerceAtLeast(10f)
        val gap = (baseWidth * 1.65f).coerceAtLeast(8f)
        val paint = makeStrokePaint(baseWidth, colorInt, stroke.hardness).apply {
            pathEffect = DashPathEffect(floatArrayOf(dash, gap), 0f)
        }
        drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.35f), paint)
    }

    private fun renderFreehandArrow(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        colorInt: Int
    ) {
        val paint = makeStrokePaint(baseWidth, colorInt, stroke.hardness)
        drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.35f), paint)
        if (stroke.points.size >= 2) {
            val last = stroke.points.last()
            val refIdx = (stroke.points.size - 5).coerceAtLeast(0)
            val prev = stroke.points[refIdx]
            drawArrowHead(
                canvas,
                tipX = last.x * width,
                tipY = last.y * height,
                fromX = prev.x * width,
                fromY = prev.y * height,
                headSize = (baseWidth * 2.8f).coerceAtLeast(16f),
                paint = paint
            )
        }
    }

    private fun renderNeonGlow(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        rawColor: Int,
        effOpacity: Float
    ) {
        val r = Color.red(rawColor)
        val g = Color.green(rawColor)
        val b = Color.blue(rawColor)
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = baseWidth * 2.1f
            color = Color.argb((165 * effOpacity).toInt().coerceIn(20, 200), r, g, b)
            runCatching { maskFilter = BlurMaskFilter(baseWidth * 0.9f, BlurMaskFilter.Blur.NORMAL) }
        }
        val midPaint = Paint(outerPaint).apply {
            strokeWidth = baseWidth * 1.25f
            color = Color.argb((235 * effOpacity).toInt().coerceIn(40, 255), r, g, b)
            runCatching { maskFilter = BlurMaskFilter(baseWidth * 0.35f, BlurMaskFilter.Blur.NORMAL) }
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = (baseWidth * 0.45f).coerceAtLeast(2.2f)
            color = Color.argb((255 * effOpacity).toInt().coerceIn(60, 255), 255, 255, 255)
        }
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            val cx = pt.x * width
            val cy = pt.y * height
            outerPaint.style = Paint.Style.FILL
            midPaint.style = Paint.Style.FILL
            corePaint.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, baseWidth * 1.05f, outerPaint)
            canvas.drawCircle(cx, cy, baseWidth * 0.65f, midPaint)
            canvas.drawCircle(cx, cy, baseWidth * 0.28f, corePaint)
        } else {
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.4f), outerPaint)
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.4f), midPaint)
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.4f), corePaint)
        }
    }

    private fun renderMarker(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        r: Int,
        g: Int,
        b: Int,
        baseA: Int,
        effOpacity: Float
    ) {
        val alpha = (baseA * effOpacity * 0.72f).toInt().coerceIn(18, 220)
        val paint = makeStrokePaint(baseWidth * 1.15f, Color.argb(alpha, r, g, b), stroke.hardness)
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.58f, paint)
        } else {
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.35f), paint)
        }
    }

    private fun renderCrayon(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        r: Int,
        g: Int,
        b: Int,
        mainAlpha: Int
    ) {
        val rng = Random(stroke.id.hashCode())
        val basePaint = makeStrokePaint(baseWidth * 0.78f, Color.argb((mainAlpha * 0.76f).toInt(), r, g, b), 0.72f)
        drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, basePaint)

        val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val radius = baseWidth * 0.55f
        stroke.points.forEach { pt ->
            val cx = pt.x * width
            val cy = pt.y * height
            repeat(7) {
                val ox = (rng.nextFloat() * 2f - 1f) * radius
                val oy = (rng.nextFloat() * 2f - 1f) * radius
                val dotR = (baseWidth * (0.09f + rng.nextFloat() * 0.14f)).coerceAtLeast(1.2f)
                grainPaint.color = Color.argb(
                    (mainAlpha * (0.35f + rng.nextFloat() * 0.55f)).toInt().coerceIn(20, 255),
                    r, g, b
                )
                canvas.drawCircle(cx + ox, cy + oy, dotR, grainPaint)
            }
        }
    }

    private fun renderLineArrow(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        baseWidth: Float,
        colorInt: Int,
        doubleEnded: Boolean
    ) {
        val start = points.first()
        val end = points.last()
        val sx = start.x * width
        val sy = start.y * height
        val ex = end.x * width
        val ey = end.y * height
        val sw = (baseWidth * 0.72f).coerceAtLeast(3f)
        val paint = makeStrokePaint(sw, colorInt)
        canvas.drawLine(sx, sy, ex, ey, paint)
        val headSize = (sw * 3.1f).coerceAtLeast(16f)
        if (hypot(ex - sx, ey - sy) > 4f) {
            drawArrowHead(canvas, ex, ey, sx, sy, headSize, paint)
            if (doubleEnded) {
                drawArrowHead(canvas, sx, sy, ex, ey, headSize, paint)
            }
        }
    }

    private fun drawArrowHead(
        canvas: Canvas,
        tipX: Float,
        tipY: Float,
        fromX: Float,
        fromY: Float,
        headSize: Float,
        paint: Paint
    ) {
        val angle = atan2(tipY - fromY, tipX - fromX)
        val spread = (28.0 * PI / 180.0).toFloat()
        val x1 = tipX - headSize * cos(angle - spread)
        val y1 = tipY - headSize * sin(angle - spread)
        val x2 = tipX - headSize * cos(angle + spread)
        val y2 = tipY - headSize * sin(angle + spread)
        canvas.drawLine(tipX, tipY, x1, y1, paint)
        canvas.drawLine(tipX, tipY, x2, y2, paint)
    }

    private fun renderCrossX(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        baseWidth: Float,
        colorInt: Int
    ) {
        val p0 = points.first()
        val p1 = points.last()
        val left = min(p0.x, p1.x) * width
        val top = min(p0.y, p1.y) * height
        val right = max(p0.x, p1.x) * width
        val bottom = max(p0.y, p1.y) * height
        val paint = makeStrokePaint((baseWidth * 0.72f).coerceAtLeast(3f), colorInt)
        canvas.drawLine(left, top, right, bottom, paint)
        canvas.drawLine(right, top, left, bottom, paint)
    }

    private fun renderRect(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        baseWidth: Float,
        colorInt: Int,
        filled: Boolean
    ) {
        val p0 = points.first()
        val p1 = points.last()
        val rect = RectF(
            min(p0.x, p1.x) * width,
            min(p0.y, p1.y) * height,
            max(p0.x, p1.x) * width,
            max(p0.y, p1.y) * height
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = (baseWidth * 0.65f).coerceAtLeast(2.5f)
            strokeJoin = Paint.Join.MITER
        }
        canvas.drawRect(rect, paint)
    }

    private fun renderOval(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        baseWidth: Float,
        colorInt: Int,
        filled: Boolean
    ) {
        val p0 = points.first()
        val p1 = points.last()
        val rect = RectF(
            min(p0.x, p1.x) * width,
            min(p0.y, p1.y) * height,
            max(p0.x, p1.x) * width,
            max(p0.y, p1.y) * height
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = (baseWidth * 0.65f).coerceAtLeast(2.5f)
        }
        canvas.drawOval(rect, paint)
    }

    private fun renderMosaic(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        r: Int,
        g: Int,
        b: Int,
        mainAlpha: Int
    ) {
        val cell = (baseWidth * 0.55f).coerceAtLeast(8f)
        val halfCells = 1
        val paint = Paint().apply { style = Paint.Style.FILL }
        val drawn = HashSet<Long>()
        stroke.points.forEach { pt ->
            val gx = (pt.x * width / cell).toInt()
            val gy = (pt.y * height / cell).toInt()
            for (dy in -halfCells..halfCells) {
                for (dx in -halfCells..halfCells) {
                    val cx = gx + dx
                    val cy = gy + dy
                    val key = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
                    if (drawn.add(key)) {
                        val hash = abs((cx * 73856093) xor (cy * 19349663)) % 100
                        val shade = 0.72f + (hash / 100f) * 0.42f
                        paint.color = Color.argb(
                            (mainAlpha * 0.88f).toInt().coerceIn(30, 240),
                            (r * shade).toInt().coerceIn(0, 255),
                            (g * shade).toInt().coerceIn(0, 255),
                            (b * shade).toInt().coerceIn(0, 255)
                        )
                        canvas.drawRect(cx * cell, cy * cell, (cx + 1) * cell, (cy + 1) * cell, paint)
                    }
                }
            }
        }
    }

    private fun renderFrostedBlur(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        r: Int,
        g: Int,
        b: Int,
        baseA: Int,
        effOpacity: Float
    ) {
        val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = baseWidth * 1.45f
            color = Color.argb((baseA * effOpacity * 0.42f).toInt().coerceIn(14, 130), r, g, b)
            runCatching { maskFilter = BlurMaskFilter((baseWidth * 0.85f).coerceAtLeast(6f), BlurMaskFilter.Blur.NORMAL) }
        }
        val frostPaint = Paint(blurPaint).apply {
            strokeWidth = baseWidth * 0.85f
            color = Color.argb((baseA * effOpacity * 0.25f).toInt().coerceIn(10, 90), 235, 240, 250)
        }
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            blurPaint.style = Paint.Style.FILL
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.72f, blurPaint)
        } else {
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.45f), blurPaint)
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.45f), frostPaint)
        }
    }

    private fun renderDipPen(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        colorInt: Int
    ) {
        val paint = makeStrokePaint(baseWidth, colorInt, hardness = 1f)
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.25f, paint)
            return
        }
        val pts = stroke.points
        val total = (pts.size - 1).coerceAtLeast(1)
        for (i in 0 until total) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val frac = i.toFloat() / total.toFloat()
            val taper = sin(frac * PI).toFloat().coerceIn(0.14f, 1f)
            paint.strokeWidth = (baseWidth * taper).coerceAtLeast(1.6f)
            canvas.drawLine(p0.x * width, p0.y * height, p1.x * width, p1.y * height, paint)
        }
    }

    private fun drawVariableWidth(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        paint: Paint
    ) {
        val pts = stroke.points
        var prevWidth = baseWidth * factorForSegment(stroke, 0, width, height)
        for (i in 0 until pts.size - 1) {
            val p0 = pts[i]
            val p1 = pts[i + 1]
            val targetFactor = factorForSegment(stroke, i + 1, width, height)
            val targetWidth = (baseWidth * targetFactor).coerceIn(baseWidth * 0.18f, baseWidth * 1.45f)
            val blended = prevWidth * 0.55f + targetWidth * 0.45f
            paint.strokeWidth = blended
            canvas.drawLine(p0.x * width, p0.y * height, p1.x * width, p1.y * height, paint)
            prevWidth = blended
        }
    }

    private fun factorForSegment(stroke: DrawingStroke, index: Int, width: Float, height: Float): Float {
        if (index <= 0 || index >= stroke.points.size) return 0.7f
        val p0 = stroke.points[index - 1]
        val p1 = stroke.points[index]
        return when (stroke.pressureMode) {
            DrawingPressureMode.STYLUS -> p1.pressure.coerceIn(0.22f, 1.35f)
            DrawingPressureMode.SPEED -> {
                val distPx = hypot((p1.x - p0.x) * width, (p1.y - p0.y) * height)
                val dt = (p1.timestampMs - p0.timestampMs).coerceAtLeast(8L).toFloat()
                (1.22f - (distPx / dt) * 0.48f).coerceIn(0.24f, 1.25f)
            }
            DrawingPressureMode.OFF -> 1f
        }
    }

    private fun drawSmoothPath(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        smoothing: Float,
        paint: Paint
    ) {
        val path = Path()
        val first = points[0]
        path.moveTo(first.x * width, first.y * height)
        if (points.size == 2 || smoothing <= 0.05f) {
            for (i in 1 until points.size) {
                path.lineTo(points[i].x * width, points[i].y * height)
            }
        } else {
            for (i in 1 until points.size - 1) {
                val curr = points[i]
                val next = points[i + 1]
                path.quadTo(
                    curr.x * width,
                    curr.y * height,
                    ((curr.x + next.x) * 0.5f) * width,
                    ((curr.y + next.y) * 0.5f) * height
                )
            }
            val last = points.last()
            path.lineTo(last.x * width, last.y * height)
        }
        canvas.drawPath(path, paint)
    }

    fun doesPointHitStroke(
        px: Float,
        py: Float,
        stroke: DrawingStroke,
        hitRadiusNorm: Float
    ): Boolean {
        if (stroke.points.isEmpty()) return false
        var testX = px
        var testY = py
        if (stroke.rotationDeg != 0f && stroke.points.size >= 2) {
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (pt in stroke.points) {
                if (pt.x < minX) minX = pt.x
                if (pt.x > maxX) maxX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.y > maxY) maxY = pt.y
            }
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val rad = Math.toRadians((-stroke.rotationDeg).toDouble())
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()
            val dx = px - cx
            val dy = py - cy
            testX = cx + dx * cosR - dy * sinR
            testY = cy + dx * sinR + dy * cosR
        }

        if (stroke.brushType.isDragShape && stroke.points.size >= 2) {
            val a = stroke.points.first()
            val b = stroke.points.last()
            val pad = hitRadiusNorm
            if (stroke.brushType == DrawingBrushType.LINE_ARROW || stroke.brushType == DrawingBrushType.DOUBLE_ARROW) {
                return pointToSegmentDistance(testX, testY, a.x, a.y, b.x, b.y) <= pad + (stroke.sizePx / 1800f)
            }
            val minX = min(a.x, b.x) - pad
            val maxX = max(a.x, b.x) + pad
            val minY = min(a.y, b.y) - pad
            val maxY = max(a.y, b.y) + pad
            return testX in minX..maxX && testY in minY..maxY
        }

        val threshold = hitRadiusNorm + (stroke.sizePx / 1800f)
        for (i in stroke.points.indices) {
            val pt = stroke.points[i]
            if (hypot(testX - pt.x, testY - pt.y) <= threshold) return true
            if (i < stroke.points.size - 1) {
                val next = stroke.points[i + 1]
                if (pointToSegmentDistance(testX, testY, pt.x, pt.y, next.x, next.y) <= threshold) return true
            }
        }
        return false
    }

    fun doesStrokeIntersectMask(stroke: DrawingStroke, maskStrokes: List<DrawingStroke>): Boolean {
        if (maskStrokes.isEmpty()) return false
        for (pt in stroke.points) {
            for (mask in maskStrokes) {
                val radius = (mask.sizePx / 900f).coerceAtLeast(0.03f)
                if (doesPointHitStroke(pt.x, pt.y, mask, radius)) return true
            }
        }
        return false
    }

    private fun pointToSegmentDistance(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq <= 1e-6f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (ax + t * abx), py - (ay + t * aby))
    }
}
