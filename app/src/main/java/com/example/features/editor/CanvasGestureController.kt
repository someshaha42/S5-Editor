package com.example.features.editor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.model.EditorLayer
import com.example.core.model.LayerType
import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import com.example.core.service.SelectionService
import com.example.core.service.TransformStateService
import kotlin.math.hypot

/**
 * Shared layout bridge linking the aspect-ratio locked canvas preview frame to the
 * full-workspace root gesture tracker so active gestures never lose ownership when
 * fingers travel outside the canvas boundaries.
 */
@Stable
class CanvasGestureBridge {
    var canvasFrameBoundsInRoot: Rect = Rect.Zero
    var canvasFrameSize: IntSize by mutableStateOf(IntSize.Zero)
    val measuredTextSizes = mutableStateMapOf<String, IntSize>()
    var capturePreviewBitmap: (suspend () -> android.graphics.Bitmap?)? = null

    fun resolveBaseSize(layer: EditorLayer, canvasSize: SelectionService.Size2D): SelectionService.Size2D {
        return if (layer.type == LayerType.TEXT) {
            val measured = measuredTextSizes[layer.id]
            if (measured != null && measured.width > 0 && measured.height > 0) {
                SelectionService.Size2D(measured.width.toFloat(), measured.height.toFloat())
            } else {
                SelectionService.Size2D(canvasSize.width * 0.6f, canvasSize.height * 0.18f)
            }
        } else {
            canvasSize
        }
    }
}

@Composable
fun rememberCanvasGestureBridge(): CanvasGestureBridge = remember { CanvasGestureBridge() }

/**
 * Full-workspace continuous touch tracker attached at the Editor root using [PointerEventPass.Initial].
 *
 * Guarantee:
 * - Only claims ownership when the initial finger lands INSIDE [CanvasGestureBridge.canvasFrameBoundsInRoot]
 *   and canvas gestures are enabled. Touches starting outside pass straight through untouched.
 * - Once owned, tracks ALL active pointers across the entire screen — including when fingers leave the
 *   canvas, cross over other layers/controls/empty areas, or when the 2nd finger lands outside the canvas.
 * - Consumes owned events on [PointerEventPass.Initial] so no sibling or background control can steal,
 *   cancel, interrupt, or reset the active gesture.
 * - 1 finger = Position translation (X, Y) only.
 * - 2 fingers = Scale (zoom) + continuous 360°+ Z-axis rotation around the fixed center anchor point.
 * - Preserves persisted rotation angle across releases and consecutive gestures.
 */
fun Modifier.continuousCanvasGestureTracking(
    bridge: CanvasGestureBridge,
    rootCoordinatesProvider: () -> LayoutCoordinates?,
    gesturesEnabled: Boolean,
    visibleLayers: List<EditorLayer>,
    selectedLayerId: String?,
    transformStateService: TransformStateService,
    onSelectLayer: (String?) -> Unit,
    onDoubleTapTextLayer: (String) -> Unit,
    onBeginGesture: (String?, TransformSource) -> Unit,
    onUpdateGestureTransform: (String, TransformState, TransformSource) -> Unit,
    onEndGesture: () -> Unit
): Modifier = composed {
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop

    val latestBridge by rememberUpdatedState(bridge)
    val latestRootCoordsProvider by rememberUpdatedState(rootCoordinatesProvider)
    val latestGesturesEnabled by rememberUpdatedState(gesturesEnabled)
    val latestVisibleLayers by rememberUpdatedState(visibleLayers)
    val latestSelectedLayerId by rememberUpdatedState(selectedLayerId)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestOnDoubleTapTextLayer by rememberUpdatedState(onDoubleTapTextLayer)
    val latestOnBeginGesture by rememberUpdatedState(onBeginGesture)
    val latestOnUpdateTransform by rememberUpdatedState(onUpdateGestureTransform)
    val latestOnEndGesture by rememberUpdatedState(onEndGesture)

    val tapHitPaddingPx = with(density) { 8.dp.toPx() }
    val dragHitPaddingPx = with(density) { 10.dp.toPx() }
    val twoFingerHitPaddingPx = with(density) { 18.dp.toPx() }

    this.pointerInput(Unit) {
        var lastTapTimeMs = 0L
        var lastTapLayerId: String? = null

        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial
            )
            if (!latestGesturesEnabled || latestVisibleLayers.isEmpty()) return@awaitEachGesture

            val frameBounds = latestBridge.canvasFrameBoundsInRoot
            if (frameBounds.width <= 0f || frameBounds.height <= 0f) return@awaitEachGesture

            val rootCoords = latestRootCoordsProvider()
            val downInRoot = if (rootCoords != null && rootCoords.isAttached) {
                rootCoords.localToRoot(down.position)
            } else {
                down.position
            }
            if (!frameBounds.contains(downInRoot)) {
                // Started outside the canvas frame: do NOT claim ownership; let siblings handle normally.
                return@awaitEachGesture
            }

            // Ownership claimed! Consume initial down immediately on Initial pass.
            down.consume()

            fun toCanvasOffset(localPos: Offset): Offset {
                val activeRootCoords = latestRootCoordsProvider()
                val activeBounds = latestBridge.canvasFrameBoundsInRoot
                val inRoot = if (activeRootCoords != null && activeRootCoords.isAttached) {
                    activeRootCoords.localToRoot(localPos)
                } else {
                    localPos
                }
                // Deliberately UNCLAMPED so pointers moving outside the canvas continue smoothly.
                return Offset(inRoot.x - activeBounds.left, inRoot.y - activeBounds.top)
            }

            var activeSingleBaseline: SelectionService.SingleFingerBaseline? = null
            var activeTwoBaseline: SelectionService.TwoFingerBaseline? = null
            var activePointerPair: Pair<PointerId, PointerId>? = null
            var activeTargetId: String? = null
            var gestureSessionOpen = false
            var singlePointerId: PointerId? = down.id
            var singleDownCanvasPos: Offset? = toCanvasOffset(down.position)
            var singleSlopExceeded = false
            var enteredMultiTouch = false

            // Keep initial canvas dimensions for the lifetime of this gesture.
            val initialCanvasSize = SelectionService.Size2D(frameBounds.width, frameBounds.height)

            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    val count = pressed.size

                    // Consume every event across the entire workspace while we own this gesture.
                    event.changes.forEach { it.consume() }

                    val curBounds = latestBridge.canvasFrameBoundsInRoot
                    val cSize = if (curBounds.width > 0f && curBounds.height > 0f) {
                        SelectionService.Size2D(curBounds.width, curBounds.height)
                    } else {
                        initialCanvasSize
                    }

                    if (count == 0) {
                        // Clean single tap -> exact inverse-transform hit test to toggle select/deselect
                        // Double-tap specifically on a TEXT layer opens the Text editor immediately.
                        if (!enteredMultiTouch && !singleSlopExceeded && singleDownCanvasPos != null && cSize.isValid) {
                            val tapPoint = SelectionService.Point2D(singleDownCanvasPos!!.x, singleDownCanvasPos!!.y)
                            val targets = latestVisibleLayers.map { l ->
                                SelectionService.LayerHitTarget(
                                    id = l.id,
                                    trackIndex = l.trackIndex,
                                    baseSize = latestBridge.resolveBaseSize(l, cSize),
                                    transform = transformStateService.get(l.id, l.baseTransform),
                                    isLocked = l.isLocked
                                )
                            }
                            val hitId = SelectionService.findTopHitLayerId(
                                canvasPoint = tapPoint,
                                canvasSize = cSize,
                                targets = targets,
                                extraHitPaddingPx = tapHitPaddingPx
                            )
                            val hitLayer = latestVisibleLayers.firstOrNull { it.id == hitId }
                            val nowMs = System.currentTimeMillis()
                            val isDoubleTapText = hitLayer != null &&
                                hitLayer.type == LayerType.TEXT &&
                                hitId == lastTapLayerId &&
                                (nowMs - lastTapTimeMs) <= 350L

                            if (isDoubleTapText && hitId != null) {
                                lastTapTimeMs = 0L
                                lastTapLayerId = null
                                latestOnDoubleTapTextLayer(hitId)
                            } else {
                                lastTapTimeMs = nowMs
                                lastTapLayerId = hitId
                                val nextSelection = SelectionService.toggleSelection(
                                    currentSelectedId = latestSelectedLayerId,
                                    tappedLayerId = hitId
                                )
                                latestOnSelectLayer(nextSelection)
                            }
                        }
                        break
                    }

                    if (!cSize.isValid) continue

                    when {
                        count == 1 -> {
                            activeTwoBaseline = null
                            activePointerPair = null

                            val p = pressed[0]
                            val pCanvas = toCanvasOffset(p.position)

                            if (enteredMultiTouch) {
                                // Strict separation: once a 2-finger zoom/rotate gesture started,
                                // lifting one finger slightly early MUST NOT translate position X/Y.
                                activeSingleBaseline = null
                            } else if (gestureSessionOpen && activeTargetId != null) {
                                val targetLayer = latestVisibleLayers.firstOrNull {
                                    it.id == activeTargetId && !it.isLocked
                                }
                                if (targetLayer != null) {
                                    val sBase = activeSingleBaseline
                                    if (sBase == null || sBase.pointerId != p.id.value) {
                                        val snapshotTransform = SelectionService.sanitizeTransform(
                                            transformStateService.get(targetLayer.id, targetLayer.baseTransform)
                                        )
                                        activeSingleBaseline = SelectionService.SingleFingerBaseline(
                                            objectId = targetLayer.id,
                                            pointerId = p.id.value,
                                            baselineTransform = snapshotTransform,
                                            startFingerX = pCanvas.x,
                                            startFingerY = pCanvas.y
                                        )
                                    } else {
                                        val nextTransform = SelectionService.computeSingleFingerTransform(
                                            baseline = sBase,
                                            currentFingerX = pCanvas.x,
                                            currentFingerY = pCanvas.y,
                                            canvasSize = cSize,
                                            baseSize = latestBridge.resolveBaseSize(targetLayer, cSize)
                                        )
                                        latestOnUpdateTransform(
                                            targetLayer.id,
                                            nextTransform,
                                            TransformSource.ONE_FINGER_DRAG
                                        )
                                    }
                                }
                            } else {
                                if (singlePointerId == null) {
                                    singlePointerId = p.id
                                    singleDownCanvasPos = pCanvas
                                    singleSlopExceeded = false
                                } else if (p.id == singlePointerId) {
                                    val downPos = singleDownCanvasPos
                                    if (downPos != null) {
                                        val movedDist = hypot(pCanvas.x - downPos.x, pCanvas.y - downPos.y)
                                        if (movedDist > touchSlop) {
                                            singleSlopExceeded = true
                                            val layers = latestVisibleLayers
                                            val hitTargets = layers.filterNot { it.isLocked }.map { l ->
                                                SelectionService.LayerHitTarget(
                                                    id = l.id,
                                                    trackIndex = l.trackIndex,
                                                    baseSize = latestBridge.resolveBaseSize(l, cSize),
                                                    transform = transformStateService.get(l.id, l.baseTransform),
                                                    isLocked = false
                                                )
                                            }
                                            val hitId = SelectionService.findTopHitLayerId(
                                                canvasPoint = SelectionService.Point2D(downPos.x, downPos.y),
                                                canvasSize = cSize,
                                                targets = hitTargets,
                                                extraHitPaddingPx = dragHitPaddingPx
                                            )
                                            val targetLayer = layers.firstOrNull { it.id == hitId && !it.isLocked }
                                                ?: layers.firstOrNull { it.id == latestSelectedLayerId && !it.isLocked }

                                            if (targetLayer != null) {
                                                if (latestSelectedLayerId != targetLayer.id) {
                                                    latestOnSelectLayer(targetLayer.id)
                                                }
                                                val snapshotTransform = SelectionService.sanitizeTransform(
                                                    transformStateService.get(targetLayer.id, targetLayer.baseTransform)
                                                )
                                                activeTargetId = targetLayer.id
                                                gestureSessionOpen = true
                                                latestOnBeginGesture(
                                                    targetLayer.id,
                                                    TransformSource.ONE_FINGER_DRAG
                                                )
                                                val baseline = SelectionService.SingleFingerBaseline(
                                                    objectId = targetLayer.id,
                                                    pointerId = p.id.value,
                                                    baselineTransform = snapshotTransform,
                                                    startFingerX = downPos.x,
                                                    startFingerY = downPos.y
                                                )
                                                activeSingleBaseline = baseline
                                                val nextTransform = SelectionService.computeSingleFingerTransform(
                                                    baseline = baseline,
                                                    currentFingerX = pCanvas.x,
                                                    currentFingerY = pCanvas.y,
                                                    canvasSize = cSize,
                                                    baseSize = latestBridge.resolveBaseSize(targetLayer, cSize)
                                                )
                                                latestOnUpdateTransform(
                                                    targetLayer.id,
                                                    nextTransform,
                                                    TransformSource.ONE_FINGER_DRAG
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    singleSlopExceeded = true
                                }
                            }
                        }

                        count == 2 -> {
                            enteredMultiTouch = true
                            singleSlopExceeded = true
                            activeSingleBaseline = null

                            val p0 = pressed[0]
                            val p1 = pressed[1]
                            val p0Canvas = toCanvasOffset(p0.position)
                            val p1Canvas = toCanvasOffset(p1.position)
                            val pair = p0.id to p1.id

                            val samePair = activePointerPair == pair ||
                                (activePointerPair?.first == pair.second && activePointerPair?.second == pair.first)

                            val currentBaseline = activeTwoBaseline
                            if (currentBaseline == null || !samePair) {
                                // Preserve active target ownership (even if fingers moved outside the canvas).
                                val layers = latestVisibleLayers
                                val metrics = SelectionService.computeTwoFingerMetrics(
                                    p0Canvas.x, p0Canvas.y,
                                    p1Canvas.x, p1Canvas.y
                                )
                                val targetLayer = layers.firstOrNull {
                                    it.id == activeTargetId && !it.isLocked
                                } ?: layers.firstOrNull {
                                    it.id == latestSelectedLayerId && !it.isLocked
                                } ?: run {
                                    val hitTargets = layers.filterNot { it.isLocked }.map { l ->
                                        SelectionService.LayerHitTarget(
                                            id = l.id,
                                            trackIndex = l.trackIndex,
                                            baseSize = latestBridge.resolveBaseSize(l, cSize),
                                            transform = transformStateService.get(l.id, l.baseTransform),
                                            isLocked = false
                                        )
                                    }
                                    val hitAtP0 = SelectionService.findTopHitLayerId(
                                        canvasPoint = SelectionService.Point2D(p0Canvas.x, p0Canvas.y),
                                        canvasSize = cSize,
                                        targets = hitTargets,
                                        extraHitPaddingPx = twoFingerHitPaddingPx
                                    )
                                    val hitAtCentroid = SelectionService.findTopHitLayerId(
                                        canvasPoint = SelectionService.Point2D(metrics.centroidX, metrics.centroidY),
                                        canvasSize = cSize,
                                        targets = hitTargets,
                                        extraHitPaddingPx = twoFingerHitPaddingPx
                                    )
                                    val hitId = hitAtP0 ?: hitAtCentroid
                                    layers.firstOrNull { it.id == hitId }
                                        ?: layers.lastOrNull { !it.isLocked }
                                }

                                if (targetLayer != null) {
                                    if (latestSelectedLayerId != targetLayer.id) {
                                        latestOnSelectLayer(targetLayer.id)
                                    }
                                    // Always snapshot live transform so persisted rotation angle is never reset!
                                    val snapshotTransform = SelectionService.sanitizeTransform(
                                        transformStateService.get(targetLayer.id, targetLayer.baseTransform)
                                    )
                                    if (!gestureSessionOpen) {
                                        latestOnBeginGesture(
                                            targetLayer.id,
                                            TransformSource.TWO_FINGER_PINCH_ROTATE
                                        )
                                        gestureSessionOpen = true
                                    }
                                    activeTargetId = targetLayer.id
                                    activePointerPair = pair
                                    activeTwoBaseline = SelectionService.TwoFingerBaseline(
                                        objectId = targetLayer.id,
                                        pointerId1 = p0.id.value,
                                        pointerId2 = p1.id.value,
                                        baselineTransform = snapshotTransform,
                                        metrics = metrics,
                                        baselineP1X = p0Canvas.x,
                                        baselineP1Y = p0Canvas.y,
                                        baselineP2X = p1Canvas.x,
                                        baselineP2Y = p1Canvas.y,
                                        prevAngleDeg = metrics.angleDeg,
                                        accumulatedRotationDeltaDeg = 0f
                                    )
                                } else {
                                    activePointerPair = null
                                    activeTwoBaseline = null
                                }
                            } else {
                                // Match pointers strictly by ID so swapped list order never flips angle.
                                val orderedFirst = pressed.firstOrNull { it.id.value == currentBaseline.pointerId1 } ?: p0
                                val orderedSecond = pressed.firstOrNull { it.id.value == currentBaseline.pointerId2 } ?: p1
                                val f1 = toCanvasOffset(orderedFirst.position)
                                val f2 = toCanvasOffset(orderedSecond.position)
                                val targetLayer = latestVisibleLayers.firstOrNull { it.id == currentBaseline.objectId }
                                if (targetLayer != null && !targetLayer.isLocked) {
                                    val baseSize = latestBridge.resolveBaseSize(targetLayer, cSize)
                                    val nextTransform = SelectionService.computeTwoFingerAnchoredTransform(
                                        baseline = currentBaseline,
                                        currP1X = f1.x,
                                        currP1Y = f1.y,
                                        currP2X = f2.x,
                                        currP2Y = f2.y,
                                        canvasSize = cSize,
                                        baseSize = baseSize
                                    )
                                    // Advance continuous unwrapped angle tracker for unlimited 360°+ rotation.
                                    activeTwoBaseline = SelectionService.advanceTwoFingerBaseline(
                                        baseline = currentBaseline,
                                        currP1X = f1.x,
                                        currP1Y = f1.y,
                                        currP2X = f2.x,
                                        currP2Y = f2.y
                                    )
                                    latestOnUpdateTransform(
                                        targetLayer.id,
                                        nextTransform,
                                        TransformSource.TWO_FINGER_PINCH_ROTATE
                                    )
                                }
                            }
                        }

                        else -> {
                            // 3+ fingers: keep live transform untouched (persisting rotation/scale/position)
                            // and clear baselines so returning to 2 fingers cleanly re-anchors.
                            activeSingleBaseline = null
                            activeTwoBaseline = null
                            activePointerPair = null
                        }
                    }
                }
            } finally {
                if (gestureSessionOpen) {
                    latestOnEndGesture()
                }
            }
        }
    }
}
