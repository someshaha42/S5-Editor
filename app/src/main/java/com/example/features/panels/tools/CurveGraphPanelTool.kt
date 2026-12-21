package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.core.model.StepCurveData
import com.example.core.service.BezierCurveService
import com.example.core.service.KeyframeGraphService
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette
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
 * - Bold red curve (#FF2A1A), solid red endpoint dots, solid red tangent arms
 * - Draggable red circular handles with 4 diagonal red mini-arrows (↗ ↖ ↘ ↙)
 * - Centered bottom row of 3 rounded-square mode buttons (Bezier / Bounce / Step)
 * - Every tab switch and handle drag applies LIVE to the active keyframe segment.
 */
@Composable
fun CurveGraphPanelBody(
    state: GraphEditorState,
    onSelectTab: (KeyframeGraphTab) -> Unit,
    onUpdateBezierHandles: (BezierControlPoint, BezierControlPoint) -> Unit,
    onUpdateBounce: (BounceCurveData) -> Unit,
    onUpdateStep: (StepCurveData) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestState by rememberUpdatedState(state)
    val latestUpdateBezier by rememberUpdatedState(onUpdateBezierHandles)
    val latestUpdateBounce by rememberUpdatedState(onUpdateBounce)
    val latestUpdateStep by rememberUpdatedState(onUpdateStep)

    // 0 = none, 1 = primary/p1/stepCount, 2 = secondary/p2/ramp
    var activeHandle by remember(state.activeTab) { mutableIntStateOf(0) }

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

                            when (st.activeTab) {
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
                                    activeHandle = if (d1 <= d2) 1 else 2
                                }
                                KeyframeGraphTab.BOUNCE -> {
                                    activeHandle = 1
                                    val nx = ((startOffset.x - padX) / w)
                                        .coerceIn(KeyframeGraphService.MIN_BOUNCE_X, KeyframeGraphService.MAX_BOUNCE_X)
                                    val ny = (1f - (startOffset.y - padY) / h).coerceIn(0f, 1f)
                                    latestUpdateBounce(BounceCurveData(handleX = nx, handleY = ny))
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
                                    activeHandle = if (d1 <= d2) 1 else 2
                                }
                            }
                        },
                        onDragEnd = { activeHandle = 0 },
                        onDragCancel = { activeHandle = 0 }
                    ) { change, _ ->
                        change.consume()
                        val padX = 20.dp.toPx()
                        val padY = 18.dp.toPx()
                        val w = (size.width - padX * 2f).coerceAtLeast(1f)
                        val h = (size.height - padY * 2f).coerceAtLeast(1f)
                        val nx = ((change.position.x - padX) / w).coerceIn(0f, 1f)
                        val ny = (1f - (change.position.y - padY) / h).coerceIn(0f, 1f)
                        val st = latestState

                        when (st.activeTab) {
                            KeyframeGraphTab.BEZIER -> {
                                val updatedPt = BezierControlPoint(nx, ny)
                                if (activeHandle == 1) {
                                    latestUpdateBezier(updatedPt, st.draftCurve.controlPoint2)
                                } else if (activeHandle == 2) {
                                    latestUpdateBezier(st.draftCurve.controlPoint1, updatedPt)
                                }
                            }
                            KeyframeGraphTab.BOUNCE -> {
                                val bx = nx.coerceIn(KeyframeGraphService.MIN_BOUNCE_X, KeyframeGraphService.MAX_BOUNCE_X)
                                latestUpdateBounce(BounceCurveData(handleX = bx, handleY = ny))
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
                }

                // Crisp white rounded outer border
                drawRoundRect(
                    color = ValueGraphWhite,
                    topLeft = Offset(padX, padY),
                    size = Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = 2.6.dp.toPx())
                )

                // Optional playhead progress line within the keyframe segment
                val progressLineX = state.segmentProgress?.coerceIn(0f, 1f)
                if (progressLineX != null) {
                    val px = padX + progressLineX * w
                    drawLine(
                        color = Color.White.copy(alpha = 0.5f),
                        start = Offset(px, padY + 4.dp.toPx()),
                        end = Offset(px, padY + h - 4.dp.toPx()),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
                    )
                }

                // Build & draw active curve in bold red
                val curvePath = Path()
                when (state.activeTab) {
                    KeyframeGraphTab.BEZIER -> {
                        val valid = BezierCurveService.validateCurve(state.draftCurve)
                        val steps = 96
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val yVal = BezierCurveService.evaluate(t, valid).progress
                            val cx = padX + t * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                        }

                        val p1 = Offset(padX + valid.controlPoint1.x * w, padY + (1f - valid.controlPoint1.y) * h)
                        val p2 = Offset(padX + valid.controlPoint2.x * w, padY + (1f - valid.controlPoint2.y) * h)

                        // Solid red tangent arms
                        drawLine(ValueGraphRed, origin, p1, strokeWidth = 3.6.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(ValueGraphRed, endPt, p2, strokeWidth = 3.6.dp.toPx(), cap = StrokeCap.Round)

                        // Bold red S-curve
                        drawPath(
                            curvePath,
                            color = ValueGraphRed,
                            style = Stroke(width = 3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )

                        // Solid red endpoint circles
                        drawCircle(ValueGraphRed, radius = 8.dp.toPx(), center = origin)
                        drawCircle(ValueGraphRed, radius = 8.dp.toPx(), center = endPt)

                        // Draggable red handles with 4 diagonal red mini-arrows
                        drawFourWayArrowHandle(center = p1, isActive = activeHandle == 1, color = ValueGraphRed)
                        drawFourWayArrowHandle(center = p2, isActive = activeHandle == 2, color = ValueGraphRed)
                    }

                    KeyframeGraphTab.BOUNCE -> {
                        val safeBounce = KeyframeGraphService.sanitizeBounce(state.draftBounce)
                        val steps = maxOf(180, ((1f / safeBounce.handleX) * 20f).toInt()).coerceAtMost(460)
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val yVal = KeyframeGraphService.evaluateBounce(t, safeBounce)
                            val cx = padX + t * w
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
                            val t = i.toFloat() / steps.toFloat()
                            val yVal = KeyframeGraphService.evaluateStep(t, safeStep)
                            val cx = padX + t * w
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

        // Bottom centered row of 3 rounded-square buttons matching reference image
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyframeGraphTab.entries.forEach { tab ->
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
            .width(54.dp)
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
            }
        }
    }
}

