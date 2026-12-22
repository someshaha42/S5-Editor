package com.example.features.editor

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Hardware-accelerated native Canvas renderer for [LayerMaskData]:
 *  - Masks layer content using saveLayer + PorterDuff DST_IN / DST_OUT
 *  - Smooth edge feathering for all 5 mask shapes
 *  - Invert support for all 5 mask shapes
 *  - Crisp border stroke overlay for Round Square, Circle, and Oval
 */
object LayerMaskRenderer {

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
        val diag = hypot(width, height)
        val featherPx = (mask.feather.coerceIn(0f, 1f) * min(width, height) * 0.28f)

        val layerSave = canvas.saveLayer(0f, 0f, width, height, null)
        drawLayerContent()

        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(
                if (mask.inverted) PorterDuff.Mode.DST_OUT else PorterDuff.Mode.DST_IN
            )
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
        }

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(mask.rotationDeg)

        when (mask.shape) {
            LayerMaskShape.SPLIT -> {
                val halfSpan = featherPx.coerceAtLeast(0.75f)
                // Keeps top half (y <= 0) when not inverted; bottom half when inverted
                maskPaint.shader = LinearGradient(
                    0f, -halfSpan,
                    0f, halfSpan,
                    intArrayOf(
                        android.graphics.Color.WHITE,
                        android.graphics.Color.TRANSPARENT
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
            }

            LayerMaskShape.MIRROR -> {
                val halfBand = (mask.heightFrac.coerceIn(0.04f, 1.8f) * height * 0.5f)
                val edgeFeather = featherPx.coerceAtLeast(0.75f)
                val topOuter = -halfBand - edgeFeather
                val topInner = (-halfBand + edgeFeather).coerceAtMost(0f)
                val botInner = (halfBand - edgeFeather).coerceAtLeast(0f)
                val botOuter = halfBand + edgeFeather
                val totalSpan = (botOuter - topOuter).coerceAtLeast(1f)
                val p1 = ((topInner - topOuter) / totalSpan).coerceIn(0.01f, 0.49f)
                val p2 = ((botInner - topOuter) / totalSpan).coerceIn(0.51f, 0.99f)

                maskPaint.shader = LinearGradient(
                    0f, topOuter,
                    0f, botOuter,
                    intArrayOf(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.WHITE,
                        android.graphics.Color.WHITE,
                        android.graphics.Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, p1, p2, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
            }

            LayerMaskShape.ROUND_SQUARE,
            LayerMaskShape.CIRCLE,
            LayerMaskShape.OVAL -> {
                val shapePath = buildShapePath(width, height, mask)
                if (featherPx > 0.75f) {
                    runCatching {
                        maskPaint.maskFilter = BlurMaskFilter(featherPx, BlurMaskFilter.Blur.NORMAL)
                    }
                }
                canvas.drawPath(shapePath, maskPaint)
            }

            LayerMaskShape.NONE -> Unit
        }

        canvas.restore()
        canvas.restoreToCount(layerSave)

        // Crisp colored border stroke rendered cleanly after restoring the mask layer
        if (mask.shape.supportsBorder && mask.borderWidth > 0.5f) {
            val borderStrokePx = (mask.borderWidth.coerceIn(0f, 100f) / 100f) * 28f * density
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mask.borderColorArgb.toInt()
                style = Paint.Style.STROKE
                strokeWidth = borderStrokePx
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            val shapePath = buildShapePath(width, height, mask)
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(mask.rotationDeg)
            canvas.drawPath(shapePath, borderPaint)
            canvas.restore()
        }
    }

    /**
     * Builds the centered local mask shape path (relative to mask center `(0, 0)`).
     * Shared by both rendering and the on-canvas outline overlay so borders stay pixel-aligned.
     */
    fun buildShapePath(width: Float, height: Float, mask: LayerMaskData): Path {
        val path = Path()
        when (mask.shape) {
            LayerMaskShape.ROUND_SQUARE -> {
                val rx = (mask.widthFrac.coerceIn(0.05f, 2.0f) * width * 0.5f)
                val ry = (mask.heightFrac.coerceIn(0.05f, 2.0f) * height * 0.5f)
                val cr = min(rx, ry) * mask.cornerRadiusFrac.coerceIn(0f, 1f)
                path.addRoundRect(RectF(-rx, -ry, rx, ry), cr, cr, Path.Direction.CW)
            }
            LayerMaskShape.CIRCLE -> {
                val r = min(width, height) * mask.widthFrac.coerceIn(0.05f, 2.2f) * 0.5f
                path.addCircle(0f, 0f, r, Path.Direction.CW)
            }
            LayerMaskShape.OVAL -> {
                val rx = (mask.widthFrac.coerceIn(0.05f, 2.0f) * width * 0.5f)
                val ry = (mask.heightFrac.coerceIn(0.05f, 2.0f) * height * 0.5f)
                path.addOval(RectF(-rx, -ry, rx, ry), Path.Direction.CW)
            }
            else -> Unit
        }
        return path
    }
}
