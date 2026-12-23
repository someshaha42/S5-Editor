package com.example.core.depth.shadow

import com.example.core.depth.DepthEffectProfile
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure CPU 3D Drop Shadow engine using an optimized separable Gaussian Blur
 * strictly over FloatArray alpha buffers, then compositing the untouched original
 * foreground object crisply on top at 1:1 size and position.
 */
object DropShadowEngine {

    /**
     * Exact shadow offset mapping:
     *   offset = maxOffset * (depth / 100f)
     */
    fun shadowOffset(depth: Float, maxOffset: Float): Float =
        maxOffset * (depth.coerceIn(0f, 100f) / 100f)

    fun render(
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        outWidth: Int,
        outHeight: Int,
        refWidth: Int,
        refHeight: Int,
        profile: DepthEffectProfile,
        depth: Float,
        shadowBuffer: FloatArray,
        tempBuffer: FloatArray,
        outPixels: IntArray
    ) {
        val count = outWidth * outHeight
        val depthNorm = (depth.coerceIn(0f, 100f) / 100f)
        if (depthNorm <= 0.001f) {
            System.arraycopy(fgPixels, 0, outPixels, 0, count)
            return
        }

        val minDim = min(refWidth, refHeight).toFloat().coerceAtLeast(1f)
        val dirLen = sqrt(profile.dirX * profile.dirX + profile.dirY * profile.dirY).coerceAtLeast(1e-5f)
        val ux = profile.dirX / dirLen
        val uy = profile.dirY / dirLen
        val maxOffset = (minDim * profile.maxOffsetFraction).coerceAtLeast(profile.minRadiusPx)
        val totalOffset = shadowOffset(depth, maxOffset)
        val offX = ux * totalOffset
        val offY = uy * totalOffset

        // Shadow Gaussian blur sigma scales gently with depth for natural elevation softness
        val sigma = ((minDim * profile.blurSigmaFraction) * (0.35f + 0.85f * depthNorm)).coerceAtLeast(0.8f)
        val opacity = (profile.maxShadowOpacity * (0.25f + 0.75f * depthNorm)).coerceIn(0f, 1f)

        // Shift foreground alpha mask along (+offX, +offY) using bilinear sampling
        for (y in 0 until outHeight) {
            val row = y * outWidth
            val sy = y - offY
            for (x in 0 until outWidth) {
                val sx = x - offX
                shadowBuffer[row + x] = AlphaMaskGenerator.sampleBilinear(fgAlpha, outWidth, outHeight, sx, sy)
            }
        }

        // Optimized separable 1D Gaussian blur (horizontal + vertical passes)
        applySeparableGaussianBlur(shadowBuffer, tempBuffer, outWidth, outHeight, sigma)

        // Composite original untouched foreground strictly above the soft blurred shadow
        for (i in 0 until count) {
            val sa = (shadowBuffer[i] * opacity * 255f).toInt().coerceIn(0, 255)
            val shadowArgb = if (sa > 0) (sa shl 24) else 0 // Pure black soft shadow RGB=(0,0,0)
            outPixels[i] = CPUImageCompositor.compositeSrcOver(fgPixels[i], shadowArgb)
        }
    }

    /**
     * Separable CPU Gaussian Blur with dynamically generated normalized 1D Gaussian kernel.
     */
    fun applySeparableGaussianBlur(
        data: FloatArray,
        temp: FloatArray,
        width: Int,
        height: Int,
        sigma: Float
    ) {
        val safeSigma = sigma.coerceIn(0.4f, 24f)
        val radius = ceil(safeSigma * 2.5f).toInt().coerceIn(1, 32)
        val kernelSize = radius * 2 + 1
        val kernel = FloatArray(kernelSize)
        val denom = 2f * safeSigma * safeSigma
        var weightSum = 0f
        for (i in -radius..radius) {
            val w = exp(-(i * i) / denom)
            kernel[i + radius] = w
            weightSum += w
        }
        val invSum = 1f / weightSum
        for (i in kernel.indices) kernel[i] *= invSum

        // Horizontal 1D pass: data -> temp
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var sum = 0f
                for (k in -radius..radius) {
                    val sx = (x + k).coerceIn(0, width - 1)
                    sum += data[row + sx] * kernel[k + radius]
                }
                temp[row + x] = sum
            }
        }

        // Vertical 1D pass: temp -> data
        for (x in 0 until width) {
            for (y in 0 until height) {
                var sum = 0f
                for (k in -radius..radius) {
                    val sy = (y + k).coerceIn(0, height - 1)
                    sum += temp[sy * width + x] * kernel[k + radius]
                }
                data[y * width + x] = sum
            }
        }
    }
}
