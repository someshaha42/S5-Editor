package com.example.core.depth.processing

import android.graphics.Bitmap
import android.os.Build
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Software Bitmap paired with normalized outward bleed fractions relative to the original
 * foreground object width/height, so effects cast outside bounds never shrink or shift the object.
 */
data class RenderedEffectFrame(
    val bitmap: Bitmap,
    val padFracX: Float = 0f,
    val padFracY: Float = 0f
) {
    val hasOutwardPadding: Boolean
        get() = padFracX > 0.0001f || padFracY > 0.0001f
}

/**
 * Software Bitmap safety helpers, bulk pixel reads/writes, and Porter-Duff SrcOver
 * alpha compositing strictly on CPU IntArray buffers.
 */
object CPUImageCompositor {

    fun ensureSoftwareBitmap(source: Bitmap): Bitmap {
        if (source.isRecycled) {
            throw IllegalArgumentException("Cannot process a recycled Bitmap")
        }
        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        if (!isHardware && source.config == Bitmap.Config.ARGB_8888) {
            return source
        }
        return source.copy(Bitmap.Config.ARGB_8888, false)
            ?: throw IllegalStateException("Failed to convert Bitmap to software ARGB_8888")
    }

    fun prepareWorkingBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val soft = ensureSoftwareBitmap(source)
        val longest = max(soft.width, soft.height)
        if (maxDimension <= 0 || longest <= maxDimension) return soft
        val scale = maxDimension.toFloat() / longest.toFloat()
        val targetW = (soft.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (soft.height * scale).roundToInt().coerceAtLeast(1)
        return ensureSoftwareBitmap(Bitmap.createScaledBitmap(soft, targetW, targetH, true))
    }

    fun centerCropToAspect(source: Bitmap, targetAspect: Float): Bitmap {
        if (source.isRecycled || source.width <= 0 || source.height <= 0 || targetAspect <= 0f) {
            return source
        }
        val currentAspect = source.width.toFloat() / source.height.toFloat()
        if (abs(currentAspect - targetAspect) <= 0.015f) {
            return source
        }
        val cropW: Int
        val cropH: Int
        val cropX: Int
        val cropY: Int
        if (currentAspect > targetAspect) {
            cropH = source.height
            cropW = (cropH * targetAspect).roundToInt().coerceIn(1, source.width)
            cropX = ((source.width - cropW) / 2).coerceAtLeast(0)
            cropY = 0
        } else {
            cropW = source.width
            cropH = (cropW / targetAspect).roundToInt().coerceIn(1, source.height)
            cropX = 0
            cropY = ((source.height - cropH) / 2).coerceAtLeast(0)
        }
        return ensureSoftwareBitmap(Bitmap.createBitmap(source, cropX, cropY, cropW, cropH))
    }

    fun createOutputBitmap(pixels: IntArray, width: Int, height: Int): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        return out
    }

    /**
     * Composites [fgArgb] strictly over [bgArgb] using standard SrcOver alpha math.
     * Leaves the foreground completely unchanged wherever fgAlpha == 255.
     */
    fun compositeSrcOver(fgArgb: Int, bgArgb: Int): Int {
        val fgA = (fgArgb ushr 24) and 0xFF
        if (fgA >= 255) return fgArgb
        if (fgA <= 0) return bgArgb

        val bgA = (bgArgb ushr 24) and 0xFF
        if (bgA <= 0) return fgArgb

        val fa = fgA / 255f
        val ba = bgA / 255f
        val invFa = 1f - fa
        val outA = fa + ba * invFa
        if (outA <= 1e-5f) return 0

        val fgR = (fgArgb ushr 16) and 0xFF
        val fgG = (fgArgb ushr 8) and 0xFF
        val fgB = fgArgb and 0xFF

        val bgR = (bgArgb ushr 16) and 0xFF
        val bgG = (bgArgb ushr 8) and 0xFF
        val bgB = bgArgb and 0xFF

        val r = ((fgR * fa + bgR * ba * invFa) / outA).toInt().coerceIn(0, 255)
        val g = ((fgG * fa + bgG * ba * invFa) / outA).toInt().coerceIn(0, 255)
        val b = ((fgB * fa + bgB * ba * invFa) / outA).toInt().coerceIn(0, 255)
        val a = (outA * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Bilinear RGB sample of [srcPixels] at fractional coordinates ([x], [y]).
     * Used by continuous extrusion to pull exact corresponding original object colors
     * with smooth anti-aliased interpolation.
     */
    fun sampleColorBilinear(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float
    ): Int {
        val cx = x.coerceIn(0f, (width - 1).toFloat())
        val cy = y.coerceIn(0f, (height - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val fx = cx - x0
        val fy = cy - y0

        val c00 = srcPixels[y0 * width + x0]
        val c10 = srcPixels[y0 * width + x1]
        val c01 = srcPixels[y1 * width + x0]
        val c11 = srcPixels[y1 * width + x1]

        fun lerpCh(shift: Int): Int {
            val v00 = (c00 ushr shift) and 0xFF
            val v10 = (c10 ushr shift) and 0xFF
            val v01 = (c01 ushr shift) and 0xFF
            val v11 = (c11 ushr shift) and 0xFF
            val top = v00 + (v10 - v00) * fx
            val bot = v01 + (v11 - v01) * fx
            return (top + (bot - top) * fy).toInt().coerceIn(0, 255)
        }

        return (255 shl 24) or (lerpCh(16) shl 16) or (lerpCh(8) shl 8) or lerpCh(0)
    }

    /**
     * Computes a fast lightweight content fingerprint for safe cache reuse.
     */
    fun computeFingerprint(pixels: IntArray, width: Int, height: Int): Long {
        val total = width * height
        if (total == 0) return 0L
        var hash = 1125899906842597L
        hash = 31L * hash + width
        hash = 31L * hash + height
        val step = max(1, total / 64)
        var i = 0
        while (i < total) {
            hash = 31L * hash + pixels[i].toLong()
            i += step
        }
        return hash
    }
}
