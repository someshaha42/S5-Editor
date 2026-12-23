package com.example.core.depth

/**
 * Predefined internal mathematical constants for each [DepthEffectType].
 * None of these parameters are exposed as user sliders.
 */
data class DepthEffectProfile(
    val type: DepthEffectType,
    /** Normalized fixed light direction (x, y, z). */
    val lightX: Float,
    val lightY: Float,
    val lightZ: Float,
    /** Fixed extrusion/shadow direction vector (normalized in 2D). */
    val dirX: Float,
    val dirY: Float,
    /** Maximum length/offset fraction relative to min(width, height). */
    val maxOffsetFraction: Float,
    /** Minimum bevel/radius/offset in pixels. */
    val minRadiusPx: Float,
    /** Bevel width fraction relative to min(width, height). */
    val bevelFraction: Float,
    /** Fixed ambient/diffuse/specular shading constants. */
    val ambient: Float,
    val diffuseStrength: Float,
    val specularStrength: Float,
    val shininess: Float,
    /** Fixed Gaussian sigma fraction relative to min(width, height) for Drop Shadow. */
    val blurSigmaFraction: Float,
    /** Fixed maximum shadow opacity [0..1]. */
    val maxShadowOpacity: Float
) {
    companion object {
        fun forType(type: DepthEffectType): DepthEffectProfile = when (type) {
            DepthEffectType.SOLID_COLOR_EXTRUSION -> DepthEffectProfile(
                type = type,
                lightX = -0.45f,
                lightY = -0.55f,
                lightZ = 0.70f,
                dirX = 0.70710677f, // Bottom-right 45° continuous extrusion
                dirY = 0.70710677f,
                maxOffsetFraction = 0.14f,
                minRadiusPx = 12f,
                bevelFraction = 0f,
                ambient = 1.0f,
                diffuseStrength = 0f,
                specularStrength = 0f,
                shininess = 1f,
                blurSigmaFraction = 0f,
                maxShadowOpacity = 1.0f
            )

            DepthEffectType.INSET_DEPTH -> DepthEffectProfile(
                type = type,
                lightX = -0.55f,
                lightY = -0.60f,
                lightZ = 0.58f,
                dirX = 0f,
                dirY = 0f,
                maxOffsetFraction = 0f,
                minRadiusPx = 8f,
                bevelFraction = 0.11f,
                ambient = 0.32f,
                diffuseStrength = 1.05f,
                specularStrength = 0.48f,
                shininess = 28f,
                blurSigmaFraction = 0f,
                maxShadowOpacity = 0f
            )

            DepthEffectType.INFLATED_3D -> DepthEffectProfile(
                type = type,
                lightX = -0.42f,
                lightY = -0.54f,
                lightZ = 0.73f,
                dirX = 0f,
                dirY = 0f,
                maxOffsetFraction = 0f,
                minRadiusPx = 12f,
                bevelFraction = 0.22f,
                ambient = 0.38f,
                diffuseStrength = 0.92f,
                specularStrength = 1.10f,
                shininess = 46f,
                blurSigmaFraction = 0f,
                maxShadowOpacity = 0f
            )

            DepthEffectType.DROP_SHADOW_3D -> DepthEffectProfile(
                type = type,
                lightX = -0.55f,
                lightY = -0.60f,
                lightZ = 0.58f,
                dirX = 0.62f,
                dirY = 0.78f,
                maxOffsetFraction = 0.13f,
                minRadiusPx = 10f,
                bevelFraction = 0f,
                ambient = 0f,
                diffuseStrength = 0f,
                specularStrength = 0f,
                shininess = 1f,
                blurSigmaFraction = 0.042f,
                maxShadowOpacity = 0.72f
            )
        }
    }
}
