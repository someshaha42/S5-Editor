package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import com.example.core.service.SelectionService
import com.example.core.service.TransformStateService
import com.example.ui.theme.BebasNeueFont
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.PermanentMarkerFont
import com.example.ui.theme.S5Red
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Responsive aspect-ratio Canvas preview backed by [SelectionService].
 *
 * Separation of layers prevents jitter, jumps, duplicate renders, and touch conflicts:
 * 1. Object Rendering Layer: One single hardware-accelerated instance per visible layer.
 *    Never holds pointerInput, never shrinks on selection, never duplicates selection UI.
 * 2. Fixed Gesture Input Layer: Lives in un-transformed Canvas coordinates.
 *    - Single-finger tap: Exact inverse-transform hit test to toggle select / deselect.
 *    - Two-finger gesture: Immutable baseline-relative Move + Pinch Zoom + Twist Rotation
 *      with explicit Pointer ID tracking and smooth AABB Canvas boundary clamping.
 * 3. Separate Selection Overlay Layer: Draws the clean outline + existing corner controls
 *    in Canvas space from the exact same final TransformState.
 */
@Composable
fun CanvasPreviewSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    isFullscreen: Boolean,
    activeOptionPanel: OptionPanelType?,
    draftFilter: FilterSettings,
    transformStateService: TransformStateService,
    onSelectLayer: (String?) -> Unit,
    onBeginGesture: (String?, TransformSource) -> Unit,
    onUpdateGestureTransform: (String, TransformState, TransformSource) -> Unit,
    onEndGesture: () -> Unit,
    onDeleteLayer: () -> Unit,
    onEditLayer: (EditorLayer) -> Unit,
    onFlipLayer: (String) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenMedia: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val liveTransformsState = transformStateService.liveTransforms.collectAsStateWithLifecycle()

    val visibleLayers = remember(project.layers, currentTimeUs) {
        project.layers
            .filter { !it.isHidden && it.type != LayerType.AUDIO && currentTimeUs in it.startTimeUs..it.endTimeUs }
            .sortedBy { it.trackIndex }
    }

    var canvasIntSize by remember { mutableStateOf(IntSize.Zero) }
    val measuredTextSizes = remember { mutableStateMapOf<String, IntSize>() }

    // Keep latest references inside the long-lived Canvas gesture coroutine
    val latestVisibleLayers by rememberUpdatedState(visibleLayers)
    val latestSelectedLayerId by rememberUpdatedState(selectedLayerId)
    val latestCanvasSize by rememberUpdatedState(canvasIntSize)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestOnBeginGesture by rememberUpdatedState(onBeginGesture)
    val latestOnUpdateTransform by rememberUpdatedState(onUpdateGestureTransform)
    val latestOnEndGesture by rememberUpdatedState(onEndGesture)

    val resolveBaseSize: (EditorLayer, SelectionService.Size2D) -> SelectionService.Size2D = { layer, canvasSize ->
        if (layer.type == LayerType.TEXT) {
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

    Box(
        modifier = modifier
            .background(palette.canvasBackdrop)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { latestOnSelectLayer(null) })
            },
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val targetRatio = project.aspectRatio.ratio.coerceIn(0.3f, 3.0f)
            val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
            val canvasModifier = if (containerRatio > targetRatio) {
                Modifier.fillMaxHeight().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxSize().aspectRatio(targetRatio, matchHeightConstraintsFirst = false)
            }

            // Aspect-ratio locked preview frame (fixed, un-transformed Canvas coordinate root)
            Box(
                modifier = canvasModifier
                    .shadow(10.dp, RoundedCornerShape(4.dp))
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF0A0A0C))
                    .onSizeChanged { canvasIntSize = it }
                    .testTag("canvas_preview_frame"),
                contentAlignment = Alignment.Center
            ) {
                val canvasSize = SelectionService.Size2D(
                    canvasIntSize.width.toFloat(),
                    canvasIntSize.height.toFloat()
                )

                if (visibleLayers.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable(onClick = onOpenMedia)
                            .padding(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Add media",
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Tap Media to add clip",
                            color = Color.White.copy(alpha = 0.55f),
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                } else {
                    // 1. SINGLE-INSTANCE OBJECT RENDERING LAYER
                    // Stable keys prevent Compose slot reuse/ghosting during gestures or selection changes.
                    visibleLayers.forEach { layer ->
                        key(layer.id) {
                            val isSelected = layer.id == selectedLayerId
                            val effectiveFilter = if (isSelected && activeOptionPanel == OptionPanelType.FILTER) {
                                draftFilter
                            } else {
                                layer.filter
                            }

                            LayerObjectNode(
                                layer = layer,
                                liveTransformsState = liveTransformsState,
                                filter = effectiveFilter,
                                isCropMode = isSelected && activeOptionPanel == OptionPanelType.CROP,
                                onTextMeasured = { size ->
                                    if (size.width > 0 && size.height > 0 && measuredTextSizes[layer.id] != size) {
                                        measuredTextSizes[layer.id] = size
                                    }
                                }
                            )
                        }
                    }

                    // 2. FIXED CANVAS-SPACE GESTURE INPUT LAYER
                    // Completely outside every layer's graphicsLayer — zero coordinate feedback loop!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    var activeSingleBaseline: SelectionService.SingleFingerBaseline? = null
                                    var activeTwoBaseline: SelectionService.TwoFingerBaseline? = null
                                    var activePointerPair: Pair<PointerId, PointerId>? = null
                                    var activeTargetId: String? = null
                                    var gestureSessionOpen = false
                                    var singlePointerId: PointerId? = null
                                    var singleDownPos: Offset? = null
                                    var singleSlopExceeded = false
                                    var enteredMultiTouch = false

                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            val count = pressed.size
                                            val cSize = SelectionService.Size2D(
                                                latestCanvasSize.width.toFloat(),
                                                latestCanvasSize.height.toFloat()
                                            )

                                            if (count == 0) {
                                                // Clean single tap -> exact rotated hit test to select/deselect
                                                if (!enteredMultiTouch && !singleSlopExceeded && singleDownPos != null && cSize.isValid) {
                                                    val tapPoint = SelectionService.Point2D(singleDownPos!!.x, singleDownPos!!.y)
                                                    val targets = latestVisibleLayers.map { l ->
                                                        SelectionService.LayerHitTarget(
                                                            id = l.id,
                                                            trackIndex = l.trackIndex,
                                                            baseSize = resolveBaseSize(l, cSize),
                                                            transform = transformStateService.get(l.id, l.baseTransform),
                                                            isLocked = l.isLocked
                                                        )
                                                    }
                                                    val hitId = SelectionService.findTopHitLayerId(
                                                        canvasPoint = tapPoint,
                                                        canvasSize = cSize,
                                                        targets = targets,
                                                        extraHitPaddingPx = with(density) { 8.dp.toPx() }
                                                    )
                                                    val nextSelection = SelectionService.toggleSelection(
                                                        currentSelectedId = latestSelectedLayerId,
                                                        tappedLayerId = hitId
                                                    )
                                                    latestOnSelectLayer(nextSelection)
                                                }
                                                break
                                            }

                                            if (!cSize.isValid) continue

                                            when {
                                                count == 1 -> {
                                                    // Clear two-finger baseline cleanly without resetting live transform
                                                    activeTwoBaseline = null
                                                    activePointerPair = null

                                                    val p = pressed[0]
                                                    p.consume()

                                                    // If already in a gesture (e.g. transitioned 2 -> 1), re-anchor seamlessly!
                                                    if (gestureSessionOpen && activeTargetId != null) {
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
                                                                    startFingerX = p.position.x,
                                                                    startFingerY = p.position.y
                                                                )
                                                            } else {
                                                                val nextTransform = SelectionService.computeSingleFingerTransform(
                                                                    baseline = sBase,
                                                                    currentFingerX = p.position.x,
                                                                    currentFingerY = p.position.y,
                                                                    canvasSize = cSize,
                                                                    baseSize = resolveBaseSize(targetLayer, cSize)
                                                                )
                                                                latestOnUpdateTransform(
                                                                    targetLayer.id,
                                                                    nextTransform,
                                                                    TransformSource.ONE_FINGER_DRAG
                                                                )
                                                            }
                                                        }
                                                    } else if (!enteredMultiTouch) {
                                                        if (singlePointerId == null) {
                                                            singlePointerId = p.id
                                                            singleDownPos = p.position
                                                            singleSlopExceeded = false
                                                        } else if (p.id == singlePointerId) {
                                                            val down = singleDownPos
                                                            if (down != null) {
                                                                val movedDist = hypot(p.position.x - down.x, p.position.y - down.y)
                                                                if (movedDist > touchSlop) {
                                                                    singleSlopExceeded = true
                                                                    // Hit-test at initial down position so natural 1-finger drag grabs exact object under finger
                                                                    val layers = latestVisibleLayers
                                                                    val hitTargets = layers.filterNot { it.isLocked }.map { l ->
                                                                        SelectionService.LayerHitTarget(
                                                                            id = l.id,
                                                                            trackIndex = l.trackIndex,
                                                                            baseSize = resolveBaseSize(l, cSize),
                                                                            transform = transformStateService.get(l.id, l.baseTransform),
                                                                            isLocked = false
                                                                        )
                                                                    }
                                                                    val hitId = SelectionService.findTopHitLayerId(
                                                                        canvasPoint = SelectionService.Point2D(down.x, down.y),
                                                                        canvasSize = cSize,
                                                                        targets = hitTargets,
                                                                        extraHitPaddingPx = with(density) { 10.dp.toPx() }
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
                                                                            startFingerX = down.x,
                                                                            startFingerY = down.y
                                                                        )
                                                                        activeSingleBaseline = baseline
                                                                        val nextTransform = SelectionService.computeSingleFingerTransform(
                                                                            baseline = baseline,
                                                                            currentFingerX = p.position.x,
                                                                            currentFingerY = p.position.y,
                                                                            canvasSize = cSize,
                                                                            baseSize = resolveBaseSize(targetLayer, cSize)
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
                                                    val pair = p0.id to p1.id
                                                    // Consume both pointers immediately so parent containers never steal touch
                                                    p0.consume()
                                                    p1.consume()

                                                    val samePair = activePointerPair == pair ||
                                                        (activePointerPair?.first == pair.second && activePointerPair?.second == pair.first)

                                                    val currentBaseline = activeTwoBaseline
                                                    if (currentBaseline == null || !samePair) {
                                                        // Keep the active dragged object on 1 -> 2 transitions;
                                                        // otherwise prefer selected unlocked layer or hit-test under fingers.
                                                        val layers = latestVisibleLayers
                                                        val metrics = SelectionService.computeTwoFingerMetrics(
                                                            p0.position.x, p0.position.y,
                                                            p1.position.x, p1.position.y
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
                                                                    baseSize = resolveBaseSize(l, cSize),
                                                                    transform = transformStateService.get(l.id, l.baseTransform),
                                                                    isLocked = false
                                                                )
                                                            }
                                                            val hitAtP0 = SelectionService.findTopHitLayerId(
                                                                canvasPoint = SelectionService.Point2D(p0.position.x, p0.position.y),
                                                                canvasSize = cSize,
                                                                targets = hitTargets,
                                                                extraHitPaddingPx = with(density) { 18.dp.toPx() }
                                                            )
                                                            val hitAtCentroid = SelectionService.findTopHitLayerId(
                                                                canvasPoint = SelectionService.Point2D(metrics.centroidX, metrics.centroidY),
                                                                canvasSize = cSize,
                                                                targets = hitTargets,
                                                                extraHitPaddingPx = with(density) { 18.dp.toPx() }
                                                            )
                                                            val hitId = hitAtP0 ?: hitAtCentroid
                                                            layers.firstOrNull { it.id == hitId }
                                                                ?: layers.lastOrNull { !it.isLocked }
                                                        }

                                                        if (targetLayer != null) {
                                                            if (latestSelectedLayerId != targetLayer.id) {
                                                                latestOnSelectLayer(targetLayer.id)
                                                            }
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
                                                                baselineP1X = p0.position.x,
                                                                baselineP1Y = p0.position.y,
                                                                baselineP2X = p1.position.x,
                                                                baselineP2Y = p1.position.y
                                                            )
                                                        } else {
                                                            activePointerPair = null
                                                            activeTwoBaseline = null
                                                        }
                                                    } else {
                                                        // Match pointers strictly by ID so swapped list order never flips angle or anchor
                                                        val orderedFirst = pressed.firstOrNull { it.id.value == currentBaseline.pointerId1 } ?: p0
                                                        val orderedSecond = pressed.firstOrNull { it.id.value == currentBaseline.pointerId2 } ?: p1
                                                        val targetLayer = latestVisibleLayers.firstOrNull { it.id == currentBaseline.objectId }
                                                        if (targetLayer != null && !targetLayer.isLocked) {
                                                            val baseSize = resolveBaseSize(targetLayer, cSize)
                                                            val nextTransform = SelectionService.computeTwoFingerAnchoredTransform(
                                                                baseline = currentBaseline,
                                                                currP1X = orderedFirst.position.x,
                                                                currP1Y = orderedFirst.position.y,
                                                                currP2X = orderedSecond.position.x,
                                                                currP2Y = orderedSecond.position.y,
                                                                canvasSize = cSize,
                                                                baseSize = baseSize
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
                                                    // 3+ fingers: preserve live transform without jumping or resetting;
                                                    // clear baselines so returning to 2 or 1 finger cleanly re-anchors.
                                                    activeSingleBaseline = null
                                                    activeTwoBaseline = null
                                                    activePointerPair = null
                                                    pressed.forEach { it.consume() }
                                                }
                                            }
                                        }
                                    } finally {
                                        if (gestureSessionOpen) {
                                            latestOnEndGesture()
                                        }
                                        activeSingleBaseline = null
                                        activeTwoBaseline = null
                                        activePointerPair = null
                                        activeTargetId = null
                                        singlePointerId = null
                                        singleDownPos = null
                                    }
                                }
                            }
                            .testTag("canvas_gesture_overlay")
                    )

                    // 3. SEPARATE SELECTION OVERLAY LAYER
                    // Drawn independently above the objects — zero duplication, zero object inset/shrink!
                    val selectedLayer = visibleLayers.firstOrNull { it.id == selectedLayerId }
                    if (selectedLayer != null && activeOptionPanel != OptionPanelType.CROP && canvasSize.isValid) {
                        val selectedTransform = SelectionService.sanitizeTransform(
                            liveTransformsState.value[selectedLayer.id] ?: selectedLayer.baseTransform
                        )
                        val selectedBaseSize = resolveBaseSize(selectedLayer, canvasSize)

                        SelectionOverlayLayer(
                            layerId = selectedLayer.id,
                            canvasSize = canvasSize,
                            baseSize = selectedBaseSize,
                            transform = selectedTransform,
                            onDelete = onDeleteLayer,
                            onEdit = { onEditLayer(selectedLayer) },
                            onFlip = { onFlipLayer(selectedLayer.id) },
                            onBeginResize = {
                                latestOnBeginGesture(selectedLayer.id, TransformSource.CORNER_RESIZE)
                            },
                            onResizeUpdate = { next ->
                                latestOnUpdateTransform(selectedLayer.id, next, TransformSource.CORNER_RESIZE)
                            },
                            onEndResize = { latestOnEndGesture() },
                            getLiveTransform = {
                                SelectionService.sanitizeTransform(
                                    transformStateService.get(selectedLayer.id, selectedLayer.baseTransform)
                                )
                            }
                        )
                    }
                }
            }
        }

        // Bottom-right Fullscreen Expand button (preserved exactly)
        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = 4.dp)
                .testTag("canvas_fullscreen_button")
        ) {
            Icon(
                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = stringResource(R.string.cd_fullscreen),
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

/**
 * Single-instance hardware-accelerated layer object.
 * Does NOT hold pointerInput, does NOT render selection outlines, and NEVER resizes on selection.
 */
@Composable
private fun LayerObjectNode(
    layer: EditorLayer,
    liveTransformsState: State<Map<String, TransformState>>,
    filter: FilterSettings,
    isCropMode: Boolean,
    onTextMeasured: (IntSize) -> Unit
) {
    val colorFilter = remember(filter) { buildColorMatrixFilter(filter) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val safe = SelectionService.sanitizeTransform(
                    liveTransformsState.value[layer.id] ?: layer.baseTransform
                )
                transformOrigin = TransformOrigin.Center
                translationX = safe.positionX
                translationY = safe.positionY
                scaleX = safe.scaleX * (if (safe.flipX) -1f else 1f)
                scaleY = safe.scaleY * (if (safe.flipY) -1f else 1f)
                rotationZ = safe.rotationDeg
                alpha = safe.opacity
            },
        contentAlignment = Alignment.Center
    ) {
        when (layer.type) {
            LayerType.TEXT -> {
                val ts = layer.textStyle
                if (ts != null) {
                    val font = when (ts.fontName) {
                        "Bebas Neue" -> BebasNeueFont
                        "Permanent Marker" -> PermanentMarkerFont
                        "JetBrains Mono" -> JetBrainsMonoFont
                        else -> InterFont
                    }
                    val display = when (ts.caseMode) {
                        TextCaseMode.UPPER -> ts.text.uppercase()
                        TextCaseMode.LOWER -> ts.text.lowercase()
                        TextCaseMode.TITLE -> ts.text.replaceFirstChar { it.uppercase() }
                    }
                    Text(
                        text = display,
                        style = TextStyle(
                            color = Color(ts.colorArgb),
                            fontFamily = font,
                            fontSize = ts.fontSizeSp.sp,
                            fontWeight = if (ts.isBold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (ts.isItalic) FontStyle.Italic else FontStyle.Normal,
                            textDecoration = if (ts.isUnderline) TextDecoration.Underline else TextDecoration.None,
                            letterSpacing = ts.letterSpacing.sp,
                            lineHeight = (ts.fontSizeSp + ts.lineSpacing + 4f).sp,
                            textAlign = when (ts.alignMode) {
                                TextAlignMode.START -> TextAlign.Start
                                TextAlignMode.CENTER -> TextAlign.Center
                                TextAlignMode.END -> TextAlign.End
                            },
                            shadow = if (ts.hasShadow) Shadow(
                                color = Color.Black.copy(alpha = 0.75f),
                                offset = Offset(2f, 3f),
                                blurRadius = 6f
                            ) else null
                        ),
                        modifier = Modifier
                            .onSizeChanged(onTextMeasured)
                            .padding(12.dp)
                    )
                }
            }
            else -> {
                when {
                    layer.mediaUri != null -> AsyncImage(
                        model = layer.mediaUri,
                        contentDescription = layer.name,
                        contentScale = ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                    layer.useDemoArt -> Image(
                        painter = painterResource(R.drawable.img_demo_scene),
                        contentDescription = layer.name,
                        contentScale = ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(layer.accentColorHex))
                    )
                }
            }
        }

        // Optional crop rule-of-thirds grid overlay
        if (isCropMode) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 1.5.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.75f), Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), stroke)
                drawLine(Color.White.copy(alpha = 0.75f), Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), stroke)
                drawLine(Color.White.copy(alpha = 0.75f), Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), stroke)
                drawLine(Color.White.copy(alpha = 0.75f), Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), stroke)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.5.dp, Color.White, RoundedCornerShape(4.dp))
            )
        }
    }
}

/**
 * Separate Selection Overlay Layer drawn strictly in un-transformed Canvas coordinates.
 * Shows a crisp outline matching the object's exact rotated/scaled bounds with a constant
 * visual gap (without altering or duplicating the object itself), plus the 4 existing
 * circular corner controls pinned neatly at the visible corners.
 */
@Composable
private fun SelectionOverlayLayer(
    layerId: String,
    canvasSize: SelectionService.Size2D,
    baseSize: SelectionService.Size2D,
    transform: TransformState,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onFlip: () -> Unit,
    onBeginResize: () -> Unit,
    onResizeUpdate: (TransformState) -> Unit,
    onEndResize: () -> Unit,
    getLiveTransform: () -> TransformState
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.toPx() }
    val badgeSize = 30.dp
    val halfTouchPx = with(density) { 24.dp.toPx() }
    val edgePadPx = with(density) { 20.dp.toPx() }

    val corners = remember(canvasSize, baseSize, transform, gapPx) {
        SelectionService.objectCornersInCanvas(canvasSize, baseSize, transform, screenGapPx = gapPx)
    }

    val clampBadgeCenter: (SelectionService.Point2D) -> IntOffset = { pt ->
        val cx = pt.x.coerceIn(edgePadPx, (canvasSize.width - edgePadPx).coerceAtLeast(edgePadPx))
        val cy = pt.y.coerceIn(edgePadPx, (canvasSize.height - edgePadPx).coerceAtLeast(edgePadPx))
        IntOffset((cx - halfTouchPx).roundToInt(), (cy - halfTouchPx).roundToInt())
    }

    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestBaseSize by rememberUpdatedState(baseSize)
    val latestOnBeginResize by rememberUpdatedState(onBeginResize)
    val latestOnResizeUpdate by rememberUpdatedState(onResizeUpdate)
    val latestOnEndResize by rememberUpdatedState(onEndResize)
    val latestGetLiveTransform by rememberUpdatedState(getLiveTransform)

    Box(modifier = Modifier.fillMaxSize()) {
        // Crisp single-stroke oriented selection boundary (NO duplicate object copy)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path().apply {
                moveTo(corners.topLeft.x, corners.topLeft.y)
                lineTo(corners.topRight.x, corners.topRight.y)
                lineTo(corners.bottomRight.x, corners.bottomRight.y)
                lineTo(corners.bottomLeft.x, corners.bottomLeft.y)
                close()
            }
            drawPath(
                path = path,
                color = Color.White.copy(alpha = 0.92f),
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        // Top-Left: Red Close / Remove circular button
        SelectionCornerBadge(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_close),
            bgColor = S5Red,
            iconTint = Color.White,
            onClick = onDelete,
            modifier = Modifier
                .offset { clampBadgeCenter(corners.topLeft) }
                .testTag("selection_close_button")
        )

        // Top-Right: White Edit pencil circular button
        SelectionCornerBadge(
            icon = Icons.Rounded.Edit,
            contentDescription = stringResource(R.string.cd_edit_layer),
            bgColor = Color.White,
            iconTint = Color(0xFF1A1A1E),
            onClick = onEdit,
            modifier = Modifier
                .offset { clampBadgeCenter(corners.topRight) }
                .testTag("selection_edit_button")
        )

        // Bottom-Left: White Flip horizontal circular button
        SelectionCornerBadge(
            icon = Icons.Rounded.Flip,
            contentDescription = stringResource(R.string.cd_flip_layer),
            bgColor = Color.White,
            iconTint = Color(0xFF1A1A1E),
            onClick = onFlip,
            modifier = Modifier
                .offset { clampBadgeCenter(corners.bottomLeft) }
                .testTag("selection_flip_button")
        )

        // Bottom-Right: Baseline-relative Resize circular handle (zero lag / zero drift)
        var resizeHandleOrigin by remember(layerId) { mutableStateOf(Offset.Zero) }
        val latestResizeOrigin by rememberUpdatedState(resizeHandleOrigin)
        Box(
            modifier = Modifier
                .offset { clampBadgeCenter(corners.bottomRight) }
                .onGloballyPositioned { coords ->
                    resizeHandleOrigin = coords.positionInParent()
                }
                .minimumInteractiveComponentSize()
                .pointerInput(layerId) {
                    awaitEachGesture {
                        val downEvent = awaitPointerEvent()
                        val downChange = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                        val cSize = latestCanvasSize
                        val bSize = latestBaseSize
                        val startTransform = latestGetLiveTransform()
                        val centerX = cSize.width * 0.5f + startTransform.positionX
                        val centerY = cSize.height * 0.5f + startTransform.positionY
                        val downOrigin = latestResizeOrigin
                        val downCanvasX = downOrigin.x + downChange.position.x
                        val downCanvasY = downOrigin.y + downChange.position.y
                        val baseDist = hypot(downCanvasX - centerX, downCanvasY - centerY)
                            .coerceAtLeast(SelectionService.MIN_TWO_FINGER_DISTANCE_PX)

                        val baseline = SelectionService.CornerResizeBaseline(
                            objectId = layerId,
                            baselineTransform = startTransform,
                            baselineDistance = baseDist
                        )
                        val trackedId = downChange.id
                        var started = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val active = event.changes.firstOrNull { it.id == trackedId } ?: break
                                if (!active.pressed) break
                                active.consume()
                                if (!started) {
                                    latestOnBeginResize()
                                    started = true
                                }
                                val currOrigin = latestResizeOrigin
                                val currCanvasX = currOrigin.x + active.position.x
                                val currCanvasY = currOrigin.y + active.position.y
                                val currDist = hypot(currCanvasX - centerX, currCanvasY - centerY)
                                    .coerceAtLeast(SelectionService.MIN_TWO_FINGER_DISTANCE_PX)
                                val next = SelectionService.computeCornerResizeTransform(
                                    baseline = baseline,
                                    currentDistance = currDist,
                                    canvasSize = latestCanvasSize,
                                    baseSize = latestBaseSize
                                )
                                latestOnResizeUpdate(next)
                            }
                        } finally {
                            if (started) latestOnEndResize()
                        }
                    }
                }
                .testTag("selection_resize_handle"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(badgeSize)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = stringResource(R.string.cd_resize_layer),
                    tint = Color(0xFF1A1A1E),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectionCornerBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    bgColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .shadow(4.dp, CircleShape)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun buildColorMatrixFilter(filter: FilterSettings): ColorFilter? {
    val isIdentity = filter.brightness == 0f && filter.contrast == 1f &&
        filter.saturation == 1f && filter.warmth == 0f && filter.coolness == 0f &&
        !filter.blackAndWhite
    if (isIdentity) return null

    val cm = ColorMatrix()
    if (filter.blackAndWhite) {
        cm.setToSaturation(0f)
    } else {
        cm.setToSaturation(filter.saturation.coerceIn(0f, 2f))
    }

    val c = filter.contrast.coerceIn(0.5f, 2f)
    val b = filter.brightness * 120f
    val warm = filter.warmth * 30f - filter.coolness * 25f
    val cool = filter.coolness * 30f - filter.warmth * 15f
    val translate = (1f - c) * 128f + b

    val contrastMatrix = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, translate + warm,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate + cool,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.timesAssign(contrastMatrix)
    return ColorFilter.colorMatrix(cm)
}
