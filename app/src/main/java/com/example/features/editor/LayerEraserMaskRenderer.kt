package com.example.features.editor

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import com.example.core.model.EraserMaskData
import com.example.core.model.MaskStroke
import com.example.core.model.MaskStrokePoint
import com.example.core.model.TransformState
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Hardware-accelerated renderer for the Drawing Mask / Cutout Eraser tool.
 * Supports ANY layer type (Video TextureView, Photo, Text, and Drawing):
 *  - Brush erase strokes punched transparently via `saveLayer` + `PorterDuff.Mode.DST_OUT`
 *    with full Size, Hardness (edge feathering), and Smoothness (path smoothing) support.
 *  - GPU AGSL [RenderEffect] color-key erase (API 33+) that removes the picked color
 *    transparently with smooth anti-aliased edges at 60fps on live Video, Photo, Text & Drawing.
 *  - Inverse transform mapping so erased cutouts stay locked to moved/zoomed/rotated layers.
 */
object LayerEraserMaskRenderer {

    private const val COLOR_ERASE_AGSL = """
        uniform shader content;
        uniform float3 targetRgb;
        uniform float tolerance;
        uniform float softness;

        half4 main(float2 coord) {
            half4 c = content.eval(coord);
            if (c.a <= 0.001) {
                return half4(0.0);
            }
            float3 unpremul = float3(c.rgb) / max(float(c.a), 0.001);
            float dist = distance(unpremul, targetRgb);
            float edgeLow = max(0.0, tolerance - softness);
            float edgeHigh = tolerance + softness;
            float keep = smoothstep(edgeLow, edgeHigh, dist);
            return half4(c.rgb * keep, c.a * keep);
        }
    """

    /**
     * Pure JVM-testable color erase alpha calculation matching [COLOR_ERASE_AGSL].
     * Returns `0f` (fully erased transparent) for exact matches and `1f` (kept opaque) outside tolerance.
     */
    fun computeColorEraseAlpha(
        pixelArgb: Int,
        targetColorArgb: Int,
        tolerance: Float = 0.22f,
        softness: Float = 0.06f
    ): Float {
        val pr = ((pixelArgb shr 16) and 0xFF) / 255f
        val pg = ((pixelArgb shr 8) and 0xFF) / 255f
        val pb = (pixelArgb and 0xFF) / 255f
        val tr = ((targetColorArgb shr 16) and 0xFF) / 255f
        val tg = ((targetColorArgb shr 8) and 0xFF) / 255f
        val tb = (targetColorArgb and 0xFF) / 255f
        val dr = pr - tr
        val dg = pg - tg
        val db = pb - tb
        val dist = kotlin.math.sqrt(dr * dr + dg * dg + db * db)
        val low = (tolerance - softness).coerceAtLeast(0f)
        val high = (tolerance + softness).coerceAtLeast(low + 1e-4f)
        val t = ((dist - low) / (high - low)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Creates a GPU [RenderEffect] that transparently erases pixels matching [targetColorArgb]
     * on API 33+ (works on live Video TextureView, Photo, Text, and Drawing layers).
     */
    fun createColorEraseRenderEffect(
        targetColorArgb: Long?,
        tolerance: Float = 0.22f
    ): RenderEffect? {
        if (targetColorArgb == null) return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val c = targetColorArgb.toInt()
            val shader = RuntimeShader(COLOR_ERASE_AGSL)
            shader.setFloatUniform(
                "targetRgb",
                Color.red(c) / 255f,
                Color.green(c) / 255f,
                Color.blue(c) / 255f
            )
            val safeTol = tolerance.coerceIn(0.05f, 0.85f)
            shader.setFloatUniform("tolerance", safeTol)
            shader.setFloatUniform("softness", (safeTol * 0.28f).coerceIn(0.02f, 0.12f))
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        }.getOrNull()
    }

    /**
     * Returns true if [mask] has any active brush strokes or target erase color to apply.
     */
    fun hasActiveEffect(mask: EraserMaskData?, activeStroke: MaskStroke? = null): Boolean {
        if (activeStroke != null && activeStroke.points.isNotEmpty()) return true
        if (mask == null || !mask.enabled) return false
        return mask.strokes.isNotEmpty() || mask.colorEraseArgb != null
    }

    /**
     * Returns true if [mask] has active brush strokes to punch out with `DST_OUT`.
     */
    fun hasBrushStrokes(mask: EraserMaskData?, activeStroke: MaskStroke? = null): Boolean {
        if (activeStroke != null && activeStroke.points.isNotEmpty()) return true
        if (mask == null || !mask.enabled) return false
        return mask.strokes.isNotEmpty()
    }

    /**
     * Draws [drawLayerContent] inside an offscreen layer and erases all strokes from [eraserMask]
     * (plus an optional live [activeStroke]) transparently using `PorterDuff.Mode.DST_OUT`.
     */
    fun drawErasedContent(
        canvas: Canvas,
        width: Float,
        height: Float,
        eraserMask: EraserMaskData,
        activeStroke: MaskStroke? = null,
        density: Float = 1f,
        drawLayerContent: () -> Unit
    ) {
        val shouldApplyStrokes = hasBrushStrokes(eraserMask, activeStroke)
        if (!shouldApplyStrokes || width <= 1f || height <= 1f) {
            drawLayerContent()
            return
        }

        val saveCount = canvas.saveLayer(0f, 0f, width, height, null)
        drawLayerContent()

        if (eraserMask.enabled) {
            for (stroke in eraserMask.strokes) {
                renderMaskEraseStroke(canvas, width, height, stroke, density)
            }
        }
        if (activeStroke != null) {
            renderMaskEraseStroke(canvas, width, height, activeStroke, density)
        }

        canvas.restoreToCount(saveCount)
    }

    /**
     * Maps a normalized canvas-frame point `(normX, normY)` into the target layer's local
     * normalized space by inverting translation, rotation, scale, and flip around layer center.
     * Guarantees erased holes stay glued to the object even when moved, zoomed, or rotated.
     */
    fun screenNormToLayerLocalNorm(
        normX: Float,
        normY: Float,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        transform: TransformState
    ): MaskStrokePoint {
        val w = canvasWidthPx.coerceAtLeast(1f)
        val h = canvasHeightPx.coerceAtLeast(1f)
        val cx = w * 0.5f
        val cy = h * 0.5f

        var px = normX * w - cx - transform.positionX
        var py = normY * h - cy - transform.positionY

        // Inverse Z rotation
        val rad = -Math.toRadians(transform.rotationDeg.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val rx = px * cosR - py * sinR
        val ry = px * sinR + py * cosR

        // Inverse scale + zScale + flip
        val zScale = (1f + transform.positionZ / 1000f).coerceIn(0.15f, 4.0f)
        val sx = (transform.scaleX * zScale * (if (transform.flipX) -1f else 1f)).let {
            if (kotlin.math.abs(it) < 0.01f) if (it < 0f) -0.01f else 0.01f else it
        }
        val sy = (transform.scaleY * zScale * (if (transform.flipY) -1f else 1f)).let {
            if (kotlin.math.abs(it) < 0.01f) if (it < 0f) -0.01f else 0.01f else it
        }

        val lx = rx / sx + cx
        val ly = ry / sy + cy
        return MaskStrokePoint(
            x = (lx / w).coerceIn(-0.5f, 1.5f),
            y = (ly / h).coerceIn(-0.5f, 1.5f)
        )
    }

    /** Smooths a stroke polyline using iterative Chaikin/moving-average smoothing proportional to [smoothing]. */
    fun smoothPoints(points: List<MaskStrokePoint>, smoothing: Float): List<MaskStrokePoint> {
        val s = smoothing.coerceIn(0f, 1f)
        if (points.size < 3 || s <= 0.04f) return points
        val passes = (1 + (s * 4f).toInt()).coerceIn(1, 5)
        val weight = 0.2f + s * 0.45f
        var current = points
        repeat(passes) {
            val next = ArrayList<MaskStrokePoint>(current.size)
            next.add(current.first())
            for (i in 1 until current.lastIndex) {
                val p0 = current[i - 1]
                val p1 = current[i]
                val p2 = current[i + 1]
                val avgX = (p0.x + p2.x) * 0.5f
                val avgY = (p0.y + p2.y) * 0.5f
                next.add(
                    MaskStrokePoint(
                        x = p1.x + (avgX - p1.x) * weight,
                        y = p1.y + (avgY - p1.y) * weight
                    )
                )
            }
            next.add(current.last())
            current = next
        }
        return current
    }

    private fun renderMaskEraseStroke(
        canvas: Canvas,
        width: Float,
        height: Float,
        stroke: MaskStroke,
        density: Float
    ) {
        if (stroke.points.isEmpty()) return
        val baseWidth = (stroke.brushSize * 0.48f * density).coerceAtLeast(3f)
        val mode = if (stroke.isRestore) PorterDuff.Mode.SRC_OVER else PorterDuff.Mode.DST_OUT
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            xfermode = PorterDuffXfermode(mode)
            color = Color.argb((stroke.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255), 0, 0, 0)
            strokeWidth = baseWidth
            val h = stroke.hardness.coerceIn(0f, 1f)
            if (h < 0.96f) {
                val blurRadius = ((1f - h) * baseWidth * 0.65f).coerceAtLeast(0.8f)
                runCatching { maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL) }
            }
        }

        val pts = smoothPoints(stroke.points, stroke.smoothing)
        if (pts.size == 1) {
            val pt = pts[0]
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pt.x * width, pt.y * height, baseWidth * 0.5f, paint)
            return
        }

        val path = Path()
        val p0 = pts[0]
        path.moveTo(p0.x * width, p0.y * height)
        for (i in 1 until pts.size) {
            val prev = pts[i - 1]
            val cur = pts[i]
            val midX = (prev.x + cur.x) * 0.5f * width
            val midY = (prev.y + cur.y) * 0.5f * height
            path.quadTo(prev.x * width, prev.y * height, midX, midY)
        }
        val last = pts.last()
        path.lineTo(last.x * width, last.y * height)

        // Ensure tiny taps still punch a crisp dot
        val totalSpan = hypot((last.x - p0.x) * width, (last.y - p0.y) * height)
        if (totalSpan < 1f && pts.size == 2) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(p0.x * width, p0.y * height, baseWidth * 0.5f, paint)
        } else {
            canvas.drawPath(path, paint)
        }
    }
}
