package com.example.core.depth.processing

import kotlin.math.min

/**
 * CPU-based Signed & Unsigned Distance Field generator using an O(W*H)
 * two-pass Chamfer transform over FloatArray buffers.
 */
object DistanceFieldGenerator {

    private const val INF = 1e6f
    private const val DIAG = 1.4142135f

    /**
     * Generates an inward distance field (positive distance from edge into opaque interior).
     * For opaque photos (no transparency), computes smooth distance to the nearest image boundary.
     */
    fun generateInwardDistance(
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        outDist: FloatArray
    ) {
        if (!hasAlphaMask) {
            for (y in 0 until height) {
                val dy = min(y, height - 1 - y)
                val row = y * width
                for (x in 0 until width) {
                    val dx = min(x, width - 1 - x)
                    outDist[row + x] = min(dx, dy).toFloat()
                }
            }
            return
        }

        val count = width * height
        for (i in 0 until count) {
            outDist[i] = if (alphaMask[i] >= 0.45f) INF else 0f
        }
        chamferPass(outDist, width, height)
    }

    /**
     * Generates a Signed Distance Field (positive inside shape, negative outside shape).
     */
    fun generateSignedDistance(
        alphaMask: FloatArray,
        width: Int,
        height: Int,
        hasAlphaMask: Boolean,
        tempOutside: FloatArray,
        outSigned: FloatArray
    ) {
        generateInwardDistance(alphaMask, width, height, hasAlphaMask, outSigned)
        if (!hasAlphaMask) return

        val count = width * height
        for (i in 0 until count) {
            tempOutside[i] = if (alphaMask[i] < 0.45f) INF else 0f
        }
        chamferPass(tempOutside, width, height)

        for (i in 0 until count) {
            val inside = outSigned[i]
            val outside = tempOutside[i]
            outSigned[i] = inside - outside
        }
    }

    private fun chamferPass(dist: FloatArray, width: Int, height: Int) {
        // Forward sweep (top-left -> bottom-right)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                var d = dist[idx]
                if (d == 0f) continue

                if (x > 0) {
                    val c = dist[idx - 1] + 1f
                    if (c < d) d = c
                }
                if (y > 0) {
                    val up = idx - width
                    val c = dist[up] + 1f
                    if (c < d) d = c
                    if (x > 0) {
                        val c2 = dist[up - 1] + DIAG
                        if (c2 < d) d = c2
                    }
                    if (x < width - 1) {
                        val c3 = dist[up + 1] + DIAG
                        if (c3 < d) d = c3
                    }
                }
                dist[idx] = d
            }
        }

        // Backward sweep (bottom-right -> top-left)
        for (y in height - 1 downTo 0) {
            val row = y * width
            for (x in width - 1 downTo 0) {
                val idx = row + x
                var d = dist[idx]
                if (d == 0f) continue

                if (x < width - 1) {
                    val c = dist[idx + 1] + 1f
                    if (c < d) d = c
                }
                if (y < height - 1) {
                    val down = idx + width
                    val c = dist[down] + 1f
                    if (c < d) d = c
                    if (x < width - 1) {
                        val c2 = dist[down + 1] + DIAG
                        if (c2 < d) d = c2
                    }
                    if (x > 0) {
                        val c3 = dist[down - 1] + DIAG
                        if (c3 < d) d = c3
                    }
                }
                dist[idx] = d
            }
        }
    }
}
