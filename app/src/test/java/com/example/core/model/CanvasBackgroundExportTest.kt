package com.example.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasBackgroundExportTest {

    @Test
    fun checkerboardExportsAsTransparentForPngFormats() {
        val bg = CanvasBackgroundSettings(mode = CanvasBackgroundMode.CHECKERBOARD)
        assertEquals(CanvasExportBackground.TRANSPARENT, bg.resolveForExport("Frame PNG"))
        assertEquals(CanvasExportBackground.TRANSPARENT, bg.resolveForExport("png"))
    }

    @Test
    fun checkerboardExportsAsSolidBlackForVideoFormats() {
        val bg = CanvasBackgroundSettings(mode = CanvasBackgroundMode.CHECKERBOARD)
        assertEquals(CanvasExportBackground.SOLID_BLACK, bg.resolveForExport("Video"))
        assertEquals(CanvasExportBackground.SOLID_BLACK, bg.resolveForExport("MP4"))
    }

    @Test
    fun solidColorBlurAndImagePreserveModeAcrossExports() {
        val solid = CanvasBackgroundSettings(mode = CanvasBackgroundMode.SOLID_COLOR, colorArgb = 0xFF2563EB)
        val blur = CanvasBackgroundSettings(mode = CanvasBackgroundMode.BLUR, blurLevel = 3)
        val image = CanvasBackgroundSettings(mode = CanvasBackgroundMode.IMAGE, imageUri = "content://media/1")

        assertEquals(CanvasExportBackground.SOLID_COLOR, solid.resolveForExport("Frame PNG"))
        assertEquals(CanvasExportBackground.SOLID_COLOR, solid.resolveForExport("Video"))
        assertEquals(CanvasExportBackground.BLUR, blur.resolveForExport("Frame PNG"))
        assertEquals(CanvasExportBackground.BLUR, blur.resolveForExport("Video"))
        assertEquals(CanvasExportBackground.IMAGE, image.resolveForExport("Frame PNG"))
        assertEquals(CanvasExportBackground.IMAGE, image.resolveForExport("Video"))
    }
}
