package com.example.core.depth.inset

import com.example.core.depth.DepthEffectProfile
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUPixelRenderer
import com.example.core.depth.processing.DistanceFieldGenerator
import com.example.core.depth.processing.GradientCalculator
import com.example.core.depth.processing.HeightMapGenerator
import com.example.core.depth.processing.SurfaceNormalCalculator
import kotlin.math.min

/**
 * Pure CPU Inset Depth engine.
 * Pipeline: Alpha Mask -> Signed Distance Field -> Negative smoothstep Height Map ->
 * Gradients -> Inverted Surface Normals -> Fixed Directional Lighting -> Pixel Output.
 */
object InsetDepthEngine {

    fun render(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        profile: DepthEffectProfile,
        depth: Float,
        lumBuffer: FloatArray,
        distBuffer: FloatArray,
        tempBuffer: FloatArray,
        heightBuffer: FloatArray,
        gxBuffer: FloatArray,
        gyBuffer: FloatArray,
        nxBuffer: FloatArray,
        nyBuffer: FloatArray,
        nzBuffer: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val depthNorm = (depth.coerceIn(0f, 100f) / 100f)
        if (depthNorm <= 0.001f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        val minDim = min(width, height).toFloat().coerceAtLeast(1f)
        val bevelWidth = (minDim * profile.bevelFraction).coerceAtLeast(profile.minRadiusPx)
        val depthMagnitude = depthNorm * 9.5f

        AlphaMaskGenerator.extractLuminanceMask(srcPixels, count, lumBuffer)
        DistanceFieldGenerator.generateSignedDistance(
            alphaMask = alphaMask,
            width = width,
            height = height,
            hasAlphaMask = hasAlphaMask,
            tempOutside = tempBuffer,
            outSigned = distBuffer
        )
        HeightMapGenerator.buildInsetHeightMap(
            signedDistance = distBuffer,
            luminance = lumBuffer,
            hasAlphaMask = hasAlphaMask,
            bevelWidth = bevelWidth,
            depthMagnitude = depthMagnitude,
            tempBlur = tempBuffer,
            width = width,
            height = height,
            outHeight = heightBuffer
        )
        GradientCalculator.computeGradients(heightBuffer, width, height, gxBuffer, gyBuffer)
        // Use inverse surface direction to create the convincing recessed inward look
        SurfaceNormalCalculator.computeNormals(
            gx = gxBuffer,
            gy = gyBuffer,
            count = count,
            invertDirection = true,
            outNx = nxBuffer,
            outNy = nyBuffer,
            outNz = nzBuffer
        )
        CPUPixelRenderer.shadeSurface(
            srcPixels = srcPixels,
            nx = nxBuffer,
            ny = nyBuffer,
            nz = nzBuffer,
            profile = profile,
            depthNorm = depthNorm,
            isInset = true,
            outPixels = outPixels
        )
    }
}
