package com.example.features.drawing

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
import com.example.core.model.DrawingEditorState
import com.example.core.model.DrawingEraseMode
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingRulerType
import com.example.core.model.DrawingStroke
import com.example.core.model.DrawingToolTab
import com.example.ui.theme.InterFont
import java.util.UUID
import kotlin.math.hypot

/**
 * Interactive touch overlay rendered over the Canvas preview when the Drawing tab is active.
 * Supports smooth live brush strokes, Real-Time Stabilizer (Constant + Fast Strokes),
 * interactive Ruler/Scale overlays (Straight, Circular, Elliptical, Radial) with handle dragging
 * & stroke snapping, pixel/whole-stroke erasing, mask brush cut, fill, and eyedropper sampling.
 */
@Composable
fun DrawingCanvasOverlay(
    drawingState: DrawingEditorState,
    pixelMap: PixelMap?,
    onCommitStroke: (DrawingStroke) -> Unit,
    onCommitMaskStroke: (DrawingStroke) -> Unit,
    onEraseWholeStrokeAt: (Float, Float, Float) -> Unit,
    onFillCanvas: () -> Unit,
    onPickEyedropperColor: (Long) -> Unit,
    onUpdateRuler: (DrawingRulerState) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val latestState by rememberUpdatedState(drawingState)
    val latestPixelMap by rememberUpdatedState(pixelMap)
    val latestOnCommitStroke by rememberUpdatedState(onCommitStroke)
    val latestOnCommitMaskStroke by rememberUpdatedState(onCommitMaskStroke)
    val latestOnEraseWhole by rememberUpdatedState(onEraseWholeStrokeAt)
    val latestOnFill by rememberUpdatedState(onFillCanvas)
    val latestOnPickColor by rememberUpdatedState(onPickEyedropperColor)
    val latestOnUpdateRuler by rememberUpdatedState(onUpdateRuler)

    var activeStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var activeMaskStroke by remember { mutableStateOf<DrawingStroke?>(null) }
    var cursorPos by remember { mutableStateOf<Offset?>(null) }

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

                        // 2. Ruler handle drag: move / resize / rotate the active ruler directly on canvas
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

                        // 3. Fill bucket mode: single tap fills the drawing layer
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
                            pressure = down.pressure.takeIf { it > 0f } ?: 1f,
                            timestampMs = down.uptimeMillis
                        )
                        down.consume()
                        cursorPos = down.position

                        // 4. Mask Brush mode: translucent red band for cutting to a new layer
                        if (st.isMaskBrushActive) {
                            if (!st.maskBrushOn) {
                                cursorPos = null
                                return@awaitEachGesture
                            }
                            val pts = mutableListOf(startPt)
                            val strokeId = UUID.randomUUID().toString()
                            activeMaskStroke = DrawingStroke(
                                id = strokeId,
                                points = pts.toList(),
                                sizePx = st.eraserSize,
                                smoothing = 0.45f,
                                isMaskCut = true
                            )
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    activeMaskStroke?.let { latestOnCommitMaskStroke(it) }
                                    activeMaskStroke = null
                                    cursorPos = null
                                    break
                                }
                                change.consume()
                                cursorPos = change.position
                                pts.add(
                                    DrawingPoint(
                                        x = (change.position.x / w).coerceIn(0f, 1f),
                                        y = (change.position.y / h).coerceIn(0f, 1f),
                                        pressure = change.pressure.takeIf { it > 0f } ?: 1f,
                                        timestampMs = change.uptimeMillis
                                    )
                                )
                                activeMaskStroke = activeMaskStroke?.copy(points = pts.toList())
                            }
                            return@awaitEachGesture
                        }

                        // 5. Whole-strokes eraser mode: touch any stroke to remove it completely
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

                        // 6. Brush or Pixel Eraser stroke (with optional Ruler snapping & Real-Time Stabilizer)
                        val isEraser = st.activeTab == DrawingToolTab.ERASER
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
                            pressure = down.pressure.takeIf { it > 0f } ?: 1f,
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
                            pressureMode = if (isEraser) com.example.core.model.DrawingPressureMode.OFF else st.pressureMode,
                            brushType = st.brushType,
                            spacing = st.spacing,
                            flow = st.flow,
                            grain = st.grain,
                            isEraser = isEraser
                        )
                        activeStroke = newStroke
                        cursorPos = firstPx

                        // Real-Time Stabilizer state (Constant + Fast Strokes)
                        val constantFactor = (st.stabilizerConstant.coerceIn(0, 100)) / 100f
                        val fastFactor = (st.stabilizerFastStrokes.coerceIn(0, 100)) / 100f
                        val stabilizerActive = !isEraser && snapSession == null && !st.brushType.isDragShape &&
                            (constantFactor > 0f || fastFactor > 0f)
                        var smoothX = down.position.x
                        var smoothY = down.position.y
                        var prevRawX = down.position.x
                        var prevRawY = down.position.y
                        var prevTimeMs = down.uptimeMillis

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                activeStroke?.let { latestOnCommitStroke(it) }
                                activeStroke = null
                                cursorPos = null
                                break
                            }
                            change.consume()
                            val rawPos = change.position

                            val effectivePos: Offset = when {
                                snapSession != null -> {
                                    DrawingRulerEngine.snapPointPx(rawPos, snapSession, st.ruler, w, h)
                                }
                                stabilizerActive -> {
                                    val dtMs = (change.uptimeMillis - prevTimeMs).coerceAtLeast(4L).toFloat()
                                    val movePx = hypot(rawPos.x - prevRawX, rawPos.y - prevRawY)
                                    val speedPxPerMs = movePx / dtMs
                                    prevRawX = rawPos.x
                                    prevRawY = rawPos.y
                                    prevTimeMs = change.uptimeMillis

                                    val alphaConst = 1f - constantFactor * 0.88f
                                    val alphaFast = if (fastFactor > 0f) {
                                        1f / (1f + fastFactor * (speedPxPerMs * 2.4f))
                                    } else {
                                        1f
                                    }
                                    val alpha = (alphaConst * alphaFast).coerceIn(0.05f, 1f)
                                    smoothX += (rawPos.x - smoothX) * alpha
                                    smoothY += (rawPos.y - smoothY) * alpha
                                    Offset(smoothX, smoothY)
                                }
                                else -> rawPos
                            }

                            cursorPos = effectivePos
                            val nextPt = DrawingPoint(
                                x = (effectivePos.x / w).coerceIn(-0.05f, 1.05f),
                                y = (effectivePos.y / h).coerceIn(-0.05f, 1.05f),
                                pressure = change.pressure.takeIf { it > 0f } ?: 1f,
                                timestampMs = change.uptimeMillis
                            )
                            if (!isEraser && st.brushType.isDragShape) {
                                activeStroke = activeStroke?.copy(points = listOf(startPt, nextPt))
                            } else {
                                val last = pts.last()
                                if (hypot((nextPt.x - last.x) * w, (nextPt.y - last.y) * h) >= 1.2f) {
                                    pts.add(nextPt)
                                    activeStroke = activeStroke?.copy(points = pts.toList())
                                }
                            }
                        }
                    }
                }
                .testTag("drawing_canvas_overlay")
        ) {
            drawIntoCanvas { canvas ->
                DrawingCanvasEngine.drawDrawingLayer(
                    canvas = canvas.nativeCanvas,
                    width = size.width,
                    height = size.height,
                    data = drawingState.draftData,
                    activeStroke = activeStroke,
                    maskStrokes = drawingState.maskStrokes,
                    activeMaskStroke = activeMaskStroke,
                    density = density
                )
            }

            // Live red ruler overlay (Straight parallel, Circular, Elliptical, or Radial)
            if (drawingState.ruler.type != DrawingRulerType.OFF) {
                DrawingRulerEngine.run { drawRulerOverlay(drawingState.ruler) }
            }

            // Live brush / eraser / eyedropper ring cursor
            cursorPos?.let { pos ->
                if (drawingState.isEyedropperActive) {
                    drawCircle(Color.White, radius = 16.dp.toPx(), center = pos, style = Stroke(2.5.dp.toPx()))
                    drawCircle(Color.Black.copy(alpha = 0.6f), radius = 18.dp.toPx(), center = pos, style = Stroke(1.dp.toPx()))
                } else {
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
