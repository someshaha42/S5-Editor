package com.example.core.depth.processing

import com.example.core.depth.DepthEffectProfile
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure CPU Blinn-Phong pixel shading renderer for 3D depth height-field surfaces.
 * Uses reusable FloatArray / IntArray buffers with zero per-pixel allocations.
 */
object CPUPixelRenderer {

    fun shadeSurface(
        srcPixels: IntArray,
        nx: FloatArray,
        ny: FloatArray,
        nz: FloatArray,
        profile: DepthEffectProfile,
        depthNorm: Float,
        isInset: Boolean,
        outPixels: IntArray
    ) {
        val count = srcPixels.size
        val lLen = sqrt(
            profile.lightX * profile.lightX +
                profile.lightY * profile.lightY +
                profile.lightZ * profile.lightZ
        ).coerceAtLeast(1e-5f)
        val lx = profile.lightX / lLen
        val ly = profile.lightY / lLen
        val lz = profile.lightZ / lLen

        val hxRaw = lx
        val hyRaw = ly
        val hzRaw = lz + 1f
        val hLen = sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-5f)
        val hx = hxRaw / hLen
        val hy = hyRaw / hLen
        val hz = hzRaw / hLen

        val flatDiffuse = lz
        val flatSpec = hz.coerceIn(0f, 1f).pow(profile.shininess)
        val strength = depthNorm.coerceIn(0f, 1f)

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

            val ndotl = (nx[i] * lx + ny[i] * ly + nz[i] * lz).coerceIn(0f, 1f)
            val ndoth = (nx[i] * hx + ny[i] * hy + nz[i] * hz).coerceIn(0f, 1f)
            val spec = ndoth.pow(profile.shininess)

            val diffDelta = (ndotl - flatDiffuse) * profile.diffuseStrength
            val specDelta = (spec - flatSpec) * profile.specularStrength

            val outR: Float
            val outG: Float
            val outB: Float

            if (isInset) {
                // Recessed cavity darkening on upper-left wall + bright inner lip catchlight
                val shade = diffDelta * 205f
                val cavity = (-diffDelta).coerceAtLeast(0f) * 68f * strength
                val rimHighlight = (spec * 115f * strength).coerceAtLeast(0f)
                outR = r0 + shade - cavity + rimHighlight
                outG = g0 + shade - cavity + rimHighlight
                outB = b0 + shade - cavity + rimHighlight
            } else {
                // Inflated 3D puffy rubber/balloon lighting: smooth lit dome + glossy specular sheen
                val lit = (1f + diffDelta * 0.85f).coerceIn(0.42f, 1.48f)
                val gloss = (spec * 195f * strength).coerceAtLeast(0f)
                val rimBounce = (1f - nz[i]).coerceIn(0f, 1f) * 44f * strength
                outR = r0 * lit + gloss + rimBounce * 0.72f
                outG = g0 * lit + gloss + rimBounce * 0.84f
                outB = b0 * lit + gloss + rimBounce
            }

            val ri = outR.toInt().coerceIn(0, 255)
            val gi = outG.toInt().coerceIn(0, 255)
            val bi = outB.toInt().coerceIn(0, 255)
            outPixels[i] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }
}
