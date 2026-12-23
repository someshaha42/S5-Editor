package com.example.core.emboss

import kotlinx.serialization.Serializable

/**
 * Eight predefined mathematical CPU-based Emboss & Deboss presets.
 * Each style loads its own internal profile, height algorithm, and fixed lighting.
 */
@Serializable
enum class EmbossStyle(
    val displayName: String,
    val shortName: String,
    val description: String
) {
    CLASSIC_DIRECTIONAL_EMBOSS(
        displayName = "Classic Directional Emboss",
        shortName = "Classic Emboss",
        description = "3x3 directional kernel shading"
    ),
    SMOOTH_INNER_BEVEL(
        displayName = "Smooth Inner Bevel",
        shortName = "Smooth Inner",
        description = "Rounded inward distance bevel"
    ),
    OUTER_BEVEL_RAISED_EMBOSS(
        displayName = "Outer Bevel / Raised Emboss",
        shortName = "Outer Bevel",
        description = "Raised outward bevel contour"
    ),
    PILLOW_EMBOSS(
        displayName = "Pillow Emboss",
        shortName = "Pillow Emboss",
        description = "Curved dome with soft valley"
    ),
    CHISEL_EMBOSS(
        displayName = "Chisel Emboss",
        shortName = "Chisel Emboss",
        description = "Sharp angular linear facets"
    ),
    DEEP_DEBOSS(
        displayName = "Deep Deboss",
        shortName = "Deep Deboss",
        description = "Inverted recessed relief"
    ),
    ROUND_BEVEL_BUBBLE_EMBOSS(
        displayName = "Round Bevel / Bubble Emboss",
        shortName = "Round Bubble",
        description = "Inflated rounded bubble edge"
    ),
    METALLIC_EMBOSS(
        displayName = "Metallic Emboss",
        shortName = "Metallic Emboss",
        description = "High-contrast metallic sheen"
    )
}

/**
 * Serializable effect configuration persisted on an editor layer.
 * Only one user-adjustable parameter exists: [depth] in [0f..100f] (default 50f).
 */
@Serializable
data class EmbossEffectData(
    val style: EmbossStyle? = null,
    val depth: Float = DEFAULT_DEPTH
) {
    val isActive: Boolean
        get() = style != null && depth > 0.01f

    fun clampedDepth(): Float = depth.coerceIn(MIN_DEPTH, MAX_DEPTH)

    companion object {
        const val MIN_DEPTH = 0f
        const val MAX_DEPTH = 100f
        const val DEFAULT_DEPTH = 50f
    }
}

/**
 * Processing quality levels for the single reusable CPU engine.
 */
enum class EmbossRenderQuality(val maxDimension: Int) {
    /** Reduced-resolution working buffer for instant interactive slider updates. */
    PREVIEW(360),

    /** Original full resolution output for final save/commit. */
    FINAL(Int.MAX_VALUE)
}
