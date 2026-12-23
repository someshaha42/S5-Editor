package com.example.features.editor

import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerEraserMaskRendererTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun computeColorEraseAlpha_erasesExactMatchAndKeepsDistinctColor() {
        val targetRed = rgb(220, 40, 40)
        val nearRed = rgb(212, 48, 42)
        val distinctBlue = rgb(20, 60, 220)

        assertEquals(0f, LayerEraserMaskRenderer.computeColorEraseAlpha(targetRed, targetRed), 1e-4f)
        assertTrue(
            "Near-matching color should be transparent/mostly erased",
            LayerEraserMaskRenderer.computeColorEraseAlpha(nearRed, targetRed) < 0.05f
        )
        assertEquals(1f, LayerEraserMaskRenderer.computeColorEraseAlpha(distinctBlue, targetRed), 1e-4f)
    }

    @Test
    fun screenNormToLayerLocalNorm_identityAndTransformInverse() {
        val ptIdentity = LayerEraserMaskRenderer.screenNormToLayerLocalNorm(
            normX = 0.35f,
            normY = 0.72f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 1000f,
            transform = TransformState()
        )
        assertEquals(0.35f, ptIdentity.x, 1e-4f)
        assertEquals(0.72f, ptIdentity.y, 1e-4f)

        // Translated +100px right, +50px down -> touching center + (100, 50) maps back to local center (0.5, 0.5)
        val ptTranslated = LayerEraserMaskRenderer.screenNormToLayerLocalNorm(
            normX = 0.6f,
            normY = 0.55f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 1000f,
            transform = TransformState(positionX = 100f, positionY = 50f)
        )
        assertEquals(0.5f, ptTranslated.x, 1e-4f)
        assertEquals(0.5f, ptTranslated.y, 1e-4f)

        // Scaled 2x around center -> touching (0.7, 0.5) maps to local (0.6, 0.5)
        val ptScaled = LayerEraserMaskRenderer.screenNormToLayerLocalNorm(
            normX = 0.7f,
            normY = 0.5f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 1000f,
            transform = TransformState(scaleX = 2f, scaleY = 2f)
        )
        assertEquals(0.6f, ptScaled.x, 1e-4f)
        assertEquals(0.5f, ptScaled.y, 1e-4f)

        // Rotated +90 deg -> touching (0.5, 0.7) (down from center) maps back to local (0.7, 0.5) (right of center)
        val ptRotated = LayerEraserMaskRenderer.screenNormToLayerLocalNorm(
            normX = 0.5f,
            normY = 0.7f,
            canvasWidthPx = 1000f,
            canvasHeightPx = 1000f,
            transform = TransformState(rotationDeg = 90f)
        )
        assertEquals(0.7f, ptRotated.x, 1e-3f)
        assertEquals(0.5f, ptRotated.y, 1e-3f)
    }
}
