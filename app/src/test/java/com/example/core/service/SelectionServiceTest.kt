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
    fun twoFingerParallelMove_doesNotTranslatePosition() {
        val baseT = TransformState(positionX = 10f, positionY = -20f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val baseMetrics = SelectionService.computeTwoFingerMetrics(100f, 200f, 200f, 200f)
        val baseline = SelectionService.TwoFingerBaseline("a", 1L, 2L, baseT, baseMetrics)

        val moved = SelectionService.computeTwoFingerMetrics(140f, 250f, 240f, 250f)
        val result1 = SelectionService.computeBaselineTransform(baseline, moved, canvas, objSize)
        val result2 = SelectionService.computeBaselineTransform(baseline, moved, canvas, objSize)

        // Strict position lock: centroid translation MUST be ignored!
        assertEquals(10f, result1.positionX, 0f)
        assertEquals(-20f, result1.positionY, 0f)
        assertEquals(1f, result1.scaleX, 0.001f)
        assertEquals(0f, result1.rotationDeg, 0.01f)
        assertEquals(result1, result2)
    }

    @Test
    fun twoFingerPinch_zoomsOnlyWithStrictPositionLock() {
        val baseT = TransformState(positionX = 25f, positionY = -15f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val baseMetrics = SelectionService.computeTwoFingerMetrics(150f, 300f, 250f, 300f)
        val baseline = SelectionService.TwoFingerBaseline("a", 1L, 2L, baseT, baseMetrics)

        val zoomed = SelectionService.computeTwoFingerMetrics(100f, 300f, 300f, 300f)
        val result = SelectionService.computeBaselineTransform(baseline, zoomed, canvas, objSize)

        assertEquals(2f, result.scaleX, 0.01f)
        assertEquals(2f, result.scaleY, 0.01f)
        assertEquals(25f, result.positionX, 0f)
        assertEquals(-15f, result.positionY, 0f)
        assertEquals(0f, result.rotationDeg, 0.01f)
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

    @Test
    fun singleFingerDrag_movesObjectSynchronouslyFromBaseline() {
        val baseT = TransformState(positionX = 12f, positionY = -8f, scaleX = 1.5f, scaleY = 1.5f, rotationDeg = 22f)
        val baseline = SelectionService.SingleFingerBaseline("obj", 7L, baseT, 180f, 260f)

        val moved = SelectionService.computeSingleFingerTransform(baseline, 230f, 300f, canvas, objSize)
        assertEquals(62f, moved.positionX, 0.01f)
        assertEquals(32f, moved.positionY, 0.01f)
        assertEquals(1.5f, moved.scaleX, 0.001f)
        assertEquals(22f, moved.rotationDeg, 0.01f)
    }

    @Test
    fun twoFingerRotation_rotatesOnlyWithStrictPositionLock() {
        val baseT = TransformState(positionX = 33f, positionY = -17f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val p1 = SelectionService.Point2D(150f, 250f)
        val p2Start = SelectionService.Point2D(250f, 250f)
        val p2End = SelectionService.Point2D(150f, 350f) // Orbit 90 deg around p1

        val metrics = SelectionService.computeTwoFingerMetrics(p1.x, p1.y, p2Start.x, p2Start.y)
        val baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1.x, p1.y, p2Start.x, p2Start.y)

        val result = SelectionService.computeTwoFingerAnchoredTransform(baseline, p1.x, p1.y, p2End.x, p2End.y, canvas, objSize)

        assertEquals(90f, result.rotationDeg, 0.05f)
        assertEquals(1f, result.scaleX, 0.01f)
        assertEquals(33f, result.positionX, 0f)
        assertEquals(-17f, result.positionY, 0f)
    }

    @Test
    fun twoFingerZoom_scalesOnlyWithStrictPositionLock() {
        val baseT = TransformState(positionX = 10f, positionY = 20f, scaleX = 1f, scaleY = 1f, rotationDeg = 15f)
        val p1 = SelectionService.Point2D(140f, 240f)
        val p2Start = SelectionService.Point2D(220f, 240f)
        val p2ZoomIn = SelectionService.Point2D(300f, 240f) // Distance doubled -> 2x zoom

        val metrics = SelectionService.computeTwoFingerMetrics(p1.x, p1.y, p2Start.x, p2Start.y)
        val baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1.x, p1.y, p2Start.x, p2Start.y)

        val zoomedIn = SelectionService.computeTwoFingerAnchoredTransform(baseline, p1.x, p1.y, p2ZoomIn.x, p2ZoomIn.y, canvas, objSize)

        assertEquals(2f, zoomedIn.scaleX, 0.01f)
        assertEquals(15f, zoomedIn.rotationDeg, 0.05f)
        assertEquals(10f, zoomedIn.positionX, 0f)
        assertEquals(20f, zoomedIn.positionY, 0f)
    }

    @Test
    fun simultaneousZoomAndRotation_keepsPositionStrictlyLockedEvenWhenFingersTranslate() {
        val baseT = TransformState(positionX = 42f, positionY = -28f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val p1Start = SelectionService.Point2D(160f, 260f)
        val p2Start = SelectionService.Point2D(260f, 260f)
        val p1End = SelectionService.Point2D(190f, 240f)
        val p2End = SelectionService.Point2D(190f, 440f) // Shifted + rotated 90 deg + zoomed 2x

        val metrics = SelectionService.computeTwoFingerMetrics(p1Start.x, p1Start.y, p2Start.x, p2Start.y)
        val baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1Start.x, p1Start.y, p2Start.x, p2Start.y)

        val result = SelectionService.computeTwoFingerAnchoredTransform(baseline, p1End.x, p1End.y, p2End.x, p2End.y, canvas, objSize)

        assertEquals(2f, result.scaleX, 0.01f)
        assertEquals(90f, result.rotationDeg, 0.05f)
        assertEquals(42f, result.positionX, 0f)
        assertEquals(-28f, result.positionY, 0f)
    }

    @Test
    fun clampedMaxScale_preservesExactPosition() {
        val baseT = TransformState(positionX = -15f, positionY = 55f, scaleX = 4f, scaleY = 4f, rotationDeg = 0f)
        val p1Start = SelectionService.Point2D(150f, 300f)
        val p2Fixed = SelectionService.Point2D(250f, 300f)
        val p1Far = SelectionService.Point2D(50f, 300f)

        val metrics = SelectionService.computeTwoFingerMetrics(p1Start.x, p1Start.y, p2Fixed.x, p2Fixed.y)
        val baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1Start.x, p1Start.y, p2Fixed.x, p2Fixed.y)

        val result = SelectionService.computeTwoFingerAnchoredTransform(baseline, p1Far.x, p1Far.y, p2Fixed.x, p2Fixed.y, canvas, objSize)

        assertEquals(SelectionService.MAX_SCALE, result.scaleX, 0.001f)
        assertEquals(-15f, result.positionX, 0f)
        assertEquals(55f, result.positionY, 0f)
    }

    @Test
    fun mirrorFlip_preservesExactScreenSideControlCornerPositions() {
        val unflipped = TransformState(positionX = 18f, positionY = -24f, scaleX = 1.4f, scaleY = 1.1f, rotationDeg = 27f, flipX = false, flipY = false)
        val flippedX = unflipped.copy(flipX = true)
        val flippedY = unflipped.copy(flipY = true)
        val flippedBoth = unflipped.copy(flipX = true, flipY = true)

        val expected = SelectionService.objectCornersInCanvas(canvas, objSize, unflipped, screenGapPx = 8f)
        assertEquals(expected, SelectionService.objectCornersInCanvas(canvas, objSize, flippedX, screenGapPx = 8f))
        assertEquals(expected, SelectionService.objectCornersInCanvas(canvas, objSize, flippedY, screenGapPx = 8f))
        assertEquals(expected, SelectionService.objectCornersInCanvas(canvas, objSize, flippedBoth, screenGapPx = 8f))
    }

    @Test
    fun cornerResizeHandle_scalesSmoothlyFromExactCurrentScaleWithZeroPositionOrRotationDrift() {
        val startTransform = TransformState(
            positionX = 185f,
            positionY = -240f,
            scaleX = 1.8f,
            scaleY = 1.8f,
            rotationDeg = 35f,
            flipX = true
        )
        val baseline = SelectionService.CornerResizeBaseline(
            objectId = "obj",
            baselineTransform = startTransform,
            baselineDistance = 120f
        )

        // At gesture start (no movement): exact current scale, zero shrink/enlarge jump
        val initial = SelectionService.computeCornerResizeTransform(baseline, 120f, canvas, objSize)
        assertEquals(1.8f, initial.scaleX, 0.0001f)
        assertEquals(1.8f, initial.scaleY, 0.0001f)
        assertEquals(185f, initial.positionX, 0f)
        assertEquals(-240f, initial.positionY, 0f)
        assertEquals(35f, initial.rotationDeg, 0f)
        assertTrue(initial.flipX)

        // Re-evaluating the same distance produces identical result (no oscillation/accumulation)
        val enlarged = SelectionService.computeCornerResizeTransform(baseline, 180f, canvas, objSize)
        val enlargedAgain = SelectionService.computeCornerResizeTransform(baseline, 180f, canvas, objSize)
        assertEquals(2.7f, enlarged.scaleX, 0.001f)
        assertEquals(2.7f, enlarged.scaleY, 0.001f)
        assertEquals(enlarged, enlargedAgain)
        assertEquals(185f, enlarged.positionX, 0f)
        assertEquals(-240f, enlarged.positionY, 0f)
        assertEquals(35f, enlarged.rotationDeg, 0f)
        assertTrue(enlarged.flipX)

        // Smooth proportional shrink
        val shrunk = SelectionService.computeCornerResizeTransform(baseline, 60f, canvas, objSize)
        assertEquals(0.9f, shrunk.scaleX, 0.001f)
        assertEquals(0.9f, shrunk.scaleY, 0.001f)
        assertEquals(185f, shrunk.positionX, 0f)
        assertEquals(-240f, shrunk.positionY, 0f)
    }

    @Test
    fun clampCornerBadgeCenter_preservesInteriorCornersAndClampsEdges() {
        val interior = SelectionService.Point2D(120f, 240f)
        assertEquals(interior, SelectionService.clampCornerBadgeCenter(interior, canvas, 18f))

        val outside = SelectionService.Point2D(-12f, 650f)
        val clamped = SelectionService.clampCornerBadgeCenter(outside, canvas, 18f)
        assertEquals(18f, clamped.x, 0f)
        assertEquals(582f, clamped.y, 0f)

        // With outer backdrop padding, corner at (-8, 120) stays un-clamped right on its outline vertex
        val inBackdrop = SelectionService.Point2D(-8f, 120f)
        assertEquals(inBackdrop, SelectionService.clampCornerBadgeCenterInBounds(inBackdrop, -40f, 15f, 440f, 585f))

        val pastOuterBackdrop = SelectionService.Point2D(-90f, 620f)
        val outerClamped = SelectionService.clampCornerBadgeCenterInBounds(pastOuterBackdrop, -40f, 15f, 440f, 585f)
        assertEquals(-40f, outerClamped.x, 0f)
        assertEquals(585f, outerClamped.y, 0f)
    }
}
