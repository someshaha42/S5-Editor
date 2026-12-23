package com.example.core.effects

import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import com.example.core.depth.processing.DistanceFieldGenerator
import com.example.core.depth.processing.GradientCalculator
import com.example.core.depth.processing.SurfaceNormalCalculator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure CPU implementations for Effects 8–12:
 * 8. Glass Depth
 * 9. Neumorphism
 * 10. Glossy Plastic
 * 11. Chrome Depth
 * 12. Perspective Depth
 *
 * Preserves original alpha transparency and keeps all pixel math strictly on CPU arrays.
 */
object SurfaceDepthEffectsRenderer {

    /**
     * 8. Glass Depth
     * Refracts source pixels using surface normals (refractionStrength = 3f scaled cleanly),
     * layers cool optical Fresnel edge tinting and crisp curved glass specular highlights.
     */
    fun renderGlassDepth(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        intensity: Float,
        heightMap: FloatArray,
        gx: FloatArray,
        gy: FloatArray,
        nx: FloatArray,
        ny: FloatArray,
        nz: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        buildRoundedHeightField(
            srcPixels, alphaMask, width, height, hasAlphaMask,
            radiusPx = (min(width, height) * 0.10f).coerceAtLeast(8f),
            luminanceWeight = 0.25f,
            outHeight = heightMap,
            temp = temp
        )
        GradientCalculator.computeGradients(heightMap, width, height, gx, gy)
        val reliefGain = 2.6f * (0.4f + 1.0f * t)
        for (i in 0 until count) {
            gx[i] *= reliefGain
            gy[i] *= reliefGain
        }
        SurfaceNormalCalculator.computeNormals(gx, gy, count, invertDirection = false, nx, ny, nz)

        val scale = UnifiedEffectsProcessor.referenceScale(width, height)
        val refractionStrength = 3f * scale * (0.4f + 1.8f * t)

        // Primary key light (upper-left) & subtle secondary rim light (lower-right)
        val lx1 = -0.50f; val ly1 = -0.62f; val lz1 = 0.60f
        val hx1 = lx1; val hy1 = ly1; val hz1 = lz1 + 1f
        val invH1 = 1f / sqrt(hx1 * hx1 + hy1 * hy1 + hz1 * hz1)
        val nhx1 = hx1 * invH1; val nhy1 = hy1 * invH1; val nhz1 = hz1 * invH1

        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val origA = (srcPixels[idx] ushr 24) and 0xFF
                if (origA <= 0) {
                    outPixels[idx] = 0
                    continue
                }

                val normalX = nx[idx]
                val normalY = ny[idx]
                val normalZ = nz[idx]

                // Normal-based glass refraction offset (slight chromatic dispersion R/G/B)
                val rx = (x + normalX * refractionStrength * 1.12f).coerceIn(0f, (width - 1).toFloat())
                val ry = (y + normalY * refractionStrength * 1.12f).coerceIn(0f, (height - 1).toFloat())
                val gxCoord = (x + normalX * refractionStrength).coerceIn(0f, (width - 1).toFloat())
                val gyCoord = (y + normalY * refractionStrength).coerceIn(0f, (height - 1).toFloat())
                val bx = (x + normalX * refractionStrength * 0.86f).coerceIn(0f, (width - 1).toFloat())
                val by = (y + normalY * refractionStrength * 0.86f).coerceIn(0f, (height - 1).toFloat())

                val cR = (CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, rx, ry) ushr 16) and 0xFF
                val cG = (CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, gxCoord, gyCoord) ushr 8) and 0xFF
                val cB = CPUImageCompositor.sampleColorBilinear(srcPixels, width, height, bx, by) and 0xFF

                // Fresnel edge glow characteristic of thick refractive glass
                val fresnel = (1f - normalZ).coerceIn(0f, 1f).pow(1.65f)
                val ndh1 = max(0f, normalX * nhx1 + normalY * nhy1 + normalZ * nhz1)
                val spec = ndh1.pow(36f) * (0.65f + 0.55f * t)
                val glassBand = (sin((y.toFloat() / height - x.toFloat() / width * 0.6f) * 3.14159f) * 0.5f + 0.5f).pow(4f) * 0.14f * t

                val tintStrength = 0.20f * t
                var outR = cR * (1f - tintStrength) + 210f * tintStrength + (fresnel * 115f + spec * 255f + glassBand * 185f)
                var outG = cG * (1f - tintStrength) + 236f * tintStrength + (fresnel * 135f + spec * 255f + glassBand * 215f)
                var outB = cB * (1f - tintStrength) + 255f * tintStrength + (fresnel * 165f + spec * 255f + glassBand * 255f)

                // Dark crisp refraction rim line on lower-right slope
                val rimDark = max(0f, normalX * 0.55f + normalY * 0.65f) * fresnel * 0.35f * t
                outR *= (1f - rimDark)
                outG *= (1f - rimDark)
                outB *= (1f - rimDark * 0.85f)

                outPixels[idx] = UnifiedEffectsProcessor.packRgb(origA, outR, outG, outB)
            }
        }
    }

    /**
     * 9. Neumorphism
     * Combines directional soft LIGHT highlight (top-left) and directional soft DARK shade (bottom-right)
     * around & over the object silhouette for a clean sculpted tactile relief.
     */
    fun renderNeumorphism(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        intensity: Float,
        lightBuf: FloatArray,
        darkBuf: FloatArray,
        heightMap: FloatArray,
        temp: FloatArray,
        fgPixels: IntArray,
        fgAlpha: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        val scale = UnifiedEffectsProcessor.referenceScale(width, height)
        val activeFg: IntArray
        val activeAlpha: FloatArray
        if (!hasAlphaMask) {
            val pad = (min(width, height) * 0.14f).coerceAtLeast(10f)
            UnifiedEffectsProcessor.buildPaddedOpaqueFrame(
                srcPixels, width, height, pad, pad, pad, pad, fgPixels, fgAlpha
            )
            activeFg = fgPixels
            activeAlpha = fgAlpha
        } else {
            activeFg = srcPixels
            activeAlpha = alphaMask
        }

        val off = 11f * scale * (0.35f + 0.95f * t)
        val blurSigma = 14f * scale * (0.4f + 0.8f * t) * 0.55f

        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                // Top-left LIGHT highlight mask
                lightBuf[idx] = AlphaMaskGenerator.sampleBilinear(activeAlpha, width, height, x + off, y + off)
                // Bottom-right DARK shadow mask
                darkBuf[idx] = AlphaMaskGenerator.sampleBilinear(activeAlpha, width, height, x - off, y - off)
            }
        }

        UnifiedEffectsProcessor.gaussianBlur(lightBuf, temp, width, height, blurSigma)
        UnifiedEffectsProcessor.gaussianBlur(darkBuf, temp, width, height, blurSigma)

        // Subtle curved inner surface dome so the foreground itself feels soft & extruded
        DistanceFieldGenerator.generateInwardDistance(activeAlpha, width, height, hasAlphaMask = true, outDist = heightMap)
        val domeR = (min(width, height) * 0.14f).coerceAtLeast(6f)
        for (i in 0 until count) {
            val normD = (heightMap[i] / domeR).coerceIn(0f, 1f)
            heightMap[i] = normD * (2f - normD)
        }
        UnifiedEffectsProcessor.gaussianBlur(heightMap, temp, width, height, 3.0f * scale)

        val lightStrength = 0.42f + 0.40f * t
        val darkStrength = 0.44f + 0.38f * t
        val maxX = width - 1
        val maxY = height - 1

        for (y in 0 until height) {
            val row = y * width
            val upRow = (y - 1).coerceAtLeast(0) * width
            val dnRow = (y + 1).coerceAtMost(maxY) * width
            for (x in 0 until width) {
                val idx = row + x
                val bgL = lightBuf[idx] * lightStrength
                val bgD = darkBuf[idx] * darkStrength

                // Blend outer light glow (soft cool white) + outer dark shade
                val darkArgb = if (bgD > 0.005f) {
                    val a = (bgD.coerceIn(0f, 1f) * 255f).toInt()
                    (a shl 24) or 0x0A0E18
                } else 0
                val lightArgb = if (bgL > 0.005f) {
                    val a = (bgL.coerceIn(0f, 1f) * 255f).toInt()
                    (a shl 24) or 0xF4F7FF
                } else 0
                val combinedOuter = CPUImageCompositor.compositeSrcOver(lightArgb, darkArgb)

                val fg = activeFg[idx]
                val fgA = (fg ushr 24) and 0xFF
                if (fgA <= 0) {
                    outPixels[idx] = combinedOuter
                    continue
                }

                // Soft inner bevel directional shading
                val gxVal = heightMap[row + (x + 1).coerceAtMost(maxX)] - heightMap[row + (x - 1).coerceAtLeast(0)]
                val gyVal = heightMap[dnRow + x] - heightMap[upRow + x]
                val bevel = (-gxVal * 0.707f - gyVal * 0.707f) * 85f * (0.4f + 0.8f * t)

                val fr = ((fg ushr 16) and 0xFF) + bevel
                val fgCh = ((fg ushr 8) and 0xFF) + bevel
                val fb = (fg and 0xFF) + bevel
                val shadedFg = UnifiedEffectsProcessor.packRgb(fgA, fr, fgCh, fb)
                outPixels[idx] = CPUImageCompositor.compositeSrcOver(shadedFg, combinedOuter)
            }
        }
    }

    /**
     * 10. Glossy Plastic
     * High-smoothness specular highlight (smoothness = 0.8f) + clear-coat sheen
     * composited over a softly domed height profile while preserving exact alpha transparency.
     */
    fun renderGlossyPlastic(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        intensity: Float,
        heightMap: FloatArray,
        gx: FloatArray,
        gy: FloatArray,
        nx: FloatArray,
        ny: FloatArray,
        nz: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        buildRoundedHeightField(
            srcPixels, alphaMask, width, height, hasAlphaMask,
            radiusPx = (min(width, height) * 0.16f).coerceAtLeast(10f),
            luminanceWeight = 0.18f,
            outHeight = heightMap,
            temp = temp
        )
        GradientCalculator.computeGradients(heightMap, width, height, gx, gy)
        val slopeGain = 2.8f * (0.45f + 0.85f * t)
        for (i in 0 until count) {
            gx[i] *= slopeGain
            gy[i] *= slopeGain
        }
        SurfaceNormalCalculator.computeNormals(gx, gy, count, invertDirection = false, nx, ny, nz)

        val smoothness = 0.8f
        val specPower = 18f + smoothness * 95f // ~94f crisp glossy plastic lobe
        val lx = -0.45f; val ly = -0.60f; val lz = 0.66f
        val hx = lx; val hy = ly; val hz = lz + 1f
        val invH = 1f / sqrt(hx * hx + hy * hy + hz * hz)
        val nhx = hx * invH; val nhy = hy * invH; val nhz = hz * invH

        for (y in 0 until height) {
            val row = y * width
            val nyNorm = y.toFloat() / height.coerceAtLeast(1)
            for (x in 0 until width) {
                val idx = row + x
                val orig = srcPixels[idx]
                val a = (orig ushr 24) and 0xFF
                if (a <= 0) {
                    outPixels[idx] = 0
                    continue
                }

                val normalX = nx[idx]
                val normalY = ny[idx]
                val normalZ = nz[idx]

                val ndl = (normalX * lx + normalY * ly + normalZ * lz).coerceIn(0f, 1f)
                val diffuse = 0.82f + 0.30f * (ndl - 0.55f) * t
                val ndh = max(0f, normalX * nhx + normalY * nhy + normalZ * nhz)
                val tightSpec = ndh.pow(specPower) * (0.75f + 0.65f * t)
                val broadCoat = ndh.pow(10f) * 0.24f * t

                // Characteristic glossy curved top sheen band
                val topSheen = (1f - UnifiedEffectsProcessor.smoothstep(0.06f, 0.44f, nyNorm)) *
                    (0.18f * t) * normalZ

                val rim = (1f - normalZ).coerceIn(0f, 1f).pow(2.2f) * 0.16f * t
                val totalHighlight = (tightSpec + broadCoat + topSheen + rim) * 255f

                var r = ((orig ushr 16) and 0xFF) * diffuse
                var g = ((orig ushr 8) and 0xFF) * diffuse
                var b = (orig and 0xFF) * diffuse

                // Subtle saturation pop typical of polished glossy acrylic/plastic
                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                val sat = 1f + 0.18f * t
                r = lum + (r - lum) * sat + totalHighlight
                g = lum + (g - lum) * sat + totalHighlight
                b = lum + (b - lum) * sat + totalHighlight

                outPixels[idx] = UnifiedEffectsProcessor.packRgb(a, r, g, b)
            }
        }
    }

    /**
     * 11. Chrome Depth
     * Generates a high-contrast reflective metallic environment gradient from the source luminance
     * and sculpted surface normals with dual-lobe metallic highlights.
     */
    fun renderChromeDepth(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        intensity: Float,
        heightMap: FloatArray,
        gx: FloatArray,
        gy: FloatArray,
        nx: FloatArray,
        ny: FloatArray,
        nz: FloatArray,
        temp: FloatArray,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        buildRoundedHeightField(
            srcPixels, alphaMask, width, height, hasAlphaMask,
            radiusPx = (min(width, height) * 0.11f).coerceAtLeast(8f),
            luminanceWeight = 0.65f,
            outHeight = heightMap,
            temp = temp
        )
        GradientCalculator.computeGradients(heightMap, width, height, gx, gy)
        val relief = 3.6f * (0.45f + 1.0f * t)
        for (i in 0 until count) {
            gx[i] *= relief
            gy[i] *= relief
        }
        SurfaceNormalCalculator.computeNormals(gx, gy, count, invertDirection = false, nx, ny, nz)

        val lx1 = -0.52f; val ly1 = -0.68f; val lz1 = 0.52f
        val invH1 = 1f / sqrt(lx1 * lx1 + ly1 * ly1 + (lz1 + 1f) * (lz1 + 1f))
        val hx1 = lx1 * invH1; val hy1 = ly1 * invH1; val hz1 = (lz1 + 1f) * invH1

        val lx2 = 0.58f; val ly2 = 0.42f; val lz2 = 0.69f
        val invH2 = 1f / sqrt(lx2 * lx2 + ly2 * ly2 + (lz2 + 1f) * (lz2 + 1f))
        val hx2 = lx2 * invH2; val hy2 = ly2 * invH2; val hz2 = (lz2 + 1f) * invH2

        for (y in 0 until height) {
            val row = y * width
            val vy = y.toFloat() / height.coerceAtLeast(1)
            for (x in 0 until width) {
                val idx = row + x
                val orig = srcPixels[idx]
                val a = (orig ushr 24) and 0xFF
                if (a <= 0) {
                    outPixels[idx] = 0
                    continue
                }

                val oR = ((orig ushr 16) and 0xFF).toFloat()
                val oG = ((orig ushr 8) and 0xFF).toFloat()
                val oB = (orig and 0xFF).toFloat()
                val lum = (0.299f * oR + 0.587f * oG + 0.114f * oB) / 255f

                val normalX = nx[idx]
                val normalY = ny[idx]
                val normalZ = nz[idx]

                // Metallic reflection lookup coordinate combining normal tilt + vertical horizon
                val envCoord = (0.5f + normalY * 0.48f + (vy - 0.5f) * 0.35f + (lum - 0.5f) * 0.55f).coerceIn(0f, 1f)
                val (mR, mG, mB) = sampleChromeGradient(envCoord)

                val spec1 = max(0f, normalX * hx1 + normalY * hy1 + normalZ * hz1).pow(42f) * 235f * t
                val spec2 = max(0f, normalX * hx2 + normalY * hy2 + normalZ * hz2).pow(28f) * 155f * t
                val edgeContrast = (1f - abs(normalZ - 0.45f) * 1.4f).coerceIn(0f, 1f) * 28f * t

                val blend = 0.25f + 0.68f * t
                val r = oR * (1f - blend) + mR * blend + spec1 + spec2 + edgeContrast
                val g = oG * (1f - blend) + mG * blend + spec1 + spec2 + edgeContrast
                val b = oB * (1f - blend) + mB * blend + spec1 * 1.04f + spec2 * 1.08f + edgeContrast

                outPixels[idx] = UnifiedEffectsProcessor.packRgb(a, r, g, b)
            }
        }
    }

    /**
     * 12. Perspective Depth
     * Applies a pure-CPU projective matrix tilt warp (depth = 0.35f scaled cleanly by intensity)
     * with bilinear RGBA sampling, subtle receding depth shading, and clean alpha edges.
     */
    fun renderPerspectiveDepth(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        intensity: Float,
        outPixels: IntArray
    ) {
        val count = width * height
        val t = (intensity / 100f).coerceIn(0f, 1f)
        if (t <= 0.005f) {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        val depthFactor = 0.35f * (0.25f + 1.15f * t)
        val cx = width * 0.5f
        val cy = height * 0.5f
        val maxDim = max(width, height).toFloat().coerceAtLeast(1f)

        // Centered projective matrix tilting top edge into depth and bottom edge slightly forward
        val m = createPerspectiveMatrix(depth = depthFactor, maxDim = maxDim)
        val inv = UnifiedEffectsProcessor.invert3x3(m) ?: run {
            System.arraycopy(srcPixels, 0, outPixels, 0, count)
            return
        }

        for (y in 0 until height) {
            val row = y * width
            val dy = y - cy
            for (x in 0 until width) {
                val dx = x - cx
                val w = inv[6] * dx + inv[7] * dy + inv[8]
                val idx = row + x
                if (w > 1e-4f) {
                    val sx = (inv[0] * dx + inv[1] * dy + inv[2]) / w + cx
                    val sy = (inv[3] * dx + inv[4] * dy + inv[5]) / w + cy
                    val sampled = UnifiedEffectsProcessor.sampleArgbBilinearTransparent(srcPixels, width, height, sx, sy)
                    val a = (sampled ushr 24) and 0xFF
                    if (a <= 0) {
                        outPixels[idx] = 0
                    } else {
                        // Subtle physically-consistent shading across tilted depth axis
                        val vNorm = (sy / height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val shade = (1f - (1f - vNorm) * 0.28f * t).coerceIn(0.65f, 1.05f)
                        val highlight = (vNorm * 16f * t)
                        val r = ((sampled ushr 16) and 0xFF) * shade + highlight
                        val g = ((sampled ushr 8) and 0xFF) * shade + highlight
                        val b = (sampled and 0xFF) * shade + highlight * 1.05f
                        outPixels[idx] = UnifiedEffectsProcessor.packRgb(a, r, g, b)
                    }
                } else {
                    outPixels[idx] = 0
                }
            }
        }
    }

    /**
     * Generates a clean centered 3x3 CPU projective perspective matrix.
     */
    private fun createPerspectiveMatrix(depth: Float, maxDim: Float): FloatArray {
        val pX = (depth * 0.28f) / maxDim
        val pY = -(depth * 0.55f) / maxDim
        val scale = (1f - depth * 0.20f).coerceIn(0.76f, 0.96f)
        return floatArrayOf(
            scale, 0.04f * depth, 0f,
            0f, scale * (1f - depth * 0.08f), 0f,
            pX, pY, 1f
        )
    }

    private fun buildRoundedHeightField(
        srcPixels: IntArray,
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        radiusPx: Float,
        luminanceWeight: Float,
        outHeight: FloatArray,
        temp: FloatArray
    ) {
        val count = width * height
        DistanceFieldGenerator.generateInwardDistance(alphaMask, width, height, hasAlphaMask, outHeight)
        val invR = 1f / radiusPx.coerceAtLeast(1f)
        val wLum = luminanceWeight.coerceIn(0f, 0.9f)
        val wShape = 1f - wLum

        for (i in 0 until count) {
            val nd = (outHeight[i] * invR).coerceIn(0f, 1f)
            val dome = sqrt((nd * (2f - nd)).coerceIn(0f, 1f))
            val argb = srcPixels[i]
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            outHeight[i] = (dome * wShape + lum * wLum) * (if (hasAlphaMask) alphaMask[i] else 1f)
        }
        val blurSigma = (UnifiedEffectsProcessor.referenceScale(width, height) * 2.2f).coerceIn(0.8f, 6f)
        UnifiedEffectsProcessor.gaussianBlur(outHeight, temp, width, height, blurSigma)
    }

    /** Multi-band reflective chrome horizon curve (deep charcoal -> bright sky -> dark horizon -> silver glint). */
    private fun sampleChromeGradient(tRaw: Float): Triple<Float, Float, Float> {
        val t = tRaw.coerceIn(0f, 1f)
        return when {
            t < 0.22f -> lerpColor(t / 0.22f, 232f, 240f, 250f, 128f, 148f, 172f)
            t < 0.44f -> lerpColor((t - 0.22f) / 0.22f, 128f, 148f, 172f, 248f, 250f, 255f)
            t < 0.52f -> lerpColor((t - 0.44f) / 0.08f, 248f, 250f, 255f, 34f, 40f, 52f)
            t < 0.72f -> lerpColor((t - 0.52f) / 0.20f, 34f, 40f, 52f, 140f, 146f, 158f)
            else -> lerpColor((t - 0.72f) / 0.28f, 140f, 146f, 158f, 235f, 236f, 240f)
        }
    }

    private fun lerpColor(
        f: Float,
        r0: Float, g0: Float, b0: Float,
        r1: Float, g1: Float, b1: Float
    ): Triple<Float, Float, Float> = Triple(
        r0 + (r1 - r0) * f,
        g0 + (g1 - g0) * f,
        b0 + (b1 - b0) * f
    )
}
