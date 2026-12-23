package com.example.core.effects

import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure CPU implementations for Effects 1–7:
 * 1. Multi-Soft Shadow
 * 2. Perspective Shadow
 * 3. Colored Shadow
 * 4. Contact Shadow
 * 5. Ambient Shadow
 * 6. Long Shadow
 * 7. Soft Drop Shadow
 *
 * Every effect keeps the original foreground 100% 1:1 unscaled and unshifted inside the
 * provided buffer (`fgPixels` / `fgAlpha`), casting shadows outward cleanly behind via SrcOver.
 */
object ShadowEffectsRenderer {

    /**
     * 1. Multi-Soft Shadow
     * Combines three Gaussian softness profiles (radii 8f, 18f, 32f scaled cleanly by foreground resolution & intensity).
     */
    fun renderMultiSoftShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refScale: Float,
        intensity: Float,
        bufA: FloatArray,
        bufB: FloatArray,
        bufC: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val offY = 8f * refScale * (0.4f + 0.8f * t)
        for (y in 0 until height) {
            val row = y * width
            val sy = y - offY
            for (x in 0 until width) {
                val a = AlphaMaskGenerator.sampleBilinear(fgAlpha, width, height, x.toFloat(), sy)
                val idx = row + x
                bufA[idx] = a
                bufB[idx] = a
                bufC[idx] = a
            }
        }

        val intensityScale = 0.5f + 0.9f * t
        // Soft near (8f), soft medium (18f), soft far (32f)
        UnifiedEffectsProcessor.gaussianBlur(bufA, temp, width, height, 8f * refScale * intensityScale * 0.5f)
        UnifiedEffectsProcessor.gaussianBlur(bufB, temp, width, height, 18f * refScale * intensityScale * 0.5f)
        UnifiedEffectsProcessor.gaussianBlur(bufC, temp, width, height, 32f * refScale * intensityScale * 0.5f)

        val alphaGain = 0.35f + 0.65f * t
        for (i in 0 until count) {
            val combined = (bufA[i] * 0.45f + bufB[i] * 0.35f + bufC[i] * 0.28f).coerceIn(0f, 1f)
            val sa = (combined * alphaGain * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) (sa shl 24) else 0
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }

    /**
     * 2. Perspective Shadow
     * Applies exact projective matrix:
     *   [1f,  0.3f,   0f]
     *   [0f,  0.45f,  0f]
     *   [0f,  0.001f, 1f]
     * inverted & sampled purely on the CPU, anchored smoothly at the object's bottom edge.
     */
    fun renderPerspectiveShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refHeight: Int,
        refScale: Float,
        intensity: Float,
        shadowBuf: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        // Find bottom-most visible pixel row to anchor the perspective cast plane cleanly
        var maxY = height - 1
        var sumX = 0L
        var cntX = 0L
        for (y in height - 1 downTo 0) {
            val row = y * width
            var rowHit = false
            for (x in 0 until width) {
                if (fgAlpha[row + x] > 0.2f) {
                    if (!rowHit) {
                        maxY = y
                        rowHit = true
                    }
                    if (y >= maxY - 6) {
                        sumX += x
                        cntX++
                    }
                }
            }
            if (rowHit && y < maxY - 6) break
        }
        val pivotX = if (cntX > 0L) (sumX.toFloat() / cntX.toFloat()) else (width * 0.5f)
        val pivotY = maxY.toFloat()

        val skew = 0.3f * (0.4f + 1.0f * t)
        val scaleY = 0.45f * (0.65f + 0.55f * t)
        val persp = 0.001f / refScale

        val m = floatArrayOf(
            1f, skew, 0f,
            0f, scaleY, 0f,
            0f, persp, 1f
        )
        val inv = UnifiedEffectsProcessor.invert3x3(m) ?: run {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val stretchSpan = max(height - pivotY, refHeight * 0.28f)
        for (y in 0 until height) {
            val row = y * width
            val dy = y - pivotY
            for (x in 0 until width) {
                val dx = x - pivotX
                val w = inv[6] * dx + inv[7] * dy + inv[8]
                val idx = row + x
                if (w > 1e-4f) {
                    val sx = (inv[0] * dx + inv[1] * dy + inv[2]) / w + pivotX
                    val sy = (inv[3] * dx + inv[4] * dy + inv[5]) / w + pivotY
                    val a = AlphaMaskGenerator.sampleBilinear(fgAlpha, width, height, sx, sy)
                    val distFade = (1f - (if (dy < 0f) (-dy) / (refHeight * 0.8f) else dy / stretchSpan * 0.55f))
                        .coerceIn(0.18f, 1f)
                    shadowBuf[idx] = a * distFade
                } else {
                    shadowBuf[idx] = 0f
                }
            }
        }

        UnifiedEffectsProcessor.gaussianBlur(shadowBuf, temp, width, height, 4.5f * refScale * (0.5f + 0.7f * t))

        val opacity = 0.30f + 0.45f * t
        for (i in 0 until count) {
            val sa = (shadowBuf[i] * opacity * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) (sa shl 24) else 0
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }

    /**
     * 3. Colored Shadow
     * Applies user-selected [shadowColorArgb] to the foreground alpha mask offset behind the untouched object.
     */
    fun renderColoredShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refScale: Float,
        intensity: Float,
        shadowColorArgb: Long,
        shadowBuf: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val offX = 12f * refScale * (0.35f + 1.3f * t)
        val offY = 12f * refScale * (0.35f + 1.3f * t)

        for (y in 0 until height) {
            val row = y * width
            val sy = y - offY
            for (x in 0 until width) {
                shadowBuf[row + x] = AlphaMaskGenerator.sampleBilinear(fgAlpha, width, height, x - offX, sy)
            }
        }

        UnifiedEffectsProcessor.gaussianBlur(shadowBuf, temp, width, height, 6.5f * refScale * (0.4f + 0.8f * t))

        val colorInt = shadowColorArgb.toInt()
        val rgbMask = colorInt and 0x00FFFFFF
        val opacity = 0.45f + 0.45f * t
        for (i in 0 until count) {
            val sa = (shadowBuf[i] * opacity * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) ((sa shl 24) or rgbMask) else 0
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }

    /**
     * 4. Contact Shadow
     * Computes distance field outside object edges and maps exact smoothstep(0f, 12f, d)
     * so darkest shadow concentrates crisply at the object's contact boundary.
     */
    fun renderContactShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refScale: Float,
        intensity: Float,
        distBuf: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val downShift = 3f * refScale * (0.3f + 1.0f * t)
        for (y in 0 until height) {
            val row = y * width
            val sy = y - downShift
            for (x in 0 until width) {
                temp[row + x] = AlphaMaskGenerator.sampleBilinear(fgAlpha, width, height, x.toFloat(), sy)
            }
        }

        UnifiedEffectsProcessor.computeOutsideDistanceField(temp, width, height, distBuf)

        val contactRange = 12f * refScale * (0.45f + 1.15f * t)
        val opacity = 0.50f + 0.42f * t
        for (i in 0 until count) {
            val d = distBuf[i]
            val falloff = 1f - UnifiedEffectsProcessor.smoothstep(0f, contactRange, d)
            val concentrated = falloff * falloff
            val sa = (concentrated * opacity * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) (sa shl 24) else 0
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }

    /**
     * 5. Ambient Shadow
     * Expands alpha mask (radius 20f scaled), blurs with Gaussian (24f scaled), applies 0.35f baseline opacity.
     */
    fun renderAmbientShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refScale: Float,
        intensity: Float,
        expandedBuf: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val expandRadius = 20f * refScale * (0.4f + 0.9f * t)
        UnifiedEffectsProcessor.expandAlphaMask(fgAlpha, temp, expandedBuf, width, height, expandRadius)
        UnifiedEffectsProcessor.gaussianBlur(expandedBuf, temp, width, height, 24f * refScale * (0.4f + 0.9f * t) * 0.5f)

        val opacity = (0.35f * (0.45f + 1.1f * t)).coerceIn(0f, 0.72f)
        for (i in 0 until count) {
            val sa = (expandedBuf[i] * opacity * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) (sa shl 24) else 0
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }

    /**
     * 6. Long Shadow
     * Continuous sub-pixel directional propagation along (+1, +1) with zero stacked copies.
     */
    fun renderLongShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refMinDim: Float,
        intensity: Float,
        seedAlpha: FloatArray,
        trailDist: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val maxLen = refMinDim * 0.28f * t
        val stepDist = sqrt(2f)
        val invMaxLen = 1f / maxLen.coerceAtLeast(1f)
        val maxAlpha = 0.56f + 0.22f * t

        for (y in 0 until height) {
            val row = y * width
            val prevRow = (y - 1) * width
            for (x in 0 until width) {
                val idx = row + x
                val fgA = fgAlpha[idx]
                var bestSeed = fgA
                var bestDist = 0f

                if (x > 0 && y > 0) {
                    val pIdx = prevRow + (x - 1)
                    val pSeed = seedAlpha[pIdx]
                    val nextDist = trailDist[pIdx] + stepDist
                    if (pSeed > 0.005f && nextDist <= maxLen) {
                        val decay = (1f - nextDist * invMaxLen * 0.65f).coerceIn(0.25f, 1f)
                        val pVal = pSeed * decay
                        if (pVal > bestSeed) {
                            bestSeed = pSeed
                            bestDist = nextDist
                        }
                    }
                    val leftIdx = row + (x - 1)
                    val upIdx = prevRow + x
                    val lDist = trailDist[leftIdx] + 1f
                    val uDist = trailDist[upIdx] + 1f
                    if (lDist <= maxLen && uDist <= maxLen) {
                        val sideSeed = (seedAlpha[leftIdx] + seedAlpha[upIdx]) * 0.5f
                        val sideDist = (lDist + uDist) * 0.5f
                        val sideDecay = (1f - sideDist * invMaxLen * 0.65f).coerceIn(0.25f, 1f)
                        val curDecay = (1f - bestDist * invMaxLen * 0.65f).coerceIn(0.25f, 1f)
                        if (sideSeed * sideDecay * 0.92f > bestSeed * curDecay) {
                            bestSeed = sideSeed * 0.96f
                            bestDist = sideDist
                        }
                    }
                }

                seedAlpha[idx] = bestSeed
                trailDist[idx] = bestDist

                val fg = fgPixels[idx]
                if (((fg ushr 24) and 0xFF) >= 255) {
                    outPixels[idx] = fg
                } else {
                    val decay = (1f - bestDist * invMaxLen * 0.65f).coerceIn(0.25f, 1f)
                    val shadowLevel = if (bestDist <= maxLen) (bestSeed * decay) else 0f
                    val sa = (shadowLevel * maxAlpha * 255f).toInt().coerceIn(0, 255)
                    val shadowArgb = if (sa > 0) (sa shl 24) else 0
                    outPixels[idx] = CPUImageCompositor.compositeSrcOver(fg, shadowArgb)
                }
            }
        }
    }

    /**
     * 7. Soft Drop Shadow
     * Offsets alpha mask by (10f, 14f) scaled cleanly, applies separable Gaussian blur (16f scaled),
     * and composites the untouched original foreground strictly on top.
     */
    fun renderSoftDropShadow(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        width: Int,
        height: Int,
        refScale: Float,
        intensity: Float,
        shadowBuf: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val offX = 10f * refScale * (0.4f + 1.0f * t)
        val offY = 14f * refScale * (0.4f + 1.0f * t)
        val blurSigma = 16f * refScale * (0.35f + 0.85f * t) * 0.5f

        for (y in 0 until height) {
            val row = y * width
            val sy = y - offY
            for (x in 0 until width) {
                shadowBuf[row + x] = AlphaMaskGenerator.sampleBilinear(fgAlpha, width, height, x - offX, sy)
            }
        }

        UnifiedEffectsProcessor.gaussianBlur(shadowBuf, temp, width, height, blurSigma)

        val opacity = 0.38f + 0.42f * t
        for (i in 0 until count) {
            val sa = (shadowBuf[i] * opacity * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) (sa shl 24) else 0
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }
}
