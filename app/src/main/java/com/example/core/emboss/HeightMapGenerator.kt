package com.example.core.emboss

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Generates normalized surface height profiles P(x, y) on the CPU.
 *
 * Supports BOTH:
 * 1. Alpha-mask-based height generation & distance fields (for text, logos, transparent PNGs/shapes).
 * 2. Luminance-based height generation (for opaque photographic images).
 */
object HeightMapGenerator {

    private const val INF_DIST = 1e6f
    private const val DIAG_COST = 1.4142135f

    /**
     * Generates the normalized profile buffer P(x, y) for [profile], plus an optional
     * outward bevel mask for [EmbossStyle.OUTER_BEVEL_RAISED_EMBOSS] on transparent objects.
     */
    fun generateProfile(
        srcPixels: IntArray,
        width: Int,
        height: Int,
        profile: EmbossProfile,
        hasAlphaMask: Boolean,
        lumBuffer: FloatArray,
        alphaBuffer: FloatArray,
        tempBufferA: FloatArray,
        tempBufferB: FloatArray,
        outProfile: FloatArray,
        outOuterRimMask: FloatArray?
    ) {
        val count = width * height
        // Extract normalized luminance and alpha mask in a single pass
        for (i in 0 until count) {
            val c = srcPixels[i]
            val a = ((c ushr 24) and 0xFF) / 255f
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            alphaBuffer[i] = a
            lumBuffer[i] = (0.299f * r + 0.587f * g + 0.114f * b)
        }

        val minDim = min(width, height).toFloat().coerceAtLeast(1f)
        val bevelRadius = (minDim * profile.bevelRadiusFraction).coerceAtLeast(profile.minBevelPx)

        when (profile.mode) {
            HeightProfileMode.KERNEL_CONVOLUTION -> {
                // Use alpha-weighted luminance for transparent inputs, pure luminance for photos
                for (i in 0 until count) {
                    outProfile[i] = if (hasAlphaMask) {
                        (lumBuffer[i] * 0.65f + alphaBuffer[i] * 0.35f) * alphaBuffer[i]
                    } else {
                        lumBuffer[i]
                    }
                }
            }

            HeightProfileMode.INWARD_SMOOTH_BEVEL -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = true, outDist = tempBufferA)
                    for (i in 0 until count) {
                        val t = (tempBufferA[i] / bevelRadius).coerceIn(0f, 1f)
                        // Smooth Hermite rounded inner bevel curve
                        outProfile[i] = t * t * (3f - 2f * t)
                    }
                } else {
                    // Photographic opaque input: combine luminance relief + smooth rounded border bevel
                    for (i in 0 until count) {
                        val edgeDist = edgeDistance(i % width, i / width, width, height)
                        val t = (edgeDist / bevelRadius).coerceIn(0f, 1f)
                        val frameBevel = t * t * (3f - 2f * t)
                        outProfile[i] = lumBuffer[i] * 0.55f + frameBevel * 0.45f
                    }
                }
            }

            HeightProfileMode.OUTWARD_RAISED_BEVEL -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = false, outDist = tempBufferA)
                    for (i in 0 until count) {
                        val d = tempBufferA[i]
                        val rim = (1f - (d / bevelRadius).coerceIn(0f, 1f))
                        val raised = if (alphaBuffer[i] > 0.5f) 1f else (rim * rim * (3f - 2f * rim))
                        outProfile[i] = raised
                        if (outOuterRimMask != null) {
                            outOuterRimMask[i] = rim * rim * (3f - 2f * rim)
                        }
                    }
                } else {
                    // Opaque photo: crisp raised outer platform with strong directional bevel edge
                    for (i in 0 until count) {
                        val x = i % width
                        val y = i / width
                        val edgeDist = edgeDistance(x, y, width, height)
                        val rimT = (edgeDist / (bevelRadius * 1.15f)).coerceIn(0f, 1f)
                        val platform = sqrt(1f - (1f - rimT) * (1f - rimT))
                        // Highlight photographic subject contours lightly on top of the raised slab
                        outProfile[i] = platform * 0.68f + lumBuffer[i] * 0.32f
                        if (outOuterRimMask != null) {
                            outOuterRimMask[i] = 1f - rimT
                        }
                    }
                }
            }

            HeightProfileMode.PILLOW_DOME -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = true, outDist = tempBufferA)
                    computeDistanceField(alphaBuffer, width, height, inside = false, outDist = tempBufferB)
                    for (i in 0 until count) {
                        val innerT = (tempBufferA[i] / bevelRadius).coerceIn(0f, 1f)
                        val outerT = (tempBufferB[i] / (bevelRadius * 0.65f)).coerceIn(0f, 1f)
                        // Raised curved center dome + subtle sunken boundary groove
                        val dome = sin((innerT * PI * 0.5).toFloat())
                        val valley = if (alphaBuffer[i] <= 0.5f) -0.25f * (1f - outerT) else 0f
                        outProfile[i] = dome + valley
                    }
                } else {
                    // Opaque photo: pillow dome curvature centered around frame + luminance contour
                    val cx = (width - 1) * 0.5f
                    val cy = (height - 1) * 0.5f
                    val invMaxX = 1f / cx.coerceAtLeast(1f)
                    val invMaxY = 1f / cy.coerceAtLeast(1f)
                    for (i in 0 until count) {
                        val nx = ((i % width) - cx) * invMaxX
                        val ny = ((i / width) - cy) * invMaxY
                        val r = sqrt(nx * nx + ny * ny).coerceIn(0f, 1.414f)
                        val dome = cos((r * 0.78f * PI * 0.5).toFloat()).coerceAtLeast(0f)
                        outProfile[i] = dome * 0.62f + lumBuffer[i] * 0.38f
                    }
                }
            }

            HeightProfileMode.CHISEL_LINEAR -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = true, outDist = tempBufferA)
                    for (i in 0 until count) {
                        // Piecewise-linear hard bevel ramp -> sharp angular facets
                        val t = (tempBufferA[i] / bevelRadius).coerceIn(0f, 1f)
                        outProfile[i] = when {
                            t < 0.45f -> t * 1.45f
                            t < 0.90f -> 0.6525f + (t - 0.45f) * 0.772f
                            else -> 1f
                        }
                    }
                } else {
                    // Photo: crisp piecewise-linear luminance quantization + angular edge bevel
                    for (i in 0 until count) {
                        val edgeDist = edgeDistance(i % width, i / width, width, height)
                        val frameFacet = (edgeDist / bevelRadius).coerceIn(0f, 1f)
                        val lum = lumBuffer[i]
                        // Sharpen tonal transitions into faceted ridges
                        val sharpLum = when {
                            lum < 0.33f -> lum * 0.55f
                            lum < 0.67f -> 0.1815f + (lum - 0.33f) * 1.85f
                            else -> 0.8105f + (lum - 0.67f) * 0.57f
                        }.coerceIn(0f, 1f)
                        outProfile[i] = frameFacet * 0.52f + sharpLum * 0.48f
                    }
                }
            }

            HeightProfileMode.INVERTED_DEBOSS -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = true, outDist = tempBufferA)
                    for (i in 0 until count) {
                        val t = (tempBufferA[i] / bevelRadius).coerceIn(0f, 1f)
                        // Inverse raised profile: deeply pressed inward from boundary
                        val smooth = t * t * (3f - 2f * t)
                        outProfile[i] = 1f - smooth
                    }
                } else {
                    for (i in 0 until count) {
                        val edgeDist = edgeDistance(i % width, i / width, width, height)
                        val t = (edgeDist / bevelRadius).coerceIn(0f, 1f)
                        val frameRecess = t * t * (3f - 2f * t)
                        outProfile[i] = (1f - lumBuffer[i]) * 0.58f + frameRecess * 0.42f
                    }
                }
            }

            HeightProfileMode.ROUND_BUBBLE -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = true, outDist = tempBufferA)
                    for (i in 0 until count) {
                        // Circular arc spherical dome -> soft, inflated, glossy bubble edges
                        val t = (tempBufferA[i] / bevelRadius).coerceIn(0f, 1f)
                        val inv = 1f - t
                        outProfile[i] = sqrt((1f - inv * inv).coerceAtLeast(0f))
                    }
                } else {
                    for (i in 0 until count) {
                        val edgeDist = edgeDistance(i % width, i / width, width, height)
                        val t = (edgeDist / (bevelRadius * 1.1f)).coerceIn(0f, 1f)
                        val inv = 1f - t
                        val bubbleFrame = sqrt((1f - inv * inv).coerceAtLeast(0f))
                        // Smooth curved luminance dome
                        val l = lumBuffer[i]
                        val inflatedLum = sqrt((l * (2f - l)).coerceAtLeast(0f))
                        outProfile[i] = bubbleFrame * 0.55f + inflatedLum * 0.45f
                    }
                }
            }

            HeightProfileMode.METALLIC_DIRECTIONAL -> {
                if (hasAlphaMask) {
                    computeDistanceField(alphaBuffer, width, height, inside = true, outDist = tempBufferA)
                    for (i in 0 until count) {
                        val t = (tempBufferA[i] / bevelRadius).coerceIn(0f, 1f)
                        // Sharp bevel rim + directional tonal contour for crisp chrome reflections
                        val rim = t * t * (3f - 2f * t)
                        outProfile[i] = rim * 0.62f + lumBuffer[i] * 0.38f
                    }
                } else {
                    // Photo: high-contrast directional relief accentuating highlights & edges
                    for (i in 0 until count) {
                        val l = lumBuffer[i]
                        // Subtle S-curve enhances metallic ridges
                        val sCurve = l * l * (3f - 2f * l)
                        val edgeDist = edgeDistance(i % width, i / width, width, height)
                        val edgeBevel = (edgeDist / bevelRadius).coerceIn(0f, 1f)
                        outProfile[i] = sCurve * 0.72f + edgeBevel * 0.28f
                    }
                }
            }
        }

        // Apply optional separable box smoothing directly onto P(x,y)
        if (profile.smoothPasses > 0 && profile.smoothRadius > 0) {
            repeat(profile.smoothPasses) {
                separableBoxBlur(outProfile, tempBufferA, width, height, profile.smoothRadius)
            }
        }
    }

    /**
     * Multiplies normalized profile P(x,y) by user Depth scalar D: H(x,y) = D * P(x,y).
     */
    fun scaleHeightMap(
        profileBuffer: FloatArray,
        depthNorm: Float,
        depthScale: Float,
        outHeight: FloatArray
    ) {
        val d = depthNorm.coerceIn(0f, 1f) * depthScale
        for (i in profileBuffer.indices) {
            outHeight[i] = d * profileBuffer[i]
        }
    }

    private fun edgeDistance(x: Int, y: Int, width: Int, height: Int): Float {
        val dx = min(x, width - 1 - x)
        val dy = min(y, height - 1 - y)
        return min(dx, dy).toFloat()
    }

    /**
     * Fast two-pass Chamfer 3-4-like distance transform (O(W*H)) on CPU FloatArray.
     * - When [inside] = true, computes distance from every opaque pixel to the nearest transparent pixel.
     * - When [inside] = false, computes distance from every transparent pixel to the nearest opaque pixel.
     */
    private fun computeDistanceField(
        alpha: FloatArray,
        width: Int,
        height: Int,
        inside: Boolean,
        outDist: FloatArray
    ) {
        val threshold = 0.5f
        for (i in 0 until width * height) {
            val isOpaque = alpha[i] >= threshold
            val isSource = if (inside) !isOpaque else isOpaque
            outDist[i] = if (isSource) 0f else INF_DIST
        }

        // Forward pass (top-left -> bottom-right)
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
                        val c2 = outDist[up - 1] + DIAG_COST
                        if (c2 < d) d = c2
                    }
                    if (x < width - 1) {
                        val c3 = outDist[up + 1] + DIAG_COST
                        if (c3 < d) d = c3
                    }
                }
                outDist[idx] = d
            }
        }

        // Backward pass (bottom-right -> top-left)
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
                        val c2 = outDist[down + 1] + DIAG_COST
                        if (c2 < d) d = c2
                    }
                    if (x > 0) {
                        val c3 = outDist[down - 1] + DIAG_COST
                        if (c3 < d) d = c3
                    }
                }
                outDist[idx] = d
            }
        }
    }

    /**
     * Optimized separable horizontal + vertical sliding-window box blur on FloatArray.
     * Complexity is strictly O(W*H) independent of [radius].
     */
    fun separableBoxBlur(
        data: FloatArray,
        temp: FloatArray,
        width: Int,
        height: Int,
        radius: Int
    ) {
        if (radius <= 0 || width <= 1 || height <= 1) return
        val window = (radius * 2 + 1).toFloat()
        val invWindow = 1f / window

        // Horizontal pass: data -> temp
        for (y in 0 until height) {
            val row = y * width
            var sum = 0f
            for (k in -radius..radius) {
                val sx = k.coerceIn(0, width - 1)
                sum += data[row + sx]
            }
            temp[row] = sum * invWindow
            for (x in 1 until width) {
                val addX = (x + radius).coerceAtMost(width - 1)
                val subX = (x - radius - 1).coerceAtLeast(0)
                sum += data[row + addX] - data[row + subX]
                temp[row + x] = sum * invWindow
            }
        }

        // Vertical pass: temp -> data
        for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) {
                val sy = k.coerceIn(0, height - 1)
                sum += temp[sy * width + x]
            }
            data[x] = sum * invWindow
            for (y in 1 until height) {
                val addY = (y + radius).coerceAtMost(height - 1)
                val subY = (y - radius - 1).coerceAtLeast(0)
                sum += temp[addY * width + x] - temp[subY * width + x]
                data[y * width + x] = sum * invWindow
            }
        }
    }
}
