package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskAutoFitServiceTest {

    @Test
    fun maskShapes_excludeOvalAndIncludeOnlyFiveTools() {
        val names = LayerMaskShape.entries.map { it.name }
        assertEquals(
            listOf("NONE", "SPLIT", "MIRROR", "ROUND_SQUARE", "CIRCLE"),
            names
        )
        assertFalse(names.contains("OVAL"))
        assertFalse(names.contains("HEART"))
        assertFalse(names.contains("DROP"))
        assertFalse(names.contains("TRIANGLE"))
        assertFalse(names.contains("STAR"))
        assertFalse(names.contains("HEXAGON"))
    }

    @Test
    fun detectObjectBounds_findsCenteredOpaqueObjectAgainstUniformBackground() {
        val w = 80
        val h = 80
        val bg = 0xFFE5E7EBL.toInt()
        val fg = 0xFF1D4ED8L.toInt()
        val pixels = IntArray(w * h) { bg }

        // Place a clear object surface in x=[20..56], y=[16..60]
        for (y in 16..60) {
            for (x in 20..56) {
                pixels[y * w + x] = fg
            }
        }

        val bounds = MaskAutoFitService.detectObjectBoundsFromPixels(pixels, w, h)
        assertTrue("Expected positive confidence, got ${bounds.confidence}", bounds.confidence > 0.2f)
        assertEquals(38f / w, bounds.centerX, 0.12f)
        assertEquals(38f / h, bounds.centerY, 0.12f)
        assertTrue("Width should wrap object tightly: ${bounds.widthFrac}", bounds.widthFrac in 0.35f..0.70f)
        assertTrue("Height should wrap object tightly: ${bounds.heightFrac}", bounds.heightFrac in 0.42f..0.78f)
    }

    @Test
    fun detectObjectBounds_usesAlphaChannelForTransparentCutout() {
        val w = 100
        val h = 100
        val pixels = IntArray(w * h) { 0x00000000 }
        val opaqueRed = 0xFFFF3B30L.toInt()

        for (y in 30 until 70) {
            for (x in 40 until 80) {
                pixels[y * w + x] = opaqueRed
            }
        }

        val bounds = MaskAutoFitService.detectObjectBoundsFromPixels(pixels, w, h)
        assertTrue(bounds.confidence >= 0.9f)
        assertEquals(0.60f, bounds.centerX, 0.05f)
        assertEquals(0.50f, bounds.centerY, 0.05f)
        assertEquals(0.42f, bounds.widthFrac, 0.06f)
        assertEquals(0.42f, bounds.heightFrac, 0.06f)
    }

    @Test
    fun applyBoundsToMask_recordsAutoFittedShapeAndPreservesOtherFields() {
        val initial = LayerMaskData(
            shape = LayerMaskShape.NONE,
            feather = 0.25f,
            inverted = true,
            borderWidth = 24f,
            borderColorArgb = 0xFFFF4D4FL
        )
        val detected = MaskAutoFitService.DetectedObjectBounds(
            centerX = 0.48f,
            centerY = 0.44f,
            widthFrac = 0.62f,
            heightFrac = 0.54f,
            suggestedCornerRadiusFrac = 0.16f,
            confidence = 0.85f
        )

        val fittedSquare = MaskAutoFitService.applyBoundsToMask(
            initial, LayerMaskShape.ROUND_SQUARE, detected, aspectRatio = 1f
        )
        assertEquals(LayerMaskShape.ROUND_SQUARE, fittedSquare.shape)
        assertEquals(0.48f, fittedSquare.centerX, 1e-4f)
        assertEquals(0.44f, fittedSquare.centerY, 1e-4f)
        assertEquals(0.62f, fittedSquare.widthFrac, 1e-4f)
        assertEquals(0.54f, fittedSquare.heightFrac, 1e-4f)
        assertEquals(0.25f, fittedSquare.feather, 1e-4f)
        assertTrue(fittedSquare.inverted)
        assertEquals(24f, fittedSquare.borderWidth, 1e-4f)
        assertTrue(LayerMaskShape.ROUND_SQUARE in fittedSquare.autoFittedShapes)

        val fittedCircle = MaskAutoFitService.applyBoundsToMask(
            fittedSquare, LayerMaskShape.CIRCLE, detected, aspectRatio = 1f
        )
        assertEquals(fittedCircle.widthFrac, fittedCircle.heightFrac, 1e-4f)
        assertTrue(LayerMaskShape.ROUND_SQUARE in fittedCircle.autoFittedShapes)
        assertTrue(LayerMaskShape.CIRCLE in fittedCircle.autoFittedShapes)
    }
}
