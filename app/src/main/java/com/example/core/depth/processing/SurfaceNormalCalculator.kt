package com.example.core.depth.processing

import kotlin.math.sqrt

/**
 * Converts surface gradients (Gx, Gy) into normalized 3D surface normals N = normalize(-Gx, -Gy, 1).
 */
object SurfaceNormalCalculator {

    fun computeNormals(
        gx: FloatArray,
        gy: FloatArray,
        count: Int,
        invertDirection: Boolean,
        outNx: FloatArray,
        outNy: FloatArray,
        outNz: FloatArray
    ) {
        val sign = if (invertDirection) -1f else 1f
        for (i in 0 until count) {
            val vx = -gx[i] * sign
            val vy = -gy[i] * sign
            val vz = 1f
            val invLen = 1f / sqrt(vx * vx + vy * vy + vz * vz)
            outNx[i] = vx * invLen
            outNy[i] = vy * invLen
            outNz[i] = vz * invLen
        }
    }
}
