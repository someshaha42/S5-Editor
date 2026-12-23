package com.example.core.effects

import kotlinx.serialization.Serializable

/**
 * Strictly the 12 unified CPU-based effects exposed inside S5 Editor's Effect tab.
 * All algorithms execute purely on the CPU over software ARGB_8888 Bitmap buffers.
 */
@Serializable
enum class UnifiedEffectType(
    val displayName: String,
    val description: String,
    val supportsColorPalette: Boolean = false
) {
    MULTI_SOFT_SHADOW(
        displayName = "Multi-Soft Shadow",
        description = "Three layered softness profiles blended into one broad smooth shadow"
    ),
    PERSPECTIVE_SHADOW(
        displayName = "Perspective Shadow",
        description = "Projective matrix ground shadow receding across a tilted plane"
    ),
    COLORED_SHADOW(
        displayName = "Colored Shadow",
        description = "Tinted directional shadow cast cleanly behind the original object",
        supportsColorPalette = true
    ),
    CONTACT_SHADOW(
        displayName = "Contact Shadow",
        description = "Distance-field ambient occlusion concentrated along contact edges"
    ),
    AMBIENT_SHADOW(
        displayName = "Ambient Shadow",
        description = "Expanded halo silhouette softened into a broad low-opacity shadow"
    ),
    LONG_SHADOW(
        displayName = "Long Shadow",
        description = "Continuous sub-pixel directional shadow with zero stacked copies"
    ),
    SOFT_DROP_SHADOW(
        displayName = "Soft Drop Shadow",
        description = "Offset silhouette softened by separable Gaussian blur"
    ),
    GLASS_DEPTH(
        displayName = "Glass Depth",
        description = "Normal-based pixel refraction with cool optical edge highlights"
    ),
    NEUMORPHISM(
        displayName = "Neumorphism",
        description = "Dual directional light and shade for soft tactile surface relief"
    ),
    GLOSSY_PLASTIC(
        displayName = "Glossy Plastic",
        description = "Domed height relief finished with crisp high-smoothness specular sheen"
    ),
    CHROME_DEPTH(
        displayName = "Chrome Depth",
        description = "High-contrast reflective metallic gradient and dual specular lighting"
    ),
    PERSPECTIVE_DEPTH(
        displayName = "Perspective Depth",
        description = "CPU projective tilt warp with depth shading and clean alpha edges"
    )
}

/**
 * Resolution tier for CPU processing.
 * [PREVIEW] runs quickly while dragging sliders; [FINAL] produces full-resolution output on ✓.
 */
enum class EffectRenderQuality(val maxDimension: Int) {
    PREVIEW(340),
    THUMBNAIL(180),
    FINAL(Int.MAX_VALUE)
}

/**
 * Persisted configuration for one unified CPU effect applied to an EditorLayer.
 */
@Serializable
data class UnifiedEffectData(
    val type: UnifiedEffectType? = null,
    val intensity: Float = DEFAULT_INTENSITY,
    val shadowColorArgb: Long = DEFAULT_SHADOW_COLOR_ARGB
) {
    val isActive: Boolean
        get() = type != null

    fun clampedIntensity(): Float = intensity.coerceIn(MIN_INTENSITY, MAX_INTENSITY)

    companion object {
        const val MIN_INTENSITY = 0f
        const val MAX_INTENSITY = 100f
        const val DEFAULT_INTENSITY = 50f
        const val DEFAULT_SHADOW_COLOR_ARGB = 0xFF2979FFL

        /** Predefined palette swatches exclusively for Colored Shadow. */
        val COLORED_SHADOW_PALETTE: List<Long> = listOf(
            0xFF2979FFL, // Electric Blue
            0xFFFF3D57L, // Crimson Red
            0xFF00C853L, // Emerald Green
            0xFFFFAB00L, // Amber Gold
            0xFFAA00FFL, // Vivid Violet
            0xFF00B8D4L, // Cyan Mist
            0xFFFF4081L, // Hot Magenta
            0xFF1A1F2CL  // Deep Slate
        )
    }
}
