package com.example.core.depth.extrusion

import android.graphics.Color

/**
 * Exact color-blending mathematics for Solid Color Extrusion.
 * - amount = 0f -> Selected Solid Color
 * - amount = 0.5f -> Smooth 50/50 mix of Solid Color and Original Object pixel color
 * - amount = 1f -> Original Object's corresponding pixel colors and texture
 */
object ExtrusionColorBlend {

    fun blendExtrusionColor(
        solid: Int,
        original: Int,
        amount: Float
    ): Int {
        val t = amount.coerceIn(0f, 1f)
        val invT = 1f - t
        return Color.argb(
            255,
            (Color.red(solid) * invT + Color.red(original) * t).toInt().coerceIn(0, 255),
            (Color.green(solid) * invT + Color.green(original) * t).toInt().coerceIn(0, 255),
            (Color.blue(solid) * invT + Color.blue(original) * t).toInt().coerceIn(0, 255)
        )
    }

    /**
     * Inline allocation-free variant preserving extrusion surface alpha coverage.
     */
    fun blendExtrusionColorWithAlpha(
        solid: Int,
        original: Int,
        amount: Float,
        alphaByte: Int
    ): Int {
        val t = amount.coerceIn(0f, 1f)
        val invT = 1f - t
        val sr = (solid ushr 16) and 0xFF
        val sg = (solid ushr 8) and 0xFF
        val sb = solid and 0xFF

        val or = (original ushr 16) and 0xFF
        val og = (original ushr 8) and 0xFF
        val ob = original and 0xFF

        val r = (sr * invT + or * t).toInt().coerceIn(0, 255)
        val g = (sg * invT + og * t).toInt().coerceIn(0, 255)
        val b = (sb * invT + ob * t).toInt().coerceIn(0, 255)
        return (alphaByte.coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
    }
}
