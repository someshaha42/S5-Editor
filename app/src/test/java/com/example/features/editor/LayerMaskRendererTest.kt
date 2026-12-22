package com.example.features.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerMaskRendererTest {

    @Test
    fun insideAndOnBoundaryAlwaysFullAlpha() {
        val rx = 60f
        val ry = 80f
        val cr = 16f
        val feathers = listOf(0f, 10f, 40f, 120f)
        val floors = listOf(0f, 0.35f, 1f)

        for (feather in feathers) {
            for (floor in floors) {
                // Center
                assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(0f, 0f, rx, ry, cr, feather, floor), 1e-5f)
                // Just inside edges
                assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(rx - 0.1f, 0f, rx, ry, cr, feather, floor), 1e-5f)
                assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(0f, ry - 0.1f, rx, ry, cr, feather, floor), 1e-5f)
                // Directly on straight edge
                assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(rx, 0f, rx, ry, cr, feather, floor), 1e-5f)
                assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(0f, -ry, rx, ry, cr, feather, floor), 1e-5f)
                // Directly on rounded corner arc center offset by cr
                val cx = (rx - cr) + cr * 0.70710677f
                val cy = (ry - cr) + cr * 0.70710677f
                assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(cx - 0.1f, cy - 0.1f, rx, ry, cr, feather, floor), 1e-5f)
            }
        }
    }

    @Test
    fun outsideFadesSmoothlyAndMonotonicallyToFloor() {
        val rx = 50f
        val ry = 50f
        val cr = 10f
        val feather = 40f
        val floor = 0f

        val a0 = LayerMaskRenderer.computeRoundRectFadeAlpha(rx, 0f, rx, ry, cr, feather, floor)
        val a25 = LayerMaskRenderer.computeRoundRectFadeAlpha(rx + 10f, 0f, rx, ry, cr, feather, floor)
        val a50 = LayerMaskRenderer.computeRoundRectFadeAlpha(rx + 20f, 0f, rx, ry, cr, feather, floor)
        val a75 = LayerMaskRenderer.computeRoundRectFadeAlpha(rx + 30f, 0f, rx, ry, cr, feather, floor)
        val a100 = LayerMaskRenderer.computeRoundRectFadeAlpha(rx + 40f, 0f, rx, ry, cr, feather, floor)
        val aFar = LayerMaskRenderer.computeRoundRectFadeAlpha(rx + 100f, 0f, rx, ry, cr, feather, floor)

        assertEquals(1f, a0, 1e-5f)
        assertEquals(0.5f, a50, 1e-4f)
        assertEquals(0f, a100, 1e-5f)
        assertEquals(0f, aFar, 1e-5f)
        assertTrue(a0 > a25 && a25 > a50 && a50 > a75 && a75 > a100)
    }

    @Test
    fun fullFadeSwipeRevealsOuterAreaWhileKeepingInsideSolid() {
        val rx = 50f
        val ry = 70f
        val cr = 0f
        val feather = 60f
        val params = LayerMaskRenderer.computeFadeParams(1f, 300f, 400f)

        assertEquals(1f, params.outerFloorAlpha, 1e-5f)
        assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(0f, 0f, rx, ry, cr, feather, params.outerFloorAlpha), 1e-5f)
        assertEquals(1f, LayerMaskRenderer.computeRoundRectFadeAlpha(rx + 200f, 0f, rx, ry, cr, feather, params.outerFloorAlpha), 1e-5f)
    }
}
