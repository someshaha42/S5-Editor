package com.example.features.drawing

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingLayerData
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingPressureMode
import com.example.core.model.DrawingStroke
import kotlin.math.roundToInt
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

    private val effectBitmapCache = LruCache<String, Bitmap>(10)

    fun drawDrawingLayer(
        canvas: Canvas,
        width: Float,
        height: Float,
        data: DrawingLayerData,
        activeStroke: DrawingStroke? = null,
        maskStrokes: List<DrawingStroke> = emptyList(),
        activeMaskStroke: DrawingStroke? = null,
        density: Float = 1f,
        backdropBitmap: Bitmap? = null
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
                renderStroke(canvas, width, height, stroke, density, backdropBitmap)
            }
            if (activeStroke != null) {
                renderStroke(canvas, width, height, activeStroke, density, backdropBitmap)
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
        density: Float,
        backdropBitmap: Bitmap? = null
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
        val baseA = Color.alpha(raw)
        if (baseA <= 0) return
        val r = Color.red(raw)
        val g = Color.green(raw)
        val b = Color.blue(raw)
        val effOpacity = (stroke.opacity * stroke.flow).coerceIn(0f, 1f)
        val mainAlpha = (baseA * effOpacity).toInt().coerceIn(0, 255)
        if (mainAlpha <= 0) return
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

        val geometrySmoothing = if (stroke.brushType.isImageEffectBrush) 0.45f else stroke.smoothing
        val effectiveStroke = if (!stroke.brushType.isDragShape && stroke.points.size >= 3) {
            stroke.copy(
                points = stabilizeFullStroke(
                    points = stroke.points,
                    width = width,
                    height = height,
                    baseWidth = baseWidth,
                    brushType = stroke.brushType,
                    smoothing = geometrySmoothing,
                    passes = 1
                )
            )
        } else {
            stroke
        }

        when (stroke.brushType) {
            DrawingBrushType.SOLID -> renderFreehandSolid(canvas, width, height, effectiveStroke, baseWidth, mainColor)
            DrawingBrushType.DASHED -> renderDashed(canvas, width, height, effectiveStroke, baseWidth, mainColor)
            DrawingBrushType.FREEHAND_ARROW -> renderFreehandArrow(canvas, width, height, effectiveStroke, baseWidth, mainColor)
            DrawingBrushType.NEON_GLOW -> renderNeonGlow(canvas, width, height, effectiveStroke, baseWidth, raw, effOpacity)
            DrawingBrushType.MARKER -> renderMarker(canvas, width, height, effectiveStroke, baseWidth, r, g, b, baseA, effOpacity)
            DrawingBrushType.CRAYON -> renderCrayon(canvas, width, height, effectiveStroke, baseWidth, r, g, b, mainAlpha)
            DrawingBrushType.LINE_ARROW -> renderLineArrow(canvas, width, height, stroke.points, baseWidth, mainColor, doubleEnded = false)
            DrawingBrushType.DOUBLE_ARROW -> renderLineArrow(canvas, width, height, stroke.points, baseWidth, mainColor, doubleEnded = true)
            DrawingBrushType.CROSS_X -> renderCrossX(canvas, width, height, stroke.points, baseWidth, mainColor)
            DrawingBrushType.RECT_FILLED -> renderRect(canvas, width, height, stroke.points, baseWidth, mainColor, filled = true)
            DrawingBrushType.OVAL_FILLED -> renderOval(canvas, width, height, stroke.points, baseWidth, mainColor, filled = true)
            DrawingBrushType.RECT_OUTLINE -> renderRect(canvas, width, height, stroke.points, baseWidth, mainColor, filled = false)
            DrawingBrushType.OVAL_OUTLINE -> renderOval(canvas, width, height, stroke.points, baseWidth, mainColor, filled = false)
            DrawingBrushType.MOSAIC -> {
                if (backdropBitmap != null && !backdropBitmap.isRecycled && backdropBitmap.width > 1 && backdropBitmap.height > 1) {
                    renderImageMosaicEffect(canvas, width, height, effectiveStroke, baseWidth, effOpacity, backdropBitmap)
                } else {
                    renderMosaic(canvas, width, height, effectiveStroke, baseWidth, r, g, b, mainAlpha)
                }
            }
            DrawingBrushType.BLUR -> {
                if (backdropBitmap != null && !backdropBitmap.isRecycled && backdropBitmap.width > 1 && backdropBitmap.height > 1) {
                    renderImageBlurEffect(canvas, width, height, effectiveStroke, baseWidth, effOpacity, backdropBitmap)
                } else {
                    renderFrostedBlur(canvas, width, height, effectiveStroke, baseWidth, r, g, b, baseA, effOpacity)
                }
            }
            DrawingBrushType.DIP_PEN -> renderDipPen(canvas, width, height, effectiveStroke, baseWidth, mainColor)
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
        drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, paint)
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
        drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing.coerceAtLeast(0.4f), paint)
        if (stroke.points.size >= 2) {
            val curvePts = sampleSmoothCurve(stroke.points, width, height, maxSubStep = 6f)
            if (curvePts.size >= 2) {
                val tipX = curvePts[curvePts.size - 2]
                val tipY = curvePts[curvePts.size - 1]
                val headRefDist = (baseWidth * 2.8f).coerceAtLeast(22f)
                var accum = 0f
                var fromX = curvePts[0]
                var fromY = curvePts[1]
                for (i in curvePts.size - 2 downTo 2 step 2) {
                    val ax = curvePts[i]
                    val ay = curvePts[i + 1]
                    val bx = curvePts[i - 2]
                    val by = curvePts[i - 1]
                    accum += hypot(ax - bx, ay - by)
                    fromX = bx
                    fromY = by
                    if (accum >= headRefDist) break
                }
                if (hypot(tipX - fromX, tipY - fromY) > 2f) {
                    drawArrowHead(
                        canvas,
                        tipX = tipX,
                        tipY = tipY,
                        fromX = fromX,
                        fromY = fromY,
                        headSize = (baseWidth * 2.8f).coerceAtLeast(16f),
                        paint = paint
                    )
                }
            }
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
        if (stroke.points.size == 1) {
            val pt = stroke.points[0]
            basePaint.style = Paint.Style.FILL
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.39f, basePaint)
        } else {
            drawSmoothPath(canvas, width, height, stroke.points, stroke.smoothing, basePaint)
        }

        val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val radius = baseWidth * 0.55f
        val stampStep = max(baseWidth * 0.28f, 8f)
        val curvePts = if (stroke.points.size >= 2) {
            sampleSmoothCurve(stroke.points, width, height, maxSubStep = stampStep)
        } else {
            floatArrayOf(stroke.points[0].x * width, stroke.points[0].y * height)
        }
        for (i in curvePts.indices step 2) {
            val cx = curvePts[i]
            val cy = curvePts[i + 1]
            repeat(6) {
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
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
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
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawOval(rect, paint)
    }

    /**
     * Localized real image Blur Effect brush:
     * - Size (`baseWidth`) = Brush Diameter only (does NOT change blur radius)
     * - Opacity (`effOpacity`) = Effect Opacity
     * - Hardness (`stroke.hardness`) = Effect Spread / Edge Feathering (0 = sharp, 1 = max feather)
     * - Smoothing (`stroke.smoothing`) = Effect Strength / Blur Intensity (1 = strongest, 0 = none)
     */
    private fun renderImageBlurEffect(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        effOpacity: Float,
        backdropBitmap: Bitmap
    ) {
        val intensity = stroke.smoothing.coerceIn(0f, 1f)
        if (intensity <= 0.01f) return
        val blurredBitmap = getOrCreateBlurredBitmap(backdropBitmap, intensity) ?: return
        drawLocalizedEffectMask(
            canvas = canvas,
            width = width,
            height = height,
            points = stroke.points,
            baseWidth = baseWidth,
            spread = stroke.hardness.coerceIn(0f, 1f),
            opacity = effOpacity,
            effectBitmap = blurredBitmap,
            filterBitmap = true
        )
    }

    /**
     * Localized real image Mosaic / Pixelation Effect brush:
     * - Size (`baseWidth`) = Brush Diameter only (does NOT change mosaic pixel size)
     * - Opacity (`effOpacity`) = Effect Opacity
     * - Hardness (`stroke.hardness`) = Effect Spread / Edge Feathering (0 = sharp, 1 = max feather)
     * - Smoothing (`stroke.smoothing`) = Pixelation Intensity (1 = boldest pixelation, 0 = none)
     */
    private fun renderImageMosaicEffect(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: DrawingStroke,
        baseWidth: Float,
        effOpacity: Float,
        backdropBitmap: Bitmap
    ) {
        val intensity = stroke.smoothing.coerceIn(0f, 1f)
        if (intensity <= 0.01f) return
        val mosaicBitmap = getOrCreateMosaicBitmap(backdropBitmap, intensity) ?: return
        drawLocalizedEffectMask(
            canvas = canvas,
            width = width,
            height = height,
            points = stroke.points,
            baseWidth = baseWidth,
            spread = stroke.hardness.coerceIn(0f, 1f),
            opacity = effOpacity,
            effectBitmap = mosaicBitmap,
            filterBitmap = false
        )
    }

    private fun drawLocalizedEffectMask(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        baseWidth: Float,
        spread: Float,
        opacity: Float,
        effectBitmap: Bitmap,
        filterBitmap: Boolean
    ) {
        val layerAlpha = (opacity.coerceIn(0.04f, 1f) * 255f).roundToInt().coerceIn(1, 255)
        val layerSave = canvas.saveLayerAlpha(0f, 0f, width, height, layerAlpha)

        if (spread <= 0.02f) {
            // Sharp, clearly defined effect boundary with zero feathering
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = baseWidth
            }
            if (points.size == 1) {
                maskPaint.style = Paint.Style.FILL
                canvas.drawCircle(points[0].x * width, points[0].y * height, baseWidth * 0.5f, maskPaint)
            } else {
                drawSmoothPath(canvas, width, height, points, 0.45f, maskPaint)
            }
        } else {
            // Keep central effect full strength while softly feathering the outer boundary
            val featherRadius = (spread * baseWidth * 0.45f).coerceAtLeast(1f)
            val featheredPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = baseWidth
                runCatching { maskFilter = BlurMaskFilter(featherRadius, BlurMaskFilter.Blur.NORMAL) }
            }
            val coreWidth = (baseWidth * (1f - spread * 0.48f)).coerceAtLeast(2f)
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = coreWidth
            }
            if (points.size == 1) {
                val cx = points[0].x * width
                val cy = points[0].y * height
                featheredPaint.style = Paint.Style.FILL
                corePaint.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, baseWidth * 0.5f, featheredPaint)
                canvas.drawCircle(cx, cy, coreWidth * 0.5f, corePaint)
            } else {
                drawSmoothPath(canvas, width, height, points, 0.45f, featheredPaint)
                drawSmoothPath(canvas, width, height, points, 0.45f, corePaint)
            }
        }

        val effectPaint = Paint().apply {
            isAntiAlias = filterBitmap
            isFilterBitmap = filterBitmap
            isDither = filterBitmap
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        val srcRect = Rect(0, 0, effectBitmap.width, effectBitmap.height)
        val dstRect = RectF(0f, 0f, width, height)
        canvas.drawBitmap(effectBitmap, srcRect, dstRect, effectPaint)

        canvas.restoreToCount(layerSave)
    }

    private fun getOrCreateBlurredBitmap(src: Bitmap, intensity: Float): Bitmap? {
        val level = (intensity.coerceIn(0f, 1f) * 25f).roundToInt().coerceIn(1, 25)
        val key = "blur_${System.identityHashCode(src)}_${src.generationId}_${src.width}x${src.height}_$level"
        effectBitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        return runCatching {
            val t = level / 25f
            val maxDim = 420f
            val baseScale = (maxDim / max(src.width, src.height).toFloat()).coerceAtMost(1f)
            val blurDownscale = (1f / (1f + t * 3.8f)).coerceIn(0.20f, 1f)
            val scale = (baseScale * blurDownscale).coerceIn(0.08f, 1f)
            val w = (src.width * scale).roundToInt().coerceAtLeast(16)
            val h = (src.height * scale).roundToInt().coerceAtLeast(16)
            val scaled = Bitmap.createScaledBitmap(src, w, h, true)
            val work = if (scaled.config == Bitmap.Config.ARGB_8888 && scaled.isMutable) {
                scaled
            } else {
                scaled.copy(Bitmap.Config.ARGB_8888, true).also {
                    if (scaled !== src) scaled.recycle()
                }
            }
            val radius = (1 + (t * 9f).roundToInt()).coerceIn(1, 12)
            applyFastBoxBlurInPlace(work, radius, passes = 2)
            effectBitmapCache.put(key, work)
            work
        }.getOrNull()
    }

    private fun applyFastBoxBlurInPlace(bitmap: Bitmap, radius: Int, passes: Int) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 3 || h < 3 || radius < 1) return
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        repeat(passes.coerceAtLeast(1)) {
            // Horizontal pass (O(W*H) running sum)
            for (y in 0 until h) {
                val rowOff = y * w
                var sumA = 0
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (kx in -radius..radius) {
                    val c = pixels[rowOff + kx.coerceIn(0, w - 1)]
                    sumA += (c ushr 24) and 0xFF
                    sumR += (c ushr 16) and 0xFF
                    sumG += (c ushr 8) and 0xFF
                    sumB += c and 0xFF
                }
                for (x in 0 until w) {
                    temp[rowOff + x] = ((sumA / div) shl 24) or
                        ((sumR / div) shl 16) or
                        ((sumG / div) shl 8) or
                        (sumB / div)
                    val outIdx = (x - radius).coerceIn(0, w - 1)
                    val inIdx = (x + radius + 1).coerceIn(0, w - 1)
                    val cOut = pixels[rowOff + outIdx]
                    val cIn = pixels[rowOff + inIdx]
                    sumA += ((cIn ushr 24) and 0xFF) - ((cOut ushr 24) and 0xFF)
                    sumR += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    sumG += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    sumB += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
            // Vertical pass (O(W*H) running sum)
            for (x in 0 until w) {
                var sumA = 0
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (ky in -radius..radius) {
                    val c = temp[ky.coerceIn(0, h - 1) * w + x]
                    sumA += (c ushr 24) and 0xFF
                    sumR += (c ushr 16) and 0xFF
                    sumG += (c ushr 8) and 0xFF
                    sumB += c and 0xFF
                }
                for (y in 0 until h) {
                    pixels[y * w + x] = ((sumA / div) shl 24) or
                        ((sumR / div) shl 16) or
                        ((sumG / div) shl 8) or
                        (sumB / div)
                    val outIdx = (y - radius).coerceIn(0, h - 1)
                    val inIdx = (y + radius + 1).coerceIn(0, h - 1)
                    val cOut = temp[outIdx * w + x]
                    val cIn = temp[inIdx * w + x]
                    sumA += ((cIn ushr 24) and 0xFF) - ((cOut ushr 24) and 0xFF)
                    sumR += ((cIn ushr 16) and 0xFF) - ((cOut ushr 16) and 0xFF)
                    sumG += ((cIn ushr 8) and 0xFF) - ((cOut ushr 8) and 0xFF)
                    sumB += (cIn and 0xFF) - (cOut and 0xFF)
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun getOrCreateMosaicBitmap(src: Bitmap, intensity: Float): Bitmap? {
        val level = (intensity.coerceIn(0f, 1f) * 25f).roundToInt().coerceIn(1, 25)
        val key = "mosaic_${System.identityHashCode(src)}_${src.generationId}_${src.width}x${src.height}_$level"
        effectBitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        return runCatching {
            val t = level / 25f
            val srcW = src.width
            val srcH = src.height
            val refDim = min(srcW, srcH).coerceAtLeast(64).toFloat()
            // Tile size depends strictly on effect intensity (Smoothing), never on brush diameter (Size)
            val blockSizePx = (refDim * (0.004f + t * 0.056f)).coerceIn(2f, 64f)
            val cols = (srcW / blockSizePx).roundToInt().coerceIn(2, srcW)
            val rows = (srcH / blockSizePx).roundToInt().coerceIn(2, srcH)

            val readable = if (src.config == Bitmap.Config.ARGB_8888) {
                src
            } else {
                src.copy(Bitmap.Config.ARGB_8888, false)
            }
            val srcPixels = IntArray(srcW * srcH)
            readable.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
            if (readable !== src) readable.recycle()

            val outPixels = IntArray(cols * rows)
            for (ry in 0 until rows) {
                val y0 = (ry * srcH) / rows
                val y1 = (((ry + 1) * srcH) / rows).coerceAtLeast(y0 + 1).coerceAtMost(srcH)
                for (rx in 0 until cols) {
                    val x0 = (rx * srcW) / cols
                    val x1 = (((rx + 1) * srcW) / cols).coerceAtLeast(x0 + 1).coerceAtMost(srcW)
                    var sumA = 0L
                    var sumR = 0L
                    var sumG = 0L
                    var sumB = 0L
                    var count = 0L
                    val stepY = if (y1 - y0 > 12) 2 else 1
                    val stepX = if (x1 - x0 > 12) 2 else 1
                    var py = y0
                    while (py < y1) {
                        val rowOff = py * srcW
                        var px = x0
                        while (px < x1) {
                            val c = srcPixels[rowOff + px]
                            sumA += (c ushr 24) and 0xFF
                            sumR += (c ushr 16) and 0xFF
                            sumG += (c ushr 8) and 0xFF
                            sumB += c and 0xFF
                            count++
                            px += stepX
                        }
                        py += stepY
                    }
                    if (count > 0L) {
                        outPixels[ry * cols + rx] = ((sumA / count).toInt() shl 24) or
                            ((sumR / count).toInt() shl 16) or
                            ((sumG / count).toInt() shl 8) or
                            (sumB / count).toInt()
                    }
                }
            }
            val result = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
            result.setPixels(outPixels, 0, cols, 0, 0, cols, rows)
            effectBitmapCache.put(key, result)
            result
        }.getOrNull()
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
        val curvePts = if (stroke.points.size >= 2) {
            sampleSmoothCurve(stroke.points, width, height, maxSubStep = cell * 0.7f)
        } else {
            floatArrayOf(stroke.points[0].x * width, stroke.points[0].y * height)
        }
        for (i in curvePts.indices step 2) {
            val gx = (curvePts[i] / cell).toInt()
            val gy = (curvePts[i + 1] / cell).toInt()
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
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.22f, paint)
            return
        }
        val curvePts = sampleSmoothCurve(stroke.points, width, height, maxSubStep = 3.5f)
        val sampleCount = curvePts.size / 2
        if (sampleCount < 2) return

        val cumLen = FloatArray(sampleCount)
        for (i in 1 until sampleCount) {
            val dx = curvePts[i * 2] - curvePts[(i - 1) * 2]
            val dy = curvePts[i * 2 + 1] - curvePts[(i - 1) * 2 + 1]
            cumLen[i] = cumLen[i - 1] + hypot(dx, dy)
        }
        val totalLen = cumLen.last()
        if (totalLen <= 0.5f) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(curvePts[0], curvePts[1], baseWidth * 0.22f, paint)
            return
        }

        // Symmetric arc-length-based tapering along the smooth rounded curve
        val taperSpan = min(totalLen * 0.34f, (baseWidth * 3.4f).coerceAtLeast(24f)).coerceAtLeast(1f)
        fun smoothTaperAt(dist: Float): Float {
            val edgeDist = min(dist, totalLen - dist).coerceAtLeast(0f)
            val t = (edgeDist / taperSpan).coerceIn(0f, 1f)
            val eased = t * t * (3f - 2f * t)
            return 0.12f + 0.88f * eased
        }

        for (i in 0 until sampleCount - 1) {
            val midDist = (cumLen[i] + cumLen[i + 1]) * 0.5f
            paint.strokeWidth = (baseWidth * smoothTaperAt(midDist)).coerceAtLeast(1.4f)
            canvas.drawLine(
                curvePts[i * 2],
                curvePts[i * 2 + 1],
                curvePts[(i + 1) * 2],
                curvePts[(i + 1) * 2 + 1],
                paint
            )
        }
    }

    /**
     * Cleans ultra-close micro-jitter points clustered immediately inside stroke start & end
     * while strictly pinning the exact initial touch-down point (`first()`) and exact final
     * lift-off point (`last()`) with zero positional offset.
     */
    fun cleanStrokeEndpoints(
        points: List<DrawingPoint>,
        width: Float,
        height: Float,
        baseWidth: Float
    ): List<DrawingPoint> {
        if (points.size < 4 || width <= 1f || height <= 1f) return points
        val out = points.toMutableList()
        val jitterDistPx = max(baseWidth * 0.12f, 2.0f)

        fun distPx(a: DrawingPoint, b: DrawingPoint): Float {
            return hypot((b.x - a.x) * width, (b.y - a.y) * height)
        }

        // Remove only tiny interior micro-jitter clusters right next to exact start/end
        var guard = 0
        while (out.size >= 4 && guard < 3 && distPx(out[0], out[1]) < jitterDistPx) {
            out.removeAt(1)
            guard++
        }
        guard = 0
        while (out.size >= 4 && guard < 3 && distPx(out[out.size - 1], out[out.size - 2]) < jitterDistPx) {
            out.removeAt(out.size - 2)
            guard++
        }

        return out
    }

    /**
     * Full-path smooth & rounded stroke stabilization across the entire Drawing Layer:
     * 1. Strictly pins exact initial touch-down and final lift-off points (zero offset).
     * 2. Removes interior hand-jitter clusters without locking sharp angular spikes.
     * 3. Applies all-direction weighted smoothing that actively rounds sharp bends into
     *    smooth, natural transitions while preserving the selected brush's Size and Shape.
     */
    fun stabilizeFullStroke(
        points: List<DrawingPoint>,
        width: Float,
        height: Float,
        baseWidth: Float,
        brushType: DrawingBrushType,
        smoothing: Float = 0f,
        passes: Int = 2
    ): List<DrawingPoint> {
        if (brushType.isDragShape || points.size < 3 || width <= 1f || height <= 1f) return points

        // Step 1: Clean micro-jitter next to exact start/end (endpoints remain strictly pinned)
        val endpointCleaned = cleanStrokeEndpoints(points, width, height, baseWidth)
        if (endpointCleaned.size < 3) return endpointCleaned

        // Step 2: Interior micro-jitter pruning without forcing sharp angular spikes
        val minStepPx = max(baseWidth * 0.10f, 2.0f)
        val jitterEpsPx = (1.3f + baseWidth * 0.045f + smoothing * 1.1f).coerceIn(1.3f, 4.4f)
        val maxChordStepPx = max(baseWidth * 0.52f, 13f)
        val pruned = mutableListOf(endpointCleaned.first())

        for (i in 1 until endpointCleaned.lastIndex) {
            val prev = pruned.last()
            val curr = endpointCleaned[i]
            val next = endpointCleaned[i + 1]

            val dPrev = hypot((curr.x - prev.x) * width, (curr.y - prev.y) * height)
            if (dPrev < minStepPx) continue

            val v1x = (curr.x - prev.x) * width
            val v1y = (curr.y - prev.y) * height
            val cx = (next.x - prev.x) * width
            val cy = (next.y - prev.y) * height
            val cLen = hypot(cx, cy)
            val perpDev = if (cLen > 0.5f) {
                abs(cx * v1y - cy * v1x) / cLen
            } else {
                0f
            }

            // Keep meaningful curve samples and evenly spaced chord points; drop pure wobble
            if (perpDev >= jitterEpsPx || dPrev >= maxChordStepPx) {
                pruned.add(curr)
            }
        }
        pruned.add(endpointCleaned.last())
        if (pruned.size < 3) return pruned

        // Step 3: All-direction smooth & corner-rounding stabilization (never locks sharp corners)
        val styleBaseStrength = when (brushType) {
            DrawingBrushType.DIP_PEN,
            DrawingBrushType.FREEHAND_ARROW,
            DrawingBrushType.DASHED,
            DrawingBrushType.NEON_GLOW -> 0.44f
            DrawingBrushType.SOLID,
            DrawingBrushType.MARKER,
            DrawingBrushType.BLUR -> 0.40f
            DrawingBrushType.CRAYON,
            DrawingBrushType.MOSAIC -> 0.30f
            else -> 0f
        }
        if (styleBaseStrength <= 0f) return pruned

        val effectiveStrength = (styleBaseStrength + smoothing * 0.20f).coerceIn(0.24f, 0.68f)
        val totalPasses = passes.coerceIn(1, 3)

        var work = pruned.toList()
        repeat(totalPasses) {
            val nextWork = work.toMutableList()
            for (i in 1 until work.lastIndex) {
                val pPrev = work[i - 1]
                val pCurr = work[i]
                val pNext = work[i + 1]

                val v1x = (pCurr.x - pPrev.x) * width
                val v1y = (pCurr.y - pPrev.y) * height
                val v2x = (pNext.x - pCurr.x) * width
                val v2y = (pNext.y - pCurr.y) * height
                val l1 = hypot(v1x, v1y)
                val l2 = hypot(v2x, v2y)
                if (l1 <= 0.1f || l2 <= 0.1f) continue

                val cosAngle = ((v1x * v2x + v1y * v2y) / (l1 * l2)).coerceIn(-1f, 1f)
                // Actively round sharp directional bends into smooth arcs instead of locking corners
                val bendBoost = when {
                    cosAngle < 0.25f -> 0.18f
                    cosAngle < 0.65f -> ((0.65f - cosAngle) / 0.40f) * 0.14f
                    else -> 0f
                }
                val weight = (effectiveStrength + bendBoost).coerceIn(0.20f, 0.76f)
                val targetX = (pPrev.x + pNext.x) * 0.5f
                val targetY = (pPrev.y + pNext.y) * 0.5f
                nextWork[i] = pCurr.copy(
                    x = pCurr.x + (targetX - pCurr.x) * weight,
                    y = pCurr.y + (targetY - pCurr.y) * weight
                )
            }
            work = nextWork
        }

        // Preserve exact initial touch-down and final lift-off positions
        return work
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

    /**
     * Always constructs a globally smooth, C1-continuous quadratic Bezier path from start to end
     * (never falling back to sharp angular polyline segments when smoothing is 0).
     */
    private fun drawSmoothPath(
        canvas: Canvas,
        width: Float,
        height: Float,
        points: List<DrawingPoint>,
        smoothing: Float,
        paint: Paint
    ) {
        if (points.isEmpty()) return
        val path = Path()
        val first = points[0]
        path.moveTo(first.x * width, first.y * height)
        when (points.size) {
            1 -> return
            2 -> path.lineTo(points[1].x * width, points[1].y * height)
            3 -> path.quadTo(
                points[1].x * width,
                points[1].y * height,
                points[2].x * width,
                points[2].y * height
            )
            else -> {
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
        }
        canvas.drawPath(path, paint)
    }

    /**
     * Samples the exact quadratic midpoint Bezier curve used by [drawSmoothPath] into evenly spaced
     * interleaved `[x0, y0, x1, y1, ...]` pixel coordinates so tapered/textured brushes follow the
     * same smooth rounded geometry in every direction with pinned start and end points.
     */
    private fun sampleSmoothCurve(
        points: List<DrawingPoint>,
        width: Float,
        height: Float,
        maxSubStep: Float
    ): FloatArray {
        if (points.isEmpty()) return FloatArray(0)
        val stepPx = maxSubStep.coerceAtLeast(1.5f)
        val out = ArrayList<Float>(points.size * 6)
        fun emit(x: Float, y: Float) {
            out.add(x)
            out.add(y)
        }
        fun emitLine(x0: Float, y0: Float, x1: Float, y1: Float) {
            val len = hypot(x1 - x0, y1 - y0)
            val steps = (len / stepPx).toInt().coerceAtLeast(1)
            for (s in 1..steps) {
                val t = s.toFloat() / steps.toFloat()
                emit(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
            }
        }
        fun emitQuad(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float) {
            val approxLen = hypot(cx - x0, cy - y0) + hypot(x1 - cx, y1 - cy)
            val steps = (approxLen / stepPx).toInt().coerceAtLeast(1)
            for (s in 1..steps) {
                val t = s.toFloat() / steps.toFloat()
                val mt = 1f - t
                emit(
                    mt * mt * x0 + 2f * mt * t * cx + t * t * x1,
                    mt * mt * y0 + 2f * mt * t * cy + t * t * y1
                )
            }
        }

        val x0 = points[0].x * width
        val y0 = points[0].y * height
        emit(x0, y0)
        when (points.size) {
            1 -> Unit
            2 -> emitLine(x0, y0, points[1].x * width, points[1].y * height)
            3 -> emitQuad(
                x0, y0,
                points[1].x * width, points[1].y * height,
                points[2].x * width, points[2].y * height
            )
            else -> {
                var sx = x0
                var sy = y0
                for (i in 1 until points.size - 1) {
                    val cx = points[i].x * width
                    val cy = points[i].y * height
                    val ex = ((points[i].x + points[i + 1].x) * 0.5f) * width
                    val ey = ((points[i].y + points[i + 1].y) * 0.5f) * height
                    emitQuad(sx, sy, cx, cy, ex, ey)
                    sx = ex
                    sy = ey
                }
                val last = points.last()
                emitLine(sx, sy, last.x * width, last.y * height)
            }
        }
        return FloatArray(out.size) { out[it] }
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
