package com.example.core.depth

import kotlinx.serialization.Serializable

/**
 * Exactly four predefined CPU-based 3D Depth Effects.
 */
@Serializable
enum class DepthEffectType(
    val displayName: String,
    val shortName: String,
    val description: String,
    val depthLabel: String
) {
    SOLID_COLOR_EXTRUSION(
        displayName = "Solid Color Extrusion",
        shortName = "Solid Extrusion",
        description = "Continuous 3D solid extrusion",
        depthLabel = "Extrusion Depth"
    ),
    INSET_DEPTH(
        displayName = "Inset Depth",
        shortName = "Inset Depth",
        description = "Recessed inward 3D relief",
        depthLabel = "Inset Depth"
    ),
    INFLATED_3D(
        displayName = "Inflated 3D",
        shortName = "Inflated 3D",
        description = "Rounded puffy inflated surface",
        depthLabel = "Inflated Depth"
    ),
    DROP_SHADOW_3D(
        displayName = "3D Drop Shadow",
        shortName = "3D Drop Shadow",
        description = "Elevated soft drop shadow",
        depthLabel = "Shadow Depth"
    )
}

/**
 * Serializable configuration persisted on an editor layer.
 * - Solid Color Extrusion uses [depth], [colorBlend], and [solidColorArgb].
 * - Inset Depth, Inflated 3D, and 3D Drop Shadow use ONLY [depth].
 */
@Serializable
data class DepthEffectData(
    val type: DepthEffectType? = null,
    val depth: Float = DEFAULT_DEPTH,
    val colorBlend: Float = DEFAULT_COLOR_BLEND,
    val solidColorArgb: Long = DEFAULT_SOLID_COLOR
) {
    val isActive: Boolean
        get() = type != null && depth > 0.01f

    fun clampedDepth(): Float = depth.coerceIn(MIN_VALUE, MAX_VALUE)

    fun clampedColorBlend(): Float = colorBlend.coerceIn(MIN_VALUE, MAX_VALUE)

    companion object {
        const val MIN_VALUE = 0f
        const val MAX_VALUE = 100f
        const val DEFAULT_DEPTH = 50f
        const val DEFAULT_COLOR_BLEND = 0f
        const val DEFAULT_SOLID_COLOR = 0xFFE53935L // Crisp red default solid extrusion color

        /** Predefined palette choices for Solid Color Extrusion (not extra adjustment sliders). */
        val EXTRUSION_PALETTE: List<Long> = listOf(
            0xFFE53935L, // Crimson Red
            0xFF1E88E5L, // Cobalt Blue
            0xFF00ACC1L, // Cyan Teal
            0xFF43A047L, // Emerald Green
            0xFFFB8C00L, // Amber Orange
            0xFFFDD835L, // Sunburst Yellow
            0xFF8E24AAL, // Royal Purple
            0xFFD81B60L, // Magenta Pink
            0xFF263238L, // Charcoal Slate
            0xFFFFFFFFL  // Pure White
        )
    }
}

/**
 * Processing quality tiers for the CPU depth effects engine.
 */
enum class DepthRenderQuality(val maxDimension: Int) {
    /** Reduced-resolution working buffer for smooth interactive slider drags. */
    PREVIEW(360),

    /** Original full-resolution output when committing/saving. */
    FINAL(Int.MAX_VALUE)
}
