package com.example.core.emboss

import kotlin.math.sqrt

/**
 * Computes surface gradients, 3x3 directional convolution responses, and normalized
 * 3D surface normals on CPU FloatArray buffers with zero per-pixel allocations.
 */
object GradientCalculator {

    /**
     * Calculates gradients using:
     *   Gx = H(x + 1, y) - H(x - 1, y)
     *   Gy = H(x, y + 1) - H(x, y)
     * and surface normals:
     *   N = normalize(-Gx, -Gy, 1)
     */
    fun computeNormals(
        heightMap: FloatArray,
        width: Int,
        height: Int,
        invertNormals: Boolean,
        outNx: FloatArray,
        outNy: FloatArray,
        outNz: FloatArray
    ) {
        val sign = if (invertNormals) -1f else 1f
        val maxX = width - 1
        val maxY = height - 1

        for (y in 0 until height) {
            val row = y * width
            val nextRow = (y + 1).coerceAtMost(maxY) * width
            for (x in 0 until width) {
                val idx = row + x
                val left = row + (x - 1).coerceAtLeast(0)
                val right = row + (x + 1).coerceAtMost(maxX)
                val below = nextRow + x

                val gx = (heightMap[right] - heightMap[left]) * sign
                val gy = (heightMap[below] - heightMap[idx]) * sign

                val vx = -gx
                val vy = -gy
                val vz = 1f
                val invLen = 1f / sqrt(vx * vx + vy * vy + vz * vz)

                outNx[idx] = vx * invLen
                outNy[idx] = vy * invLen
                outNz[idx] = vz * invLen
            }
        }
    }

    /**
     * Evaluates a 3x3 directional convolution kernel (e.g. [-2,-1,0; -1,0,1; 0,1,2])
     * directly across the normalized surface profile buffer.
     */
    fun convolve3x3(
        profile: FloatArray,
        width: Int,
        height: Int,
        kernel: IntArray,
        outResponse: FloatArray
    ) {
        val k0 = kernel[0].toFloat()
        val k1 = kernel[1].toFloat()
        val k2 = kernel[2].toFloat()
        val k3 = kernel[3].toFloat()
        val k4 = kernel[4].toFloat()
        val k5 = kernel[5].toFloat()
        val k6 = kernel[6].toFloat()
        val k7 = kernel[7].toFloat()
        val k8 = kernel[8].toFloat()

        // Normalize kernel magnitude so Depth maps consistently across styles
        val normFactor = 1f / 4f
        val maxX = width - 1
        val maxY = height - 1

        for (y in 0 until height) {
            val y0 = (y - 1).coerceAtLeast(0) * width
            val y1 = y * width
            val y2 = (y + 1).coerceAtMost(maxY) * width

            for (x in 0 until width) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = x
                val x2 = (x + 1).coerceAtMost(maxX)

                val sum =
                    profile[y0 + x0] * k0 + profile[y0 + x1] * k1 + profile[y0 + x2] * k2 +
                    profile[y1 + x0] * k3 + profile[y1 + x1] * k4 + profile[y1 + x2] * k5 +
                    profile[y2 + x0] * k6 + profile[y2 + x1] * k7 + profile[y2 + x2] * k8

                outResponse[y1 + x] = sum * normFactor
            }
        }
    }
}
