package com.example.features.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
import com.example.core.service.MaskGestureService
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Hardware-accelerated native Canvas renderer for [LayerMaskData]:
 *
 * CRITICAL DST_IN / DST_OUT RULE:
 *  Every single shape and feather level (INCLUDING feather == 0f!) ALWAYS draws across
 *  the FULL layer area `(-diag, -diag, diag, diag)` (or full-layer `(0..w, 0..h)` Bitmap).
 *  Drawing only a partial oval/path/rect with `DST_IN` causes Android hardware Skia to
 *  leave pixels outside the draw bounds untouched (making the entire unmasked image pop
 *  back open when Fade hits 0!).
 *
 * Progressive Fade Curve (`feather` in `0f..1f`):
 *  - `0.00`:       Razor-crisp cutout hugging the green mask boundary (0% outside).
 *  - `0.01..0.70`: Smooth expanding Gaussian-like fade band hugging the mask boundary.
 *  - `0.70..1.00`: Outer distance continues expanding while outer opacity smoothly lifts
 *                  from 0% -> faintly visible -> 100% full image visible.
 */
object LayerMaskRenderer {

    data class FadeParams(
        val featherPx: Float,
        val outerFloorAlpha: Float
    )

    fun computeFadeParams(feather: Float, width: Float, height: Float): FadeParams {
        val f = feather.coerceIn(0f, 1f)
        if (f <= 0.004f) return FadeParams(featherPx = 0f, outerFloorAlpha = 0f)
        val minDim = min(width, height).coerceAtLeast(1f)
        val maxDim = max(width, height).coerceAtLeast(1f)
        // Smooth progressive distance: tight localized halo near 0..0.4, wider dreamy fade toward 1.0
        val baseDist = f * 0.28f * minDim
        val extendedDist = (f * f) * 0.62f * maxDim
        val featherPx = baseDist + extendedDist
        // Beyond 0.68, gently fade in the outer image so reaching 1.0 reveals the full object cleanly
        val floorAlpha = if (f <= 0.68f) {
            0f
        } else {
            val t = ((f - 0.68f) / 0.32f).coerceIn(0f, 1f)
            t * t * (3f - 2f * t)
        }
        return FadeParams(featherPx = featherPx, outerFloorAlpha = floorAlpha)
    }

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
    private var cachedRectPixels: IntArray = IntArray(0)

    /**
     * Exact outward-only rounded-rectangle fade alpha:
     *  - Strictly INSIDE or ON the rounded rectangle (`distOutside <= 0`): ALWAYS `1f`
     *    (100% solid in normal DST_IN mode; 100% empty cutout in inverted DST_OUT mode).
     *  - Strictly OUTSIDE (`0 < distOutside < featherDist`): smooth cubic ease down to
     *    [outerFloorAlpha] matching the dashed green preview ring.
     *  - Beyond `featherDist`: [outerFloorAlpha].
     */
    internal fun computeRoundRectFadeAlpha(
        localX: Float,
        localY: Float,
        rx: Float,
        ry: Float,
        cr: Float,
        featherDist: Float,
        outerFloorAlpha: Float
    ): Float {
        val safeCr = cr.coerceIn(0f, min(rx, ry).coerceAtLeast(0f))
        val qx = abs(localX) - (rx - safeCr)
        val qy = abs(localY) - (ry - safeCr)
        val outX = if (qx > 0f) qx else 0f
        val outY = if (qy > 0f) qy else 0f
        val distOutside = hypot(outX, outY) + min(max(qx, qy), 0f) - safeCr
        if (distOutside <= 0f) return 1f
        if (featherDist <= 0.001f || distOutside >= featherDist) return outerFloorAlpha
        val t = (distOutside / featherDist).coerceIn(0f, 1f)
        val smooth = 1f - (t * t * (3f - 2f * t))
        return outerFloorAlpha + (1f - outerFloorAlpha) * smooth
    }

    private fun whiteWithAlpha(alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return Color.argb(a, 255, 255, 255)
    }

    private fun lerpAlpha(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun drawMaskedContent(
        canvas: Canvas,
        width: Float,
        height: Float,
        mask: LayerMaskData,
        density: Float,
        drawLayerContent: () -> Unit
    ) {
        val sequence = mask.effectiveMasks()
        if (sequence.isEmpty() || width <= 1f || height <= 1f) {
            drawLayerContent()
            return
        }
        drawMaskedSequence(
            canvas = canvas,
            width = width,
            height = height,
            masks = sequence,
            index = sequence.lastIndex,
            density = density,
            drawLayerContent = drawLayerContent
        )
    }

    private fun drawMaskedSequence(
        canvas: Canvas,
        width: Float,
        height: Float,
        masks: List<LayerMaskData>,
        index: Int,
        density: Float,
        drawLayerContent: () -> Unit
    ) {
        if (index < 0) {
            drawLayerContent()
            return
        }
        drawSingleMask(
            canvas = canvas,
            width = width,
            height = height,
            mask = masks[index],
            density = density
        ) {
            drawMaskedSequence(
                canvas = canvas,
                width = width,
                height = height,
                masks = masks,
                index = index - 1,
                density = density,
                drawLayerContent = drawLayerContent
            )
        }
    }

    private fun drawSingleMask(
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
        val fadeParams = computeFadeParams(featherNorm, width, height)
        val featherPx = fadeParams.featherPx
        val floorA = fadeParams.outerFloorAlpha

        val cOpaque = whiteWithAlpha(1f)
        val c84 = whiteWithAlpha(lerpAlpha(floorA, 1f, 0.84f))
        val c50 = whiteWithAlpha(lerpAlpha(floorA, 1f, 0.50f))
        val c16 = whiteWithAlpha(lerpAlpha(floorA, 1f, 0.16f))
        val cOuter = whiteWithAlpha(floorA)

        val layerSave = canvas.saveLayer(0f, 0f, width, height, null)
        drawLayerContent()

        val xferMode = if (mask.inverted) PorterDuff.Mode.DST_OUT else PorterDuff.Mode.DST_IN
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(xferMode)
            color = cOpaque
            style = Paint.Style.FILL
        }

        when (mask.shape) {
            LayerMaskShape.SPLIT -> {
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(mask.rotationDeg)
                if (featherPx <= 0.5f) {
                    // Full-layer sharp shader so pixels outside the split NEVER leak under DST_IN!
                    maskPaint.shader = LinearGradient(
                        0f, -0.5f,
                        0f, 0.5f,
                        intArrayOf(cOpaque, whiteWithAlpha(0f)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    val innerY = -featherPx * 0.25f
                    val outerY = featherPx
                    maskPaint.shader = LinearGradient(
                        0f, innerY,
                        0f, outerY,
                        intArrayOf(cOpaque, c84, c50, c16, cOuter),
                        floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
                canvas.restore()
            }

            LayerMaskShape.MIRROR -> {
                val safeFrac = mask.heightFrac.coerceIn(0f, 1.8f)
                val halfBand = safeFrac * height * 0.5f
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(mask.rotationDeg)
                if (safeFrac <= 0.004f) {
                    maskPaint.color = cOuter
                    canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
                } else {
                    val edgeFeather = if (featherPx <= 0.5f) 0.5f else featherPx
                    val innerOffset = (if (featherPx <= 0.5f) 0f else featherPx * 0.25f).coerceAtMost(halfBand * 0.85f)
                    val topOuter = -halfBand - edgeFeather
                    val topInner = -halfBand + innerOffset
                    val botInner = halfBand - innerOffset
                    val botOuter = halfBand + edgeFeather
                    val totalSpan = (botOuter - topOuter).coerceAtLeast(1f)
                    fun stopAt(y: Float): Float = ((y - topOuter) / totalSpan).coerceIn(0.001f, 0.999f)

                    val sTopOuter = 0f
                    val sTop25 = stopAt(topOuter + (topInner - topOuter) * 0.25f)
                    val sTop50 = stopAt(topOuter + (topInner - topOuter) * 0.50f)
                    val sTop75 = stopAt(topOuter + (topInner - topOuter) * 0.75f)
                    val sTopInner = stopAt(topInner)
                    val sBotInner = stopAt(botInner).coerceAtLeast(sTopInner)
                    val sBot25 = stopAt(botInner + (botOuter - botInner) * 0.25f)
                    val sBot50 = stopAt(botInner + (botOuter - botInner) * 0.50f)
                    val sBot75 = stopAt(botInner + (botOuter - botInner) * 0.75f)
                    val sBotOuter = 1f

                    maskPaint.shader = LinearGradient(
                        0f, topOuter,
                        0f, botOuter,
                        intArrayOf(
                            cOuter, c16, c50, c84, cOpaque,
                            cOpaque, c84, c50, c16, cOuter
                        ),
                        floatArrayOf(
                            sTopOuter, sTop25, sTop50, sTop75, sTopInner,
                            sBotInner, sBot25, sBot50, sBot75, sBotOuter
                        ),
                        Shader.TileMode.CLAMP
                    )
                    // Full-layer rect ALWAYS covers every pixel so zero leak occurs at feather == 0!
                    canvas.drawRect(-diag, -diag, diag, diag, maskPaint)
                }
                canvas.restore()
            }

            LayerMaskShape.CIRCLE -> {
                val baseRadius = (minDim * mask.widthFrac.coerceIn(0.06f, 2.4f) * 0.5f).coerceAtLeast(1f)
                val sx = mask.circleSquashX.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
                val sy = mask.circleSquashY.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(mask.rotationDeg)
                canvas.scale(sx, sy)

                // ALWAYS use a full-layer RadialGradient (even when feather == 0!) so Skia DST_IN
                // masks 100% of pixels outside the circle — zero sudden pop-open bug!
                if (featherPx <= 0.5f) {
                    val outerR = baseRadius + 0.75f
                    val innerStop = ((baseRadius - 0.5f) / outerR).coerceIn(0f, 0.999f)
                    maskPaint.shader = RadialGradient(
                        0f, 0f,
                        outerR,
                        intArrayOf(cOpaque, cOpaque, whiteWithAlpha(0f)),
                        floatArrayOf(0f, innerStop, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    val innerR = (baseRadius - featherPx * 0.25f).coerceAtLeast(0f)
                    val outerR = (baseRadius + featherPx).coerceAtLeast(1f)
                    val span = outerR - innerR
                    val s0 = (innerR / outerR).coerceIn(0f, 0.96f)
                    val s1 = ((innerR + span * 0.25f) / outerR).coerceIn(s0, 0.97f)
                    val s2 = ((innerR + span * 0.50f) / outerR).coerceIn(s1, 0.98f)
                    val s3 = ((innerR + span * 0.75f) / outerR).coerceIn(s2, 0.99f)
                    maskPaint.shader = RadialGradient(
                        0f, 0f,
                        outerR,
                        intArrayOf(cOpaque, cOpaque, c84, c50, c16, cOuter),
                        floatArrayOf(0f, s0, s1, s2, s3, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                val unscaledDiag = diag / min(sx, sy).coerceAtLeast(MaskGestureService.MIN_CIRCLE_SQUASH)
                canvas.drawRect(-unscaledDiag, -unscaledDiag, unscaledDiag, unscaledDiag, maskPaint)
                canvas.restore()
            }

            LayerMaskShape.ROUND_SQUARE -> {
                // ALWAYS draw a full-layer ARGB_8888 Bitmap so DST_IN/DST_OUT covers 100% of
                // (0..width, 0..height) — both crisp (feather == 0) and faded (0..1)!
                val maskBitmap = getOrCreateRectMaskBitmap(width, height, mask, featherPx, floorA)
                maskPaint.isFilterBitmap = true
                canvas.drawBitmap(
                    maskBitmap,
                    null,
                    RectF(0f, 0f, width, height),
                    maskPaint
                )
            }

            LayerMaskShape.NONE -> Unit
        }

        canvas.restoreToCount(layerSave)
    }

    @Synchronized
    private fun getOrCreateRectMaskBitmap(
        width: Float,
        height: Float,
        mask: LayerMaskData,
        featherPx: Float,
        floorAlpha: Float
    ): Bitmap {
        val isSharp = featherPx <= 0.5f
        val maxSide = max(width, height).coerceAtLeast(1f)
        val cap = if (isSharp) 512f else 256f
        val scale = (cap / maxSide).coerceAtMost(1f)
        val bw = (width * scale).roundToInt().coerceIn(8, cap.toInt())
        val bh = (height * scale).roundToInt().coerceIn(8, cap.toInt())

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
        val rx = mask.widthFrac.coerceIn(0.06f, 2.4f) * bw * 0.5f
        val ry = mask.heightFrac.coerceIn(0.06f, 2.4f) * bh * 0.5f
        val cr = min(rx, ry) * mask.cornerRadiusFrac.coerceIn(0f, 1f)

        if (isSharp) {
            // Crisp sharp cutout: strictly 100% solid inside, strictly 0% outside.
            bitmap.eraseColor(whiteWithAlpha(floorAlpha))
            val swCanvas = Canvas(bitmap)
            val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = whiteWithAlpha(1f)
                style = Paint.Style.FILL
            }
            swCanvas.save()
            swCanvas.translate(mask.centerX * bw, mask.centerY * bh)
            swCanvas.rotate(mask.rotationDeg)
            swCanvas.drawRoundRect(RectF(-rx, -ry, rx, ry), cr, cr, shapePaint)
            swCanvas.restore()
        } else {
            // Outward-only rounded-rect SDF fade:
            // Keeps every pixel INSIDE the green rectangle at 100% alpha (zero bleed/fade inside
            // for both normal DST_IN and inverted DST_OUT!), while smoothly fading strictly
            // OUTSIDE from 1.0 -> floorAlpha across featherScaled.
            val totalPixels = bw * bh
            val pixels = if (cachedRectPixels.size == totalPixels) {
                cachedRectPixels
            } else {
                IntArray(totalPixels).also { cachedRectPixels = it }
            }
            val cx = mask.centerX * bw
            val cy = mask.centerY * bh
            val featherScaled = (featherPx * scale).coerceAtLeast(1f)
            val rad = Math.toRadians(-mask.rotationDeg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            val innerRx = rx - cr
            val innerRy = ry - cr
            val floorByte = (floorAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
            val solidWhite = (255 shl 24) or 0x00FFFFFF
            val floorWhite = (floorByte shl 24) or 0x00FFFFFF
            val invFeather = 1f / featherScaled
            val alphaRange = 1f - floorAlpha.coerceIn(0f, 1f)

            var idx = 0
            for (y in 0 until bh) {
                val dy = (y + 0.5f) - cy
                val dyCos = dy * cosA
                val dyNegSin = -dy * sinA
                for (x in 0 until bw) {
                    val dx = (x + 0.5f) - cx
                    val lx = dx * cosA + dyNegSin
                    val ly = dx * sinA + dyCos
                    val qx = abs(lx) - innerRx
                    val qy = abs(ly) - innerRy
                    val outX = if (qx > 0f) qx else 0f
                    val outY = if (qy > 0f) qy else 0f
                    val distOutside = hypot(outX, outY) + min(max(qx, qy), 0f) - cr
                    pixels[idx++] = when {
                        distOutside <= 0f -> solidWhite
                        distOutside >= featherScaled -> floorWhite
                        else -> {
                            val t = (distOutside * invFeather).coerceIn(0f, 1f)
                            val smooth = 1f - (t * t * (3f - 2f * t))
                            val a = ((floorAlpha + alphaRange * smooth).coerceIn(0f, 1f) * 255f)
                                .roundToInt()
                                .coerceIn(0, 255)
                            (a shl 24) or 0x00FFFFFF
                        }
                    }
                }
            }
            bitmap.setPixels(pixels, 0, bw, 0, 0, bw, bh)
        }

        cachedRectKey = key
        cachedRectBitmap = bitmap
        return bitmap
    }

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
                val rx = baseR * mask.circleSquashX.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
                val ry = baseR * mask.circleSquashY.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
                path.addOval(RectF(-rx, -ry, rx, ry), Path.Direction.CW)
            }

            else -> Unit
        }
        return path
    }
}
