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
import kotlin.math.hypot
import kotlin.math.min

/**
 * Hardware-accelerated native Canvas renderer for [LayerMaskData]:
 *  - Masks layer content using saveLayer + PorterDuff DST_IN / DST_OUT
 *  - Smooth universal Fade/Feather edge softness for all 5 mask shapes
 *  - Invert support for all 5 mask shapes
 *  - Exact shape geometry:
 *      - SPLIT: linear half-plane
 *      - MIRROR: parallel horizontal band
 *      - ROUND_SQUARE: crisp rectangle (cornerRadiusFrac respected)
 *      - CIRCLE: true circle by default; independent horizontal/vertical proportion via widthFrac/heightFrac
 *      - OVAL: stadium with two completely straight parallel sides and two independently curved ends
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
                // Uses minDim for both axes so widthFrac == heightFrac draws a true circle,
                // while the Horizontal/Vertical shape handles smoothly adjust aspect proportion.
                val rx = minDim * mask.widthFrac.coerceIn(0.06f, 2.4f) * 0.5f
                val ry = minDim * mask.heightFrac.coerceIn(0.06f, 2.4f) * 0.5f
                path.addOval(RectF(-rx, -ry, rx, ry), Path.Direction.CW)
            }

            LayerMaskShape.OVAL -> {
                val rx = mask.widthFrac.coerceIn(0.08f, 2.4f) * width * 0.5f
                val ry = mask.heightFrac.coerceIn(0.05f, 2.0f) * height * 0.5f
                buildStadiumPath(
                    path = path,
                    rx = rx,
                    ry = ry,
                    leftCurvature = mask.leftEndCurvature.coerceIn(0f, 1f),
                    rightCurvature = mask.rightEndCurvature.coerceIn(0f, 1f)
                )
            }

            else -> Unit
        }
        return path
    }

    /**
     * Constructs an exact stadium shape with:
     *  - Two completely straight parallel sides along y = -ry and y = +ry
     *  - Left curved end controlled independently by [leftCurvature] in [0, 1]
     *  - Right curved end controlled independently by [rightCurvature] in [0, 1]
     */
    fun buildStadiumPath(
        path: Path,
        rx: Float,
        ry: Float,
        leftCurvature: Float,
        rightCurvature: Float
    ) {
        val maxEndR = min(rx, ry).coerceAtLeast(0.5f)
        var rL = maxEndR * leftCurvature.coerceIn(0f, 1f)
        var rR = maxEndR * rightCurvature.coerceIn(0f, 1f)
        val totalEnd = rL + rR
        if (totalEnd > rx * 2f && totalEnd > 0f) {
            val scale = (rx * 2f) / totalEnd
            rL *= scale
            rR *= scale
        }

        // Start on the straight top parallel side
        path.moveTo(-rx + rL, -ry)
        // Completely straight top parallel side
        path.lineTo(rx - rR, -ry)

        // Right curved end (0 = flat vertical edge, 1 = full smooth semicircular end)
        if (rR > 0.5f) {
            path.arcTo(RectF(rx - 2f * rR, -ry, rx, -ry + 2f * rR), -90f, 90f)
            if (rR < ry - 0.5f) {
                path.lineTo(rx, ry - rR)
            }
            path.arcTo(RectF(rx - 2f * rR, ry - 2f * rR, rx, ry), 0f, 90f)
        } else {
            path.lineTo(rx, ry)
        }

        // Completely straight bottom parallel side
        path.lineTo(-rx + rL, ry)

        // Left curved end (0 = flat vertical edge, 1 = full smooth semicircular end)
        if (rL > 0.5f) {
            path.arcTo(RectF(-rx, ry - 2f * rL, -rx + 2f * rL, ry), 90f, 90f)
            if (rL < ry - 0.5f) {
                path.lineTo(-rx, -ry + rL)
            }
            path.arcTo(RectF(-rx, -ry, -rx + 2f * rL, -ry + 2f * rL), 180f, 90f)
        } else {
            path.lineTo(-rx, -ry)
        }

        path.close()
    }
}
