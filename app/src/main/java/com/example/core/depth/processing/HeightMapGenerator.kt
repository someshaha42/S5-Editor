package com.example.core.depth.processing

/**
 * Pure CPU height map generator containing the exact mathematical surface functions
 * for Inset Depth and Inflated 3D plus fast separable smoothing.
 */
object HeightMapGenerator {

    /**
     * Exact Inset Depth height function:
     *   t = clamp(distance / bevelWidth, 0, 1)
     *   smooth = t^2 * (3 - 2*t)
     *   return -depth * smooth
     */
    fun insetHeight(
        distance: Float,
        depth: Float,
        bevelWidth: Float
    ): Float {
        val safeWidth = bevelWidth.coerceAtLeast(1e-3f)
        val t = (distance / safeWidth).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        return -depth * smooth
    }

    /**
     * Exact Inflated 3D smooth rounded height function:
     *   t = clamp(distance / radius, 0, 1)
     *   curve = 1 - t^2
     *   return depth * curve^2
     *
     * Note: [distanceFromCenter] is 0 at peak interior and increases toward the silhouette edge.
     */
    fun inflatedHeight(
        distance: Float,
        radius: Float,
        depth: Float
    ): Float {
        val safeRadius = radius.coerceAtLeast(1e-3f)
        val t = (distance / safeRadius).coerceIn(0f, 1f)
        val curve = 1f - t * t
        return depth * curve * curve
    }

    /**
     * Builds the Inset Depth height field across the entire buffer.
     * Supports both alpha-masked shapes/text and opaque photographic images.
     */
    fun buildInsetHeightMap(
        signedDistance: FloatArray,
        luminance: FloatArray,
        hasAlphaMask: Boolean,
        bevelWidth: Float,
        depthMagnitude: Float,
        tempBlur: FloatArray,
        width: Int,
        height: Int,
        outHeight: FloatArray
    ) {
        val count = width * height
        if (hasAlphaMask) {
            for (i in 0 until count) {
                val d = signedDistance[i].coerceAtLeast(0f)
                outHeight[i] = insetHeight(d, depthMagnitude, bevelWidth)
            }
        } else {
            // Opaque photos: recessed frame cavity + subtle inverse luminance relief
            for (i in 0 until count) {
                val d = signedDistance[i].coerceAtLeast(0f)
                val frameInset = insetHeight(d, depthMagnitude, bevelWidth)
                val lumRecess = -depthMagnitude * 0.42f * (1f - luminance[i])
                outHeight[i] = frameInset * 0.72f + lumRecess * 0.28f
            }
        }
        separableSmooth(outHeight, tempBlur, width, height, radius = 2)
    }

    /**
     * Builds the Inflated 3D rounded dome height field across the entire buffer.
     * Maps inward distance [0..radius] -> distance-from-peak [radius..0] so edges stay flat
     * and the interior balloons upward smoothly with zero steps.
     */
    fun buildInflatedHeightMap(
        inwardDistance: FloatArray,
        luminance: FloatArray,
        hasAlphaMask: Boolean,
        radius: Float,
        depthMagnitude: Float,
        tempBlur: FloatArray,
        width: Int,
        height: Int,
        outHeight: FloatArray
    ) {
        val count = width * height
        val cx = (width - 1) * 0.5f
        val cy = (height - 1) * 0.5f
        val invX = 1f / cx.coerceAtLeast(1f)
        val invY = 1f / cy.coerceAtLeast(1f)

        if (hasAlphaMask) {
            for (i in 0 until count) {
                val inward = inwardDistance[i]
                if (inward <= 0f) {
                    outHeight[i] = 0f
                } else {
                    val distFromPeak = (radius - inward).coerceAtLeast(0f)
                    outHeight[i] = inflatedHeight(distFromPeak, radius, depthMagnitude)
                }
            }
        } else {
            for (i in 0 until count) {
                val x = i % width
                val y = i / width
                val nx = (x - cx) * invX
                val ny = (y - cy) * invY
                val radial = kotlin.math.sqrt(nx * nx + ny * ny).coerceIn(0f, 1.35f)
                val dome = inflatedHeight(radial * radius * 0.85f, radius, depthMagnitude)
                val subjectBoost = depthMagnitude * 0.28f * luminance[i]
                outHeight[i] = dome * 0.80f + subjectBoost * 0.20f
            }
        }
        separableSmooth(outHeight, tempBlur, width, height, radius = 3)
        separableSmooth(outHeight, tempBlur, width, height, radius = 2)
    }

    /**
     * Fast O(W*H) separable box-blur pass used to keep height gradients silken smooth.
     */
    fun separableSmooth(
        data: FloatArray,
        temp: FloatArray,
        width: Int,
        height: Int,
        radius: Int
    ) {
        if (radius <= 0 || width <= 1 || height <= 1) return
        val inv = 1f / (radius * 2 + 1).toFloat()

        for (y in 0 until height) {
            val row = y * width
            var sum = 0f
            for (k in -radius..radius) sum += data[row + k.coerceIn(0, width - 1)]
            temp[row] = sum * inv
            for (x in 1 until width) {
                sum += data[row + (x + radius).coerceAtMost(width - 1)] -
                    data[row + (x - radius - 1).coerceAtLeast(0)]
                temp[row + x] = sum * inv
            }
        }

        for (x in 0 until width) {
            var sum = 0f
            for (k in -radius..radius) sum += temp[k.coerceIn(0, height - 1) * width + x]
            data[x] = sum * inv
            for (y in 1 until height) {
                sum += temp[(y + radius).coerceAtMost(height - 1) * width + x] -
                    temp[(y - radius - 1).coerceAtLeast(0) * width + x]
                data[y * width + x] = sum * inv
            }
        }
    }
}
