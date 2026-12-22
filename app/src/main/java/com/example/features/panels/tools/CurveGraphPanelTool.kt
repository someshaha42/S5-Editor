package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BezierControlPoint
import com.example.core.model.BounceCurveData
import com.example.core.model.GraphEditorState
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LineCurveData
import com.example.core.model.PresetStyleCurveData
import com.example.core.model.StepCurveData
import com.example.core.service.BezierCurveService
import com.example.core.service.KeyframeGraphService
import com.example.ui.theme.InterFont
import kotlin.math.hypot
import kotlin.math.roundToInt

private val ValueGraphOuterBg = Color(0xFF141820)
private val ValueGraphCardBg = Color(0xFF1A1E26)
private val ValueGraphGridLine = Color(0x16FFFFFF)
private val ValueGraphRed = Color(0xFFFF2A1A)
private val ValueGraphWhite = Color(0xFFF3F5F8)

/**
 * Unified Keyframe "Value Graph" Option Panel:
 * - Crisp white-bordered rounded grid box with bold white "Value Graph" label inside top-left
 * - Bold vertical white slider bar (playheadX) for adding/removing custom keyframe points via header O+ / O-
 * - Bold red curve (#FF2A1A), solid red endpoint dots, solid red tangent arms
 * - Draggable red circular handles with 4 diagonal red mini-arrows (↗ ↖ ↘ ↙)
 * - Centered bottom row of 4 rounded-square mode buttons (Line / Bezier / Bounce / Step)
 * - In Line mode, both large red endpoints strictly slide around the white rounded border and never enter the middle.
 * - Every tab switch and handle drag applies LIVE to the active keyframe segment.
 */
@Composable
fun CurveGraphPanelBody(
    state: GraphEditorState,
    onSelectTab: (KeyframeGraphTab) -> Unit,
    onUpdateBezierHandles: (BezierControlPoint, BezierControlPoint) -> Unit,
    onUpdateBounce: (BounceCurveData) -> Unit,
    onUpdateStep: (StepCurveData) -> Unit,
    onUpdateLine: (LineCurveData) -> Unit = {},
    onUpdatePresetStyle: (KeyframeGraphTab, BezierControlPoint) -> Unit = { _, _ -> },
    onUpdatePlayheadX: (Float) -> Unit = {},
    onMoveCustomPoint: (String, Float, Float) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val latestState by rememberUpdatedState(state)
    val latestUpdateBezier by rememberUpdatedState(onUpdateBezierHandles)
    val latestUpdateBounce by rememberUpdatedState(onUpdateBounce)
    val latestUpdateStep by rememberUpdatedState(onUpdateStep)
    val latestUpdateLine by rememberUpdatedState(onUpdateLine)
    val latestUpdatePresetStyle by rememberUpdatedState(onUpdatePresetStyle)
    val latestUpdatePlayhead by rememberUpdatedState(onUpdatePlayheadX)
    val latestMoveCustomPoint by rememberUpdatedState(onMoveCustomPoint)

    // 0 = none, 1 = primary/p1/stepCount, 2 = secondary/p2/ramp, 3 = playhead slider, 4 = custom point
    var activeHandle by remember(state.activeTab) { mutableIntStateOf(0) }
    var activeCustomPointId by remember(state.activeTab) { mutableStateOf<String?>(null) }
    var presetDragStartTouch by remember(state.activeTab) { mutableStateOf(Offset.Zero) }
    var presetDragStartHandle by remember(state.activeTab) { mutableStateOf(Offset.Zero) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ValueGraphOuterBg)
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
    ) {
        // Interactive Value Graph Box (extra outer pad allows handles & diagonal arrows to sit cleanly on the border)
        Box(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .weight(1f, fill = true)
                .heightIn(min = 136.dp, max = 212.dp)
                .systemGestureExclusion()
                .pointerInput(state.activeTab) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val padX = 20.dp.toPx()
                            val padY = 18.dp.toPx()
                            val w = (size.width - padX * 2f).coerceAtLeast(1f)
                            val h = (size.height - padY * 2f).coerceAtLeast(1f)
                            val st = latestState
                            val customHitPx = 26.dp.toPx()
                            val sliderThumbHitPx = 26.dp.toPx()
                            val handleHitPx = 30.dp.toPx()
                            val supportsSliderAndPoints = st.activeTab.supportsSliderAndKeypoints
                            val tabPoints = st.activePoints
                            val sliderPx = padX + st.activePlayheadX.coerceIn(0f, 1f) * w
                            val sliderThumbCenter = Offset(sliderPx, padY + h)
                            val dSlider = if (supportsSliderAndPoints) {
                                hypot(startOffset.x - sliderThumbCenter.x, startOffset.y - sliderThumbCenter.y)
                            } else {
                                Float.POSITIVE_INFINITY
                            }

                            // Priority 1: Hit-test any custom control point belonging strictly to THIS tab
                            val hitCustom = if (supportsSliderAndPoints) {
                                tabPoints
                                    .map { pt ->
                                        val px = padX + pt.x * w
                                        val py = padY + (1f - pt.y) * h
                                        pt to hypot(startOffset.x - px, startOffset.y - py)
                                    }
                                    .minByOrNull { it.second }
                                    ?.takeIf { it.second <= customHitPx }
                            } else {
                                null
                            }

                            if (hitCustom != null) {
                                activeHandle = 4
                                activeCustomPointId = hitCustom.first.id
                                latestUpdatePlayhead(hitCustom.first.x)
                                return@detectDragGestures
                            }

                            activeCustomPointId = null

                            // Red points and white slider thumb ONLY respond when touched directly;
                            // tapping or dragging empty graph/border areas never jumps any red point.
                            when (st.activeTab) {
                                KeyframeGraphTab.LINE -> {
                                    val cornerPx = 12.dp.toPx()
                                    val cornerRx = (cornerPx / w).coerceIn(0f, 0.45f)
                                    val cornerRy = (cornerPx / h).coerceIn(0f, 0.45f)
                                    val safeLine = KeyframeGraphService.sanitizeLine(st.draftLine, cornerRx, cornerRy)
                                    val p1 = Offset(
                                        padX + safeLine.point1.x * w,
                                        padY + (1f - safeLine.point1.y) * h
                                    )
                                    val p2 = Offset(
                                        padX + safeLine.point2.x * w,
                                        padY + (1f - safeLine.point2.y) * h
                                    )
                                    val d1 = hypot(startOffset.x - p1.x, startOffset.y - p1.y)
                                    val d2 = hypot(startOffset.x - p2.x, startOffset.y - p2.y)
                                    activeHandle = when {
                                        dSlider <= sliderThumbHitPx && dSlider <= d1 && dSlider <= d2 -> 3
                                        d1 <= d2 && d1 <= handleHitPx -> 1
                                        d2 < d1 && d2 <= handleHitPx -> 2
                                        else -> 0
                                    }
                                }
                                KeyframeGraphTab.BEZIER -> {
                                    val p1 = Offset(
                                        padX + st.draftCurve.controlPoint1.x * w,
                                        padY + (1f - st.draftCurve.controlPoint1.y) * h
                                    )
                                    val p2 = Offset(
                                        padX + st.draftCurve.controlPoint2.x * w,
                                        padY + (1f - st.draftCurve.controlPoint2.y) * h
                                    )
                                    val d1 = hypot(startOffset.x - p1.x, startOffset.y - p1.y)
                                    val d2 = hypot(startOffset.x - p2.x, startOffset.y - p2.y)
                                    activeHandle = when {
                                        dSlider <= sliderThumbHitPx && dSlider <= d1 && dSlider <= d2 -> 3
                                        d1 <= d2 && d1 <= handleHitPx -> 1
                                        d2 < d1 && d2 <= handleHitPx -> 2
                                        else -> 0
                                    }
                                }
                                KeyframeGraphTab.BOUNCE -> {
                                    val safeBounce = KeyframeGraphService.sanitizeBounce(st.draftBounce)
                                    val hPos = Offset(
                                        padX + safeBounce.handleX * w,
                                        padY + (1f - safeBounce.handleY) * h
                                    )
                                    val d = hypot(startOffset.x - hPos.x, startOffset.y - hPos.y)
                                    activeHandle = when {
                                        dSlider <= sliderThumbHitPx && dSlider <= d -> 3
                                        d <= handleHitPx -> 1
                                        else -> 0
                                    }
                                }
                                KeyframeGraphTab.STEP -> {
                                    val safeStep = KeyframeGraphService.sanitizeStep(st.draftStep)
                                    val stepX = (1f / safeStep.stepCount.toFloat()).coerceIn(0.05f, 1f)
                                    val h1Pos = Offset(padX + stepX * w, padY + h)
                                    val h2XNorm = (stepX + safeStep.rampSmoothness * (1f - stepX)).coerceIn(0f, 1f)
                                    val h2Pos = Offset(
                                        padX + h2XNorm * w,
                                        padY + (1f - safeStep.strength.coerceIn(0.08f, 1f)) * h
                                    )
                                    val d1 = hypot(startOffset.x - h1Pos.x, startOffset.y - h1Pos.y)
                                    val d2 = hypot(startOffset.x - h2Pos.x, startOffset.y - h2Pos.y)
                                    activeHandle = when {
                                        dSlider <= sliderThumbHitPx && dSlider <= d1 && dSlider <= d2 -> 3
                                        d1 <= d2 && d1 <= handleHitPx -> 1
                                        d2 < d1 && d2 <= handleHitPx -> 2
                                        else -> 0
                                    }
                                }
                                else -> {
                                    val rawHandle = st.presetHandleForTab(st.activeTab)
                                    val safePreset = KeyframeGraphService.sanitizePresetStyleCurve(
                                        PresetStyleCurveData(st.activeTab, rawHandle.x, rawHandle.y)
                                    )
                                    val (minY, maxY) = KeyframeGraphService.visualYRange(st.activeTab)
                                    val spanY = (maxY - minY).coerceAtLeast(1e-6)
                                    val fracY = ((safePreset.handleY.toDouble() - minY) / spanY)
                                        .toFloat()
                                        .coerceIn(0f, 1f)
                                    val hPos = Offset(padX + safePreset.handleX * w, padY + (1f - fracY) * h)
                                    val d = hypot(startOffset.x - hPos.x, startOffset.y - hPos.y)
                                    if (d <= handleHitPx) {
                                        activeHandle = 1
                                        presetDragStartTouch = startOffset
                                        presetDragStartHandle = Offset(safePreset.handleX, fracY)
                                    } else {
                                        activeHandle = 0
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            activeHandle = 0
                            activeCustomPointId = null
                        },
                        onDragCancel = {
                            activeHandle = 0
                            activeCustomPointId = null
                        }
                    ) { change, _ ->
                        change.consume()
                        if (activeHandle == 0) return@detectDragGestures

                        val padX = 20.dp.toPx()
                        val padY = 18.dp.toPx()
                        val w = (size.width - padX * 2f).coerceAtLeast(1f)
                        val h = (size.height - padY * 2f).coerceAtLeast(1f)
                        val rawNx = (change.position.x - padX) / w
                        val rawNy = 1f - (change.position.y - padY) / h
                        val nx = rawNx.coerceIn(0f, 1f)
                        val ny = rawNy.coerceIn(0f, 1f)
                        val st = latestState

                        // Dragging the bottom white circular thumb point for the vertical white slider
                        if (activeHandle == 3) {
                            latestUpdatePlayhead(nx)
                            return@detectDragGestures
                        }

                        // Dragging an added custom control point
                        if (activeHandle == 4) {
                            val ptId = activeCustomPointId ?: return@detectDragGestures
                            latestMoveCustomPoint(ptId, nx, ny)
                            return@detectDragGestures
                        }

                        when (st.activeTab) {
                            KeyframeGraphTab.LINE -> {
                                val cornerPx = 12.dp.toPx()
                                val cornerRx = (cornerPx / w).coerceIn(0f, 0.45f)
                                val cornerRy = (cornerPx / h).coerceIn(0f, 0.45f)
                                val borderPt = KeyframeGraphService.projectToRoundedRectPerimeter(
                                    x = rawNx,
                                    y = rawNy,
                                    cornerRx = cornerRx,
                                    cornerRy = cornerRy
                                )
                                val current = KeyframeGraphService.sanitizeLine(st.draftLine, cornerRx, cornerRy)
                                if (activeHandle == 1) {
                                    latestUpdateLine(current.copy(point1 = borderPt))
                                } else if (activeHandle == 2) {
                                    latestUpdateLine(current.copy(point2 = borderPt))
                                }
                            }
                            KeyframeGraphTab.BEZIER -> {
                                val updatedPt = BezierControlPoint(nx, ny)
                                if (activeHandle == 1) {
                                    latestUpdateBezier(updatedPt, st.draftCurve.controlPoint2)
                                } else if (activeHandle == 2) {
                                    latestUpdateBezier(st.draftCurve.controlPoint1, updatedPt)
                                }
                            }
                            KeyframeGraphTab.BOUNCE -> {
                                if (activeHandle == 1) {
                                    val bx = nx.coerceIn(KeyframeGraphService.MIN_BOUNCE_X, KeyframeGraphService.MAX_BOUNCE_X)
                                    latestUpdateBounce(BounceCurveData(handleX = bx, handleY = ny))
                                }
                            }
                            KeyframeGraphTab.STEP -> {
                                val currentStep = KeyframeGraphService.sanitizeStep(st.draftStep)
                                if (activeHandle == 1) {
                                    val safeX = nx.coerceIn(0.05f, 1f)
                                    val newCount = (1f / safeX)
                                        .roundToInt()
                                        .coerceIn(KeyframeGraphService.MIN_STEP_COUNT, KeyframeGraphService.MAX_STEP_COUNT)
                                    latestUpdateStep(currentStep.copy(stepCount = newCount))
                                } else if (activeHandle == 2) {
                                    val stepX = (1f / currentStep.stepCount.toFloat()).coerceIn(0.05f, 1f)
                                    val denom = (1f - stepX).coerceAtLeast(0.05f)
                                    val smoothness = ((nx - stepX) / denom).coerceIn(0f, 1f)
                                    val strength = ny.coerceIn(0f, 1f)
                                    latestUpdateStep(
                                        currentStep.copy(
                                            rampSmoothness = smoothness,
                                            strength = strength
                                        )
                                    )
                                }
                            }
                            else -> {
                                if (activeHandle == 1) {
                                    val deltaNx = (change.position.x - presetDragStartTouch.x) / w
                                    val deltaNy = -(change.position.y - presetDragStartTouch.y) / h
                                    val targetNx = (presetDragStartHandle.x + deltaNx).coerceIn(0f, 1f)
                                    val targetFracY = (presetDragStartHandle.y + deltaNy).coerceIn(0f, 1f)
                                    val (minY, maxY) = KeyframeGraphService.visualYRange(st.activeTab)
                                    val progressY = (minY + targetFracY.toDouble() * (maxY - minY)).toFloat()
                                    latestUpdatePresetStyle(st.activeTab, BezierControlPoint(targetNx, progressY))
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("keyframe_graph_canvas")
            ) {
                val padX = 20.dp.toPx()
                val padY = 18.dp.toPx()
                val w = (size.width - padX * 2f).coerceAtLeast(1f)
                val h = (size.height - padY * 2f).coerceAtLeast(1f)
                val cornerPx = 12.dp.toPx()
                val origin = Offset(padX, padY + h)
                val endPt = Offset(padX + w, padY)

                // Dark inner graph card background
                drawRoundRect(
                    color = ValueGraphCardBg,
                    topLeft = Offset(padX, padY),
                    size = Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx)
                )

                // Subtle uniform grid inside the rounded border
                val gridPath = Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            left = padX,
                            top = padY,
                            right = padX + w,
                            bottom = padY + h,
                            radiusX = cornerPx,
                            radiusY = cornerPx
                        )
                    )
                }
                clipPath(gridPath) {
                    val cols = 12
                    val rows = 7
                    val gridStroke = 0.9.dp.toPx()
                    for (i in 1 until cols) {
                        val x = padX + (w * i / cols.toFloat())
                        drawLine(ValueGraphGridLine, Offset(x, padY), Offset(x, padY + h), gridStroke)
                    }
                    for (j in 1 until rows) {
                        val y = padY + (h * j / rows.toFloat())
                        drawLine(ValueGraphGridLine, Offset(padX, y), Offset(padX + w, y), gridStroke)
                    }
                    if (!state.activeTab.supportsSliderAndKeypoints) {
                        val (minY, maxY) = KeyframeGraphService.visualYRange(state.activeTab)
                        val spanY = (maxY - minY).coerceAtLeast(1e-6)
                        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        if (minY < -0.02) {
                            val yZeroFrac = ((0.0 - minY) / spanY).toFloat().coerceIn(0f, 1f)
                            val yZeroPx = padY + (1f - yZeroFrac) * h
                            drawLine(
                                color = Color.White.copy(alpha = 0.24f),
                                start = Offset(padX, yZeroPx),
                                end = Offset(padX + w, yZeroPx),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dash
                            )
                        }
                        if (maxY > 1.02) {
                            val yOneFrac = ((1.0 - minY) / spanY).toFloat().coerceIn(0f, 1f)
                            val yOnePx = padY + (1f - yOneFrac) * h
                            drawLine(
                                color = Color.White.copy(alpha = 0.24f),
                                start = Offset(padX, yOnePx),
                                end = Offset(padX + w, yOnePx),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dash
                            )
                        }
                    }
                }

                // Crisp white rounded outer border
                drawRoundRect(
                    color = ValueGraphWhite,
                    topLeft = Offset(padX, padY),
                    size = Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = 2.6.dp.toPx())
                )

                val supportsSliderAndPoints = state.activeTab.supportsSliderAndKeypoints
                val tabPlayheadX = state.activePlayheadX.coerceIn(0f, 1f)
                val tabPoints = state.activePoints
                val sliderPx = padX + tabPlayheadX * w
                if (supportsSliderAndPoints) {
                    // Bold vertical white slider bar (controlled strictly via its bottom circular white point)
                    drawLine(
                        color = Color.White,
                        start = Offset(sliderPx, padY + 3.dp.toPx()),
                        end = Offset(sliderPx, padY + h),
                        strokeWidth = 3.8.dp.toPx(),
                        cap = StrokeCap.Butt
                    )
                }

                // Build & draw active curve in bold red
                val curvePath = Path()
                when (state.activeTab) {
                    KeyframeGraphTab.LINE -> {
                        val cornerRx = (cornerPx / w).coerceIn(0f, 0.45f)
                        val cornerRy = (cornerPx / h).coerceIn(0f, 0.45f)
                        val safeLine = KeyframeGraphService.sanitizeLine(state.draftLine, cornerRx, cornerRy)
                        val p1 = Offset(padX + safeLine.point1.x * w, padY + (1f - safeLine.point1.y) * h)
                        val p2 = Offset(padX + safeLine.point2.x * w, padY + (1f - safeLine.point2.y) * h)

                        if (state.linePoints.isNotEmpty()) {
                            val steps = 120
                            for (i in 0..steps) {
                                val t = i.toDouble() / steps.toDouble()
                                val yVal = KeyframeGraphService.evaluateCustomPointsDouble(
                                    normalizedTime = t,
                                    startX = safeLine.point1.x.toDouble(),
                                    startY = safeLine.point1.y.toDouble(),
                                    endX = safeLine.point2.x.toDouble(),
                                    endY = safeLine.point2.y.toDouble(),
                                    customPoints = state.linePoints
                                ).toFloat()
                                val cx = padX + t.toFloat() * w
                                val cy = padY + (1f - yVal) * h
                                if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                            }
                            drawPath(
                                curvePath,
                                color = ValueGraphRed,
                                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        } else {
                            // Direct bold red line connecting the 2 border-constrained endpoints
                            drawLine(
                                color = ValueGraphRed,
                                start = p1,
                                end = p2,
                                strokeWidth = 5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Large solid red endpoint circles sitting strictly on the white rounded border
                        val ep1Radius = if (activeHandle == 1) 14.dp.toPx() else 12.5.dp.toPx()
                        val ep2Radius = if (activeHandle == 2) 14.dp.toPx() else 12.5.dp.toPx()
                        if (activeHandle == 1) {
                            drawCircle(ValueGraphRed.copy(alpha = 0.28f), radius = 22.dp.toPx(), center = p1)
                        }
                        if (activeHandle == 2) {
                            drawCircle(ValueGraphRed.copy(alpha = 0.28f), radius = 22.dp.toPx(), center = p2)
                        }
                        drawCircle(Color(0x66000000), radius = ep1Radius + 1.2.dp.toPx(), center = p1)
                        drawCircle(ValueGraphRed, radius = ep1Radius, center = p1)
                        drawCircle(Color(0x66000000), radius = ep2Radius + 1.2.dp.toPx(), center = p2)
                        drawCircle(ValueGraphRed, radius = ep2Radius, center = p2)
                    }

                    KeyframeGraphTab.BEZIER -> {
                        val valid = BezierCurveService.validateCurve(state.draftCurve)
                        val steps = 110
                        for (i in 0..steps) {
                            val t = i.toDouble() / steps.toDouble()
                            val yVal = KeyframeGraphService.evaluateWithOffsetPointsDouble(
                                normalizedTime = t,
                                points = state.bezierPoints
                            ) { u ->
                                BezierCurveService.evaluateDouble(u, valid).progress
                            }.toFloat()
                            val cx = padX + t.toFloat() * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                        }

                        val p1 = Offset(padX + valid.controlPoint1.x * w, padY + (1f - valid.controlPoint1.y) * h)
                        val p2 = Offset(padX + valid.controlPoint2.x * w, padY + (1f - valid.controlPoint2.y) * h)

                        // RESTORED ORIGINAL: solid red tangent arms ALWAYS visible
                        drawLine(ValueGraphRed, origin, p1, strokeWidth = 3.6.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(ValueGraphRed, endPt, p2, strokeWidth = 3.6.dp.toPx(), cap = StrokeCap.Round)

                        // Bold red S-curve (smoothly modulated only if BEZIER has its own custom points)
                        drawPath(
                            curvePath,
                            color = ValueGraphRed,
                            style = Stroke(width = 3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        // Solid red endpoint circles
                        drawCircle(ValueGraphRed, radius = 8.dp.toPx(), center = origin)
                        drawCircle(ValueGraphRed, radius = 8.dp.toPx(), center = endPt)

                        // RESTORED ORIGINAL: draggable red handles with 4 diagonal red mini-arrows ALWAYS visible
                        drawFourWayArrowHandle(center = p1, isActive = activeHandle == 1, color = ValueGraphRed)
                        drawFourWayArrowHandle(center = p2, isActive = activeHandle == 2, color = ValueGraphRed)
                    }

                    KeyframeGraphTab.BOUNCE -> {
                        val safeBounce = KeyframeGraphService.sanitizeBounce(state.draftBounce)
                        val steps = maxOf(180, ((1f / safeBounce.handleX) * 20f).toInt()).coerceAtMost(460)
                        for (i in 0..steps) {
                            val t = i.toDouble() / steps.toDouble()
                            val yVal = KeyframeGraphService.evaluateWithOffsetPointsDouble(
                                normalizedTime = t,
                                points = state.bouncePoints
                            ) { u ->
                                KeyframeGraphService.evaluateBounceDouble(u, safeBounce)
                            }.toFloat()
                            val cx = padX + t.toFloat() * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                        }

                        drawPath(
                            curvePath,
                            color = ValueGraphRed,
                            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        drawCircle(ValueGraphRed, radius = 7.5.dp.toPx(), center = origin)
                        drawCircle(ValueGraphRed, radius = 7.5.dp.toPx(), center = endPt)

                        val handlePos = Offset(
                            padX + safeBounce.handleX * w,
                            padY + (1f - safeBounce.handleY) * h
                        )
                        drawFourWayArrowHandle(center = handlePos, isActive = activeHandle == 1, color = ValueGraphRed)
                    }

                    KeyframeGraphTab.STEP -> {
                        val safeStep = KeyframeGraphService.sanitizeStep(state.draftStep)
                        val steps = maxOf(180, safeStep.stepCount * 24).coerceAtMost(420)
                        for (i in 0..steps) {
                            val t = i.toDouble() / steps.toDouble()
                            val yVal = KeyframeGraphService.evaluateWithOffsetPointsDouble(
                                normalizedTime = t,
                                points = state.stepPoints
                            ) { u ->
                                KeyframeGraphService.evaluateStepDouble(u, safeStep)
                            }.toFloat()
                            val cx = padX + t.toFloat() * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                        }

                        val stepX = (1f / safeStep.stepCount.toFloat()).coerceIn(0.05f, 1f)
                        val h1Pos = Offset(padX + stepX * w, padY + h)
                        val h2XNorm = (stepX + safeStep.rampSmoothness * (1f - stepX)).coerceIn(0f, 1f)
                        val h2Pos = Offset(
                            padX + h2XNorm * w,
                            padY + (1f - safeStep.strength.coerceIn(0.08f, 1f)) * h
                        )

                        drawLine(
                            color = ValueGraphRed,
                            start = h1Pos,
                            end = h2Pos,
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        drawPath(
                            curvePath,
                            color = ValueGraphRed,
                            style = Stroke(width = 3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        drawCircle(ValueGraphRed, radius = 7.5.dp.toPx(), center = origin)
                        drawCircle(ValueGraphRed, radius = 7.5.dp.toPx(), center = endPt)

                        drawFourWayArrowHandle(center = h1Pos, isActive = activeHandle == 1, color = ValueGraphRed)
                        drawFourWayArrowHandle(center = h2Pos, isActive = activeHandle == 2, color = ValueGraphRed)
                    }

                    else -> {
                        val rawHandle = state.presetHandleForTab(state.activeTab)
                        val safePreset = KeyframeGraphService.sanitizePresetStyleCurve(
                            PresetStyleCurveData(state.activeTab, rawHandle.x, rawHandle.y)
                        )
                        val (minY, maxY) = KeyframeGraphService.visualYRange(state.activeTab)
                        val spanY = (maxY - minY).coerceAtLeast(1e-6)
                        fun mapY(progressY: Double): Float {
                            val frac = ((progressY - minY) / spanY).toFloat().coerceIn(-0.08f, 1.08f)
                            return padY + (1f - frac) * h
                        }

                        val steps = 180
                        for (i in 0..steps) {
                            val t = i.toDouble() / steps.toDouble()
                            val yVal = KeyframeGraphService.evaluatePresetStyleDouble(t, safePreset)
                            val cx = padX + t.toFloat() * w
                            val cy = mapY(yVal)
                            if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                        }

                        drawPath(
                            curvePath,
                            color = ValueGraphRed,
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        val startCenter = Offset(padX, mapY(0.0))
                        val endCenter = Offset(padX + w, mapY(1.0))
                        drawCircle(ValueGraphRed, radius = 7.5.dp.toPx(), center = startCenter)
                        drawCircle(ValueGraphRed, radius = 7.5.dp.toPx(), center = endCenter)

                        val handlePos = Offset(
                            padX + safePreset.handleX * w,
                            mapY(safePreset.handleY.toDouble())
                        )
                        val isActiveHandle = activeHandle == 1
                        val handleRadius = if (isActiveHandle) 11.dp.toPx() else 9.5.dp.toPx()
                        if (isActiveHandle) {
                            drawCircle(
                                color = ValueGraphRed.copy(alpha = 0.28f),
                                radius = 20.dp.toPx(),
                                center = handlePos
                            )
                        }
                        drawCircle(
                            color = Color(0x88000000),
                            radius = handleRadius + 1.5.dp.toPx(),
                            center = handlePos
                        )
                        drawCircle(
                            color = ValueGraphRed,
                            radius = handleRadius,
                            center = handlePos
                        )
                        drawCircle(
                            color = ValueGraphWhite.copy(alpha = 0.92f),
                            radius = handleRadius,
                            center = handlePos,
                            style = Stroke(width = if (isActiveHandle) 2.2.dp.toPx() else 1.6.dp.toPx())
                        )
                    }
                }

                if (supportsSliderAndPoints) {
                    // Draw ONLY the active tab's own custom keyframe control points (never shared across tabs)
                    val activeSelectedId = state.activeSelectedPointId
                    tabPoints.forEach { pt ->
                        val center = Offset(padX + pt.x * w, padY + (1f - pt.y) * h)
                        val isSelected = pt.id == activeSelectedId || pt.id == activeCustomPointId
                        if (isSelected) {
                            drawCircle(ValueGraphRed.copy(alpha = 0.28f), radius = 16.dp.toPx(), center = center)
                        }
                        drawCircle(Color(0x88000000), radius = 8.5.dp.toPx(), center = center)
                        drawCircle(ValueGraphRed, radius = 7.2.dp.toPx(), center = center)
                        drawCircle(
                            color = Color.White,
                            radius = 7.2.dp.toPx(),
                            center = center,
                            style = Stroke(width = if (isSelected) 2.2.dp.toPx() else 1.6.dp.toPx())
                        )
                    }

                    // Bottom white circular thumb point along the flat bottom border — the ONLY drag handle for the white slider
                    val sliderThumbCenter = Offset(sliderPx, padY + h)
                    val isSliderActive = activeHandle == 3
                    val thumbRadius = if (isSliderActive) 10.dp.toPx() else 8.6.dp.toPx()
                    if (isSliderActive) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.26f),
                            radius = 18.dp.toPx(),
                            center = sliderThumbCenter
                        )
                    }
                    drawCircle(
                        color = Color(0xBB0D1017),
                        radius = thumbRadius + 1.8.dp.toPx(),
                        center = sliderThumbCenter
                    )
                    drawCircle(
                        color = Color.White,
                        radius = thumbRadius,
                        center = sliderThumbCenter
                    )
                }
            }

            // Bold white "Value Graph" label positioned inside top-left of the grid box
            Text(
                text = "Value\nGraph",
                color = ValueGraphWhite,
                fontFamily = InterFont,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 19.sp,
                lineHeight = 20.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 34.dp, top = 28.dp)
            )

            if (state.segment == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 30.dp, top = 26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xBB141820))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Add 2+ keyframes",
                        color = ValueGraphWhite.copy(alpha = 0.85f),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp
                    )
                }
            }
        }

        // Horizontally scrollable bottom row of rounded-square graph style buttons (~5 visible at a time)
        val tabListState = rememberLazyListState()
        LaunchedEffect(state.activeTab) {
            val idx = KeyframeGraphTab.entries.indexOf(state.activeTab).coerceAtLeast(0)
            val visible = tabListState.layoutInfo.visibleItemsInfo
            if (visible.none { it.index == idx }) {
                tabListState.animateScrollToItem((idx - 1).coerceAtLeast(0))
            }
        }
        LazyRow(
            state = tabListState,
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .testTag("keyframe_graph_tabs_row"),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(KeyframeGraphTab.entries, key = { it.name }) { tab ->
                GraphStyleTabButton(
                    tab = tab,
                    isSelected = state.activeTab == tab,
                    onClick = { onSelectTab(tab) }
                )
            }
        }
    }
}

/**
 * Draws the reference red circular draggable handle surrounded by 4 diagonal red mini-arrows.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFourWayArrowHandle(
    center: Offset,
    isActive: Boolean,
    color: Color
) {
    val circleR = if (isActive) 10.dp.toPx() else 8.8.dp.toPx()
    val shaftStart = circleR - 1.dp.toPx()
    val shaftEnd = if (isActive) 18.5.dp.toPx() else 16.5.dp.toPx()
    val headLen = 4.2.dp.toPx()
    val shaftStroke = 2.dp.toPx()

    if (isActive) {
        drawCircle(color.copy(alpha = 0.24f), radius = 23.dp.toPx(), center = center)
    }

    // 4 diagonal mini-arrows: ↗ (-45°), ↘ (45°), ↙ (135°), ↖ (225°)
    val angles = listOf(-45.0, 45.0, 135.0, 225.0)
    angles.forEach { deg ->
        val rad = Math.toRadians(deg)
        val dx = kotlin.math.cos(rad).toFloat()
        val dy = kotlin.math.sin(rad).toFloat()
        val start = Offset(center.x + dx * shaftStart, center.y + dy * shaftStart)
        val tip = Offset(center.x + dx * shaftEnd, center.y + dy * shaftEnd)
        drawLine(color, start, tip, strokeWidth = shaftStroke, cap = StrokeCap.Round)

        val leftRad = Math.toRadians(deg + 145.0)
        val rightRad = Math.toRadians(deg - 145.0)
        val wingL = Offset(
            tip.x + kotlin.math.cos(leftRad).toFloat() * headLen,
            tip.y + kotlin.math.sin(leftRad).toFloat() * headLen
        )
        val wingR = Offset(
            tip.x + kotlin.math.cos(rightRad).toFloat() * headLen,
            tip.y + kotlin.math.sin(rightRad).toFloat() * headLen
        )
        drawLine(color, tip, wingL, strokeWidth = shaftStroke, cap = StrokeCap.Round)
        drawLine(color, tip, wingR, strokeWidth = shaftStroke, cap = StrokeCap.Round)
    }

    // Solid center circle
    drawCircle(Color(0x66000000), radius = circleR + 1.2.dp.toPx(), center = center)
    drawCircle(color, radius = circleR, center = center)
}

@Composable
private fun GraphStyleTabButton(
    tab: KeyframeGraphTab,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = if (isSelected) ValueGraphRed else ValueGraphWhite
    val borderWidth = if (isSelected) 2.2.dp else 1.8.dp

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .width(52.dp)
            .heightIn(min = 46.dp, max = 46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF181C24))
            .border(borderWidth, accentColor, RoundedCornerShape(12.dp))
            .semantics {
                contentDescription = "${tab.label} graph style"
                selected = isSelected
            }
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag("keyframe_graph_tab_${tab.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(30.dp)) {
            val w = size.width
            val h = size.height
            val pad = 3.dp.toPx()
            val gw = w - pad * 2f
            val gh = h - pad * 2f

            when (tab) {
                KeyframeGraphTab.LINE -> {
                    // Horizontal red line with 2 circular endpoints touching left & right borders
                    val cy = h * 0.5f
                    val leftX = 1.dp.toPx()
                    val rightX = w - 1.dp.toPx()
                    drawLine(
                        color = ValueGraphRed,
                        start = Offset(leftX, cy),
                        end = Offset(rightX, cy),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(ValueGraphRed, radius = 3.6.dp.toPx(), center = Offset(leftX + 1.5.dp.toPx(), cy))
                    drawCircle(ValueGraphRed, radius = 3.6.dp.toPx(), center = Offset(rightX - 1.5.dp.toPx(), cy))
                }

                KeyframeGraphTab.BEZIER -> {
                    // S-curve with tangent stubs & filled endpoint circles
                    val path = Path().apply {
                        moveTo(pad + gw * 0.08f, pad + gh * 0.86f)
                        cubicTo(
                            pad + gw * 0.48f, pad + gh * 0.84f,
                            pad + gw * 0.52f, pad + gh * 0.16f,
                            pad + gw * 0.92f, pad + gh * 0.14f
                        )
                    }
                    drawLine(
                        color = accentColor,
                        start = Offset(pad + gw * 0.08f, pad + gh * 0.86f),
                        end = Offset(pad + gw * 0.36f, pad + gh * 0.86f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = accentColor,
                        start = Offset(pad + gw * 0.92f, pad + gh * 0.14f),
                        end = Offset(pad + gw * 0.64f, pad + gh * 0.14f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawPath(
                        path = path,
                        color = accentColor,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawCircle(accentColor, radius = 3.dp.toPx(), center = Offset(pad + gw * 0.10f, pad + gh * 0.86f))
                    drawCircle(accentColor, radius = 3.dp.toPx(), center = Offset(pad + gw * 0.90f, pad + gh * 0.14f))
                }

                KeyframeGraphTab.BOUNCE -> {
                    // Ascending zigzag wave icon matching reference middle button
                    val zigPath = Path().apply {
                        moveTo(pad + gw * 0.04f, pad + gh * 0.84f)
                        lineTo(pad + gw * 0.18f, pad + gh * 0.42f)
                        lineTo(pad + gw * 0.32f, pad + gh * 0.74f)
                        lineTo(pad + gw * 0.48f, pad + gh * 0.34f)
                        lineTo(pad + gw * 0.62f, pad + gh * 0.64f)
                        lineTo(pad + gw * 0.78f, pad + gh * 0.24f)
                        lineTo(pad + gw * 0.92f, pad + gh * 0.50f)
                        lineTo(pad + gw * 0.98f, pad + gh * 0.18f)
                    }
                    drawPath(
                        path = zigPath,
                        color = accentColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                KeyframeGraphTab.STEP -> {
                    // Crisp staircase icon matching reference right button
                    val stepPath = Path().apply {
                        moveTo(pad + gw * 0.04f, pad + gh * 0.82f)
                        lineTo(pad + gw * 0.34f, pad + gh * 0.82f)
                        lineTo(pad + gw * 0.34f, pad + gh * 0.50f)
                        lineTo(pad + gw * 0.66f, pad + gh * 0.50f)
                        lineTo(pad + gw * 0.66f, pad + gh * 0.18f)
                        lineTo(pad + gw * 0.96f, pad + gh * 0.18f)
                    }
                    drawPath(
                        path = stepPath,
                        color = accentColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                else -> {
                    val defHandle = KeyframeGraphService.defaultPresetHandle(tab)
                    val presetData = PresetStyleCurveData(tab, defHandle.x, defHandle.y)
                    val (minY, maxY) = KeyframeGraphService.visualYRange(tab)
                    val spanY = (maxY - minY).coerceAtLeast(1e-6)
                    fun mapIconY(progressY: Double): Float {
                        val frac = ((progressY - minY) / spanY).toFloat().coerceIn(0f, 1f)
                        return pad + gh * (0.90f - frac * 0.80f)
                    }

                    val iconPath = Path()
                    val steps = 36
                    for (i in 0..steps) {
                        val t = i.toDouble() / steps.toDouble()
                        val y = KeyframeGraphService.evaluatePresetStyleDouble(t, presetData)
                        val px = pad + gw * (0.08f + t.toFloat() * 0.84f)
                        val py = mapIconY(y)
                        if (i == 0) iconPath.moveTo(px, py) else iconPath.lineTo(px, py)
                    }
                    drawPath(
                        path = iconPath,
                        color = accentColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(pad + gw * 0.08f, mapIconY(0.0))
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(pad + gw * 0.92f, mapIconY(1.0))
                    )
                }
            }
        }
    }
}

