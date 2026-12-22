package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.service.MaskGestureService.PointF
import com.example.core.service.MaskGestureService.TwoFingerIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskGestureServiceTest {

    @Test
    fun detectIntent_identifiesUndecidedZoomRotateAndPanSeparately() {
        val mask = LayerMaskData(shape = LayerMaskShape.ROUND_SQUARE, widthFrac = 0.5f, heightFrac = 0.5f)
        val snap = MaskGestureService.captureTwoFingerSnapshot(mask, PointF(100f, 200f), PointF(200f, 200f))

        // Tiny jitter stays UNDECIDED
        assertEquals(
            TwoFingerIntent.UNDECIDED,
            MaskGestureService.detectTwoFingerIntent(snap, PointF(96f, 200f), PointF(204f, 200f), thresholdPx = 16f)
        )

        // Spreading fingers horizontally locks to ZOOM_ONLY
        assertEquals(
            TwoFingerIntent.ZOOM_ONLY,
            MaskGestureService.detectTwoFingerIntent(snap, PointF(60f, 200f), PointF(240f, 200f), thresholdPx = 16f)
        )

        // Twisting around fixed midpoint with same span locks to ROTATE_ONLY
        assertEquals(
            TwoFingerIntent.ROTATE_ONLY,
            MaskGestureService.detectTwoFingerIntent(snap, PointF(125f, 157f), PointF(175f, 243f), thresholdPx = 16f)
        )

        // Shifting both fingers together with same span & angle locks to PAN_ONLY
        assertEquals(
            TwoFingerIntent.PAN_ONLY,
            MaskGestureService.detectTwoFingerIntent(snap, PointF(140f, 230f), PointF(240f, 230f), thresholdPx = 16f)
        )
    }

    @Test
    fun zoomOnly_neverChangesRotationOrPositionEvenWithCombinedFingerMotion() {
        val base = LayerMaskData(
            shape = LayerMaskShape.ROUND_SQUARE,
            centerX = 0.45f,
            centerY = 0.52f,
            widthFrac = 0.4f,
            heightFrac = 0.3f,
            rotationDeg = 18f
        )
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))

        // Simultaneously pinch 2x, twist 45 deg, and shift midpoint +60,+40
        val out = MaskGestureService.applyTwoFingerTransformLocked(
            snap, TwoFingerIntent.ZOOM_ONLY,
            PointF(100f, 140f), PointF(220f, 300f), // dist=200, tilted, shifted
            400f, 400f
        )
        assertEquals(0.8f, out.widthFrac, 1e-4f)
        assertEquals(0.6f, out.heightFrac, 1e-4f)
        // Strictly frozen:
        assertEquals(base.rotationDeg, out.rotationDeg, 0f)
        assertEquals(base.centerX, out.centerX, 0f)
        assertEquals(base.centerY, out.centerY, 0f)
    }

    @Test
    fun rotateOnly_neverChangesZoomOrPositionEvenWithCombinedFingerMotion() {
        val base = LayerMaskData(
            shape = LayerMaskShape.OVAL,
            centerX = 0.45f,
            centerY = 0.52f,
            widthFrac = 0.4f,
            heightFrac = 0.25f,
            rotationDeg = 170f
        )
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))

        // Simultaneously pinch 2x, twist +30 deg, and shift midpoint
        val out = MaskGestureService.applyTwoFingerTransformLocked(
            snap, TwoFingerIntent.ROTATE_ONLY,
            PointF(110f, 150f), PointF(283f, 250f),
            400f, 400f
        )
        // Rotation wraps cleanly near -160
        assertTrue("Expected wrapped angle near -160, got ${out.rotationDeg}", out.rotationDeg < -140f && out.rotationDeg > -175f)
        // Strictly frozen:
        assertEquals(base.widthFrac, out.widthFrac, 0f)
        assertEquals(base.heightFrac, out.heightFrac, 0f)
        assertEquals(base.centerX, out.centerX, 0f)
        assertEquals(base.centerY, out.centerY, 0f)
    }

    @Test
    fun panOnly_neverChangesZoomOrRotationEvenWithCombinedFingerMotion() {
        val base = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            centerX = 0.5f,
            centerY = 0.5f,
            widthFrac = 0.45f,
            heightFrac = 0.45f,
            rotationDeg = 22f
        )
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))

        // Shift midpoint (+40, -20) while ALSO pinching and twisting
        val out = MaskGestureService.applyTwoFingerTransformLocked(
            snap, TwoFingerIntent.PAN_ONLY,
            PointF(110f, 120f), PointF(270f, 240f), // mid=(190,180)
            400f, 400f
        )
        assertEquals(0.6f, out.centerX, 1e-4f)
        assertEquals(0.45f, out.centerY, 1e-4f)
        // Strictly frozen:
        assertEquals(base.widthFrac, out.widthFrac, 0f)
        assertEquals(base.heightFrac, out.heightFrac, 0f)
        assertEquals(base.rotationDeg, out.rotationDeg, 0f)
    }

    @Test
    fun hasSignificantMotion_detectsPauseAccurately() {
        assertFalse(
            MaskGestureService.hasSignificantMotion(
                PointF(100f, 100f), PointF(200f, 200f),
                PointF(101f, 101f), PointF(201f, 199f),
                epsilonPx = 3.5f
            )
        )
        assertTrue(
            MaskGestureService.hasSignificantMotion(
                PointF(100f, 100f), PointF(200f, 200f),
                PointF(108f, 100f), PointF(200f, 200f),
                epsilonPx = 3.5f
            )
        )
    }

    @Test
    fun singleFingerHandles_resizeFeatherAndCornerRadiusWorkSmoothly() {
        val rect = LayerMaskData(
            shape = LayerMaskShape.ROUND_SQUARE,
            widthFrac = 0.5f,
            heightFrac = 0.5f,
            cornerRadiusFrac = 0.2f,
            feather = 0.1f
        )

        val taller = MaskGestureService.applyResizeAxis(rect, 0f, -150f, 400f, 400f, isTopHandle = true)
        assertEquals(0.75f, taller.heightFrac, 1e-4f)
        assertEquals(0.5f, taller.widthFrac, 1e-4f)

        val wider = MaskGestureService.applyResizeAxis(rect, 160f, 0f, 400f, 400f, isTopHandle = false)
        assertEquals(0.8f, wider.widthFrac, 1e-4f)
        assertEquals(0.5f, wider.heightFrac, 1e-4f)

        val feathered = MaskGestureService.applyFeatherDelta(rect, 100f, 146f, featherRangePx = 92f)
        assertEquals(0.6f, feathered.feather, 1e-4f)

        val sharper = MaskGestureService.applyFeatherDelta(feathered, 146f, 0f, featherRangePx = 92f)
        assertEquals(0f, sharper.feather, 1e-4f)

        val rounder = MaskGestureService.applyCornerRadiusDelta(
            rect,
            startLocalMaskPos = PointF(-100f, 100f),
            currentLocalMaskPos = PointF(-60f, 60f),
            layerWidth = 400f,
            layerHeight = 400f
        )
        assertTrue("Expected corner radius to increase from 0.2, got ${rounder.cornerRadiusFrac}", rounder.cornerRadiusFrac > 0.5f)
    }
}
