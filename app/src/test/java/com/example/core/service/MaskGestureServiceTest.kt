package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskGestureServiceTest {

    @Test
    fun supportsTwoFingerZoom_enabledOnlyForCircleAndRectangle() {
        assertTrue(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.CIRCLE))
        assertTrue(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.ROUND_SQUARE))
        assertFalse(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.SPLIT))
        assertFalse(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.MIRROR))
        assertFalse(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.NONE))
    }

    @Test
    fun selectionService_singleFingerPositionMovesAllFourToolsWithoutChangingZoomOrRotation() {
        listOf(
            LayerMaskShape.SPLIT,
            LayerMaskShape.MIRROR,
            LayerMaskShape.ROUND_SQUARE,
            LayerMaskShape.CIRCLE
        ).forEach { shape ->
            val base = LayerMaskData(
                shape = shape,
                centerX = 0.5f,
                centerY = 0.5f,
                widthFrac = 0.5f,
                heightFrac = 0.4f,
                rotationDeg = 22f
            )
            val session = MaskGestureService.beginSingleFingerSession(
                base, pointerId = 1L, startFingerX = 100f, startFingerY = 100f, layerWidth = 400f, layerHeight = 400f
            )
            val moved = MaskGestureService.applySingleFingerSession(
                session, currFingerX = 180f, currFingerY = 60f, layerWidth = 400f, layerHeight = 400f
            )
            assertEquals(0.7f, moved.centerX, 1e-4f)
            assertEquals(0.4f, moved.centerY, 1e-4f)
            assertEquals(base.rotationDeg, moved.rotationDeg, 0f)
            assertEquals(base.widthFrac, moved.widthFrac, 0f)
            assertEquals(base.heightFrac, moved.heightFrac, 0f)
        }
    }

    @Test
    fun splitAndMirror_twoFingerRotatesViaSelectionService_zoomStrictlyDisabled_positionLocked() {
        listOf(LayerMaskShape.SPLIT, LayerMaskShape.MIRROR).forEach { shape ->
            val base = LayerMaskData(
                shape = shape,
                centerX = 0.42f,
                centerY = 0.58f,
                widthFrac = 0.7f,
                heightFrac = 0.35f,
                rotationDeg = 15f
            )
            val session = MaskGestureService.beginTwoFingerSession(
                base, pointerId1 = 1L, pointerId2 = 2L,
                p1X = 100f, p1Y = 200f, p2X = 200f, p2Y = 200f,
                layerWidth = 400f, layerHeight = 400f
            )
            // Rotate +90 deg while pinching 2.5x and shifting midpoint
            val (_, out) = MaskGestureService.applyTwoFingerSession(
                session, currP1X = 200f, currP1Y = 50f, currP2X = 200f, currP2Y = 300f,
                layerWidth = 400f, layerHeight = 400f
            )
            assertEquals(105f, out.rotationDeg, 1e-3f)
            assertEquals(base.widthFrac, out.widthFrac, 0f)
            assertEquals(base.heightFrac, out.heightFrac, 0f)
            assertEquals(base.centerX, out.centerX, 0f)
            assertEquals(base.centerY, out.centerY, 0f)
        }
    }

    @Test
    fun circleAndRectangle_twoFingerZoomsAndRotatesViaSelectionService_positionLocked() {
        val circle = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            centerX = 0.48f,
            centerY = 0.52f,
            widthFrac = 0.5f,
            heightFrac = 0.5f,
            circleSquashX = 0.6f,
            circleSquashY = 1.0f,
            rotationDeg = 10f
        )
        val cSession = MaskGestureService.beginTwoFingerSession(
            circle, 1L, 2L, 100f, 200f, 200f, 200f, 400f, 400f
        )
        val (_, cOut) = MaskGestureService.applyTwoFingerSession(
            cSession, 150f, 100f, 150f, 300f, 400f, 400f // 2x zoom + 90 deg rotation
        )
        assertEquals(1.0f, cOut.widthFrac, 1e-4f)
        assertEquals(1.0f, cOut.heightFrac, 1e-4f)
        assertEquals(100f, cOut.rotationDeg, 1e-3f)
        assertEquals(0.6f, cOut.circleSquashX, 0f)
        assertEquals(1.0f, cOut.circleSquashY, 0f)
        assertEquals(circle.centerX, cOut.centerX, 0f)
        assertEquals(circle.centerY, cOut.centerY, 0f)

        val rect = LayerMaskData(
            shape = LayerMaskShape.ROUND_SQUARE,
            centerX = 0.5f,
            centerY = 0.5f,
            widthFrac = 0.4f,
            heightFrac = 0.2f,
            rotationDeg = 0f
        )
        val rSession = MaskGestureService.beginTwoFingerSession(
            rect, 1L, 2L, 100f, 200f, 200f, 200f, 400f, 400f
        )
        val (_, rOut) = MaskGestureService.applyTwoFingerSession(
            rSession, 50f, 200f, 250f, 200f, 400f, 400f // 2x zoom
        )
        assertEquals(0.8f, rOut.widthFrac, 1e-4f)
        assertEquals(0.4f, rOut.heightFrac, 1e-4f)
        assertEquals(rect.centerX, rOut.centerX, 0f)
        assertEquals(rect.centerY, rOut.centerY, 0f)
    }

    @Test
    fun circleSquashHandles_compressInwardAndLockAtOriginalSize_neverStretchLarger() {
        val base = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            widthFrac = 0.5f, // baseRadius = 100px on 400x400 canvas
            heightFrac = 0.5f,
            circleSquashX = 1.0f,
            circleSquashY = 1.0f
        )

        // Squish horizontal inward to 40px -> 0.4
        val squishedH = MaskGestureService.applyCircleSquashHandle(
            base, maskLocalX = 40f, maskLocalY = 0f, layerWidth = 400f, layerHeight = 400f, isHorizontal = true
        )
        assertEquals(0.4f, squishedH.circleSquashX, 1e-4f)
        assertEquals(1.0f, squishedH.circleSquashY, 0f)
        assertEquals(base.widthFrac, squishedH.widthFrac, 0f)

        // Pull horizontal WAY past original radius (250px > 100px) -> HARD CLAMPS at 1.0f!
        val restoredH = MaskGestureService.applyCircleSquashHandle(
            squishedH, maskLocalX = 250f, maskLocalY = 0f, layerWidth = 400f, layerHeight = 400f, isHorizontal = true
        )
        assertEquals(1.0f, restoredH.circleSquashX, 0f)
        assertEquals(base.widthFrac, restoredH.widthFrac, 0f)

        // Squish vertical nearly flat (2px -> clamped at MIN_CIRCLE_SQUASH 0.04f)
        val flatV = MaskGestureService.applyCircleSquashHandle(
            base, maskLocalX = 0f, maskLocalY = -2f, layerWidth = 400f, layerHeight = 400f, isHorizontal = false
        )
        assertEquals(MaskGestureService.MIN_CIRCLE_SQUASH, flatV.circleSquashY, 1e-4f)
        assertEquals(1.0f, flatV.circleSquashX, 0f)

        // Pull vertical WAY past original radius (-300px) -> HARD CLAMPS at 1.0f!
        val restoredV = MaskGestureService.applyCircleSquashHandle(
            flatV, maskLocalX = 0f, maskLocalY = -300f, layerWidth = 400f, layerHeight = 400f, isHorizontal = false
        )
        assertEquals(1.0f, restoredV.circleSquashY, 0f)
    }

    @Test
    fun attachedFadeSwipe_controlsFeatherWithoutAlteringGeometry() {
        val base = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            centerX = 0.45f,
            centerY = 0.55f,
            widthFrac = 0.6f,
            heightFrac = 0.6f,
            circleSquashX = 0.7f,
            circleSquashY = 0.9f,
            rotationDeg = 18f,
            feather = 0.2f
        )
        val softer = MaskGestureService.applyAttachedFadeSwipe(base, outwardDeltaPx = 60f, fullRangePx = 120f)
        assertEquals(0.7f, softer.feather, 1e-4f)
        assertEquals(base.centerX, softer.centerX, 0f)
        assertEquals(base.widthFrac, softer.widthFrac, 0f)
        assertEquals(base.circleSquashX, softer.circleSquashX, 0f)
        assertEquals(base.rotationDeg, softer.rotationDeg, 0f)
    }
}
