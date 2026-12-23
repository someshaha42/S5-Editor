package com.example.core.depth.inflated

import com.example.core.depth.DepthEffectProfile
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUPixelRenderer
import com.example.core.depth.processing.DistanceFieldGenerator
import com.example.core.depth.processing.GradientCalculator
import com.example.core.depth.processing.HeightMapGenerator
import com.example.core.depth.processing.SurfaceNormalCalculator
import kotlin.math.min

/**
 * Pure CPU Inflated 3D engine producing a continuous, puffy, rounded rubber/balloon surface.
 * Pipeline: Alpha Mask -> Inward Distance Field -> Inflated quartic dome profile ->
 * Gradients -> Surface Normals -> Fixed glossy directional lighting -> Pixel Output.
 */
object Inflated3DEngine {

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
        val radius = (minDim * profile.bevelFraction).coerceAtLeast(profile.minRadiusPx)
        val depthMagnitude = depthNorm * 14.5f

        AlphaMaskGenerator.extractLuminanceMask(srcPixels, count, lumBuffer)
        DistanceFieldGenerator.generateInwardDistance(
            alphaMask = alphaMask,
            width = width,
            height = height,
            hasAlphaMask = hasAlphaMask,
            outDist = distBuffer
        )
        HeightMapGenerator.buildInflatedHeightMap(
            inwardDistance = distBuffer,
            luminance = lumBuffer,
            hasAlphaMask = hasAlphaMask,
            radius = radius,
            depthMagnitude = depthMagnitude,
            tempBlur = tempBuffer,
            width = width,
            height = height,
            outHeight = heightBuffer
        )
        GradientCalculator.computeGradients(heightBuffer, width, height, gxBuffer, gyBuffer)
        SurfaceNormalCalculator.computeNormals(
            gx = gxBuffer,
            gy = gyBuffer,
            count = count,
            invertDirection = false,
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
            isInset = false,
            outPixels = outPixels
        )
    }
}
