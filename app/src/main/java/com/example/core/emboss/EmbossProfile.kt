package com.example.core.emboss

/**
 * Internal, immutable mathematical configuration for each [EmbossStyle].
 * None of these parameters are exposed as user controls — only Depth (0..100) is adjustable.
 */
enum class HeightProfileMode {
    KERNEL_CONVOLUTION,
    INWARD_SMOOTH_BEVEL,
    OUTWARD_RAISED_BEVEL,
    PILLOW_DOME,
    CHISEL_LINEAR,
    INVERTED_DEBOSS,
    ROUND_BUBBLE,
    METALLIC_DIRECTIONAL
}

data class EmbossProfile(
    val style: EmbossStyle,
    val mode: HeightProfileMode,
    /** Normalized bevel width relative to min(width, height). */
    val bevelRadiusFraction: Float,
    /** Minimum bevel width in pixels so thin strokes/text remain readable. */
    val minBevelPx: Float,
    /** Pre-smoothing passes on the generated profile P(x,y). */
    val smoothPasses: Int,
    /** Smoothing radius in pixels. */
    val smoothRadius: Int,
    /** Scale multiplier mapping user depth [0..1] to mathematical height multiplier D. */
    val depthScale: Float,
    /** Fixed normalized light direction (x, y, z). */
    val lightX: Float,
    val lightY: Float,
    val lightZ: Float,
    /** Ambient base lighting factor. */
    val ambient: Float,
    /** Diffuse shading strength. */
    val diffuseStrength: Float,
    /** Specular highlight strength. */
    val specularStrength: Float,
    /** Blinn-Phong specular exponent. */
    val shininess: Float,
    /** How strongly the shaded relief replaces vs blends with original RGB color [0..1]. */
    val colorMix: Float,
    /** Invert surface normals / height profile (used by Deep Deboss). */
    val invertNormals: Boolean,
    /** Extra metallic sheen / dual-lobe response flag. */
    val isMetallic: Boolean,
    /** Classic 3x3 directional convolution kernel weights (row-major). */
    val kernel: IntArray
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is EmbossProfile && style == other.style)

    override fun hashCode(): Int = style.hashCode()

    companion object {
        private val CLASSIC_KERNEL = intArrayOf(
            -2, -1, 0,
            -1,  0, 1,
             0,  1, 2
        )

        private val METALLIC_KERNEL = intArrayOf(
            -3, -2, 0,
            -2,  0, 2,
             0,  2, 3
        )

        fun forStyle(style: EmbossStyle): EmbossProfile = when (style) {
            EmbossStyle.CLASSIC_DIRECTIONAL_EMBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.KERNEL_CONVOLUTION,
                bevelRadiusFraction = 0.03f,
                minBevelPx = 2f,
                smoothPasses = 0,
                smoothRadius = 0,
                depthScale = 2.15f,
                lightX = -0.58f,
                lightY = -0.58f,
                lightZ = 0.57f,
                ambient = 0.50f,
                diffuseStrength = 0.92f,
                specularStrength = 0.14f,
                shininess = 18f,
                colorMix = 0.78f,
                invertNormals = false,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.SMOOTH_INNER_BEVEL -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.INWARD_SMOOTH_BEVEL,
                bevelRadiusFraction = 0.085f,
                minBevelPx = 6f,
                smoothPasses = 2,
                smoothRadius = 2,
                depthScale = 6.2f,
                lightX = -0.52f,
                lightY = -0.62f,
                lightZ = 0.59f,
                ambient = 0.34f,
                diffuseStrength = 0.85f,
                specularStrength = 0.55f,
                shininess = 24f,
                colorMix = 0.22f,
                invertNormals = false,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.OUTER_BEVEL_RAISED_EMBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.OUTWARD_RAISED_BEVEL,
                bevelRadiusFraction = 0.095f,
                minBevelPx = 7f,
                smoothPasses = 1,
                smoothRadius = 2,
                depthScale = 7.4f,
                lightX = -0.56f,
                lightY = -0.60f,
                lightZ = 0.57f,
                ambient = 0.30f,
                diffuseStrength = 0.90f,
                specularStrength = 0.45f,
                shininess = 18f,
                colorMix = 0.25f,
                invertNormals = false,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.PILLOW_EMBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.PILLOW_DOME,
                bevelRadiusFraction = 0.14f,
                minBevelPx = 10f,
                smoothPasses = 2,
                smoothRadius = 3,
                depthScale = 8.2f,
                lightX = -0.45f,
                lightY = -0.58f,
                lightZ = 0.68f,
                ambient = 0.36f,
                diffuseStrength = 0.82f,
                specularStrength = 0.62f,
                shininess = 28f,
                colorMix = 0.28f,
                invertNormals = false,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.CHISEL_EMBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.CHISEL_LINEAR,
                bevelRadiusFraction = 0.105f,
                minBevelPx = 7f,
                smoothPasses = 0,
                smoothRadius = 0,
                depthScale = 8.8f,
                lightX = -0.64f,
                lightY = -0.56f,
                lightZ = 0.53f,
                ambient = 0.26f,
                diffuseStrength = 0.98f,
                specularStrength = 0.72f,
                shininess = 44f,
                colorMix = 0.32f,
                invertNormals = false,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.DEEP_DEBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.INVERTED_DEBOSS,
                bevelRadiusFraction = 0.105f,
                minBevelPx = 7f,
                smoothPasses = 2,
                smoothRadius = 2,
                depthScale = 8.6f,
                lightX = -0.54f,
                lightY = -0.60f,
                lightZ = 0.59f,
                ambient = 0.28f,
                diffuseStrength = 0.96f,
                specularStrength = 0.38f,
                shininess = 22f,
                colorMix = 0.42f,
                invertNormals = true,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.ROUND_BEVEL_BUBBLE_EMBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.ROUND_BUBBLE,
                bevelRadiusFraction = 0.16f,
                minBevelPx = 11f,
                smoothPasses = 3,
                smoothRadius = 3,
                depthScale = 9.0f,
                lightX = -0.44f,
                lightY = -0.55f,
                lightZ = 0.71f,
                ambient = 0.38f,
                diffuseStrength = 0.78f,
                specularStrength = 0.95f,
                shininess = 56f,
                colorMix = 0.18f,
                invertNormals = false,
                isMetallic = false,
                kernel = CLASSIC_KERNEL
            )

            EmbossStyle.METALLIC_EMBOSS -> EmbossProfile(
                style = style,
                mode = HeightProfileMode.METALLIC_DIRECTIONAL,
                bevelRadiusFraction = 0.08f,
                minBevelPx = 6f,
                smoothPasses = 1,
                smoothRadius = 1,
                depthScale = 7.8f,
                lightX = -0.60f,
                lightY = -0.62f,
                lightZ = 0.51f,
                ambient = 0.24f,
                diffuseStrength = 1.05f,
                specularStrength = 1.15f,
                shininess = 68f,
                colorMix = 0.72f,
                invertNormals = false,
                isMetallic = true,
                kernel = METALLIC_KERNEL
            )
        }
    }
}
