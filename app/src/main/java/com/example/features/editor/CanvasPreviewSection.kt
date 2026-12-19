package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.CanvasExportBackground
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.model.TextStyleSettings
import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import com.example.core.service.SelectionService
import com.example.core.service.TransformStateService
import com.example.features.panels.CanvasBackgroundSurface
import com.example.features.panels.findCanvasReferenceLayer
import com.example.ui.theme.BebasNeueFont
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.PermanentMarkerFont
import kotlin.math.hypot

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
    canvasBackground: CanvasBackgroundSettings,
    backgroundTargetLayerId: String?,
    draftLayerBackground: CanvasBackgroundSettings?,
    isEyedropperActive: Boolean,
    draftFilter: FilterSettings,
    transformStateService: TransformStateService,
    onSelectLayer: (String?) -> Unit,
    onBeginGesture: (String?, TransformSource) -> Unit,
    onUpdateGestureTransform: (String, TransformState, TransformSource) -> Unit,
    onEndGesture: () -> Unit,
    onEyedropperColorPicked: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenMedia: () -> Unit,
    isExporting: Boolean = false,
    activeExportFormat: String? = null,
    isPlaying: Boolean = false,
    draftText: TextStyleSettings? = null,
    onDoubleTapTextLayer: (String) -> Unit = {},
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
    val canvasCaptureLayer = rememberGraphicsLayer()
    var sampledPixelMap by remember { mutableStateOf<PixelMap?>(null) }

    LaunchedEffect(isEyedropperActive, canvasIntSize) {
        if (isEyedropperActive && canvasIntSize.width > 0 && canvasIntSize.height > 0) {
            withFrameNanos { }
            sampledPixelMap = runCatching {
                canvasCaptureLayer.toImageBitmap().toPixelMap()
            }.getOrNull()
        } else {
            sampledPixelMap = null
        }
    }

    // Keep latest references inside the long-lived Canvas gesture coroutine
    val latestVisibleLayers by rememberUpdatedState(visibleLayers)
    val latestSelectedLayerId by rememberUpdatedState(selectedLayerId)
    val latestActiveOptionPanel by rememberUpdatedState(activeOptionPanel)
    val latestCanvasSize by rememberUpdatedState(canvasIntSize)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestOnDoubleTapTextLayer by rememberUpdatedState(onDoubleTapTextLayer)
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
            .clipToBounds()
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

            val canvasWidthPx = canvasIntSize.width.toFloat()
            val canvasHeightPx = canvasIntSize.height.toFloat()

            val isTransparentExportPreview = isExporting &&
                activeExportFormat != null &&
                canvasBackground.resolveForExport(activeExportFormat) == CanvasExportBackground.TRANSPARENT

            // Aspect-ratio locked preview frame (fixed, un-transformed Canvas coordinate root)
            Box(
                modifier = canvasModifier
                    .shadow(10.dp, RoundedCornerShape(4.dp))
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isTransparentExportPreview) Color.Transparent else palette.canvasCheckerDark)
                    .border(1.dp, palette.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .onSizeChanged { canvasIntSize = it }
                    .testTag("canvas_preview_frame"),
                contentAlignment = Alignment.Center
            ) {
                // Captured content box (background + visible layers ONLY — excludes reticle & outline)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            canvasCaptureLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(canvasCaptureLayer)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Active Canvas Background (Checkerboard default, Solid Color, Blur, or Image)
                    val referenceLayer = remember(visibleLayers, project.layers) {
                        findCanvasReferenceLayer(visibleLayers) ?: findCanvasReferenceLayer(project.layers)
                    }
                    CanvasBackgroundSurface(
                        background = canvasBackground,
                        referenceLayer = referenceLayer,
                        tileSizeDp = 12.dp,
                        isExporting = isExporting,
                        exportFormat = activeExportFormat,
                        modifier = Modifier.fillMaxSize()
                    )

                    val selectedIsTextLayer = visibleLayers.any { it.id == selectedLayerId && it.type == LayerType.TEXT }
                    val showNewDraftText = activeOptionPanel == OptionPanelType.TEXT &&
                        draftText != null &&
                        !selectedIsTextLayer

                    if (visibleLayers.isEmpty() && !showNewDraftText) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.canvasCheckerDark.copy(alpha = 0.65f))
                                .clickable(onClick = onOpenMedia)
                                .padding(horizontal = 20.dp, vertical = 16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Add media",
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "Tap Media to add clip",
                                color = Color.White.copy(alpha = 0.85f),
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
                                val effectiveLayerBg = if (
                                    activeOptionPanel == OptionPanelType.CANVAS_BACKGROUND &&
                                    layer.id == backgroundTargetLayerId &&
                                    draftLayerBackground != null
                                ) {
                                    draftLayerBackground
                                } else {
                                    layer.background
                                }

                                if (effectiveLayerBg != null && effectiveLayerBg.mode != CanvasBackgroundMode.CHECKERBOARD) {
                                    CanvasBackgroundSurface(
                                        background = effectiveLayerBg,
                                        referenceLayer = layer,
                                        tileSizeDp = 12.dp,
                                        isExporting = isExporting,
                                        exportFormat = activeExportFormat,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                val liveTextOverride = if (
                                    isSelected &&
                                    layer.type == LayerType.TEXT &&
                                    activeOptionPanel == OptionPanelType.TEXT &&
                                    draftText != null
                                ) {
                                    draftText
                                } else {
                                    null
                                }
                                val displayLayer = if (liveTextOverride != null) {
                                    layer.copy(textStyle = liveTextOverride)
                                } else {
                                    layer
                                }

                                LayerObjectNode(
                                    layer = displayLayer,
                                    liveTransformsState = liveTransformsState,
                                    filter = effectiveFilter,
                                    currentTimeUs = currentTimeUs,
                                    isPlaying = isPlaying,
                                    isCropMode = isSelected && activeOptionPanel == OptionPanelType.CROP,
                                    onTextMeasured = { size ->
                                        if (size.width > 0 && size.height > 0 && measuredTextSizes[layer.id] != size) {
                                            measuredTextSizes[layer.id] = size
                                        }
                                    }
                                )
                            }
                        }

                        // Live preview right on Canvas when creating a new text layer (no waiting for Apply!)
                        if (showNewDraftText && draftText != null) {
                            CanvasTextDisplay(
                                style = if (draftText.text.isEmpty()) draftText.copy(text = "Type text...") else draftText,
                                isPlaceholder = draftText.text.isEmpty(),
                                onTextMeasured = {}
                            )
                        }
                    }
                }

                if (visibleLayers.isNotEmpty() && !isEyedropperActive) {
                    // 2. FIXED CANVAS-SPACE GESTURE INPUT LAYER
                    // Completely outside every layer's graphicsLayer — zero coordinate feedback loop!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                var lastTapTimeMs = 0L
                                var lastTapLayerId: String? = null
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
                                                // Double-tap specifically on a TEXT layer opens the Text editor & keyboard immediately!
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
                                                    // Clear two-finger baseline cleanly without resetting live transform
                                                    activeTwoBaseline = null
                                                    activePointerPair = null

                                                    val p = pressed[0]
                                                    p.consume()

                                                    if (gestureSessionOpen && activeTargetId != null) {
                                                        // If already in a gesture (e.g. transitioned 2 -> 1), re-anchor seamlessly!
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

                }
            }

            // 3. BASIC MINIMAL SELECTION BOUNDARY (hidden temporarily during eyedropper color picking)
            val canvasSize = SelectionService.Size2D(canvasWidthPx, canvasHeightPx)
            val selectedLayer = visibleLayers.firstOrNull { it.id == selectedLayerId }
            if (selectedLayer != null && activeOptionPanel != OptionPanelType.CROP && !isEyedropperActive && canvasSize.isValid) {
                val selectedBaseSize = resolveBaseSize(selectedLayer, canvasSize)
                Box(modifier = canvasModifier) {
                    SelectionOverlay(
                        layerId = selectedLayer.id,
                        isFullFrameLayer = selectedLayer.type != LayerType.TEXT,
                        baseSize = selectedBaseSize,
                        liveTransformsState = liveTransformsState,
                        fallbackTransform = selectedLayer.baseTransform
                    )
                }
            }

            // 4. FLOATING DRAGGABLE EYEDROPPER CIRCLE (centered by default, auto-picks on release)
            if (isEyedropperActive && canvasSize.isValid) {
                Box(modifier = canvasModifier) {
                    CanvasEyedropperOverlay(
                        pixelMap = sampledPixelMap,
                        initialColor = Color(canvasBackground.colorArgb),
                        onColorPicked = { picked ->
                            onEyedropperColorPicked(picked.toArgb().toLong() and 0xFFFFFFFFL)
                        }
                    )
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
 * Floating draggable circular color-picker reticle rendered directly over the live Canvas.
 * Spawns centered, previews the exact pixel color underneath while dragging, and
 * automatically selects that color the instant the user lifts their finger.
 */
@Composable
private fun CanvasEyedropperOverlay(
    pixelMap: PixelMap?,
    initialColor: Color,
    onColorPicked: (Color) -> Unit
) {
    val latestPixelMap by rememberUpdatedState(pixelMap)
    val latestOnColorPicked by rememberUpdatedState(onColorPicked)
    var reticlePos by remember { mutableStateOf<Offset?>(null) }
    var sampledColor by remember { mutableStateOf(initialColor) }

    fun sampleAt(pos: Offset, width: Float, height: Float): Color {
        val map = latestPixelMap ?: return sampledColor
        if (map.width <= 0 || map.height <= 0 || width <= 0f || height <= 0f) return sampledColor
        val px = ((pos.x / width) * map.width).toInt().coerceIn(0, map.width - 1)
        val py = ((pos.y / height) * map.height).toInt().coerceIn(0, map.height - 1)
        return map[px, py]
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (reticlePos == null && size.width > 0 && size.height > 0) {
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    reticlePos = center
                    sampledColor = sampleAt(center, size.width.toFloat(), size.height.toFloat())
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    if (w <= 0f || h <= 0f) return@awaitEachGesture

                    val downPos = Offset(down.position.x.coerceIn(0f, w), down.position.y.coerceIn(0f, h))
                    reticlePos = downPos
                    sampledColor = sampleAt(downPos, w, h)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            // Released finger -> automatically select the color underneath!
                            latestOnColorPicked(sampledColor)
                            break
                        }
                        change.consume()
                        val nextPos = Offset(
                            change.position.x.coerceIn(0f, w),
                            change.position.y.coerceIn(0f, h)
                        )
                        reticlePos = nextPos
                        sampledColor = sampleAt(nextPos, w, h)
                    }
                }
            }
            .testTag("canvas_eyedropper_reticle")
    ) {
        val center = reticlePos ?: Offset(size.width * 0.5f, size.height * 0.5f)
        val activeColor = latestPixelMap?.let { map ->
            if (map.width > 0 && map.height > 0 && size.width > 0f && size.height > 0f) {
                val px = ((center.x / size.width) * map.width).toInt().coerceIn(0, map.width - 1)
                val py = ((center.y / size.height) * map.height).toInt().coerceIn(0, map.height - 1)
                map[px, py]
            } else sampledColor
        } ?: sampledColor

        val ringRadius = 25.dp.toPx()
        val ringStroke = 8.dp.toPx()

        // Soft outer shadow ring for contrast on any scene
        drawCircle(
            color = Color.Black.copy(alpha = 0.45f),
            radius = ringRadius + ringStroke * 0.5f + 2.dp.toPx(),
            center = center,
            style = Stroke(width = 3.dp.toPx())
        )
        // Main color preview ring showing live sampled pixel color
        drawCircle(
            color = activeColor,
            radius = ringRadius,
            center = center,
            style = Stroke(width = ringStroke)
        )
        // Crisp white outer border
        drawCircle(
            color = Color.White,
            radius = ringRadius + ringStroke * 0.5f,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        // Subtle dark inner border defining the transparent sampling window
        drawCircle(
            color = Color.Black.copy(alpha = 0.65f),
            radius = ringRadius - ringStroke * 0.5f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        // Exact center crosshair dot
        drawCircle(
            color = Color.Black.copy(alpha = 0.75f),
            radius = 3.dp.toPx(),
            center = center
        )
        drawCircle(
            color = Color.White,
            radius = 2.dp.toPx(),
            center = center
        )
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
    currentTimeUs: Long,
    isPlaying: Boolean,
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
                    CanvasTextDisplay(
                        style = ts,
                        isPlaceholder = false,
                        onTextMeasured = onTextMeasured
                    )
                }
            }
            LayerType.VIDEO -> {
                VideoLayerSurface(
                    layer = layer,
                    currentTimeUs = currentTimeUs,
                    isPlaying = isPlaying,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize()
                )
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

@Composable
private fun CanvasTextDisplay(
    style: TextStyleSettings,
    isPlaceholder: Boolean,
    onTextMeasured: (IntSize) -> Unit
) {
    val font = when (style.fontName) {
        "Bebas Neue" -> BebasNeueFont
        "Permanent Marker" -> PermanentMarkerFont
        "JetBrains Mono" -> JetBrainsMonoFont
        else -> InterFont
    }
    val display = if (isPlaceholder) {
        style.text
    } else {
        when (style.caseMode) {
            TextCaseMode.UPPER -> style.text.uppercase()
            TextCaseMode.LOWER -> style.text.lowercase()
            TextCaseMode.TITLE -> style.text.replaceFirstChar { it.uppercase() }
        }
    }
    val baseColor = Color(style.colorArgb)
    Text(
        text = display,
        style = TextStyle(
            color = if (isPlaceholder) baseColor.copy(alpha = 0.45f) else baseColor,
            fontFamily = font,
            fontSize = style.fontSizeSp.sp,
            fontWeight = if (style.isBold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (style.isItalic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (style.isUnderline) TextDecoration.Underline else TextDecoration.None,
            letterSpacing = style.letterSpacing.sp,
            lineHeight = (style.fontSizeSp + style.lineSpacing + 4f).sp,
            textAlign = when (style.alignMode) {
                TextAlignMode.START -> TextAlign.Start
                TextAlignMode.CENTER -> TextAlign.Center
                TextAlignMode.END -> TextAlign.End
            },
            shadow = if (style.hasShadow && !isPlaceholder) Shadow(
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
