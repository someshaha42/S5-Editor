package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BezierCurveData
import com.example.core.model.BounceCurveData
import com.example.core.model.CurvePreset
import com.example.core.model.GraphEditorState
import com.example.core.model.GraphKeyframePoint
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LineCurveData
import com.example.core.model.StepCurveData

/**
 * Isolated Undo/Redo history stack (max 60 steps) strictly scoped to the Keyframe Graph
 * editor session. Never touches project/layer/animation history so direct Undo/Redo
 * buttons cleanly edit only the active Keyframe Graph while the Graph panel is open.
 */
class GraphHistoryService(private val maxSteps: Int = 60) {

    data class GraphSnapshot(
        val activeTab: KeyframeGraphTab,
        val draftCurve: BezierCurveData,
        val draftPreset: CurvePreset,
        val draftLine: LineCurveData,
        val draftBounce: BounceCurveData,
        val draftStep: StepCurveData,
        val draftPresetStyleHandles: Map<KeyframeGraphTab, BezierControlPoint>,
        val linePoints: List<GraphKeyframePoint>,
        val bezierPoints: List<GraphKeyframePoint>,
        val bouncePoints: List<GraphKeyframePoint>,
        val stepPoints: List<GraphKeyframePoint>,
        val linePlayheadX: Float,
        val bezierPlayheadX: Float,
        val bouncePlayheadX: Float,
        val stepPlayheadX: Float,
        val selectedPointIdByTab: Map<KeyframeGraphTab, String>
    ) {
        fun restoreOnto(current: GraphEditorState): GraphEditorState = current.copy(
            activeTab = activeTab,
            draftCurve = draftCurve,
            draftPreset = draftPreset,
            draftLine = draftLine,
            draftBounce = draftBounce,
            draftStep = draftStep,
            draftPresetStyleHandles = draftPresetStyleHandles,
            linePoints = linePoints,
            bezierPoints = bezierPoints,
            bouncePoints = bouncePoints,
            stepPoints = stepPoints,
            linePlayheadX = linePlayheadX,
            bezierPlayheadX = bezierPlayheadX,
            bouncePlayheadX = bouncePlayheadX,
            stepPlayheadX = stepPlayheadX,
            selectedPointIdByTab = selectedPointIdByTab,
            showPresetMenu = false
        )

        companion object {
            fun from(state: GraphEditorState): GraphSnapshot = GraphSnapshot(
                activeTab = state.activeTab,
                draftCurve = state.draftCurve,
                draftPreset = state.draftPreset,
                draftLine = state.draftLine,
                draftBounce = state.draftBounce,
                draftStep = state.draftStep,
                draftPresetStyleHandles = state.draftPresetStyleHandles,
                linePoints = state.linePoints,
                bezierPoints = state.bezierPoints,
                bouncePoints = state.bouncePoints,
                stepPoints = state.stepPoints,
                linePlayheadX = state.linePlayheadX,
                bezierPlayheadX = state.bezierPlayheadX,
                bouncePlayheadX = state.bouncePlayheadX,
                stepPlayheadX = state.stepPlayheadX,
                selectedPointIdByTab = state.selectedPointIdByTab
            )
        }
    }

    private val undoStack = ArrayDeque<GraphSnapshot>()
    private val redoStack = ArrayDeque<GraphSnapshot>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun pushSnapshot(state: GraphEditorState) {
        val snap = GraphSnapshot.from(state)
        undoStack.addLast(snap)
        while (undoStack.size > maxSteps) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(current: GraphEditorState): GraphEditorState? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(GraphSnapshot.from(current))
        return undoStack.removeLast().restoreOnto(current)
    }

    fun redo(current: GraphEditorState): GraphEditorState? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(GraphSnapshot.from(current))
        return redoStack.removeLast().restoreOnto(current)
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
