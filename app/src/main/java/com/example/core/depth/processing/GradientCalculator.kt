package com.example.core.depth.processing

/**
 * Computes central-difference surface gradients (Gx, Gy) from a CPU FloatArray height map.
 */
object GradientCalculator {

    fun computeGradients(
        heightMap: FloatArray,
        width: Int,
        height: Int,
        outGx: FloatArray,
        outGy: FloatArray
    ) {
        val maxX = width - 1
        val maxY = height - 1
        for (y in 0 until height) {
            val row = y * width
            val upRow = (y - 1).coerceAtLeast(0) * width
            val downRow = (y + 1).coerceAtMost(maxY) * width
            for (x in 0 until width) {
                val left = (x - 1).coerceAtLeast(0)
                val right = (x + 1).coerceAtMost(maxX)
                val idx = row + x
                outGx[idx] = (heightMap[row + right] - heightMap[row + left]) * 0.5f
                outGy[idx] = (heightMap[downRow + x] - heightMap[upRow + x]) * 0.5f
            }
        }
    }
}
