package com.example.core.depth.processing

import kotlin.math.max

/**
 * Extracts normalized foreground alpha mask [0..1] and detects whether the source image
 * has meaningful transparency (text/logos/PNGs) versus an opaque full-frame photograph.
 */
object AlphaMaskGenerator {

    /**
     * Populates [outMask] with normalized alpha values [0f..1f] from [srcPixels].
     * Returns true if the image contains meaningful transparency (shape/text/logo mask).
     */
    fun extractAlphaMask(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        outMask: FloatArray
    ): Boolean {
        val count = width * height
        for (i in 0 until count) {
            outMask[i] = ((srcPixels[i] ushr 24) and 0xFF) / 255f
        }
        return hasTransparency(srcPixels, count)
    }

    fun hasTransparency(srcPixels: IntArray, count: Int): Boolean {
        if (count == 0) return false
        val step = max(1, count / 2048)
        var transparentCount = 0
        var sampled = 0
        var i = 0
        while (i < count) {
            val a = (srcPixels[i] ushr 24) and 0xFF
            if (a < 235) transparentCount++
            sampled++
            i += step
        }
        return transparentCount > max(2, sampled / 40)
    }

    /**
     * Builds an effective inner-object mask for opaque photos (using luminance + clean inset margin)
     * so Inset Depth and Inflated 3D work attractively even on rectangular photographs.
     */
    fun extractLuminanceMask(srcPixels: IntArray, count: Int, outLum: FloatArray) {
        for (i in 0 until count) {
            val argb = srcPixels[i]
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            outLum[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }
    }

    /**
     * Bilinear sample of a normalized [0..1] alpha mask at fractional coordinates ([x], [y]).
     * Returns 0f cleanly outside image bounds for watertight continuous geometry.
     */
    fun sampleBilinear(
        mask: FloatArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float
    ): Float {
        if (x < -0.5f || y < -0.5f || x > width - 0.5f || y > height - 0.5f) return 0f
        val cx = x.coerceIn(0f, (width - 1).toFloat())
        val cy = y.coerceIn(0f, (height - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val fx = cx - x0
        val fy = cy - y0

        val a00 = mask[y0 * width + x0]
        val a10 = mask[y0 * width + x1]
        val a01 = mask[y1 * width + x0]
        val a11 = mask[y1 * width + x1]

        val top = a00 + (a10 - a00) * fx
        val bot = a01 + (a11 - a01) * fx
        return top + (bot - top) * fy
    }
}
