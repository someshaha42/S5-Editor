package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.service.MaskGestureService.PointF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskGestureServiceTest {

    @Test
    fun twoFingerPinch_scalesCircleOvalRectangleAndMirror() {
        val p1Start = PointF(100f, 200f)
        val p2Start = PointF(200f, 200f) // span = 100
        val p1End = PointF(50f, 200f)
        val p2End = PointF(250f, 200f)   // span = 200 -> 2x zoom

        val circleStart = LayerMaskData(shape = LayerMaskShape.CIRCLE, widthFrac = 0.4f, heightFrac = 0.4f)
        val circleSnap = MaskGestureService.captureTwoFingerSnapshot(circleStart, p1Start, p2Start)
        val circleZoomed = MaskGestureService.applyTwoFingerTransform(circleSnap, p1End, p2End, 400f, 400f)
        assertEquals(0.8f, circleZoomed.widthFrac, 1e-4f)
        assertEquals(0.8f, circleZoomed.heightFrac, 1e-4f)

        val rectStart = LayerMaskData(shape = LayerMaskShape.ROUND_SQUARE, widthFrac = 0.5f, heightFrac = 0.3f)
        val rectSnap = MaskGestureService.captureTwoFingerSnapshot(rectStart, p1Start, p2Start)
        val rectZoomed = MaskGestureService.applyTwoFingerTransform(rectSnap, p1End, p2End, 400f, 400f)
        assertEquals(1.0f, rectZoomed.widthFrac, 1e-4f)
        assertEquals(0.6f, rectZoomed.heightFrac, 1e-4f)

        val ovalStart = LayerMaskData(shape = LayerMaskShape.OVAL, widthFrac = 0.4f, heightFrac = 0.25f)
        val ovalSnap = MaskGestureService.captureTwoFingerSnapshot(ovalStart, p1Start, p2Start)
        val ovalZoomed = MaskGestureService.applyTwoFingerTransform(ovalSnap, p1End, p2End, 400f, 400f)
        assertEquals(0.8f, ovalZoomed.widthFrac, 1e-4f)
        assertEquals(0.5f, ovalZoomed.heightFrac, 1e-4f)

        val mirrorStart = LayerMaskData(shape = LayerMaskShape.MIRROR, heightFrac = 0.3f)
        val mirrorSnap = MaskGestureService.captureTwoFingerSnapshot(mirrorStart, p1Start, p2Start)
        val mirrorZoomed = MaskGestureService.applyTwoFingerTransform(mirrorSnap, p1End, p2End, 400f, 400f)
        assertEquals(0.6f, mirrorZoomed.heightFrac, 1e-4f)
    }

    @Test
    fun twoFingerTwistAndPan_rotatesAndMovesSmoothlyAcrossWraparound() {
        val split = LayerMaskData(
            shape = LayerMaskShape.SPLIT,
            centerX = 0.5f,
            centerY = 0.5f,
            rotationDeg = 170f
        )
        // Start midpoint is (150, 200), horizontal (0 deg); twist by +30 deg while shifting (+40, -20) -> (190, 180)
        val snap = MaskGestureService.captureTwoFingerSnapshot(split, PointF(100f, 200f), PointF(200f, 200f))
        val rotated = MaskGestureService.applyTwoFingerTransform(
            snap,
            PointF(190f - 43f, 180f - 25f),
            PointF(190f + 43f, 180f + 25f),
            400f,
            400f
        )
        assertEquals(0.6f, rotated.centerX, 0.01f)
        assertEquals(0.45f, rotated.centerY, 0.01f)
        // 170 + ~30 deg wraps cleanly into negative angle near -160 deg
        assertTrue("Expected wrapped angle near -160, got ${rotated.rotationDeg}", rotated.rotationDeg < -140f && rotated.rotationDeg > -175f)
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

        // Dragging inward from bottom-left (right + up) rounds corners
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
