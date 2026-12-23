package com.example.core.service

import com.example.core.model.ClipSpeedPreset
import com.example.core.model.SpeedCurveCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedCurveHistoryServiceTest {

    @Test
    fun undoRedo_isIsolatedPerCategoryAndTracksPresetAndCurveEdits() {
        val history = SpeedCurveHistoryService()

        // 1) Initial Speed mode state: Normal 1.0x
        val speedInit = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.NONE)
        val (speedEdited1, ptId) = ClipSpeedCurveService.addOrUpdatePoint(speedInit, 0.5f, 3.0f)
        history.pushSnapshot(
            category = SpeedCurveCategory.SPEED,
            preset = ClipSpeedPreset.NONE,
            curve = speedInit,
            savedCurves = emptyMap()
        )
        val speedEdited2 = ClipSpeedCurveService.movePoint(speedEdited1, ptId, 0.5f, 5.0f)
        history.pushSnapshot(
            category = SpeedCurveCategory.SPEED,
            preset = ClipSpeedPreset.NONE,
            curve = speedEdited1,
            savedCurves = mapOf(ClipSpeedPreset.NONE to speedEdited1)
        )

        assertTrue(history.canUndo(SpeedCurveCategory.SPEED))
        assertFalse(history.canRedo(SpeedCurveCategory.SPEED))
        // Time Remap category must remain completely untouched
        assertFalse(history.canUndo(SpeedCurveCategory.TIME_REMAP))
        assertFalse(history.canRedo(SpeedCurveCategory.TIME_REMAP))

        // 2) Edit Time Remap independently
        val remapInit = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.DIRECT)
        val remapRev = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.REVERSE)
        history.pushSnapshot(
            category = SpeedCurveCategory.TIME_REMAP,
            preset = ClipSpeedPreset.DIRECT,
            curve = remapInit,
            savedCurves = emptyMap()
        )
        assertTrue(history.canUndo(SpeedCurveCategory.TIME_REMAP))

        // Undo Time Remap -> restores DIRECT without affecting SPEED undo stack
        val restoredRemap = history.undo(
            category = SpeedCurveCategory.TIME_REMAP,
            currentPreset = ClipSpeedPreset.REVERSE,
            currentCurve = remapRev,
            currentSavedCurves = mapOf(ClipSpeedPreset.REVERSE to remapRev)
        )
        assertNotNull(restoredRemap)
        assertEquals(ClipSpeedPreset.DIRECT, restoredRemap!!.preset)
        assertFalse(history.canUndo(SpeedCurveCategory.TIME_REMAP))
        assertTrue(history.canRedo(SpeedCurveCategory.TIME_REMAP))
        assertTrue(history.canUndo(SpeedCurveCategory.SPEED))

        // Redo Time Remap -> restores REVERSE
        val redoneRemap = history.redo(
            category = SpeedCurveCategory.TIME_REMAP,
            currentPreset = restoredRemap.preset,
            currentCurve = restoredRemap.curve,
            currentSavedCurves = restoredRemap.savedCategoryCurves
        )
        assertNotNull(redoneRemap)
        assertEquals(ClipSpeedPreset.REVERSE, redoneRemap!!.preset)

        // Undo Speed twice -> steps back cleanly through speedEdited1 then speedInit
        val undoSpeed1 = history.undo(
            category = SpeedCurveCategory.SPEED,
            currentPreset = ClipSpeedPreset.NONE,
            currentCurve = speedEdited2,
            currentSavedCurves = mapOf(ClipSpeedPreset.NONE to speedEdited2)
        )
        assertNotNull(undoSpeed1)
        assertEquals(3.0f, undoSpeed1!!.curve.points.first { it.id == ptId }.speed, 1e-4f)

        val undoSpeed0 = history.undo(
            category = SpeedCurveCategory.SPEED,
            currentPreset = undoSpeed1.preset,
            currentCurve = undoSpeed1.curve,
            currentSavedCurves = undoSpeed1.savedCategoryCurves
        )
        assertNotNull(undoSpeed0)
        assertEquals(2, undoSpeed0!!.curve.points.size)
        assertNull(
            history.undo(
                category = SpeedCurveCategory.SPEED,
                currentPreset = undoSpeed0.preset,
                currentCurve = undoSpeed0.curve,
                currentSavedCurves = undoSpeed0.savedCategoryCurves
            )
        )

        // Clear wipes both categories on panel close
        history.clear()
        assertFalse(history.canUndo(SpeedCurveCategory.SPEED))
        assertFalse(history.canRedo(SpeedCurveCategory.TIME_REMAP))
    }

    @Test
    fun undoRedo_restoresParametricTimeRemapControllers() {
        val history = SpeedCurveHistoryService()
        val initial = ClipSpeedCurveService.buildTimeRemapCurve(
            preset = ClipSpeedPreset.PING_PONG,
            smoothness = 0.70f,
            repeats = 3
        )
        val edited = ClipSpeedCurveService.buildTimeRemapCurve(
            preset = ClipSpeedPreset.PING_PONG,
            smoothness = 0.30f,
            repeats = 5
        )
        history.pushSnapshot(
            category = SpeedCurveCategory.TIME_REMAP,
            preset = ClipSpeedPreset.PING_PONG,
            curve = initial,
            savedCurves = emptyMap()
        )
        val undone = history.undo(
            category = SpeedCurveCategory.TIME_REMAP,
            currentPreset = ClipSpeedPreset.PING_PONG,
            currentCurve = edited,
            currentSavedCurves = mapOf(ClipSpeedPreset.PING_PONG to edited)
        )
        assertNotNull(undone)
        assertEquals(3, undone!!.curve.repeats)
        assertEquals(0.70f, undone.curve.smoothness, 1e-4f)

        val redone = history.redo(
            category = SpeedCurveCategory.TIME_REMAP,
            currentPreset = undone.preset,
            currentCurve = undone.curve,
            currentSavedCurves = undone.savedCategoryCurves
        )
        assertNotNull(redone)
        assertEquals(5, redone!!.curve.repeats)
        assertEquals(0.30f, redone.curve.smoothness, 1e-4f)
    }
}
