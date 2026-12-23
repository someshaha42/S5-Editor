package com.example.core.depth.extrusion

import com.example.core.depth.DepthEffectProfile
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import kotlin.math.max
import kotlin.math.min

/**
 * Continuous CPU-based Solid Color Extrusion rasterizer.
 *
 * STRICT VISUAL GUARANTEE:
 * - NO stacked bitmap copies.
 * - NO stepped layers or visible gaps.
 * - NO blur or shadow-based depth simulation.
 * - Uses continuous per-pixel ray marching along the swept 3D prism volume with
 *   sub-pixel bilinear alpha interpolation so the extrusion forms ONE solid,
 *   seamless surface extending behind the untouched foreground object.
 * - Preserves the exact 1:1 size and position of the original foreground.
 */
object ExtrusionEngine {

    fun render(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        srcWidth: Int,
        srcHeight: Int,
        padPx: Int,
        hasAlphaMask: Boolean,
        profile: DepthEffectProfile,
        depth: Float,
        colorBlend: Float,
        solidColorArgb: Long,
        outPixels: IntArray
    ) {
        val outWidth = srcWidth + 2 * padPx
        val outHeight = srcHeight + 2 * padPx
        val outCount = outWidth * outHeight
        val clampedDepth = depth.coerceIn(0f, 100f)
        if (clampedDepth <= 0.01f) {
            if (padPx == 0) {
                System.arraycopy(srcPixels, 0, outPixels, 0, outCount)
            } else {
                java.util.Arrays.fill(outPixels, 0, outCount, 0)
                for (sy in 0 until srcHeight) {
                    System.arraycopy(srcPixels, sy * srcWidth, outPixels, (sy + padPx) * outWidth + padPx, srcWidth)
                }
            }
            return
        }

        val minDim = min(srcWidth, srcHeight).toFloat().coerceAtLeast(1f)
        val maxExtrusionLength = (minDim * profile.maxOffsetFraction).coerceAtLeast(profile.minRadiusPx)
        val geometry = ExtrusionGeometry.create(
            dirX = profile.dirX,
            dirY = profile.dirY,
            maxExtrusionLength = maxExtrusionLength,
            depth = clampedDepth
        )

        val solidColor = (solidColorArgb.toInt() or (0xFF shl 24))
        val blendAmount = (colorBlend.coerceIn(0f, 100f) / 100f)

        if (!hasAlphaMask) {
            renderOpaqueBlockExtrusion(
                srcPixels = srcPixels,
                srcWidth = srcWidth,
                srcHeight = srcHeight,
                padPx = padPx,
                outWidth = outWidth,
                outHeight = outHeight,
                geometry = geometry,
                solidColor = solidColor,
                blendAmount = blendAmount,
                outPixels = outPixels
            )
            return
        }

        val ux = geometry.unitDx
        val uy = geometry.unitDy
        val step = geometry.stepSizePx
        val maxS = geometry.extrusionLength
        val solidThreshold = 0.45f

        for (y in 0 until outHeight) {
            val row = y * outWidth
            val yf = y.toFloat()
            for (x in 0 until outWidth) {
                val idx = row + x
                val sxOrig = x - padPx
                val syOrig = y - padPx
                val inSrc = sxOrig in 0 until srcWidth && syOrig in 0 until srcHeight
                val fgPixel = if (inSrc) srcPixels[syOrig * srcWidth + sxOrig] else 0
                val fgAlpha = (fgPixel ushr 24) and 0xFF

                if (fgAlpha >= 255) {
                    outPixels[idx] = fgPixel
                    continue
                }

                val xf = x.toFloat()
                var hitAlpha = 0f
                var hitX = xf
                var hitY = yf
                var s = step
                while (s <= maxS) {
                    val sx = xf - ux * s - padPx
                    val sy = yf - uy * s - padPx
                    if (sx < -0.5f || sy < -0.5f || sx > srcWidth - 0.5f || sy > srcHeight - 0.5f) {
                        break
                    }
                    val a = AlphaMaskGenerator.sampleBilinear(alphaMask, srcWidth, srcHeight, sx, sy)
                    if (a > hitAlpha) {
                        hitAlpha = a
                        hitX = sx
                        hitY = sy
                        if (a >= 0.99f) break
                    }
                    s += step
                }

                val extAlphaNorm = when {
                    hitAlpha <= 0.04f -> 0f
                    hitAlpha >= solidThreshold -> 1f
                    else -> (hitAlpha / solidThreshold).coerceIn(0f, 1f)
                }

                if (extAlphaNorm <= 0f) {
                    outPixels[idx] = fgPixel
                } else {
                    val origColor = if (blendAmount > 0.001f) {
                        CPUImageCompositor.sampleColorBilinear(srcPixels, srcWidth, srcHeight, hitX, hitY)
                    } else {
                        solidColor
                    }
                    val extAlphaByte = (extAlphaNorm * 255f).toInt().coerceIn(0, 255)
                    val extPixel = ExtrusionColorBlend.blendExtrusionColorWithAlpha(
                        solid = solidColor,
                        original = origColor,
                        amount = blendAmount,
                        alphaByte = extAlphaByte
                    )
                    outPixels[idx] = CPUImageCompositor.compositeSrcOver(fgPixel, extPixel)
                }
            }
        }
    }

    /**
     * Renders a continuous watertight solid 3D slab extrusion for opaque rectangular objects
     * with the front face remaining 100% 1:1 unscaled at `[padPx .. padPx + srcWidth) x [padPx .. padPx + srcHeight)`,
     * sweeping the continuous side walls outward along (+ux, +uy) into the bleed margin.
     */
    private fun renderOpaqueBlockExtrusion(
        srcPixels: IntArray,
        srcWidth: Int,
        srcHeight: Int,
        padPx: Int,
        outWidth: Int,
        outHeight: Int,
        geometry: ExtrusionGeometry,
        solidColor: Int,
        blendAmount: Float,
        outPixels: IntArray
    ) {
        val faceLeft = padPx.toFloat()
        val faceTop = padPx.toFloat()
        val faceRight = (padPx + srcWidth - 1).toFloat()
        val faceBottom = (padPx + srcHeight - 1).toFloat()

        val ux = geometry.unitDx
        val uy = geometry.unitDy
        val maxS = geometry.extrusionLength

        for (y in 0 until outHeight) {
            val row = y * outWidth
            val yf = y.toFloat()
            val syOrig = y - padPx
            val inY = syOrig in 0 until srcHeight
            for (x in 0 until outWidth) {
                val idx = row + x
                val sxOrig = x - padPx
                if (inY && sxOrig in 0 until srcWidth) {
                    outPixels[idx] = srcPixels[syOrig * srcWidth + sxOrig]
                    continue
                }

                val xf = x.toFloat()
                if (xf < faceLeft || yf < faceTop) {
                    outPixels[idx] = 0
                    continue
                }

                val tXMin = if (xf > faceRight && ux > 1e-4f) (xf - faceRight) / ux else 0f
                val tXMax = if (ux > 1e-4f) (xf - faceLeft) / ux else 1e9f
                val tYMin = if (yf > faceBottom && uy > 1e-4f) (yf - faceBottom) / uy else 0f
                val tYMax = if (uy > 1e-4f) (yf - faceTop) / uy else 1e9f

                val tEnter = max(tXMin, tYMin)
                val tExit = min(tXMax, tYMax)

                if (tEnter <= tExit && tEnter >= 0f && tEnter <= maxS) {
                    val fx = (xf - ux * tEnter - faceLeft).coerceIn(0f, (srcWidth - 1).toFloat())
                    val fy = (yf - uy * tEnter - faceTop).coerceIn(0f, (srcHeight - 1).toFloat())
                    val endCov = ((maxS - tEnter) + 0.5f).coerceIn(0f, 1f)
                    val spanCov = ((tExit - tEnter) + 0.5f).coerceIn(0f, 1f)
                    val alphaByte = (min(endCov, spanCov) * 255f).toInt().coerceIn(0, 255)

                    val origColor = if (blendAmount > 0.001f) {
                        CPUImageCompositor.sampleColorBilinear(srcPixels, srcWidth, srcHeight, fx, fy)
                    } else {
                        solidColor
                    }
                    outPixels[idx] = ExtrusionColorBlend.blendExtrusionColorWithAlpha(
                        solid = solidColor,
                        original = origColor,
                        amount = blendAmount,
                        alphaByte = alphaByte
                    )
                } else {
                    outPixels[idx] = 0
                }
            }
        }
    }
}
