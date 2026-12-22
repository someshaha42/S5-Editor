package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.service.MaskGestureService.PointF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskGestureServiceTest {

    @Test
    fun split_oneFingerPositionOnly_twoFingerRotationOnly_noZoomOrDrift() {
        val base = LayerMaskData(
            shape = LayerMaskShape.SPLIT,
            centerX = 0.5f,
            centerY = 0.5f,
            widthFrac = 0.6f,
            heightFrac = 0.4f,
            rotationDeg = 15f
        )

        // 1-Finger moves position ONLY; rotation and dimensions strictly frozen
        val moved = MaskGestureService.applySingleFingerPosition(base, dxLocal = 80f, dyLocal = -40f, layerWidth = 400f, layerHeight = 400f)
        assertEquals(0.7f, moved.centerX, 1e-4f)
        assertEquals(0.4f, moved.centerY, 1e-4f)
        assertEquals(base.rotationDeg, moved.rotationDeg, 0f)
        assertEquals(base.widthFrac, moved.widthFrac, 0f)
        assertEquals(base.heightFrac, moved.heightFrac, 0f)

        // 2-Finger rotates ONLY even with massive pinch (2.5x) and midpoint translation
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))
        val rotated = MaskGestureService.applyTwoFingerGesture(snap, PointF(200f, 50f), PointF(200f, 300f)) // +90 deg, 2.5x pinch, shifted
        assertEquals(105f, rotated.rotationDeg, 1e-3f)
        assertEquals(base.centerX, rotated.centerX, 0f)
        assertEquals(base.centerY, rotated.centerY, 0f)
        assertEquals(base.widthFrac, rotated.widthFrac, 0f)
        assertEquals(base.heightFrac, rotated.heightFrac, 0f)
    }

    @Test
    fun mirror_twoFingerSpacingOnly_noZoomRotationOrPosition() {
        val base = LayerMaskData(
            shape = LayerMaskShape.MIRROR,
            centerX = 0.42f,
            centerY = 0.58f,
            widthFrac = 0.8f,
            heightFrac = 0.30f,
            rotationDeg = -20f
        )
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))

        // Pinch 2x while also twisting and translating midpoint
        val out = MaskGestureService.applyTwoFingerGesture(snap, PointF(150f, 100f), PointF(250f, 273.205f)) // dist=200
        assertEquals(0.60f, out.heightFrac, 1e-3f)
        assertEquals(base.widthFrac, out.widthFrac, 0f)
        assertEquals(base.centerX, out.centerX, 0f)
        assertEquals(base.centerY, out.centerY, 0f)
        assertEquals(base.rotationDeg, out.rotationDeg, 0f)
    }

    @Test
    fun rectangle_twoFingerOverallSizeOnly_redHandlesStrictWidthAndHeightOnly() {
        val base = LayerMaskData(
            shape = LayerMaskShape.ROUND_SQUARE,
            centerX = 0.48f,
            centerY = 0.52f,
            widthFrac = 0.4f,
            heightFrac = 0.3f,
            rotationDeg = 12f
        )

        // 2-Finger scales proportionally ONLY; position & rotation strictly frozen
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))
        val scaled = MaskGestureService.applyTwoFingerGesture(snap, PointF(120f, 140f), PointF(280f, 260f)) // dist=200
        assertEquals(0.8f, scaled.widthFrac, 1e-4f)
        assertEquals(0.6f, scaled.heightFrac, 1e-4f)
        assertEquals(base.centerX, scaled.centerX, 0f)
        assertEquals(base.centerY, scaled.centerY, 0f)
        assertEquals(base.rotationDeg, scaled.rotationDeg, 0f)

        // Horizontal red handle modifies width ONLY
        val wider = MaskGestureService.applyRectangleDimensionHandle(base, maskLocalX = 160f, maskLocalY = 45f, layerWidth = 400f, layerHeight = 400f, isHorizontalWidth = true)
        assertEquals(0.8f, wider.widthFrac, 1e-4f)
        assertEquals(base.heightFrac, wider.heightFrac, 0f)
        assertEquals(base.centerX, wider.centerX, 0f)
        assertEquals(base.centerY, wider.centerY, 0f)
        assertEquals(base.rotationDeg, wider.rotationDeg, 0f)

        // Vertical red handle modifies height ONLY
        val taller = MaskGestureService.applyRectangleDimensionHandle(base, maskLocalX = 95f, maskLocalY = -150f, layerWidth = 400f, layerHeight = 400f, isHorizontalWidth = false)
        assertEquals(0.75f, taller.heightFrac, 1e-4f)
        assertEquals(base.widthFrac, taller.widthFrac, 0f)
        assertEquals(base.centerX, taller.centerX, 0f)
        assertEquals(base.centerY, taller.centerY, 0f)
        assertEquals(base.rotationDeg, taller.rotationDeg, 0f)
    }

    @Test
    fun circle_twoFingerPreservesAspectRatio_shapeHandlesPreserveEffectiveSize() {
        val base = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            centerX = 0.5f,
            centerY = 0.5f,
            widthFrac = 0.6f,
            heightFrac = 0.4f,
            rotationDeg = 25f
        )
        val initialSize = MaskGestureService.computeEffectiveSize(base)

        // 2-Finger scales overall size while preserving exact width/height aspect ratio
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))
        val scaled = MaskGestureService.applyTwoFingerGesture(snap, PointF(50f, 200f), PointF(250f, 200f)) // dist=200 (2x)
        assertEquals(1.2f, scaled.widthFrac, 1e-4f)
        assertEquals(0.8f, scaled.heightFrac, 1e-4f)
        assertEquals(base.widthFrac / base.heightFrac, scaled.widthFrac / scaled.heightFrac, 1e-4f)
        assertEquals(base.centerX, scaled.centerX, 0f)
        assertEquals(base.centerY, scaled.centerY, 0f)
        assertEquals(base.rotationDeg, scaled.rotationDeg, 0f)

        // Horizontal shape handle reshapes width-to-height proportion while keeping overall size constant
        val reshapedH = MaskGestureService.applyCircleShapeHandle(
            base, maskLocalX = 160f, maskLocalY = 0f, layerWidth = 400f, layerHeight = 400f, isHorizontalShape = true
        )
        assertEquals(initialSize, MaskGestureService.computeEffectiveSize(reshapedH), 1e-4f)
        assertTrue(reshapedH.widthFrac > base.widthFrac)
        assertTrue(reshapedH.heightFrac < base.heightFrac)
        assertEquals(base.centerX, reshapedH.centerX, 0f)
        assertEquals(base.rotationDeg, reshapedH.rotationDeg, 0f)

        // Vertical shape handle reshapes height-to-width proportion while keeping overall size constant
        val reshapedV = MaskGestureService.applyCircleShapeHandle(
            base, maskLocalX = 0f, maskLocalY = -160f, layerWidth = 400f, layerHeight = 400f, isHorizontalShape = false
        )
        assertEquals(initialSize, MaskGestureService.computeEffectiveSize(reshapedV), 1e-4f)
        assertTrue(reshapedV.heightFrac > base.heightFrac)
        assertTrue(reshapedV.widthFrac < base.widthFrac)
        assertEquals(base.centerY, reshapedV.centerY, 0f)
        assertEquals(base.rotationDeg, reshapedV.rotationDeg, 0f)
    }

    @Test
    fun ovalStadium_twoFingerStraightSideSpacingOnly_leftRightCurvatureIndependent() {
        val base = LayerMaskData(
            shape = LayerMaskShape.OVAL,
            centerX = 0.5f,
            centerY = 0.5f,
            widthFrac = 0.72f,
            heightFrac = 0.32f,
            rotationDeg = 8f,
            leftEndCurvature = 0.5f,
            rightEndCurvature = 0.5f
        )

        // 2-Finger alters straight-side spacing (heightFrac) ONLY
        val snap = MaskGestureService.captureTwoFingerSnapshot(base, PointF(100f, 200f), PointF(200f, 200f))
        val spaced = MaskGestureService.applyTwoFingerGesture(snap, PointF(100f, 150f), PointF(250f, 250f))
        assertTrue(spaced.heightFrac > base.heightFrac)
        assertEquals(base.widthFrac, spaced.widthFrac, 0f)
        assertEquals(base.leftEndCurvature, spaced.leftEndCurvature, 0f)
        assertEquals(base.rightEndCurvature, spaced.rightEndCurvature, 0f)
        assertEquals(base.centerX, spaced.centerX, 0f)
        assertEquals(base.centerY, spaced.centerY, 0f)
        assertEquals(base.rotationDeg, spaced.rotationDeg, 0f)

        // Left curvature handle changes leftEndCurvature ONLY
        val leftUpdated = MaskGestureService.applyOvalEndCurvatureHandle(
            base, startLocalMaskX = -144f, currentLocalMaskX = -112f, layerWidth = 400f, layerHeight = 400f, isLeftEnd = true
        )
        assertTrue(leftUpdated.leftEndCurvature > base.leftEndCurvature)
        assertEquals(base.rightEndCurvature, leftUpdated.rightEndCurvature, 0f)
        assertEquals(base.widthFrac, leftUpdated.widthFrac, 0f)
        assertEquals(base.heightFrac, leftUpdated.heightFrac, 0f)

        // Right curvature handle changes rightEndCurvature ONLY
        val rightUpdated = MaskGestureService.applyOvalEndCurvatureHandle(
            base, startLocalMaskX = 144f, currentLocalMaskX = 176f, layerWidth = 400f, layerHeight = 400f, isLeftEnd = false
        )
        assertTrue(rightUpdated.rightEndCurvature < base.rightEndCurvature)
        assertEquals(base.leftEndCurvature, rightUpdated.leftEndCurvature, 0f)
        assertEquals(base.widthFrac, rightUpdated.widthFrac, 0f)
        assertEquals(base.heightFrac, rightUpdated.heightFrac, 0f)
    }
}
