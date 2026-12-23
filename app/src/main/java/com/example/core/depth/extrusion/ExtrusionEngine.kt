package com.example.core.depth.extrusion

import com.example.core.depth.DepthEffectProfile
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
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
 */
object ExtrusionEngine {

    fun render(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        profile: DepthEffectProfile,
        depth: Float,
        colorBlend: Float,
        solidColorArgb: Long,
        outPixels: IntArray
    ) {
        val count = width * height
        val clampedDepth = depth.coerceIn(0f, 100f)
        if (clampedDepth <= 0.01f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        val minDim = min(width, height).toFloat().coerceAtLeast(1f)
        val maxExtrusionLength = (minDim * profile.maxOffsetFraction).coerceAtLeast(profile.minRadiusPx)
        val geometry = ExtrusionGeometry.create(
            dirX = profile.dirX,
            dirY = profile.dirY,
            maxExtrusionLength = maxExtrusionLength,
            depth = clampedDepth
        )

        val solidColor = (solidColorArgb.toInt() or (0xFF shl 24))
        val blendAmount = (colorBlend.coerceIn(0f, 100f) / 100f)

        // For opaque rectangular images (no transparent cutout), slightly scale the foreground
        // slab frame inward inside the software canvas so the continuous solid 3D block extending
        // behind the object is clearly visible inside the layer bounds without clipping!
        if (!hasAlphaMask) {
            renderOpaqueBlockExtrusion(
                srcPixels = srcPixels,
                width = width,
                height = height,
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

        for (y in 0 until height) {
            val row = y * width
            val yf = y.toFloat()
            for (x in 0 until width) {
                val idx = row + x
                val fgPixel = srcPixels[idx]
                val fgAlpha = (fgPixel ushr 24) and 0xFF

                // Completely opaque foreground pixel stays 100% untouched
                if (fgAlpha >= 255) {
                    outPixels[idx] = fgPixel
                    continue
                }

                val xf = x.toFloat()
                // Continuous sub-pixel sweep backwards along (-ux, -uy) from s = step .. maxS
                var hitAlpha = 0f
                var hitX = xf
                var hitY = yf
                var s = step
                while (s <= maxS) {
                    val sx = xf - ux * s
                    val sy = yf - uy * s
                    if (sx < -0.5f || sy < -0.5f || sx > width - 0.5f || sy > height - 0.5f) {
                        break
                    }
                    val a = AlphaMaskGenerator.sampleBilinear(alphaMask, width, height, sx, sy)
                    if (a > hitAlpha) {
                        hitAlpha = a
                        hitX = sx
                        hitY = sy
                        // Fast early exit as soon as continuous interior solid surface is reached
                        if (a >= 0.99f) break
                    }
                    s += step
                }

                // Sharpen anti-aliased edge coverage smoothly without blur
                val extAlphaNorm = when {
                    hitAlpha <= 0.04f -> 0f
                    hitAlpha >= solidThreshold -> 1f
                    else -> (hitAlpha / solidThreshold).coerceIn(0f, 1f)
                }

                if (extAlphaNorm <= 0f) {
                    outPixels[idx] = fgPixel
                } else {
                    // Sample the exact corresponding foreground pixel color at the swept surface origin
                    val origColor = if (blendAmount > 0.001f) {
                        CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, hitX, hitY)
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
                    // Composite untouched original foreground strictly over the continuous extrusion surface
                    outPixels[idx] = CPUImageCompositor.compositeSrcOver(fgPixel, extPixel)
                }
            }
        }
    }

    /**
     * Renders a continuous watertight solid 3D slab extrusion for opaque rectangular photos
     * by projecting the photo face toward top-left and sweeping the continuous side walls
     * back along the exact extrusion direction vector — zero stacking, zero gaps, zero blur.
     */
    private fun renderOpaqueBlockExtrusion(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        geometry: ExtrusionGeometry,
        solidColor: Int,
        blendAmount: Float,
        outPixels: IntArray
    ) {
        val extX = geometry.unitDx * geometry.extrusionLength
        val extY = geometry.unitDy * geometry.extrusionLength
        val faceW = (width - extX).coerceAtLeast(1f)
        val faceH = (height - extY).coerceAtLeast(1f)
        val faceRight = faceW - 1f
        val faceBottom = faceH - 1f

        val ux = geometry.unitDx
        val uy = geometry.unitDy
        val maxS = geometry.extrusionLength
        val scaleX = (width - 1f) / faceRight.coerceAtLeast(1f)
        val scaleY = (height - 1f) / faceBottom.coerceAtLeast(1f)

        for (y in 0 until height) {
            val row = y * width
            val yf = y.toFloat()
            for (x in 0 until width) {
                val idx = row + x
                val xf = x.toFloat()

                // Front face region: exact untouched original photo colors mapped cleanly
                if (xf <= faceRight && yf <= faceBottom) {
                    val sx = (xf * scaleX).coerceIn(0f, (width - 1).toFloat())
                    val sy = (yf * scaleY).coerceIn(0f, (height - 1).toFloat())
                    outPixels[idx] = CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, sx, sy)
                    continue
                }

                // Exact continuous analytic intersection along (-ux, -uy) back to the front face boundary!
                val tx = if (xf > faceRight && ux > 1e-4f) (xf - faceRight) / ux else 0f
                val ty = if (yf > faceBottom && uy > 1e-4f) (yf - faceBottom) / uy else 0f
                val tHit = maxOf(tx, ty)

                if (tHit <= maxS) {
                    val fx = (xf - ux * tHit).coerceIn(0f, faceRight)
                    val fy = (yf - uy * tHit).coerceIn(0f, faceBottom)
                    // Anti-aliased outer edge coverage within final 1px of extrusion wall
                    val edgeCov = ((maxS - tHit) + 0.5f).coerceIn(0f, 1f)
                    val alphaByte = (edgeCov * 255f).toInt().coerceIn(0, 255)

                    val origColor = if (blendAmount > 0.001f) {
                        val sx = (fx * scaleX).coerceIn(0f, (width - 1).toFloat())
                        val sy = (fy * scaleY).coerceIn(0f, (height - 1).toFloat())
                        CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, sx, sy)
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
