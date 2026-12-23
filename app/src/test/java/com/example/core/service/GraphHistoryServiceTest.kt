package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BezierCurveData
import com.example.core.model.BounceCurveData
import com.example.core.model.CurvePreset
import com.example.core.model.GraphEditorState
import com.example.core.model.GraphKeyframePoint
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.SegmentInterpolationData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphHistoryServiceTest {

    @Test
    fun undoRedo_restoresCurveEditsAndTabsWithoutMutatingSegmentIdentity() {
        val service = GraphHistoryService()
        val segment = SegmentInterpolationData("kf1", "kf2", BezierCurveData(), CurvePreset.LINEAR)
        val origInterp = InterpolationSettings()
        val initial = GraphEditorState(
            segment = segment,
            originalInterpolation = origInterp,
            activeTab = KeyframeGraphTab.BEZIER,
            draftCurve = BezierCurveData(),
            segmentProgress = 0.4f
        )

        assertFalse(service.canUndo)
        assertFalse(service.canRedo)

        // Step 1: Drag Bezier handles
        service.pushSnapshot(initial)
        val afterDrag = initial.copy(
            draftCurve = BezierCurveData(BezierControlPoint(0.2f, 0.9f), BezierControlPoint(0.8f, 0.1f)),
            draftPreset = CurvePreset.CUSTOM
        )

        // Step 2: Switch to Bounce tab and adjust bounce handle
        service.pushSnapshot(afterDrag)
        val afterBounce = afterDrag.copy(
            activeTab = KeyframeGraphTab.BOUNCE,
            draftBounce = BounceCurveData(handleX = 0.65f, handleY = 0.72f)
        )

        // Step 3: Add a custom point on Bounce
        service.pushSnapshot(afterBounce)
        val pt = GraphKeyframePoint(id = "pt_1", x = 0.5f, y = 0.35f)
        val afterPoint = afterBounce.copy(bouncePoints = listOf(pt))

        assertTrue(service.canUndo)
        assertFalse(service.canRedo)

        // Undo 1 -> removes custom point
        val u1 = service.undo(afterPoint)!!
        assertTrue(u1.bouncePoints.isEmpty())
        assertEquals(KeyframeGraphTab.BOUNCE, u1.activeTab)
        assertEquals(0.65f, u1.draftBounce.handleX, 1e-4f)
        assertEquals(segment, u1.segment)
        assertEquals(0.4f, u1.segmentProgress!!, 1e-4f)
        assertTrue(service.canRedo)

        // Undo 2 -> back to Bezier with dragged handles
        val u2 = service.undo(u1)!!
        assertEquals(KeyframeGraphTab.BEZIER, u2.activeTab)
        assertEquals(0.2f, u2.draftCurve.controlPoint1.x, 1e-4f)

        // Undo 3 -> back to initial Linear Bezier
        val u3 = service.undo(u2)!!
        assertEquals(CurvePreset.LINEAR, u3.draftPreset)
        assertFalse(service.canUndo)
        assertNull(service.undo(u3))

        // Redo 1 -> restores dragged Bezier handles
        val r1 = service.redo(u3)!!
        assertEquals(0.2f, r1.draftCurve.controlPoint1.x, 1e-4f)
        assertTrue(service.canUndo)

        // New edit clears redo stack cleanly
        service.pushSnapshot(r1)
        assertFalse(service.canRedo)
    }

    @Test
    fun clear_emptiesBothStacks() {
        val service = GraphHistoryService()
        service.pushSnapshot(GraphEditorState())
        val u = service.undo(GraphEditorState(activeTab = KeyframeGraphTab.LINE))
        assertTrue(u != null)
        assertTrue(service.canRedo)

        service.clear()
        assertFalse(service.canUndo)
        assertFalse(service.canRedo)
    }
}
