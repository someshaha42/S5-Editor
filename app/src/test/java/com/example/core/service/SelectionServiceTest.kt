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
    fun selectionBoundary_matchesExactObjectCornersWithZeroGap() {
        val transform = TransformState(
            positionX = 14f,
            positionY = -22f,
            scaleX = 1.6f,
            scaleY = 0.9f,
            rotationDeg = 33f
        )
        val corners = SelectionService.objectCornersInCanvas(canvas, objSize, transform)

        val expectedTL = SelectionService.objectLocalToCanvas(SelectionService.Point2D(-100f, -100f), canvas, transform)
        val expectedTR = SelectionService.objectLocalToCanvas(SelectionService.Point2D(100f, -100f), canvas, transform)
        val expectedBR = SelectionService.objectLocalToCanvas(SelectionService.Point2D(100f, 100f), canvas, transform)
        val expectedBL = SelectionService.objectLocalToCanvas(SelectionService.Point2D(-100f, 100f), canvas, transform)

        assertEquals(expectedTL, corners.topLeft)
        assertEquals(expectedTR, corners.topRight)
        assertEquals(expectedBR, corners.bottomRight)
        assertEquals(expectedBL, corners.bottomLeft)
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
        assertEquals(1f, safe.scaleX, 0f) // non-positive guarded to safe default 1f
        assertEquals(999f, safe.scaleY, 0f) // unrestricted zoom preserved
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
    fun extremeZoom_isUnrestrictedAndPreservesExactPosition() {
        val baseT = TransformState(positionX = -15f, positionY = 55f, scaleX = 4f, scaleY = 4f, rotationDeg = 0f)
        val p1Start = SelectionService.Point2D(150f, 300f)
        val p2Fixed = SelectionService.Point2D(250f, 300f)
        val p1Far = SelectionService.Point2D(50f, 300f) // 2x zoom -> 8x total scale

        val metrics = SelectionService.computeTwoFingerMetrics(p1Start.x, p1Start.y, p2Fixed.x, p2Fixed.y)
        val baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1Start.x, p1Start.y, p2Fixed.x, p2Fixed.y)

        val result = SelectionService.computeTwoFingerAnchoredTransform(baseline, p1Far.x, p1Far.y, p2Fixed.x, p2Fixed.y, canvas, objSize)

        assertEquals(8f, result.scaleX, 0.001f)
        assertEquals(8f, result.scaleY, 0.001f)
        assertEquals(-15f, result.positionX, 0f)
        assertEquals(55f, result.positionY, 0f)
    }

    @Test
    fun mirrorFlip_preservesExactScreenSideControlCornerPositions() {
        val unflipped = TransformState(positionX = 18f, positionY = -24f, scaleX = 1.4f, scaleY = 1.1f, rotationDeg = 27f, flipX = false, flipY = false)
        val flippedX = unflipped.copy(flipX = true)
        val flippedY = unflipped.copy(flipY = true)
        val flippedBoth = unflipped.copy(flipX = true, flipY = true)

        val expected = SelectionService.objectCornersInCanvas(canvas, objSize, unflipped)
        assertEquals(expected, SelectionService.objectCornersInCanvas(canvas, objSize, flippedX))
        assertEquals(expected, SelectionService.objectCornersInCanvas(canvas, objSize, flippedY))
        assertEquals(expected, SelectionService.objectCornersInCanvas(canvas, objSize, flippedBoth))
    }

    @Test
    fun anisotropicUnrestrictedZoom_preservesAspectRatioAndPosition() {
        val baseT = TransformState(positionX = 12f, positionY = -34f, scaleX = 2.0f, scaleY = 1.0f, rotationDeg = 10f)
        val p1 = SelectionService.Point2D(150f, 300f)
        val p2Start = SelectionService.Point2D(250f, 300f)
        val p2End = SelectionService.Point2D(550f, 300f) // 4x zoom -> unrestricted 8x / 4x

        val metrics = SelectionService.computeTwoFingerMetrics(p1.x, p1.y, p2Start.x, p2Start.y)
        val baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1.x, p1.y, p2Start.x, p2Start.y)

        val result = SelectionService.computeTwoFingerAnchoredTransform(baseline, p1.x, p1.y, p2End.x, p2End.y, canvas, objSize)

        assertEquals(8f, result.scaleX, 0.001f)
        assertEquals(4f, result.scaleY, 0.001f) // preserves 2:1 ratio
        assertEquals(12f, result.positionX, 0f)
        assertEquals(-34f, result.positionY, 0f)
    }

    @Test
    fun continuousRotation_exceeds360DegreesAndPersistsAcrossGestures() {
        val baseT = TransformState(positionX = 20f, positionY = -10f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
        val p1 = SelectionService.Point2D(100f, 300f)
        val angles = listOf(0f, 90f, 180f, 270f, 360f, 450f, 540f, 630f, 720f)
        fun p2At(deg: Float): SelectionService.Point2D {
            val rad = Math.toRadians(deg.toDouble())
            return SelectionService.Point2D(
                x = p1.x + (kotlin.math.cos(rad) * 100.0).toFloat(),
                y = p1.y + (kotlin.math.sin(rad) * 100.0).toFloat()
            )
        }

        val startP2 = p2At(angles.first())
        val metrics = SelectionService.computeTwoFingerMetrics(p1.x, p1.y, startP2.x, startP2.y)
        var baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1.x, p1.y, startP2.x, startP2.y)
        var latestTransform = baseT

        for (deg in angles.drop(1)) {
            val currP2 = p2At(deg)
            latestTransform = SelectionService.computeTwoFingerAnchoredTransform(
                baseline, p1.x, p1.y, currP2.x, currP2.y, canvas, objSize
            )
            baseline = SelectionService.advanceTwoFingerBaseline(baseline, p1.x, p1.y, currP2.x, currP2.y)
            assertEquals(deg, latestTransform.rotationDeg, 0.2f)
            assertEquals(20f, latestTransform.positionX, 0f)
            assertEquals(-10f, latestTransform.positionY, 0f)
        }

        // Start a second gesture from persisted 720° angle — must NOT reset to 0°
        val g2Start = p2At(0f)
        val g2End = p2At(45f)
        val g2Metrics = SelectionService.computeTwoFingerMetrics(p1.x, p1.y, g2Start.x, g2Start.y)
        val g2Baseline = SelectionService.TwoFingerBaseline("obj", 3L, 4L, latestTransform, g2Metrics, p1.x, p1.y, g2Start.x, g2Start.y)
        val afterSecondGesture = SelectionService.computeTwoFingerAnchoredTransform(
            g2Baseline, p1.x, p1.y, g2End.x, g2End.y, canvas, objSize
        )
        assertEquals(765f, afterSecondGesture.rotationDeg, 0.2f)
        assertEquals(20f, afterSecondGesture.positionX, 0f)
        assertEquals(-10f, afterSecondGesture.positionY, 0f)
    }

    @Test
    fun continuousRotation_counterClockwiseBeyondMinus360() {
        val baseT = TransformState(positionX = -5f, positionY = 15f, scaleX = 1.2f, scaleY = 1.2f, rotationDeg = 30f)
        val p1 = SelectionService.Point2D(200f, 300f)
        fun p2At(deg: Float): SelectionService.Point2D {
            val rad = Math.toRadians(deg.toDouble())
            return SelectionService.Point2D(
                x = p1.x + (kotlin.math.cos(rad) * 120.0).toFloat(),
                y = p1.y + (kotlin.math.sin(rad) * 120.0).toFloat()
            )
        }

        val startP2 = p2At(0f)
        val metrics = SelectionService.computeTwoFingerMetrics(p1.x, p1.y, startP2.x, startP2.y)
        var baseline = SelectionService.TwoFingerBaseline("obj", 1L, 2L, baseT, metrics, p1.x, p1.y, startP2.x, startP2.y)
        var latestTransform = baseT

        for (step in listOf(-90f, -180f, -270f, -360f, -450f)) {
            val currP2 = p2At(step)
            latestTransform = SelectionService.computeTwoFingerAnchoredTransform(
                baseline, p1.x, p1.y, currP2.x, currP2.y, canvas, objSize
            )
            baseline = SelectionService.advanceTwoFingerBaseline(baseline, p1.x, p1.y, currP2.x, currP2.y)
        }

        assertEquals(-420f, latestTransform.rotationDeg, 0.2f)
        assertEquals(-5f, latestTransform.positionX, 0f)
        assertEquals(15f, latestTransform.positionY, 0f)
    }
}
