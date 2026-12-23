package com.example.core.effects

import com.example.core.depth.processing.CPUImageCompositor
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Shared pure-CPU mathematical helpers for the 12 unified effects.
 * Zero GPU APIs, zero OpenGL/Vulkan/RenderScript/JNI/C++.
 */
object UnifiedEffectsProcessor {

    /** Classic cubic Hermite smoothstep interpolation in [0f..1f]. */
    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Resolution scale factor relative to a 360px canonical reference frame. */
    fun referenceScale(width: Int, height: Int): Float =
        (min(width, height).toFloat() / 360f).coerceAtLeast(0.25f)

    /**
     * Separable Gaussian blur over a FloatArray mask using CPU-only math.
     * For large radii relative to buffer size, automatically downsamples the float buffer,
     * runs an exact separable Gaussian blur, and bilinearly upsamples back to preserve
     * silky smoothness with low CPU cost at full 1080p+ resolution.
     */
    fun gaussianBlur(
        data: FloatArray,
        temp: FloatArray,
        width: Int,
        height: Int,
        sigmaPx: Float
    ) {
        val safeSigma = sigmaPx.coerceAtLeast(0f)
        if (safeSigma < 0.35f || width <= 1 || height <= 1) return

        // If sigma is large, downsample so kernel stays crisp & fast on CPU.
        if (safeSigma > 11f && min(width, height) > 96) {
            val factor = (safeSigma / 7f).coerceIn(2f, 6f)
            val sw = (width / factor).roundToInt().coerceAtLeast(16)
            val sh = (height / factor).roundToInt().coerceAtLeast(16)
            val small = FloatArray(sw * sh)
            val smallTemp = FloatArray(sw * sh)
            downsampleBilinear(data, width, height, small, sw, sh)
            val scaledSigma = (safeSigma / (width.toFloat() / sw.toFloat())).coerceIn(0.6f, 18f)
            separableGaussianInPlace(small, smallTemp, sw, sh, scaledSigma)
            upsampleBilinear(small, sw, sh, data, width, height)
        } else {
            separableGaussianInPlace(data, temp, width, height, safeSigma.coerceAtMost(18f))
        }
    }

    private fun separableGaussianInPlace(
        data: FloatArray,
        temp: FloatArray,
        width: Int,
        height: Int,
        sigma: Float
    ) {
        val radius = ceil(sigma * 2.5f).toInt().coerceIn(1, 32)
        val kernel = FloatArray(radius * 2 + 1)
        val denom = 2f * sigma * sigma
        var sumW = 0f
        for (k in -radius..radius) {
            val w = exp(-(k * k) / denom)
            kernel[k + radius] = w
            sumW += w
        }
        val invW = 1f / sumW
        for (i in kernel.indices) kernel[i] *= invW

        // Horizontal 1D pass: data -> temp
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var acc = 0f
                for (k in -radius..radius) {
                    val sx = (x + k).coerceIn(0, width - 1)
                    acc += data[row + sx] * kernel[k + radius]
                }
                temp[row + x] = acc
            }
        }

        // Vertical 1D pass: temp -> data
        for (x in 0 until width) {
            for (y in 0 until height) {
                var acc = 0f
                for (k in -radius..radius) {
                    val sy = (y + k).coerceIn(0, height - 1)
                    acc += temp[sy * width + x] * kernel[k + radius]
                }
                data[y * width + x] = acc
            }
        }
    }

    /**
     * Separable morphological dilation (max filter) to expand an alpha mask smoothly by [radiusPx].
     */
    fun expandAlphaMask(
        srcMask: FloatArray,
        temp: FloatArray,
        outMask: FloatArray,
        width: Int,
        height: Int,
        radiusPx: Float
    ) {
        val r = radiusPx.roundToInt().coerceIn(0, 48)
        if (r == 0) {
            System.arraycopy(srcMask, 0, outMask, 0, width * height)
            return
        }

        // Fast path for huge dilation radii using downsampled max filter + smooth upsample
        if (r > 12 && min(width, height) > 120) {
            val factor = (r / 7f).coerceIn(2f, 5f)
            val sw = (width / factor).roundToInt().coerceAtLeast(24)
            val sh = (height / factor).roundToInt().coerceAtLeast(24)
            val smallSrc = FloatArray(sw * sh)
            val smallTmp = FloatArray(sw * sh)
            val smallOut = FloatArray(sw * sh)
            downsampleBilinear(srcMask, width, height, smallSrc, sw, sh)
            val sr = (r / (width.toFloat() / sw.toFloat())).roundToInt().coerceIn(1, 18)
            dilateSeparable(smallSrc, smallTmp, smallOut, sw, sh, sr)
            upsampleBilinear(smallOut, sw, sh, outMask, width, height)
            return
        }

        dilateSeparable(srcMask, temp, outMask, width, height, r)
    }

    private fun dilateSeparable(
        src: FloatArray,
        temp: FloatArray,
        out: FloatArray,
        width: Int,
        height: Int,
        r: Int
    ) {
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var maxVal = 0f
                val startX = (x - r).coerceAtLeast(0)
                val endX = (x + r).coerceAtMost(width - 1)
                for (sx in startX..endX) {
                    val v = src[row + sx]
                    if (v > maxVal) maxVal = v
                }
                temp[row + x] = maxVal
            }
        }
        for (x in 0 until width) {
            for (y in 0 until height) {
                var maxVal = 0f
                val startY = (y - r).coerceAtLeast(0)
                val endY = (y + r).coerceAtMost(height - 1)
                for (sy in startY..endY) {
                    val v = temp[sy * width + x]
                    if (v > maxVal) maxVal = v
                }
                out[y * width + x] = maxVal
            }
        }
    }

    /**
     * Exact O(W*H) unsigned outward distance field from opaque foreground pixels (0 inside, +dist outside).
     */
    fun computeOutsideDistanceField(
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        outDist: FloatArray
    ) {
        val count = width * height
        val inf = 1e6f
        val diag = 1.4142135f
        for (i in 0 until count) {
            outDist[i] = if (alphaMask[i] >= 0.35f) 0f else inf
        }

        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                var d = outDist[idx]
                if (d == 0f) continue
                if (x > 0) {
                    val c = outDist[idx - 1] + 1f
                    if (c < d) d = c
                }
                if (y > 0) {
                    val up = idx - width
                    val c = outDist[up] + 1f
                    if (c < d) d = c
                    if (x > 0) {
                        val c2 = outDist[up - 1] + diag
                        if (c2 < d) d = c2
                    }
                    if (x < width - 1) {
                        val c3 = outDist[up + 1] + diag
                        if (c3 < d) d = c3
                    }
                }
                outDist[idx] = d
            }
        }

        for (y in height - 1 downTo 0) {
            val row = y * width
            for (x in width - 1 downTo 0) {
                val idx = row + x
                var d = outDist[idx]
                if (d == 0f) continue
                if (x < width - 1) {
                    val c = outDist[idx + 1] + 1f
                    if (c < d) d = c
                }
                if (y < height - 1) {
                    val down = idx + width
                    val c = outDist[down] + 1f
                    if (c < d) d = c
                    if (x < width - 1) {
                        val c2 = outDist[down + 1] + diag
                        if (c2 < d) d = c2
                    }
                    if (x > 0) {
                        val c3 = outDist[down - 1] + diag
                        if (c3 < d) d = c3
                    }
                }
                outDist[idx] = d
            }
        }
    }

    /**
     * Exact 3x3 matrix inversion for pure-CPU projective homography transforms.
     * Row-major array of length 9: [a00, a01, a02, a10, a11, a12, a20, a21, a22].
     * Returns null if singular.
     */
    fun invert3x3(m: FloatArray): FloatArray? {
        val a00 = m[0]; val a01 = m[1]; val a02 = m[2]
        val a10 = m[3]; val a11 = m[4]; val a12 = m[5]
        val a20 = m[6]; val a21 = m[7]; val a22 = m[8]

        val c00 = a11 * a22 - a12 * a21
        val c01 = -(a10 * a22 - a12 * a20)
        val c02 = a10 * a21 - a11 * a20

        val det = a00 * c00 + a01 * c01 + a02 * c02
        if (abs(det) < 1e-8f) return null
        val invDet = 1f / det

        val c10 = -(a01 * a22 - a02 * a21)
        val c11 = a00 * a22 - a02 * a20
        val c12 = -(a00 * a21 - a01 * a20)

        val c20 = a01 * a12 - a02 * a11
        val c21 = -(a00 * a12 - a02 * a10)
        val c22 = a00 * a11 - a01 * a10

        return floatArrayOf(
            c00 * invDet, c10 * invDet, c20 * invDet,
            c01 * invDet, c11 * invDet, c21 * invDet,
            c02 * invDet, c12 * invDet, c22 * invDet
        )
    }

    /**
     * Multiply two row-major 3x3 matrices: A * B.
     */
    fun mul3x3(a: FloatArray, b: FloatArray): FloatArray = floatArrayOf(
        a[0] * b[0] + a[1] * b[3] + a[2] * b[6],
        a[0] * b[1] + a[1] * b[4] + a[2] * b[7],
        a[0] * b[2] + a[1] * b[5] + a[2] * b[8],

        a[3] * b[0] + a[4] * b[3] + a[5] * b[6],
        a[3] * b[1] + a[4] * b[4] + a[5] * b[7],
        a[3] * b[2] + a[4] * b[5] + a[5] * b[8],

        a[6] * b[0] + a[7] * b[3] + a[8] * b[6],
        a[6] * b[1] + a[7] * b[4] + a[8] * b[7],
        a[6] * b[2] + a[7] * b[5] + a[8] * b[8]
    )

    /**
     * Bilinear RGBA sample preserving exact alpha transparency outside the source bounds.
     */
    fun sampleArgbBilinearTransparent(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        x: Float,
        y: Float
    ): Int {
        if (x < -0.5f || y < -0.5f || x > width - 0.5f || y > height - 0.5f) return 0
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

        fun lerpCh(shift: Int): Float {
            val v00 = (c00 ushr shift) and 0xFF
            val v10 = (c10 ushr shift) and 0xFF
            val v01 = (c01 ushr shift) and 0xFF
            val v11 = (c11 ushr shift) and 0xFF
            val top = v00 + (v10 - v00) * fx
            val bot = v01 + (v11 - v01) * fx
            return top + (bot - top) * fy
        }

        val a = lerpCh(24)
        // Soft anti-aliased fade across the outermost 0.5px boundary
        val edgeX = when {
            x < 0f -> (1f + x * 2f).coerceIn(0f, 1f)
            x > width - 1f -> (1f - (x - (width - 1f)) * 2f).coerceIn(0f, 1f)
            else -> 1f
        }
        val edgeY = when {
            y < 0f -> (1f + y * 2f).coerceIn(0f, 1f)
            y > height - 1f -> (1f - (y - (height - 1f)) * 2f).coerceIn(0f, 1f)
            else -> 1f
        }
        val finalA = (a * edgeX * edgeY).toInt().coerceIn(0, 255)
        if (finalA <= 0) return 0

        val r = lerpCh(16).toInt().coerceIn(0, 255)
        val g = lerpCh(8).toInt().coerceIn(0, 255)
        val b = lerpCh(0).toInt().coerceIn(0, 255)
        return (finalA shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Scales an opaque rectangular photo inward slightly into a padded virtual foreground
     * inside software pixel arrays so surrounding/behind shadows are clearly visible.
     * Transparent alpha objects (text, drawings, PNGs) bypass padding and keep exact pixels.
     */
    fun buildPaddedOpaqueFrame(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        padLeft: Float,
        padTop: Float,
        padRight: Float,
        padBottom: Float,
        outFgPixels: IntArray,
        outFgAlpha: FloatArray
    ) {
        val innerW = (width - padLeft - padRight).coerceAtLeast(16f)
        val innerH = (height - padTop - padBottom).coerceAtLeast(16f)
        val scaleX = (width - 1f) / (innerW - 1f).coerceAtLeast(1f)
        val scaleY = (height - 1f) / (innerH - 1f).coerceAtLeast(1f)

        val rightEdge = padLeft + innerW
        val bottomEdge = padTop + innerH

        for (y in 0 until height) {
            val row = y * width
            val inY = y >= padTop && y < bottomEdge
            for (x in 0 until width) {
                val idx = row + x
                if (inY && x >= padLeft && x < rightEdge) {
                    val sx = ((x - padLeft) * scaleX).coerceIn(0f, (width - 1).toFloat())
                    val sy = ((y - padTop) * scaleY).coerceIn(0f, (height - 1).toFloat())
                    val c = CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, sx, sy)
                    outFgPixels[idx] = c
                    outFgAlpha[idx] = 1f
                } else {
                    outFgPixels[idx] = 0
                    outFgAlpha[idx] = 0f
                }
            }
        }
    }

    private fun downsampleBilinear(
        src: FloatArray,
        srcW: Int,
        srcH: Int,
        dst: FloatArray,
        dstW: Int,
        dstH: Int
    ) {
        val sxScale = srcW.toFloat() / dstW.toFloat()
        val syScale = srcH.toFloat() / dstH.toFloat()
        for (y in 0 until dstH) {
            val sy = ((y + 0.5f) * syScale - 0.5f).coerceIn(0f, (srcH - 1).toFloat())
            val y0 = sy.toInt()
            val y1 = min(y0 + 1, srcH - 1)
            val fy = sy - y0
            val dRow = y * dstW
            for (x in 0 until dstW) {
                val sx = ((x + 0.5f) * sxScale - 0.5f).coerceIn(0f, (srcW - 1).toFloat())
                val x0 = sx.toInt()
                val x1 = min(x0 + 1, srcW - 1)
                val fx = sx - x0
                val v00 = src[y0 * srcW + x0]
                val v10 = src[y0 * srcW + x1]
                val v01 = src[y1 * srcW + x0]
                val v11 = src[y1 * srcW + x1]
                val top = v00 + (v10 - v00) * fx
                val bot = v01 + (v11 - v01) * fx
                dst[dRow + x] = top + (bot - top) * fy
            }
        }
    }

    private fun upsampleBilinear(
        src: FloatArray,
        srcW: Int,
        srcH: Int,
        dst: FloatArray,
        dstW: Int,
        dstH: Int
    ) {
        val sxScale = (srcW - 1f) / (dstW - 1f).coerceAtLeast(1f)
        val syScale = (srcH - 1f) / (dstH - 1f).coerceAtLeast(1f)
        for (y in 0 until dstH) {
            val sy = (y * syScale).coerceIn(0f, (srcH - 1).toFloat())
            val y0 = sy.toInt()
            val y1 = min(y0 + 1, srcH - 1)
            val fy = sy - y0
            val dRow = y * dstW
            for (x in 0 until dstW) {
                val sx = (x * sxScale).coerceIn(0f, (srcW - 1).toFloat())
                val x0 = sx.toInt()
                val x1 = min(x0 + 1, srcW - 1)
                val fx = sx - x0
                val v00 = src[y0 * srcW + x0]
                val v10 = src[y0 * srcW + x1]
                val v01 = src[y1 * srcW + x0]
                val v11 = src[y1 * srcW + x1]
                val top = v00 + (v10 - v00) * fx
                val bot = v01 + (v11 - v01) * fx
                dst[dRow + x] = top + (bot - top) * fy
            }
        }
    }

    fun clampChannel(v: Float): Int = max(0, min(255, v.roundToInt()))

    fun packRgb(a: Int, r: Float, g: Float, b: Float): Int =
        (a.coerceIn(0, 255) shl 24) or
            (clampChannel(r) shl 16) or
            (clampChannel(g) shl 8) or
            clampChannel(b)

    fun distance2D(dx: Float, dy: Float): Float = sqrt(dx * dx + dy * dy)
}
