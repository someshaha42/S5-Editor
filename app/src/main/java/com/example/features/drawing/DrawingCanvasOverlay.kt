package com.example.features.drawing

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.example.core.model.DrawingEditorState
import com.example.core.model.DrawingEraseMode
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingRulerType
import com.example.core.model.DrawingStroke
import com.example.core.model.DrawingToolTab
import com.example.core.model.MaskStroke
import com.example.core.model.MaskStrokePoint
import com.example.core.model.TransformState
import com.example.features.editor.LayerEraserMaskRenderer
import com.example.ui.theme.InterFont
import java.util.UUID
import kotlin.math.hypot

/**
 * Interactive touch overlay rendered over the Canvas preview when the Drawing tab is active.
 * Supports:
 * - Post-draw transform editing for ALL 7 shapes (auto-selected on release) and ANY freehand stroke
 *   (tap to re-select afterwards): move, widen/narrow/heighten/shorten, uniform zoom, rotate, delete, confirm.
 * - Straight arrow 2-endpoint aiming & stretching.
 * - Real-Time Stabilizer (Constant + Fast Strokes) and interactive Rulers (Straight, Circular, Elliptical, Radial).
 * - Pixel / whole-stroke erasing, mask brush cut, fill, and eyedropper sampling.
 */
@Composable
fun DrawingCanvasOverlay(
    drawingState: DrawingEditorState,
    pixelMap: PixelMap?,
    onCommitStroke: (DrawingStroke) -> Unit,
    onCommitMaskStroke: (DrawingStroke) -> Unit,
    onCommitLayerEraseStroke: (MaskStroke) -> Unit = {},
    onActiveLayerEraseStrokeChange: (MaskStroke?) -> Unit = {},
    maskTargetTransform: TransformState = TransformState(),
    onEraseWholeStrokeAt: (Float, Float, Float) -> Unit,
    onFillCanvas: () -> Unit,
    onPickEyedropperColor: (Long) -> Unit,
    onUpdateRuler: (DrawingRulerState) -> Unit = {},
    onSelectStroke: (String?) -> Unit = {},
    onPushUndoBeforeTransform: () -> Unit = {},
    onUpdateStrokeLive: (DrawingStroke) -> Unit = {},
    onDeleteStroke: (String) -> Unit = {},
    backdropBitmap: Bitmap? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val latestState by rememberUpdatedState(drawingState)
    val latestPixelMap by rememberUpdatedState(pixelMap)
    val latestOnCommitStroke by rememberUpdatedState(onCommitStroke)
    val latestOnCommitMaskStroke by rememberUpdatedState(onCommitMaskStroke)
    val latestOnCommitLayerEraseStroke by rememberUpdatedState(onCommitLayerEraseStroke)
    val latestOnActiveLayerEraseChange by rememberUpdatedState(onActiveLayerEraseStrokeChange)
    val latestMaskTargetTransform by rememberUpdatedState(maskTargetTransform)
    val latestOnEraseWhole by rememberUpdatedState(onEraseWholeStrokeAt)
    val latestOnFill by rememberUpdatedState(onFillCanvas)
    val latestOnPickColor by rememberUpdatedState(onPickEyedropperColor)
    val latestOnUpdateRuler by rememberUpdatedState(onUpdateRuler)
    val latestOnSelectStroke by rememberUpdatedState(onSelectStroke)
    val latestOnPushUndo by rememberUpdatedState(onPushUndoBeforeTransform)
    val latestOnUpdateStrokeLive by rememberUpdatedState(onUpdateStrokeLive)
    val latestOnDeleteStroke by rememberUpdatedState(onDeleteStroke)

    var activeStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var activeMaskEraseStroke by remember { mutableStateOf<MaskStroke?>(null) }
    var cursorPos by remember { mutableStateOf<Offset?>(null) }

    val transformAllowed = !drawingState.isEyedropperActive &&
        !drawingState.isMaskEyedropperActive &&
        !drawingState.isMaskBrushActive &&
        drawingState.activeTab != DrawingToolTab.ERASER &&
        drawingState.activeTab != DrawingToolTab.FILL

    val selectedStroke = remember(drawingState.selectedStrokeId, drawingState.draftData.strokes, transformAllowed) {
        if (!transformAllowed) {
            null
        } else {
            val id = drawingState.selectedStrokeId ?: return@remember null
            drawingState.draftData.strokes.firstOrNull { it.id == id && !it.isEraser }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val st = latestState

                        // 0. If the floating circular Mask Eyedropper is active, yield touches to CanvasEyedropperOverlay
                        if (st.isMaskEyedropperActive) {
                            return@awaitEachGesture
                        }

                        // 1. Eyedropper mode: sample live pixel color and lift to apply
                        if (st.isEyedropperActive) {
                            down.consume()
                            fun sample(pos: Offset): Long? {
                                val map = latestPixelMap ?: return null
                                if (map.width <= 0 || map.height <= 0) return null
                                val px = ((pos.x / w) * map.width).toInt().coerceIn(0, map.width - 1)
                                val py = ((pos.y / h) * map.height).toInt().coerceIn(0, map.height - 1)
                                return map[px, py].toArgb().toLong() and 0xFFFFFFFFL
                            }
                            cursorPos = down.position
                            var lastPicked = sample(down.position)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    lastPicked?.let { latestOnPickColor(it) }
                                    cursorPos = null
                                    break
                                }
                                change.consume()
                                cursorPos = change.position
                                sample(change.position)?.let { lastPicked = it }
                            }
                            return@awaitEachGesture
                        }

                        val canTransform = !st.isMaskBrushActive &&
                            st.activeTab != DrawingToolTab.ERASER &&
                            st.activeTab != DrawingToolTab.FILL

                        // 2. Active selected stroke/shape transform handles
                        val activeSel = if (canTransform && st.selectedStrokeId != null) {
                            st.draftData.strokes.firstOrNull { it.id == st.selectedStrokeId && !it.isEraser }
                        } else {
                            null
                        }
                        if (activeSel != null) {
                            val handle = DrawingTransformEngine.hitTestTransformHandle(
                                posPx = down.position,
                                stroke = activeSel,
                                width = w,
                                height = h,
                                density = density
                            )
                            if (handle == TransformHandle.DELETE) {
                                down.consume()
                                latestOnDeleteStroke(activeSel.id)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed }) break
                                    event.changes.forEach { it.consume() }
                                }
                                return@awaitEachGesture
                            }
                            if (handle == TransformHandle.CONFIRM) {
                                down.consume()
                                latestOnSelectStroke(null)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed }) break
                                    event.changes.forEach { it.consume() }
                                }
                                return@awaitEachGesture
                            }
                            if (handle != TransformHandle.NONE) {
                                down.consume()
                                latestOnPushUndo()
                                val startPos = down.position
                                val startStroke = activeSel
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change == null || !change.pressed) break
                                    change.consume()
                                    val transformed = DrawingTransformEngine.applyHandleDrag(
                                        handle = handle,
                                        startStroke = startStroke,
                                        startPosPx = startPos,
                                        currentPosPx = change.position,
                                        width = w,
                                        height = h,
                                        density = density
                                    )
                                    latestOnUpdateStrokeLive(transformed)
                                }
                                return@awaitEachGesture
                            }
                        }

                        // 3. Ruler handle drag: move / resize / rotate the active ruler directly on canvas
                        if (st.ruler.type != DrawingRulerType.OFF) {
                            val handle = DrawingRulerEngine.hitTestHandle(
                                pos = down.position,
                                ruler = st.ruler,
                                width = w,
                                height = h,
                                density = density
                            )
                            if (handle != RulerHandle.NONE) {
                                down.consume()
                                var currentRuler = st.ruler
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change == null || !change.pressed) break
                                    change.consume()
                                    currentRuler = DrawingRulerEngine.updateRulerForHandleDrag(
                                        handle = handle,
                                        pos = change.position,
                                        ruler = currentRuler,
                                        width = w,
                                        height = h,
                                        density = density
                                    )
                                    latestOnUpdateRuler(currentRuler)
                                }
                                return@awaitEachGesture
                            }
                        }

                        // 4. Fill bucket mode: single tap fills the drawing layer
                        if (st.activeTab == DrawingToolTab.FILL && !st.isMaskBrushActive) {
                            down.consume()
                            latestOnFill()
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed }) break
                                event.changes.forEach { it.consume() }
                            }
                            return@awaitEachGesture
                        }

                        val normX = (down.position.x / w).coerceIn(0f, 1f)
                        val normY = (down.position.y / h).coerceIn(0f, 1f)
                        val startPt = DrawingPoint(
                            x = normX,
                            y = normY,
                            pressure = 1f,
                            timestampMs = down.uptimeMillis
                        )
                        down.consume()
                        cursorPos = down.position

                        // 5. Mask Layer / Cutout Eraser mode: erase target layer pixels transparently (Video/Photo/Text/Drawing)
                        if (st.isMaskBrushActive) {
                            if (!st.maskBrushOn) {
                                cursorPos = null
                                return@awaitEachGesture
                            }
                            fun toLocalMaskPt(px: Float, py: Float): MaskStrokePoint {
                                val snx = (px / w).coerceIn(-0.1f, 1.1f)
                                val sny = (py / h).coerceIn(-0.1f, 1.1f)
                                return LayerEraserMaskRenderer.screenNormToLayerLocalNorm(
                                    normX = snx,
                                    normY = sny,
                                    canvasWidthPx = w,
                                    canvasHeightPx = h,
                                    transform = latestMaskTargetTransform
                                )
                            }
                            val pts = mutableListOf(toLocalMaskPt(down.position.x, down.position.y))
                            val liveMaskStroke = MaskStroke(
                                points = pts.toList(),
                                brushSize = st.eraserSize,
                                opacity = 1f,
                                hardness = st.maskHardness.coerceIn(0f, 1f),
                                smoothing = st.maskSmoothing.coerceIn(0f, 1f),
                                isRestore = false
                            )
                            activeMaskEraseStroke = liveMaskStroke
                            latestOnActiveLayerEraseChange(liveMaskStroke)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    if (change != null) {
                                        change.historical.forEach { sample ->
                                            pts.add(toLocalMaskPt(sample.position.x, sample.position.y))
                                        }
                                        val finalPt = toLocalMaskPt(change.position.x, change.position.y)
                                        if (pts.last().x != finalPt.x || pts.last().y != finalPt.y) {
                                            pts.add(finalPt)
                                        }
                                    }
                                    val finalized = liveMaskStroke.copy(points = pts.toList())
                                    activeMaskEraseStroke = null
                                    latestOnActiveLayerEraseChange(null)
                                    latestOnCommitLayerEraseStroke(finalized)
                                    cursorPos = null
                                    break
                                }
                                change.consume()
                                cursorPos = change.position
                                change.historical.forEach { sample ->
                                    pts.add(toLocalMaskPt(sample.position.x, sample.position.y))
                                }
                                pts.add(toLocalMaskPt(change.position.x, change.position.y))
                                val updated = liveMaskStroke.copy(points = pts.toList())
                                activeMaskEraseStroke = updated
                                latestOnActiveLayerEraseChange(updated)
                            }
                            return@awaitEachGesture
                        }

                        // 6. Whole-strokes eraser mode: touch any stroke to remove it completely
                        if (st.activeTab == DrawingToolTab.ERASER && st.eraseMode == DrawingEraseMode.WHOLE_STROKES) {
                            val hitRadius = (st.eraserSize / 1200f).coerceAtLeast(0.025f)
                            latestOnEraseWhole(normX, normY, hitRadius)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    cursorPos = null
                                    break
                                }
                                change.consume()
                                cursorPos = change.position
                                latestOnEraseWhole(
                                    (change.position.x / w).coerceIn(0f, 1f),
                                    (change.position.y / h).coerceIn(0f, 1f),
                                    hitRadius
                                )
                            }
                            return@awaitEachGesture
                        }

                        // 7. Brush / Shape / Pixel Eraser stroke
                        val isEraser = st.activeTab == DrawingToolTab.ERASER
                        val hadSelection = activeSel != null
                        if (!isEraser && hadSelection) {
                            latestOnSelectStroke(null)
                        }

                        val useRulerSnap = !isEraser && !st.brushType.isDragShape && st.ruler.type != DrawingRulerType.OFF
                        val snapSession = if (useRulerSnap) {
                            DrawingRulerEngine.beginSnapSession(down.position, st.ruler, w, h)
                        } else {
                            null
                        }

                        val firstPx = if (snapSession != null) {
                            DrawingRulerEngine.snapPointPx(down.position, snapSession, st.ruler, w, h)
                        } else {
                            down.position
                        }
                        val firstNormPt = DrawingPoint(
                            x = (firstPx.x / w).coerceIn(-0.05f, 1.05f),
                            y = (firstPx.y / h).coerceIn(-0.05f, 1.05f),
                            pressure = 1f,
                            timestampMs = down.uptimeMillis
                        )

                        val pts = mutableListOf(firstNormPt)
                        val strokeId = UUID.randomUUID().toString()
                        val newStroke = DrawingStroke(
                            id = strokeId,
                            points = pts.toList(),
                            colorArgb = st.brushColorArgb,
                            sizePx = if (isEraser) st.eraserSize else st.brushSize,
                            opacity = if (isEraser) 1f else st.brushOpacity,
                            hardness = if (isEraser) st.eraserHardness else st.brushHardness,
                            smoothing = if (isEraser) st.eraserSmoothing else st.brushSmoothing,
                            pressureMode = com.example.core.model.DrawingPressureMode.OFF,
                            brushType = st.brushType,
                            spacing = st.spacing,
                            flow = st.flow,
                            grain = st.grain,
                            isEraser = isEraser
                        )
                        activeStroke = newStroke
                        cursorPos = firstPx

                        val isEffectBrush = !isEraser && st.brushType.isImageEffectBrush
                        val constantFactor = (st.stabilizerConstant.coerceIn(0, 100)) / 100f
                        val fastFactor = (st.stabilizerFastStrokes.coerceIn(0, 100)) / 100f
                        val baseSmoothing = if (isEraser) st.eraserSmoothing else st.brushSmoothing
                        // Feed stabilizer sliders into zero-lag post-path stabilization so live tracking stays 1:1.
                        // For Blur & Mosaic, smoothing IS Effect Strength/Intensity and must remain untouched.
                        val storedSmoothing = if (!isEraser && !st.brushType.isDragShape && !isEffectBrush) {
                            maxOf(baseSmoothing, constantFactor * 0.55f, fastFactor * 0.45f).coerceIn(0f, 1f)
                        } else {
                            baseSmoothing
                        }
                        val geometrySmoothing = if (isEffectBrush) {
                            maxOf(0.45f, constantFactor * 0.55f, fastFactor * 0.45f).coerceIn(0f, 1f)
                        } else {
                            storedSmoothing
                        }
                        val minSampleStepPx = 0.75f
                        var latestNormPt = firstNormPt
                        var maxDragPx = 0f
                        val tapSlopPx = 9f * density

                        fun resolvePos(rawPos: Offset): Offset {
                            return if (snapSession != null) {
                                DrawingRulerEngine.snapPointPx(rawPos, snapSession, st.ruler, w, h)
                            } else {
                                // Strict 1:1 real-time finger position with zero lag or offset
                                rawPos
                            }
                        }

                        fun toNormPoint(pos: Offset, timeMs: Long): DrawingPoint {
                            return DrawingPoint(
                                x = (pos.x / w).coerceIn(-0.05f, 1.05f),
                                y = (pos.y / h).coerceIn(-0.05f, 1.05f),
                                pressure = 1f,
                                timestampMs = timeMs
                            )
                        }

                        fun appendSamples(
                            change: androidx.compose.ui.input.pointer.PointerInputChange,
                            forceFinalPoint: Boolean
                        ): Offset {
                            val sampleCount = change.historical.size + 1
                            var latestPos = resolvePos(change.position)
                            for (idx in 0 until sampleCount) {
                                val rawPos = if (idx < change.historical.size) change.historical[idx].position else change.position
                                val sampleTimeMs = if (idx < change.historical.size) change.historical[idx].uptimeMillis else change.uptimeMillis
                                val distFromDown = hypot(rawPos.x - down.position.x, rawPos.y - down.position.y)
                                if (distFromDown > maxDragPx) maxDragPx = distFromDown

                                val effectivePos = resolvePos(rawPos)
                                latestPos = effectivePos
                                val nextPt = toNormPoint(effectivePos, sampleTimeMs)
                                latestNormPt = nextPt

                                if (isEraser || !st.brushType.isDragShape) {
                                    val last = pts.last()
                                    val distPx = hypot((nextPt.x - last.x) * w, (nextPt.y - last.y) * h)
                                    val isLast = idx == sampleCount - 1
                                    if (distPx >= minSampleStepPx) {
                                        pts.add(nextPt)
                                    } else if (forceFinalPoint && isLast && distPx > 0.05f) {
                                        if (pts.size > 1) {
                                            pts[pts.lastIndex] = nextPt
                                        } else {
                                            pts.add(nextPt)
                                        }
                                    }
                                }
                            }
                            return latestPos
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                if (change != null) {
                                    appendSamples(change, forceFinalPoint = true)
                                }
                                val finished = activeStroke
                                activeStroke = null
                                cursorPos = null

                                // Short tap detection: tap any completed shape or freehand stroke to select & transform it!
                                val isShortTap = maxDragPx < tapSlopPx
                                if (!isEraser && isShortTap) {
                                    val tappedExisting = DrawingTransformEngine.hitTestAnyStroke(
                                        posPx = down.position,
                                        strokes = st.draftData.strokes,
                                        width = w,
                                        height = h,
                                        density = density
                                    )
                                    if (tappedExisting != null) {
                                        latestOnSelectStroke(tappedExisting.id)
                                        break
                                    }
                                    if (hadSelection) {
                                        // Pure tap on blank canvas simply deselects
                                        break
                                    }
                                    // Tap on blank canvas with a Shape style creates a default-sized editable shape
                                    if (st.brushType.isDragShape && finished != null) {
                                        val dx = if (DrawingTransformEngine.isArrowShape(st.brushType)) 0.16f else 0.14f
                                        val dy = if (DrawingTransformEngine.isArrowShape(st.brushType)) -0.10f else 0.11f
                                        val p0 = DrawingPoint((normX - dx).coerceIn(0.04f, 0.96f), (normY - dy).coerceIn(0.04f, 0.96f))
                                        val p1 = DrawingPoint((normX + dx).coerceIn(0.04f, 0.96f), (normY + dy).coerceIn(0.04f, 0.96f))
                                        latestOnCommitStroke(finished.copy(points = listOf(p0, p1)))
                                        break
                                    }
                                }

                                finished?.let { rawStroke ->
                                    val finalRawPoints = if (!isEraser && st.brushType.isDragShape) {
                                        listOf(firstNormPt, latestNormPt)
                                    } else {
                                        pts.toList()
                                    }
                                    val stabilizedStroke = if (!isEraser && !st.brushType.isDragShape && finalRawPoints.size >= 3) {
                                        val baseW = (rawStroke.sizePx * 0.48f * density).coerceAtLeast(2f)
                                        rawStroke.copy(
                                            smoothing = storedSmoothing,
                                            points = DrawingCanvasEngine.stabilizeFullStroke(
                                                points = finalRawPoints,
                                                width = w,
                                                height = h,
                                                baseWidth = baseW,
                                                brushType = rawStroke.brushType,
                                                smoothing = geometrySmoothing,
                                                passes = 2
                                            )
                                        )
                                    } else {
                                        rawStroke.copy(
                                            smoothing = storedSmoothing,
                                            points = finalRawPoints
                                        )
                                    }
                                    latestOnCommitStroke(stabilizedStroke)
                                }
                                break
                            }

                            change.consume()
                            val latestEffectivePos = appendSamples(change, forceFinalPoint = false)
                            cursorPos = latestEffectivePos
                            if (!isEraser && st.brushType.isDragShape) {
                                activeStroke = activeStroke?.copy(points = listOf(firstNormPt, latestNormPt))
                            } else {
                                val last = pts.last()
                                val liveTipDist = hypot((latestNormPt.x - last.x) * w, (latestNormPt.y - last.y) * h)
                                val livePoints = if (liveTipDist > 0.05f) {
                                    ArrayList<DrawingPoint>(pts.size + 1).apply {
                                        addAll(pts)
                                        add(latestNormPt)
                                    }
                                } else {
                                    pts.toList()
                                }
                                activeStroke = activeStroke?.copy(
                                    smoothing = storedSmoothing,
                                    points = livePoints
                                )
                            }
                        }
                    }
                }
                .testTag("drawing_canvas_overlay")
        ) {
            val maskAppliesToDrawingLayer = drawingState.activeDrawingLayerId != null &&
                drawingState.activeDrawingLayerId == drawingState.maskTargetLayerId
            drawIntoCanvas { canvas ->
                val drawContentBlock: () -> Unit = {
                    DrawingCanvasEngine.drawDrawingLayer(
                        canvas = canvas.nativeCanvas,
                        width = size.width,
                        height = size.height,
                        data = drawingState.draftData,
                        activeStroke = activeStroke,
                        maskStrokes = emptyList(),
                        activeMaskStroke = null,
                        density = density,
                        backdropBitmap = backdropBitmap
                    )
                }
                if (maskAppliesToDrawingLayer && LayerEraserMaskRenderer.hasBrushStrokes(
                        drawingState.draftLayerEraserMask,
                        activeMaskEraseStroke
                    )
                ) {
                    LayerEraserMaskRenderer.drawErasedContent(
                        canvas = canvas.nativeCanvas,
                        width = size.width,
                        height = size.height,
                        eraserMask = drawingState.draftLayerEraserMask,
                        activeStroke = activeMaskEraseStroke,
                        density = density,
                        drawLayerContent = drawContentBlock
                    )
                } else {
                    drawContentBlock()
                }
            }

            // Live red ruler overlay (Straight parallel, Circular, Elliptical, or Radial)
            if (drawingState.ruler.type != DrawingRulerType.OFF) {
                DrawingRulerEngine.run { drawRulerOverlay(drawingState.ruler) }
            }

            // Live post-draw transform handles for selected Shape or freehand Drawing stroke
            selectedStroke?.let { sel ->
                DrawingTransformEngine.run { drawTransformOverlay(sel) }
            }

            // Live brush / eraser / eyedropper ring cursor (only while dragging)
            cursorPos?.let { pos ->
                if (drawingState.isEyedropperActive) {
                    drawCircle(Color.White, radius = 16.dp.toPx(), center = pos, style = Stroke(2.5.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.6f), radius = 18.dp.toPx(), center = pos, style = Stroke(1.dp.toPx()))
                } else if (!drawingState.isMaskEyedropperActive) {
                    val rawSize = if (drawingState.activeTab == DrawingToolTab.ERASER || drawingState.isMaskBrushActive) {
                        drawingState.eraserSize
                    } else {
                        drawingState.brushSize
                    }
                    val radius = (rawSize * 0.24f * density).coerceAtLeast(4f)
                    drawCircle(Color.White.copy(alpha = 0.85f), radius = radius, center = pos, style = Stroke(1.5.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.45f), radius = radius + 1.5f, center = pos, style = Stroke(1.dp.toPx()))
                }
            }
        }

        // Top prompt pill matching video when Drawing Eyedropper is active
        if (drawingState.isEyedropperActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xE622262E))
                    .border(1.dp, Color(0xFFEF6C44).copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .testTag("drawing_eyedropper_hint")
            ) {
                Text(
                    text = "Tap the picture to pick its colour",
                    color = Color.White,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
            }
        }
    }
}
