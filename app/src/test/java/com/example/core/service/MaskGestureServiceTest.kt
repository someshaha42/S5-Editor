package com.example.core.service

import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskGestureServiceTest {

    @Test
    fun supportsTwoFingerZoom_enabledForCircleRectangleAndMirror_disabledForSplit() {
        assertTrue(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.CIRCLE))
        assertTrue(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.ROUND_SQUARE))
        assertTrue(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.MIRROR))
        assertFalse(MaskGestureService.supportsTwoFingerZoom(LayerMaskShape.SPLIT))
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
    fun split_twoFingerRotatesOnly_zoomStrictlyDisabled_positionLocked() {
        val base = LayerMaskData(
            shape = LayerMaskShape.SPLIT,
            centerX = 0.42f,
            centerY = 0.58f,
            widthFrac = 0.7f,
            heightFrac = 0.35f,
            rotationDeg = 15f
        )
        val session = MaskGestureService.beginTwoFingerSession(
            base, 1L, 2L, 100f, 200f, 200f, 200f, 400f, 400f
        )
        val (_, out) = MaskGestureService.applyTwoFingerSession(
            session, 200f, 50f, 200f, 300f, 400f, 400f // +90 deg, 2.5x pinch
        )
        assertEquals(105f, out.rotationDeg, 1e-3f)
        assertEquals(base.widthFrac, out.widthFrac, 0f)
        assertEquals(base.heightFrac, out.heightFrac, 0f)
        assertEquals(base.centerX, out.centerX, 0f)
        assertEquals(base.centerY, out.centerY, 0f)
    }

    @Test
    fun mirror_twoFingerZoomsGapWideToZeroClosedAndReopensCleanly() {
        val base = LayerMaskData(
            shape = LayerMaskShape.MIRROR,
            centerX = 0.5f,
            centerY = 0.5f,
            widthFrac = 1.0f,
            heightFrac = 0.40f,
            rotationDeg = 0f
        )
        // Spread 2x -> gap doubles to 0.80f
        val sOpen = MaskGestureService.beginTwoFingerSession(
            base, 1L, 2L, 100f, 200f, 200f, 200f, 400f, 400f
        )
        val (_, wider) = MaskGestureService.applyTwoFingerSession(
            sOpen, 50f, 200f, 250f, 200f, 400f, 400f
        )
        assertEquals(0.80f, wider.heightFrac, 1e-4f)
        assertEquals(base.widthFrac, wider.widthFrac, 0f)

        // Pinch down to <= 0.22x -> gap closes all the way to 0.0f
        val (_, closed) = MaskGestureService.applyTwoFingerSession(
            sOpen, 140f, 200f, 160f, 200f, 400f, 400f // dist=20 (0.2x)
        )
        assertEquals(0.0f, closed.heightFrac, 1e-4f)

        // Start a brand-new 2F pinch from 0.0f and spread outward -> re-opens smoothly!
        val sReopen = MaskGestureService.beginTwoFingerSession(
            closed, 1L, 2L, 100f, 200f, 200f, 200f, 400f, 400f
        )
        val (_, reopened) = MaskGestureService.applyTwoFingerSession(
            sReopen, 50f, 200f, 250f, 200f, 400f, 400f // 2x spread
        )
        assertTrue("Expected gap to reopen from 0, got ${reopened.heightFrac}", reopened.heightFrac > 0.3f)
    }

    @Test
    fun circleSquashHandles_stayShutPastCenter_neverBounceOpenOrExceedOriginalSize() {
        val base = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            widthFrac = 0.5f, // baseRadius = 100px on 400x400 canvas
            heightFrac = 0.5f,
            circleSquashX = 1.0f,
            circleSquashY = 1.0f
        )

        // Drag Right handle (`>`) all the way PAST center to -90px (opposite side!)
        val pastCenterH = MaskGestureService.applyCircleSquashHandle(
            base, maskLocalX = -90f, maskLocalY = 0f, layerWidth = 400f, layerHeight = 400f, isHorizontal = true
        )
        assertEquals(MaskGestureService.MIN_CIRCLE_SQUASH, pastCenterH.circleSquashX, 1e-5f)
        assertEquals(1.0f, pastCenterH.circleSquashY, 0f)
        assertEquals(base.widthFrac, pastCenterH.widthFrac, 0f)

        // Drag Top handle (`^`) all the way PAST center to +120px (opposite side!)
        val pastCenterV = MaskGestureService.applyCircleSquashHandle(
            base, maskLocalX = 0f, maskLocalY = 120f, layerWidth = 400f, layerHeight = 400f, isHorizontal = false
        )
        assertEquals(MaskGestureService.MIN_CIRCLE_SQUASH, pastCenterV.circleSquashY, 1e-5f)
        assertEquals(1.0f, pastCenterV.circleSquashX, 0f)

        // Pull back outward WAY past original radius -> HARD CLAMPS at 1.0f!
        val restoredH = MaskGestureService.applyCircleSquashHandle(
            pastCenterH, maskLocalX = 260f, maskLocalY = 0f, layerWidth = 400f, layerHeight = 400f, isHorizontal = true
        )
        assertEquals(1.0f, restoredH.circleSquashX, 0f)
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
        val softer = MaskGestureService.applyAttachedFadeSwipe(base, outwardDeltaPx = 70f, fullRangePx = 140f)
        assertEquals(0.7f, softer.feather, 1e-4f)
        assertEquals(base.centerX, softer.centerX, 0f)
        assertEquals(base.widthFrac, softer.widthFrac, 0f)
        assertEquals(base.circleSquashX, softer.circleSquashX, 0f)
        assertEquals(base.rotationDeg, softer.rotationDeg, 0f)
    }
}
