package com.example.features.drawing

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingLayerData
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingPressureMode
import com.example.core.model.DrawingStroke
import kotlin.math.hypot

/**
 * Shared high-craft Android Canvas renderer for Drawing layers, live strokes,
 * Pixel eraser (PorterDuff.Mode.CLEAR inside an isolated saveLayer), Whole-stroke
 * hit-testing, Brush styles, Hardness blur, Speed/Stylus pressure widths, and Mask Cut preview.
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

        // Translucent coral-red Mask Brush overlay (preview only, never baked into drawing pixels)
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

        val baseWidth = (stroke.sizePx * 0.48f * density).coerceAtLeast(1.5f)
        val effectiveHardness = when (stroke.brushType) {
            DrawingBrushType.HARD, DrawingBrushType.DIGITAL_PEN -> stroke.hardness.coerceAtLeast(0.95f)
            DrawingBrushType.AIRBRUSH -> stroke.hardness.coerceAtMost(0.25f)
            DrawingBrushType.SOFT -> stroke.hardness.coerceAtMost(0.55f)
            DrawingBrushType.CHALK -> stroke.hardness.coerceAtMost(0.70f)
            else -> stroke.hardness
        }
        val effectiveOpacity = when (stroke.brushType) {
            DrawingBrushType.AIRBRUSH -> stroke.opacity * 0.42f * stroke.flow
            DrawingBrushType.FELT_TIP -> stroke.opacity * 0.72f * stroke.flow
            DrawingBrushType.PENCIL -> stroke.opacity * 0.80f * stroke.flow
            DrawingBrushType.CHALK -> stroke.opacity * 0.78f * stroke.flow
            else -> stroke.opacity * stroke.flow
        }.coerceIn(0.03f, 1f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = when (stroke.brushType) {
                DrawingBrushType.FELT_TIP -> Paint.Cap.SQUARE
                else -> Paint.Cap.ROUND
            }
            if (stroke.isEraser) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                color = Color.BLACK
                alpha = 255
            } else {
                val raw = stroke.colorArgb.toInt()
                val baseA = Color.alpha(raw).takeIf { it > 0 } ?: 255
                color = Color.argb(
                    (baseA * effectiveOpacity).toInt().coerceIn(8, 255),
                    Color.red(raw),
                    Color.green(raw),
                    Color.blue(raw)
                )
            }
            if (effectiveHardness < 0.96f) {
                val blurRadius = ((1f - effectiveHardness) * baseWidth * 0.65f).coerceAtLeast(0.8f)
                runCatching {
                    maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
                }
            }
            if (!stroke.isEraser && (stroke.brushType == DrawingBrushType.CHALK || stroke.grain > 0.15f)) {
                val dashLen = (baseWidth * (0.45f + stroke.grain * 0.5f)).coerceAtLeast(2f)
                val gapLen = (baseWidth * (0.20f + stroke.grain * 0.45f)).coerceAtLeast(1.5f)
                pathEffect = DashPathEffect(floatArrayOf(dashLen, gapLen), 0f)
            }
            strokeWidth = baseWidth
        }

        // Single tap dot
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            val dotPaint = Paint(paint).apply { style = Paint.Style.FILL }
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.5f, dotPaint)
            return
        }

        // Variable width when Pressure mode is Stylus or Speed (or Dip Pen)
        val useVariableWidth = !stroke.isEraser && (
            stroke.pressureMode != DrawingPressureMode.OFF ||
                stroke.brushType == DrawingBrushType.DIP_PEN
            )

        if (!useVariableWidth) {
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, paint)
        } else {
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
    }

    private fun factorForSegment(stroke: DrawingStroke, index: Int, width: Float, height: Float): Float {
        if (index <= 0 || index >= stroke.points.size) return 0.7f
        val p0 = stroke.points[index - 1]
        val p1 = stroke.points[index]
        return when {
            stroke.pressureMode == DrawingPressureMode.STYLUS -> {
                p1.pressure.coerceIn(0.22f, 1.35f)
            }
            stroke.pressureMode == DrawingPressureMode.SPEED -> {
                val distPx = hypot((p1.x - p0.x) * width, (p1.y - p0.y) * height)
                val dt = (p1.timestampMs - p0.timestampMs).coerceAtLeast(8L).toFloat()
                val speed = distPx / dt // px per ms
                (1.22f - speed * 0.48f).coerceIn(0.24f, 1.25f)
            }
            stroke.brushType == DrawingBrushType.DIP_PEN -> {
                val frac = index.toFloat() / (stroke.points.size - 1).coerceAtLeast(1)
                (0.42f + kotlin.math.sin(frac * Math.PI).toFloat() * 0.78f).coerceIn(0.28f, 1.2f)
            }
            else -> 1f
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
                val midX = ((curr.x + next.x) * 0.5f) * width
                val midY = ((curr.y + next.y) * 0.5f) * height
                path.quadTo(curr.x * width, curr.y * height, midX, midY)
            }
            val last = points.last()
            path.lineTo(last.x * width, last.y * height)
        }
        canvas.drawPath(path, paint)
    }

    /**
     * Checks if a normalized touch point hits a stroke within [hitRadiusNorm].
     * Used by Whole-strokes eraser and Mask Cut selection.
     */
    fun doesPointHitStroke(
        px: Float,
        py: Float,
        stroke: DrawingStroke,
        hitRadiusNorm: Float
    ): Boolean {
        val threshold = hitRadiusNorm + (stroke.sizePx / 1800f)
        for (i in stroke.points.indices) {
            val pt = stroke.points[i]
            if (hypot(px - pt.x, py - pt.y) <= threshold) return true
            if (i < stroke.points.size - 1) {
                val next = stroke.points[i + 1]
                if (pointToSegmentDistance(px, py, pt.x, pt.y, next.x, next.y) <= threshold) {
                    return true
                }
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
