package com.example.core.emboss

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Fixed directional lighting and surface shading evaluator.
 * Pure Kotlin CPU math using normalized normals (nx, ny, nz) and predefined profile constants.
 */
object EmbossLighting {

    /**
     * Applies Blinn-Phong + ambient + optional metallic dual-lobe shading to pixel buffers.
     * Operates in-place into [outPixels] with zero per-pixel object allocations.
     */
    fun applyLighting(
        srcPixels: IntArray,
        nx: FloatArray,
        ny: FloatArray,
        nz: FloatArray,
        profile: EmbossProfile,
        depthNorm: Float,
        hasAlphaMask: Boolean,
        outerRimMask: FloatArray?,
        outPixels: IntArray
    ) {
        val count = srcPixels.size
        // Normalize fixed directional light vector L
        val lLen = sqrt(profile.lightX * profile.lightX + profile.lightY * profile.lightY + profile.lightZ * profile.lightZ)
            .coerceAtLeast(1e-5f)
        val lx = profile.lightX / lLen
        val ly = profile.lightY / lLen
        val lz = profile.lightZ / lLen

        // Half-vector H = normalize(L + V) with camera view vector V = (0, 0, 1)
        val hxRaw = lx
        val hyRaw = ly
        val hzRaw = lz + 1f
        val hLen = sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-5f)
        val hx = hxRaw / hLen
        val hy = hyRaw / hLen
        val hz = hzRaw / hLen

        // Secondary rim light strictly used by METALLIC_EMBOSS
        val l2x = 0.62f
        val l2y = 0.56f
        val l2z = 0.55f

        val baseDiffuse = lx * 0f + ly * 0f + lz * 1f // flat surface N=(0,0,1) dot L
        val baseSpec = hz.coerceIn(0f, 1f).pow(profile.shininess)
        val blendAmount = depthNorm.coerceIn(0f, 1f)
        val isDeboss = profile.mode == HeightProfileMode.INVERTED_DEBOSS
        val isOuterBevel = profile.mode == HeightProfileMode.OUTWARD_RAISED_BEVEL
        val isBubble = profile.mode == HeightProfileMode.ROUND_BUBBLE
        val isMetallic = profile.isMetallic

        for (i in 0 until count) {
            val argb = srcPixels[i]
            val a = (argb ushr 24) and 0xFF
            val outerRim = if (isOuterBevel && outerRimMask != null) outerRimMask[i] else 0f

            if (a == 0 && outerRim <= 0.005f) {
                outPixels[i] = 0
                continue
            }

            val r0 = ((argb ushr 16) and 0xFF).toFloat()
            val g0 = ((argb ushr 8) and 0xFF).toFloat()
            val b0 = (argb and 0xFF).toFloat()

            val normalX = nx[i]
            val normalY = ny[i]
            val normalZ = nz[i]

            val ndotl = (normalX * lx + normalY * ly + normalZ * lz).coerceIn(0f, 1f)
            val ndoth = (normalX * hx + normalY * hy + normalZ * hz).coerceIn(0f, 1f)
            val spec = ndoth.pow(profile.shininess)

            // Delta relief around neutral flat surface so Depth=0 is an exact no-op
            val diffuseDelta = (ndotl - baseDiffuse) * profile.diffuseStrength
            val specDelta = (spec - baseSpec) * profile.specularStrength

            var outR: Float
            var outG: Float
            var outB: Float
            var outA = a

            if (isMetallic) {
                // Predefined metallic anisotropic chrome response curve
                val lum = (0.299f * r0 + 0.587f * g0 + 0.114f * b0) / 255f
                val ndotl2 = (normalX * l2x + normalY * l2y + normalZ * l2z).coerceIn(0f, 1f)
                val band = (ndotl * 1.15f + (1f - abs(ndotl - 0.52f) * 2f) * 0.42f + ndotl2 * 0.28f)
                val metalCurve = (band.coerceIn(0f, 1.35f) * (0.58f + lum * 0.52f) + spec * 0.92f).coerceIn(0f, 1.65f)
                val coolTintR = metalCurve * 212f + spec * 44f
                val coolTintG = metalCurve * 222f + spec * 40f
                val coolTintB = metalCurve * 238f + spec * 36f
                val mix = (profile.colorMix * blendAmount).coerceIn(0f, 1f)
                val tintLit = (1f + diffuseDelta * 0.65f).coerceIn(0.3f, 1.7f)
                outR = r0 * tintLit * (1f - mix) + coolTintR * mix
                outG = g0 * tintLit * (1f - mix) + coolTintG * mix
                outB = b0 * tintLit * (1f - mix) + coolTintB * mix
            } else if (isDeboss) {
                // Recessed cavity darkening + sharp lower-right catch highlight
                val shadowFactor = (diffuseDelta * 255f * 0.95f)
                val highlightBoost = (spec * 135f * blendAmount).coerceAtLeast(0f)
                val cavityDarken = (-diffuseDelta).coerceAtLeast(0f) * 58f * blendAmount
                val baseNeutral = (128f + shadowFactor * 0.85f).coerceIn(0f, 255f)
                val cm = (profile.colorMix * blendAmount).coerceIn(0f, 1f)
                outR = (r0 + shadowFactor * 0.62f - cavityDarken + highlightBoost) * (1f - cm) + baseNeutral * cm
                outG = (g0 + shadowFactor * 0.62f - cavityDarken + highlightBoost) * (1f - cm) + baseNeutral * cm
                outB = (b0 + shadowFactor * 0.62f - cavityDarken + highlightBoost) * (1f - cm) + baseNeutral * cm
            } else if (isOuterBevel && a < 245 && outerRim > 0.005f) {
                // Raised bevel rim extending outside transparent shapes (text/logos/PNGs)
                val shade = (0.50f + diffuseDelta * 0.85f + specDelta * 0.65f).coerceIn(0f, 1f)
                val bevelR = 32f + shade * 218f
                val bevelG = 34f + shade * 218f
                val bevelB = 40f + shade * 216f
                val innerAlpha = a / 255f
                val rimAlpha = (outerRim * (0.45f + 0.50f * blendAmount)).coerceIn(0f, 1f)
                val combinedAlpha = (innerAlpha + rimAlpha * (1f - innerAlpha)).coerceIn(0f, 1f)
                outA = (combinedAlpha * 255f).toInt().coerceIn(0, 255)

                val fgR = (r0 + diffuseDelta * 145f + specDelta * 155f).coerceIn(0f, 255f)
                val fgG = (g0 + diffuseDelta * 145f + specDelta * 155f).coerceIn(0f, 255f)
                val fgB = (b0 + diffuseDelta * 145f + specDelta * 155f).coerceIn(0f, 255f)
                if (combinedAlpha > 1e-4f) {
                    val wFg = innerAlpha / combinedAlpha
                    val wRim = 1f - wFg
                    outR = fgR * wFg + bevelR * wRim
                    outG = fgG * wFg + bevelG * wRim
                    outB = fgB * wFg + bevelB * wRim
                } else {
                    outR = fgR
                    outG = fgG
                    outB = fgB
                }
            } else if (isBubble) {
                // Glossy inflated dome lighting with bright specular ridge
                val lit = (1f + diffuseDelta * 0.82f).coerceIn(0.45f, 1.48f)
                val gloss = (spec * 185f * blendAmount).coerceAtLeast(0f)
                val rimBounce = (1f - normalZ).coerceIn(0f, 1f) * 38f * blendAmount
                outR = r0 * lit + gloss + rimBounce * 0.65f
                outG = g0 * lit + gloss + rimBounce * 0.78f
                outB = b0 * lit + gloss + rimBounce
            } else {
                // General bevel / pillow / chisel lighting combining object color and shaded relief
                val lightDelta = diffuseDelta * 185f + specDelta * 175f
                val reliefR = (r0 + lightDelta).coerceIn(0f, 255f)
                val reliefG = (g0 + lightDelta).coerceIn(0f, 255f)
                val reliefB = (b0 + lightDelta).coerceIn(0f, 255f)
                val grayRelief = (128f + diffuseDelta * 170f + specDelta * 165f).coerceIn(0f, 255f)
                val mix = (profile.colorMix * blendAmount).coerceIn(0f, 1f)
                outR = reliefR * (1f - mix) + grayRelief * mix
                outG = reliefG * (1f - mix) + grayRelief * mix
                outB = reliefB * (1f - mix) + grayRelief * mix
            }

            if (hasAlphaMask && !isOuterBevel) {
                outA = a
            }

            val ri = outR.toInt().coerceIn(0, 255)
            val gi = outG.toInt().coerceIn(0, 255)
            val bi = outB.toInt().coerceIn(0, 255)
            outPixels[i] = (outA shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }

    /**
     * Direct shading path for [EmbossStyle.CLASSIC_DIRECTIONAL_EMBOSS] using the 3x3
     * convolution kernel response combined with fixed directional lighting.
     */
    fun applyClassicKernelLighting(
        srcPixels: IntArray,
        kernelResponse: FloatArray,
        profile: EmbossProfile,
        depthNorm: Float,
        outPixels: IntArray
    ) {
        val count = srcPixels.size
        val strength = depthNorm * profile.depthScale
        val colorMix = (profile.colorMix * depthNorm).coerceIn(0f, 1f)

        for (i in 0 until count) {
            val argb = srcPixels[i]
            val a = (argb ushr 24) and 0xFF
            if (a == 0) {
                outPixels[i] = 0
                continue
            }

            val r0 = ((argb ushr 16) and 0xFF).toFloat()
            val g0 = ((argb ushr 8) and 0xFF).toFloat()
            val b0 = (argb and 0xFF).toFloat()

            // Positive and negative directional gradient shading centered around mid-gray (128)
            val delta = kernelResponse[i] * strength * 128f
            val gray = (128f + delta).coerceIn(0f, 255f)
            val tintedR = (r0 + delta * 0.9f).coerceIn(0f, 255f)
            val tintedG = (g0 + delta * 0.9f).coerceIn(0f, 255f)
            val tintedB = (b0 + delta * 0.9f).coerceIn(0f, 255f)

            val ri = (tintedR * (1f - colorMix) + gray * colorMix).toInt().coerceIn(0, 255)
            val gi = (tintedG * (1f - colorMix) + gray * colorMix).toInt().coerceIn(0, 255)
            val bi = (tintedB * (1f - colorMix) + gray * colorMix).toInt().coerceIn(0, 255)
            outPixels[i] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }
}
