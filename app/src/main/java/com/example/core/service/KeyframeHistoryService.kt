package com.example.core.service

import com.example.core.model.EditorProject

/**
 * Unified Undo/Redo history stack (max 50 steps) for projects, layers, and keyframes.
 * History operations never trigger unintended automatic keyframe creation.
 */
class KeyframeHistoryService(private val maxSteps: Int = 50) {
    private val undoStack = ArrayDeque<EditorProject>()
    private val redoStack = ArrayDeque<EditorProject>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun pushSnapshot(project: EditorProject) {
        undoStack.addLast(project)
        while (undoStack.size > maxSteps) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    fun undo(current: EditorProject): EditorProject? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(current)
        return undoStack.removeLast()
    }

    fun redo(current: EditorProject): EditorProject? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(current)
        return redoStack.removeLast()
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
