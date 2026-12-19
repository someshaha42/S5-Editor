package com.example.core.service

import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionServiceTest {

    private val canvas = SelectionService.Size2D(400f, 600f)
    private val objSize = SelectionService.Size2D(200f, 200f)

    @Test
    fun toggleSelection_selectsAndDeselectsWithoutMutatingTransform() {
        assertEquals("layer_1", SelectionService.toggleSelection(null, "layer_1"))
        assertNull(SelectionService.toggleSelection("layer_1", "layer_1"))
        assertEquals("layer_2", SelectionService.toggleSelection("layer_1", "layer_2"))
        assertNull(SelectionService.toggleSelection("layer_1", null))
    }

    @Test
    fun twoFingerBaseline_movesObjectWithoutDriftOrAccumulation() {
        val baseT = TransformState(positionX = 10f, positionY = -20f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val baseMetrics = SelectionService.computeTwoFingerMetrics(100f, 200f, 200f, 200f)
        val baseline = SelectionService.TwoFingerBaseline("a", 1L, 2L, baseT, baseMetrics)

        val moved = SelectionService.computeTwoFingerMetrics(140f, 250f, 240f, 250f)
        val result1 = SelectionService.computeBaselineTransform(baseline, moved, canvas, objSize)
        val result2 = SelectionService.computeBaselineTransform(baseline, moved, canvas, objSize)

        assertEquals(50f, result1.positionX, 0.01f)
        assertEquals(30f, result1.positionY, 0.01f)
        assertEquals(1f, result1.scaleX, 0.001f)
        assertEquals(0f, result1.rotationDeg, 0.01f)
        // Evaluating the same frame again from baseline yields identical output (zero accumulation)
        assertEquals(result1, result2)
    }

    @Test
    fun twoFingerPinch_zoomsAroundStableCenter() {
        val baseT = TransformState(positionX = 25f, positionY = -15f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val baseMetrics = SelectionService.computeTwoFingerMetrics(150f, 300f, 250f, 300f)
        val baseline = SelectionService.TwoFingerBaseline("a", 1L, 2L, baseT, baseMetrics)

        val zoomed = SelectionService.computeTwoFingerMetrics(100f, 300f, 300f, 300f)
        val result = SelectionService.computeBaselineTransform(baseline, zoomed, canvas, objSize)

        assertEquals(2f, result.scaleX, 0.01f)
        assertEquals(2f, result.scaleY, 0.01f)
        assertEquals(25f, result.positionX, 0.01f)
        assertEquals(-15f, result.positionY, 0.01f)
    }

    @Test
    fun twoFingerTwist_rotatesSmoothlyAcross180DegreeSeam() {
        assertEquals(20f, SelectionService.unwrapAngleDeltaDeg(170f, -170f), 0.01f)
        assertEquals(-20f, SelectionService.unwrapAngleDeltaDeg(-170f, 170f), 0.01f)

        val baseT = TransformState(rotationDeg = 10f)
        val baseMetrics = SelectionService.computeTwoFingerMetrics(200f, 300f, 100f, 310f)
        val baseline = SelectionService.TwoFingerBaseline("a", 1L, 2L, baseT, baseMetrics)

        val acrossSeam = SelectionService.computeTwoFingerMetrics(200f, 300f, 100f, 290f)
        val result = SelectionService.computeBaselineTransform(baseline, acrossSeam, canvas, objSize)

        // Expected angle delta ~ +11.42 degrees (no -348 degree jump!)
        assertTrue("Expected smooth positive rotation near +21 deg, got ${result.rotationDeg}", result.rotationDeg in 15f..30f)
    }

    @Test
    fun simultaneousZoomAndRotation_keepsCenterAndComputesCleanly() {
        val baseT = TransformState(positionX = 0f, positionY = 0f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val baseMetrics = SelectionService.computeTwoFingerMetrics(150f, 300f, 250f, 300f)
        val baseline = SelectionService.TwoFingerBaseline("a", 1L, 2L, baseT, baseMetrics)

        // Rotate 90 deg and double distance while keeping midpoint fixed at (200, 300)
        val twistedZoomed = SelectionService.computeTwoFingerMetrics(200f, 200f, 200f, 400f)
        val result = SelectionService.computeBaselineTransform(baseline, twistedZoomed, canvas, objSize)

        assertEquals(2f, result.scaleX, 0.01f)
        assertEquals(2f, result.scaleY, 0.01f)
        assertEquals(90f, result.rotationDeg, 0.1f)
        assertEquals(0f, result.positionX, 0.01f)
        assertEquals(0f, result.positionY, 0.01f)
    }

    @Test
    fun boundaryClamp_preventsObjectFromLeavingCanvas() {
        val offscreen = TransformState(positionX = 9999f, positionY = -9999f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val clamped = SelectionService.clampPositionToCanvas(offscreen, canvas, objSize)
        val aabb = SelectionService.computeTransformedAabb(canvas, objSize, clamped)

        assertTrue("Object should stay partially inside right edge", aabb.minX < canvas.width)
        assertTrue("Object should stay partially inside top edge", aabb.maxY > 0f)
    }

    @Test
    fun rotatedAndFlippedHitDetection_matchesForwardTransform() {
        val t = TransformState(positionX = 40f, positionY = -30f, scaleX = 1.2f, scaleY = 0.8f, rotationDeg = 45f, flipX = true)
        val insideLocal = SelectionService.Point2D(80f, -60f)
        val insideCanvas = SelectionService.objectLocalToCanvas(insideLocal, canvas, t)
        assertTrue(SelectionService.hitTestLayer(insideCanvas, canvas, objSize, t))

        val outsideLocal = SelectionService.Point2D(120f, 0f)
        val outsideCanvas = SelectionService.objectLocalToCanvas(outsideLocal, canvas, t)
        assertFalse(SelectionService.hitTestLayer(outsideCanvas, canvas, objSize, t))
    }

    @Test
    fun findTopHitLayerId_picksHighestTrackIndex() {
        val back = SelectionService.LayerHitTarget("back", 0, objSize, TransformState())
        val front = SelectionService.LayerHitTarget("front", 2, objSize, TransformState(rotationDeg = 45f))
        val center = SelectionService.Point2D(canvas.width * 0.5f, canvas.height * 0.5f)
        assertEquals("front", SelectionService.findTopHitLayerId(center, canvas, listOf(back, front)))
    }

    @Test
    fun selectionGap_remainsConstantInScreenSpaceRegardlessOfScale() {
        val gap = 10f
        val smallT = TransformState(scaleX = 0.5f, scaleY = 0.5f, rotationDeg = 30f)
        val largeT = TransformState(scaleX = 3.0f, scaleY = 3.0f, rotationDeg = 30f)

        val smallRaw = SelectionService.objectCornersInCanvas(canvas, objSize, smallT, 0f)
        val smallGap = SelectionService.objectCornersInCanvas(canvas, objSize, smallT, gap)
        val largeRaw = SelectionService.objectCornersInCanvas(canvas, objSize, largeT, 0f)
        val largeGap = SelectionService.objectCornersInCanvas(canvas, objSize, largeT, gap)

        val smallDist = kotlin.math.hypot(smallGap.topLeft.x - smallRaw.topLeft.x, smallGap.topLeft.y - smallRaw.topLeft.y)
        val largeDist = kotlin.math.hypot(largeGap.topLeft.x - largeRaw.topLeft.x, largeGap.topLeft.y - largeRaw.topLeft.y)

        assertEquals(kotlin.math.hypot(gap, gap), smallDist, 0.05f)
        assertEquals(kotlin.math.hypot(gap, gap), largeDist, 0.05f)
    }

    @Test
    fun sanitizeTransform_guardsInvalidValues() {
        val bad = TransformState(
            positionX = Float.NaN,
            positionY = Float.POSITIVE_INFINITY,
            scaleX = 0f,
            scaleY = 999f,
            rotationDeg = Float.NaN,
            opacity = -2f
        )
        val safe = SelectionService.sanitizeTransform(bad)
        assertEquals(0f, safe.positionX, 0f)
        assertEquals(0f, safe.positionY, 0f)
        assertEquals(SelectionService.MIN_SCALE, safe.scaleX, 0f)
        assertEquals(SelectionService.MAX_SCALE, safe.scaleY, 0f)
        assertEquals(0f, safe.rotationDeg, 0f)
        assertEquals(0f, safe.opacity, 0f)
    }
}
