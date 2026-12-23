package com.example.core.service

import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPreset
import com.example.core.model.SpeedCurveCategory

/**
 * Isolated per-category Undo/Redo history stack (max 60 steps) strictly scoped to the
 * Speed Tool -> Curve editor session (`Speed` vs `Time`). Never touches project/layer/animation
 * history so the canvas-bottom Undo/Redo buttons control only the active Speed/Time curve while
 * the Speed panel is open.
 */
class SpeedCurveHistoryService(private val maxSteps: Int = 60) {

    data class Snapshot(
        val preset: ClipSpeedPreset,
        val curve: ClipSpeedCurveData,
        val savedCategoryCurves: Map<ClipSpeedPreset, ClipSpeedCurveData>
    )

    private val undoStacks = mapOf(
        SpeedCurveCategory.SPEED to ArrayDeque<Snapshot>(),
        SpeedCurveCategory.TIME_REMAP to ArrayDeque<Snapshot>()
    )
    private val redoStacks = mapOf(
        SpeedCurveCategory.SPEED to ArrayDeque<Snapshot>(),
        SpeedCurveCategory.TIME_REMAP to ArrayDeque<Snapshot>()
    )

    fun canUndo(category: SpeedCurveCategory): Boolean =
        undoStacks[category]?.isNotEmpty() == true

    fun canRedo(category: SpeedCurveCategory): Boolean =
        redoStacks[category]?.isNotEmpty() == true

    fun pushSnapshot(
        category: SpeedCurveCategory,
        preset: ClipSpeedPreset,
        curve: ClipSpeedCurveData,
        savedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData>
    ) {
        val stack = undoStacks.getValue(category)
        val snap = Snapshot(
            preset = ClipSpeedCurveService.sanitizePresetForCategory(preset, category),
            curve = ClipSpeedCurveService.normalize(curve),
            savedCategoryCurves = filterForCategory(category, savedCurves)
        )
        if (stack.lastOrNull() == snap) return
        stack.addLast(snap)
        while (stack.size > maxSteps) {
            stack.removeFirst()
        }
        redoStacks.getValue(category).clear()
    }

    fun undo(
        category: SpeedCurveCategory,
        currentPreset: ClipSpeedPreset,
        currentCurve: ClipSpeedCurveData,
        currentSavedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData>
    ): Snapshot? {
        val undoStack = undoStacks.getValue(category)
        if (undoStack.isEmpty()) return null
        val currentSnap = Snapshot(
            preset = ClipSpeedCurveService.sanitizePresetForCategory(currentPreset, category),
            curve = ClipSpeedCurveService.normalize(currentCurve),
            savedCategoryCurves = filterForCategory(category, currentSavedCurves)
        )
        redoStacks.getValue(category).addLast(currentSnap)
        return undoStack.removeLast()
    }

    fun redo(
        category: SpeedCurveCategory,
        currentPreset: ClipSpeedPreset,
        currentCurve: ClipSpeedCurveData,
        currentSavedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData>
    ): Snapshot? {
        val redoStack = redoStacks.getValue(category)
        if (redoStack.isEmpty()) return null
        val currentSnap = Snapshot(
            preset = ClipSpeedCurveService.sanitizePresetForCategory(currentPreset, category),
            curve = ClipSpeedCurveService.normalize(currentCurve),
            savedCategoryCurves = filterForCategory(category, currentSavedCurves)
        )
        undoStacks.getValue(category).addLast(currentSnap)
        return redoStack.removeLast()
    }

    fun clear() {
        undoStacks.values.forEach { it.clear() }
        redoStacks.values.forEach { it.clear() }
    }

    private fun filterForCategory(
        category: SpeedCurveCategory,
        savedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData>
    ): Map<ClipSpeedPreset, ClipSpeedCurveData> {
        val allowed = ClipSpeedCurveService.presetsForCategory(category).toSet()
        return savedCurves
            .filterKeys { it in allowed }
            .mapValues { (_, c) -> ClipSpeedCurveService.normalize(c) }
    }
}
