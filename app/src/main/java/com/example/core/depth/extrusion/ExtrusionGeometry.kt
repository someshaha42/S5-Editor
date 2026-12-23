package com.example.core.depth.extrusion

import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Continuous parametric geometry math for Solid Color Extrusion.
 * Defines a watertight continuous ray-sweep along the inverse extrusion direction
 * so there are zero gaps, zero stepped copies, and zero visible layer boundaries.
 */
data class ExtrusionGeometry(
    val dirX: Float,
    val dirY: Float,
    val extrusionLength: Float,
    /** Normalized inverse direction vector used during continuous per-pixel ray marching. */
    val unitDx: Float,
    val unitDy: Float,
    /** Total continuous sample distance step count along the swept prism (sub-pixel step = 0.5px). */
    val stepSizePx: Float,
    val stepCount: Int
) {
    companion object {
        fun create(
            dirX: Float,
            dirY: Float,
            maxExtrusionLength: Float,
            depth: Float
        ): ExtrusionGeometry {
            val len = sqrt(dirX * dirX + dirY * dirY).coerceAtLeast(1e-5f)
            val ux = dirX / len
            val uy = dirY / len
            val extrusionLength = (maxExtrusionLength * (depth.coerceIn(0f, 100f) / 100f)).coerceAtLeast(0f)
            // Sub-pixel ray step (0.5px) guarantees strictly continuous, gap-free swept geometry
            val stepSize = 0.5f
            val steps = ceil(extrusionLength / stepSize).toInt().coerceAtLeast(0)
            return ExtrusionGeometry(
                dirX = dirX,
                dirY = dirY,
                extrusionLength = extrusionLength,
                unitDx = ux,
                unitDy = uy,
                stepSizePx = stepSize,
                stepCount = steps
            )
        }
    }
}
