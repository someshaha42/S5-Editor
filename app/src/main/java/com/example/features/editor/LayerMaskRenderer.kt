package com.example.features.editor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Hardware-accelerated native Canvas renderer for [LayerMaskData] supporting:
 *  - SPLIT:        LinearGradient (100% hardware Skia — smooth 0..100% fade)
 *  - MIRROR:       4-stop LinearGradient (100% hardware Skia — smooth 0..100% fade)
 *  - CIRCLE:       True perfect circle with RadialGradient (100% hardware Skia — smooth 0..100% fade)
 *  - ROUND_SQUARE: Vector path when sharp; CPU-Skia soft alpha Bitmap with BlurMaskFilter when faded
 *                  (bypasses Android hardware Canvas BlurMaskFilter + DST_IN/DST_OUT bugs completely!)
 *
 * Supports Invert (`DST_OUT` vs `DST_IN`) on all 4 shapes cleanly.
 */
object LayerMaskRenderer {

    private data class RectMaskCacheKey(
        val bw: Int,
        val bh: Int,
        val centerX: Float,
        val centerY: Float,
        val widthFrac: Float,
        val heightFrac: Float,
        val rotationDeg: Float,
        val cornerRadiusFrac: Float,
        val feather: Float
    )

    private var cachedRectKey: RectMaskCacheKey? = null
    private var cachedRectBitmap: Bitmap? = null

    private const val OPAQUE_WHITE = 0xFFFFFFFF.toInt()
    private const val TRANSPARENT_WHITE = 0x00FFFFFF

    fun drawMaskedContent(
        canvas: Canvas,
        width: Float,
        height: Float,
        mask: LayerMaskData,
        density: Float,
        drawLayerContent: () -> Unit
    ) {
        if (mask.shape == LayerMaskShape.NONE || width <= 1f || height <= 1f) {
            drawLayerContent()
            return
        }

        val cx = mask.centerX * width
        val cy = mask.centerY * height
        val minDim = min(width, height)
        val diag = hypot(width, height)
        val featherNorm = mask.feather.coerceIn(0f, 1f)
        // Generous full-range fade span so 0..100% is unmistakably smooth on every tool
        val featherPx = featherNorm * minDim * 0.45f

        val layerSave = canvas.saveLayer(0f, 0f, width, height, null)
        drawLayerContent()

        val xferMode = if (mask.inverted) PorterDuff.Mode.DST_OUT else PorterDuff.Mode.DST_IN
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(xferMode)
            color = OPAQUE_WHITE
            style = Paint.Style.FILL
        }

        when (mask.shape) {
            LayerMaskShape.SPLIT -> {
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(mask.rotationDeg)
                if (featherNorm <= 0.005f) {
                    canvas.drawRect(-diag, -diag, diag, 0f, maskPaint)
                } else {
                    val halfSpan = featherPx.coerceAtLeast(1f)
                    maskPaint.shader = LinearGradient(
                        0f, -halfSpan,
                        0f, halfSpan,
                        intArrayOf(OPAQUE_WHITE, TRANSPARENT_WHITE),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
                }
                canvas.restore()
            }

            LayerMaskShape.MIRROR -> {
                val halfBand = mask.heightFrac.coerceIn(0.04f, 1.8f) * height * 0.5f
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(mask.rotationDeg)
                if (featherNorm <= 0.005f) {
                    canvas.drawRect(-diag, -halfBand, diag, halfBand, maskPaint)
                } else {
                    val edgeFeather = featherPx.coerceAtLeast(1f)
                    val topOuter = -halfBand - edgeFeather
                    val topInner = (-halfBand + edgeFeather).coerceAtMost(0f)
                    val botInner = (halfBand - edgeFeather).coerceAtLeast(0f)
                    val botOuter = halfBand + edgeFeather
                    val totalSpan = (botOuter - topOuter).coerceAtLeast(1f)
                    val p1 = ((topInner - topOuter) / totalSpan).coerceIn(0.001f, 0.495f)
                    val p2 = ((botInner - topOuter) / totalSpan).coerceIn(0.505f, 0.999f)

                    maskPaint.shader = LinearGradient(
                        0f, topOuter,
                        0f, botOuter,
                        intArrayOf(TRANSPARENT_WHITE, OPAQUE_WHITE, OPAQUE_WHITE, TRANSPARENT_WHITE),
                        floatArrayOf(0f, p1, p2, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
                }
                canvas.restore()
            }

            LayerMaskShape.CIRCLE -> {
                val baseRadius = minDim * mask.widthFrac.coerceIn(0.06f, 2.4f) * 0.5f
                val sx = mask.circleSquashX.coerceIn(0.04f, 1.0f)
                val sy = mask.circleSquashY.coerceIn(0.04f, 1.0f)
                val rx = baseRadius * sx
                val ry = baseRadius * sy
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(mask.rotationDeg)
                if (featherNorm <= 0.005f) {
                    canvas.drawOval(RectF(-rx, -ry, rx, ry), maskPaint)
                } else {
                    // Scale a pure hardware RadialGradient by (sx, sy) so Fade matches the exact
                    // squished circle silhouette at 60/120fps with zero BlurMaskFilter bugs.
                    canvas.scale(sx, sy)
                    val softSpread = featherPx * 0.95f
                    val innerR = (baseRadius - softSpread).coerceAtLeast(0f)
                    val outerR = (baseRadius + softSpread).coerceAtLeast(1f)
                    val innerStop = (innerR / outerR).coerceIn(0f, 0.992f)
                    maskPaint.shader = RadialGradient(
                        0f, 0f,
                        outerR,
                        intArrayOf(OPAQUE_WHITE, OPAQUE_WHITE, TRANSPARENT_WHITE),
                        floatArrayOf(0f, innerStop, 1f),
                        Shader.TileMode.CLAMP
                    )
                    val unscaledDiag = diag / min(sx, sy).coerceAtLeast(0.04f)
                    canvas.drawRect(-unscaledDiag, -unscaledDiag, unscaledDiag, unscaledDiag, maskPaint)
                }
                canvas.restore()
            }

            LayerMaskShape.ROUND_SQUARE -> {
                if (featherNorm <= 0.005f) {
                    val shapePath = buildShapePath(width, height, mask)
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(mask.rotationDeg)
                    canvas.drawPath(shapePath, maskPaint)
                    canvas.restore()
                } else {
                    // Render Gaussian blur into a compact CPU-Skia ARGB_8888 bitmap so Fade ALWAYS works
                    // cleanly on hardware-accelerated Compose layers (no silent BlurMaskFilter drop!).
                    val softBitmap = getOrCreateBlurredRectMask(width, height, mask, featherPx)
                    maskPaint.isFilterBitmap = true
                    canvas.drawBitmap(
                        softBitmap,
                        null,
                        RectF(0f, 0f, width, height),
                        maskPaint
                    )
                }
            }

            LayerMaskShape.NONE -> Unit
        }

        canvas.restoreToCount(layerSave)
    }

    @Synchronized
    private fun getOrCreateBlurredRectMask(
        width: Float,
        height: Float,
        mask: LayerMaskData,
        featherPx: Float
    ): Bitmap {
        val maxSide = max(width, height).coerceAtLeast(1f)
        val scale = (256f / maxSide).coerceAtMost(1f)
        val bw = (width * scale).roundToInt().coerceIn(8, 256)
        val bh = (height * scale).roundToInt().coerceIn(8, 256)

        val key = RectMaskCacheKey(
            bw = bw,
            bh = bh,
            centerX = mask.centerX,
            centerY = mask.centerY,
            widthFrac = mask.widthFrac,
            heightFrac = mask.heightFrac,
            rotationDeg = mask.rotationDeg,
            cornerRadiusFrac = mask.cornerRadiusFrac,
            feather = mask.feather.coerceIn(0f, 1f)
        )
        val existing = cachedRectBitmap
        if (existing != null && !existing.isRecycled && cachedRectKey == key) {
            return existing
        }

        val bitmap = if (existing != null && !existing.isRecycled && existing.width == bw && existing.height == bh) {
            existing
        } else {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        }
        bitmap.eraseColor(0)

        val swCanvas = Canvas(bitmap)
        val rx = mask.widthFrac.coerceIn(0.06f, 2.4f) * bw * 0.5f
        val ry = mask.heightFrac.coerceIn(0.06f, 2.4f) * bh * 0.5f
        val cr = min(rx, ry) * mask.cornerRadiusFrac.coerceIn(0f, 1f)
        val scaledBlur = (featherPx * scale * 0.85f).coerceAtLeast(0.5f)

        val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = OPAQUE_WHITE
            style = Paint.Style.FILL
            maskFilter = BlurMaskFilter(scaledBlur, BlurMaskFilter.Blur.NORMAL)
        }

        swCanvas.save()
        swCanvas.translate(mask.centerX * bw, mask.centerY * bh)
        swCanvas.rotate(mask.rotationDeg)
        swCanvas.drawRoundRect(RectF(-rx, -ry, rx, ry), cr, cr, blurPaint)
        swCanvas.restore()

        cachedRectKey = key
        cachedRectBitmap = bitmap
        return bitmap
    }

    /**
     * Builds the centered local mask shape path (relative to mask center `(0, 0)`).
     * Shared by both rendering and the floating on-canvas outline overlay.
     */
    fun buildShapePath(width: Float, height: Float, mask: LayerMaskData): Path {
        val path = Path()
        val minDim = min(width, height)
        when (mask.shape) {
            LayerMaskShape.ROUND_SQUARE -> {
                val rx = mask.widthFrac.coerceIn(0.06f, 2.4f) * width * 0.5f
                val ry = mask.heightFrac.coerceIn(0.06f, 2.4f) * height * 0.5f
                val cr = min(rx, ry) * mask.cornerRadiusFrac.coerceIn(0f, 1f)
                path.addRoundRect(RectF(-rx, -ry, rx, ry), cr, cr, Path.Direction.CW)
            }

            LayerMaskShape.CIRCLE -> {
                val baseR = minDim * mask.widthFrac.coerceIn(0.06f, 2.4f) * 0.5f
                val rx = baseR * mask.circleSquashX.coerceIn(0.04f, 1.0f)
                val ry = baseR * mask.circleSquashY.coerceIn(0.04f, 1.0f)
                path.addOval(RectF(-rx, -ry, rx, ry), Path.Direction.CW)
            }

            else -> Unit
        }
        return path
    }
}
